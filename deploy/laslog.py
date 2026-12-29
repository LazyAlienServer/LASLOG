#!/usr/bin/env python3
"""LASLOG single-host Linux setup. Run from the verified bundle, not the web root."""
import argparse
import base64
import configparser
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys
from urllib.parse import urlsplit
from uuid import UUID, uuid4
from zipfile import BadZipFile, ZipFile

sys.dont_write_bytecode = True
from database import laslog_db as db
from database.laslog_db import Blocked, require

ROOT = Path(__file__).resolve().parents[1]
VERSION = '@LASLOG_VERSION@'
HOST = ROOT / f'backend/laslog-server-{VERSION}-host-tool.jar'
APPLICATION = ROOT / f'backend/laslog-server-{VERSION}.jar'
CREDIT_REVIEW = ROOT / 'tools/community-preflight/work-credit-v103.sql'
STAGE_SOURCES = {93: 88, 94: 93, 102: 94, 105: 102}
ENDPOINTS = {'AUTHORIZATION_URI': '/oauth2/authorize', 'TOKEN_URI': '/oauth2/token',
             'JWK_SET_URI': '/oauth2/jwks', 'END_SESSION_URI': '/connect/logout',
             'REVOCATION_URI': '/oauth2/revoke', 'ACCESS_QUERY_BASE_URI': ''}
SSO_KEYS = set(ENDPOINTS) | {'PUBLIC_ORIGIN', 'ISSUER', 'CLIENT_ID', 'CLIENT_SECRET', 'SCOPES',
    'SESSION_IDLE_TIMEOUT', 'SESSION_ABSOLUTE_TIMEOUT', 'REVOCATION_SYNC_CLIENT_ID',
    'REVOCATION_SYNC_CLIENT_SECRET', 'REVOCATION_SYNC_SECURITY_EPOCH', 'ACCESS_ENABLED',
    'ACCESS_CLIENT_ID', 'ACCESS_CLIENT_SECRET'}


def check_package():
    files = set()
    for line in (ROOT / 'SHA256SUMS').read_text('utf-8').splitlines():
        digest, relative = line.split('  ', 1)
        path = ROOT / relative
        require(path.is_file() and path.resolve() == path and path.is_relative_to(ROOT)
                and path.relative_to(ROOT).as_posix() == relative and relative not in files,
                'Missing, duplicate or linked release file.')
        with path.open('rb') as stream:
            require(hashlib.file_digest(stream, 'sha256').hexdigest() == digest, 'Release checksum mismatch.')
        files.add(relative)
    require({'web-dist/index.html', 'deploy/laslog.py', 'deploy/database/laslog_db.py',
             'deploy/database/provision.py', 'deploy/host-files.toml', 'deploy/configure.toml', 'deploy/website.py',
             'tools/community-preflight/fixed-project-policy-review.py',
             CREDIT_REVIEW.relative_to(ROOT).as_posix(),
             'provenance/release.json', 'backend/' + APPLICATION.name,
             'backend/' + HOST.name, 'backend/' + db.CORE.name} <= files,
            'Incomplete delivery. Do not mix release directories.')
    for folder in ('backend', 'web-dist', 'config', 'deploy', 'tools', 'guide', 'provenance'):
        for path in (ROOT / folder).rglob('*'):
            require(not path.is_symlink() and (path.is_dir() or path.relative_to(ROOT).as_posix() in files),
                    'Unexpected file in the installation. Use a clean extraction.')
    receipt = json.loads((ROOT / 'provenance/release.json').read_bytes())
    require(receipt['version'] == VERSION and receipt['starterVersion'] == '@SDK_VERSION@', 'Wrong release or SDK.')


def private(path, directory=False):
    require(path.is_absolute() and path.resolve(strict=True) == path and not path.is_relative_to(ROOT),
            'Use canonical absolute paths outside the delivery tree, without symbolic links.')
    require(not any((p / '.git').exists() for p in (path, *path.parents)), 'Keep private material outside Git.')
    require(path.is_dir() if directory else path.is_file(), 'Invalid private input type.')
    info = path.stat()
    require(info.st_uid == os.geteuid() and info.st_mode & 0o777 == (0o700 if directory else 0o600),
            'Use the deployment account and private 0700 directories / 0600 files.')
    if not directory:
        require(info.st_nlink == 1 and info.st_size <= 65536, 'Expected a small private file, not a hard link.')


def unique(pairs):
    data = dict(pairs)
    require(len(data) == len(pairs), 'Duplicate JSON field.')
    return data


def read_map(path):
    private(path)
    data = json.loads(path.read_bytes(), object_pairs_hook=unique)
    require(isinstance(data, dict), 'Expected a private JSON object.')
    return data


