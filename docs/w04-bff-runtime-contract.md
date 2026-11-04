# W04-A Opt-in BFF Runtime — Verified Local Slice

- Date: 2026-10-11
- Status: runtime packaging/owned chain/CSRF/logout/finite job scheduling verified locally; W04 is not complete
- Depends on: [W02 custody](w02-security-state-contract.md), [W03 frontend](w03-frontend-foundation-contract.md), [D1](d1-identity-onboarding-contract.md), fixed SDK `0.1.0-dev.20261007.1`

Latest B2026-10-12: [login password evidence](w04-password-evidence-contract.md), V9/five-minute/strict signed900s/end/frontend. **102+105+36=243/zero skips211PG**, frontend27unit+17browser. A counts historical; actualclient/TLS/SSO/eligibility/entry pending.

## 1. Two explicit gates

The ordinary backend artifact remains probe-only and excludes SDK/adapters/BFF classes. `-PlasSsoBffRuntime=true` compiles the accepted `src/ssoAdapters` and new `src/ssoRuntime`, includes the hash-verified fixed starter, and produces `laslog-server-0.1.0-SNAPSHOT-bff.jar`. It uses separate Gradle-generated `gradle-bff.lockfile`; ordinary resolution keeps `gradle.lockfile`. No sibling source/composite input is accepted for runtime packaging.

Even the BFF artifact defaults `laslog.bff.enabled=false`. The application excludes automatic SDK configuration and imports its public configuration only through the enabled, deferred application-owned composition. Disabled artifact tests show no SDK controller or worker and one foundation deny chain. Enabling a foundation-only artifact fails startup; enabling runtime without complete reviewed settings or concrete durable adapters also fails. Build mode alone does not open authentication.

The enabled chain permits exact protocol/own-session/CSRF routes and probes; all business/gateway routes remain denied, including an authenticated identity. It creates no LASLOG profile, membership, role, recent-password evidence or eligibility grant. Current SSO service-access/onboarding/epoch enforcement remains its next consumer integration, not implied by ID Token validation.

## 2. Configuration and transport

Supply all `laslog.bff` inputs externally:

| Input | Meaning |
| --- | --- |
| `public-origin` | Exact HTTPS origin, no trailing slash/path/query/credentials; never request-derived |
| `issuer` | Exact reviewed issuer; no runtime test-site default |
| `client-id`, `client-secret` | Dedicated confidential client; secret stays outside documents/source |
| `authorization-uri`, `token-uri`, `jwk-set-uri`, `end-session-uri`, `revocation-uri` | Reviewed endpoints on the configured issuer origin; obtained from verified registration/Discovery inputs, not uncontrolled redirects |
| `scopes` | Explicit accepted set containing openid, optionally profile only if approved |
| `http-timeout` | 100ms–30s finite code/JWKS transport budget |
| `refresh-before-expiry` | Explicit0–5m refresh lead |
| `logout-state-ttl` | Explicit1s–5m callback-state lifetime |
| `worker-interval`, `worker-batch` | Fixed delay1s–5m, finite1–100 tasks per tick, one thread/no overlapping ticks |
| `allow-loopback-http` | Default false; permits only loopback HTTP OP fixtures/development, never a public HTTP browser origin |

Security-state encryption keys and enabled session/refresh/back-channel/revocation policy remain required under W02. No test lifetime/key/retry/retention becomes a runtime default. Cookie must be `__Host-laslog_session`, Secure/HttpOnly/Lax/Path=/, no Domain, root context; the ordinary `local` profile's insecure `laslog_local` cookie fails this BFF gate unless explicitly replaced with the secure policy. Forwarded headers stay untrusted (`none`); exact configured callback/logout URLs do not depend on incoming Host/X-Forwarded. TLS edge, direct-port boundaries and real browser origin are still deployment acceptance inputs.

Code uses the public Spring response SPI with Basic/Code/PKCE, finite full-body transport/no redirects/no application retries/128KiB/strict JSON. Identifiable received credentials enter encrypted in-process custody before ID/semantic validation; a missing ID Token, wrong nonce, ended browser or failed registration submits known credentials durably to W02 revocation. Successful SDK registration marks the callback accepted before return navigation. If sink storage fails, encrypted material retries in a bounded scheduler pass; a process crash before durable reception remains an explicitly recorded remote uncertainty, not claimed OP cleanup. Initial access lifetime subtracts latency; refresh keeps its pre-request anchor. Spring/Nimbus RS256/time/issuer/audience/nonce validators verify identity; no UserInfo/business claim grant. JWKS finite budget/128KiB/no redirects and validated logout type/issuer/raw fields feed SDK sid/replay execution.

## 3. Routes and CSRF

