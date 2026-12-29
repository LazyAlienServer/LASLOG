#!/usr/bin/env python3
"""Assemble and verify one clean LASLOG candidate without rebuilding its application."""
import argparse
import hashlib
import json
import posixpath
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import subprocess
import sys
import tarfile
import tomllib
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from prepare_sso_sdk import ARTIFACT, ARTIFACT_SHA256, VERSION as SDK_VERSION

ROOT = Path(__file__).resolve().parents[2]
GRADLE = ROOT / 'back-end/laslog-server/build.gradle.kts'
MIGRATION_LOCATION = 'db/migration/'
LAUNCHER = 'org.las.log.LasLogApplication'
OFFLINE_FLAG = b'--offline-community-upgrade'
MIGRATION_SOURCES = GRADLE.parent / 'laslog-core/src/main/resources' / MIGRATION_LOCATION
MIGRATION = re.compile(r'V([1-9][0-9]*)__[^/]+\.sql')
NUMBER = r'(?:0|[1-9][0-9]*)'
VERSION = re.compile(rf'{NUMBER}\.{NUMBER}\.{NUMBER}(?:-rc\.{NUMBER})?')
SHA = r'[0-9a-f]{64}'
DEPLOYMENT = ('deploy/laslog.py', 'deploy/website.py', 'deploy/configure.toml', 'deploy/host-files.toml',
              'deploy/compose.yml', 'deploy/Dockerfile',
              'deploy/Dockerfile.dockerignore', 'deploy/nginx.conf.example',
              'deploy/database/laslog_db.py', 'deploy/database/provision.py', 'deploy/database/pg_service.conf.example',
              'tools/community-preflight/fixed-project-policy-review.py',
              'tools/community-preflight/work-credit-v103.sql')
VERSIONED_TOOLS = ('deploy/laslog.py', 'deploy/database/laslog_db.py',
                   'deploy/Dockerfile', 'deploy/Dockerfile.dockerignore',
                   'tools/community-preflight/fixed-project-policy-review.py')


def require(condition, message):
    if not condition:
        raise ValueError(message)


def package_version():
    versions = re.findall(r'^    version = "([^"\n]+)"$', GRADLE.read_text('utf-8'), re.M)
    require(len(versions) == 1 and VERSION.fullmatch(versions[0]), 'Expected a canonical Gradle version')
    return versions[0]


def identity(commit, run_id):
    require(re.fullmatch(r'[0-9a-f]{40}', commit) and re.fullmatch(r'[0-9]+', run_id),
            'Expected a full GitHub commit SHA and numeric run ID')
    return {'component': 'LASLOG', 'version': package_version(), 'commit': commit, 'runId': run_id}


def checkout(receipt):
    head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    require(head == receipt['commit'], 'Checkout is not the requested commit')
    require(not subprocess.check_output(['git', 'status', '--porcelain', '-z'], cwd=ROOT),
            'Candidate packaging requires a clean checkout')


def digest(stream):
    return hashlib.file_digest(stream, 'sha256').hexdigest()


def file_digest(path):
    require(path.is_file() and not path.is_symlink(), f'Expected regular file: {path.name}')
    with path.open('rb') as stream:
        return digest(stream)


def write_json(path, value):
    path.write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8', newline='\n')


def guide_sources(version):
    """Single mapping for source checks, the distribution and ZIP verification."""
    operations = ROOT / 'docs/zh-CN/operations'
    return {
        'README.md': ROOT / f'docs/releases/{version}.md',
        **{f'guide/{name}.md': operations / f'{name}.md' for name in
           ('configuration', 'recovery', 'independent-browser-sessions', 'runbook', 'monitoring')},
        'guide/browser-sessions.en.md': ROOT / 'docs/operations/independent-browser-sessions.md',
        **{f'guide/{name}{suffix}.md': ROOT / folder / f'{name}.md'
           for name in ('project-governance-impact', 'work-credit-impact')
           for suffix, folder in (('', 'docs/zh-CN/operations'), ('.en', 'docs/operations'))},
        'guide/gateway.md': ROOT / 'docs/zh-CN/gateway/register-and-bind.md',
    }


