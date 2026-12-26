#!/usr/bin/env python3
"""Check the project upgrade inventory and consistency of candidate artifacts."""

import argparse
import hashlib
import importlib.util
import io
import json
import tarfile
import warnings
from pathlib import Path, PurePosixPath
from tempfile import TemporaryDirectory
from unittest.mock import patch
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
GATE = ROOT / 'deploy/database/laslog_db.py'
PREFIX = 'db/migration/'
V94 = PREFIX + 'V94__fixed_project_policy.sql'
V95 = PREFIX + 'V95__project_progress_and_tasks.sql'
V96 = PREFIX + 'V96__work_catalogue_tags.sql'
V97 = PREFIX + 'V97__project_activity_and_likes.sql'
V98 = PREFIX + 'V98__project_task_deadline_notices.sql'
V99 = PREFIX + 'V99__project_private_media.sql'
V100 = PREFIX + 'V100__announcement_search_summary.sql'
V101 = PREFIX + 'V101__content_resource_references.sql'
V102 = PREFIX + 'V102__project_completion_occurrences.sql'
V103 = PREFIX + 'V103__work_credit_identity.sql'
V104 = PREFIX + 'V104__project_post_image_order.sql'
V105 = PREFIX + 'V105__closed_manifest_purges.sql'
SCHEMA_VERSION = 105
RUNTIME_JAR = 'opt/laslog/application.jar'



def verify(core):
    spec = importlib.util.spec_from_file_location('laslog_candidate_db', GATE)
    db = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(db)
    with patch.object(db, 'CORE', core):
        accepted = list(db.approved_files())
    if accepted != [v for v in range(1, SCHEMA_VERSION + 1) if v != 72]:
        raise AssertionError(f'The actual built core was not accepted at precisely V{SCHEMA_VERSION}')

    with ZipFile(core) as jar:
        scripts = {item.filename: jar.read(item) for item in jar.infolist()
                   if item.filename.startswith(PREFIX) and not item.is_dir()}
    sources = ROOT / 'back-end/laslog-server/laslog-core/src/main/resources/db/migration'
    reviewed = {PREFIX + path.relative_to(sources).as_posix(): path.read_bytes()
                for path in sources.rglob('*.sql')}
    if scripts.keys() != reviewed.keys() or any(
            scripts[name].replace(b'\r\n', b'\n') != content.replace(b'\r\n', b'\n')
            for name, content in reviewed.items()):
        raise AssertionError('The built core inventory differs from the reviewed source files')
    with TemporaryDirectory(prefix='laslog-upgrade-inventory-') as directory:
        candidate = Path(directory) / 'mutation.jar'

        def rejected(label, omit=None, extra=None, expected='Wrong core JAR migration inventory'):
            with ZipFile(candidate, 'w') as altered:
                for name, content in scripts.items():
                    if name != omit:
                        altered.writestr(name, content)
                if extra is not None:
                    with warnings.catch_warnings():
                        warnings.simplefilter('ignore', UserWarning)
                        altered.writestr(extra, scripts[omit or V100])
            try:
                with patch.object(db, 'CORE', candidate):
                    db.approved_files()
            except db.Blocked as failure:
                if expected not in str(failure):
                    raise AssertionError(f'{label}: wrong inventory rejection') from failure
            else:
                raise AssertionError(f'{label}: mutated inventory was accepted')

        protected = {94: V94, 95: V95, 96: V96, 97: V97, 98: V98, 99: V99, 100: V100, 101: V101,
                     102: V102, 103: V103, 104: V104, 105: V105}
        for version, script in protected.items():
            rejected(f'missing V{version}', omit=script)
            rejected(f'duplicate V{version} version', extra=PREFIX + f'V{version}__duplicate.sql',
                     expected='Duplicate migration version')
            rejected(f'duplicate V{version} name', extra=script,
                     expected='Duplicate migration version')
            rejected(f'misnamed V{version}', omit=script,
                     extra=PREFIX + f'V{version}__wrong_name.sql')
        rejected('unexpected V72', extra=PREFIX + 'V72__unexpected.sql')
        next_version = f'V{SCHEMA_VERSION + 1}'
        rejected(f'unexpected {next_version}', extra=PREFIX + f'{next_version}__unexpected.sql')
        rejected('unexpected entry', extra=PREFIX + 'README.txt',
                 expected='Unexpected file in packaged Flyway migration directory.')


