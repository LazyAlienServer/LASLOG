"""Emit V94 review evidence from an offline restored copy using the verified release bundle."""

import argparse
from pathlib import Path
import re
import subprocess
import sys
from zipfile import BadZipFile, ZipFile

ROOT = Path(__file__).resolve().parents[2]
CORE = ROOT / 'backend/laslog-server-@LASLOG_VERSION@-core.jar'
MIGRATION = 'db/migration/V94__fixed_project_policy.sql'
BEGIN_MARKER = b'-- BEGIN FIXED PROJECT POLICY REVIEW QUERY'
END_MARKER = b'-- END FIXED PROJECT POLICY REVIEW QUERY'
REVIEW_SESSION = b"""\
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL search_path = pg_catalog;
SET LOCAL TIME ZONE 'UTC';
DO $review$
BEGIN
    IF (SELECT success AND version IN ('92', '93') FROM public.flyway_schema_history
        ORDER BY installed_rank DESC LIMIT 1) IS DISTINCT FROM true THEN
        RAISE EXCEPTION 'V94 review requires an isolated V92 or V93 business database';
    END IF;
END
$review$;
"""


def review_query():
    with ZipFile(CORE) as core:
        entries = [entry for entry in core.infolist() if entry.filename == MIGRATION]
        if len(entries) != 1 or entries[0].is_dir():
            raise ValueError('Expected one V94 migration in the verified core JAR.')
        lines = core.read(entries[0]).splitlines()
    if lines.count(BEGIN_MARKER) != 1 or lines.count(END_MARKER) != 1:
        raise ValueError('Expected one V94 review query in the packaged migration.')
    start, end = lines.index(BEGIN_MARKER), lines.index(END_MARKER)
    if end <= start + 1:
        raise ValueError('Invalid V94 review query boundaries.')
    return b'\n'.join(lines[start + 1:end])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--service', required=True, help='Offline PostgreSQL service entry')
    service = parser.parse_args().service
    if not re.fullmatch(r'[A-Za-z0-9_][A-Za-z0-9_-]{0,63}', service):
        parser.error('invalid service entry name')
    try:
        subprocess.run(
            [sys.executable, '-E', '-s', '-B', '-X', 'utf8', str(ROOT / 'deploy/laslog.py'), 'verify'],
            stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, check=True)
        return subprocess.run(
            ['psql', '-X', '-q', '-w', '-v', 'ON_ERROR_STOP=1', '--csv', '-d', 'service=' + service],
            input=REVIEW_SESSION + review_query() + b';\nROLLBACK;\n', check=False).returncode
    except (OSError, ValueError, BadZipFile, subprocess.CalledProcessError) as failure:
        parser.exit(1, f'V94 review did not complete: {failure}\n')


if __name__ == '__main__':
    raise SystemExit(main())