def render_guide(source, destination, paths, commit):
    """Resolve checkout links against the smaller distribution layout."""
    def link(match):
        label, location = match.groups()
        if location.startswith(('#', 'https://', 'http://', 'mailto:')):
            return match.group()
        name, sep, fragment = location.partition('#')
        path = (source.parent / name).resolve()
        require(path.exists() and path.is_relative_to(ROOT), f'Invalid guide link in {source.name}: {location}')
        if path in paths:
            target = posixpath.relpath(paths[path], posixpath.dirname(destination) or '.')
        else:
            relative = path.relative_to(ROOT).as_posix()
            target = f'https://github.com/LazyAlienServer/LASLOG/blob/{commit}/{relative}'
        return f'[{label}]({target}{sep}{fragment})'
    return re.sub(r'\[([^\]\n]+)\]\(([^)\n ]+)\)', link, source.read_text('utf-8'))


def jars(version):
    return tuple(f'laslog-server-{version}{suffix}.jar' for suffix in ('', '-core', '-host-tool'))


def schema_version(core):
    migrations = {}
    for member in core.infolist():
        if member.is_dir() or not member.filename.startswith(MIGRATION_LOCATION):
            continue
        name = member.filename.removeprefix(MIGRATION_LOCATION)
        match = MIGRATION.fullmatch(name)
        require(match, f'Noncanonical packaged migration: {name!r}')
        version = int(match[1])
        require(version not in migrations, f'Duplicate packaged migration version: {version}')
        migrations[version] = name
    require(migrations, 'No versioned migrations in the packaged core JAR')
    # Flyway permits numeric gaps. Compare with the full inventory so a missing
    # migration (including the latest) cannot be mistaken for an intentional gap.
    sources = {path.relative_to(MIGRATION_SOURCES).as_posix() for path in MIGRATION_SOURCES.rglob('*.sql')}
    require(set(migrations.values()) == sources, 'Packaged migration list differs from the checkout')
    return max(migrations)


def assets(version):
    return (f'laslog-{version}.zip', f'laslog-web-{version}.zip',
            f'laslog-{version}.tar.gz', f'laslog-{version}.image-id', 'release.json')


def write_sums(path, sums):
    path.write_text(''.join(f'{value}  {name}\n' for name, value in sums.items()),
                    encoding='utf-8', newline='\n')


def read_sums(data):
    require(data.endswith(b'\n'), 'Missing final LF in checksum manifest')
    result = {}
    for line in data.decode('utf-8').split('\n')[:-1]:
        match = re.fullmatch(rf'({SHA})  (\S(?:[^\x00-\x1f\x7f]*\S)?)', line)
        require(match, 'Malformed checksum line')
        value, name = match.groups()
        require(name not in result, f'Duplicate checksum entry: {name}')
        result[name] = value
    return result


def verify_sums(data, expected):
    require(read_sums(data) == expected, 'Missing, unexpected or mismatched checksum')


def entry(path):
    info = ZipInfo(path)
    info.create_system = 3
    info.external_attr = 0o100644 << 16
    info.compress_type = ZIP_DEFLATED
    return info


def render_tool(source, version):
    """Bind the same reviewed versions into the host commands and the image build context."""
    require(VERSION.fullmatch(version) and VERSION.fullmatch(SDK_VERSION), 'Invalid deployment version')
    text = source.read_bytes()
    require(b'@LASLOG_VERSION@' in text, 'Missing deployment version marker')
    return text.replace(b'@LASLOG_VERSION@', version.encode('ascii')).replace(b'@SDK_VERSION@', SDK_VERSION.encode('ascii'))


