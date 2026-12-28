#!/usr/bin/env python3
"""Require fresh, passing Gradle XML for the standard or COMMUNITY verification."""
import argparse
import os
from pathlib import Path
import re
import xml.etree.ElementTree as ET

# Gradle's standard Test tasks; COMMUNITY is verified separately below.
# Each source set requires reports for its *Test.java classes. The minimum number of
# suites that directly create a PostgreSQL container prevents source removal from
# silently weakening the gate. Suites inheriting a fixture still require reports.
SOURCES = {
    'test': (('laslog-core/src/unitTest', 0), ('integration-tests/src/test', 34)),
    'verifySsoSessionAdapters': (('laslog-application/src/ssoAdapterTest', 3),),
    'verifySsoBffRuntime': (('laslog-application/src/ssoRuntimeTest', 7),),
    'verifyHostTool': (('laslog-host-tool/src/hostToolTest', 1),),
    'verifyApplicationStartup': (('integration-tests/src/distributionTest', 1),),
}
COMMUNITY_SOURCES = {'verifyHumanBrowserFlow': (('integration-tests/src/humanBrowserTest', 1),)}
SERVER = Path(__file__).resolve().parents[2] / 'back-end' / 'laslog-server'
PG_CONTAINER = re.compile(r'\bnew\s+PostgreSQLContainer\s*<')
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


def expected_suites(task, sources):
    expected = set()
    for source, minimum_postgres in sources:
        base = SERVER / source / 'java'
        classes = list(base.rglob('*Test.java'))
        if not classes:
            raise ValueError(f'{task}: no test classes in {source}')
        if minimum_postgres:
            postgres = sum(bool(PG_CONTAINER.search(path.read_text('utf-8'))) for path in classes)
            if postgres < minimum_postgres:
                raise ValueError(f'{task}: {source} requires at least {minimum_postgres} PostgreSQL suites; '
                                 f'found {postgres}')
        expected.update('.'.join(path.relative_to(base).with_suffix('').parts) for path in classes)
    return expected


def verify(root, sources=SOURCES):
    total = 0
    annotations = 10 if os.environ.get('GITHUB_ACTIONS') == 'true' else 0
    problems = []
    for task, inputs in sources.items():
        reports = sorted((root / task).glob('TEST-*.xml'))
        missing = expected_suites(task, inputs) - {report.name[5:-4] for report in reports}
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
            print(f'{task}: {count} executed tests; all required suites present; no failures, errors, or skips')
        total += count
    if problems:
        raise ValueError('; '.join(problems))
    print(f'Backend report gate passed: {total} executed tests')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('test_results', type=Path)
    parser.add_argument('--community-only', action='store_true', help='require the explicit COMMUNITY suite report only')
    args = parser.parse_args()
    try:
        verify(args.test_results, COMMUNITY_SOURCES if args.community_only else SOURCES)
    except (OSError, KeyError, ValueError, ET.ParseError) as failure:
        parser.exit(1, f'Backend report gate failed: {failure}\n')


if __name__ == '__main__':
    main()
