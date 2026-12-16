"""Start retained services for an old LASLOG release and its loopback HTTP SSO provider.

Not supported with current LASLOG or independent browser sessions.
"""
import argparse
import pathlib
import socket
import subprocess
from urllib.parse import urlsplit

ROOT = pathlib.Path(__file__).resolve().parents[2]
BACKEND = ROOT / 'back-end/laslog-server'
PRIVATE = BACKEND / 'build/local-sso-legacy'


def start(name, executable, https_proxy=None):
    if not PRIVATE.is_dir():
        raise RuntimeError('Retained local configuration is missing')
    port = 8090 if name == 'bff' else 3443
    with socket.socket() as probe:
        if probe.connect_ex(('127.0.0.1', port)) == 0:
            raise RuntimeError(f'{name}: port {port} is already in use; no process replaced')
    if name == 'bff':
        options = []
        if https_proxy:
            proxy = urlsplit(https_proxy)
            if proxy.scheme != 'http' or proxy.hostname not in ('127.0.0.1', 'localhost', '::1') or not proxy.port or proxy.username or proxy.password or proxy.path not in ('', '/') or proxy.query or proxy.fragment:
                raise ValueError('Use an existing loopback HTTP proxy origin without credentials')
            options = [f'-Dhttps.proxyHost={proxy.hostname}', f'-Dhttps.proxyPort={proxy.port}', '-Dhttp.nonProxyHosts=localhost|127.*|[::1]']
        legacy_jar = BACKEND / 'build/libs/laslog-server-0.1.0-SNAPSHOT-bff.jar'
        if not legacy_jar.is_file():
            raise RuntimeError('Historical BFF JAR is missing; current LASLOG must use the current deployment guide')
        config = (PRIVATE / 'application.properties').resolve(strict=True)
        command = [executable, '-Dfile.encoding=UTF-8', *options, '-jar', str(legacy_jar),
                   f'--spring.config.additional-location={config.as_uri()}']
        cwd = BACKEND
    else:
        command = [executable, str(ROOT / 'tools/gateway/local-https-edge.mjs'), str(PRIVATE / 'edge.json')]
        cwd = ROOT
    with open(PRIVATE / f'management-{name}.stdout.log', 'ab') as out, open(PRIVATE / f'management-{name}.stderr.log', 'ab') as err:
        process = subprocess.Popen(command, cwd=cwd, stdin=subprocess.DEVNULL, stdout=out, stderr=err,
                                   creationflags=subprocess.DETACHED_PROCESS | subprocess.CREATE_NEW_PROCESS_GROUP)
    print(f'{name}: spawned PID {process.pid}; check historic service readiness separately')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('component', choices=('bff', 'edge'))
    parser.add_argument('--legacy-op', action='store_true', help='Acknowledge that this launcher is unsupported with current LASLOG')
    parser.add_argument('--executable', required=True, help='Java21 for BFF or compatible Node for edge')
    parser.add_argument('--https-proxy', help='Optional existing loopback HTTP proxy for BFF external HTTPS requests only')
    args = parser.parse_args()
    if not args.legacy_op:
        parser.error('Historical tool only: --legacy-op is required. For current LASLOG, follow the independent browser sessions deployment guide.')
    start(args.component, str(pathlib.Path(args.executable).resolve(strict=True)), args.https_proxy)