def _verify_launcher_class(data):
    # JVM constant-pool entries are tagged; an exact Utf8 value is not a substring of a lookalike flag.
    malformed = 'Invalid LASLOG launcher class file'
    require(len(data) >= 10 and data.startswith(b'\xca\xfe\xba\xbe'), malformed)
    name = LAUNCHER.replace('.', '/').encode('ascii')
    widths = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4,
              12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}
    count = int.from_bytes(data[8:10], 'big')
    index, offset = 1, 10
    names, classes = set(), {}
    has_flag = False
    while index < count:
        require(offset < len(data), malformed)
        tag = data[offset]
        offset += 1
        if tag == 1:  # CONSTANT_Utf8
            require(offset + 2 <= len(data), malformed)
            width = int.from_bytes(data[offset:offset + 2], 'big')
            offset += 2
            end = offset + width
            require(end <= len(data), malformed)
            if data.startswith(name, offset, end) and width == len(name):
                names.add(index)
            has_flag |= width == len(OFFLINE_FLAG) and data.startswith(OFFLINE_FLAG, offset, end)
        else:
            require(tag in widths, malformed)
            end = offset + widths[tag]
            require(end <= len(data), malformed)
            if tag == 7:  # CONSTANT_Class
                classes[index] = int.from_bytes(data[offset:end], 'big')
            if tag in (5, 6):  # Long and double occupy two constant-pool slots.
                index += 1
                require(index < count, malformed)
        index += 1
        offset = end
    require(offset + 8 <= len(data), malformed)
    this_class = int.from_bytes(data[offset + 2:offset + 4], 'big')
    require(classes.get(this_class) in names, 'Unexpected LASLOG launcher class name')
    require(has_flag, 'Application launcher is missing the exact offline upgrade flag')


def _verify_offline_entry(jar):
    path = 'BOOT-INF/classes/' + LAUNCHER.replace('.', '/') + '.class'
    launcher = [member for member in jar.infolist() if member.filename == path]
    require(len(launcher) == 1, 'Expected one LASLOG launcher class')
    manifest = [member for member in jar.infolist() if member.filename.upper() == 'META-INF/MANIFEST.MF']
    require(len(manifest) == 1 and manifest[0].filename == 'META-INF/MANIFEST.MF',
            'Expected one canonical application JAR manifest')
    headers = []
    for line in jar.read(manifest[0]).splitlines():
        if line.startswith(b' '):
            require(headers and headers[-1], 'Invalid application JAR manifest continuation')
            headers[-1] += line[1:]
        else:
            headers.append(line)
    main_end = headers.index(b'') if b'' in headers else len(headers)
    start_classes = [(index, value) for index, line in enumerate(headers)
                     for key, _, value in (line.partition(b':'),) if key.lower() == b'start-class']
    require(len(start_classes) == 1 and start_classes[0][0] < main_end
            and start_classes[0][1] == b' ' + LAUNCHER.encode('ascii'),
            'Expected one LASLOG Start-Class in the application JAR manifest')
    _verify_launcher_class(jar.read(launcher[0]))


