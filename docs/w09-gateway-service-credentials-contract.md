# W09-A — Gateway Service Identity and Single-Credential Contract

[W09-G](w09-game-reduction-reporting-contract.md) adds scopes/revoke202 pending and current gateway-manager execution status,including REVOKED gateways/removed target mappings. Scope replacement preserves unchanged mappings rather than deleting/readding them. Credential revoke remains immediate401;no cleanup-auth exception is added and pending game commands are not labelled applied. Actual active scope-removal physical termination and revoked-key pending behavior verified.

- Date: 2026-10-27
- Decision: [ADR-0033](adr/0033-use-laslog-managed-single-gateway-credentials.md), user-selected LASLOG-issued single credentials with immediate old-key invalidation
- Implementation: real PostgreSQL/MyBatis service identity, credential governance and HTTP authentication delivered locally; V37 / `w09-a1` /47 definitions. Login attempts, game connections, player browser binding and admission remain subsequent slices.

W09-B follow-up:[real login attempt/native-result/pending connection contract](w09-login-attempt-connection-contract.md) now adds V38 actual HTTP/PG implementations and the main plugin HTTP adapter/native integration (883 backend/native JUnit,74 plugin tests). A's counts/artifact hashes below remain dated evidence;identity binding/browser/pass/admission and production acceptance are still subsequent.

## Ownership and credential lifecycle

Gateway IDs are server-issued UUIDv7 identities, separate from human SSO subjects, Minecraft UUIDs and physical/native handles. Each gateway has a nonempty explicit set of managed gameplay servers, one current credential generation, numeric resource revision and terminal revocation. A server may be served by more than one independently identified gateway; scope never implies a new production topology or player admission.

Credentials contain a public gateway reference plus 32 random bytes, encoded URL-safe without padding. Store only a domain-separated HMAC-SHA256 digest and externally configured digest-key ID. Raw credentials are excluded from row/command/result string representations, logs, audit, history and idempotency storage. Only the first committed issuance/rotation response carries the raw value; replay carries original operation metadata and no credential. Replay reauthorizes the current human before returning metadata and never changes current credential/expiry/state.

Management uses current onboarded Platform Administrator authority, original browser/login recent password (existing fifteen-minute evidence), reason/confirmation and exact resource version. Server Administrators, ordinary members/visitors, recovery-only users and service identities cannot manage gateways. Creation has an actor-scoped idempotency key; mutation keys are also operation/resource scoped. Existing 24-hour mutation-receipt convention applies, with expired keys refusing reuse rather than creating another secret. Rotation atomically replaces the only digest/generation; revocation cannot reactivate. Scope edits advance revision and require the same governance checks.

`platform.gateway.manage` is the fixed SYSTEM_ROLE/PLATFORM_ADMIN management path,not a new delegable role or service-assignment permission. List/detail require current platform authority;mutations additionally require recent password. Revocation clears current scope mappings and erases the credential digest/key ID. A same-scope edit is a version-checked no-op. Mutation receipts retain original result ID/revision/generation;after24h the BUSINESS retention lane irreversibly erases their payload fingerprints while retaining the non-reusable operation tombstone.

## HTTP boundaries

- Browser: `/api/v1/admin/gateways`, `/{id}`, `/{id}/credentials/rotate`, `/{id}/revoke`, `/{id}/servers`; existing BFF session, CSRF/Origin and current authority checks.
- Service: `/api/v1/gateway/**` has a separate stateless chain, accepts exactly one Bearer Authorization header and never adopts browser cookies. HTTPS is required; explicit development-only loopback HTTP is optional and cannot trust forwarded-header claims.
- First service endpoint: `GET /api/v1/gateway/service` returns the authenticated gateway's safe identity/generation/revision/current managed-server references. It is not an admission/probe-generated identity or a substitute for a registered game connection. Other service paths stay denied until implemented.
- All secret responses are `no-store`; no automatic retry or secret replay. Safe detail uses an exact numeric revision/ETag; management replay returns metadata, not a fresh ALLOW.

| Method/path | Exact input / output |
| --- | --- |
| `GET /api/v1/admin/gateways` | Safe metadata list in the common envelope,at most100 records;no credential/digest |
| `POST /api/v1/admin/gateways` | `{name,serverIds,reason,confirmed}` + `Idempotency-Key`;200 envelope `{gatewayId,revision,credentialGeneration,credential,repeated}`;credential only on first issuance |
| `GET /api/v1/admin/gateways/{id}` | Stable bare detail `{gatewayId,name,state,revision,credentialGeneration,serverIds}` with strong `ETag`/no-store;X-Request-Id remains in the header |
| `POST .../{id}/credentials/rotate` | `{reason,confirmed}` + exact `If-Match` + `Idempotency-Key`;same issued metadata with first-only replacement credential |
| `POST .../{id}/revoke` | Same required headers/body;metadata only;terminal revocation,zero active scope mappings |
| `PUT .../{id}/servers` | `{serverIds,reason,confirmed}` + exact `If-Match` + `Idempotency-Key`;metadata only,never a new credential |
| `GET /api/v1/gateway/service` | Exactly one `Authorization: Bearer <gatewayId>.<secret>`;200 common envelope `{gatewayId,credentialGeneration,revision,serverIds}`;only current ACTIVE/non-suppressed targets returned |

