"""Historical proof capture for scheduled support expiry through online native/Paper closure and ACK."""
import argparse
import json
import pathlib
import re
import shutil
import time
import xml.etree.ElementTree as ET
from verify_execution_commands import ROOT, BACKEND, SECRET, digest, reports


MODES = {'entitlement-expiry', 'entitlement-overlap', 'visitor-expiry',
         'visitor-overlap', 'expiry-outage', 'expiry-batch'}


def native_report(task, prefix):
    folder = BACKEND / 'build/test-results' / task
    files, counts = reports(folder)
    assert counts['tests'] == 1, (task, counts)
    xml = files[0].read_text(encoding='utf-8')
    path = pathlib.Path(re.search(re.escape(prefix) + r'([^\r\n<]+)', xml).group(1))
    return path, json.loads(path.read_text()), files, counts


def main(plugin):
    path, value, expiry_xml, expiry_counts = native_report('verifyGatewayNaturalExpiry', 'W09_NATURAL_EXPIRY_EVIDENCE ')
    assert value['passed'] and value['supportedProductionCommitReady'] is False
    assert value['paperCleanShutdown'] and value['paperKeepaliveMismatch'] is False
    assert value['browser']['unsafe'] is False
    assert len(value['results']) == 6 and {row['mode'] for row in value['results']} == MODES
    delays = {}
    for row in value['results']:
        assert row['passed'] and row['failure'] is None and row['knownGap'] is None
        assert all(flag is True for flag in row['checks'].values()) and not row['proxyErrors']
        for name in ('actualGameplayBeforeNaturalDeadline', 'naturalDeadlineNotEarly',
                     'scheduledExpirySettledWithoutNewAdmission', 'dependentSourcesActuallyTerminal'):
            assert row['checks'][name]
        state = row['expiry']['afterPhysicalExecution']
        assert state['pending'] == 0 and state['physicalClosed'] and state['commands'] > 0
        assert len([operation for operation in row['httpOperations'] if operation['path'].endswith('/admissions')]) == 1
        if row['mode'].endswith('overlap'):
            assert row['checks']['remainingIndependentSupportPreservesGameplay']
            assert row['expiry']['afterFirstSource']['commands'] == 0
        if row['mode'] == 'expiry-outage':
            assert row['checks']['outageKeepsEstablishedGameplayAndPendingExpiry']
            assert row['expiry']['duringOutage']['pending'] > 0
            assert row['expiry']['duringOutage']['physicalClosed'] is False
        if row['mode'] == 'expiry-batch':
            assert row['checks']['backlogExceedingOneRowBatchEventuallyDrained']
        delay = row['expiry']['physicalCloseObservedSecondsAfterLastDeadline']
        assert delay >= 0
        delays[row['mode']] = delay
    core = digest(plugin / 'build/libs/LASVCPlugin-1.0-SNAPSHOT-all.jar')
    assert core == value['coreSha256']
    assert digest(path.parent / 'w09-real-login.jar') == value['isolatedPluginSha256']
    assert '23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0' in json.dumps(value['provenance'])
    for name in ('run_real_transfer.py', 'transfer-client.cjs'):
        assert digest(path.parent / 'sources/tools/w09-login' / name) == digest(plugin / 'tools/w09-login' / name)
    for evidence in [path, *path.parent.glob('*/evidence.json'), *path.parent.glob('*/proxy-output.log'), path.parent / 'paper/paper-output.log']:
        assert not SECRET.search(evidence.read_bytes()), 'Secret in evidence: ' + str(evidence)
    transfer_path, transfer, transfer_xml, transfer_counts = native_report('verifyGatewayTransferNativeFlow', 'W09_TRANSFER_NATIVE_EVIDENCE ')
    assert transfer['passed'] and len(transfer['results']) == 18 and transfer['coreSha256'] == core
    assert all(row['passed'] and all(row['checks'].values()) for row in transfer['results'])
    suites = {'naturalExpiry': expiry_counts, 'transfer': transfer_counts}
    collected = [('naturalExpiry', item) for item in expiry_xml] + [('transfer', item) for item in transfer_xml]
    for label, folder, expected in [('ordinaryRetained', BACKEND / 'build/test-results/test', 681),
                                    ('selectedBffRetained', BACKEND / 'build/test-results/verifySsoBffRuntime', 108)]:
        files, counts = reports(folder)
        assert counts['tests'] == expected, (label, counts)
        suites[label] = counts
        collected.extend((label, item) for item in files)
    output = BACKEND / 'build/gateway-evidence' / ('w09-i-natural-expiry-' + str(time.time_ns()))
    output.mkdir(parents=True)
    sources = [pathlib.Path(__file__), ROOT / 'tools/gateway/browser-native-worker.mjs', BACKEND / 'build.gradle.kts',
               BACKEND / 'config/access-expiry.yml.example',
               BACKEND / 'integration-tests/src/gatewayBrowserTest/java/org/las/log/gateway/binding/GatewayBrowserNativeFlowIntegrationTest.java',
               BACKEND / 'laslog-core/src/main/java/org/las/log/server/WhitelistEntitlementLifecycle.java',
               BACKEND / 'laslog-core/src/main/java/org/las/log/platform/visitor/VisitorAssignmentService.java',
               BACKEND / 'integration-tests/src/test/java/org/las/log/gateway/admission/GatewayAdmissionIntegrationTest.java',
               BACKEND / 'laslog-application/src/browser/java/org/las/log/server/WhitelistReviewRuntimeConfiguration.java',
               BACKEND / 'laslog-application/src/browser/java/org/las/log/platform/visitor/VisitorRuntimeConfiguration.java',
               BACKEND / 'laslog-core/src/main/resources/db/migration/V41__gateway_execution_commands.sql',
               plugin / 'tools/w09-login/run_real_transfer.py', plugin / 'tools/w09-login/transfer-client.cjs']
    for pattern in ('laslog-application/src/browser/java/org/las/log/server/*Expir*.java',
                    'laslog-application/src/browser/java/org/las/log/platform/visitor/VisitorExpiryScheduler.java',
                    'laslog-application/src/ssoRuntimeTest/java/org/las/log/server/*Expir*.java',
                    'laslog-application/src/ssoRuntimeTest/java/org/las/log/platform/visitor/VisitorExpirySchedulerTest.java'):
        sources.extend(BACKEND.glob(pattern))
    hashes = {}
    for source in sorted(set(sources)):
        name = (pathlib.Path('LASVCPlugin') / source.relative_to(plugin) if source.is_relative_to(plugin)
                else source.relative_to(ROOT.parent)).as_posix()
        hashes[name] = digest(source)
        destination = output / 'sources' / name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
    timestamps = {}
    for label, source in collected:
        destination = output / 'reports' / label / source.name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)
        timestamps[label + '/' + source.name] = ET.parse(source).getroot().get('timestamp')
    result = dict(passed=True, nativeEvidence=str(path), nativeEvidenceSha256=digest(path), nativeModes=6,
                  namedRuntimeChecks=sum(len(row['checks']) for row in value['results']), suites=suites,
                  reportTimestamps=timestamps, sourceHashes=hashes, coreSha256=core,
                  observedCloseSecondsAfterLastDeadline=delays,
                  transferRegression=dict(path=str(transfer_path), sha256=digest(transfer_path), modes=18,
                                          namedRuntimeChecks=sum(len(row['checks']) for row in transfer['results'])),
                  supportedProductionCommitReady=False,
                  scope='Local 100ms/batch1 scheduler evidence,not a production latency SLA;outage deadline unbounded;ordinary/BFF reports retained and build verified up-to-date')
    manifest = output / 'evidence.json'
    manifest.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(dict(report=str(manifest), modes=6, checks=result['namedRuntimeChecks'], delays=delays, suites=suites), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--plugin-root', type=pathlib.Path, required=True)
    main(parser.parse_args().plugin_root.resolve(strict=True))