def package(backend, frontend, output, receipt):
    checkout(receipt)
    version = receipt['version']
    app, core, host = jars(version)
    jar_hashes = {name: file_digest(backend / name) for name in (app, core, host)}
    verify_sums((backend / 'SHA256SUMS').read_bytes(), jar_hashes)
    for executable in (app, host):
        with ZipFile(backend / executable) as jar:
            core_entry = f'BOOT-INF/lib/{core}'
            require(sum(member.filename == core_entry for member in jar.infolist()) == 1,
                    'Expected one embedded core JAR')
            with jar.open(core_entry) as embedded:
                require(digest(embedded) == jar_hashes[core], 'Executable contains a different core JAR')
            if executable == app:
                _verify_offline_entry(jar)
                with jar.open(f'BOOT-INF/lib/{ARTIFACT}-{SDK_VERSION}.jar') as starter:
                    require(digest(starter) == ARTIFACT_SHA256, 'Unreviewed Starter in executable JAR')
    files = {f'backend/{name}': backend / name for name in (app, core, host)}
    for label, folder in [('backend', backend), ('frontend', frontend)]:
        files[f'provenance/{label}-tests.txt'] = folder / 'TEST-SUMMARY.txt'
    site = frontend / 'web-dist'
    require((site / 'index.html').is_file() and any((site / '_nuxt').glob('*.js')),
            'Expected the browser-tested site with client bundles')
    for path in sorted(site.rglob('*')):
        require(not path.is_symlink(), f'Unexpected site symlink: {path.name}')
        if path.is_file():
            files[path.relative_to(frontend).as_posix()] = path
    # Package only versioned operational inputs, not arbitrary checkout files.
    paths = subprocess.check_output([
        'git', 'ls-files', '-z', '--', 'LICENSE', 'back-end/laslog-server/config/*.yml.example',
        'tools/deletion-ledger/*.sql', 'tools/recovery/*.sql', 'deploy/monitoring',
    ], cwd=ROOT).decode().split('\0')
    for path in filter(None, paths):
        files[path.removeprefix('back-end/laslog-server/')] = ROOT / path
    for relative in DEPLOYMENT:
        files[relative] = ROOT / relative
    guides = guide_sources(version)
    files.update(guides)
    paths = {source.resolve(): name for name, source in files.items()}
    paths[(ROOT / 'deploy/monitoring').resolve()] = 'deploy/monitoring'
    with ZipFile(backend / core) as tested_core:
        schema = schema_version(tested_core)
    manifest = dict(receipt, sourceCommit=receipt['commit'], checkoutDirty=False,
                    productionApproved=False, schemaVersion=schema, minimumJava=21,
                    starterVersion=SDK_VERSION, starterSha256=ARTIFACT_SHA256)
    output.mkdir()
    full_name, site_name, *_ = assets(version)
    with ZipFile(output / full_name, 'x') as full:
        for relative, source in sorted(files.items()):
            require(source.is_file() and not source.is_symlink(), f'Expected regular file: {relative}')
            if relative in guides:
                full.writestr(entry(relative), render_guide(source, relative, paths, receipt['commit']))
            elif relative in VERSIONED_TOOLS:
                full.writestr(entry(relative), render_tool(source, version))
            else:
                with source.open('rb') as data, full.open(entry(relative), 'w') as member:
                    shutil.copyfileobj(data, member)
        full.writestr(entry('provenance/release.json'), json.dumps(manifest, indent=2) + '\n')
        sums = {}
        for member in full.infolist():
            with full.open(member) as stream:
                sums[member.filename] = digest(stream)
        full.writestr(entry('SHA256SUMS'), ''.join(f'{value}  {name}\n' for name, value in sums.items()))
    # Copy only the exact, already packaged public files. No console or server settings.
    with ZipFile(output / full_name) as full, ZipFile(output / site_name, 'x') as web:
        for path in sums:
            if path.startswith('web-dist/'):
                with full.open(path) as src, web.open(entry(path), 'w') as dst:
                    shutil.copyfileobj(src, dst)
    write_json(output / 'release.json', receipt)


def zip_hashes(archive):
    result = {}
    for member in archive.infolist():
        name = member.filename
        path = PurePosixPath(name)
        require(name == member.orig_filename and path.as_posix() == name and not path.is_absolute()
                and '..' not in path.parts and not set(name) & {'\\', ':', '\x00'}
                and not member.is_dir() and stat.S_ISREG(member.external_attr >> 16)
                and name not in result, f'Unexpected ZIP member: {name!r}')
        with archive.open(member) as stream:
            result[name] = digest(stream)
    return result


