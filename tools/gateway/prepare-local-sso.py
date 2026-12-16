"""Historical helper for an old LASLOG release and its loopback HTTP SSO provider.

Not supported with current LASLOG; cannot provision independent browser sessions.
Does not modify or start SSO, create identities, or grant business authority.
"""
import argparse
import base64
import json
import os
import pathlib
import secrets
import subprocess
import urllib.error
import urllib.request
import uuid


ROOT = pathlib.Path(__file__).resolve().parents[2]
BACKEND = ROOT / 'back-end/laslog-server'
FOLDER = BACKEND / 'build/local-sso-legacy'


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def check_client():
    properties = dict(line.split('=', 1) for line in (FOLDER / 'sso-client.properties').read_text(encoding='utf-8').splitlines()
                      if line and not line.startswith('#'))
    client = properties['laslog.bff.client-id']
    secret = properties['laslog.bff.client-secret']
    if not client.strip() or not secret.strip() or 'REPLACE_WITH_' in client or 'REPLACE_WITH_' in secret:
        raise RuntimeError('Fill the dedicated legacy local SSO client credentials first')
    basic = base64.b64encode((client + ':' + secret).encode()).decode()
    request = urllib.request.Request('http://127.0.0.1:9000/internal/v1/principals/' + str(uuid.uuid4()) + '/service-access',
                                     headers={'Authorization': 'Basic ' + basic, 'Accept': 'application/json'})
    try:
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
        with opener.open(request, timeout=5) as response:
            result = json.load(response)
            if (response.status != 200 or result.get('issuer') != 'http://127.0.0.1:9000'
                    or result.get('decision') != 'DENIED' or result.get('reason') != 'PRINCIPAL_NOT_FOUND'):
                raise SystemExit('Legacy service-access response did not match the expected denial')
            print(json.dumps(dict(authenticatedServiceAccess=True, status=200), indent=2))
    except urllib.error.HTTPError as error:
        print(json.dumps(dict(authenticatedServiceAccess=False, status=error.code), indent=2))
        raise SystemExit(1) from None


