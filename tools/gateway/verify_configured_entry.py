"""Historical proof capture for the configured native cutover and its exact inputs."""
import argparse
import json
import pathlib
import re
import shutil
import time
import zipfile
from verify_execution_commands import ROOT, BACKEND, SECRET, digest, reports

CONFIGURED_MODES = {'positive', 'limbo-initial-positive', 'denied', 'revoked-active',
                    'backend-unavailable', 'endpoint-unbound-active', 'endpoint-unbound-held'}


def verify_results(results):
    for row in results:
        assert row['passed'] is True and row['failure'] is None, f"Configured scenario failed: {row['mode']}"
        assert all(flag is True for flag in row['checks'].values()), f"Configured checks failed: {row['mode']}"
    assert len(results) == len(CONFIGURED_MODES) and {row['mode'] for row in results} == CONFIGURED_MODES, 'Incomplete configured mode coverage'


def main(plugin):
    task = 'verifyGatewayConfiguredEntry'
    classifier_native = '-native-cutover-all'
    proxy = plugin / 'build/w08-probe/native-cutover/velocity-LASVC-NATIVE-CUTOVER-CANDIDATE.jar'
    proxy_manifest = proxy.with_name('manifest.json')
    patch = proxy.with_name('source-overlay.patch')
    xmls, counts = reports(BACKEND / 'build/test-results' / task)
    assert counts['tests'] == 1
    suites = {task: counts}
    copied = [(task, xml) for xml in xmls]
    path = pathlib.Path(re.search(r'W09_TRANSFER_NATIVE_EVIDENCE ([^\r\n<]+)', xmls[0].read_text(encoding='utf-8')).group(1)).resolve(strict=True)
    assert path.is_relative_to(plugin / 'build/w09-login')
    value = json.loads(path.read_text(encoding='utf-8'))
    assert 'results' in value, 'Expected a configured aggregate report, not a scenario or partial run'
    verify_results(value['results'])
    assert value['passed'] is True and value['configuredEntry'] is True and value['supportedProductionCommitReady'] is False
    assert value['paperCleanShutdown'] and not value['paperKeepaliveMismatch'] and value['browser']['unsafe'] is False
    provenance = json.loads(proxy_manifest.read_text(encoding='utf-8'))
    assert value['provenance'] == provenance and provenance['sha256'] == digest(proxy)
    assert provenance['phase'] == 'LASVC-NATIVE-CUTOVER' and provenance['candidateOnly'] is True
    assert provenance['patchSha256'] == digest(patch)
    helpers = sorted((plugin / 'tools/w08-probe/native-hook/transfer-p1').glob('*.java'))
    assert helpers and provenance['helpersSha256'] == {file.name: digest(file) for file in helpers}
    for source in (path.parent / 'sources').rglob('*'):
        if source.is_file():
            assert digest(source) == digest(plugin / source.relative_to(path.parent / 'sources'))
    assert (path.parent / 'sources/tools/w09-login/run_real_transfer.py').is_file()
    for row in value['results']:
        checks = row['checks']
        assert checks['noFixtureBootstrapFlags'] and checks['normalConfiguredEntryLoaded'] and checks['singleCurrentAdmission']
        assert checks['automaticVelocityEndpointDiscovery'] and checks['waitingNotDiscoveredAsGameplay']
        config = path.parent / row['mode'] / 'plugins/lasvcplugin/gateway.properties'
        assert not SECRET.search(config.read_bytes())
        settings = dict(line.split('=', 1) for line in config.read_text(encoding='utf-8').splitlines())
        assert settings['provider'] == 'velocity-native-cutover-snapshot16' and settings['login-ingress'] == 'direct'
        assert 'endpoint-interval' in settings
        assert not any(key in ('initial-target', 'auto-enter') or key.startswith('target.') for key in settings)
        assert ('waiting-server' in settings) == (row['mode'] != 'limbo-initial-positive')
        assert (config.parent / 'journal/native-closures.bin').is_file()
    for evidence in [path, *path.parent.glob('*/evidence.json'), *path.parent.glob('*/proxy*.log')]:
        assert not SECRET.search(evidence.read_bytes()), 'Secret in evidence: ' + str(evidence)
    native = {task: dict(path=str(path), sha256=digest(path), modes=len(CONFIGURED_MODES),
                         namedRuntimeChecks=sum(len(row['checks']) for row in value['results']))}
    xmls, counts = reports(plugin / 'build/test-results/test')
    assert counts['tests'] > 0
    suites['plugin'] = counts
    copied.extend(('plugin', xml) for xml in xmls)
    service = 'META-INF/services/com.LZAlien.lASVCPlugin.gateway.runtime.GatewayNativeProvider'
    artifacts = {}
    for classifier in ('', '-all', classifier_native):
        artifact = plugin / f'build/libs/LASVCPlugin-1.0-SNAPSHOT{classifier}.jar'
        with zipfile.ZipFile(artifact) as jar:
            entries = jar.namelist()
            assert entries.count('velocity-plugin.json') == 1
            descriptor = json.loads(jar.read('velocity-plugin.json'))
            assert descriptor['id'] == 'lasvcplugin' and descriptor['main'] == 'com.LZAlien.lASVCPlugin.LASVCPlugin'
            assert 'com/LZAlien/lASVCPlugin/gateway/runtime/GatewayRuntime.class' in entries
            assert not any(name.startswith(('net/elytrium/', 'com/velocitypowered/', 'com/las/w09', 'com/las/w08', 'org/bukkit/')) for name in entries)
            assert not any(part in name for name in entries for part in ('/w08paper/', '/w08limbo/', '/w08papergateway/'))
            if classifier == classifier_native:
                assert entries.count(service) == 1
                assert jar.read(service).decode().strip() == 'com.LZAlien.lASVCPlugin.provider.velocityp.VelocityPProvider'
                assert 'com/LZAlien/lASVCPlugin/w08login/NativeLoginAdapter.class' in entries
                assert 'com/LZAlien/lASVCPlugin/provider/velocityp/VelocityPProvider.class' in entries
            else:
                assert service not in entries and not any('/w08login/' in name or '/provider/velocityp/' in name for name in entries)
        artifacts[artifact.name] = digest(artifact)
    assert value['isolatedPluginSha256'] == artifacts[f'LASVCPlugin-1.0-SNAPSHOT{classifier_native}.jar']
    artifacts[proxy.name] = provenance['sha256']
    sources = [plugin / 'build.gradle.kts', plugin / 'config/gateway.properties.example',
               plugin / 'src/main/kotlin/com/LZAlien/lASVCPlugin/LASVCPlugin.kt',
               plugin / 'src/w08LoginAdapter/java/com/LZAlien/lASVCPlugin/w08login/NativeLoginAdapter.java',
               plugin / 'tools/w09-login/run_real_transfer.py', plugin / 'tools/w09-login/transfer-client.cjs',
               plugin / 'tools/w08-probe/prepare_transfer_p1.py', proxy_manifest, patch, *helpers,
               BACKEND / 'build.gradle.kts',
               BACKEND / 'integration-tests/src/gatewayBrowserTest/java/org/las/log/gateway/binding/GatewayBrowserNativeFlowIntegrationTest.java',
               pathlib.Path(__file__)]
    for folder in ('src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/runtime',
                   'src/test/kotlin/com/LZAlien/lASVCPlugin/gateway/runtime', 'src/nativeProviderP'):
        sources.extend(path for path in (plugin / folder).rglob('*') if path.is_file())
    output = BACKEND / 'build/gateway-evidence' / ('native-cutover-configured-entry-' + str(time.time_ns()))
    output.mkdir(parents=True)
    hashes = {}
    for source in sorted(set(sources)):
        name = (pathlib.Path('LASVCPlugin') / source.relative_to(plugin) if source.is_relative_to(plugin)
                else pathlib.Path('LASLOG') / source.relative_to(ROOT)).as_posix()
        hashes[name] = digest(source)
        destination = output / 'sources' / name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
    for label, source in copied:
        destination = output / 'reports' / label / source.name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
    value = dict(passed=True, suites=suites, native=native, sourceHashes=hashes, artifacts=artifacts,
                 supportedProductionCommitReady=False,
                 scope='Exact native-cutover candidate, configured 758 matrix only; no modern gameplay, real SSO or production acceptance')
    manifest = output / 'evidence.json'
    manifest.write_text(json.dumps(value, indent=2) + '\n')
    print(json.dumps(dict(report=str(manifest), suites=suites, native=native, artifacts=artifacts), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plugin-root', type=pathlib.Path, required=True)
    main(parser.parse_args().plugin_root.resolve(strict=True))
