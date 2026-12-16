"""Historical proof capture for endpoint discovery, binding and the configured-native artifacts."""
import argparse
import json
import pathlib
import re
import shutil
import time
import zipfile
from verify_execution_commands import ROOT, BACKEND, SECRET, digest, reports


def main(plugin):
    suites = {}
    source_reports = []
    for label, folder in [('backend', BACKEND / 'build/test-results/test'),
                          ('entry-bff', BACKEND / 'build/test-results/verifySsoBffRuntime'),
                          ('plugin', plugin / 'build/test-results/test'),
                          ('configured-native', BACKEND / 'build/test-results/verifyGatewayConfiguredEntry')]:
        xmls, counts = reports(folder)
        suites[label] = counts
        source_reports.extend((label, path) for path in xmls)
        if label == 'configured-native':
            assert counts['tests'] == 1
            native = pathlib.Path(re.search(r'W09_TRANSFER_NATIVE_EVIDENCE ([^\r\n<]+)', xmls[0].read_text(encoding='utf-8')).group(1))
    assert suites['backend']['tests'] >= 686 and suites['entry-bff']['tests'] >= 107 and suites['plugin']['tests'] >= 109
    evidence = json.loads(native.read_text(encoding='utf-8'))
    assert evidence['passed'] and evidence['configuredEntry'] and evidence['supportedProductionCommitReady'] is False
    assert evidence['paperCleanShutdown'] and not evidence['paperKeepaliveMismatch'] and not evidence['browser']['unsafe']
    modes = {'positive', 'auto-positive', 'denied', 'revoked-active', 'backend-unavailable', 'endpoint-unbound-active', 'endpoint-unbound-held'}
    assert {row['mode'] for row in evidence['results']} == modes
    for row in evidence['results']:
        assert row['passed'] and row['failure'] is None and all(row['checks'].values())
        assert row['checks']['automaticVelocityEndpointDiscovery'] and row['checks']['noManualTargetUuidConfiguration']
        config = native.parent / row['mode'] / 'plugins/lasvcplugin/gateway.properties'
        assert 'target.game=' not in config.read_text(encoding='utf-8') and 'endpoint-interval=' in config.read_text(encoding='utf-8')
        assert not SECRET.search(config.read_bytes())
    artifacts = {}
    for classifier in ('', '-all', '-native-p-all'):
        path = plugin / f'build/libs/LASVCPlugin-1.0-SNAPSHOT{classifier}.jar'
        with zipfile.ZipFile(path) as jar:
            assert json.loads(jar.read('velocity-plugin.json'))['id'] == 'lasvcplugin'
            assert 'com/LZAlien/lASVCPlugin/gateway/runtime/GatewayEndpointDiscovery.class' in jar.namelist()
            assert not any(name.startswith(('com/velocitypowered/', 'net/elytrium/', 'com/las/w09', 'org/bukkit/')) for name in jar.namelist())
        artifacts[path.name] = digest(path)
    assert evidence['coreSha256'] == artifacts['LASVCPlugin-1.0-SNAPSHOT-all.jar']
    assert evidence['isolatedPluginSha256'] == artifacts['LASVCPlugin-1.0-SNAPSHOT-native-p-all.jar']
    for classifier in ('', '-bff'):
        path = BACKEND / f'build/libs/laslog-server-0.1.0-SNAPSHOT{classifier}.jar'
        with zipfile.ZipFile(path) as jar:
            assert 'BOOT-INF/classes/db/migration/V45__gateway_connection_endpoints.sql' in jar.namelist()
            assert ('BOOT-INF/classes/org/las/log/gateway/GatewayEndpointManagement.class' in jar.namelist()) == (classifier == '-bff')
        artifacts[path.name] = digest(path)
    sources = [BACKEND / 'laslog-core/src/main/resources/db/migration/V45__gateway_connection_endpoints.sql',
               BACKEND / 'laslog-core/src/main/java/org/las/log/gateway/GatewayEndpointService.java',
               BACKEND / 'laslog-application/src/main/java/org/las/log/gateway/GatewayEndpointController.java',
               BACKEND / 'laslog-core/src/main/java/org/las/log/gateway/admission/GatewayAdmissionService.java',
               BACKEND / 'laslog-core/src/main/java/org/las/log/gateway/GatewayEndpointManagement.java',
               BACKEND / 'laslog-core/src/main/resources/mybatis/gateway/GatewayEndpointMapper.xml',
               plugin / 'config/gateway.properties.example', plugin / 'tools/w09-login/run_real_transfer.py',
               ROOT / 'front-end/app/components/GatewayEndpointPanel.vue', ROOT / 'front-end/app/components/GatewayRegistrationPanel.vue',
               ROOT / 'front-end/app/pages/admin/gateways.vue', ROOT / 'front-end/app/utils/gateways.ts',
               ROOT / 'front-end/tests/browser/gateway-endpoints.spec.ts', pathlib.Path(__file__)]
    sources += list((plugin / 'src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/runtime').glob('*.kt'))
    sources += list((plugin / 'src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/login').glob('*.kt'))
    output = BACKEND / 'build/gateway-evidence' / ('endpoint-discovery-' + str(time.time_ns()))
    output.mkdir(parents=True)
    hashes = {}
    for path in sorted(set(sources)):
        name = (pathlib.Path('LASVCPlugin') / path.relative_to(plugin) if path.is_relative_to(plugin)
                else path.relative_to(ROOT.parent)).as_posix()
        hashes[name] = digest(path)
        destination = output / 'sources' / name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, destination)
    for label, path in source_reports:
        destination = output / 'reports' / label / path.name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, destination)
    for path in [native, *native.parent.glob('*/evidence.json')]:
        assert not SECRET.search(path.read_bytes())
    value = dict(passed=True, suites=suites, artifacts=artifacts, sourceHashes=hashes,
                 native=dict(path=str(native), sha256=digest(native), scenarios=7,
                             checks=sum(len(row['checks']) for row in evidence['results'])),
                 operatorDatabaseMigrationApplied=False, supportedProductionCommitReady=False)
    manifest = output / 'evidence.json'
    manifest.write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(dict(report=str(manifest), suites=suites, native=value['native'], artifacts=artifacts), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plugin-root', type=pathlib.Path, required=True)
    main(parser.parse_args().plugin_root.resolve(strict=True))