def enable_business():
    check_client()
    keys = json.loads((FOLDER / 'local-keys.json').read_text(encoding='utf-8'))

    def sql(database, statement):
        result = subprocess.run(['docker', 'compose', 'exec', '-T', 'postgres', 'psql', '-X', '-q', '-A', '-t',
                                 '-v', 'ON_ERROR_STOP=1', '-U', 'laslog', '-d', database],
                                input=statement, text=True, capture_output=True, cwd=BACKEND)
        if result.returncode:
            raise RuntimeError('Local suppression database provisioning failed;no credentials displayed')
        return result.stdout.strip()

    database = 'laslog_suppression_local'
    role = 'laslog_local_ledger'
    exists = sql('laslog', f"SELECT count(*) FROM pg_database WHERE datname='{database}';") == '1'
    if not exists:
        if sql('laslog', f"SELECT count(*) FROM pg_roles WHERE rolname='{role}';") != '0':
            raise RuntimeError('Existing ledger role without database requires inspection')
        sql('laslog', f"CREATE ROLE {role} LOGIN PASSWORD '{keys['ledgerPassword']}'; CREATE DATABASE {database};")
        schema = (ROOT / 'tools/deletion-ledger/schema.sql').read_text(encoding='utf-8')
        schema = schema.replace(":'ledger_id'", "'" + keys['ledgerId'] + "'").replace(':"ledger_role"', '"' + role + '"')
        sql(database, schema)
    if sql(database, 'SELECT ledger_id FROM deletion_ledger.identity WHERE singleton;') != keys['ledgerId']:
        raise RuntimeError('Existing suppression database identity does not match the retained local keys')
    config = FOLDER / 'application.properties'
    text = config.read_text(encoding='utf-8')
    text = text.split('# LOCAL_BUSINESS_BEGIN')[0].rstrip() + '\n'
    text = text.replace('laslog.onboarding.enabled=false', 'laslog.onboarding.enabled=true')
    text = text.replace('laslog.gateway.enabled=false', 'laslog.gateway.enabled=true')
    text = text.replace('laslog.sso-access.enabled=false', 'laslog.sso-access.enabled=true')
    text += f'''# LOCAL_BUSINESS_BEGIN
laslog.sso-access.issuer=http://127.0.0.1:9000
laslog.sso-access.query-base-uri=http://127.0.0.1:9000
laslog.sso-access.client-id=${{laslog.bff.client-id}}
laslog.sso-access.client-secret=${{laslog.bff.client-secret}}
laslog.sso-access.timeout=PT2S
laslog.server-deletion.enabled=true
laslog.server-deletion.ledger.id={keys['ledgerId']}
laslog.server-deletion.ledger.url=jdbc:postgresql://127.0.0.1:54330/{database}
laslog.server-deletion.ledger.username={role}
laslog.server-deletion.ledger.password={keys['ledgerPassword']}
laslog.server-deletion.ledger.timeout-seconds=3
laslog.gateway.active-digest-key-id=local
laslog.gateway.digest-keys.local={keys['gateway']}
laslog.gateway.development-loopback-http=true
laslog.gateway.login.enabled=true
laslog.gateway.login.profile-base-uri=https://api.minecraftservices.com/minecraft/profile/lookup/name/
laslog.gateway.login.profile-timeout=PT2S
laslog.gateway.login.profile-validity=PT5M
laslog.gateway.login.attempt-validity=PT5M
laslog.gateway.login.pending-connection-validity=PT10M
laslog.gateway.login.maximum-profile-concurrency=2
laslog.gateway.login.maximum-open-connections=128
laslog.gateway.login.maintenance-interval=PT5S
laslog.gateway.login.maintenance-batch=100
laslog.gateway.binding.enabled=true
laslog.gateway.binding.active-digest-key-id=local
laslog.gateway.binding.digest-keys.local={keys['binding']}
laslog.gateway.binding.minimum-replacement-interval=PT2S
laslog.gateway.binding.maximum-challenges-per-connection=10
laslog.gateway.admission.enabled=true
laslog.gateway.admission.decision-validity=PT10S
laslog.gateway.admission.maximum-operations-per-connection=1000
laslog.gateway.execution.enabled=true
laslog.gateway.execution.maximum-wait=PT10S
laslog.gateway.execution.check-interval=PT0.1S
laslog.gateway.execution.maximum-concurrent-polls=4
laslog.gateway.execution.maximum-batch=32
laslog.access-expiry.entitlement.interval=PT1S
laslog.access-expiry.entitlement.batch=16
laslog.access-expiry.visitor.interval=PT1S
laslog.access-expiry.visitor.batch=16
laslog.sso-reconciliation.enabled=true
laslog.sso-reconciliation.active-interval=PT10S
laslog.sso-reconciliation.inactive-interval=PT12H
laslog.sso-reconciliation.tick-interval=PT1S
laslog.sso-reconciliation.active-workers=8
laslog.sso-reconciliation.inactive-workers=1
laslog.sso-reconciliation.active-queries-per-second=8
laslog.sso-reconciliation.inactive-queries-per-second=1
laslog.sso-reconciliation.foreground-queries-per-second=3
laslog.sso-reconciliation.max-query-concurrency=16
laslog.sso-reconciliation.application-reserve=PT0.1S
laslog.sso-reconciliation.margin=PT1S
laslog.sso-reconciliation.lease=PT10S
laslog.sso-reconciliation.backoff=PT2S
laslog.sso-reconciliation.max-backoff=PT30S
laslog.sso-reconciliation.max-active=100
laslog.sso-reconciliation.max-known=1000
'''
    config.write_text(text, encoding='utf-8')
    host = f'''# Historical LASLOG only. Current LASLOG does not support this configuration.
spring.config.import=file:./build/local-sso-legacy/sso-client.properties
spring.datasource.url=jdbc:postgresql://127.0.0.1:54330/laslog
spring.datasource.username=laslog
spring.datasource.password=local-only-laslog
laslog.host-tool.enabled=true
laslog.sso-access.enabled=true
laslog.sso-access.issuer=http://127.0.0.1:9000
laslog.sso-access.query-base-uri=http://127.0.0.1:9000
laslog.sso-access.client-id=${{laslog.bff.client-id}}
laslog.sso-access.client-secret=${{laslog.bff.client-secret}}
laslog.sso-access.timeout=PT2S
laslog.security-state.enabled=false
laslog.security-state.active-key-id=local
laslog.security-state.token-keys.local={keys['custody']}
'''
    (FOLDER / 'host-tool.properties').write_text(host, encoding='utf-8')
    print(json.dumps(dict(legacyBusinessConfigurationReady=True, suppressionDatabase=database,
                          noBusinessAuthorityCreated=True, hostConfirmationStillRequired=True), indent=2))


