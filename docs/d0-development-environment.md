# D0 Isolated Development Environment — Proposal

- Date: 2026-10-01
- Status: foundation/Nuxt/W04-A–B/password evidence locally verified; actual client/public HTTPS/SSO/entry gates pending
- Depends on: [engineering proposal](d0-engineering-baseline.md)

## Service boundaries and candidate addresses

| Service | Candidate development address | Ownership and isolation |
| --- | --- | --- |
| SSO | `http://127.0.0.1:9000` | Existing independent application; its Compose database remains `127.0.0.1:54329/las_sso` |
| User-deployed test SSO | `https://lasso.ruomeng.tech` | Public Discovery checked read-only on2026-10-11; dedicated client/deployed version and exact LASLOG origin/callback/back-channel still pending |
| LASLOG V1 backend | `http://127.0.0.1:8090` | Implemented foundation; BFF/business features still pending, independent datasource |
| Nuxt public development origin | `http://127.0.0.1:3000` | Same-origin browser APIs/OIDC routes are proxied to V1 without prefix removal |
| LASLOG PostgreSQL | `127.0.0.1:54330/laslog` | Implemented separate 18.4 Compose configuration, local-only bind and own role/volume |
| Attachments | Dedicated LASLOG development volume | Not the frontend public tree or game server save directory |
| Plugin tests | Loopback random HTTP ports | No live proxy or remote whitelist required for current unit/integration transport tests |

8090/54330 are foundation config,3000 is local Nuxt UI/transport. User deferred actual SSO origin; HTTP is not Secure Cookie/OIDC acceptance.8081/8082 archived,8088 not repurposed; consistent hostname/loopback HTTP. [W03](w03-frontend-foundation-contract.md) records22unit+9browser/HTTP/static evidence.

