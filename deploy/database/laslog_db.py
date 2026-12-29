#!/usr/bin/env python3
"""Offline LASLOG database delivery; use only with operator-provisioned isolated targets."""

import argparse
import configparser
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from uuid import UUID
from zipfile import BadZipFile, ZipFile
from zlib import crc32

ROOT = Path(__file__).resolve().parents[2]
CORE = ROOT / 'backend/laslog-server-@LASLOG_VERSION@-core.jar'
LEDGER_SQL = ROOT / 'tools/deletion-ledger'
ROTATION = ROOT / 'tools/recovery/rotate-formal-epoch.sql'
BUSINESS = 'laslog_business'
LEDGER = 'laslog_ledger'
ADMIN = 'laslog_ledger_admin'
RECOVERY = 'laslog_business_recovery'
ROLE = re.compile(r'[a-z_][a-z0-9_]{0,62}')
MIGRATION = re.compile(r'db/migration/V([1-9][0-9]*)__([a-z0-9_]+)\.sql')
EMPTY = """
NOT EXISTS (SELECT FROM pg_namespace WHERE nspname NOT IN ('public','information_schema')
    AND nspname !~ '^pg_')
AND NOT EXISTS (SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public')
AND NOT EXISTS (SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='public')
AND NOT EXISTS (SELECT FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace WHERE n.nspname='public')
AND NOT EXISTS (SELECT FROM pg_extension WHERE extname <> 'plpgsql')
"""
ISOLATED = """
NOT EXISTS (SELECT FROM pg_stat_activity WHERE datname=current_database()
    AND (backend_type='client backend' OR backend_type IS NULL) AND pid<>pg_backend_pid())
"""
TARGET = f"""
SELECT json_build_object('database',current_database(),'role',current_user,
    'server_version',current_setting('server_version_num')::integer,
    'template',(SELECT datistemplate FROM pg_database WHERE datname=current_database()),
    'primary',NOT pg_is_in_recovery(), 'isolated', {ISOLATED}, 'empty', {EMPTY},
    'can_install_business', has_database_privilege(current_database(),'CREATE')
        AND coalesce(has_schema_privilege(to_regnamespace('public'),'USAGE')
            AND has_schema_privilege(to_regnamespace('public'),'CREATE'),false));
"""
READ_ONLY = 'BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;\n'
HISTORY = """
SELECT to_regnamespace('laslog') IS NOT NULL AS business_schema,
       to_regnamespace('deletion_ledger') IS NOT NULL AS ledger_schema,
       coalesce((SELECT json_agg(n.nspname ORDER BY n.nspname)::text
          FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
          WHERE c.relname='flyway_schema_history'),'[]') AS history_schemas,
       coalesce((SELECT relkind IN ('r','p') FROM pg_class
          WHERE oid=to_regclass('public.flyway_schema_history')),false) AS public_history
\\gset
SELECT json_build_object('business_schema', :'business_schema'::boolean, 'ledger_schema', :'ledger_schema'::boolean,
                          'history_schemas', :'history_schemas'::json);
\\if :public_history
SELECT coalesce(json_agg(json_build_array(installed_rank,version,description,type,script,checksum,success)
    ORDER BY installed_rank),'[]') FROM public.flyway_schema_history;
\\endif
"""
CHECKPOINT = """
SELECT coalesce((SELECT json_build_array(ledger_id,sequence) FROM laslog.{table} WHERE singleton),'null');
"""
STORE_ID = """
SELECT coalesce((SELECT to_json(store_id) FROM laslog.content_file_store WHERE singleton), 'null');
"""
LEDGER_SHAPE = """
SELECT to_regclass('deletion_ledger.identity') IS NOT NULL AS identity_exists,
       to_regclass('deletion_ledger.server_roots') IS NOT NULL AS server_roots_exists,
       to_regclass('deletion_ledger.roots') IS NOT NULL AS roots_exists,
       EXISTS (SELECT FROM pg_attribute WHERE attrelid=to_regclass('deletion_ledger.identity')
                  AND attname='format_version' AND NOT attisdropped) AS typed
\\gset
SELECT json_build_object('identity', :'identity_exists'::boolean, 'server_roots', :'server_roots_exists'::boolean,
                         'roots', :'roots_exists'::boolean, 'typed', :'typed'::boolean);
\\if :identity_exists
  \\if :typed
    SELECT coalesce(json_agg(json_build_array(ledger_id,head,format_version,singleton)), '[]') FROM deletion_ledger.identity;
  \\else
    SELECT coalesce(json_agg(json_build_array(ledger_id,head,1,singleton)), '[]') FROM deletion_ledger.identity;
  \\endif
\\endif
"""
FUNCTIONS = {
    1: 'deletion_ledger.append_server(uuid,timestamptz,integer,uuid,uuid)',
    2: 'deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid)',
    3: 'deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid,text)',
}
ROTATION_WITNESS = {
    'issuer', 'recipient', 'old_epoch', 'old_generation', 'old_fence', 'old_applied',
    'old_acknowledged', 'old_oldest', 'old_through', 'legacy_epoch', 'legacy_generation',
    'new_epoch', 'new_oldest', 'new_through', 'signing_key_sha256', 'backup_sha256',
    'terminal_inventory_sha256', 'evidence_sha256', 'ledger_id', 'ledger_through',
}