def zip_entry(archive, name):
    matches = [entry for entry in archive.infolist() if entry.filename == name]
    if len(matches) != 1 or matches[0].is_dir():
        raise AssertionError(f'Expected exactly one ZIP entry: {name}')
    return archive.open(matches[0])


def digest(stream):
    return hashlib.file_digest(stream, 'sha256').digest()


def embedded_core(application, core_name):
    with ZipFile(application) as app, zip_entry(app, f'BOOT-INF/lib/{core_name}') as core:
        return digest(core)


def tar_application(path):
    # Docker's save manifest may follow all layer blobs, and their physical order is
    # independent of the manifest's layer order. Stream at most twice, never seek
    # backwards through a gzip archive for each layer.
    manifest = None
    with tarfile.open(path, 'r|*') as outer:
        for entry in outer:
            if entry.name == 'manifest.json':
                if manifest is not None or not entry.isfile():
                    raise AssertionError('Expected one runtime archive manifest')
                manifest = json.load(outer.extractfile(entry))
    if not isinstance(manifest, list) or len(manifest) != 1:
        raise AssertionError('Expected one runtime image')
    names = manifest[0]['Layers']
    remaining = set(names)
    if not names or len(remaining) != len(names):
        raise AssertionError('Expected distinct runtime layers')
    application = None
    with tarfile.open(path, 'r|*') as outer:
        for blob in outer:
            if blob.name not in names:
                continue
            if blob.name not in remaining or not blob.isfile():
                raise AssertionError(f'Expected exactly one regular image layer: {blob.name}')
            remaining.remove(blob.name)
            with tarfile.open(fileobj=outer.extractfile(blob), mode='r|*') as layer:
                for entry in layer:
                    name = PurePosixPath(entry.name).as_posix()
                    if (name in {'opt/laslog/.wh.application.jar', 'opt/.wh.laslog', '.wh.opt',
                                 'opt/laslog/.wh..wh..opq', 'opt/.wh..wh..opq', '.wh..wh..opq'}
                            or (name in {'opt', 'opt/laslog'} and not entry.isdir())):
                        raise AssertionError('Image layer masks the runtime application path')
                    if name != RUNTIME_JAR:
                        continue
                    if application is not None or not entry.isfile():
                        raise AssertionError('Duplicate or nonregular runtime application JAR')
                    stream = layer.extractfile(entry)
                    # tarfile's streaming reader has no readinto().
                    fingerprint = hashlib.sha256()
                    for chunk in iter(lambda: stream.read(256 * 1024), b''):
                        fingerprint.update(chunk)
                    application = fingerprint.digest()
    if remaining:
        raise AssertionError('Missing runtime image layer')
    if application is None:
        raise AssertionError('Runtime archive has no application JAR')
    return application


def check_zip(path, core, application, core_digest, app_digest):
    with ZipFile(path) as bundle:
        with zip_entry(bundle, f'backend/{core.name}') as jar:
            if digest(jar) != core_digest:
                raise AssertionError('Distribution core differs from the verified core')
        with zip_entry(bundle, f'backend/{application.name}') as jar:
            if digest(jar) != app_digest:
                raise AssertionError('Distribution application differs from the verified application')
        with zip_entry(bundle, 'provenance/release.json') as metadata:
            receipt = json.load(metadata)
        if type(receipt.get('schemaVersion')) is not int or receipt['schemaVersion'] != SCHEMA_VERSION:
            raise AssertionError(f'Distribution does not pin schema version {SCHEMA_VERSION}')


