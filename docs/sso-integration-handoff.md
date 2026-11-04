# LASLOG D1 SSO Integration Handoff

- Date: 2026-10-02
- Status: consolidated D1 placement accepted; .20261007.1 development input pinned/compile-verified and epoch consumer fixture-tested on 2026-10-08; live/runtime acceptance pending
- Latest decision (2026-10-11): the user accepts bounded remote authorization residue after a lost refresh result. Historical RT compensation is a deferred optimization, not a W02/W04 integration prerequisite (§3.2).
- Chinese counterpart: [SSO handoff](zh-CN/sso-integration-handoff.md)
- Owning LASLOG contract: [D1 identity/session/onboarding](d1-identity-onboarding-contract.md)
- Architecture and execution overview: [SSO architecture/roadmap](sso-architecture-and-roadmap.md)

## 1. Ownership and delivery process

The user assigned SSO to another session. This LASLOG/Velocity session edits only `LASLOG/` and `LASVCPlugin/`; SSO server, starter, sample BFF, migrations, configuration and documentation changes belong to the SSO session. Read-only source inspection is integration evidence, not permission to change or run that application.

For each SSO requirement: record the request here, obtain user review, let the user transfer it to the SSO session, and wait for the returned supported version/contract/test evidence. LASLOG then verifies its own consumer against that delivery. Existing worktree code and earlier green tests are historical evidence, not a pinned delivered SDK. No credentials or tokens belong in the return document.

The no-MFA choice and fifteen-minute, initiating-browser/login-session password window are already confirmed. Independent SSO lifecycle event delivery is deferred; initial integration uses authenticated queries, active-principal refresh and inactive-principal reconciliation. The user also accepted local browser login loss at initial LASLOG process restart (ADR-0024); new top-level SSO is required, and old step-up evidence is not inherited. SSO's own JDBC sessions and game-outage policies remain separate.

The consolidated [SSO capability/defect/plan summary](research/sso-status-and-plan-2026-10-02.md) records the latest user delivery, source/report evidence, original 14 issue IDs and dependency advisory. The SSO session owns maintaining its status report and implementing its repairs; do not create duplicate issue IDs from this handoff.

## 2. Observed baseline

| Capability | Observed evidence | Delivery status |
| --- | --- | --- |
| Starter input | `org.las:las-sso-spring-boot-starter:0.1.0-dev.20261007.1`; JAR/ZIP hashes match; module-metadata and POM-only public-API compile probes pass | Development input pinned; outside LASLOG runtime |
| Application-owned chain | Public `LasSsoSecurityConfigurer.configure`, trusted authorization customizer, success/session-ID/destruction hooks and replaceable error handler | Delivered public contracts; LASLOG runtime chain pending |
| Security-state adapters | Public session-owned authorized-client, back-channel session, replay/process and durable revocation-submission interfaces | Delivered SPI; LASLOG W02-A/B custody, refresh intent/CAS and receipts verified, SDK/HttpSession adapters/replay/worker pending |
| W02-C consumer acceptance | Staged initial-client/HttpSession custom Bean and public SDK callbacks execute in22 real-PG cases | normal89 + isolated22 =111/zero skips; runtime refresh, durable index/replay/sink/worker and live browser remain pending |
| W02-D consumer acceptance | Public refresher Bean/filter, real bounded loopback HTTP and V5–V6 intent/CAS execute in22 additional PG cases | isolated44 + normal89 =133/zero skips; next durable back-channel index/replay and sink/worker; runtime/real SSO remain pending |
| W02-E consumer acceptance | V7 scoped sid barrier/index + digest replay leases/receipts; actual SDK controller/beans and local RS256 fixture in25 new PG cases | isolated69 + normal89 =158/zero skips; next known-token sink/worker/retention/cleanup, then runtime/real SSO/browser |
| W02-F consumer acceptance | V8 known-token public sink/worker, HMAC dedup/original-client binding, bounded HTTP/retry/leases/results/maintenance in36 new HTTP/PG cases | isolated105 + normal89 =194/zero skips; staged runtime scheduling/packaging, frontend/client preparation and real SSO/browser still pending |
| Lost refresh-result compensation | User-returned `0.1.0-dev.20261009.2` source/dependency review: consumed predecessor RT is not resolved by `/oauth2/revoke` | User deferred the enhancement on 2026-10-11; accepted baseline is local invalidation, durable known-token retry and honest remote-result reporting (§3.2) |
| Recent password | Delivered prompt/max_age, V14 atomic challenge and frozen signed auth_time; refresh never advances it | SSO prerequisite received; LASLOG initiating-session fifteen-minute gate/browser acceptance pending |
| Service access | Supported authenticated seven-field query including opaque stateEpoch; expected-epoch SSO restore procedure | LASLOG V3 barrier fixture-tested; real dedicated client, coordinated recovery and query budgets pending |