def text(value, limit=512):
    require(isinstance(value, str) and re.fullmatch(r'[!-~]+', value) and len(value) <= limit
            and '${' not in value and '#{' not in value, 'Invalid, empty or interpolated configuration value.')
    return value


def registration(path):
    data = read_map(path)
    require(data.keys() == {'LASLOG_SSO_' + k for k in SSO_KEYS},
            'Require the exact SSO handoff including approved service access, not a registration plan.')
    cfg = {k: text(data['LASLOG_SSO_' + k], 4096 if k == 'CLIENT_SECRET' else 512) for k in SSO_KEYS}
    for name in ('ISSUER', 'PUBLIC_ORIGIN'):
        value = cfg[name]
        uri = urlsplit(value)
        require(re.fullmatch(r'https://[a-z0-9.-]+(?::[1-9][0-9]{0,4})?', value)
                and len(uri.hostname) <= 253 and '.' in uri.hostname and uri.port != 443
                and all(re.fullmatch(r'[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?', s)
                        for s in uri.hostname.split('.')), 'Expected a canonical HTTPS origin without a path.')
    require(urlsplit(cfg['ISSUER']).hostname != urlsplit(cfg['PUBLIC_ORIGIN']).hostname,
            'Use separate identity and community hostnames.')
    require(all(cfg[key] == cfg['ISSUER'] + suffix for key, suffix in ENDPOINTS.items())
            and cfg['SCOPES'] == 'openid,profile' and cfg['ACCESS_ENABLED'] == 'true',
            'SSO origin, registered endpoints, scopes or service access do not match.')
    ids = [cfg[p + 'CLIENT_ID'] for p in ('', 'ACCESS_', 'REVOCATION_SYNC_')]
    creds = [cfg[p + 'CLIENT_SECRET'] for p in ('', 'ACCESS_', 'REVOCATION_SYNC_')]
    require(len(set(i.lower() for i in ids)) == len(set(creds)) == 3 and len(creds[2]) >= 32
            and all(re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9._-]{2,99}', i) for i in ids[:2])
            and re.fullmatch(r'[a-z0-9][a-z0-9-]{0,63}', ids[2])
            and re.fullmatch(r'[A-Za-z0-9._~-]{1,64}', cfg['REVOCATION_SYNC_SECURITY_EPOCH']),
            'Verify distinct SSO registrations, secrets and independently confirmed epoch.')
    idle = re.fullmatch(r'PT([1-9][0-9]{0,6})S', cfg['SESSION_IDLE_TIMEOUT'])
    absolute = re.fullmatch(r'P([1-9][0-9]?)D', cfg['SESSION_ABSOLUTE_TIMEOUT'])
    require(idle and absolute and int(idle[1]) <= int(absolute[1]) * 86400 <= 90 * 86400,
            'Check idle seconds and issuer-approved absolute days (1–90).')
    return cfg


def passfile_prefix(profile):
    return ':'.join([profile['host'].replace(':', r'\:'), profile['port'], profile['dbname'], profile['user']]) + ':'


def exact_password(profile):
    # Use the same exact service/password tuple as psql; wildcard matches are not supported.
    require('passfile' in profile, 'Each service requires its own explicit passfile path.')
    path = Path(profile['passfile'])
    private(path)
    key = passfile_prefix(profile)
    lines = [s for s in path.read_text('utf-8').splitlines() if s and not s.startswith('#')]
    require(len(lines) == 1 and lines[0].startswith(key),
            'Use one exact pgpass line per service (no wildcard or shared file).')
    raw = lines[0][len(key):]
    require(re.fullmatch(r'(?:[^:\\]|\\[:\\])+', raw), 'Use pgpass escaping for colon and backslash.')
    return re.sub(r'\\([:\\])', r'\1', raw)


def database_settings(profile):
    host = profile['host']
    hostname = '[::1]' if host == '::1' else host
    return {'url': f"jdbc:postgresql://{hostname}:{profile['port']}/{profile['dbname']}",
            'username': profile['user'], 'password': text(exact_password(profile))}