JSON shapes are strict:no extra actor/gateway/permission claims,numeric/string/boolean coercion or noncanonical UUID shorthand. Revisions/generations are decimal strings. Mutations require confirmed true,plain reason≤512 code points;names≤64 code points. Scopes are1–100 distinct actual ACTIVE servers,canonically ordered. Current local bounded administration stores/lists at most100 gateway identities (including terminal records);these are implementation bounds,not a per-human game-connection limit. Missing/weak/stale preconditions use428/412;conflicting/expired keys409;invalid credentials401,service scope denial403 and unavailable authority503. Unimplemented service paths remain denied even with a valid credential.

## Transactions, scope and existing lifecycle

Human management joins existing SSO observation → custody marker/session/password → platform authority gate → gateway row → sorted server-row locks. Service operations join platform shared gate → gateway share lock → current server share lock. No remote I/O occurs while these locks are held. Rotation/revocation/scope edits use exclusive authority/gateway locking, so old proof cannot start a new owning operation after their success. Final current checks follow required SQL/audit work; authentication at a filter alone never authorizes a later mutation.

Scope is checked against actual non-suppressed managed servers. Archive or independent deletion suppression cannot be bypassed by an old mapping. Root purge removes gateway/server mappings through the explicit deletion manifest; gateway identity and its other server scopes remain. No gateway owns a human membership responsibility, and changing its creating administrator's role does not impersonate or transfer that administrator to the service.

Root purge also advances each affected active gateway revision once when mappings are removed,so management ETags and captured service proofs cannot silently survive a changed representation. Repeating the same root purge does not keep advancing it. Required scope replacement/revocation checks the final exact stored set,including a trigger that silently skips DELETE;no stale mappings or false revocation may commit.

## Configuration and packaging

`laslog.gateway.enabled` defaults false. Enabled service authentication requires an explicit independent digest key ring and active key ID;see `back-end/laslog-server/config/gateway.yml.example`. Keep digest keys external and backed up;they are not gateway credentials or SSO client secrets. Changing the active digest-key ID affects newly issued gateway credentials;retain any verification keys still referenced by current records until those gateways are explicitly rotated. This does not introduce two simultaneously valid gateway credentials.

Browser management is included only in the opt-in BFF artifact and requires both gateway and onboarding enabled with the existing complete BFF configuration. Ordinary/host artifacts remain SDK-free. The new main gateway classes and V37 are packaged,but a default-disabled feature grants no service endpoint access. The frontend release catalogue/decoder now knows47 definitions;**a gateway-management page and plugin credential-loading client have not yet been implemented**.

The service chain uses a null security-context repository **and an explicit `NullAuthenticatedSessionStrategy`**. Merely selecting STATELESS did not prevent the default session-ID-change strategy from rotating a supplied existing human session during valid service authentication. A minimized real BFF/PG regression first failed with changed HTTP session ID and later CSRF503;the explicit no-op strategy fixes it. Tests preserve human session ID,attributes,principal and subsequent CSRF validity for both denied and successful service calls. Browser CSRF/Origin enforcement remains in the separate BFF chain;SSO source/delivery was not modified.

## Verification — 2026-10-27

Final backend acceptance: **593 normal +105 SDK adapters +155 BFF runtime +7 host =860**,zero failures/errors/skips. The owning gateway suite has19 actual-PG/security-chain tests;EntryBffIntegrationTest91 includes4 new governance/service/session-isolation cases. Verified boundaries include concurrent creation/rotation,CAS/current password/SSO/platform checks,cross-gateway target scopes,old proof after revocation/rotation,an in-flight local transaction serializing before rotation,final SQL rollback,required audit/scope counts,24h fingerprint erasure/tombstones,root-purge revision/nonrevival,and actual V36→V37 migration preserving existing audit with no credential/human seed. These use explicit local human/SSO fixtures,not live SSO authentication.

Frontend154 unit tests,ESLint/Stylelint/types/static generation and the5 affected authorization browser cases pass. Earlier full148 browser evidence is historical,not rerun here. Compatible Node24.15.0 was selected explicitly after the workstation's Yarn shim initially invoked22.19;initial browser launch lacked its pinned executable,which was installed without changing package/test policy. Existing Hikari/Testcontainer shutdown and Nitro file-URL warnings remain observations,not suppressed or treated as production fixes.

Ordinary,host and separately built BFF JARs contain the same14 gateway-core class bytes/current V37;only BFF contains the human gateway controller and SSO SDK. Evidence/source/XML hashes are captured at `back-end/laslog-server/build/gateway-evidence/w09-a-1793076887562284400/evidence.json` by `tools/gateway/verify_service_credentials.py`. Reproduce with Java21/Docker and the reviewed external SDK Maven delivery:

```powershell
.\gradlew.bat build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime --offline --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
.\gradlew.bat bootJar --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
python ../../tools/gateway/verify_service_credentials.py
```

Module-metadata SDK consumption was executed;prior POM-only SDK evidence is not claimed as a fresh W09 run. Real TLS/credential deployment,load/rate limits,rotation distribution,backup/restore latestness and multi-process operational acceptance remain open. No production credential was issued or deployment/SSO operation performed.

This local transaction fence is not a solution to R11's remote decision/native commit race. Unknown registration/end durability, profile lookup and retry-route policy, player browser binding/pass/session, service load limits, positive native transfer, provider/Paper/production deployment remain subsequent work.