The supplied test SSO advertises Code/refresh, S256, RS256 and revocation; exact issuer omits trailing slash and only `openid` is advertised. It is suitable for later W04 acceptance, not a substitute for registration or a default endpoint. For back-channel tests the remote server needs a reachable LASLOG HTTPS receiver; it cannot call workstation `127.0.0.1:8090`. See [SSO-05 handoff](sso-integration-handoff.md#user-deployed-test-sso--2026-10-11). Current worker tests use loopback HTTP/PG and performed no real remote revocation.

## Configuration requirements

W05-A now requires the optional onboarding gate plus matching-issuer service-access configuration. Local271/237PG/frontend30+22 is fixture acceptance; no production administrator is seeded. Ordinary artifact/defaults remain probe-only. See [basic invitation contract](w05-entry-invitation-contract.md), next host-confirmed bootstrap/recovery.

B V9/login900s/POST reauth/GET own243/211PG, frontend27+17, same external default-off/no newsecret. Actualpassword-page/client/TLS pending,[B](w04-password-evidence-contract.md); A historical below.

W04-A -PlasSsoBffRuntime=true uses separate -bff.jar/gradle-bff.lockfile; runtime defaults false and requires complete external settings/Secure hostCookie/concrete W02 adapters. config/bff.yml.example has placeholder names only: use a protected external copy via Spring additional config, never insecure local-cookie defaults. logged-out belongs BFF state, signed-out SPA. [W04](w04-bff-runtime-contract.md):214 backend/182PG, frontend24+13, not browserTLS/deployedSSO acceptance.

- The foundation supplies local datasource configuration and isolated test fixtures; non-local datasource settings are mandatory. D1 adds public base URL, issuer/client credentials and security-state inputs. No configuration falls back to archived remote endpoints or SSO sample credentials.
- Use independent LASLOG datasource role/volume and resource attachments. Do not query SSO tables, import legacy credentials, reuse SSO client secrets with the reference BFF, or automatically run migrations on legacy hosts.
- Register a dedicated V1 development OIDC client. Current local `laslog-bff` registration belongs to the sample BFF at 8088; a new 8090/3000 origin is not already authorized. Proposed public callback is `http://127.0.0.1:3000/login/oauth2/code/las-sso` and logout callback `http://127.0.0.1:3000/logged-out`; register exact URIs and controlled back-channel reachability in D1.
- New frontend preserves API/auth/intermediate authorization/callback/back-channel paths: Nitro mount removal is compensated in targets and HTTP-tested. Archive is reference. Static deployment routes BFF before SPA; no production proxy embedded.
- New platform and legacy browser cookies use distinct names and host/path rules. Trust forwarded headers only from the known local/reverse proxy. Do not make a browser submit an issuer, verified subject or administrative role in lieu of BFF identity.

## Startup and remaining integration sequence

1. In `LASSSO/las-sso-server`, start existing Compose PostgreSQL and local SSO using the verified README commands. Testcontainers fixture creation is independent of this database.
2. From `back-end/laslog-server`, start its Compose database. Attachment storage remains planned; no attachment service is present. Validate that the local datasource is 54330/laslog.
3. Start the current foundation on 8090 and check readiness. Only probes are permitted. D1 then adds reproducible starter resolution and the reviewed BFF/security/session contracts, not an implicit default login.
4. Compatible Node (verified24.15.0)/Yarn4.12.0 in `front-end/`: immutable/dev/lint/test/build, then Chromium/test:browser for UI/transport. Client/HTTPS/CSRF/login/logout acceptance W03/W04; no SDK CSRF endpoint guessed.
5. Only after D1–D3 endpoints exist, configure an isolated gateway with real registered connection IDs and dedicated service identity. Never use a fabricated local ID to make a mock ALLOW look like a real admission.

Current foundation commands in `back-end/laslog-server`: `docker compose up -d`, `.\gradlew.bat bootRun --args="--spring.profiles.active=local"`, `.\gradlew.bat build --no-daemon --console=plain`, and `.\gradlew.bat :test --tests "org.las.log.FoundationDatabaseIntegrationTest"`. The build and real container-backed migration/readiness verification are recorded in its README. No public browser login command or API is supplied yet.

## Test and artifact boundaries

D1-A local verification needs no SSO startup: HTTP/PostgreSQL fixtures test the seven-field query and V3 epoch barrier, including real V2 upgrade. Enable only with explicit `LASLOG_SSO_ACCESS_ENABLED`, issuer/query-base/client settings; default false adds no consumer bean or permit route. Restart preserves epoch/version/barrier facts but re-queries. The backend has 47 passing tests, zero skips. Fixed `.20261007.1` public SDK/hash/alignment probes use an explicitly supplied file repository, never build/start the sibling. Actual SSO/client/recovery/session wiring and active polling remain pending.

- Use real PostgreSQL Testcontainers for unique constraints, locking, credentials, version/idempotency and first-binding races; do not replace these with H2/maps. JVM-only tests may run without Docker, but report skipped database tests explicitly and require a Docker-enabled verification step before persistence acceptance.
- Starter/BFF tests verify PKCE/session/logout integration as well as LASLOG's application-owned security chain. A cookie existing after restart is not evidence that authorized-client state/freshness is valid.
- Tests never inherit old remote default configuration. Use loopback fixtures and isolated accounts/data for external HTTP/session/gateway behavior.
- Old frontend tooling is reference backup; new Nuxt has pinned commands in front-end/README. Plugin Java25 remains LASVCPlugin, Java21 backend not parent build.
- Local Gradle home/proxy troubleshooting belongs to session settings, not committed workstation paths. CI uses the pinned Wrapper, version catalog/locks and known artifact input, not arbitrary cached sibling JARs.

## Completion gate

Compose/profile/Wrapper, locks, migration/security and wire-helper tests have real PostgreSQL evidence. Explicit source/local artifact starter resolution works without runtime auto-configuration. Cursor/idempotency persistence and production artifacts remain open; D1 closes identity/session/password freshness and D3 gateway services. ADR-0023 removes MFA from V1; this environment still selects no production topology, RPO/RTO or credential TTL.