The fixed return records 505 server + 193 starter + 37 sample BFF = 735 tests, zero failures/errors/skips with required PostgreSQL. This session only inspected the report and consumed the SDK; it did not rebuild/publish/start SSO. Old 126/20 reports and the 2026-10-02 all-open issue snapshot are historical. Original issue closure follows the SSO-owned current record, not an inference from a total test count. No production approval is implied.

Fixed source: `a442b0b1b9c5d7668c6dc214b5e6440ee927f443`, tree `56f696e02361b575d32c75581796867133863c8d`, independent of later sibling HEAD. Starter SHA-256 is `7f4caa2dfff814499bc628e0654371cfadda6df4474b0b8eb0af1e09409fbe32`; ZIP SHA-256 is `9f41ee29b14efae8534ca052678af48d01a27d115cfc9949a9c63669cbe88d1b`. Explicit extracted `sdk/maven` consumption pins Boot 4.1.1/Security 7.1.1/Framework 7.0.9/Jackson 3.1.7/Tomcat 11.0.26/Log4j 2.25.5 through catalog and Gradle-generated locks. The compile probe/hash/dependency-graph checks do not activate OIDC. This is a development file delivery, not a signed hosted production release.

## 3. Requests to the SSO session

### SSO-01: Public security-chain composition — needed before LASLOG runtime starter integration

Provide a supported public API for applications that own their SecurityFilterChain, without relying on a hidden filter, reflection or copied source. Exact Java class names are for the SSO session to propose and document.

Required behavior:

- Compose PKCE S256 resolution, authorized-client refresh/freshness enforcement, session registration and current/global logout with LASLOG's chain. Preserve LASLOG CSRF and deny-by-default domain gates; authentication must not imply membership or administrative authority.
- Expose supported login/callback-completion, HTTP Session ID rotation and destruction hooks. SSO-01 wires these hooks once; SSO-02 supplies the session/security-state adapters they invoke. LASLOG owns initial business-restart invalidation under ADR-0024; the starter need not implement a LASLOG-specific startup generation or a second lifecycle pipeline.
- Allow an application-specific refresh/security error writer, or document an explicit uncommitted protocol error contract. LASLOG must not rewrite an already-committed problem+json response.
- Keep the sample's default behavior working; unconfigured LASLOG keeps its probe-only boundary. Supply tests demonstrating both default-chain and application-owned-chain use, PKCE and no duplicated filters.

### SSO-02: Replaceable session/security-state contracts — initial single-instance scope

Provide public interfaces and bean-replacement behavior for session-owned authorized clients, indexing/invalidation, validated logout replay state, reliable token-revocation retry submission and refresh coordination. The SSO session owns supported reusable API/default behavior; LASLOG owns its consumer storage, transactions and token protection. Initial business restart invalidates old local login/Token/reauthentication state; persistent browser-login restoration and distributed shared-session refresh are later requirements.

Use the SSO-01 lifecycle hooks and existing supported Spring extension contracts where sufficient; add a new library API only for a verified integration gap. Index/storage adapters are not another login chain. LASLOG implements its restart policy and own data migrations; the SSO session delivers replaceable contracts and compatible behavior.

Acceptance needs:

- Save/load/refresh/remove Token state against the same local login-session/registration key; independent browsers must not share state by subject. This is B1's existing repair requirement, not an optional persistence enhancement.
- Support verified issuer/client/subject/sid indexes and invalidate or generation-reject old local sessions, Tokens, transactions and recent-password evidence at initial restart. Persistence, if used, must not inadvertently restore login. Later retained-login adapters must support stored identifiers rather than only live HttpSession references.
- Replay distinguishes identical validated issuer/jti/content retries from conflicting content. A failed invalidation must not be recorded as a successfully completed delivery that will never be retried.
- Revocation work can be accepted durably by a LASLOG adapter. Local logout still ends the local session first; temporary SSO unavailability does not restore it. The callback shape and retry/idempotency behavior must be documented.
- Refresh coordination serializes rotating RT use for one local session/registration. A JVM lock is sufficient only for the declared initial single-instance, restart-invalidated session model; later shared multi-instance Tokens need distributed coordination. Neither mode merges independent sessions.
- Tests prove custom adapters are actually invoked and the old in-memory implementation is not an unavoidable dependency. LASLOG will supply real-database restart/race tests for its adapters; SSO need not create LASLOG tables.