class Blocked(Exception):
    pass


def require(condition, message):
    if not condition:
        raise Blocked(message)


def approved_files():
    require(all(path.is_file() for path in (CORE, LEDGER_SQL / 'schema.sql',
            LEDGER_SQL / 'upgrade-server-roots.sql', LEDGER_SQL / 'upgrade-content-roots.sql', ROTATION)),
            'Release files missing; use the complete, checksum-verified bundle.')
    with ZipFile(CORE) as archive:
        scripts = {}
        for item in archive.infolist():
            if not item.filename.startswith('db/migration/') or item.is_dir():
                continue
            match = MIGRATION.fullmatch(item.filename)
            require(match, 'Unexpected file in packaged Flyway migration directory.')
            version, name = int(match[1]), match[2]
            require(version not in scripts, 'Duplicate migration version in packaged core JAR.')
            # Flyway ChecksumCalculator: read UTF-8 lines, discard BOM on the first line,
            # update CRC32 without line separators, store Java signed int.
            text = archive.read(item).decode('utf-8-sig')
            checksum = 0
            for line in re.split(r'\r\n|\r|\n', text):
                checksum = crc32(line.encode('utf-8'), checksum)
            signed_checksum = checksum - (1 << 32) if checksum >= (1 << 31) else checksum
            scripts[version] = [str(version), name.replace('_', ' '), 'SQL', Path(item.filename).name, signed_checksum]
    require(set(scripts) == set(range(1, 106)) - {72} and
            scripts[79][3] == 'V79__people_profile_identity.sql' and
            scripts[80][3] == 'V80__deferred_invitation_bundles.sql' and
            scripts[88][3] == 'V88__activity_rank_snapshots.sql' and
            scripts[89][3] == 'V89__notification_delivery_retry.sql' and
            scripts[90][3] == 'V90__live_activity_roles.sql' and
            scripts[91][3] == 'V91__server_presentation.sql' and
            scripts[92][3] == 'V92__project_business_state.sql' and
            scripts[93][3] == 'V93__minecraft_profile_activity.sql' and
            scripts[94][3] == 'V94__fixed_project_policy.sql' and
            scripts[95][3] == 'V95__project_progress_and_tasks.sql' and
            scripts[96][3] == 'V96__work_catalogue_tags.sql' and
            scripts[97][3] == 'V97__project_activity_and_likes.sql' and
            scripts[98][3] == 'V98__project_task_deadline_notices.sql' and
            scripts[99][3] == 'V99__project_private_media.sql' and
            scripts[100][3] == 'V100__announcement_search_summary.sql' and
            scripts[101][3] == 'V101__content_resource_references.sql' and
            scripts[102][3] == 'V102__project_completion_occurrences.sql' and
            scripts[103][3] == 'V103__work_credit_identity.sql' and
            scripts[104][3] == 'V104__project_post_image_order.sql' and
            scripts[105][3] == 'V105__closed_manifest_purges.sql',
            'Wrong core JAR migration inventory; expected V1–V105, without V72.')
    return dict(sorted(scripts.items()))


