"""Emit the exact V94 review evidence from an isolated, restored pre-V94 copy."""

import argparse
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]
MIGRATION = ROOT / ('back-end/laslog-server/laslog-core/src/main/resources/'
                    'db/migration/V94__fixed_project_policy.sql')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--service', required=True, help='Offline PostgreSQL service entry')
    service = parser.parse_args().service
    if not re.fullmatch(r'[A-Za-z0-9_][A-Za-z0-9_-]{0,63}', service):
        parser.error('invalid service entry name')
    text = MIGRATION.read_text(encoding='utf-8')
    sql = text.split('-- BEGIN FIXED PROJECT POLICY REVIEW QUERY\n', 1)[1].split(
        '\n-- END FIXED PROJECT POLICY REVIEW QUERY', 1)[0]
    return subprocess.run(
        ['psql', '-X', '-q', '-v', 'ON_ERROR_STOP=1', '--csv', '-d', 'service=' + service],
        input='BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;\nSET LOCAL TIME ZONE \'UTC\';\n'
              + sql + ';\nROLLBACK;\n', text=True, check=False).returncode


if __name__ == '__main__':
    raise SystemExit(main())
