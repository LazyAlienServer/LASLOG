#!/usr/bin/env python3
"""Require fresh, passing Gradle XML with the standard PostgreSQL suites present."""
import argparse
import os
from pathlib import Path
import re
import xml.etree.ElementTree as ET

# Real database sentinels for standard Test tasks. Missing reports and any skips fail
# even when Gradle exits zero (e.g. @Testcontainers(disabledWithoutDocker = true)).
REQUIRED = {
    'test': (
        'org.las.log.FoundationDatabaseIntegrationTest',
        'org.las.log.identity.session.TokenSnapshotCipherTest',
    ),
    'verifySsoSessionAdapters': (
        'org.las.log.identity.session.sdk.CustodySdkBackChannelIntegrationTest',
        'org.las.log.identity.session.sdk.CustodySdkSessionIntegrationTest',
        'org.las.log.identity.session.sdk.CustodySdkRevocationIntegrationTest',
    ),
    'verifySsoBffRuntime': (
        'org.las.log.identity.bff.BffRuntimeIntegrationTest',
        'org.las.log.identity.bff.IndependentBffRuntimeIntegrationTest',
    ),
    'verifyHostTool': ('org.las.log.platform.recovery.host.PlatformHostContextIntegrationTest',),
    'verifyApplicationStartup': ('org.las.log.distribution.ApplicationDistributionTest',),
}
# :test runs both source sets. The optional real browser/gateway suites are separate.
SOURCES = {
    'test': ('laslog-core/src/unitTest', 'integration-tests/src/test'),
    'verifySsoSessionAdapters': ('laslog-application/src/ssoAdapterTest',),
    'verifySsoBffRuntime': ('laslog-application/src/ssoRuntimeTest',),
    'verifyHostTool': ('laslog-host-tool/src/hostToolTest',),
    'verifyApplicationStartup': ('integration-tests/src/distributionTest',),
}
SERVER = Path(__file__).resolve().parents[2] / 'back-end' / 'laslog-server'
COUNTS = ('tests', 'failures', 'errors', 'skipped')


def annotate_failures(task, cases, remaining):
    # Never publish messages, display names, parameter values or captured output.
    for case in cases:
        problem = next((p.tag for p in case if p.tag in ('failure', 'error', 'skipped')), None)
        if not problem:
            continue
        suite = case.get('classname', '')
        if not re.fullmatch(r'org\.las\.log\.[\w.$]+', suite):
            suite = 'unidentified suite'
        method = re.match(r'[A-Za-z_$][\w$]*(?=\()', case.get('name', ''))
        location = f'{suite}.{method[0]}' if method else suite
        print(f'::error title=Backend {problem}::{task}: {location}', flush=True)
        remaining -= 1
        if remaining == 0:
            break
    return remaining


def expected_suites(task):
    expected = set(REQUIRED[task])
    for source in SOURCES[task]:
        base = SERVER / source / 'java'
        suites = {'.'.join(path.relative_to(base).with_suffix('').parts) for path in base.rglob('*Test.java')}
        if not suites:
            raise ValueError(f'{task}: no test classes in {source}')
        expected.update(suites)
    return expected


def verify(root):
    total = 0
    annotations = 10 if os.environ.get('GITHUB_ACTIONS') == 'true' else 0
    problems = []
    for task in SOURCES:
        reports = sorted((root / task).glob('TEST-*.xml'))
        missing = expected_suites(task) - {report.name[5:-4] for report in reports}
        for suite in sorted(missing):
            problems.append(f'{task}: required suite {suite} is missing')
        count = 0
        invalid = False
        for report in reports:
            suite = ET.parse(report).getroot()
            tests, failures, errors, skipped = [int(suite.attrib[field]) for field in COUNTS]
            cases = suite.findall('testcase')
            if (suite.tag != 'testsuite' or suite.get('name') != report.name[5:-4] or tests <= 0
                    or tests != len(cases) or failures or errors or skipped
                    or any(test.find(tag) is not None for test in cases for tag in ('failure', 'error', 'skipped'))):
                invalid = True
                if annotations:
                    annotations = annotate_failures(task, cases, annotations)
                problems.append(f'{task}/{report.name}: invalid, empty, failed, or skipped tests '
                                f'(tests={tests}, failures={failures}, errors={errors}, skipped={skipped})')
            count += tests
        if not invalid and not missing:
            print(f'{task}: {count} executed tests; all standard suites present; no failures, errors, or skips')
        total += count
    if problems:
        raise ValueError('; '.join(problems))
    print(f'Backend report gate passed: {total} executed tests')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('test_results', type=Path)
    args = parser.parse_args()
    try:
        verify(args.test_results)
    except (OSError, KeyError, ValueError, ET.ParseError) as failure:
        parser.exit(1, f'Backend report gate failed: {failure}\n')


if __name__ == '__main__':
    main()