def make_settings(cfg, business, ledger, ledger_id, store, store_id, key):
    access = {'enabled': True, 'issuer': cfg['ISSUER'], 'query-base-uri': cfg['ACCESS_QUERY_BASE_URI'],
              'client-id': cfg['ACCESS_CLIENT_ID'], 'client-secret': cfg['ACCESS_CLIENT_SECRET']}
    custody = {'active-key-id': 'current', 'token-keys': {'current': key}}
    host = {'spring': {'datasource': business}, 'laslog': {'host-tool': {'enabled': True},
            'sso': {'access': access, 'security-state': {**custody, 'enabled': False}}}}
    login = {name.lower().replace('_', '-'): cfg[name] for name in sorted(SSO_KEYS)
             if not name.startswith(('ACCESS_', 'SESSION_', 'REVOCATION_SYNC_'))}
    login.update({'enabled': True, 'access': access,
        'session': {'idle-timeout': cfg['SESSION_IDLE_TIMEOUT'], 'absolute-timeout': cfg['SESSION_ABSOLUTE_TIMEOUT']},
        'security-state': {**custody, 'enabled': True}, 'backchannel': {'enabled': True},
        'revocation-sync': {'client-id': cfg['REVOCATION_SYNC_CLIENT_ID'],
            'client-secret': cfg['REVOCATION_SYNC_CLIENT_SECRET'], 'security-epoch': cfg['REVOCATION_SYNC_SECURITY_EPOCH']},
        'revocation': {'enabled': True}, 'reconciliation': {'enabled': True}})
    # Import the application-owned policy only for a managed site, never for the host tool.
    application = {'spring': {'config': {'import': 'classpath:laslog-site.yml'}, 'datasource': business},
        'server': {'address': '127.0.0.1', 'port': 8090, 'forward-headers-strategy': 'native',
                   'tomcat': {'remoteip': {'internal-proxies': '127[.]0[.]0[.]1', 'protocol-header': 'X-Forwarded-Proto'}}},
        'laslog': {'sso': login, 'onboarding': {'enabled': True},
                   'server-deletion': {'enabled': True, 'ledger': {**ledger, 'id': ledger_id}},
                   'work': {'storage': {'root': str(store), 'id': store_id}}}}
    return {'application.yml': application, 'host-tool.yml': host}


def storage_marker(store):
    marker = store / '.laslog-store-id'
    require(not marker.is_symlink() and marker.is_file() and marker.stat().st_size == 37,
            'Missing or invalid private storage identity marker.')
    value = marker.read_bytes().decode('ascii')
    key = UUID(value[:-1])
    require(key.int != 0 and value == str(key) + '\n', 'Invalid private storage identity marker.')
    return str(key)


def approval(args):
    if not args.approval_stdin:
        return '', ''
    require(args.target == 94, 'Approval is accepted only for the V94 hop.')
    require(not sys.stdin.isatty(), 'Provide protected V94 approval JSON on stdin; do not paste it into a terminal.')
    raw = sys.stdin.buffer.read(1025)
    require(len(raw) <= 1024, 'V94 approval JSON exceeds the input limit.')
    data = json.loads(raw, object_pairs_hook=unique)
    require(isinstance(data, dict) and data.keys() == {'digest', 'case'}
            and all(isinstance(value, str) for value in data.values())
            and re.fullmatch(r'[0-9a-f]{64}', data['digest'])
            and re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}', data['case']),
            'Provide a lowercase SHA-256 digest and the exact restricted case reference.')
    return data['digest'], data['case']


def check_upgrade_state(pg, scripts, args, expected, store_id):
    version, checkpoint, head = db.inspect(pg, scripts, args.ledger_id)
    require(version == expected, f'This hop requires official V{expected} history; found '
            f'{"V" + str(version) if version else "an empty business database"}.')
    require(checkpoint == [args.ledger_id, head],
            'Staged upgrade requires the current independent ledger head to be fully replayed; follow recovery first.')
    target, identity = pg.read(db.BUSINESS, db.TARGET + db.STORE_ID)
    pg.verify_target(db.BUSINESS, target)
    require(identity == store_id, 'The private storage volume does not match the business database.')


def require_clear_credit_review(pg):
    # The bundled report emits one Boolean here, with no identifiers or per-principal arrays.
    rows = pg.query(db.BUSINESS, '\\set laslog_upgrade_gate 1\n' + CREDIT_REVIEW.read_text('utf-8'))
    require(len(rows) == 1 and type(rows[0]) is bool,
            'V103 review output is incomplete; keep V102 and check the isolated target.')
    require(rows[0],
            'V103 review has unresolved findings; keep V102 and review work-credit-v103.sql offline.')


