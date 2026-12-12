"""Capture current W09-F durable commands/native execution evidence without rewriting W09-E history."""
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
BACKEND = ROOT / 'back-end/laslog-server'
MODES = {'positive', 'denied', 'revoked-before-request', 'backend-unavailable', 'close-allow', 'expired-allow', 'superseded-allow', 'revoked-after-allow', 'revoked-active', 'lost-execution-ack'}
SECRET = re.compile(rb'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[A-Za-z0-9_-]{43}')


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def reports(folder):
    rows = list(folder.glob('TEST-*.xml'))
    assert rows, str(folder)
    counts = {key: sum(int(ET.parse(path).getroot().get(key, '0')) for path in rows) for key in ('tests', 'skipped', 'failures', 'errors')}
    assert not any(counts[key] for key in ('skipped', 'failures', 'errors')), counts
    return rows, counts


def main(plugin, path):
    value = json.loads(path.read_text())
    assert value['passed'] is True and value['supportedProductionCommitReady'] is False
    assert value['remoteRevocationEnforcedBeforeNativeCommit'] is True
    assert value['paperCleanShutdown'] is True and value['paperKeepaliveMismatch'] is False and value['browser']['unsafe'] is False
    assert {row['mode'] for row in value['results']} == MODES and len(value['results']) == 10
    checks = sum(len(row['checks']) for row in value['results'])
    for row in value['results']:
        assert row['passed'] is True and row['failure'] is None and all(flag is True for flag in row['checks'].values())
        assert row['knownGap'] is None
        if row['mode'] != 'backend-unavailable':
            assert row['proxyErrors'] == []
        if row['mode'] in ('revoked-after-allow', 'lost-execution-ack'):
            assert row['checks']['lateOldAllowCannotClaimOrReachPaper'] is True
        if row['mode'] == 'revoked-active':
            assert row['checks']['activeGameplayPhysicallyClosedBeforeExecutionAck'] is True
        if row['mode'] == 'lost-execution-ack':
            assert row['checks']['lostAckReplayedSameImmutableReceipt'] is True
    assert digest(plugin / 'build/libs/LASVCPlugin-1.0-SNAPSHOT-all.jar') == value['coreSha256']
    assert digest(path.parent / 'w09-real-login.jar') == value['isolatedPluginSha256']
    assert '23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0' in json.dumps(value['provenance'])
    for evidence in [path, *path.parent.glob('*/evidence.json'), *path.parent.glob('*/proxy-output.log'), path.parent / 'paper/paper-output.log']:
        assert not SECRET.search(evidence.read_bytes()), 'Secret in evidence: ' + str(evidence)
    suites = {}
    all_reports = []
    for label, folder, minimum in [
        ('backendOrdinary', BACKEND / 'build/test-results/test', 672),
        ('selectedEntryBff', BACKEND / 'build/test-results/verifySsoBffRuntime', 95),
        ('plugin', plugin / 'build/test-results/test', 91),
        ('transfer', BACKEND / 'build/test-results/verifyGatewayTransferNativeFlow', 1),
        ('confirmation', BACKEND / 'build/test-results/verifyGatewayBrowserNativeFlow', 1),
        ('nativeLogin', BACKEND / 'build/test-results/verifyGatewayNativeFlow', 1),
    ]:
        rows, counts = reports(folder)
        assert counts['tests'] >= minimum, (label, counts)
        suites[label] = counts
        all_reports.extend((label, row) for row in rows)
    for suffix in ('', '-all'):
        with zipfile.ZipFile(plugin / f'build/libs/LASVCPlugin-1.0-SNAPSHOT{suffix}.jar') as jar:
            assert 'com/LZAlien/lASVCPlugin/gateway/login/GatewayExecutionPoller.class' in jar.namelist()
            assert not any(name.startswith(('com/las/w09', 'com/LZAlien/lASVCPlugin/w08login/', 'net/elytrium/', 'com/LZAlien/lASVCPlugin/gateway/login/JoinPass')) for name in jar.namelist())
    output = BACKEND / 'build/gateway-evidence' / ('w09-f-execution-' + str(time.time_ns()))
    output.mkdir(parents=True)
    sources = [pathlib.Path(__file__), BACKEND / 'laslog-core/src/main/resources/db/migration/V41__gateway_execution_commands.sql', BACKEND / 'laslog-application/src/main/java/org/las/log/gateway/GatewayCredentialFilter.java', BACKEND / 'laslog-core/src/main/java/org/las/log/config/GatewayExecutionConfiguration.java', BACKEND / 'laslog-application/src/main/java/org/las/log/config/GatewaySecurityConfiguration.java', BACKEND / 'integration-tests/src/test/java/org/las/log/gateway/admission/GatewayAdmissionIntegrationTest.java', BACKEND / 'laslog-application/src/ssoRuntimeTest/java/org/las/log/platform/entry/EntryBffIntegrationTest.java', BACKEND / 'laslog-application/src/browser/java/org/las/log/server/EntitlementGovernanceController.java', BACKEND / 'laslog-core/src/main/java/org/las/log/server/EntitlementGovernanceService.java', BACKEND / 'laslog-core/src/main/java/org/las/log/server/infrastructure/EntitlementGovernanceMapper.java', BACKEND / 'laslog-core/src/main/resources/mybatis/server/EntitlementGovernanceMapper.xml', BACKEND / 'integration-tests/src/gatewayBrowserTest/resources/browser-native.properties', BACKEND / 'integration-tests/src/gatewayBrowserTest/java/org/las/log/gateway/binding/GatewayBrowserNativeFlowIntegrationTest.java']
    for pattern in ('laslog-core/src/main/java/org/las/log/gateway/execution/**/*.java', 'laslog-core/src/main/java/org/las/log/gateway/admission/**/*.java', 'laslog-core/src/main/resources/mybatis/gateway/GatewayExecutionMapper.xml', 'laslog-core/src/main/resources/mybatis/gateway/GatewayAdmissionMapper.xml'):
        sources.extend(BACKEND.glob(pattern))
    sources.extend(plugin.glob('src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/login/*.kt'))
    sources.extend(plugin.glob('src/test/kotlin/com/LZAlien/lASVCPlugin/gateway/login/*.kt'))
    sources.extend(plugin.glob('tools/w09-login/*.*'))
    sources.extend([plugin / 'src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/AdmissionResult.kt', plugin / 'src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/LasLogAdmissionClient.kt', BACKEND / 'laslog-core/src/main/java/org/las/log/server/WhitelistEntitlementLifecycle.java', BACKEND / 'laslog-application/src/browser/java/org/las/log/identity/bff/BffRuntimeConfiguration.java', BACKEND / 'config/gateway-execution.yml.example'])
    sources.extend([plugin / 'src/w08LoginAdapter/java/com/LZAlien/lASVCPlugin/w08login/NativeLoginAdapter.java', ROOT / 'front-end/app/utils/entitlement-governance.ts', ROOT / 'front-end/app/components/EntitlementExecutionState.vue', ROOT / 'front-end/app/components/EntitlementGovernancePanel.vue', ROOT / 'front-end/app/components/OwnEntitlementPanel.vue', ROOT / 'front-end/tests/unit/entitlement-governance.spec.ts', ROOT / 'front-end/tests/browser/entitlement-governance.spec.ts'])
    hashes = {}
    for source in sorted(set(sources)):
        name = (pathlib.Path('LASVCPlugin') / source.relative_to(plugin) if source.is_relative_to(plugin)
                else source.relative_to(ROOT.parent)).as_posix()
        hashes[name] = digest(source)
        destination = output / 'sources' / name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
    for label, row in all_reports:
        destination = output / 'reports' / label / row.name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(row, destination)
    result = dict(passed=True, nativeEvidence=str(path), nativeEvidenceSha256=digest(path), nativeModes=10, namedRuntimeChecks=checks, suites=suites, sourceHashes=hashes, coreSha256=value['coreSha256'], isolatedPluginSha256=value['isolatedPluginSha256'], paperSha256=value['paperSha256'], remoteRevocationEnforcedInTestedMatrix=True, supportedProductionCommitReady=False, scope='Durable source reduction/owner floor/physical close and lost-ACK replay;test-only SSO/grants;no production provider/restart/latestness acceptance')
    manifest = output / 'evidence.json'
    manifest.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(dict(report=str(manifest), nativeModes=10, namedRuntimeChecks=checks, suites=suites), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plugin-root', type=pathlib.Path, required=True)
    parser.add_argument('--native-evidence', type=pathlib.Path, required=True)
    args = parser.parse_args()
    main(args.plugin_root.resolve(strict=True), args.native_evidence)
