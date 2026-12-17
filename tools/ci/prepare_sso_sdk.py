#!/usr/bin/env python3
"""Verify the same reviewed LASSSO ZIP from a download or a clean Maven publication."""
import argparse
import hashlib
from io import BytesIO
from pathlib import Path
import re
import shutil
import stat
import tomllib
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

CATALOG = Path(__file__).resolve().parents[2] / 'back-end/laslog-server/gradle/libs.versions.toml'


def starter_version():
    with CATALOG.open('rb') as catalog:
        version = tomllib.load(catalog).get('versions', {}).get('las-sso-starter')
    number = r'(?:0|[1-9][0-9]*)'
    if not isinstance(version, str) or not re.fullmatch(rf'{number}\.{number}\.{number}(?:-rc\.{number})?', version):
        raise ValueError('Expected a canonical Starter version in the Gradle version catalog')
    return version


VERSION = starter_version()
DEFAULT_URL = f'https://github.com/LazyAlienServer/LASSO/releases/download/v{VERSION}/las-sso-sdk-{VERSION}.zip'
ARCHIVE_SHA256 = 'b52f697bbc310a510d1bb4e51ab03e2a54a7a162750bcfe49829781c54113527'
ARTIFACT = 'las-sso-spring-boot-starter'
REPOSITORY = f'{VERSION}/sdk/maven/'
MODULE = Path('org', 'las', ARTIFACT, VERSION)
ARTIFACT_SHA256 = '453cae09ecae9a309a053d0f416824112b573e050766f85da78d469459ecbc21'
PREFIX = REPOSITORY + MODULE.as_posix() + '/'
# Match the standalone SDK produced by LAS SSO: publication order and DOS headers.
FILES = tuple(f'{ARTIFACT}-{VERSION}.{extension}{suffix}'
              for extension in ('jar', 'pom', 'module')
              for suffix in ('', '.md5', '.sha1', '.sha256', '.sha512'))


def digest(stream):
    return hashlib.file_digest(stream, 'sha256').hexdigest()


def _publication_zip(directory):
    if {entry.name for entry in directory.iterdir()} != set(FILES):
        raise ValueError('Unexpected files in the Starter publication')
    output = BytesIO()
    with ZipFile(output, 'w') as archive:
        for name in FILES:
            path = directory / name
            if path.is_symlink() or not path.is_file():
                raise ValueError(f'Expected regular publication file: {name}')
            info = ZipInfo(PREFIX + name)
            info.create_system = 0
            archive.writestr(info, path.read_bytes(), compress_type=ZIP_DEFLATED, compresslevel=6)
    output.seek(0)
    return output


def prepare(archive_path, destination, *, from_publication=False):
    with (_publication_zip(archive_path) if from_publication else archive_path.open('rb')) as source:
        if digest(source) != ARCHIVE_SHA256:
            raise ValueError('LASSSO delivery SHA-256 does not match the reviewed release archive')
        source.seek(0)
        with ZipFile(source) as archive:
            members = [info for info in archive.infolist() if info.filename.startswith(REPOSITORY)]
            if (len(members) != len(FILES) or {info.filename for info in members} != {PREFIX + n for n in FILES}
                    or any(stat.S_ISLNK(info.external_attr >> 16) for info in members)):
                raise ValueError('Unexpected content in the reviewed SDK Maven repository subtree')
            starter = f'{ARTIFACT}-{VERSION}.jar'
            with archive.open(PREFIX + starter) as jar:
                if digest(jar) != ARTIFACT_SHA256:
                    raise ValueError('SDK archive contains a Starter JAR with unexpected bytes')
            destination.mkdir()
            target = destination / MODULE
            target.mkdir(parents=True)
            for name in FILES:
                with archive.open(PREFIX + name) as member, (target / name).open('xb') as output:
                    shutil.copyfileobj(member, output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--from-publication', action='store_true',
                        help='input is the exact Maven version directory instead of the delivery ZIP')
    parser.add_argument('source', type=Path)
    parser.add_argument('new_repository', type=Path)
    args = parser.parse_args()
    try:
        prepare(args.source, args.new_repository, from_publication=args.from_publication)
    except (OSError, ValueError) as failure:
        parser.exit(1, f'{failure}\n')
    print(f'Verified {VERSION} delivery archive and Starter; extracted only the SDK Maven repository')


if __name__ == '__main__':
    main()
