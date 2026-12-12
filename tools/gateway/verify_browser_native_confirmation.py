"""Validate and capture the isolated W09-C browser/native confirmation evidence, without secret material."""
import argparse
import hashlib
import json
import pathlib
import re
import shutil
import time
import xml.etree.ElementTree as ET
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
MODES = {'first-binding', 'existing-owner', 'close-challenge', 'late-confirmed-read', 'lost-challenge-reply', 'expired-challenge'}
SECRET = re.compile(rb'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[A-Za-z0-9_-]{43}')


def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()


def main(plugin, path, direct):
    value = json.loads(path.read_text())
    assert value['passed'] is True and value['browser']['unsafe'] is False
    assert {result['mode'] for result in value['results']} == MODES and len(value['results']) == len(MODES)
    checks = 0
    for result in value['results']:
        assert result['passed'] is True and result['failure'] is None
        assert result['checks'] and all(flag is True for flag in result['checks'].values())
        assert result['gameplayTcp'] == 0 and result['proxyErrors'] == [] and result['handles']
        checks += len(result['checks'])
        if direct and result['mode'] not in ('close-challenge', 'expired-challenge'):
            assert result['checks']['confirmedConnectionStillRequiresCurrentTargetAdmission'] is True
            assert any(row['path'].endswith('/admissions') and row.get('decision') == 'DENY' and row.get('reasonCode') == 'WHITELIST_REQUIRED' for row in result['httpOperations'])
    assert digest(plugin / 'build/libs/LASVCPlugin-1.0-SNAPSHOT-all.jar') == value['coreSha256']
    assert digest(path.parent / 'w09-real-login.jar') == value['pluginSha256']
    for item in [path, *path.parent.glob('*/evidence.json'), *path.parent.glob('*/proxy-output.log')]:
        assert not SECRET.search(item.read_bytes()), 'Secret material in native evidence: ' + str(item)

    report = ROOT / 'back-end/laslog-server/build/test-results/verifyGatewayBrowserNativeFlow/TEST-org.las.log.gateway.binding.GatewayBrowserNativeFlowIntegrationTest.xml'
    suite = ET.parse(report).getroot()
    assert tuple(int(suite.attrib.get(key, '0')) for key in ('tests', 'skipped', 'failures', 'errors')) == (1, 0, 0, 0)
    assert not SECRET.search(report.read_bytes()), 'Secret material in JUnit evidence'
    plugin_counts = dict.fromkeys(('tests', 'skipped', 'failures', 'errors'), 0)
    plugin_reports = sorted((plugin / 'build/test-results/test').glob('TEST-*.xml'))
    for item in plugin_reports:
        for key in plugin_counts: plugin_counts[key] += int(ET.parse(item).getroot().attrib.get(key, '0'))
    assert plugin_counts['tests'] >= (80 if direct else 78) and all(plugin_counts[key] == 0 for key in ('skipped', 'failures', 'errors'))

    for suffix in ('', '-all'):
        with zipfile.ZipFile(plugin / f'build/libs/LASVCPlugin-1.0-SNAPSHOT{suffix}.jar') as jar:
            assert 'com/LZAlien/lASVCPlugin/gateway/login/ConfirmationPoller.class' in jar.namelist()
            if direct:
                assert not any(name.startswith(('com/LZAlien/lASVCPlugin/gateway/login/JoinPass', 'com/LZAlien/lASVCPlugin/gateway/login/AdmissionPreparation', 'com/LZAlien/lASVCPlugin/gateway/login/PreparationRequest')) for name in jar.namelist())
            assert not any(name.startswith(('com/las/w09', 'com/LZAlien/lASVCPlugin/w08login/', 'net/elytrium/')) for name in jar.namelist())
    backend_jar = ROOT / 'back-end/laslog-server/build/libs/laslog-server-0.1.0-SNAPSHOT.jar'
    with zipfile.ZipFile(backend_jar) as jar:
        assert not any('GatewayBrowserNativeFlowIntegrationTest' in name or 'browser-native.properties' in name for name in jar.namelist())

    output = ROOT / 'back-end/laslog-server/build/gateway-evidence' / (('w09-d-direct-admission-' if direct else 'w09-c-browser-native-') + str(time.time_ns()))
    output.mkdir(parents=True)
    sources = [ROOT / 'tools/gateway/browser-native-worker.mjs', pathlib.Path(__file__),
        ROOT / 'back-end/laslog-server/build.gradle.kts',
        ROOT / 'back-end/laslog-server/integration-tests/src/gatewayBrowserTest/resources/browser-native.properties',
        ROOT / 'back-end/laslog-server/integration-tests/src/gatewayBrowserTest/java/org/las/log/gateway/binding/GatewayBrowserNativeFlowIntegrationTest.java',
        ROOT / 'front-end/app/pages/minecraft-confirm.vue', ROOT / 'front-end/app/utils/minecraft-confirmation.ts',
        ROOT / 'front-end/tests/browser/minecraft-confirmation.spec.ts', ROOT / 'front-end/playwright.minecraft.config.ts',
        *plugin.glob('src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/login/*.kt'),
        *plugin.glob('src/test/kotlin/com/LZAlien/lASVCPlugin/gateway/login/*.kt'),
        *plugin.glob('tools/w09-login/*.py'), *plugin.glob('tools/w09-login/*.java')]
    extra_reports = []
    if direct:
        sources += list((ROOT / 'back-end/laslog-server/laslog-core/src/main/java/org/las/log/gateway/admission').rglob('*.java'))
        sources += list((ROOT / 'back-end/laslog-server/laslog-application/src/main/java/org/las/log/gateway/admission').rglob('*.java'))
        sources += [ROOT / 'back-end/laslog-server/laslog-core/src/main/resources/mybatis/gateway/GatewayAdmissionMapper.xml',
            ROOT / 'back-end/laslog-server/laslog-core/src/main/resources/db/migration/V40__direct_gateway_admission.sql',
            ROOT / 'back-end/laslog-server/laslog-core/src/main/java/org/las/log/config/GatewayAdmissionConfiguration.java',
            ROOT / 'back-end/laslog-server/laslog-core/src/main/java/org/las/log/gateway/login/GatewayLoginService.java',
            ROOT / 'back-end/laslog-server/laslog-core/src/main/resources/mybatis/gateway/GatewayLoginMapper.xml',
            ROOT / 'back-end/laslog-server/integration-tests/src/test/java/org/las/log/gateway/admission/GatewayAdmissionIntegrationTest.java',
            plugin / 'src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/LasLogAdmissionClient.kt']
        extra_reports = list((ROOT / 'back-end/laslog-server/build/test-results/test').glob('TEST-*.xml'))
        extra_reports += list((ROOT / 'back-end/laslog-server/build/test-results/verifySsoBffRuntime').glob('TEST-*.xml'))
        for item in extra_reports:
            summary = ET.parse(item).getroot()
            assert all(int(summary.attrib.get(key, '0')) == 0 for key in ('skipped', 'failures', 'errors'))
        owning = ET.parse(ROOT / 'back-end/laslog-server/build/test-results/test/TEST-org.las.log.gateway.admission.GatewayAdmissionIntegrationTest.xml').getroot()
        assert int(owning.attrib['tests']) >= 22
    hashes = {}
    for item in sources:
        name = (pathlib.Path('LASVCPlugin') / item.relative_to(plugin) if item.is_relative_to(plugin)
                else item.relative_to(ROOT.parent)).as_posix(); hashes[name] = digest(item)
        destination = output / 'sources' / name; destination.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(item, destination)
    (output / 'reports').mkdir()
    for item in [report, *plugin_reports]: shutil.copy2(item, output / 'reports' / item.name)
    for item in extra_reports:
        target = output / 'reports' / item.parent.name / item.name; target.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(item, target)
    static = ROOT / 'front-end/.output/public'
    assert (static / 'minecraft-confirm/index.html').is_file()
    frontend = {item.relative_to(static).as_posix(): digest(item) for item in sorted(static.rglob('*')) if item.is_file()}
    result = dict(passed=True, nativeEvidence=str(path), nativeEvidenceSha256=digest(path), nativeModes=len(MODES), namedRuntimeChecks=checks,
        nativeJUnit=dict(tests=1, skipped=0, failures=0, errors=0), pluginJUnit=plugin_counts,
        sourceHashes=hashes, staticArtifactHashes=frontend, coreSha256=value['coreSha256'], isolatedPluginSha256=value['pluginSha256'],
        scope='Actual native/Limbo/static browser/HTTPS edge/BFF/PG confirmation and '+('direct policy DENY; no Join Pass; positive physical transfer unverified' if direct else 'confirmation only; no offline session/pass or gameplay admission')+'; explicit fixture SSO identity')
    manifest = output / 'evidence.json'; manifest.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(dict(report=str(manifest), nativeModes=len(MODES), namedRuntimeChecks=checks, pluginJUnit=plugin_counts), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plugin-root', type=pathlib.Path, required=True)
    parser.add_argument('--native-evidence', type=pathlib.Path, required=True)
    parser.add_argument('--direct', action='store_true')
    args=parser.parse_args()
    main(args.plugin_root.resolve(strict=True), args.native_evidence, args.direct)