### SSO-03: Supported password-evidence contract — verify/preserve existing capability

The server-side password page, V14 challenge and frozen signed auth_time already have returned implementation/test evidence. Do not rebuild them as a new feature. Remaining work is identifiable version/contract confirmation, any missing supported client extension, and LASLOG's consumer acceptance.

Confirm the delivered authorization server supports validated `prompt=login`, `max_age=0`, positive max_age and `prompt=none` errors, with password entry at SSO only. Document supported authorization request methods and exact error/claim behavior.

- Signature-verified ID Token auth_time must reflect actual password verification and remain frozen for its authorization across refresh; issue time or another session's password check must not advance it.
- Confirm subject/sid behavior across password verification and HTTP Session ID rotation; requests cannot authorize a different browser or mismatched original authorization request. Missing/future evidence fails the requested freshness gate rather than being invented.
- Keep CSRF, same-origin/rate limits and single-use/expiry protection on the password page. Include Code/PKCE exchange, bad parameters, wrong passwords, expiry, replay and JDBC/restart evidence in returned tests.
- Verify that SSO-01's shared public resolver/callback hooks, or documented standard Spring hooks, allow LASLOG to add prompt/max_age and local one-time correlation. Do not create a separate callback implementation just for SSO-03. Ordinary login/refresh must not overwrite all local sessions' high-risk evidence.

The SSO session does not implement LASLOG's fifteen-minute business gate, host confirmation, bootstrap/recovery authority or business-command resubmission. Those remain LASLOG responsibilities.

### SSO-04: Freeze authenticated service-access query — verification first, extend only for a demonstrated gap

Current observed request:

```http
GET /internal/v1/principals/{subject}/service-access
Authorization: Basic <dedicated first-party client credentials>
```

Delivered response has exactly `issuer`, UUID `subject`, `decision` (ALLOWED/DENIED), `reason`, opaque nonblank `stateEpoch`, integer `stateVersion` and UTC `changedAt`, with Cache-Control no-store. It is not authenticated by the human OIDC bearer token. Versions order only in `(issuer, subject, stateEpoch)`; new restore epoch may have lower versions, and unknown subjects also carry epoch. Missing global epoch fails 503. Consumers must use local request generations, block unexpected epochs, establish an independently verified epoch through a fresh barrier and reject retired results; epoch/UUID/time sorting is invalid.

Confirm these requirements:

- Freeze wire types, nullability, reason catalog and error semantics. Current reasons include ACTIVE, PRINCIPAL_NOT_FOUND, ACCOUNT_DELETED, ACCOUNT_FROZEN, DELETION_PENDING, DELETION_HELD, PASSWORD_CHANGE_REQUIRED, CREDENTIALS_DISABLED and ACCOUNT_STATE_INVALID.
- Version advances in the same transaction as a decision-affecting account/credential/deletion mutation; lower versions cannot represent a later allow. Document restoration/security-epoch behavior so LASLOG does not silently discard a post-restore denial as an old response.
- Preserve an authoritative distinction between reversible denial and permanent deletion. A missing/unknown subject is denied but cannot alone be treated as proof for irreversible LASLOG data cleanup. Document retention of terminal identity/deletion evidence.
- Confirm how one reviewed LASLOG first-party client is authorized for queries and how client disabling/secret rotation fails. Invalid credentials, network errors and invalid payloads are dependency failures at LASLOG, not synthetic account denials.
- Supply lifecycle transition, credential/deletion-version and query-authentication tests. Identify any supported throughput limits so LASLOG can budget active refresh and inactive reconciliation. A batch endpoint/event stream is not required for this first handoff; no one-minute guarantee is claimed from the query endpoint alone.

W06-B consumer preparation (2026-10-13): the user chose first100 active/1000 known subjects and24h inactive discovery. Local V20 scheduling/shared quotas/cooldown/leases/known-subject sources pass449 tests/zero skips;100/1000 actual HTTP/PG first active round16,720ms. The fixture budget uses lane qps8 active/1 inactive/3 foreground and total HTTP concurrency16, with2s full-query timeout. These are consumer test inputs, not approved production defaults or SSO capacity claims. Before enabling against a deployed SSO client, return supported throughput/concurrency/429 Retry-After behavior for its dedicated query registration. No batch/event/unknown-user-search contract is requested, and this session did not edit/start SSO. [W06-B](w06-sso-reconciliation-contract.md) records exact assumptions and remaining real/game acceptance.