def verify_zips(output, receipt):
    version = receipt['version']
    full_name, web_name, *_ = assets(version)
    with ZipFile(output / full_name) as full:
        sums = zip_hashes(full)
        del sums['SHA256SUMS']
        verify_sums(full.read('SHA256SUMS'), sums)
        embedded = json.loads(full.read('provenance/release.json').decode('utf-8'))
        require(all(embedded.get(key) == value for key, value in receipt.items())
                and embedded.get('checkoutDirty') is False and embedded.get('sourceCommit') == receipt['commit'],
                'Distribution receipt is dirty or does not match the candidate')
        app, core, host = jars(version)
        require({*(f'backend/{name}' for name in (app, core, host)), *DEPLOYMENT,
                 'provenance/backend-tests.txt', 'provenance/frontend-tests.txt'} <= sums.keys(),
                'Incomplete distribution ZIP')
        for name in guide_sources(version):
            require(name in sums and full.read(name).decode('utf-8').strip(), f'Missing or empty guide: {name}')
        for relative in VERSIONED_TOOLS:
            require(full.read(relative) == render_tool(ROOT / relative, version),
                    'Distribution tools do not match the release and SDK versions')
        credit_review = 'tools/community-preflight/work-credit-v103.sql'
        require(full.read(credit_review) == (ROOT / credit_review).read_bytes(),
                'V103 attribution review differs from the candidate source')
        with full.open(f'backend/{core}') as member, ZipFile(member) as tested_core:
            schema = embedded.get('schemaVersion')
            require(type(schema) is int and schema == schema_version(tested_core),
                    'Distribution schema version does not match the packaged migrations')
    site = {name: value for name, value in sums.items() if name.startswith('web-dist/')}
    with ZipFile(output / web_name) as web:
        require('web-dist/index.html' in site and site == zip_hashes(web), 'Standalone site ZIP differs from full ZIP')
    return sums[f'backend/{app}']


def verify_description(release):
    with (release / 'deploy/configure.toml').open('rb') as stream:
        spec = tomllib.load(stream)
    version = spec.get('config_version')
    require(spec.keys() == {'format', 'config_version', 'component', 'name', 'fields'}
            and type(spec.get('format')) is int and spec['format'] == 1
            and type(version) is int and version > 0
            and spec.get('component') == 'laslog' and spec.get('name') == 'LASLOG',
            'Invalid LASLOG configuration description header')
    # Validate the public contract without maintaining a second copy of the questionnaire.
    fields = spec['fields']
    require(isinstance(fields, list) and fields, 'Missing LASLOG configuration fields')
    seen = {}
    for field in fields:
        require(isinstance(field, dict), 'Invalid configuration field')
        key, kind, label = field.get('key'), field.get('type'), field.get('label')
        require(isinstance(key, str) and re.fullmatch(r'[a-z][a-z0-9_-]*(?:\.[a-z][a-z0-9_-]*)*', key)
                and key not in seen and isinstance(kind, str) and kind
                and isinstance(label, str) and label.strip() and type(field.get('required', False)) is bool,
                'Invalid or duplicate LASLOG configuration field')
        if 'depends_on' in field:
            require(seen.get(field['depends_on']) == 'boolean', f'Invalid dependency for {key}')
        if kind in ('private_file', 'secret'):
            require('default' not in field, f'Sensitive field cannot have a default: {key}')
        if 'default' in field:
            value = field['default']
            expected = {'boolean': bool, 'integer': int}.get(kind, str)
            require(type(value) is expected, f'Incorrect default type for {key}')
            if kind == 'integer':
                require(field.get('min', value) <= value <= field.get('max', value), f'Invalid bounds for {key}')
        seen[key] = kind
    require({'site', 'issuer', 'domain', 'storage', 'web_root', 'psql', 'ledger_id'} <= seen.keys()
            and all(seen.get(key) == 'private_file' for key in ('handoff', 'service_file', 'tls_key')),
            'Missing site bindings or unprotected private inputs')
    return version


