# Local real-SSO validation environment

2026-11-04 current diagnostic: [local clock-guard incident](local-vc-management-test.md#clock-guard-incident--2026-11-04). Services and anonymous SSO entry remain reachable,but an OS wall-clock step coincides with persistent background refusals and a captured gateway clock-guard exception. The user's exact authenticated request is not conclusively attributed;no restart/recovery was performed in that diagnosis. Older JWKS/Origin failures below must not be substituted for current evidence.

- Updated:2026-11-01. Real local SSO integration and workspace transport checks;human password/game acceptance remains separate.
- [中文](zh-CN/local-real-sso-validation.md). Plugin implementation:[W09-J](w09-configured-plugin-entry-contract.md).

## Workspace update — 2026-11-01

The [workspace UI](workspace-ui-contract.md) is built and the local BFF/HTTPS edge restarted with retained private configuration. Flyway validated V1–V43 and applied V44,which only expands fixed password-return destinations. Current observed BFF PID59936/8090 and edge PID58780/3443 must be rechecked before any process action. Restart invalidates earlier local browser logins. SSO was not modified,built or restarted here.

The documented Origin defect is now repaired in frontend/edge source and loaded locally:normal pages use strict-origin-when-cross-origin,while Minecraft confirmation keeps no-referrer and clears fragments. `node tools/gateway/check-local-workspace.mjs` uses actual Chromium/HTTPS3443 without API interception and passes exact-Origin top-level POSTs for reauthentication401,local logout303 and global logout401;literal null Origin still403. It also verifies dynamic SPA routing,asset404,confirmation no-referrer and client-navigation policy restoration. Anonymous401 is expected and is not password completion.

Frontend166unit/167browser/lint-types-static and ordinary backend683 tests pass. BFF runtime32 and entry BFF104 pass separately,zero failures/errors/skips;V43 upgrade preserves an existing BOUND password transaction. The user reported successful real login after the historical JWKS diagnosis. The old failure below is dated evidence,not a newly reproduced current login failure. Fresh human password re-entry,authenticated global logout/back-channel,host-confirmed administrator initialization and Minecraft acceptance remain to be performed by their owners.

## Running topology

2026-11-04 management-test update:retained local BFF/HTTPS edge restarted (observed PIDs44108/34636;recheck before action),real Flyway V44→V45 succeeded,readinessUP and anonymous HTTPS session200. Existing initialized platform/one locally eligible administrator preserved;no business server/gateway seeded. Independent persistent Paper A/B and a pending-credential P proxy are prepared under `LASVCPlugin/runs/management-test/`;see [manual management acceptance](local-vc-management-test.md). SSO9000 was not listening and the user elected to start it through its original owner;no SSO startup/edit/build is performed here. Gateway credential installation requires the actual administrator's first-only issuance and hidden local terminal input.

| Component | Address / state |
| --- | --- |
| Existing SSO,owned by its separate session | `http://127.0.0.1:9000` |
| LASLOG browser HTTPS entry | `https://127.0.0.1:3443` |
| LASLOG BFF,loopback upstream | `http://127.0.0.1:8090` |
| LASLOG PostgreSQL | `127.0.0.1:54330/laslog` |
| Independent suppression database on the same local PostgreSQL | `laslog_suppression_local` |
| Nuxt development server,optional | `http://127.0.0.1:3000`;not the OIDC browser entry |

Use the HTTPS entry consistently during a login. Its self-signed local certificate must be accepted/trusted in the testing browser. Do not switch between localhost and127.0.0.1 or between HTTP3000 and HTTPS3443 during a flow. SSO keeps its own canonical HTTP127.0.0.1:9000 origin.

`tools/gateway/local-https-edge.mjs` serves the generated frontend and preserves API/OIDC paths to the loopback BFF. It overwrites forwarding metadata and logs no protocol URL/body. The local backend trusts that loopback edge through its explicit external configuration;this is not a production proxy default.

## Dedicated client and private local inputs

The SSO administrator registered an independent FIRST_PARTY client,`laslog-local-integration`,with:

- Callback:`https://127.0.0.1:3443/login/oauth2/code/las-sso`.
- Post-logout:`https://127.0.0.1:3443/logged-out`.
- Back-channel:`http://127.0.0.1:8090/internal/oidc/backchannel-logout`.
- Audience:`urn:las:resource:laslog`;scopes:`openid profile`;Code/PKCE S256/refresh/client_secret_basic.

The user privately supplied the client secret for this local environment. It is stored only in the ignored,restricted `back-end/laslog-server/build/local-sso/sso-client.properties`;do not copy it into documentation or frontend configuration. `local-keys.json`,TLS material and generated backend/host configuration live in that same directory. Retain these keys with their local database;preparation does not rotate existing keys or overwrite an existing application configuration. Avoid `gradle clean` while this ignored local runtime directory is needed.

`tools/gateway/prepare-local-sso.py` supplies explicit local setup actions:

```powershell
# From LASLOG/,Java21 and existing build/parent
python tools/gateway/prepare-local-sso.py --java-home <jdk21>
# After filling the dedicated client file:
python tools/gateway/prepare-local-sso.py --check-client
python tools/gateway/prepare-local-sso.py --enable-business
```

`--check-client` performs authenticated service-access for a random nonexistent subject and requires the real SSO's DENIED/PRINCIPAL_NOT_FOUND response. It prints only client ID/status,not credentials. `--enable-business` provisions the independent local suppression DB/restricted ledger role once,verifies retained ledger identity and writes explicit BFF/onboarding/query/gateway/scheduler bounds. It neither creates a LASLOG profile/admin/server/gateway credential nor changes SSO. These local bounds are not production policy/SLA defaults.

## Startup and verification

The opt-in BFF JAR is built with the pinned reviewed SDK,not by rebuilding the sibling SSO:

```powershell
# LASLOG/back-end/laslog-server/,Java21
.\gradlew.bat bootJar --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
java -jar build/libs/laslog-server-0.1.0-SNAPSHOT-bff.jar --spring.config.additional-location=file:./build/local-sso/application.properties
# A separate terminal,from LASLOG/:
node tools/gateway/local-https-edge.mjs back-end/laslog-server/build/local-sso/edge.json
node tools/gateway/check-local-sso.mjs
```

Observed first-start failure:PostgreSQL's default `"$user",public` search path resolves to newly created schema `laslog` after the initial migration,so the BFF looked for history there while the actual43 migration records were in `public.flyway_schema_history`. The external local configuration now pins `spring.flyway.default-schema=public`;restart validated all43 migrations without baseline/drop/replay or business-table edits.

Executed checks:

- Dedicated real SSO client authenticates for FIRST_PARTY service-access,HTTP200.
- Original2026-10-31 BFF and independent suppression startup succeeded atV43;the2026-11-01 workspace update above is nowV44.
- Real Chromium sees anonymous LASLOG session,clicks the generated page login link and reaches the actual local SSO login page.
- Client ID/exact callback,Code,PKCE S256,state/nonce and Secure/HttpOnly/Lax/Path=/ host cookie verified;no human password was supplied by the agent.
- Profiles/admin/gateway credentials remain unseeded;the platform gate is uninitialized.

These checks do not prove code exchange for a real user,SSO logout delivery,password step-up or physical game entry. The user must log in at the HTTPS entry with their own SSO credentials.

### Historical callback failure diagnosis — 2026-10-31,no repair applied in that diagnosis

The user's fresh real login returns401/AUTHENTICATION_FAILED. A temporary exception-only JFR capture on the existing BFF process recorded `RestClientException: Signing keys unavailable` → `JwtException` → `OAuth2AuthenticationException: [invalid_id_token]`. The capture was stopped after reproduction;no application restart,authentication change or SSO edit was made.

The actual `GET http://127.0.0.1:9000/oauth2/jwks` returns200 with `Content-Type: application/json;charset=ISO-8859-1`. Its412-byte ASCII JSON body parses as one public JWK. LASLOG `BoundedJwksClient.exchange`,lines35–37,explicitly rejects any declared charset other than UTF-8,so it refuses these keys before signature verification. This is the demonstrated blocker,not a frontend error,password failure or missing LASLOG membership.

An isolated diagnostic compiles against the current actual LASLOG client and replays the **same exact public-key bytes**,changing only Content-Type:

| Public-key response header | Actual LASLOG client |
| --- | --- |
| Original `application/json;charset=ISO-8859-1` | Rejected:Signing keys unavailable |
| `application/json;charset=UTF-8` | Accepted |
| `application/json` | Accepted |

Reproduction command from the backend,with the existing private diagnostic files:

```powershell
.\gradlew.bat diagnoseLocalJwks -I build/local-sso/diagnostic.init.gradle --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

The probe passes all controls and prints only public response metadata. Temporary diagnostics remain under ignored/protected `build/local-sso/`;the JFR may contain exception metadata and is not a public artifact. The live SSO header and LASLOG runtime remain unchanged. SSO owns confirming/correcting its JSON response encoding/header;LASLOG owns any separately reviewed compatible-client/error-classification change. No proposed repair is applied yet,and later protocol stages still require real-login acceptance. One separate `authorization_request_not_found` was observed during the capture;reusing an already-consumed callback is not the fresh-login cause above.

## Business initialization and Minecraft follow-up

### Windows host-confirmation prerequisite — 2026-11-02

The user's valid BOUND claim passed host authorization,configuration,database access and exact-subject input,but failed at `WindowsHostSecurity.append()` before host confirmation could complete. Read-only checks on this workstation found neither `HKLM:\SYSTEM\CurrentControlSet\Services\EventLog\LASLOG-Recovery` nor its same-named source;both `wevtutil gl LASLOG-Recovery` and `EventLogConfiguration` report a missing channel. This is missing OS audit provisioning,not claim expiry or a database connection failure. An elevated Windows PowerShell5.1 operator must provision the dedicated source/log,retain/archive mode and restricted SYSTEM/Administrators ACL before retrying within the claim's original deadline. This session did not provision the log,elevate itself or perform a successful Windows write/readback/administrator activation.

### Historical recent-password Origin failure — 2026-10-31,diagnosis only then;repair verified above

After the user reported successful login,the top-level recent-password form returned403/ORIGIN_INVALID. Actual Chromium reproduction against the existing HTTPS entry confirmed a same-origin POST to `/api/auth/reauthenticate` sends `Origin: null` under the document's `no-referrer` policy,while `Sec-Fetch-Site` is `same-origin`. The policy is supplied by both the local edge response header and the generated frontend meta configuration;`BrowserBoundaryFilter` correctly rejects an Origin that is not the exact configured public origin.

A browser-only control on the same live page changes its meta referrer policy to `strict-origin-when-cross-origin`:the same form then sends `Origin: https://127.0.0.1:3443` and passes the Origin gate. The anonymous diagnostic receives401/AUTHENTICATION_REQUIRED at the next stage,as expected. No authenticated request,password,SSO write or production policy bypass is involved. Probe:`build/local-sso/diagnose-origin.mjs`,run with the prepared Node/Playwright environment. A first route-interception control perturbed navigation metadata and was discarded;the final control uses the normal page response and only a meta-policy change.

This is a LASLOG document-policy/form-transport integration bug,not an SSO password error or proof of mixed entry hostnames. It can affect other top-level POST forms such as logout. A later repair must reconcile the page/edge policy with browser POST behavior while retaining exact Origin/CSRF enforcement and protecting secret-bearing confirmation links;accepting `Origin: null` globally is not the resolution. Application/frontend/edge files and running services remain unchanged during this diagnosis.

After real login,first administrator setup follows [the host-confirmed bootstrap](w05-host-recovery-contract.md). SSO administrator status does not grant LASLOG authority. Windows requires an elevated authorized operator and a pre-provisioned protected retain/archive `LASLOG-Recovery` Event Log;the current agent token is not elevated and that log is absent. No direct SQL admin grant or authentication fixture substitutes for this boundary.

The prepared `build/local-sso/host-tool.properties` matches the BFF's keys and real service-access client. The host tool must run in an identified interactive console using this external configuration. Browser recent-password reauthentication,claim binding,host confirmation and explicit browser activation remain required. Native OS audit provisioning is an operator action,not performed automatically by app startup.

Only after bootstrap can the administrator create/register the game server and scoped gateway credential,configure the plugin mapping and start the exact P/Limbo proxy. No Minecraft proxy is currently claimed running;there is no fabricated gateway credential or game authority. The actual player should use the verified1.18.2 client combination until broader provider acceptance is supplied.