def identifier(value):
    require(ROLE.fullmatch(value), 'Use a lowercase PostgreSQL identifier (letters, digits and underscores).')
    return value


def check_ledger_uuid(value):
    parsed = UUID(value)
    require(str(parsed) == value and parsed.int != 0, 'Ledger UUID must be canonical and nonzero.')


def absolute_file(path, purpose):
    require(path.is_absolute() and path.is_file(), f'{purpose} must be an absolute path to a file.')
    return path.resolve()


def read_profiles(path):
    profiles = configparser.ConfigParser(interpolation=None, delimiters=('=',), strict=True)
    profiles.optionxform = str
    with path.open(encoding='utf-8') as file:
        profiles.read_file(file)
    require(not profiles.defaults(), 'PostgreSQL service file must not define DEFAULT settings.')
    return profiles


def read_profile(profiles, service):
    require(profiles.has_section(service), f'Missing [{service}] in PostgreSQL service file.')
    profile = dict(profiles[service])
    require({'host', 'port', 'dbname', 'user'} <= profile.keys() <= {'host', 'port', 'dbname', 'user', 'passfile'},
            f'[{service}] accepts only host, port, dbname, user and optional passfile.')
    require(profile['host'] in ('127.0.0.1', '::1') and re.fullmatch(r'[1-9][0-9]{0,4}', profile['port'])
            and 1024 <= int(profile['port']) <= 65535,
            f'[{service}] must specify one numeric loopback host and an explicit non-system port.')
    identifier(profile['dbname'])
    identifier(profile['user'])
    if 'passfile' in profile:
        absolute_file(Path(profile['passfile']), f'[{service}] passfile')
    return profile


class Psql:
    def __init__(self, executable, service_file):
        self.psql = absolute_file(executable, 'Stock PostgreSQL psql')
        services = absolute_file(service_file, 'Protected PostgreSQL service file')
        self.env = {key: value for key, value in os.environ.items() if not key.upper().startswith('PG')}
        self.env.update(PGSERVICEFILE=str(services), PGCLIENTENCODING='UTF8', PGCONNECT_TIMEOUT='5',
                        PGAPPNAME='laslog-offline-db',
                        PGOPTIONS='-c search_path=pg_catalog,pg_temp -c statement_timeout=30000 '
                                  '-c lock_timeout=2000 -c idle_in_transaction_session_timeout=30000',
                        LC_ALL='C')
        version = self.run([str(self.psql), '--version'], timeout=5).stdout.strip()
        require(re.fullmatch(r'psql \(PostgreSQL\) 18\.4(?:[ \t].*)?', version), 'Stock psql 18.4 is required.')

    def run(self, command, *, timeout, sql=None, detached=False):
        return subprocess.run(command, input=sql, capture_output=True, encoding='utf-8', errors='replace',
                              timeout=timeout, env=self.env, check=False, start_new_session=detached)

    def command(self, service, *, scram=False, database=None):
        connection = f'service={service}' + (' require_auth=scram-sha-256' if scram else '')
        if database is not None:
            connection += f' dbname={identifier(database)}'
        return [str(self.psql), '-X', '-W' if database is not None else '-w', '-qAt',
                '-v', 'ON_ERROR_STOP=1', '-v', 'VERBOSITY=terse', '-d', connection]

    def query(self, service, sql, *, write=False, scram=False):
        # No user DSN, password, evidence value, or psql variable appears in argv.
        try:
            result = self.run([*self.command(service, scram=scram), '-f', '-'], sql=sql, timeout=75)
        except (OSError, subprocess.TimeoutExpired):
            raise Blocked(f'[{service}] could not complete. ' + (
                'Write outcome may be unknown; inspect current state before retrying.' if write else
                'Check the isolated target and connection settings.')) from None
        if result.returncode:
            raise Blocked(f'[{service}] PostgreSQL refused the operation. ' + (
                'Do not retry blindly: check isolated PostgreSQL logs and current state.' if write else
                'Check isolated PostgreSQL logs, access, target schema and that all writers are stopped.'))
        return [json.loads(line) for line in result.stdout.splitlines() if line.strip()]

    def read(self, service, sql, *, scram=False):
        return self.query(service, READ_ONLY + sql + '\nROLLBACK;\n', scram=scram)


