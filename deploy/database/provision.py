#!/usr/bin/env python3
"""Optional offline provisioning of two new, empty LASLOG databases. Never restores a site."""

import argparse
import configparser
from contextlib import contextmanager
from errno import EBADF, EEXIST, EINVAL, ENOSYS, EOPNOTSUPP
from functools import cache
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
from uuid import uuid4

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import laslog
from database import laslog_db as db
from database.laslog_db import require

LANES = ('business', 'ledger')
LOGIN = (db.BUSINESS, db.LEDGER, db.ADMIN)
ADMIN = {lane: f'laslog_{lane}_provision' for lane in LANES}
DEFAULTS = {'business_db': 'laslog_business', 'ledger_db': 'laslog_ledger',
            'business_role': 'laslog_business', 'ledger_role': 'laslog_ledger_app',
            'installer_role': 'laslog_ledger_install', 'ledger_owner': 'laslog_ledger_owner'}
STEPS = ('roles', 'database', 'private', 'ready')
SYSTEM_DATABASES = {'postgres', 'template0', 'template1'}
REVIEW_FILE = 'provision-progress.json'
PROFILE_FILE = 'pg_service.conf'
RENAME_NOREPLACE = 1
NO_REPLACE_REQUIRED = 'Automatic provisioning requires Linux atomic no-replace rename; use manual provisioning.'
IDENTITY = "current_setting('server_version_num')::int = 180004 AND NOT pg_is_in_recovery()"
AUTHORITIES = '''(SELECT (rolsuper OR rolcreatedb) AND (rolsuper OR rolcreaterole)
    FROM pg_roles WHERE rolname = current_user)'''
PUBLIC_ISOLATION = """NOT EXISTS (SELECT FROM pg_database d
    CROSS JOIN LATERAL aclexplode(coalesce(d.datacl, acldefault('d', d.datdba))) a
    WHERE d.datallowconn AND a.grantee = 0 AND a.privilege_type = 'CONNECT')"""
ISOLATION_REQUIRED = 'A connectable database exposes PUBLIC CONNECT. Keep existing privileges as-is and use manual provisioning.'
# libpq's password command sends a SCRAM verifier, not the password. Refuse generic
# statement/debug logging and preload hooks before sending even the verifier.
CREDENTIAL_LOGS = """current_setting('log_statement') = 'none'
    AND current_setting('log_min_duration_statement') = '-1'
    AND current_setting('log_min_duration_sample') = '-1'
    AND current_setting('log_transaction_sample_rate')::real = 0
    AND NOT current_setting('debug_print_parse')::boolean
    AND NOT current_setting('debug_print_rewritten')::boolean
    AND NOT current_setting('debug_print_plan')::boolean
    AND current_setting('shared_preload_libraries') = ''
    AND current_setting('session_preload_libraries') = ''
    AND current_setting('local_preload_libraries') = ''
    AND current_setting('createrole_self_grant') = ''"""
MASK_PASSWORD_ERRORS = """DO $$ BEGIN
    IF current_setting('log_min_error_statement') <> 'panic' THEN
        PERFORM set_config('log_min_error_statement', 'panic', true);
    END IF;
END $$;"""


def ident(name):
    return '"' + db.identifier(name) + '"'


def literal(value):
    return db.as_sql(value)


def text_list(values):
    return ', '.join(map(literal, values))


def guard(predicate, message='Provisioning target changed; no change authorized.'):
    return f"DO $$ BEGIN IF ({predicate}) IS DISTINCT FROM TRUE THEN RAISE EXCEPTION {literal(message)}; END IF; END $$;"


def document(value):
    return json.dumps(value, ensure_ascii=True, sort_keys=True) + '\n'


def write_private(path, text):
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
    try:
        with os.fdopen(fd, 'w', encoding='utf-8', newline='\n') as out:
            out.write(text)
            out.flush()
            os.fsync(out.fileno())
    except BaseException:
        path.unlink()
        raise


