#!/usr/bin/env python3
"""Reject empty, skipped or failed Vitest and Playwright JUnit reports."""
import argparse
from pathlib import Path
import xml.etree.ElementTree as ET


def verify(path):
    root = ET.parse(path).getroot()
    suites = root.findall('testsuite')
    if root.tag != 'testsuites' or not suites:
        raise ValueError(f'{path.name}: no suites')
    total = 0
    for suite in suites:
        cases = suite.findall('testcase')
        if (not cases or int(suite.attrib['tests']) != len(cases)
                or any(int(suite.get(key, '0')) for key in ('skipped', 'failures', 'errors'))
                or any(case.find(tag) is not None for case in cases for tag in ('skipped', 'failure', 'error'))):
            raise ValueError(f'{path.name}: empty, inconsistent, failed or skipped suite')
        total += len(cases)
    if int(root.attrib['tests']) != total:
        raise ValueError(f'{path.name}: inconsistent test total')
    print(f'{path.name}: {total} executed tests in {len(suites)} suites; no failures, errors or skips')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('unit', type=Path)
    parser.add_argument('static', type=Path)
    parser.add_argument('dev', type=Path)
    args = parser.parse_args()
    try:
        for path in (args.unit, args.static, args.dev):
            verify(path)
    except (OSError, KeyError, ValueError, ET.ParseError) as failure:
        parser.exit(1, f'Frontend report gate failed: {failure}\n')