class Postgres(Psql):
    def __init__(self, args):
        super().__init__(args.psql, args.service_file)
        profiles = read_profiles(Path(self.env['PGSERVICEFILE']))
        wanted = [BUSINESS, LEDGER]
        if args.command == 'install':
            wanted.append(ADMIN)
        elif args.command == 'rotate-formal-epoch':
            wanted.append(RECOVERY)
        self.profiles = {}
        for service in wanted:
            profile = read_profile(profiles, service)
            require(profile['dbname'] not in {'postgres', 'template0', 'template1'},
                    f'[{service}] must name a dedicated database, not a system database.')
            self.profiles[service] = profile
        business, ledger = self.profiles[BUSINESS], self.profiles[LEDGER]
        require(business['dbname'] != ledger['dbname'] and business['user'] != ledger['user'],
                'Business and ledger must have distinct database names and login roles.')
        for service, target in ((ADMIN, ledger), (RECOVERY, business)):
            if service in self.profiles:
                maintenance = self.profiles[service]
                require(all(maintenance[key] == target[key] for key in ('host','port','dbname'))
                        and maintenance['user'] not in (business['user'], ledger['user']),
                        f'[{service}] must use the matching endpoint and a separate maintenance login.')

    def verify_target(self, service, target):
        profile = self.profiles[service]
        require(target['database'] == profile['dbname'] and target['role'] == profile['user'],
                f'[{service}] supplied an unexpected database or login role.')
        require(target['server_version'] == 180004 and target['primary'] and not target['template'],
                f'[{service}] must be a dedicated database on an isolated PostgreSQL 18.4 primary.')
        require(target['isolated'], f'[{service}] another client is connected; stop writers and fence reconnects.')


def business_state(db, scripts):
    target, shape, *rows = db.read(BUSINESS, TARGET + HISTORY)
    db.verify_target(BUSINESS, target)
    require(not shape['ledger_schema'], 'The business database contains a deletion ledger schema; keep databases distinct.')
    if not shape['history_schemas']:
        require(target['empty'], 'Business database is not empty and has no Flyway history; do not baseline or repair it.')
        require(target['can_install_business'], 'Business login needs CREATE on its database and USAGE/CREATE on public.')
        return 0, None
    require(shape['history_schemas'] == ['public'] and rows and shape['business_schema'],
            'Expected one public.flyway_schema_history and the laslog schema; do not relocate or repair history.')
    history, = rows
    require(history, 'Flyway history has no applied migration; preserve the database and investigate.')
    last_version = 0
    versions = iter(scripts)
    for rank, row in enumerate(history, 1):
        installed_rank, version, *_, success = row
        observed_version = int(version) if version and re.fullmatch(r'[1-9][0-9]*', version) else None
        expected_version = next(versions, None)
        if observed_version in (79, 80) and row[1:-1] != scripts[observed_version]:
            raise Blocked(f'V{version} is not the official people/invitation migration (possible early activity experiment). '
                          'Stop, preserve the database and arrange a separately reviewed migration; never repair checksums.')
        require(success is True and installed_rank == rank and observed_version == expected_version
                and expected_version is not None and row[1:-1] == scripts[expected_version],
                f'Flyway history diverges at installed rank {rank}; no baseline, repair or out-of-order adoption.')
        last_version = observed_version
    if last_version < 34:
        return last_version, None
    # Legacy name changes at V50. No checkpoint row is valid before the first successful replay.
    table = 'server_suppression_checkpoint' if last_version < 50 else 'suppression_checkpoint'
    target, checkpoint = db.read(BUSINESS, TARGET + CHECKPOINT.format(table=table))
    db.verify_target(BUSINESS, target)
    return last_version, checkpoint


def as_sql(value):
    return "E'" + value.replace('\\', '\\\\').replace("'", "''") + "'"