| Route | Behavior |
| --- | --- |
| GET `/api/auth/login` | Fixed SDK redirects to intermediate authorization; returns allowlisted `/` or `/workspace` only |
| GET `/oauth2/authorization/las-sso` | Public SDK expiring session/state/nonce/PKCE authorization transaction |
| GET `/login/oauth2/code/las-sso` | Owned transport, Spring verification, W02 custody and SDK registration; safe correlated return |
| GET `/api/auth/session` | Unwrapped own identity snapshot/no-store, not business eligibility |
| GET `/api/auth/csrf` | LASLOG-owned `{headerName:"X-CSRF-TOKEN",parameterName:"_csrf",token:<masked proof>}`, no-store |
| POST `/api/auth/logout` | Origin + session-bound CSRF; ends local custody/browser,303 `/signed-out` |
| POST `/api/auth/logout/global` | Origin + CSRF + current auth, fixed SDK OP redirect/local termination/new anonymous state session |
| GET `/logged-out?state=...` | **BFF protocol callback**,43-character state, one session, exact expiry; serialized consumption prevents concurrent double success;303 `/signed-out` |
| POST `/internal/oidc/backchannel-logout` | Exact narrow CSRF/Origin exception; signed form token, durable scoped sid execution/replay,204 completion |
| SPA `/signed-out` | Rechecks session, never claims OP/browser logout merely from URL arrival |

The old W03 statement that `/logged-out` is SPA was corrected after inspecting the fixed SDK. Exact edge routing must send `/logged-out` to Spring before SPA fallback. The frontend's dev-only server middleware preserves this exact root path/query because a mounted Nitro proxy adds `/` to its empty suffix. It is not included as a production proxy in the static artifact.

HttpSessionCsrfTokenRepository plus Spring's masked request handler protects token/header/form. A proof obtained before login cannot authorize a post-login command; a different session cannot reuse it. Unsafe browser methods require one exact configured Origin; absent/wrong/duplicate/cross-site origins are rejected before side effects. CSRF GET rejects supplied foreign/cross-site Origin evidence; no CORS relaxation. Frontend fetches a fresh proof for each logout and submits a top-level same-origin POST form, keeping global OP redirects out of fetch/CORS. Confirmation precedes global submission; CSRF failure sends no logout and grants no success. Commands are never replayed automatically.

SDK/session failures integrate safe LASLOG JSON errors: SESSION_EXPIRED401, AUTHENTICATION_STATE_UNAVAILABLE503, AUTHENTICATION_FAILED401, CSRF_INVALID/ORIGIN_INVALID403. Auth/protocol success shapes stay unwrapped. Request IDs/no-store/no-referrer remain; no raw OP error/Token/password is displayed. Callback dependency failure differs from invalid identity. All other routes retain default denial.

## 4. Jobs and verified scope

SecurityWorkScheduler is enabled only with the complete runtime gate, runs one fixed-delay thread and finite batches through the existing durable W02 worker. No overlap, automatic command replay or retry storm; task DB leases/backoff/budget/secret erasure remain W02. A failed tick reports only a stable warning, keeps durable work for the next interval. No session/refresh-history purge, dead-letter administrator tool, new schema or historical-RT compensation is introduced.

Executed Java21/Docker evidence: **89 normal +105 SDK +20 W04-A =214 tests, zero failures/errors/skips**,182 real-PG cases (14 new PG/HTTP/MockMvc/Tomcat plus6 policy/custody cases). Module metadata and POM-only SDK/runtime modes pass. Opt-in BFF build/disabled foundation pass; JAR inspection confirms SDK/BFF only in -bff and no test fixtures. External placeholder-only configuration template is `back-end/laslog-server/config/bff.yml.example`.

New tests exercise actual Code/PKCE/nonce/RS256/JWKS/callback and PG custody, wrong nonce/replay, explicit return validation, independent-browser snapshots, session-bound/rotated CSRF, Origin rejection, local/global logout and concurrent state consumption, known-token worker ACK, signed sid back-channel, code timeout/no retry, default-disabled/missing-input/foundation-artifact gates and finite no-overlap worker. Actual random-port Tomcat verifies Session ID rotation/listener and Secure/HttpOnly/Lax Cookie response; its Java HTTP fixture manually carries Cookie across loopback HTTP and is **not** real browser TLS acceptance.

Frontend lint/type/static build passes with **24 unit +13 browser/HTTP cases**, zero failures/skips. Actual proxy includes `/logged-out`, static page is `/signed-out`, local/global form proofs and failure/no submission/confirmation are tested. Browser identity fixtures do not prove real SSO or server-side authorization.

```powershell
# backend, Java21/Docker; supply reviewed artifact repository externally
.\gradlew.bat build verifySsoSessionAdapters verifySsoBffRuntime --offline --no-daemon --console=plain -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
.\gradlew.bat verifySsoSessionAdapters verifySsoBffRuntime --offline --no-daemon --console=plain -PlasSsoPomOnly=true -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
.\gradlew.bat build verifySsoBffRuntime --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
```

## 5. Next W04 slice and true acceptance

W04-B local implementation is now verified under its [contract](w04-password-evidence-contract.md): forced password protocol, initiating issuer/sub/sid/login transaction, exact900s/one-time evidence, no ordinary-login/refresh shortcut, restart/end/mismatch refusal and explicit resubmission. Real dedicated SSO/TLS acceptance remains separate; W05 entry/host recovery reuses the internal gate.

Actual dedicated registration/public HTTPS origin/reachable receiver, deployed SSO contract/profile/query eligibility and live two-browser/reauth/refresh/logout/JWKS/restart/expiry acceptance still need [SSO-05](sso-integration-handoff.md). No real SSO was modified, started, logged into or used for Token revocation here. Remaining history/operations/eligibility/onboarding gates stay in their owning work batches; W04-A is local integration evidence, not M1 completion or deployment approval.
