#!/usr/bin/env python3
"""Package the outputs of a single successful candidate workflow, never a local runtime."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from prepare_sso_sdk import ARTIFACT, ARTIFACT_SHA256, VERSION as SDK_VERSION

ROOT = Path(__file__).resolve().parents[2]
VERSION = '0.1.0-rc.1'


def digest(stream):
    return hashlib.file_digest(stream, 'sha256').hexdigest()


def package(backend, frontend, output):
    commit = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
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
    files['README.md'] = ROOT / f'docs/releases/{VERSION}.md'
    manifest = {'version': VERSION, 'sourceCommit': commit, 'productionApproved': False,
                'starterVersion': SDK_VERSION, 'starterSha256': ARTIFACT_SHA256}
    output.mkdir()
    target = output / f'laslog-{VERSION}.zip'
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
            with source.open('rb') as data, archive.open(entry(relative), 'w') as member:
                shutil.copyfileobj(data, member)
        archive.writestr(entry('provenance/release.json'), json.dumps(manifest, indent=2) + '\n')
        sums = []
        for member in archive.infolist():
            with archive.open(member) as stream:
                sums.append(f'{digest(stream)}  {member.filename}\n')
        archive.writestr(entry('SHA256SUMS'), ''.join(sums))
    with target.open('rb') as stream:
        checksum = f'{digest(stream)}  {target.name}\n'
    (output / f'{target.name}.sha256').write_text(checksum, encoding='ascii', newline='\n')
    print(f'{commit}: {checksum}', end='')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('backend', type=Path)
    parser.add_argument('frontend', type=Path)
    parser.add_argument('new_output', type=Path)
    args = parser.parse_args()
    package(args.backend, args.frontend, args.new_output)