def verify_host_files(release):
    path = release / 'deploy/host-files.toml'
    require(path.is_file() and not path.is_symlink() and path.stat().st_size <= 4096, 'Missing or unsafe host file manifest')
    spec = tomllib.loads(path.read_text('utf-8'))
    required = {
        'backup': {'website.json', 'nginx.conf', 'compose.env', 'config/application.yml', 'config/host-tool.yml',
                   'release/deploy/configure.toml'},
        'confirm': {'nginx.conf', 'config/application.yml', 'config/host-tool.yml', 'release/SHA256SUMS'},
        'optional': {'minecraft.yml', 'compose.minecraft.yml'},
    }
    require(spec.keys() == {'format', *required} and type(spec['format']) is int and spec['format'] == 1,
            'Wrong host file manifest format')
    additional = re.compile(r'config/[a-zA-Z0-9][a-zA-Z0-9_-]{0,62}\.(?:yml|yaml|toml|json|conf)')
    coverage = {}
    extra = set()
    fixed = set().union(*required.values())
    for field, minimum in required.items():
        names = spec[field]
        require(isinstance(names, list) and all(isinstance(name, str) for name in names),
                f'Unsafe host file coverage: {field}')
        unique = coverage[field] = set(names)
        require(minimum <= unique and len(unique) == len(names) and unique & fixed == minimum,
                f'Unsafe host file coverage: {field}')
        extra.update(unique - minimum)
    require(len(extra) <= 16 and all(additional.fullmatch(name) for name in extra),
            'Unexpected additional host configuration path')
    require(not coverage['optional'] & (coverage['backup'] | coverage['confirm']),
            'Invalid optional host file coverage')
    return spec


def verify_distribution(release):
    release = release.absolute()
    python = [sys.executable, '-E', '-s', '-B', '-X', 'utf8']
    subprocess.run([*python, 'deploy/laslog.py', 'verify'], cwd=release, check=True)
    version = verify_description(release)
    verify_host_files(release)
    for action, options in {'plan': ('--admin-service-file', '--business-system-id'),
                            'apply': ('--confirm', 'create-new-site'),
                            'review': ('--psql', '--output'),
                            'resume': ('--review', 'resume-new-site'),
                            'wizard': ('--result', '--output')}.items():
        usage = subprocess.check_output([*python, 'deploy/database/provision.py', action, '--help'],
                                        cwd=release, encoding='utf-8')
        require(all(option in usage for option in options), f'Invalid provision {action} entry point')
    # Valid, non-secret choices; .test names are never resolved by migrate-options.
    choices = {'site': 'candidate', 'issuer': 'sso.laslog.test', 'domain': 'logs.laslog.test',
               'idle_days': 7, 'absolute_days': 21, 'minecraft.enabled': True,
               'minecraft.activity': False, 'minecraft.waiting_server': 'lobby'}
    command = [*python, 'deploy/website.py', 'migrate-options', '--from-version']
    supplied = json.dumps(choices, sort_keys=True)
    for source in (1, version):
        result = subprocess.run([*command, str(source)], cwd=release, input=supplied,
                                encoding='utf-8', capture_output=True)
        require(result.returncode == 0, f'LASLOG migrate-options from {source} failed')
        require(json.dumps(json.loads(result.stdout), sort_keys=True) == supplied,
                'LASLOG migrate-options changed the supplied choices')
    rejected = subprocess.run([*command, str(version + 1)], cwd=release, input=supplied,
                              encoding='utf-8', capture_output=True)
    require(rejected.returncode == 1 and not rejected.stdout and rejected.stderr.strip()
            and 'Traceback' not in rejected.stderr, 'LASLOG did not safely reject a newer configuration version')
    for tool in ('laslog.py', 'website.py'):
        stage = [*python, f'deploy/{tool}', 'upgrade-stage']
        usage = subprocess.check_output([*stage, '--help'], cwd=release, encoding='utf-8')
        require('--target {93,94,102,105}' in usage and '--approval-stdin' in usage,
                'The extracted upgrade command does not offer the fixed offline hops')
        options = ('--psql', '/psql', '--service-file', '/profiles', '--storage', '/volume',
                   '--ledger-id', '00000000-0000-0000-0000-000000000001') if tool == 'laslog.py' else ()
        for extra in (('--target', '103'), ('--target', '105', '--repair')):
            result = subprocess.run([*stage, *options, *extra], cwd=release, stdin=subprocess.DEVNULL,
                                    capture_output=True)
            require(result.returncode == 2 and not result.stdout and b'Traceback' not in result.stderr,
                    'The extracted upgrade command did not reject an unsupported invocation')
    print('LASLOG host file manifest, configuration, provisioning and offline upgrade CLI verified.')


