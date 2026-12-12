"""Capture W09-G source-wide status/native termination evidence;keep the earlier F capture intact."""
import argparse
import json
import pathlib
import shutil
import time
from verify_execution_commands import ROOT, BACKEND, SECRET, digest, reports

BASE_MODES = {'positive', 'denied', 'revoked-before-request', 'backend-unavailable', 'close-allow', 'expired-allow', 'superseded-allow', 'revoked-after-allow', 'revoked-active', 'lost-execution-ack'}
SOURCE_MODES = {'ban-active', 'archive-active', 'demote-active', 'suspend-active', 'scope-active', 'link-active', 'visitor-active', 'sso-active'}


def main(plugin, path):
    value = json.loads(path.read_text())
    assert value['passed'] and value['supportedProductionCommitReady'] is False
    assert value['paperCleanShutdown'] and not value['paperKeepaliveMismatch'] and not value['browser']['unsafe']
    assert len(value['results']) == 18 and {row['mode'] for row in value['results']} == BASE_MODES | SOURCE_MODES
    for row in value['results']:
        assert row['passed'] and row['failure'] is None and all(flag is True for flag in row['checks'].values())
        assert row['knownGap'] is None
        if row['mode'] != 'backend-unavailable':
            assert row['proxyErrors'] == []
        if row['mode'] in SOURCE_MODES | {'revoked-active'}:
            assert row['checks']['activeGameplayPhysicallyClosedBeforeExecutionAck'] is True
            assert any(event['kind'] == 'EXECUTION_ACKNOWLEDGED' and event['outcome'] == 'PHYSICAL_CLOSED' for event in row['observations'])
        if row['mode'] in {'revoked-after-allow', 'lost-execution-ack'}:
            assert row['checks']['lateOldAllowCannotClaimOrReachPaper']
    assert digest(plugin / 'build/libs/LASVCPlugin-1.0-SNAPSHOT-all.jar') == value['coreSha256']
    assert digest(path.parent / 'w09-real-login.jar') == value['isolatedPluginSha256']
    assert '23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0' in json.dumps(value['provenance'])
    for evidence in [path, *path.parent.glob('*/evidence.json'), *path.parent.glob('*/proxy-output.log'), path.parent / 'paper/paper-output.log']:
        assert not SECRET.search(evidence.read_bytes()), 'Secret in evidence: ' + str(evidence)
    suites = {}
    collected = []
    for label, folder, expected in [('ordinary', BACKEND / 'build/test-results/test', 675), ('selectedBff', BACKEND / 'build/test-results/verifySsoBffRuntime', 104), ('transfer', BACKEND / 'build/test-results/verifyGatewayTransferNativeFlow', 1), ('confirmation', BACKEND / 'build/test-results/verifyGatewayBrowserNativeFlow', 1), ('nativeLogin', BACKEND / 'build/test-results/verifyGatewayNativeFlow', 1)]:
        files, counts = reports(folder)
        assert counts['tests'] == expected, (label, counts)
        suites[label] = counts
        collected.extend((label, item) for item in files)
    sources = [pathlib.Path(__file__), ROOT / 'tools/gateway/browser-native-worker.mjs', BACKEND / 'laslog-core/src/main/resources/db/migration/V42__gateway_execution_subject_ownership.sql', BACKEND / 'integration-tests/src/test/java/org/las/log/gateway/admission/GatewayAdmissionIntegrationTest.java', BACKEND / 'integration-tests/src/test/java/org/las/log/gateway/GatewayCredentialsIntegrationTest.java', BACKEND / 'laslog-application/src/ssoRuntimeTest/java/org/las/log/platform/entry/EntryBffIntegrationTest.java', BACKEND / 'integration-tests/src/gatewayBrowserTest/java/org/las/log/gateway/binding/GatewayBrowserNativeFlowIntegrationTest.java', plugin / 'tools/w09-login/run_real_transfer.py']
    for source_root in ('laslog-core/src/main/java', 'laslog-application/src/main/java', 'laslog-application/src/browser/java'):
        root = BACKEND / source_root
        if not root.is_dir():
            raise FileNotFoundError(f'Required production Java source root is missing: {root}')
        sources.extend(root.rglob('*.java'))
    for pattern in ['laslog-core/src/main/java/org/las/log/gateway/execution/**/*.java', 'laslog-core/src/main/java/org/las/log/gateway/GatewayManagementService.java', 'laslog-core/src/main/java/org/las/log/gateway/infrastructure/GatewayMapper.java', 'laslog-core/src/main/resources/mybatis/gateway/*.xml', 'laslog-core/src/main/java/org/las/log/server/BanService.java', 'laslog-core/src/main/java/org/las/log/server/ServerLifecycleService.java', 'laslog-core/src/main/java/org/las/log/server/infrastructure/*Mapper.java', 'laslog-core/src/main/java/org/las/log/platform/governance/**/*.java', 'laslog-core/src/main/java/org/las/log/platform/visitor/**/*.java', 'laslog-application/src/main/java/org/las/log/gateway/**/*.java', 'laslog-application/src/browser/java/org/las/log/gateway/**/*.java', 'laslog-application/src/browser/java/org/las/log/server/**/*.java', 'laslog-application/src/browser/java/org/las/log/platform/**/*.java', 'laslog-application/src/browser/java/org/las/log/identity/**/*.java', 'laslog-application/src/browser/java/org/las/log/platform/governance/*Controller.java', 'laslog-application/src/browser/java/org/las/log/platform/visitor/*Controller.java', 'laslog-application/src/browser/java/org/las/log/identity/bff/BffRuntimeConfiguration.java']:
        sources.extend(BACKEND.glob(pattern))
    for pattern in ['app/utils/game-execution.ts', 'app/utils/bans.ts', 'app/utils/server-lifecycle.ts', 'app/utils/platform-access.ts', 'app/utils/visitor-assignments.ts', 'app/components/GameExecution*.vue', 'app/components/*Governance.vue', 'app/components/Server*Panel.vue', 'app/components/BanManagementPanel.vue', 'app/components/OwnBanPanel.vue', 'app/components/VisitorAssignmentPanel.vue', 'app/pages/workspace.vue', 'tests/unit/game-execution.spec.ts', 'tests/browser/platform-access.spec.ts', 'tests/browser/server-lifecycle.spec.ts', 'tests/browser/bans.spec.ts', 'tests/browser/visitor-assignments.spec.ts']:
        sources.extend((ROOT / 'front-end').glob(pattern))
    output = BACKEND / 'build/gateway-evidence' / ('w09-g-sources-' + str(time.time_ns()))
    output.mkdir(parents=True)
    hashes = {}
    for source in sorted(set(sources)):
        name = (pathlib.Path('LASVCPlugin') / source.relative_to(plugin) if source.is_relative_to(plugin)
                else source.relative_to(ROOT.parent)).as_posix()
        hashes[name] = digest(source)
        destination = output / 'sources' / name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
    for label, source in collected:
        destination = output / 'reports' / label / source.name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
    checks = sum(len(row['checks']) for row in value['results'])
    result = dict(passed=True, nativeModes=18, namedRuntimeChecks=checks, nativeEvidence=str(path), nativeEvidenceSha256=digest(path), sourceHashes=hashes, suites=suites, coreSha256=value['coreSha256'], isolatedPluginSha256=value['isolatedPluginSha256'], supportedProductionCommitReady=False, scope='Source-wide cumulative status and eight active-gameplay reduction origins;test-only OIDC/setup/provider;no proxy crash/latestness or production freshness acceptance')
    manifest = output / 'evidence.json'
    manifest.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(dict(report=str(manifest), nativeModes=18, namedRuntimeChecks=checks, suites=suites), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plugin-root', type=pathlib.Path, required=True)
    parser.add_argument('--native-evidence', type=pathlib.Path, required=True)
    args = parser.parse_args()
    main(args.plugin_root.resolve(strict=True), args.native_evidence)
