#!/usr/bin/env python3
"""Extract the reviewed LASLOG CI SDK from a local LASSSO delivery ZIP."""
import argparse
import hashlib
from pathlib import Path
import shutil
import stat
from zipfile import ZipFile

VERSION = '0.1.0-dev.20261007.1'
ARCHIVE_SHA256 = '9f41ee29b14efae8534ca052678af48d01a27d115cfc9949a9c63669cbe88d1b'
ARTIFACT = 'las-sso-spring-boot-starter'
REPOSITORY = f'{VERSION}/sdk/maven/'
MODULE = Path('org', 'las', ARTIFACT, VERSION)
ARTIFACT_SHA256 = '7f4caa2dfff814499bc628e0654371cfadda6df4474b0b8eb0af1e09409fbe32'


def digest(stream):
    return hashlib.file_digest(stream, 'sha256').hexdigest()


def prepare(archive_path, destination):
    with archive_path.open('rb') as source:
        if digest(source) != ARCHIVE_SHA256:
            raise ValueError('LASSSO delivery SHA-256 does not match the reviewed development archive')
        source.seek(0)
        with ZipFile(source) as archive:
            names = {f'{ARTIFACT}-{VERSION}.{extension}{suffix}'
                     for extension in ('jar', 'module', 'pom')
                     for suffix in ('', '.md5', '.sha1', '.sha256', '.sha512')}
            prefix = REPOSITORY + MODULE.as_posix() + '/'
            members = [info for info in archive.infolist() if info.filename.startswith(REPOSITORY)]
            if (len(members) != len(names) or {info.filename for info in members} != {prefix + n for n in names}
                    or any(stat.S_ISLNK(info.external_attr >> 16) for info in members)):
                raise ValueError('Unexpected content in the reviewed SDK Maven repository subtree')
            starter = f'{ARTIFACT}-{VERSION}.jar'
            with archive.open(prefix + starter) as jar:
                if digest(jar) != ARTIFACT_SHA256:
                    raise ValueError('SDK archive contains a Starter JAR with unexpected bytes')
            destination.mkdir()
            target = destination / MODULE
            target.mkdir(parents=True)
            for name in sorted(names):
                with archive.open(prefix + name) as member, (target / name).open('xb') as output:
                    shutil.copyfileobj(member, output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('archive', type=Path)
    parser.add_argument('new_repository', type=Path)
    args = parser.parse_args()
    try:
        prepare(args.archive, args.new_repository)
    except (OSError, ValueError) as failure:
        parser.exit(1, f'{failure}\n')
    print(f'Verified {VERSION} delivery archive and Starter; extracted only the SDK Maven repository')


if __name__ == '__main__':
    main()