def ledger_acl(role, fmt, table):
    signature = FUNCTIONS[fmt]
    return f"""
    EXISTS (SELECT FROM pg_namespace n JOIN pg_roles owner ON owner.oid=n.nspowner
       JOIN pg_roles runtime ON runtime.rolname={role}
       JOIN pg_class r ON r.oid=to_regclass('{table}') AND r.relowner=owner.oid AND r.relkind='r'
       JOIN pg_class i ON i.oid=to_regclass('deletion_ledger.identity') AND i.relowner=owner.oid AND i.relkind='r'
       JOIN pg_proc p ON p.oid=to_regprocedure('{signature}') AND p.proowner=owner.oid
       WHERE n.nspname='deletion_ledger' AND NOT owner.rolcanlogin AND NOT owner.rolsuper
         AND runtime.rolcanlogin AND NOT runtime.rolsuper AND NOT runtime.rolcreaterole
         AND NOT runtime.rolcreatedb AND NOT runtime.rolreplication AND NOT runtime.rolbypassrls
         AND NOT pg_has_role(runtime.oid,owner.oid,'MEMBER')
         AND NOT has_database_privilege(runtime.oid,current_database(),'CREATE')
         AND has_schema_privilege(runtime.oid,n.oid,'USAGE') AND NOT has_schema_privilege(runtime.oid,n.oid,'CREATE')
         AND has_table_privilege(runtime.oid,i.oid,'SELECT') AND has_table_privilege(runtime.oid,r.oid,'SELECT')
         AND NOT has_table_privilege(runtime.oid,i.oid,'INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER,REFERENCES')
         AND NOT has_table_privilege(runtime.oid,r.oid,'INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER,REFERENCES')
         AND NOT has_any_column_privilege(runtime.oid,i.oid,'INSERT,UPDATE,REFERENCES')
         AND NOT has_any_column_privilege(runtime.oid,r.oid,'INSERT,UPDATE,REFERENCES')
         AND has_function_privilege(runtime.oid,p.oid,'EXECUTE') AND p.prosecdef
         AND 'search_path=pg_catalog, deletion_ledger'=ANY(p.proconfig)
         AND NOT EXISTS (SELECT FROM aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) a
                         WHERE a.grantee=0 AND a.privilege_type='EXECUTE')
         AND EXISTS (SELECT FROM pg_trigger t WHERE t.tgrelid=r.oid AND NOT t.tgisinternal
                     AND t.tgname='{table.split('.')[1]}_append_only' AND t.tgenabled IN ('O','A')
                     AND t.tgfoid=to_regprocedure('deletion_ledger.reject_change()')))
    """


def ledger_state(db, ledger_id):
    target, shape, *rows = db.read(LEDGER, TARGET + LEDGER_SHAPE)
    db.verify_target(LEDGER, target)
    if target['empty']:
        return None
    require(shape['identity'] and rows and len(rows[0]) == 1, 'Ledger identity is missing or not a singleton.')
    actual_id, head, fmt, singleton = rows[0][0]
    require(actual_id == ledger_id and singleton is True and head >= 0,
            'Ledger UUID or identity is wrong; do not recreate or replace the ledger.')
    require((fmt == 1 and shape['server_roots'] and not shape['roots'] and not shape['typed']) or
            (fmt in (2, 3) and shape['roots'] and not shape['server_roots'] and shape['typed']),
            'Unknown or mixed ledger format; preserve the database and investigate.')
    table = 'deletion_ledger.server_roots' if fmt == 1 else 'deletion_ledger.roots'
    stats = f"""
    SELECT json_build_array(count(*),count(DISTINCT sequence),coalesce(min(sequence),0),coalesce(max(sequence),0),
        (SELECT head FROM deletion_ledger.identity WHERE singleton), {ledger_acl('current_user', fmt, table)},
        to_regnamespace('laslog') IS NULL,
        NOT EXISTS (SELECT FROM pg_class WHERE relname='flyway_schema_history')) FROM {table};
    """
    target, (count, unique, low, high, current_head, acl, separate, no_flyway) = db.read(LEDGER, TARGET + stats)
    db.verify_target(LEDGER, target)
    require(separate and no_flyway, 'Ledger database contains LASLOG business objects or Flyway history.')
    require(current_head == head and count == unique == high == head and low == min(1, head),
            'Ledger prefix is incomplete or changed during inspection; preserve it and check independent evidence.')
    require(acl, 'Ledger runtime role, owner, append function or append-only trigger violates the ledger contract.')
    return fmt, head