### SSO-05: Dedicated development registration — configuration after user review

#### Local real-login blocker — 2026-10-31,diagnosed only

The user started SSO at `http://127.0.0.1:9000` and registered the independent `laslog-local-integration` FIRST_PARTY client for HTTPS3443. Service-access authentication and browser authorization initiation pass. Fresh real callbacks fail401. Exception-only JVM capture identifies `[invalid_id_token] ... Signing keys unavailable`;actual JWKS GET returns200 with `application/json;charset=ISO-8859-1`. LASLOG's bounded JWKS client rejects that declared charset before signature verification. Its412-byte ASCII body is valid public-key JSON. Replaying identical bytes through the actual client rejects the original header but accepts UTF-8 or no charset. [Paired diagnosis and command](local-real-sso-validation.md#confirmed-callback-failure-diagnosis--2026-10-31no-repair-applied).

Request within this existing integration item:SSO owner confirm the response-generation path and return standards-compatible JSON/JWK content type/encoding evidence for the live JWKS route,without changing identity/signature policy or publishing secrets. LASLOG separately owns reviewing consumer compatibility and misleading invalid-identity versus key-unavailable error classification. No SSO code/config/startup change,consumer runtime repair or successful end-to-end login is claimed by this diagnosis. The user previously requested diagnosis before repair;preserve that boundary.

W05-A now locally wires the authenticated query/current60s exact observation with basic entry and administrator invitation authorization,271cases/237PG/frontend30+22. Enabling onboarding requires approved matching-issuer query credentials; callbacks pin the current service epoch, old logins cannot adopt a recovered epoch. No SSO admin-search role or unknown-user lookup introduced. Dedicated client/query registration and actualHTTPS/SSO still pending; [contract](w05-entry-invitation-contract.md). Host bootstrap/recovery is LASLOG's next slice, not a request for SSO-side implementation.

B2026-10-12 local prompt/maxAge/publicSDK/login-iss-sub-sid/strict900s/originalclient-extra-revocation243/211PG, frontend27+17. Deployment acr urn:las:loa:1/amr pwd/integer frozen auth_time/stable sid then realtwo-browser/wrongpwd/TLS/JWKS/restart needed. SameSDK/noSSO change, addresses deferred; [B](w04-password-evidence-contract.md) local not registration/passwordpage proof.

Provide a documented registration procedure for a distinct LASLOG V1 confidential client, separate from the reference BFF at port 8088. The following addresses remain candidates until the public origin is finalized:

W03 Nuxt static foundation (ADR-0026) now passes22unit+9browser/HTTP. The user deferred integration addresses; no registration was performed.3000 is local UI/transport, not Secure Cookie/OIDC approval. Pending checklist (no secrets):

- [ ] Approved public HTTPS origin/exact callback/post-logout, consistent hostname.
- [ ] SSO-reachable HTTPS back-channel and routing/reachability evidence.
- [ ] Independent client ID/external secret setting names/Basic-Code-refresh-S256/accepted scopes-audience-query eligibility.
- [ ] Deployed SSO source/version/claims/auth_time/logout contract; LASLOG SDK stays `.20261007.1`.
- [ ] Actual LASLOG public-origin/edge/TLS/direct-port policy and real browsers. W04-A locally supplies fixed-origin callbacks, LASLOG-owned CSRF acquisition/rotation/Origin/errors; SDK remains without bootstrap.

Preserve intermediate `/oauth2/authorization/las-sso` too; API/protocol precedes SPA fallback. See [W03](w03-frontend-foundation-contract.md).

W04-A local214 backend/182PG, frontend24+13 now includes failed received-code custody. **Post-logout still `/logged-out` BFF state→303 `/signed-out` SPA**, exact protocol precedes fallback, display never OP callback. Actual client/HTTPS/user-deferred addresses pending, no SSO registration/startup/credentialed operation; [W04-A](w04-bff-runtime-contract.md) distinguishes fixtures/live.

- Callback: `http://127.0.0.1:3000/login/oauth2/code/las-sso`
- Post-logout return: `http://127.0.0.1:3000/logged-out`
- Back-channel delivery: a reviewed reachable LASLOG endpoint ending in `/internal/oidc/backchannel-logout`; the SSO session and LASLOG must agree on reachability before registration.

Document client-id, scopes (openid/profile), resource audience, PKCE S256, query access eligibility, logout behavior and secret configuration names. Secret values are delivered through deployment configuration, never this document. Production origins are a later D6 input, not a copy of loopback settings.

