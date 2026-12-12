"""Capture W09-A test counts, migration/source hashes and ordinary/host/BFF artifact isolation.

Run only after the relevant Gradle test tasks and all three artifacts have succeeded.
This never provisions a credential, starts SSO or deploys a backend.
"""
import argparse
import hashlib
import json
import pathlib
import shutil
import time
import xml.etree.ElementTree as ET
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SERVER = ROOT / 'back-end/laslog-server'


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def main(login=False):
    output = SERVER / 'build/gateway-evidence' / (('w09-b-' if login else 'w09-a-') + str(time.time_ns()))
    output.mkdir(parents=True)
    tasks = {}
    for name in ('test', 'verifySsoSessionAdapters', 'verifySsoBffRuntime', 'verifyHostTool') + (('verifyGatewayNativeFlow',) if login else ()):
        reports = []
        for path in sorted((SERVER / 'build/test-results' / name).glob('TEST-*.xml')):
            suite = ET.parse(path).getroot()
            reports.append({'name': suite.attrib['name'], 'sha256': digest(path),
                            **{key: int(suite.attrib.get(key, '0')) for key in ('tests', 'skipped', 'failures', 'errors')}})
            destination = output / 'reports' / name / path.name
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(path, destination)
        counts = {key: sum(row[key] for row in reports) for key in ('tests', 'skipped', 'failures', 'errors')}
        require(reports and counts['tests'] > 0 and not any(counts[key] for key in ('skipped', 'failures', 'errors')),
                'Missing or nongreen tests: ' + name + ' ' + str(counts))
        tasks[name] = {'counts': counts, 'suites': reports}
    require(next(row for row in tasks['test']['suites'] if row['name'].endswith('GatewayCredentialsIntegrationTest'))['tests'] == 19,
            'Gateway owning suite differs')
    require(next(row for row in tasks['verifySsoBffRuntime']['suites'] if row['name'].endswith('EntryBffIntegrationTest'))['tests'] == 91,
            'Entry/BFF owning suite differs')
    native_report = None
    native_assertions = 0
    if login:
        require(next(row for row in tasks['test']['suites'] if row['name'].endswith('GatewayLoginIntegrationTest'))['tests'] == 20, 'Login suite differs')
        report = SERVER / 'build/test-results/verifyGatewayNativeFlow/TEST-org.las.log.gateway.login.GatewayNativeFlowIntegrationTest.xml'
        lines = (ET.parse(report).getroot().findtext('system-out') or '').splitlines()
        native_report = pathlib.Path(next(line.removeprefix('W09_NATIVE_EVIDENCE ') for line in lines if line.startswith('W09_NATIVE_EVIDENCE ')))
        native = json.loads(native_report.read_text())
        require(native['passed'] and len(native['results']) == 10, 'Full ten-mode native/real backend report required')
        shutil.copy2(native_report, output / 'native-aggregate.json')
        for result in native['results']:
            path = pathlib.Path(result['report'])
            require(digest(path) == result['sha256'] and json.loads(path.read_text())['passed'], 'Native per-mode report changed')
            native_assertions += len(json.loads(path.read_text())['checks'])
            shutil.copy2(path, output / (result['mode'] + '.json'))
    artifacts = {}
    shared_core = None
    for suffix in ('', '-host-tool', '-bff'):
        path = SERVER / ('build/libs/laslog-server-0.1.0-SNAPSHOT' + suffix + '.jar')
        with zipfile.ZipFile(path) as jar:
            entries = set(jar.namelist())
            require('BOOT-INF/classes/db/migration/V37__gateway_service_credentials.sql' in entries, 'V37 missing: ' + suffix)
            require(not any('/org/las/log/gateway/GatewayCredentialsIntegrationTest' in entry or '/w08login/' in entry for entry in entries), 'Test/probe leaked')
            require(any('BOOT-INF/classes/org/las/log/gateway/GatewayServiceIdentity.class' == entry for entry in entries), 'Real gateway core missing')
            has_sdk = any(entry.startswith('BOOT-INF/lib/las-sso-spring-boot-starter-') for entry in entries)
            require(has_sdk == (suffix == '-bff'), 'SDK artifact boundary differs: ' + suffix)
            require(('BOOT-INF/classes/org/las/log/gateway/GatewayManagementController.class' in entries) == (suffix == '-bff'), 'Human controller packaging differs')
            core = {entry: hashlib.sha256(jar.read(entry)).hexdigest() for entry in entries
                    if entry.startswith('BOOT-INF/classes/org/las/log/gateway/') and entry.endswith('.class')
                    and not entry.endswith(('/GatewayManagementController.class', '/GatewayRuntimeConfiguration.class'))}
            if shared_core is None:
                shared_core = core
            else:
                require(core == shared_core, 'Gateway core bytes differ between artifacts')
            migration = SERVER / 'laslog-core/src/main/resources/db/migration/V37__gateway_service_credentials.sql'
            require(hashlib.sha256(jar.read('BOOT-INF/classes/db/migration/' + migration.name)).hexdigest() == digest(migration), 'Stale migration artifact')
            if login:
                migration = SERVER / 'laslog-core/src/main/resources/db/migration/V38__gateway_login_attempts_and_connections.sql'
                require(hashlib.sha256(jar.read('BOOT-INF/classes/db/migration/' + migration.name)).hexdigest() == digest(migration), 'V38 missing/stale')
                require('BOOT-INF/classes/org/las/log/gateway/login/GatewayLoginService.class' in entries, 'Real login service missing')
                require(not any('GatewayNativeFlowIntegrationTest' in entry for entry in entries), 'Native integration test leaked into artifact')
            catalog = jar.read('BOOT-INF/classes/org/las/log/authorization/CapabilityCatalog.class')
            require(b'w09-a1' in catalog and b'platform.gateway.manage' in catalog, 'Stale capability release')
        artifacts[path.name] = {'sha256': digest(path), 'gatewayCoreClassCount': len(core), 'ssoSdkIncluded': has_sdk}
    sources = {}
    for folder in ('laslog-core/src/main/java/org/las/log/gateway', 'laslog-core/src/main/resources/mybatis/gateway', 'laslog-application/src/main/java/org/las/log/gateway', 'laslog-application/src/browser/java/org/las/log/gateway', 'integration-tests/src/test/java/org/las/log/gateway'):
        for path in sorted((SERVER / folder).rglob('*')):
            if path.is_file():
                sources[path] = digest(path)
    for relative in ('laslog-application/src/main/java/org/las/log/config/GatewaySecurityConfiguration.java', 'laslog-core/src/main/java/org/las/log/authorization/CapabilityCatalog.java',
                     'laslog-core/src/main/resources/db/migration/V37__gateway_service_credentials.sql', 'laslog-core/src/main/resources/application.yml',
                     'laslog-application/src/browser/java/org/las/log/identity/bff/BffRuntimeConfiguration.java',
                     'laslog-application/src/ssoRuntimeTest/java/org/las/log/platform/entry/EntryBffIntegrationTest.java', 'config/gateway.yml.example'):
        path = SERVER / relative
        sources[path] = digest(path)
    hashes = {}
    if login:
        for relative in ('laslog-core/src/main/resources/db/migration/V38__gateway_login_attempts_and_connections.sql', 'laslog-core/src/main/java/org/las/log/config/GatewayLoginConfiguration.java',
                         'integration-tests/src/gatewayNativeTest/java/org/las/log/gateway/login/GatewayNativeFlowIntegrationTest.java', 'config/gateway-login.yml.example'):
            path = SERVER / relative
            sources[path] = digest(path)
    for path, value in sources.items():
        relative = path.relative_to(ROOT)
        hashes[relative.as_posix()] = value
        destination = output / 'sources' / relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(path, destination)
    counts = {key: sum(row['counts'][key] for row in tasks.values()) for key in ('tests', 'skipped', 'failures', 'errors')}
    result = {'slice': 'W09-B-real-login-attempts-connections' if login else 'W09-A-gateway-service-credentials', 'catalogVersion': 'w09-a1', 'definitions': 47,
              'migration': 'V38' if login else 'V37', 'nativeReport': str(native_report) if native_report else None, 'nativeAssertions': native_assertions, 'tasks': tasks, 'total': counts, 'artifacts': artifacts, 'sourceHashes': hashes,
              'scope': ('Real main HTTP/PG attempt/outcome/pending connection and exact native/main HTTP adapter integration; synthetic client/profile fixture, no human binding/gameplay ALLOW/production or real official-account authentication'
                        if login else 'Real application HTTP/PG gateway identity/credential governance with fixture human/SSO evidence; no real Minecraft connection/binding/admission, production or live SSO acceptance')}
    path = output / 'evidence.json'
    path.write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({'report': str(path), 'counts': counts,
                       'tasks': {name: value['counts'] for name, value in tasks.items()}, 'nativeAssertions': native_assertions, 'artifacts': artifacts}, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--login', action='store_true')
    main(parser.parse_args().login)