def upgrade_stage(args):
    require(os.geteuid() != 0, 'Use the non-root deployment account for offline upgrades.')
    digest, case = approval(args)
    private(args.service_file)
    private(args.storage, directory=True)
    db.check_ledger_uuid(args.ledger_id)
    scripts = db.approved_files()
    core_entry = 'BOOT-INF/lib/' + db.CORE.name
    with ZipFile(APPLICATION) as app, db.CORE.open('rb') as core:
        entries = [member for member in app.infolist() if member.filename == core_entry]
        require(len(entries) == 1 and not entries[0].is_dir(), 'Expected one embedded core in the application JAR.')
        with app.open(entries[0]) as embedded:
            require(hashlib.file_digest(embedded, 'sha256').digest() == hashlib.file_digest(core, 'sha256').digest(),
                    'Application and reviewed migration inventory do not belong to the same release.')
    pg = db.Postgres(args)
    business = database_settings(pg.profiles[db.BUSINESS])
    database_settings(pg.profiles[db.LEDGER])
    store_id = storage_marker(args.storage)
    source = STAGE_SOURCES[args.target]
    check_upgrade_state(pg, scripts, args, source, store_id)
    if args.target == 105:
        require_clear_credit_review(pg)

    # Release-owned boot JAR and fixed target; the exact business tuple and one-shot approval
    # go only over a private pipe. Do not inherit Java/Spring/Flyway configuration or log JDBC output.
    result = subprocess.run(['java', '-jar', str(APPLICATION), '--offline-community-upgrade', str(args.target)],
                            input='\n'.join((business['url'], business['username'], business['password'],
                                            digest, case, '')).encode('ascii'),
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                            env={'PATH': os.environ.get('PATH', os.defpath)}, cwd=ROOT, check=False)
    if result.returncode:
        guidance = {94: ' Verify V94 blockers and the exact current approved digest and case.',
                    105: ' Recheck V103 attribution findings and expiry.'}.get(args.target, '')
        raise Blocked('The packaged Flyway hop did not complete. Keep writers fenced and inspect the isolated history '
                      'before retrying.' + guidance)
    check_upgrade_state(pg, scripts, args, args.target, store_id)
    print(f'UPGRADE_STAGE_OK V{source}->V{args.target}; no application or workers started.')


def prepare(args):
    private(args.service_file)
    cfg = registration(args.handoff)
    db.check_ledger_uuid(args.ledger_id)
    store, target = args.storage, args.config
    private(store, True)
    require(target.is_absolute() and target.resolve() == target and target.name not in ('', '.', '..')
            and not store.is_relative_to(target) and not target.is_relative_to(store)
            and re.fullmatch(r'/[A-Za-z0-9._/-]+', str(store)), 'Storage and configuration must be separate.')
    pg = db.Postgres(args)
    business = database_settings(pg.profiles[db.BUSINESS])
    ledger = database_settings(pg.profiles[db.LEDGER])
    require(len({business['password'], ledger['password'], cfg['CLIENT_SECRET'], cfg['ACCESS_CLIENT_SECRET'],
                 cfg['REVOCATION_SYNC_CLIENT_SECRET']}) == 5, 'Database and SSO secrets must all be distinct.')
    scripts = db.approved_files()
    version, checkpoint, head = db.inspect(pg, scripts, args.ledger_id)
    fresh = args.command == 'init'
    if not fresh:
        require((args.mode == 'first-start') == (version == 0),
                'Wrong preflight mode: first-start requires an empty business DB; upgrade requires existing history.')
        require(not version or version == max(scripts),
                'Managed startup requires a completed staged upgrade for an existing site. Run upgrade-stage offline.')
    if fresh:
        private(target.parent, True)
        require(not version and head == 0 and not any(store.iterdir()), 'New installation requires empty storage and databases.')
        require(not target.exists() and not target.is_symlink(), 'Refusing to overwrite an existing installation.')
        store_id = str(uuid4())
        key = base64.b64encode(secrets.token_bytes(32)).decode('ascii')
    else:
        private(target, True)
        current = read_map(target / 'application.yml')['laslog']
        store_id = current['work']['storage']['id']
        require(str(UUID(store_id)) == store_id, 'Invalid storage UUID.')
        key = current['sso']['security-state']['token-keys']['current']
        require(len(base64.b64decode(key, validate=True)) == 32, 'Invalid custody key.')
        if not version:
            require(not any(store.iterdir()), 'Unregistered populated volume; do not initialize.')
        else:
            require(storage_marker(store) == store_id, 'Wrong private storage volume.')
            target_info, identity, streams = pg.read(db.BUSINESS, db.TARGET + db.STORE_ID + '''
SELECT coalesce(json_agg(json_build_array(issuer,recipient,epoch,fence)), '[]') FROM laslog.formal_streams;
''')
            pg.verify_target(db.BUSINESS, target_info)
            require(identity == store_id and checkpoint == [args.ledger_id, head],
                    'Storage identity or replay checkpoint mismatch; use the isolated recovery procedure.')
            require([cfg['ISSUER'], cfg['CLIENT_ID'], cfg['REVOCATION_SYNC_SECURITY_EPOCH'], None] in streams,
                    'Missing, fenced or mismatched login scope; do not reset a cursor or epoch.')
    settings = make_settings(cfg, business, ledger, args.ledger_id, store, store_id, key)
    if fresh:
        target.mkdir(mode=0o700)
        try:
            for name, document in settings.items():
                # JSON is a YAML subset. Use literal strings, not shell interpolation.
                with (target / name).open('x', encoding='utf-8') as file:
                    json.dump(document, file, indent=2)
                    file.write('\n')
        except BaseException:
            shutil.rmtree(target)
            raise
        print('Created private website and host settings. Back up the keyring and storage identity before startup.')
    else:
        for name, expected in settings.items():
            require(read_map(target / name) == expected, f'{name} differs from the managed site profile. Review manually.')
        print('Site profile matches the supplied inputs. No changes made. Not proof of remote eligibility or recovery.')


