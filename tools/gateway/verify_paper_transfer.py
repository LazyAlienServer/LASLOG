"""Historical proof capture for Paper arrival; it does not establish production transfer readiness."""
import argparse
import hashlib
import json
import pathlib
import re
import shutil
import time
import xml.etree.ElementTree as ET
import zipfile

ROOT=pathlib.Path(__file__).resolve().parents[2]
MODES={'positive','denied','revoked-before-request','backend-unavailable','close-allow','expired-allow','superseded-allow','revoked-after-allow'}
SECRET=re.compile(rb'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[A-Za-z0-9_-]{43}')
def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()

def main(plugin, path):
    value=json.loads(path.read_text());assert value['passed'] is True and value['supportedProductionCommitReady'] is False
    assert value['paperCleanShutdown'] is True and value['paperKeepaliveMismatch'] is False and value['browser']['unsafe'] is False
    assert len(value['results'])==8 and {item['mode'] for item in value['results']}==MODES
    checks=0
    for item in value['results']:
        assert item['passed'] is True and item['failure'] is None and all(flag is True for flag in item['checks'].values());checks+=len(item['checks'])
        if item['mode']=='revoked-after-allow':
            assert item['knownGap']['code']=='R11_REMOTE_REDUCTION_AFTER_DECISION' and item['knownGap']['remoteRevocationEnforcedBeforeNativeCommit'] is False
            assert item['checks']['knownRemoteCommitGapReproduced'] is True
        elif item['mode']!='backend-unavailable':assert item['proxyErrors']==[]
    assert digest(plugin/'build/libs/LASVCPlugin-1.0-SNAPSHOT-all.jar')==value['coreSha256']
    assert digest(path.parent/'w09-real-login.jar')==value['isolatedPluginSha256']
    for item in [path,*path.parent.glob('*/evidence.json'),*path.parent.glob('*/proxy-output.log'),path.parent/'paper/paper-output.log']:
        assert not SECRET.search(item.read_bytes()),'Bearer in evidence: '+str(item)
    report=ROOT/'back-end/laslog-server/build/test-results/verifyGatewayTransferNativeFlow/TEST-org.las.log.gateway.binding.GatewayBrowserNativeFlowIntegrationTest.xml'
    suite=ET.parse(report).getroot();assert tuple(int(suite.attrib.get(key,0)) for key in ('tests','skipped','failures','errors'))==(1,0,0,0)
    reports=sorted((plugin/'build/test-results/test').glob('TEST-*.xml'));counts={key:sum(int(ET.parse(item).getroot().attrib.get(key,0)) for item in reports) for key in ('tests','skipped','failures','errors')}
    assert counts['tests']>=83 and not any(counts[key] for key in ('skipped','failures','errors'))
    for suffix in ('','-all'):
        with zipfile.ZipFile(plugin/f'build/libs/LASVCPlugin-1.0-SNAPSHOT{suffix}.jar') as jar:
            assert not any(name.startswith(('com/las/w09','com/LZAlien/lASVCPlugin/w08login/','net/elytrium/','com/LZAlien/lASVCPlugin/gateway/login/JoinPass')) for name in jar.namelist())
    output=ROOT/'back-end/laslog-server/build/gateway-evidence'/('w09-e-paper-transfer-'+str(time.time_ns()));output.mkdir(parents=True)
    sources=[pathlib.Path(__file__),ROOT/'tools/gateway/browser-native-worker.mjs',ROOT/'back-end/laslog-server/build.gradle.kts',ROOT/'back-end/laslog-server/integration-tests/src/gatewayBrowserTest/java/org/las/log/gateway/binding/GatewayBrowserNativeFlowIntegrationTest.java',ROOT/'back-end/laslog-server/integration-tests/src/gatewayBrowserTest/resources/browser-native.properties',plugin/'src/w08LoginAdapter/java/com/LZAlien/lASVCPlugin/w08login/NativeLoginAdapter.java',*plugin.glob('src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/login/*.kt'),*plugin.glob('src/test/kotlin/com/LZAlien/lASVCPlugin/gateway/login/*.kt'),*plugin.glob('tools/w09-login/*.*')]
    hashes={}
    for item in sources:
        name=(pathlib.Path('LASVCPlugin') / item.relative_to(plugin) if item.is_relative_to(plugin)
                else item.relative_to(ROOT.parent)).as_posix()
        hashes[name]=digest(item);destination=output/'sources'/name;destination.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(item,destination)
    (output/'reports').mkdir()
    for item in [report,*reports]:shutil.copy2(item,output/'reports'/item.name)
    result=dict(passed=True,observationalGapNotProductionPass=True,nativeEvidence=str(path),nativeEvidenceSha256=digest(path),nativeModes=8,namedRuntimeChecks=checks,pluginJUnit=counts,sourceHashes=hashes,coreSha256=value['coreSha256'],isolatedPluginSha256=value['isolatedPluginSha256'],paperSha256=value['paperSha256'],scope='Actual first confirmed HTTP/PG ALLOW -> native/Limbo/Paper arrival and known failure boundaries; synthetic SSO/grants; R11 remote revocation race explicitly reproduced,not closed')
    manifest=output/'evidence.json';manifest.write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(dict(report=str(manifest),nativeModes=8,namedRuntimeChecks=checks,pluginJUnit=counts,productionCommitReady=False),indent=2))

if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plugin-root', type=pathlib.Path, required=True)
    parser.add_argument('--native-evidence', type=pathlib.Path, required=True)
    args = parser.parse_args()
    main(args.plugin_root.resolve(strict=True), args.native_evidence)