def main(java_home):
    if not FOLDER.parent.is_dir():
        raise RuntimeError('Backend build parent must exist')
    FOLDER.mkdir(exist_ok=True)
    credentials = FOLDER / 'sso-client.properties'
    if not credentials.exists():
        credentials.write_text('# Historical LASLOG only. Do not import into current LASLOG.\n'
                               '# Replace these two values with the privately delivered dedicated FIRST_PARTY client.\n'
                               'laslog.bff.client-id=REPLACE_WITH_CLIENT_ID\n'
                               'laslog.bff.client-secret=REPLACE_WITH_CLIENT_SECRET\n', encoding='utf-8')
    secrets_path = FOLDER / 'local-keys.json'
    if not secrets_path.exists():
        value = {name: base64.b64encode(secrets.token_bytes(32)).decode() for name in ('custody', 'gateway', 'binding')}
        value.update(tlsPassword=secrets.token_urlsafe(32), ledgerPassword=secrets.token_urlsafe(32), ledgerId=str(uuid.uuid4()))
        secrets_path.write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8')
    keys = json.loads(secrets_path.read_text(encoding='utf-8'))
    pfx = FOLDER / 'local-edge.p12'
    if not pfx.exists():
        result = subprocess.run([str(java_home / 'bin/keytool.exe'), '-genkeypair', '-alias', 'laslog-local',
                                 '-keyalg', 'RSA', '-keysize', '2048', '-validity', '30', '-dname', 'CN=127.0.0.1',
                                 '-ext', 'SAN=IP:127.0.0.1,DNS:localhost', '-storetype', 'PKCS12',
                                 '-keystore', str(pfx), '-storepass:env', 'LASLOG_LOCAL_EDGE_STOREPASS'],
                                env={**os.environ, 'LASLOG_LOCAL_EDGE_STOREPASS': keys['tlsPassword']}, capture_output=True)
        if result.returncode:
            raise RuntimeError('Local HTTPS certificate generation failed')
    (FOLDER / 'edge.json').write_text(json.dumps(dict(origin='https://127.0.0.1:3443', backend='http://127.0.0.1:8090',
        staticRoot=str(ROOT / 'front-end/.output/public'), pfx=str(pfx), passphrase=keys['tlsPassword']), indent=2) + '\n', encoding='utf-8')
    config = f'''# Historical LASLOG and loopback HTTP SSO provider only. Not supported with current LASLOG.
# The local HTTPS edge is loopback-bound and overwrites forwarding metadata.
spring.config.import=file:./build/local-sso-legacy/sso-client.properties
spring.datasource.url=jdbc:postgresql://127.0.0.1:54330/laslog
spring.datasource.username=laslog
spring.datasource.password=local-only-laslog
spring.flyway.default-schema=public
server.address=127.0.0.1
server.port=8090
server.forward-headers-strategy=framework
server.servlet.session.cookie.name=__Host-laslog_session
server.servlet.session.cookie.path=/
server.servlet.session.cookie.http-only=true
server.servlet.session.cookie.secure=true
server.servlet.session.cookie.same-site=lax
laslog.bff.enabled=true
laslog.bff.public-origin=https://127.0.0.1:3443
laslog.bff.issuer=http://127.0.0.1:9000
laslog.bff.allow-loopback-http=true
laslog.bff.authorization-uri=http://127.0.0.1:9000/oauth2/authorize
laslog.bff.token-uri=http://127.0.0.1:9000/oauth2/token
laslog.bff.jwk-set-uri=http://127.0.0.1:9000/oauth2/jwks
laslog.bff.end-session-uri=http://127.0.0.1:9000/connect/logout
laslog.bff.revocation-uri=http://127.0.0.1:9000/oauth2/revoke
laslog.bff.scopes=openid,profile
laslog.bff.http-timeout=PT2S
laslog.bff.refresh-before-expiry=PT30S
laslog.bff.logout-state-ttl=PT60S
laslog.bff.worker-interval=PT5S
laslog.bff.worker-batch=16
laslog.security-state.enabled=true
laslog.security-state.active-key-id=local
laslog.security-state.token-keys.local={keys['custody']}
laslog.sso-session-adapters.enabled=true
laslog.sso-session-adapters.idle-lifetime=PT30M
laslog.sso-session-adapters.absolute-lifetime=PT8H
laslog.sso-refresh.enabled=true
laslog.sso-refresh.timeout=PT2S
laslog.sso-backchannel.enabled=true
laslog.sso-backchannel.lease=PT10S
laslog.sso-backchannel.replay-retention=PT8H
laslog.sso-backchannel.sid-retention=PT9H
laslog.sso-revocation.enabled=true
laslog.sso-revocation.timeout=PT2S
laslog.sso-revocation.lease=PT10S
laslog.sso-revocation.max-attempts=5
laslog.sso-revocation.backoff=PT2S
laslog.sso-revocation.max-backoff=PT30S
laslog.sso-revocation.receipt-retention=P1D
laslog.sso-revocation.failed-secret-retention=PT1H
laslog.sso-revocation.cleanup-batch=100
# Business/onboarding/gateway initially remain off;--enable-business prepares their prerequisites.
laslog.onboarding.enabled=false
laslog.gateway.enabled=false
laslog.sso-access.enabled=false
'''
    application = FOLDER / 'application.properties'
    if not application.exists():
        application.write_text(config, encoding='utf-8')
    (FOLDER / 'SSO-CLIENT-REGISTRATION.md').write_text('''# Historical LASLOG local SSO registration

For an old LASLOG release and its loopback HTTP SSO provider only. Current LASLOG
cannot use these files, and this registration does not enroll revocation sync.
Use the running SSO admin UI at http://127.0.0.1:9000/admin/clients.
Do not reuse the historical sample8088 client or put secrets in chat/source.

- Suggested client ID: laslog-local-integration
- Name: LASLOG local integration
- Type: FIRST_PARTY
- Redirect URI: https://127.0.0.1:3443/login/oauth2/code/las-sso
- Post-logout redirect URI: https://127.0.0.1:3443/logged-out
- Back-channel logout URI: http://127.0.0.1:8090/internal/oidc/backchannel-logout
- Resource audience: urn:las:resource:laslog
- Scopes: openid profile
- Code+PKCE S256 and refresh token;client_secret_basic

Save the returned client ID/one-time secret only in sso-client.properties beside this file.
Do not reuse your SSO account password as a client secret.
The historical configuration initially enables OIDC only. For that release, business entry
requires the registered FIRST_PARTY client, a separate suppression database and host confirmation.
The self-signed HTTPS certificate is local development only;visit and trust/accept it
in the testing browser before initiating OIDC. Do not change the SSO hostname mid-flow.
''', encoding='utf-8')
    print(json.dumps(dict(folder=str(FOLDER), credentials=str(credentials), origin='https://127.0.0.1:3443',
                          legacyClientInputRequired=True), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--legacy-op', action='store_true', help='Acknowledge that this setup is unsupported with current LASLOG')
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument('--java-home', type=pathlib.Path)
    action.add_argument('--check-client', action='store_true')
    action.add_argument('--enable-business', action='store_true')
    args = parser.parse_args()
    if not args.legacy_op:
        parser.error('Historical tool only: --legacy-op is required. For current LASLOG, follow the independent browser sessions deployment guide.')
    if args.enable_business:
        enable_business()
    elif args.check_client:
        check_client()
    else:
        main(args.java_home)
