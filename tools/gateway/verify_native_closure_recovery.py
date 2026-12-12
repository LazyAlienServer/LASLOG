"""Capture W09-H exact physical-close recovery and the accepted no-kick-on-outage policy."""
import argparse
import json
import pathlib
import re
import shutil
import time
import zipfile
from verify_execution_commands import ROOT, BACKEND, SECRET, digest, reports


def main(plugin, path):
    value = json.loads(path.read_text())
    assert value['passed'] and value['supportedProductionCommitReady'] is False
    assert not value['browser']['unsafe']
    modes = {'captured-unsent', 'committed-lost-reply', 'uncaptured-close', 'outage-active'}
    assert len(value['results']) == 4 and {row['mode'] for row in value['results']} == modes
    for row in value['results']:
        assert row['passed'] and row['failure'] is None and all(flag is True for flag in row['checks'].values())
        if row['mode'] != 'outage-active':
            assert row['checks']['firstProxyActuallyKilled'] and row['checks']['notGracefulShutdownClaim']
            assert row['checks']['oldRecoveryCannotEndReplacement'] and row['checks']['replacementNeedsOwnBrowserConfirmation']
        if row['mode'] == 'uncaptured-close':
            assert row['checks']['uncapturedCloseStillPendingAfterRestart']
        if row['mode'] == 'outage-active':
            assert row['checks']['existingGameplayContinuesDuringLaslogOutage']
            assert row['checks']['newLoginRefusedWhileExistingContinues']
            assert row['checks']['restoredCommunicationExecutesPendingRestriction']
    assert digest(plugin / 'build/libs/LASVCPlugin-1.0-SNAPSHOT-all.jar') == value['coreSha256']
    assert digest(path.parent / 'w09-real-login.jar') == value['isolatedPluginSha256']
    assert '23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0' in json.dumps(value['provenance'])
    for evidence in [path, *path.parent.glob('*/evidence.json'), *path.parent.glob('*/proxy-*.log'), *path.parent.glob('*/closure-journal/*.bin')]:
        assert not SECRET.search(evidence.read_bytes()), 'Secret in evidence: ' + str(evidence)
    suites = {}
    collected = []
    for label, folder, expected in [('ordinary', BACKEND / 'build/test-results/test', 678), ('selectedBff', BACKEND / 'build/test-results/verifySsoBffRuntime', 104), ('plugin', plugin / 'build/test-results/test', 100), ('recovery', BACKEND / 'build/test-results/verifyGatewayClosureRecovery', 1), ('transfer', BACKEND / 'build/test-results/verifyGatewayTransferNativeFlow', 1), ('confirmation', BACKEND / 'build/test-results/verifyGatewayBrowserNativeFlow', 1), ('nativeLogin', BACKEND / 'build/test-results/verifyGatewayNativeFlow', 1)]:
        files, counts = reports(folder)
        assert counts['tests'] == expected, (label, counts)
        suites[label] = counts
        collected.extend((label, item) for item in files)
    regressions = {}
    for task, prefix in [('verifyGatewayTransferNativeFlow', 'W09_TRANSFER_NATIVE_EVIDENCE '), ('verifyGatewayBrowserNativeFlow', 'W09_BROWSER_NATIVE_EVIDENCE '), ('verifyGatewayNativeFlow', 'W09_NATIVE_EVIDENCE ')]:
        xml = next((BACKEND / 'build/test-results' / task).glob('TEST-*.xml')).read_text(encoding='utf-8')
        report = pathlib.Path(re.search(re.escape(prefix) + r'([^\r\n<]+)', xml).group(1))
        data = json.loads(report.read_text())
        assert data['passed']
        if 'coreSha256' in data: assert data['coreSha256'] == value['coreSha256']
        else:
            details = list(report.parent.glob('*/evidence.json'))
            assert details and all(json.loads(item.read_text())['coreSha256'] == value['coreSha256'] for item in details)
        regressions[task] = dict(report=str(report), sha256=digest(report))
    for suffix in ('', '-all'):
        with zipfile.ZipFile(plugin / f'build/libs/LASVCPlugin-1.0-SNAPSHOT{suffix}.jar') as jar:
            assert 'com/LZAlien/lASVCPlugin/gateway/login/NativeClosureJournal.class' in jar.namelist()
            assert not any(name.startswith(('com/las/w09', 'com/LZAlien/lASVCPlugin/w08login/', 'net/elytrium/')) for name in jar.namelist())
    sources = [pathlib.Path(__file__), ROOT / 'tools/gateway/browser-native-worker.mjs', BACKEND / 'build.gradle.kts', BACKEND / 'laslog-core/src/main/resources/db/migration/V43__durable_native_physical_closure.sql', BACKEND / 'integration-tests/src/test/java/org/las/log/gateway/admission/GatewayAdmissionIntegrationTest.java', BACKEND / 'integration-tests/src/test/java/org/las/log/gateway/login/GatewayLoginIntegrationTest.java', BACKEND / 'integration-tests/src/gatewayBrowserTest/java/org/las/log/gateway/binding/GatewayBrowserNativeFlowIntegrationTest.java', BACKEND / 'laslog-application/src/main/java/org/las/log/config/GatewaySecurityConfiguration.java', BACKEND / 'laslog-core/src/main/resources/mybatis/gateway/GatewayLoginMapper.xml', BACKEND / 'laslog-core/src/main/resources/mybatis/gateway/GatewayExecutionMapper.xml']
    sources.extend(BACKEND.glob('laslog-core/src/main/java/org/las/log/gateway/login/**/*.java'))
    sources.extend(plugin.glob('src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/login/*.kt'))
    sources.extend(plugin.glob('src/test/kotlin/com/LZAlien/lASVCPlugin/gateway/login/*.kt'))
    sources.extend(plugin.glob('src/w08LoginAdapter/**/*.java'))
    sources.extend(plugin.glob('tools/w09-login/*.*'))
    output = BACKEND / 'build/gateway-evidence' / ('w09-h-closure-' + str(time.time_ns()))
    output.mkdir(parents=True)
    hashes = {}
    for source in sorted(set(sources)):
        name = (pathlib.Path('LASVCPlugin') / source.relative_to(plugin) if source.is_relative_to(plugin)
                else source.relative_to(ROOT.parent)).as_posix(); hashes[name] = digest(source)
        destination = output / 'sources' / name; destination.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(source, destination)
    for label, source in collected:
        destination = output / 'reports' / label / source.name; destination.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(source, destination)
    result = dict(passed=True, nativeModes=4, namedRuntimeChecks=sum(len(row['checks']) for row in value['results']), forcedProxyKills=3, nativeEvidence=str(path), nativeEvidenceSha256=digest(path), sourceHashes=hashes, suites=suites, regressions=regressions, coreSha256=value['coreSha256'], supportedProductionCommitReady=False, scope='Observed physical close forced before network and recovered after process kill;uncaptured remains pending;accepted outage preserves existing gameplay;not powerloss/backup latestness/full provider acceptance')
    manifest = output / 'evidence.json'; manifest.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(dict(report=str(manifest), nativeModes=4, namedRuntimeChecks=result['namedRuntimeChecks'], suites=suites), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plugin-root', type=pathlib.Path, required=True)
    parser.add_argument('--native-evidence', type=pathlib.Path, required=True)
    args = parser.parse_args()
    main(args.plugin_root.resolve(strict=True), args.native_evidence)