def health(port):
    for probe in ('liveness', 'readiness'):
        conn = http.client.HTTPConnection('127.0.0.1', port, timeout=5)
        try:
            conn.request('GET', '/actuator/health/' + probe)
            response = conn.getresponse()
            require(response.status == 200 and json.loads(response.read(16384))['status'] == 'UP',
                    f'{probe} is not UP. Keep ingress closed.')
            print(f'{probe}: UP')
        finally:
            conn.close()


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    commands = cli.add_subparsers(dest='command', required=True)
    commands.add_parser('verify')
    commands.add_parser('health').add_argument('--port', type=int, default=8090)
    for mode in ('init', 'preflight'):
        sub = commands.add_parser(mode)
        for name in ('config', 'storage', 'handoff', 'service-file', 'psql'):
            sub.add_argument('--' + name, type=Path, required=True)
        sub.add_argument('--ledger-id', required=True)
        if mode == 'init':
            sub.add_argument('--confirm', choices=['new-site'], required=True)
        else:
            sub.add_argument('--mode', choices=['first-start', 'upgrade'], required=True)
    stage = commands.add_parser('upgrade-stage', allow_abbrev=False,
                                help='Apply one fixed community schema hop offline; do not start the application.')
    stage.add_argument('--target', type=int, choices=STAGE_SOURCES, required=True)
    for name in ('storage', 'service-file', 'psql'):
        stage.add_argument('--' + name, type=Path, required=True)
    stage.add_argument('--ledger-id', required=True)
    stage.add_argument('--approval-stdin', action='store_true', help='Read protected V94 approval JSON from stdin.')
    host = commands.add_parser('host')
    host.add_argument('--config', type=Path, required=True)
    host.add_argument('action', choices=['bootstrap', 'recovery', 'confirm', 'confirm-operation', 'close'])
    host.add_argument('reference', nargs='?', type=UUID)
    args = cli.parse_args()
    try:
        if args.command == 'health':
            require(1 <= args.port <= 65535, 'Invalid health port.')
            health(args.port)
            return 0
        check_package()
        if args.command == 'verify':
            print('Release files match the package manifest. Verify the external ZIP checksum separately.')
            return 0
        require(sys.platform == 'linux', 'Configuration and operator helper require Linux.')
        os.umask(0o077)
        if args.command == 'host':
            private(args.config, True)
            config = args.config / 'host-tool.yml'
            private(config)
            issue = args.action in ('bootstrap', 'recovery')
            require(issue == (args.reference is None), 'Supply a reference only for confirmation or close.')
            require(sys.stdin.isatty() and sys.stdout.isatty() and sys.stderr.isatty(), 'Use a real, authorized host console.')
            environment = {k: v for k, v in os.environ.items() if k in ('PATH', 'JAVA_HOME', 'LANG', 'LASLOG_HOST_AUDIT_PATH')}
            environment['SPRING_CONFIG_ADDITIONAL_LOCATION'] = config.as_uri()
            command = ['issue', args.action.upper()] if issue else [args.action, str(args.reference)]
            return subprocess.call(['java', '-jar', HOST, *command], env=environment, cwd=ROOT)
        if args.command == 'upgrade-stage':
            upgrade_stage(args)
        else:
            prepare(args)
        return 0
    except Blocked as error:
        print('BLOCKED:', error, file=sys.stderr)
    except (OSError, KeyError, TypeError, ValueError, AttributeError, BadZipFile, configparser.Error,
            subprocess.SubprocessError, http.client.HTTPException):
        print('BLOCKED: Check the package, private settings, database tools and local service. Values withheld.', file=sys.stderr)
    return 1


if __name__ == '__main__':
    sys.exit(main())
