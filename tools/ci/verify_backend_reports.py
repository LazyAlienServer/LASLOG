#!/usr/bin/env python3
"""Require fresh, passing Gradle XML with the standard PostgreSQL suites present."""
import argparse
from pathlib import Path
import xml.etree.ElementTree as ET

# A real database sentinel for each standard Test task. Missing reports and any skips fail
# even when Gradle exits zero (e.g. @Testcontainers(disabledWithoutDocker = true)).
REQUIRED = {
    'test': 'org.las.log.FoundationDatabaseIntegrationTest',
    'verifySsoSessionAdapters': 'org.las.log.identity.session.sdk.CustodySdkBackChannelIntegrationTest',
    'verifySsoBffRuntime': 'org.las.log.identity.bff.BffRuntimeIntegrationTest',
    'verifyHostTool': 'org.las.log.platform.recovery.host.PlatformHostContextIntegrationTest',
    'verifyApplicationStartup': 'org.las.log.distribution.ApplicationDistributionTest',
}
COUNTS = ('tests', 'failures', 'errors', 'skipped')


def verify(root):
    total = 0
    for task, sentinel in REQUIRED.items():
        reports = sorted((root / task).glob('TEST-*.xml'))
        if not (root / task / f'TEST-{sentinel}.xml').is_file():
            raise ValueError(f'{task}: required PostgreSQL suite {sentinel} is missing')
        count = 0
        for report in reports:
            suite = ET.parse(report).getroot()
            tests, failures, errors, skipped = [int(suite.attrib[field]) for field in COUNTS]
            cases = suite.findall('testcase')
            if (suite.tag != 'testsuite' or suite.get('name') != report.name[5:-4] or tests <= 0
                    or tests != len(cases) or failures or errors or skipped
                    or any(test.find(tag) is not None for test in cases for tag in ('failure', 'error', 'skipped'))):
                raise ValueError(f'{task}/{report.name}: invalid, empty, failed, or skipped tests '
                                 f'(tests={tests}, failures={failures}, errors={errors}, skipped={skipped})')
            count += tests
        print(f'{task}: {count} executed tests; required PostgreSQL suite passed; no failures, errors, or skips')
        total += count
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