#### User-deployed test SSO — 2026-10-11

The user supplied `https://lasso.ruomeng.tech/` as a test deployment. A read-only GET of [`/.well-known/openid-configuration`](https://lasso.ruomeng.tech/.well-known/openid-configuration) succeeded. Exact issuer is **`https://lasso.ruomeng.tech`** without trailing slash; token/revocation endpoints are `/oauth2/token` and `/oauth2/revoke`, JWKS `/oauth2/jwks`, logout `/connect/logout`. It advertises authorization Code, refresh, PKCE S256, RS256 and Basic client authentication. `scopes_supported` currently lists only `openid`: profile scope and dedicated service-access query eligibility require supported registration confirmation, not assumptions from Discovery. This GET identifies neither deployed source/version nor a LASLOG client.

This site is useful for W04 real login/refresh/password/logout/back-channel acceptance; W02-F transport/race/fault tests continue using isolated loopback HTTP and PG. No live account/token revocation, credentialed query, administrative registration or SSO restart was executed here. Before integration, return deployed version/source/claim contract, an independent LASLOG client ID and secret setting names (secret values external), exact approved browser origin/callback/post-logout URIs, query eligibility and a server-reachable HTTPS back-channel address. Public SSO cannot reach LASLOG's workstation loopback; W03 must choose a reachable test endpoint/tunnel/deployed backend and precise hostname/path policy. The current 3000 origin is still a candidate. The provided host is an integration input, not a hardcoded runtime default or production cutover decision.

### SSO-06: Identified consumable delivery — needed for reproducible integration

Return the starter coordinates/version, source revision or explicit worktree provenance, Java/Boot baseline, dependency locks, public API changes and the supported consumption method. A reviewed local artifact is sufficient for the development integration; hosted immutable release provisioning remains D6/release work. Keep machine-specific repository paths, proxy ports and credentials out of source.

Existing source/local publication probes are D0 evidence, not a new publication feature to implement again. SSO-06 identifies the actual starter version containing SSO-01/02 extensions and separately identifies the SSO server revision/contract providing SSO-03/04; server features are not packaged into the library. Return confirmed behavior and component provenance together, avoiding a circular wait between SSO-03 contract confirmation and SSO-06 version identification. A newer library change requires a new identifiable input and verification; hosted publication is not a D1 development prerequisite.

### 3.1 Overlap review and consolidated placement — 2026-10-02

The user requested comparison before scheduling. All six requirements are included in the [consolidated D1 plan](v1-design-delivery-plan.md); this is planning acceptance, not SSO delivery or production acceptance.

| Request | Existing overlap | Consolidated work, owner and gate |
| --- | --- | --- |
| SSO-01 | D1 application-owned chain; B2 callback registration and B5 return target | SSO delivers supported composition/hooks and uses original issue IDs for repairs. LASLOG D1-C wires one chain, safe return and tests; no second callback pipeline |
| SSO-02 | D1 session/Token/replay/revocation adapters; B1–B4; ADR-0024 | SSO delivers replaceable contracts and original fixes; LASLOG D1-B owns storage/security work, D1-C owns restart/uptime behavior. Cross-restart browser login and multi-instance remain later |
| SSO-03 | Completed SSO password evidence; ADR-0023 and D1 section 7 | Existing server capability is reused, supported version verified with SSO-06; common hooks come from SSO-01. LASLOG D1-C alone consumes/correlates evidence and enforces fifteen minutes |
| SSO-04 | Existing service-access query; A1/A3; R09 | SSO confirms/authenticates query, version/restore/deletion semantics and throughput. LASLOG D1-A implements observations/reconciliation, D3 binds active-game refresh; no duplicate query endpoint or new event stream |
| SSO-05 | D0 candidate origins and dedicated client registration | LASLOG D1-C defines reachable origin/proxy routes, then SSO registers/configures the dedicated client. The 3000 candidate is not a frozen production/development input |
| SSO-06 | Existing D0 composite/local artifact probe; D6 hosted release | SSO identifies consumable input; LASLOG resolves/pins/verifies it before D1 runtime acceptance. No repeat publication implementation and no hosted-repository gate for development |

Resolved ambiguities: shared lifecycle/client hooks are used once; SSO capability is distinct from LASLOG policy/consumer storage; durable security work does not imply persistent browser login. Corrected the main plan's hosted-artifact gate to D6. Unresolved wire/restore/throughput, callback-origin and Java-interface details stay explicit acceptance dependencies, not invented implementations.

### 3.2 SSO-02 acceptance refinement: lost refresh result

Fixed `.20261007.1` artifact inspection confirms public `LasSsoAuthorizedClientRefresher.refresh(Authentication, HttpServletRequest, HttpServletResponse)` and conditional replacement of both that bean and `OAuth2AuthorizedClientManager`. The default single-flight refresher delegates to the manager; the filter then reloads the repository and checks AT freshness. These are supported integration points for LASLOG-owned intent/CAS handling, not durable refresh receipts or runtime adapter acceptance. No hidden implementation is copied.

W02-B preserves a received result across same-process storage failure. It cannot recover a successor token lost after remote rotation but before durable local custody. The initial question was whether revoking the retained predecessor RT could compensate for the lost result. The user-returned review below confirms that this optional path is **not implemented** in the reviewed `.2` server. The user has accepted the current limitation and deferred stronger remote compensation; this is not an active SSO-02 delivery prerequisite.

#### Accepted baseline and deferral — 2026-10-11

The user explicitly accepted: **record historical RT compensation as a later optimization; do not implement it now**. Refresh uncertainty ends local login and prevents old authorization reuse; known tokens and accepted revocation work are retained durably for retry. If a successor token was lost before durable custody, remote authorization may remain until its existing expiry or another supported revocation action. The reviewed family has a 14-day absolute lifetime from initial authorization, not from the failure; honor the supported server's actual deadlines. This does not restore LASLOG login, business authority or recent-password evidence.

Worker receipts distinguish completion of an RFC7009 request for a known token from proof that an unknown successor family was revoked. HTTP 200 can finish the known-token protocol task under that contract; keep the uncertain remote-family outcome recorded under the security-work retention policy. Do not endlessly retry a successful protocol response solely to pursue the deferred guarantee, report remote-family cleanup as confirmed, or deliberately reuse the predecessor at `/oauth2/token`.

This is a project reliability choice. [RFC7009 §2.1–2.2](https://www.rfc-editor.org/rfc/rfc7009.html#section-2.1) allows server-specific cascading revocation and HTTP 200 for invalid tokens; it does not mandate consumed-predecessor revocation of successors. [RFC9700 §4.14.2](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.14.2) describes rotation/reuse detection, not this client-crash compensation guarantee. Lack of the optional path alone is not a standards violation or a reason to block runtime refresh. SDK adapter, local failure handling, durable jobs and live acceptance are still required.

#### Returned finding — 2026-10-10

The returned review identifies **`0.1.0-dev.20261009.2`**, source `297cdfc0dcf06a9db421064d5328b7bb71f07859` / tree `a7b9bc6493083d1959d079158391ab6e77b45d59`. LASLOG read the [release manifest](../../LASSSO/release/0.1.0-dev.20261009.2/provenance/release-manifest.json) and listed dependency evidence read-only to identify the return; packaged Spring Security Authorization Server is 7.1.1. This finding does **not** upgrade LASLOG's pinned `.20261007.1` SDK. The SSO review performed no changes, live revocations or new targeted tests; LASLOG has not executed those tests either.

- After A→B rotation, the current Authorization contains B. The standard revocation provider calls `findByToken(A, null)`; the current-token lookup no longer finds A and returns without revocation, while the endpoint can still return HTTP 200. `SecurityAwareAuthorizationService.findByToken` adds historical lookup only for explicit `id_token`, not old RT or null-type lookup. Thus **revoking consumed A does not revoke B through this path**.
- Historical RT HMAC records already associate A with its family/Authorization, but currently serve refresh-reuse detection. Existing `AuthorizationPersistenceTest.refreshTokenRotatesAndReuseRevokesTheWholeFamily` asserts that reusing rotated A at `/oauth2/token` deletes the Authorization, marks the family history REVOKED, emits a CRITICAL `REFRESH_TOKEN_REUSE_DETECTED` event and back-channel work, returns `invalid_grant`, and then refuses B. It is existing evidence for reuse handling, not evidence for historical RT revocation.
- **Do not adopt deliberate refresh reuse as routine compensation.** An uncommitted first refresh leaves A CURRENT, so retrying it may issue another successor; reuse handling creates a security incident and `invalid_grant` alone does not establish which state was revoked.
- Family/Authorization deletion is not account-global revocation. Back-channel notification addresses `client_id + sid`, not family ID; multiple matching business logins can be invalidated, with client/subject fallback when sid is absent. Specify and test authorization scope and notification/local-invalidation scope separately.
- The returned retention rules protect CURRENT/ROTATED history; the family has a 14-day absolute lifetime from initial authorization. History cleanup requires REVOKED state, no parent Authorization, and both Token expiry and revoked_at older than the configured retention (default 30 days). Transient-pepper changes affect historical identification. These are reviewed SSO boundaries, not LASLOG retention defaults or a guarantee of predecessor lookup across arbitrary key changes.

Source references supplied by the return and inspected read-only: [authorization lookup](../../LASSSO/las-sso-server/src/main/java/org/las/sso/oidc/SecurityAwareAuthorizationService.java), [existing reuse test](../../LASSSO/las-sso-server/src/test/java/org/las/sso/persistence/AuthorizationPersistenceTest.java), [history cleanup](../../LASSSO/las-sso-server/src/main/java/org/las/sso/maintenance/RuntimeHistoryCleanup.java). These worktree links may move; the release provenance above identifies the reviewed `.2` input.

#### Future optimization: candidate and acceptance evidence

If the optimization is scheduled later:

1. Specify a supported lost-result compensation contract. Extending the **existing `/oauth2/revoke`** with authenticated client-ownership checks and atomic historical-RT family revocation is a candidate; the SSO owner defines locking against concurrent rotation, CURRENT/ROTATED handling, history/pepper limits, failure semantics and notification scope. No new endpoint or SDK API is assumed necessary. This candidate is not an implemented guarantee.
2. Supply real PostgreSQL evidence: A→B then revoke using A alone and B refresh refuses; repeated compensation is idempotent; wrong-client requests and other clients/browser families are isolated; compensation versus in-flight refresh leaves no usable successor; cleanup/pepper boundaries and sid/subject notification scope are explicit. Also cover the case where the initial refresh did not commit, so A is still CURRENT. State remaining AT validity/other residual effects and any unavoidable enforcement window.
3. Return exact supported version/provenance/documentation and test commands/counts/skips. LASLOG pins and verifies a changed input before claiming the stronger guarantee. These tests belong to the deferred optimization, not current W02/W04 completion.

Continue LASLOG session/refresh adapters, logout replay and durable queue/worker development using the accepted baseline. HTTP 200 for old A does not prove successor-family cleanup, but the accepted residual outcome does not block integration. No historical-RT compensation implementation or dedicated test work is scheduled now.

Status: **deferred optimization, current limitation accepted by the user on 2026-10-11; not a W02/W04 or V1 release prerequisite**. Actual adapter/runtime acceptance remains pending for its own requirements; the SDK remains pinned to `.20261007.1`.

## 4. Return format and LASLOG acceptance

Ask the SSO session to return:

1. Requirement IDs with implemented, verified-existing, pending or unsupported status, plus the proposed resolution for any gap.
2. Public API/HTTP/claim contract, relevant migration/compatibility notes and original issue-ID closure evidence; the latest reauthentication delivery does not prove existing P1 repairs.
3. Exact artifact version/source provenance and how LASLOG obtains it.
4. Exact test commands, executed/passed/failed/skipped counts and Docker database evidence; separate JVM/MockMvc tests from real browser/deployment evidence.
5. Registration/configuration procedure and unresolved user decisions, without secrets.

After user review, LASLOG pins the delivered input and runs its own consumer tests: application-owned chain, session isolation/restart, refresh races, signed logout/replay, query ordering and local fifteen-minute reauthentication boundaries. An SSO delivery does not automatically close D1.

## 5. Work this session can do now

Latest W02-F (2026-10-11):36 new known-token HTTP/PG cases verify public sink/source dedup, original client binding, lease/retry/terminal/error/secret/cleanup boundaries. Isolated105 + normal89 =194/zero skips (168PG), fresh build and module/POM modes passed. Test SSO Discovery is reachable as recorded in SSO-05; next frontend/origin/client preparation (W03), then explicit runtime chain/worker scheduling and real SSO/browser acceptance (W04). Historical RT compensation is deferred; session/refresh-history retention and operational dead-letter tooling remain follow-ups.

Historical W02-E (2026-10-11): durable sid barriers/session ownership and replay leases/receipts passed25 new PG cases, isolated69 + normal89 =158/zero skips, including local RS256/tamper and V6 upgrade. W02-F above now supplies the staged known-token sink/worker/maintenance. Current next work is W03 origin/frontend/client then W04 runtime/browser; historical RT compensation remains deferred. No real SSO/JWKS/browser or protocol route is claimed.

Historical W02-D (2026-10-11): staged HTTP refresh connects the pinned public SDK/Spring SPI to V5–V6;22 real HTTP/PG cases verify its intent/CAS/flight/fault boundaries, isolated44 + normal89 =133/zero skips. W02-E above now supplies durable sid barriers/index/replay; current next work is revocation sink/worker/retention/cleanup. Runtime remains off; no SSO build/start or compensation optimization was performed.

Historical W02-C (2026-10-11): staged initial-client/HttpSession repository/listener are verified with actual selected SDK beans and22 real-PG cases; normal build89, combined111/zero skips. W02-D above supplies the next V5–V6 public HTTP refresh slice; current next work is durable index/replay/sink/worker. Code remains outside foundation runtime and historical RT compensation stays deferred. Earlier W02-A/B figures below are historical evidence.

W02-A/B update (2026-10-09): [internal security-state custody](w02-security-state-contract.md) implements V4–V6/plain MyBatis encrypted custody, atomic end/removal/revocation intent, startup generation, committed refresh intent/CAS, late-result jobs, keyed receipts and fault recovery. Seventeen W02-B cases follow the historical 71-test W02-A build; the current backend passes 88 tests, zero skips. Pinned SDK bytecode confirms remove precedes remote sink submission, but SDK repository/HttpSession adapters and a remote worker remain unconnected. Continue those adapters/replay/worker under the accepted lost-result baseline in §3.2; historical RT compensation is deferred.

D1-A status (2026-10-08): seven-field parsing and V3 issuer/generation barrier, retired epochs and minimal deletion high-watermark are implemented. The backend passes 47 tests, zero failures/errors/skips, including 33 D1-A HTTP/PostgreSQL cases plus V2-to-V3 upgrade/rollback evidence. Explicit fresh reconciliation requires the expected local generation and independently verified new epoch; old/retired responses cannot switch or poison it. Default-disabled, no authentication/business permit. Actual SSO/client and coordinated host recovery, session/client/callback/password-evidence invalidation, active/inactive schedules, domain deletion/audit/backup suppression and game enforcement remain pending. SSO-01/02/03/04/06 development contracts/input have returned; SSO-05 exact registration remains unresolved. D1-B is the next independent implementation slice.

1. **D1-A: service-access consumer/observations.** Draft parsing/error mapping against observed SSO-04 fields, implement finite-timeout query and durable version observations, and use loopback HTTP/PostgreSQL for delay/conflict/expiry/restart tests. Reconcile the draft with the returned supported query/version/restore contract before live acceptance. Define active/inactive reconciliation; actual gateway scheduling/enforcement is D3. No live SSO credentials or new production permit rule are needed for fixture development.
2. **D1-B: local session and durable security-work specification/adapters.** Connect the verified session-owned Token protection and V5–V6 refresh intent/CAS storage to the public SDK lifecycle, logout replay and reliable revocation outbox; preserve durable observations/audit. Verify local refusal, known-token retries and recorded remote uncertainty using the accepted §3.2 baseline. Cross-restart browser login is optional later work; do not copy hidden starter behavior.
3. **D1-C: OIDC and recent-password integration.** In parallel, finalize candidate origin/path-preserving proxy and SSO-05 registration inputs. Runtime integration requires reviewed SSO-01/02/03/06 delivery, actual SSO-05 registration and SSO-04 acceptance for protected use. Wire one login/callback/logout chain and local password evidence; verify session isolation, restart/old-callback rejection, safe return and fifteen-minute expiry. Unknown configuration keeps the foundation boundary.
4. **D1-D: bootstrap/recovery and invitations.** Finalize wire/schema/page contracts and implement host-confirmed initialization, constrained recovery, invitations, profiles and visitor/member relationships, with real-database single-use/capacity/race tests. Login alone never grants entry or roles.
5. **D2 then D3/D4.** Implement server/whitelist/ban authorization first, then reviewed gateway registration/binding/admission and VCPlugin integration. The plugin may collect source-pinned isolated handshake evidence earlier; real JSON admission requires a LASLOG-issued connection ID and service credentials. Finally run browser/game E2E for the first vertical slice.

D0 cursor/idempotency persistence is supplied where the first affected domain requires it, with its contract/tests; it is not claimed complete by this scheduling change. D5 and D6 remain part of full V1.

The main plan tracks D1-A through D1-D as one set of tasks. SSO repair work can proceed alongside LASLOG fixtures/specification; a repaired original issue satisfies its corresponding handoff prerequisite without a duplicate repair task. SSO-03 server evidence is partial completion, not completion of D1-C. This document's planning acceptance does not expand the SSO session's approved repair batch or authorize deployment.