def inspect(db, scripts, ledger_id):
    version, checkpoint = business_state(db, scripts)
    ledger = ledger_state(db, ledger_id)
    print(f'BUSINESS={f"V{version}" if version else "EMPTY"} TARGET=V{max(scripts)}', flush=True)
    if ledger is None:
        print('LEDGER=EMPTY', flush=True)
        require(not version, 'Existing business history must not be paired with a new empty ledger.')
        raise Blocked('For new databases, use the explicit clean install; no changes were made.')
    fmt, head = ledger
    print(f'LEDGER_FORMAT={fmt} LEDGER_HEAD={head}', flush=True)
    if checkpoint is None:
        print('BUSINESS_CHECKPOINT=NOT_RECORDED', flush=True)
    else:
        actual_id, sequence = checkpoint
        require(actual_id == ledger_id and 0 <= sequence <= head,
                'Business checkpoint mismatches the ledger UUID or is ahead of the ledger; stop and verify recovery evidence.')
        print(f'BUSINESS_CHECKPOINT={sequence} REPLAY_PENDING={head-sequence}', flush=True)
    if fmt == 1:
        raise Blocked('Ledger format 1: independently back up and explicitly run upgrade-server-roots.sql, then '
                      'upgrade-content-roots.sql as owner. Re-run preflight. No changes were made.')
    if fmt == 2:
        raise Blocked('Ledger format 2: independently back up and explicitly run upgrade-content-roots.sql as owner. '
                      'Re-run preflight. No changes were made.')
    require(version or head == 0, 'Do not start a new empty business database against a ledger with history; use recovery.')
    print(f'FLYWAY_PENDING={sum(v > version for v in scripts)}', flush=True)
    return version, checkpoint, head


def install(args, db, scripts):
    owner, role = identifier(args.ledger_owner), identifier(args.ledger_role)
    require(role == db.profiles[LEDGER]['user'] and owner not in (role, db.profiles[ADMIN]['user'], db.profiles[BUSINESS]['user']),
            'Ledger owner must be a separate NOLOGIN role and ledger-role must match the ledger service login.')
    require(business_state(db, scripts)[0] == 0, 'Install is only for a wholly empty business database.')
    runtime, = db.read(LEDGER, TARGET)
    db.verify_target(LEDGER, runtime)
    require(runtime['empty'], 'Install is only for a wholly empty independent ledger database.')
    admin, = db.read(ADMIN, TARGET)
    db.verify_target(ADMIN, admin)
    require(admin['empty'], 'Ledger owner connection does not point to an empty database.')
    source = (LEDGER_SQL / 'schema.sql').read_text(encoding='utf-8').splitlines()
    begin = source.index('BEGIN;')
    require(source[-1] == 'COMMIT;', 'Unexpected schema.sql transaction boundary.')
    schema = '\n'.join(source[begin+1:-1])
    sql = f"""
BEGIN;
SET LOCAL synchronous_commit = on;
SELECT (current_database()={as_sql(admin['database'])} AND current_user={as_sql(admin['role'])}
        AND current_setting('server_version_num')::integer=180004 AND NOT pg_is_in_recovery()
        AND {ISOLATED} AND {EMPTY}) AS isolated_empty
\\gset
\\if :isolated_empty
  SET LOCAL ROLE "{owner}";
  SELECT EXISTS (SELECT FROM pg_roles WHERE rolname=current_user AND NOT rolcanlogin AND NOT rolsuper) AS no_login
  \\gset
  \\if :no_login
    SELECT {as_sql(args.ledger_id)} AS ledger_id, {as_sql(role)} AS ledger_role
    \\gset
{schema}
    SELECT ({ledger_acl(as_sql(role), 3, 'deletion_ledger.roots')}
       AND EXISTS (SELECT FROM deletion_ledger.identity WHERE singleton AND ledger_id=:'ledger_id'::uuid
                   AND format_version=3 AND head=0)) AS install_ok
    \\gset
    \\if :install_ok
      COMMIT;
      SELECT '"INSTALLED"';
    \\endif
  \\endif
\\endif
"""
    require(db.query(ADMIN, sql, write=True) == ['INSTALLED'],
            'Ledger install guard refused target/roles before commit; no schema was installed.')
    print('LEDGER_FORMAT=3 LEDGER_HEAD=0 BUSINESS=EMPTY; configure external settings, then let the application migrate.')