def verify_image(output, version, jar_digest):
    _, _, tar_name, id_name, _ = assets(version)
    image_id = (output / id_name).read_bytes().decode('ascii')
    require(re.fullmatch(rf'sha256:{SHA}\n', image_id), 'Invalid image ID file')
    config_sha = image_id.removeprefix('sha256:').strip()
    manifest = config = None
    config_name = None
    members = set()
    with tarfile.open(output / tar_name, 'r|gz') as archive:
        for member in archive:
            if member.isdir():
                continue
            name = member.name
            require(member.isfile() and name not in members, f'Unexpected image archive entry: {name}')
            members.add(name)
            if name == 'manifest.json':
                manifest = json.load(archive.extractfile(member))
            if name in {f'{config_sha}.json', f'blobs/sha256/{config_sha}'}:
                require(config is None, 'Multiple matching image configurations')
                raw = archive.extractfile(member).read()
                require(hashlib.sha256(raw).hexdigest() == config_sha, 'Image config differs from image ID')
                config = json.loads(raw)
                config_name = name
    require(isinstance(manifest, list) and len(manifest) == 1 and config is not None,
            'Expected a single complete Docker image archive')
    image, = manifest
    require(image['RepoTags'] == [f'laslog:{version}'] and image['Config'] == config_name
            and image['Layers'] and set(image['Layers']) <= members, 'Wrong tag or incomplete Docker image')
    labels = config['config']['Labels']
    require(labels.get('org.opencontainers.image.version') == version
            and labels.get('org.laslog.jar.sha256') == jar_digest,
            'Docker image metadata does not match the packaged executable JAR')


def finish(output, receipt):
    require(json.loads((output / 'release.json').read_bytes().decode('utf-8')) == receipt,
            'Candidate receipt does not match the requested version, commit and run')
    version = receipt['version']
    verify_image(output, version, verify_zips(output, receipt))
    names = assets(version)
    require({path.name for path in output.iterdir()} == set(names), 'Unexpected files in candidate staging')
    hashes = {name: file_digest(output / name) for name in names}
    write_sums(output / 'SHA256SUMS', hashes)
    # Retain the compatibility checksums for CI consumers; GitHub Releases use SHA256SUMS.
    for name in names[:2]:
        write_sums(output / f'{name}.sha256', {name: hashes[name]})
    write_sums(output / 'IMAGE-SHA256SUMS', {name: hashes[name] for name in names[2:4]})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(dest='mode', required=True)
    modes.add_parser('version')
    check = modes.add_parser('check-tag')
    check.add_argument('tag')
    check.add_argument('commit')
    build = modes.add_parser('package')
    build.add_argument('backend', type=Path)
    build.add_argument('frontend', type=Path)
    complete = modes.add_parser('finish')
    extracted = modes.add_parser('verify-distribution', help='Check the candidate extracted as a Git-external release directory')
    extracted.add_argument('release', type=Path)
    for mode in (build, complete):
        mode.add_argument('output', type=Path)
        mode.add_argument('commit')
        mode.add_argument('run_id')
    args = parser.parse_args()
    if args.mode == 'version':
        print(package_version())
    elif args.mode == 'check-tag':
        version = package_version()
        require(args.tag == f'v{version}', f'Tag must exactly match built-in version v{version}')
        checkout({'commit': args.commit})
        print(version)
    elif args.mode == 'package':
        package(args.backend, args.frontend, args.output, identity(args.commit, args.run_id))
    elif args.mode == 'verify-distribution':
        verify_distribution(args.release)
    else:
        finish(args.output, identity(args.commit, args.run_id))


if __name__ == '__main__':
    main()
