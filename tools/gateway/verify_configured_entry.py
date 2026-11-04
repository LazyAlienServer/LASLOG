"""Capture the normal LASVCPlugin entry,explicit config and separately packaged exact P provider."""
import json
import pathlib
import re
import shutil
import time
import zipfile
from verify_execution_commands import ROOT, PLUGIN, BACKEND, SECRET, digest, reports


def main():
    suites = {}
    copied = []
    native = {}
    for task, prefix, modes in [
        ('verifyGatewayConfiguredEntry', 'W09_TRANSFER_NATIVE_EVIDENCE ', 5),
        ('verifyGatewayNaturalExpiry', 'W09_NATURAL_EXPIRY_EVIDENCE ', 6),
        ('verifyGatewayTransferNativeFlow', 'W09_TRANSFER_NATIVE_EVIDENCE ', 18),
        ('verifyGatewayClosureRecovery', 'W09_CLOSURE_RECOVERY_EVIDENCE ', 4),
    ]:
        xmls, counts = reports(BACKEND / 'build/test-results' / task)
        assert counts['tests'] == 1
        path = pathlib.Path(re.search(re.escape(prefix) + r'([^\r\n<]+)', xmls[0].read_text(encoding='utf-8')).group(1))
        value = json.loads(path.read_text())
        assert value['passed'] and value['supportedProductionCommitReady'] is False
        assert len(value['results']) == modes and value['browser']['unsafe'] is False
        assert all(row['passed'] and row['failure'] is None and all(row['checks'].values()) for row in value['results'])
        assert value['coreSha256'] == digest(PLUGIN / 'build/libs/LASVCPlugin-1.0-SNAPSHOT-all.jar')
        if task == 'verifyGatewayConfiguredEntry':
            assert value['configuredEntry'] is True
            assert value['isolatedPluginSha256'] == digest(PLUGIN / 'build/libs/LASVCPlugin-1.0-SNAPSHOT-native-p-all.jar')
            for row in value['results']:
                assert row['checks']['noFixtureBootstrapFlags'] and row['checks']['normalConfiguredEntryLoaded']
                assert row['checks']['singleCurrentAdmission']
                config = path.parent / row['mode'] / 'plugins/lasvcplugin/gateway.properties'
                assert config.is_file() and not SECRET.search(config.read_bytes())
                assert (config.parent / 'journal/native-closures.bin').is_file()
            assert {row['mode'] for row in value['results']} == {'positive', 'auto-positive', 'denied', 'revoked-active', 'backend-unavailable'}
        for evidence in [path, *path.parent.glob('*/evidence.json'), *path.parent.glob('*/proxy*.log')]:
            assert not SECRET.search(evidence.read_bytes()), 'Secret in evidence: ' + str(evidence)
        native[task] = dict(path=str(path), sha256=digest(path), modes=modes,
                            namedRuntimeChecks=sum(len(row['checks']) for row in value['results']))
        suites[task] = counts
        copied.extend((task, xml) for xml in xmls)
    xmls, counts = reports(PLUGIN / 'build/test-results/test')
    assert counts['tests'] == 105
    suites['plugin'] = counts
    copied.extend(('plugin', xml) for xml in xmls)
    service = 'META-INF/services/com.LZAlien.lASVCPlugin.gateway.runtime.GatewayNativeProvider'
    artifacts = {}
    for classifier in ('', '-all', '-native-p-all'):
        artifact = PLUGIN / f'build/libs/LASVCPlugin-1.0-SNAPSHOT{classifier}.jar'
        with zipfile.ZipFile(artifact) as jar:
            entries = jar.namelist()
            descriptor = json.loads(jar.read('velocity-plugin.json'))
            assert descriptor['id'] == 'lasvcplugin' and descriptor['main'] == 'com.LZAlien.lASVCPlugin.LASVCPlugin'
            assert 'com/LZAlien/lASVCPlugin/gateway/runtime/GatewayRuntime.class' in entries
            assert not any(name.startswith(('net/elytrium/', 'com/velocitypowered/', 'com/las/w09', 'com/las/w08', 'org/bukkit/')) for name in entries)
            assert not any(part in name for name in entries for part in ('/w08paper/', '/w08limbo/', '/w08papergateway/'))
            if classifier == '-native-p-all':
                assert jar.read(service).decode().strip() == 'com.LZAlien.lASVCPlugin.provider.velocityp.VelocityPProvider'
                assert 'com/LZAlien/lASVCPlugin/w08login/NativeLoginAdapter.class' in entries
                assert 'com/LZAlien/lASVCPlugin/provider/velocityp/VelocityPProvider.class' in entries
            else:
                assert service not in entries and not any('/w08login/' in name or '/provider/velocityp/' in name for name in entries)
        artifacts[artifact.name] = digest(artifact)
    sources = [PLUGIN / 'build.gradle.kts', PLUGIN / 'config/gateway.properties.example',
               PLUGIN / 'src/main/kotlin/com/LZAlien/lASVCPlugin/LASVCPlugin.kt',
               PLUGIN / 'src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/LegacyTransferListener.kt',
               PLUGIN / 'src/w08LoginAdapter/java/com/LZAlien/lASVCPlugin/w08login/NativeLoginAdapter.java',
               PLUGIN / 'tools/w09-login/run_real_transfer.py', PLUGIN / 'tools/w09-login/transfer-client.cjs',
               BACKEND / 'build.gradle.kts',
               BACKEND / 'src/gatewayBrowserTest/java/org/las/log/gateway/binding/GatewayBrowserNativeFlowIntegrationTest.java',
               pathlib.Path(__file__)]
    for folder in ('src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/runtime',
                   'src/test/kotlin/com/LZAlien/lASVCPlugin/gateway/runtime', 'src/nativeProviderP'):
        sources.extend(path for path in (PLUGIN / folder).rglob('*') if path.is_file())
    output = BACKEND / 'build/gateway-evidence' / ('w09-j-configured-entry-' + str(time.time_ns()))
    output.mkdir(parents=True)
    hashes = {}
    for source in sorted(set(sources)):
        name = source.relative_to(ROOT.parent).as_posix()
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
                 scope='Normal configured entry on exact experimental P/Limbo758;no stock provider/modern provenance/real SSO or deployment acceptance')
    manifest = output / 'evidence.json'
    manifest.write_text(json.dumps(value, indent=2) + '\n')
    print(json.dumps(dict(report=str(manifest), suites=suites, native=native, artifacts=artifacts), indent=2))


if __name__ == '__main__':
    main()