def check_tar(path, app_digest):
    if tar_application(path) != app_digest:
        raise AssertionError('Runtime application differs from verified bytes')


def archive_probes(core, application, core_digest, app_digest, validate_zip, validate_tar):
    def write_tar_entry(archive, name, content):
        entry = tarfile.TarInfo(name)
        entry.size = len(content)
        archive.addfile(entry, io.BytesIO(content))

    with TemporaryDirectory(prefix='laslog-upgrade-archive-probes-') as directory:
        folder = Path(directory)

        def zip_probe(schema, replace_core=False):
            probe = folder / 'distribution.zip'
            with ZipFile(probe, 'w') as archive:
                if replace_core:
                    archive.writestr(f'backend/{core.name}', b'wrong core')
                else:
                    archive.write(core, f'backend/{core.name}')
                archive.write(application, f'backend/{application.name}')
                archive.writestr('provenance/release.json', json.dumps({'schemaVersion': schema}))
            return probe

        def tar_probe(replace_application=False):
            probe = folder / 'runtime.tar'
            layer_path = folder / 'layer.tar'
            with tarfile.open(layer_path, 'w') as layer:
                if replace_application:
                    write_tar_entry(layer, RUNTIME_JAR, b'wrong executable')
                else:
                    layer.add(application, arcname=RUNTIME_JAR, recursive=False)
            with tarfile.open(probe, 'w') as archive:
                write_tar_entry(archive, 'manifest.json',
                                json.dumps([{'Layers': ['layer.tar']}]).encode())
                archive.add(layer_path, arcname='layer.tar', recursive=False)
            return probe

        if validate_zip:
            check_zip(zip_probe(SCHEMA_VERSION), core, application, core_digest, app_digest)
            for schema, replace_core in ((97, False), (SCHEMA_VERSION - 1, False),
                                         (SCHEMA_VERSION + 1, False), (SCHEMA_VERSION, True)):
                try:
                    check_zip(zip_probe(schema, replace_core), core, application, core_digest,
                              app_digest)
                except AssertionError:
                    continue
                raise AssertionError('A mutated distribution ZIP probe was accepted')
        if validate_tar:
            check_tar(tar_probe(), app_digest)
            try:
                check_tar(tar_probe(replace_application=True), app_digest)
            except AssertionError:
                return
            raise AssertionError('A mutated runtime TAR probe was accepted')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('core_jar', type=Path)
    parser.add_argument('--application', type=Path)
    parser.add_argument('--distribution-zip', type=Path)
    parser.add_argument('--runtime-tar', type=Path)
    args = parser.parse_args()
    if (args.distribution_zip or args.runtime_tar) and not args.application:
        parser.error('The distribution ZIP and runtime TAR checks require --application')
    core = args.core_jar.resolve(strict=True)
    verify(core)
    print(f'V{SCHEMA_VERSION} actual core inventory accepted: {SCHEMA_VERSION - 1} migrations, V72 absent; 51 mutations rejected.')
    if args.application:
        application = args.application.resolve(strict=True)
        with core.open('rb') as jar:
            core_digest = digest(jar)
        with application.open('rb') as jar:
            app_digest = digest(jar)
        if embedded_core(application, core.name) != core_digest:
            raise AssertionError('Executable embeds a different core JAR')
        print('Actual executable embeds the verified core bytes.')
        if args.distribution_zip:
            check_zip(args.distribution_zip, core, application, core_digest, app_digest)
            print(f'Actual distribution ZIP contains verified bytes and schema pin {SCHEMA_VERSION}.')
        if args.runtime_tar:
            check_tar(args.runtime_tar, app_digest)
            print('Actual runtime TAR contains the verified executable and embedded core bytes.')
        if not args.distribution_zip or not args.runtime_tar:
            archive_probes(core, application, core_digest, app_digest, not args.distribution_zip,
                           not args.runtime_tar)
            print('Local archive probes verified for supplied build artifacts (not release packaging).')


if __name__ == '__main__':
    main()
