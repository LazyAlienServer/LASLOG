#!/usr/bin/env python3
"""Package the outputs of a single successful candidate workflow, never a local runtime."""
import argparse
import hashlib
import json
import posixpath
from pathlib import Path
import re
import shutil
import subprocess
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from prepare_sso_sdk import ARTIFACT, ARTIFACT_SHA256, VERSION as SDK_VERSION

ROOT = Path(__file__).resolve().parents[2]
VERSION = '0.1.0-rc.2'
DEPLOYMENT = ('deploy/laslog.py', 'deploy/compose.yml', 'deploy/Dockerfile',
              'deploy/Dockerfile.dockerignore', 'deploy/nginx.conf.example',
              'deploy/database/laslog_db.py', 'deploy/database/pg_service.conf.example')


def digest(stream):
    return hashlib.file_digest(stream, 'sha256').hexdigest()


def render_guide(source, destination, paths, commit, dirty):
    """Resolve checkout links against the smaller distribution layout."""
    def link(match):
        label, location = match.groups()
        if location.startswith(('#', 'https://', 'http://', 'mailto:')):
            return match.group()
        name, sep, fragment = location.partition('#')
        path = (source.parent / name).resolve()
        if not path.exists() or not path.is_relative_to(ROOT):
            raise ValueError(f'Invalid guide link in {source.name}: {location}')
        if path in paths:
            target = posixpath.relpath(paths[path], posixpath.dirname(destination) or '.')
        else:
            relative = path.relative_to(ROOT).as_posix()
            if dirty:
                return f'{label}（源码：`{relative}`）'
            target = f'https://github.com/LazyAlienServer/LASLOG/blob/{commit}/{relative}'
        return f'[{label}]({target}{sep}{fragment})'
    return re.sub(r'\[([^\]\n]+)\]\(([^)\n ]+)\)', link, source.read_text('utf-8'))


def checksum(target):
    with target.open('rb') as stream:
        line = f'{digest(stream)}  {target.name}\n'
    (target.parent / f'{target.name}.sha256').write_text(line, encoding='ascii', newline='\n')
    print(line, end='')


def package(backend, frontend, output):
    commit = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    dirty = bool(subprocess.check_output(['git', 'status', '--porcelain', '-z'], cwd=ROOT))
    name = f'laslog-server-{VERSION}'
    files = {f'backend/{name}{suffix}.jar': backend / f'{name}{suffix}.jar'
             for suffix in ('', '-core', '-host-tool')}
    with ZipFile(backend / f'{name}.jar') as app:
        with app.open(f'BOOT-INF/lib/{ARTIFACT}-{SDK_VERSION}.jar') as starter:
            if digest(starter) != ARTIFACT_SHA256:
                raise ValueError('Unreviewed Starter in executable JAR')
    for label, folder in [('backend', backend), ('frontend', frontend)]:
        files[f'provenance/{label}-tests.txt'] = folder / 'TEST-SUMMARY.txt'
    site = frontend / 'web-dist'
    if not (site / 'index.html').is_file() or not any((site / '_nuxt').glob('*.js')):
        raise ValueError('Expected the generated site with client bundles')
    for path in sorted(site.rglob('*')):
        if path.is_file():
            files[path.relative_to(frontend).as_posix()] = path
    # Package only versioned operational inputs, not arbitrary files from the checkout.
    paths = subprocess.check_output([
        'git', 'ls-files', '-z', '--', 'LICENSE', 'back-end/laslog-server/config/*.yml.example',
        'tools/deletion-ledger/*.sql', 'tools/recovery/*.sql', 'deploy/monitoring',
    ], cwd=ROOT).decode().split('\0')
    for path in filter(None, paths):
        files[path.removeprefix('back-end/laslog-server/')] = ROOT / path
    for relative in DEPLOYMENT:
        files[relative] = ROOT / relative
    for guide in ('configuration', 'recovery', 'independent-browser-sessions', 'runbook', 'monitoring'):
        files[f'guide/{guide}.md'] = ROOT / f'docs/zh-CN/operations/{guide}.md'
    files['guide/browser-sessions.en.md'] = ROOT / 'docs/operations/independent-browser-sessions.md'
    files['guide/gateway.md'] = ROOT / 'docs/zh-CN/gateway/register-and-bind.md'
    files['README.md'] = ROOT / f'docs/releases/{VERSION}.md'
    paths = {source.resolve(): name for name, source in files.items()}
    paths[(ROOT / 'deploy/monitoring').resolve()] = 'deploy/monitoring'
    manifest = {'version': VERSION, 'sourceCommit': commit, 'checkoutDirty': dirty,
                'productionApproved': False, 'schemaVersion': 88, 'minimumJava': 21,
                'starterVersion': SDK_VERSION, 'starterSha256': ARTIFACT_SHA256}
    output.mkdir()
    build = VERSION + ('-local' if dirty else '')
    target = output / f'laslog-{build}.zip'
    static = output / f'laslog-web-{build}.zip'
    with ZipFile(target, 'x') as archive:
        def entry(path):
            info = ZipInfo(path)
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            info.compress_type = ZIP_DEFLATED
            return info

        for relative, source in sorted(files.items()):
            if not source.is_file() or source.is_symlink():
                raise ValueError(f'Expected regular file: {relative}')
            if relative.startswith('guide/'):
                archive.writestr(entry(relative), render_guide(source, relative, paths, commit, dirty))
            else:
                with source.open('rb') as data, archive.open(entry(relative), 'w') as member:
                    shutil.copyfileobj(data, member)
        archive.writestr(entry('provenance/release.json'), json.dumps(manifest, indent=2) + '\n')
        sums = []
        for member in archive.infolist():
            with archive.open(member) as stream:
                sums.append(f'{digest(stream)}  {member.filename}\n')
        archive.writestr(entry('SHA256SUMS'), ''.join(sums))
    # Copy only the exact, already packaged public files. No console or server settings.
    with ZipFile(target) as full, ZipFile(static, 'x') as site_archive:
        for path in full.namelist():
            if path.startswith('web-dist/'):
                with full.open(path) as source, site_archive.open(entry(path), 'w') as dest:
                    shutil.copyfileobj(source, dest)
    print(f'Source: {commit} (dirty={dirty})')
    checksum(target)
    checksum(static)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('backend', type=Path)
    parser.add_argument('frontend', type=Path)
    parser.add_argument('new_output', type=Path)
    args = parser.parse_args()
    package(args.backend, args.frontend, args.new_output)