def sync_directory(path):
    fd = os.open(path, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    try:
        os.fsync(fd)
    finally:
        os.close(fd)


@cache
def no_replace_rename():
    try:
        from ctypes import CDLL, c_char_p, c_int, c_uint, get_errno

        rename = getattr(CDLL(None, use_errno=True), 'renameat2', None)
    except (ImportError, OSError):
        raise db.Blocked(NO_REPLACE_REQUIRED) from None
    require(rename is not None, NO_REPLACE_REQUIRED)
    rename.argtypes = [c_int, c_char_p, c_int, c_char_p, c_uint]
    # Relative names with invalid directory FDs cannot touch a filesystem.
    # EBADF proves the syscall/flag was recognized; apply checks the actual FS.
    require(rename(-1, b'old', -1, b'new', RENAME_NOREPLACE) == -1 and get_errno() == EBADF,
            NO_REPLACE_REQUIRED)
    return rename, get_errno


def publish_private(path, text):
    # Atomic publication uses only this directory; no hard-link window.
    rename, get_errno = no_replace_rename()
    laslog.private(path.parent, directory=True)
    directory = os.open(path.parent, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    temporary = os.fsencode('.handoff-' + uuid4().hex)
    try:
        fd = os.open(temporary, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600, dir_fd=directory)
        with os.fdopen(fd, 'w', encoding='utf-8', newline='\n') as out:
            identity = os.fstat(out.fileno())
            try:
                out.write(text)
                out.flush()
                os.fsync(out.fileno())
                if rename(directory, temporary, directory, os.fsencode(path.name), RENAME_NOREPLACE):
                    error = get_errno()
                    require(error != EEXIST, 'A private provisioning file already exists; it was not replaced.')
                    require(error not in (EINVAL, ENOSYS, EOPNOTSUPP),
                            'The private directory does not support atomic no-replace rename; use manual provisioning.')
                    raise OSError(error, os.strerror(error))
                os.fsync(directory)
            finally:
                try:
                    current = os.stat(temporary, dir_fd=directory, follow_symlinks=False)
                except FileNotFoundError:
                    pass
                else:
                    if os.path.samestat(current, identity):
                        os.unlink(temporary, dir_fd=directory)
    finally:
        os.close(directory)


def no_other_connect(role, own_database):
    return f"""NOT EXISTS (SELECT FROM pg_database d WHERE d.oid IS DISTINCT FROM {own_database}
        AND (d.datdba = {role} OR (d.datallowconn AND has_database_privilege({role}, d.oid, 'CONNECT'))))"""


def overlap(left, right):
    return left.is_relative_to(right) or right.is_relative_to(left)


def new_path(path):
    require(path.is_absolute() and path.resolve() == path and not path.exists() and not path.is_symlink()
            and re.fullmatch(r'/[a-zA-Z0-9_./-]+', str(path)),
            'Choose a new canonical absolute path without links. Nothing will be overwritten.')
    laslog.private(path.parent, directory=True)


def durable_path(path, result):
    excluded = [db.ROOT, Path('/tmp'), Path('/var/tmp'), Path('/dev/shm'), Path('/run')]
    if db.ROOT.name == 'release' and db.ROOT.parent != db.ROOT.parent.parent:
        excluded.append(db.ROOT.parent)
    require(not any(overlap(path, area) for area in excluded) and not (result and overlap(path, result.parent)),
            'Choose a durable private directory outside the package, working directory and temporary paths.')


def operator_password(profile):
    password = laslog.exact_password(profile)
    require(0 < len(password.encode('utf-8')) <= 4096 and not any(ch in password for ch in '\x00\r\n'),
            'The exact operator passfile must supply one bounded password suitable for a private psql prompt.')
    return password


@contextmanager
def locked(path, *, write):
    import fcntl
    laslog.private(path, directory=True)
    fd = os.open(path, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    try:
        try:
            fcntl.flock(fd, (fcntl.LOCK_EX if write else fcntl.LOCK_SH) | fcntl.LOCK_NB)
        except BlockingIOError:
            raise db.Blocked('Another operator is using this provisioning record.') from None
        yield
    finally:
        os.close(fd)


def site_names(names):
    require(type(names) is dict and names.keys() == DEFAULTS.keys()
            and all(isinstance(n, str) for n in names.values()), 'Unknown or incomplete new-site names.')
    for name in names.values():
        db.identifier(name)
        require(not name.startswith('pg_') and name not in SYSTEM_DATABASES,
                'Use ordinary dedicated names, not PostgreSQL-reserved names.')
    require(names['business_db'] != names['ledger_db'] and len({names[k] for k in DEFAULTS if not k.endswith('_db')}) == 4,
            'Supply two distinct database names and four distinct role names.')
    return names


def cluster_ids(ids):
    require(type(ids) is dict and ids.keys() == set(LANES)
            and all(isinstance(value, str) and re.fullmatch(r'[1-9][0-9]{0,19}', value) for value in ids.values()),
            'Provide both PostgreSQL system identifiers from independent operator evidence.')
    return ids


class Provision:
    def __init__(self, args, names, clusters):
        self.names, self.clusters = site_names(names), cluster_ids(clusters)
        self.root = args.output
        self.psql, self.admin_file = args.psql, args.admin_service_file
        require(self.psql.is_absolute() and self.psql.resolve(strict=True) == self.psql and os.access(self.psql, os.X_OK),
                'Specify the canonical absolute stock psql executable, not a link.')
        laslog.private(self.admin_file)
        source = db.read_profiles(self.admin_file)
        require(set(source.sections()) == set(ADMIN.values()), 'Supply exactly the two provisioning service entries.')
        self.admin = {lane: db.read_profile(source, ADMIN[lane]) for lane in LANES}
        require(all('passfile' in profile for profile in self.admin.values()), 'Specify one independent passfile per service.')
        credentials = [Path(p['passfile']) for p in self.admin.values()]
        # Validate exact matches via the same parser as managed installation; no credential enters a command or a receipt.
        require(len(set(credentials)) == 2 and self.admin_file not in credentials,
                'The provisioning services need two separate passfiles, not the service file itself.')
        for lane, profile in self.admin.items():
            operator_password(profile)
            lanes = self.cluster_lanes(lane)
            require(profile['dbname'] not in ('template0', 'template1')
                    and all(profile['dbname'] != self.database(key) and profile['user'] not in self.roles(key)
                            for key in lanes),
                    'Maintenance database/login must not be a new target database or role on its cluster.')
        self.client = db.Psql(self.psql, self.admin_file)
        self.client.env['PGAPPNAME'] = 'laslog-provision:plan:' + uuid4().hex
        self.binding = {'psql': str(self.psql), 'profiles': self.admin, 'clusters': self.clusters, 'names': self.names}
        self.state = None

    def cluster_lanes(self, lane):
        return tuple(key for key in LANES if self.clusters[key] == self.clusters[lane])

    def roles(self, lane):
        n = self.names
        return [n['business_role']] if lane == 'business' else [n['ledger_role'], n['installer_role'], n['ledger_owner']]

    def database(self, lane):
        return self.names[f'{lane}_db']

    def marker(self, kind):
        return 'laslog-new-site:' + self.state['id'] + ':' + kind

    def target(self, lane, *, database=None, user=None, cluster=True):
        profile = self.admin[lane]
        conditions = [IDENTITY, "current_setting('server_encoding') = 'UTF8'",
                      f"current_user = {literal(user or profile['user'])}",
                      f"session_user = {literal(user or profile['user'])}",
                      f"current_database() = {literal(database or profile['dbname'])}",
                      f"host(inet_server_addr()) = {literal(profile['host'])}",
                      f"inet_server_port() = {int(profile['port'])}"]
        if cluster:
            conditions.append(f"(SELECT system_identifier::text FROM pg_control_system()) = {literal(self.clusters[lane])}")
        return ' AND '.join(conditions)

    def manager(self, lane):
        return self.target(lane) + ' AND ' + AUTHORITIES

    def rows(self, lane):
        lanes = self.cluster_lanes(lane)
        role_names = text_list(role for key in lanes for role in self.roles(key))
        db_names = text_list(self.database(key) for key in lanes)
        isolation = []
        for key in lanes:
            if checkpoint := self.checkpoint(key):
                own_database = checkpoint['database']
                own = f'{own_database}::oid' if own_database is not None else 'NULL::oid'
                # Include the ledger owner: its installer can explicitly SET ROLE to it.
                isolation.extend(no_other_connect(f'{oid}::oid', own) for oid in checkpoint['roles'].values())
        isolated = ' AND '.join(isolation) or 'TRUE'
        identity = f"""SELECT CASE WHEN NOT pg_has_role(current_user,'pg_read_all_settings','USAGE')
            THEN to_json('settings-not-visible'::text)
            ELSE to_json((({self.manager(lane)}) AND ({CREDENTIAL_LOGS}) AND EXISTS
                (SELECT FROM pg_database WHERE datname='template0' AND datistemplate AND NOT datallowconn
                   AND pg_encoding_to_char(encoding)='UTF8'))::text) END;"""
        catalog = f"""
SELECT json_build_object(
 'roles', (SELECT coalesce(json_object_agg(r.rolname,json_build_object('oid',r.oid::bigint,
     'login',r.rolcanlogin,'minimal',NOT (r.rolsuper OR r.rolinherit OR r.rolcreatedb OR r.rolcreaterole
                        OR r.rolreplication OR r.rolbypassrls) AND r.rolconfig IS NULL AND r.rolvaliduntil IS NULL,
     'comment',shobj_description(r.oid,'pg_authid'),
     'members', (SELECT coalesce(json_agg(json_build_array(member.rolname,m.admin_option,m.inherit_option,m.set_option)
        ORDER BY member.rolname,m.grantor),'[]') FROM pg_auth_members m JOIN pg_roles member ON member.oid=m.member
        WHERE m.roleid=r.oid),
     'memberof', (SELECT coalesce(json_agg(json_build_array(parent.rolname,m.admin_option,m.inherit_option,m.set_option)
        ORDER BY parent.rolname,m.grantor),'[]') FROM pg_auth_members m JOIN pg_roles parent ON parent.oid=m.roleid
        WHERE m.member=r.oid))), '{{}}') FROM pg_roles r WHERE r.rolname IN ({role_names})),
 'databases', (SELECT coalesce(json_object_agg(d.datname,json_build_object('oid',d.oid::bigint,'owner',pg_get_userbyid(d.datdba),
     'allow',d.datallowconn,'template',d.datistemplate,'comment',shobj_description(d.oid,'pg_database'),
     'acl',(SELECT coalesce(json_agg(json_build_array(CASE WHEN a.grantee=0 THEN 'PUBLIC' ELSE pg_get_userbyid(a.grantee) END,
                  a.privilege_type,a.is_grantable,pg_get_userbyid(a.grantor)) ORDER BY a.grantee,a.privilege_type),'[]')
            FROM aclexplode(coalesce(d.datacl,acldefault('d',d.datdba))) a WHERE a.grantee<>d.datdba),
     'clients',(SELECT count(*) FROM pg_stat_activity s WHERE s.datid=d.oid AND s.backend_type='client backend'))), '{{}}')
    FROM pg_database d WHERE d.datname IN ({db_names})),
 'public_isolated', {PUBLIC_ISOLATION},
 'roles_isolated', ({isolated}),
 'inflight', EXISTS (SELECT FROM pg_stat_activity WHERE pid<>pg_backend_pid()
                        AND application_name=current_setting('application_name')));
"""
        ok, snapshot = self.client.read(ADMIN[lane], identity + catalog, scram=True)
        require(ok != 'settings-not-visible', f'{lane}: the approved operator cannot verify protected logging settings; use manual provisioning.')
        require(ok == 'true', f'{lane}: check the witnessed cluster ID, PostgreSQL 18.4 primary, UTF8 template0, '
                    'maintenance authorization and credential-safe logging.')
        return snapshot

    def check_error_mask(self, lane):
        # This probe is rolled back. Never change global PostgreSQL logging or grant permission here.
        try:
            self.client.read(ADMIN[lane], guard(self.manager(lane) + ' AND ' + CREDENTIAL_LOGS) + MASK_PASSWORD_ERRORS,
                             scram=True)
        except db.Blocked:
            raise db.Blocked(f'{lane}: the approved operator could not establish transaction-local credential error protection; '
                             'no objects were created by this check. Use manual provisioning if this prerequisite is not met.') from None

    def expected_db_acl(self, lane):
        n = self.names
        if lane == 'business':
            grants = {n['business_role']: ['CONNECT', 'CREATE', 'TEMPORARY']}
        else:
            grants = {n['ledger_role']: ['CONNECT'], n['installer_role']: ['CONNECT'], n['ledger_owner']: ['CREATE']}
        return grants

    def check_roles(self, lane, rows, role_ids):
        owner, installer = self.names['ledger_owner'], self.names['installer_role']
        for name in self.roles(lane):
            if role_ids is None:
                require(name not in rows, 'A requested role already exists or its creation outcome is unknown. Do not adopt it.')
                continue
            row = rows.get(name)
            sub = [installer, False, False, True]
            parent = [owner, False, False, True]
            admin = [self.admin[lane]['user'], True, False, False]
            require(row and row['oid'] == role_ids[name] and row['minimal'] and row['login'] == (name != owner)
                    and row['comment'] == self.marker(name) and row['memberof'] == ([parent] if name == installer else [])
                    and sorted(row['members']) in (sorted([sub] if name == owner else []),
                                                   sorted([admin, sub] if name == owner else [admin])),
                    'A provisioning role is not exactly the recorded identity or its role grants changed.')

    def check_db(self, lane, found, checkpoint):
        if not checkpoint or not checkpoint['database']:
            require(found is None, 'A requested database exists or its creation outcome is unknown. Do not adopt or drop it.')
            return
        phase, owner = checkpoint['step'], self.admin[lane]['user']
        if phase == 'database':
            grants = [('PUBLIC', privilege, False, owner) for privilege in ('CONNECT', 'TEMPORARY')]
            comment = None
        else:
            grants = [(name, privilege, False, owner) for name, values in self.expected_db_acl(lane).items()
                      for privilege in values] if phase == 'ready' else []
            comment = self.marker(phase)
        require(found and found['oid'] == checkpoint['database'] and found['owner'] == owner
                and found['allow'] == (phase != 'database') and not found['template'] and found['clients'] == 0
                and found['comment'] == comment and sorted(map(tuple, found['acl'])) == sorted(grants),
                'A new database identity, ACL, marker or active client differs from the recorded checkpoint. Stop and review.')

    def checkpoint(self, lane):
        return self.state['lanes'][lane] if self.state else None

    def observe(self, *, mask=False):
        endpoints = {(p['host'], p['port']) for p in self.admin.values()}
        require(len(set(self.clusters.values())) == len(endpoints),
                'Use the same literal endpoint for one cluster, or two endpoints with distinct witnessed IDs; '
                'matching system IDs alone do not establish that different endpoints are the same server.')
        observed = {}
        for lane in LANES:
            snapshot = self.rows(lane)
            require(not snapshot['inflight'], 'A previous provisioning connection is still running; wait for independent review.')
            for target in self.cluster_lanes(lane):
                cp = self.checkpoint(target)
                self.check_roles(target, snapshot['roles'], cp['roles'] if cp else None)
                self.check_db(target, snapshot['databases'].get(self.database(target)), cp)
            require(snapshot['public_isolated'], ISOLATION_REQUIRED)
            require(snapshot['roles_isolated'],
                    'A provisioning identity owns another database or can connect to one. Stop and review.')
            if mask and not self.checkpoint(lane):
                self.check_error_mask(lane)
            observed[lane] = snapshot
        return observed

    def profiles(self):
        n = self.names
        return {service: {'host': self.admin[lane]['host'], 'port': self.admin[lane]['port'],
                          'dbname': self.database(lane), 'user': n[role],
                          'passfile': str(self.root / (service + '.pass'))}
                for service, lane, role in ((db.BUSINESS, 'business', 'business_role'),
                                             (db.LEDGER, 'ledger', 'ledger_role'),
                                             (db.ADMIN, 'ledger', 'installer_role'))}

    def save(self):
        path = self.root / REVIEW_FILE
        tmp = self.root / ('.progress-' + uuid4().hex)
        write_private(tmp, document(self.state))
        tmp.replace(path)
        sync_directory(self.root)

    def initialize(self):
        passwords = [secrets.token_urlsafe(36) for _ in LOGIN]
        require(len(set(passwords)) == len(LOGIN), 'Generated login passwords must be independent.')
        files = {}
        for (name, profile), password in zip(self.profiles().items(), passwords, strict=True):
            files[name + '.pass'] = laslog.passfile_prefix(profile) + password + '\n'
        files[PROFILE_FILE] = ''.join('[' + name + ']\n' + ''.join(f'{k}={v}\n' for k, v in p.items()) + '\n'
                                      for name, p in self.profiles().items())
        self.state = {'format': 1, 'id': str(uuid4()), 'ledger_id': str(uuid4()), 'binding': self.binding,
                      'lanes': dict.fromkeys(LANES), 'pending': None,
                      'files': {name: hashlib.sha256(text.encode()).hexdigest() for name, text in files.items()}}
        # Prove the durable filesystem's publication mechanism before any DDL.
        publish_private(self.root / REVIEW_FILE, document(self.state))
        for name, content in files.items():
            write_private(self.root / name, content)
        sync_directory(self.root)

    def restore(self, state):
        require(state.keys() == {'format', 'id', 'ledger_id', 'binding', 'lanes', 'pending', 'files'}
                and type(state['format']) is int and state['format'] == 1 and state['binding'] == self.binding
                and type(state['lanes']) is dict and state['lanes'].keys() == set(LANES)
                and type(state['files']) is dict and isinstance(state['id'], str) and isinstance(state['ledger_id'], str),
                'Unrecognized provisioning record or changed operator inputs.')
        db.check_ledger_uuid(state['id'])
        db.check_ledger_uuid(state['ledger_id'])
        require(state['files'].keys() == {PROFILE_FILE, *(s + '.pass' for s in LOGIN)}, 'Unexpected private output files.')
        for name, digest in state['files'].items():
            path = self.root / name
            laslog.private(path)
            require(hashlib.sha256(path.read_bytes()).hexdigest() == digest,
                    'A private output changed; do not replace a password or resume this record.')
        # The generated service file contains absolute passfile paths. Preserve this
        # relation as well as the bytes: a copied journal cannot authorize a new root.
        saved = db.read_profiles(self.root / PROFILE_FILE)
        require(set(saved.sections()) == set(LOGIN) and
                all(db.read_profile(saved, name) == profile for name, profile in self.profiles().items()),
                'The provisioning directory was moved or copied. Use the original protected directory.')
        for lane, cp in state['lanes'].items():
            if cp is not None:
                require(type(cp) is dict and cp.keys() == {'step', 'roles', 'database'} and cp['step'] in STEPS
                        and type(cp['roles']) is dict and cp['roles'].keys() == set(self.roles(lane))
                        and all(type(n) is int and n > 0 for n in cp['roles'].values())
                        and (cp['database'] is None if cp['step'] == 'roles' else type(cp['database']) is int and cp['database'] > 0),
                        'Invalid role or database checkpoint.')
        require(state['lanes']['ledger'] is None or
                (state['lanes']['business'] and state['lanes']['business']['step'] == 'ready'),
                'Invalid provisioning checkpoint order.')
        self.state = state
        pending = state['pending']
        require(pending is None or pending == list(self.next_step() or ()), 'Invalid pending operation.')

    def next_step(self):
        for lane in LANES:
            cp = self.checkpoint(lane)
            next_index = STEPS.index(cp['step']) + 1 if cp else 0
            if next_index < len(STEPS):
                return lane, STEPS[next_index]
        return None

    def review(self):
        # If the previous invocation stopped without a receipt, only the exact unchanged pre-write state
        # with no still-running client can be reviewed. Appearance of a new object is never treated as success.
        observed = self.observe(mask=self.next_step() is not None)
        self.verify_ready_lanes()
        public_state = {k: self.state[k] for k in ('id', 'ledger_id', 'binding', 'lanes', 'pending')}
        return hashlib.sha256(document([public_state, observed]).encode()).hexdigest()

    def setup_roles(self, lane):
        roles, n = self.roles(lane), self.names
        absent = 'NOT EXISTS (SELECT FROM pg_roles WHERE rolname IN (' + text_list(roles) + '))'
        transaction = ['BEGIN; SET LOCAL synchronous_commit=on; SET LOCAL password_encryption TO \'scram-sha-256\'; '
                       + guard(self.manager(lane) + ' AND ' + CREDENTIAL_LOGS + ' AND ' + absent)
                       + guard(PUBLIC_ISOLATION, ISOLATION_REQUIRED) + MASK_PASSWORD_ERRORS]
        questions, profiles = [], self.profiles()
        for role in roles:
            login = role != n['ledger_owner']
            transaction.append(f"CREATE ROLE {ident(role)} {'LOGIN' if login else 'NOLOGIN'} "
                               'NOSUPERUSER NOCREATEROLE NOCREATEDB NOINHERIT NOREPLICATION NOBYPASSRLS; '
                               f"COMMENT ON ROLE {ident(role)} IS {literal(self.marker(role))};")
            if login:
                profile, = [p for p in profiles.values() if p['user'] == role]
                password = laslog.exact_password(profile)
                questions.append(password + '\n' + password + '\n')
                transaction.append(r'\password ' + ident(role))
        if lane == 'ledger':
            transaction.append(f"GRANT {ident(n['ledger_owner'])} TO {ident(n['installer_role'])} "
                               'WITH ADMIN FALSE, INHERIT FALSE, SET TRUE;')
        transaction.append(guard(PUBLIC_ISOLATION, ISOLATION_REQUIRED) +
                           'COMMIT; SELECT json_object_agg(rolname,oid::bigint) FROM pg_roles WHERE rolname IN ('
                           + text_list(roles) + ');')
        command = self.client.command(ADMIN[lane], scram=True)
        for statement in transaction:
            command.extend(('-c', statement))
        # Detach only the stock client, not the wizard. Its hidden password prompts then read the
        # inherited private pipe instead of /dev/tty; both diagnostic streams are kept private.
        result = self.client.run(command, timeout=75, sql=''.join(questions), detached=True)
        require(result.returncode == 0, f'{lane}: role transaction not acknowledged. Review without replaying credentials.')
        ids = json.loads(result.stdout)
        self.check_roles(lane, self.rows(lane)['roles'], ids)
        return ids

    def db_constraint(self, lane, oid, *, allow, marker):
        comment = f"IS NOT DISTINCT FROM {literal(marker) if marker else 'NULL'}"
        return f"EXISTS (SELECT FROM pg_database d WHERE d.datname={literal(self.database(lane))} AND d.oid={oid} " \
               f"AND NOT d.datistemplate AND d.datallowconn IS {'TRUE' if allow else 'FALSE'} " \
               f"AND pg_get_userbyid(d.datdba)={literal(self.admin[lane]['user'])} " \
               f"AND shobj_description(d.oid,'pg_database') {comment})"

    def create_database(self, lane):
        name = self.database(lane)
        absent = f'NOT EXISTS (SELECT FROM pg_database WHERE datname={literal(name)})'
        # CREATE DATABASE cannot run inside a transaction. The name must be absent immediately before
        # the create in this session; no connection is allowed until the exact returned OID is durable.
        sql = guard(self.manager(lane) + ' AND ' + absent) + '\nSET synchronous_commit=on;\n'
        sql += f'CREATE DATABASE {ident(name)} TEMPLATE template0 ALLOW_CONNECTIONS false;\n'
        sql += f'SELECT to_json(oid::bigint) FROM pg_database WHERE datname={literal(name)};'
        oid, = self.client.query(ADMIN[lane], sql, write=True, scram=True)
        require(type(oid) is int and oid > 0, 'The new database did not return its identity. Stop and review.')
        self.check_db(lane, self.rows(lane)['databases'].get(name), {'step': 'database', 'database': oid})
        return oid

    def restrict_database(self, lane, oid):
        name = ident(self.database(lane))
        predicate = self.manager(lane) + ' AND ' + self.db_constraint(lane, oid, allow=False, marker=None)
        sql = (f'BEGIN; SET LOCAL synchronous_commit=on; {guard(predicate)}\n'
               f'REVOKE ALL ON DATABASE {name} FROM PUBLIC;\n'
               f'COMMENT ON DATABASE {name} IS {literal(self.marker("private"))};\n'
               f'ALTER DATABASE {name} ALLOW_CONNECTIONS true;\nCOMMIT;')
        self.client.query(ADMIN[lane], sql, write=True, scram=True)

    def configure_database(self, lane, oid):
        plain = self.database(lane)
        name = ident(plain)
        predicate = self.target(lane, database=plain) + ' AND ' + self.db_constraint(
            lane, oid, allow=True, marker=self.marker('private')) + ' AND ' + db.EMPTY + ' AND ' + db.ISOLATED
        # Use the same approved service and SCRAM login in the newly witnessed database.
        # Stock psql -W reads one line from the private pipe with no controlling tty;
        # the nonsecret SQL is a separate command and checks the new target before DDL.
        sql = ('BEGIN; SET LOCAL synchronous_commit=on; ' + guard(predicate) +
               '\nREVOKE ALL ON SCHEMA public FROM PUBLIC;\n')
        if lane == 'business':
            sql += f"GRANT USAGE, CREATE ON SCHEMA public TO {ident(self.names['business_role'])};\n"
        for role, acl in self.expected_db_acl(lane).items():
            sql += f"GRANT {', '.join(acl)} ON DATABASE {name} TO {ident(role)};\n"
        sql += f'COMMENT ON DATABASE {name} IS {literal(self.marker("ready"))};\nCOMMIT;'
        command = self.client.command(ADMIN[lane], scram=True, database=plain)
        result = self.client.run([*command, '-c', sql], sql=operator_password(self.admin[lane]) + '\n',
                                 timeout=75, detached=True)
        require(result.returncode == 0, f'{lane}: final database ACL transaction was not acknowledged. Inspect and review.')

    def verify_ready_lanes(self):
        runtime = None
        for lane in LANES:
            cp = self.checkpoint(lane)
            if not cp or cp['step'] != 'ready':
                continue
            runtime = runtime or db.Psql(self.psql, self.root / PROFILE_FILE)
            services = (db.BUSINESS,) if lane == 'business' else (db.LEDGER, db.ADMIN)
            owner = literal(self.names['ledger_owner'])
            for service in services:
                profile = self.profiles()[service]
                with_id = f'(SELECT oid FROM pg_database WHERE datname=current_database())={cp["database"]}'
                desired = ('has_database_privilege(current_database(),\'CREATE\') AND '
                           'has_schema_privilege(\'public\',\'USAGE\') AND has_schema_privilege(\'public\',\'CREATE\')'
                           if lane == 'business' else "NOT has_database_privilege(current_database(),'CREATE') AND "
                           f"NOT pg_has_role(current_user,{owner},'USAGE') AND pg_has_role(current_user,{owner},'SET') "
                           f"IS {'TRUE' if service == db.ADMIN else 'FALSE'}")
                schema_acl = self.public_schema_acl(lane)
                login = '(SELECT oid FROM pg_roles WHERE rolname=current_user)'
                isolated = no_other_connect(login, f'{cp["database"]}::oid')
                predicates = (self.target(lane, database=profile['dbname'], user=profile['user'], cluster=False),
                              with_id, db.ISOLATED, db.EMPTY, schema_acl, desired, isolated)
                ok, = runtime.read(service, 'SELECT to_json((' + ') AND ('.join(predicates) + '));', scram=True)
                require(ok, f'[{service}] cannot prove the exact clean database and minimum runtime privileges.')
                if service == db.ADMIN:
                    ok, = runtime.read(service, f"SET LOCAL ROLE {ident(self.names['ledger_owner'])}; "
                                       "SELECT to_json(has_database_privilege(current_database(),'CREATE'));", scram=True)
                    require(ok, 'The separate installer cannot explicitly assume the NOLOGIN owner.')

    def public_schema_acl(self, lane):
        business = literal(self.names['business_role'])
        expected = (f"count(*)=2 AND bool_and(pg_get_userbyid(a.grantee)={business} "
                    "AND pg_get_userbyid(a.grantor)='pg_database_owner' "
                    "AND a.privilege_type IN ('USAGE','CREATE') AND NOT a.is_grantable)"
                    if lane == 'business' else 'count(*)=0')
        return f"""EXISTS (SELECT FROM pg_namespace n WHERE n.nspname='public'
            AND pg_get_userbyid(n.nspowner)='pg_database_owner' AND n.nspacl IS NOT NULL
            AND (SELECT {expected} FROM aclexplode(n.nspacl) a WHERE a.grantee<>n.nspowner))"""

    def continue_provisioning(self):
        self.client.env['PGAPPNAME'] = 'laslog-provision:' + self.state['id']
        while stage := self.next_step():
            lane, step = stage
            self.observe()
            cp = self.checkpoint(lane)
            self.state['pending'] = list(stage)
            self.save()
            if step == 'roles':
                cp = {'roles': self.setup_roles(lane), 'database': None}
            elif step == 'database':
                cp['database'] = self.create_database(lane)
            elif step == 'private':
                self.restrict_database(lane, cp['database'])
            else:
                self.configure_database(lane, cp['database'])
            cp['step'] = step
            self.state['lanes'][lane] = cp
            self.observe()
            self.state['pending'] = None
            self.save()
            print(f'PROVISION {lane}: {step} verified.', flush=True)
        self.verify_ready_lanes()

    def deliver(self, result=None):
        text = document({'psql': str(self.psql), 'service_file': str(self.root / PROFILE_FILE),
                         'ledger_id': self.state['ledger_id'], 'ledger_owner': self.names['ledger_owner']})
        publish_private(self.root / 'provisioned.json', text)
        if result is not None:
            publish_private(result, text)


def parser():
    cli = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    commands = cli.add_subparsers(dest='command', required=True)
    for name in ('plan', 'apply', 'review', 'resume'):
        command = commands.add_parser(name, allow_abbrev=False)
        command.add_argument('--psql', type=Path, required=True)
        command.add_argument('--admin-service-file', type=Path, required=True)
        command.add_argument('--output', type=Path, required=True)
        if name in ('plan', 'apply'):
            for lane in LANES:
                command.add_argument(f'--{lane}-system-id', required=True, help='Independently witnessed PostgreSQL system identifier')
            for key, default in DEFAULTS.items():
                command.add_argument('--' + key.replace('_', '-'), default=default)
        if name == 'apply':
            command.add_argument('--confirm', choices=['create-new-site'], required=True)
        elif name == 'resume':
            command.add_argument('--confirm', choices=['resume-new-site'], required=True)
            command.add_argument('--review', required=True, help='Token from the current read-only review')
    wizard_command = commands.add_parser('wizard', allow_abbrev=False)
    wizard_command.add_argument('--result', type=Path, required=True)
    wizard_command.add_argument('--output', type=Path, help='New absolute private durable directory (asks if omitted)')
    return cli


def announce(provision):
    for lane in LANES:
        profile = provision.admin[lane]
        print(f"{lane}: [{profile['host']}]:{profile['port']} / cluster {provision.clusters[lane]} / "
              f"maintenance database {profile['dbname']}, role {profile['user']} / "
              f"new database {provision.database(lane)}, roles {', '.join(provision.roles(lane))}")
    print(f'Private durable output directory: {provision.root}')
    print('Scope: create two empty databases and four new roles; only database/schema access for the listed roles. '
          'The ledger installer connects separately and may SET ROLE, never inherit the NOLOGIN owner. '
          'A matching plan is not approval. Ledger installation and Flyway remain separate.')


def wizard(args):
    require(all(stream.isatty() for stream in (sys.stdin, sys.stdout, sys.stderr)), 'Use an actual operator terminal.')
    new_path(args.result)
    print('仅为已获准的全新 LASLOG 站点预配空库；已有、升级或恢复站点请停止。不要在终端输入凭据。')
    args.psql = Path(input('原版 psql 18.4 绝对路径：').strip())
    args.admin_service_file = Path(input('外置私有 PostgreSQL 管理 service 文件绝对路径：').strip())
    clusters = {lane: input(f'{lane} 已独立核实的集群标识：').strip() for lane in LANES}
    names = {key: input(f'{key} [{default}]：').strip() or default for key, default in DEFAULTS.items()}
    if args.output is None:
        args.output = Path(input('受保护的外部持久输出目录（尚不存在、不在安装/公开/作品/临时目录内）：').strip())
    return names, clusters


def main():
    args = parser().parse_args()
    retained = False
    try:
        require(sys.platform == 'linux' and os.geteuid() != 0, 'Provisioning requires a non-root Linux deployment operator.')
        os.umask(0o077)
        laslog.check_package()
        if args.command != 'review':
            no_replace_rename()
        if args.command in ('review', 'resume'):
            laslog.private(args.output, directory=True)
            durable_path(args.output, None)
            with locked(args.output, write=args.command == 'resume'):
                retained = args.command == 'resume'
                state = laslog.read_map(args.output / REVIEW_FILE)
                binding = state['binding']
                require(type(binding) is dict, 'Unrecognized provisioning record.')
                provision = Provision(args, binding['names'], binding['clusters'])
                provision.restore(state)
                provision.client.env['PGAPPNAME'] = 'laslog-provision:' + state['id']
                token = provision.review()
                if args.command == 'review':
                    announce(provision)
                    for lane in LANES:
                        checkpoint = provision.checkpoint(lane)
                        remaining = STEPS[STEPS.index(checkpoint['step']) + 1:] if checkpoint else STEPS
                        print(f'{lane}: remaining stages: {", ".join(remaining) or "none"}')
                    if provision.next_step() is None:
                        print('No DDL remains; resume may publish only a missing handoff.')
                    print('PROVISION_REVIEW=' + token)
                    print('Role/database identity and checkpoint confirmed. No changes made.')
                else:
                    handoff = args.output / 'provisioned.json'
                    require(args.review == token and not handoff.exists() and not handoff.is_symlink(),
                            'Review is stale or the handoff already exists; nothing changed.')
                    if provision.next_step() is not None:
                        provision.continue_provisioning()
                    provision.deliver()
        else:
            if args.command == 'wizard':
                names, clusters = wizard(args)
            else:
                names = {key: getattr(args, key) for key in DEFAULTS}
                clusters = {lane: getattr(args, lane + '_system_id') for lane in LANES}
            result = getattr(args, 'result', None)
            new_path(args.output)
            durable_path(args.output, result)
            provision = Provision(args, names, clusters)
            provision.observe(mask=True)
            announce(provision)
            if args.command == 'plan':
                print('PROVISION_PLAN_OK; no database, role, or file was created.')
                return 0
            if result is not None and input('已独立复核新站、集群和持久路径后，输入 create-new-site 创建：').strip() != 'create-new-site':
                print('已取消，未创建数据库、身份或交接文件。', file=sys.stderr)
                return 1
            args.output.mkdir(mode=0o700)
            retained = True
            sync_directory(args.output.parent)
            with locked(args.output, write=True):
                provision.observe(mask=True)
                provision.initialize()
                provision.continue_provisioning()
                provision.deliver(result)
        if args.command != 'review':
            print('PROVISION_NEW_SITE_OK; continue with the separate, explicit clean ledger installation. No tables were installed.')
        return 0
    except (KeyboardInterrupt, EOFError):
        print('Provisioning interrupted.', file=sys.stderr)
    except db.Blocked as error:
        print(f'BLOCKED: {error}', file=sys.stderr)
    except (OSError, ValueError, KeyError, TypeError, configparser.Error, subprocess.TimeoutExpired):
        print('BLOCKED: Check the protected inputs and PostgreSQL outcome. Values withheld.', file=sys.stderr)
    if retained:
        print('Keep the private progress directory. Use read-only review; never re-run apply, adopt objects or drop them.', file=sys.stderr)
    return 1


if __name__ == '__main__':
    sys.exit(main())