def rotate(args, db, scripts):
    evidence_file = absolute_file(args.evidence_file, 'Reviewed offline evidence JSON')
    require(evidence_file.stat().st_size <= 16384, 'Offline evidence file is too large.')
    witness = json.loads(evidence_file.read_text(encoding='utf-8'))
    require(type(witness) is dict and witness.keys() == ROTATION_WITNESS, 'Offline evidence fields are missing or unexpected.')
    require(all((type(value) is int or (type(value) is str and len(value) <= 512
                and all(char.isprintable() for char in value))) for value in witness.values()),
            'Offline evidence values must be integers or bounded printable strings.')
    require(type(witness['ledger_through']) is int and witness['ledger_id'] == args.ledger_id,
            'Evidence ledger UUID or head has the wrong value or type.')
    version, checkpoint, head = inspect(db, scripts, args.ledger_id)
    require(version >= 85 and checkpoint == [args.ledger_id, head] and witness['ledger_through'] == head,
            'Offline rotation requires official V85+ and the independently verified ledger head fully replayed.')
    target, = db.read(RECOVERY, TARGET)
    db.verify_target(RECOVERY, target)
    witness['confirmation'] = args.confirm
    variables = ', '.join(f'{as_sql(str(value))} AS {key}' for key, value in sorted(witness.items()))
    db.query(RECOVERY, f'SELECT {variables}\n\\gset\n' + ROTATION.read_text(encoding='utf-8'), write=True)
    print('FORMAL_EPOCH_ROTATED; keep ingress closed and verify the new formal stream and current security state.')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(dest='command', required=True)
    for mode in ('install', 'preflight', 'recovery-check', 'rotate-formal-epoch'):
        sub = modes.add_parser(mode)
        sub.add_argument('--psql', type=Path, required=True, help='Absolute path to stock PostgreSQL 18.4 psql')
        sub.add_argument('--service-file', type=Path, required=True, help='Protected isolated PostgreSQL service file')
        sub.add_argument('--ledger-id', required=True, help='Pinned independent deletion ledger UUID')
        if mode == 'install':
            sub.add_argument('--ledger-owner', required=True, help='Preprovisioned NOLOGIN schema owner')
            sub.add_argument('--ledger-role', required=True, help='Preprovisioned minimal ledger runtime login')
            sub.add_argument('--confirm', choices=['clean-install'], required=True)
        if mode == 'recovery-check':
            sub.add_argument('--expected-ledger-head', type=int, required=True, help='Independently witnessed latest head')
        if mode == 'rotate-formal-epoch':
            sub.add_argument('--evidence-file', type=Path, required=True, help='Absolute path to reviewed offline evidence JSON')
            sub.add_argument('--confirm', choices=['OFFLINE-Reconciled-Formal-Epoch'], required=True)
    args = parser.parse_args()
    try:
        check_ledger_uuid(args.ledger_id)
        scripts = approved_files()
        db = Postgres(args)
        if args.command == 'install':
            install(args, db, scripts)
        elif args.command == 'rotate-formal-epoch':
            rotate(args, db, scripts)
        else:
            version, checkpoint, head = inspect(db, scripts, args.ledger_id)
            if args.command == 'recovery-check':
                require(version and head == args.expected_ledger_head,
                        'Recovery requires an existing business history and the independently witnessed ledger head.')
                require(checkpoint == [args.ledger_id, head],
                        'Recovery replay is not proven complete; use the compatible application while isolated, then recheck.')
                print('RECOVERY_DB_CHECK_OK; external freshness, storage and security verification are still required.')
            else:
                print('PREFLIGHT_OK; no changes made. Flyway migration and ledger replay belong to the application.')
        return 0
    except Blocked as error:
        print(f'BLOCKED: {error}', file=sys.stderr)
    except configparser.Error:
        print('BLOCKED: Invalid service file syntax (contents are not printed).', file=sys.stderr)
    except (BadZipFile, OSError, subprocess.TimeoutExpired, ValueError, TypeError):
        print('BLOCKED: Could not read expected package, service, evidence or PostgreSQL output.', file=sys.stderr)
    return 1


if __name__ == '__main__':
    sys.exit(main())
