# D1 Identity, Session and Onboarding Integration — Working Contract

- Date: 2026-10-02
- Status: implementation contract draft; no live login/onboarding is enabled by this document

W04-A [runtime](w04-bff-runtime-contract.md) locally verifies chain/CSRF/logout/finite jobs/Code-PKCE-RS256/session and failed received-code custody:214/182PG zero skips. Ordinary defaults probe-only; password/eligibility/entry/real SSO pending, protocol identity grants no entry/role.
- Depends on: [D0 engineering](d0-engineering-baseline.md), [common API](common-api-contract.md), [onboarding rules](platform-onboarding.md), [identity rules](identity-and-minecraft-access.md)

## 1. Separate gates and the invitation boundary

1. **OIDC identity:** validate issuer, subject, audience, signature, time, state/nonce and PKCE through the relying party. Username is mutable display input, never principal identity.
2. **SSO service access:** obtain current authoritative ALLOWED/DENIED state. An ID Token or unexpired access token does not replace the one-minute LASLOG observation gate.
3. **LASLOG entry and business authority:** invitation redemption establishes a profile/visitor/member relationship; current roles/scopes/restrictions decide each action.

OIDC callback may create restricted session/security metadata for an authenticated person with no LASLOG profile; it must not create an active visitor/member, grant roles, redeem an invitation, or bind Minecraft by opening a URL. The general SSO integration guide's automatic local-user creation is not adopted as automatic LASLOG onboarding. Users may log in, inspect their own entry state, sign out and redeem a valid invitation before ordinary protected business access is available.

## 2. Current executable dependencies

SSO is owned by a separate session. This session changes LASLOG/VCPlugin only; SSO/server/starter requests follow the user-reviewed [SSO handoff](sso-integration-handoff.md). Historical worktree evidence must be reconciled with the other session's returned version before live consumer acceptance.

- Starter controllers use `/api/auth/login`, `/api/auth/session`, `/api/auth/logout`, `/api/auth/logout/global`; callback is `/login/oauth2/code/{registrationId}` and Back-Channel Logout is `/internal/oidc/backchannel-logout`.
- Fixed development input `0.1.0-dev.20261007.1` provides public `LasSsoSecurityConfigurer.configure`, trusted authorization customization and session lifecycle hooks. Public authorized-client, back-channel session, logout replay, revocation task and error-handler interfaces are compile-verified through an isolated LASLOG probe. Runtime composition and LASLOG adapters remain pending; do not copy package-private filters.
- The public `LasSsoClientErrorHandler` allows application error integration. Defaults use application/problem+json, unlike LASLOG's common JSON error envelope. Choose an explicit strategy before runtime wiring; never rewrite a committed response. Interfaces do not provide a cross-storage transaction or close the local-logout-to-durable-submission crash window by themselves.
- Current SSO emits ID Token `acr=urn:las:loa:1`, `amr=[pwd]`. This password-only factor policy is sufficient for V1 under ADR-0023; those claims alone do not prove recent password entry. SSO-side PostgreSQL integration tests now verify `prompt=login`/`max_age`, a request/session-bound password page and signed `auth_time` frozen at authorization, including refresh preservation. LASLOG evidence consumption and end-to-end validation remain pending.
- Supported SSO service API is `GET /internal/v1/principals/{subject}/service-access`, with dedicated first-party client-secret Basic authentication. Its exact seven fields are issuer, subject, decision, reason, stateEpoch, stateVersion and changedAt, plus no-store. It is not the user's OIDC bearer token or LASLOG's common envelope. Missing global epoch fails 503; unknown subject still includes epoch, DENIED/PRINCIPAL_NOT_FOUND/version 0/null time.
- SSO currently increments service-access versions in account/credential/deletion mutations. The user confirmed independent lifecycle-state notifications are deferred. The initial LASLOG phase must use the authenticated query and monotonic versions; the query API does not prove that a durable notification stream or security-epoch notification API exists. Existing logout outbox is session revocation evidence, not the full service-state stream.

## 3. BFF security chain and routes (proposed)

[W04-A](w04-bff-runtime-contract.md) locally verifies opt-in BFF and Nuxt CSRF acquisition/rotation/Origin/safe-error/return/logout. `/logged-out` is BFF state callback and `/signed-out` SPA. Client/public HTTPS/live SSO and W04-B recent-password transactions remain pending; business routes stay denied.

| Route class | Admission | Required handling |
| --- | --- | --- |
| Liveness/readiness | Public minimal probes | No business state; readiness includes database |
| OIDC login/callback and logged-out | Protocol handlers | Top-level redirects, exact registrations, state/nonce/PKCE, controlled return target |
| `/api/auth/session` | Anonymous-safe own-session snapshot | No-store, no OAuth tokens; authenticated does not mean onboarded |
| `/api/auth/logout*` | Current browser session where applicable | POST/CSRF; current logout ends this BFF browser only; global uses verified SSO logout semantics |
| `/internal/oidc/backchannel-logout` | Validated signed Logout Token | Narrow CSRF exception, signature/issuer/audience/typ/events/time, replay/identity checks; not an anonymous trusted grant |
| Invitation inspect/redeem and own entry state | Appropriate restricted authenticated identity | Fresh SSO eligibility; explicit redemption and no other business authority |
| Business APIs | Eligible and onboarded principal plus resource policy | CSRF, owning-resource authorization and recent SSO password authentication for existing step-up actions; no V1 MFA |
| Gateway APIs | Separate service authentication | D3 credentials/scopes; a human Cookie must not grant service authority |

Use a dedicated V1 client rather than the reference BFF's local registration. Public-origin/proxy callback and logout addresses are exact, paths preserved and hostname consistent. Validate return navigation as a local allowlisted route rather than accepting arbitrary URLs. No browser fingerprint or request-supplied subject forms a security identity.

## 4. Local session ownership and restart — initial behavior decided

Under [ADR-0024](adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md), initial single-instance LASLOG does not retain local browser login across business-process restarts. Old local authenticated-session/authorized-client associations, incomplete OAuth/reauthentication transactions and recent-password evidence become unusable. The browser establishes a new top-level SSO login; an active SSO session can avoid ordinary password entry, but cannot automatically transfer old local high-risk evidence. Old Cookies/callbacks must be rejected. If local state is persisted, invalidate the previous process generation before accepting traffic.

During uptime, authorized clients, refresh coordination, logout and step-up evidence are scoped to **one BFF session**, not merely to username/sub. Register verified issuer/sid/subject indexes at successful callback and Session ID rotation; remove on destruction/revocation. Login and Token state deletion must agree. A single-instance refresh lock does not support future multi-instance shared state automatically.

Durable security work remains necessary. W02-A implemented V4 restricted `local_login_sessions`, encrypted initial `session_authorized_clients`, `token_revocation_jobs` and a process-generation marker under the [W02 security-state contract](w02-security-state-contract.md). Initial save/end/startup/ID rotation, crypto protection and rollback+latch recovery are fixture-verified (18 new cases; historical backend 71 tests, zero skips). It is default-disabled internal custody, not runtime authentication. At that slice's completion refresh intent/CAS was pending; W02-B below supplies it. `logout_replay`, worker execution/retention, SDK/HttpSession lifecycle and reauthentication storage remain pending. No LASLOG adapter accesses SSO tables.

W02-B subsequently adds V5–V6 committed refresh intents, versioned CAS, separate encrypted returned-token revocation work and HMAC-bound result receipts (17 new cases; **88 current backend tests/zero skips**). A failed local save latches refusal and retains a received result in-process for recovery; a crash before the result can be durably received remains open. `logout_replay`, remote worker/retry/retention, SDK/HttpSession lifecycle and password evidence remain pending. Neither slice enables OIDC or accesses SSO tables.

The user-returned `.20261009.2` review confirms that revoking consumed predecessor A at `/oauth2/revoke` does not currently invalidate successor B. On 2026-10-11 the user accepted local refusal, durable known-token retry and recorded remote uncertainty; a lost successor may remain until existing expiry or another supported revocation. Historical RT compensation is a deferred optimization, not a runtime-refresh prerequisite. HTTP 200 may complete the known-token protocol request without proving successor-family cleanup; do not use deliberate RT reuse as cleanup. See [SSO-02 §3.2](sso-integration-handoff.md#32-sso-02-acceptance-refinement-lost-refresh-result). The pinned SDK is not upgraded by this decision.

W02-C now stages the initial-client repository and HttpSession lifecycle wrapper against the pinned public SDK. Actual Bean selection/save-success/rotation/destruction/logout and atomic initial-custody/fault recovery pass 22 SDK/PG cases; normal build is89, combined111/zero skips. Staged classes/starter are excluded from foundation runtime. Current public client save rejects refresh replacement until the V5–V6 refresh adapter is connected; durable index/replay/sink/worker and real login/callback remain pending. See [W02 §10](w02-security-state-contract.md#10-w02-c-staged-authorized-client-and-httpsession-adapters--2026-10-11).

W02-D connects a staged public refresh Bean to V5–V6 using the public Spring grant/response SPI and bounded HTTP. Twenty-two HTTP/PG cases verify actual Bean/filter use, stable-login flight/ID rotation, intent-before-send, late/stale/restart results, ambiguity and storage recovery. Isolated SDK cases now44 plus normal89 =133/zero skips (107 PG). AT/known RT deadlines are not extended by latency/rotation; returned ID claims do not update password evidence. Code remains outside production runtime; durable back-channel index/replay, sink/worker and live OIDC remain next. See [W02 §11](w02-security-state-contract.md#11-w02-d-staged-public-sdk-http-refresh--2026-10-11).

W02-E now supplies V7 scoped sid guard/durable session index and digest-bound replay leases/receipts with staged public SDK replacements. Verified sid signals atomically end scoped logins/queue known work; physical-container or DB/receipt failures cannot become success, and late initial acceptance/use/refresh is guarded. Fixed first-party SDK requires sid; subject does not imply global logout. Twenty-five PG cases advance isolated scope69 + normal89 =158/zero skips (132 PG), with one actual local RS256 verification path in addition to decoding fixtures. Explicit lease/replay/sid-retention policy is required; automatic deletion, remote sink/worker and real OIDC/browser remain pending. See [W02 §12](w02-security-state-contract.md#12-w02-e-durable-back-channel-sid-barriers-and-replay--2026-10-11).

W02-F supplies V8 known-token execution and staged public sink/worker/maintenance: original client identity, context-HMAC dedup, committed lease before bounded HTTP, retry/terminal protocol results and secret/receipt cleanup.36 HTTP/PG cases make isolated105 + normal89 =194/zero skips (168PG). ACKNOWLEDGED is RFC7009 response completion, not unknown family cleanup; UNCERTAIN refresh facts remain. Scheduling/runtime packaging and real browser/SSO acceptance, session/refresh history policy and operational dead-letter tooling remain. The user test issuer is recorded in SSO-05 after read-only Discovery, not yet an approved client/runtime registration. See [W02 §13](w02-security-state-contract.md#13-w02-f-known-token-revocation-execution-and-bounded-maintenance--2026-10-11).

Back-channel processing must invalidate the correct current local sessions; failed processing is not a successful receipt. Replay accepts identical validated tokens idempotently and rejects conflicting content. Define receipt/replay retention and recovery separately from browser-session loss; reliable revocation tasks cannot disappear simply because the process restarted. Later cross-restart login preservation needs complete persisted session/token/index adapters and its own acceptance.

AT freshness, absolute browser lifetime and service-access observation are independent clocks. Restart cannot extend any expired value. Current-application logout invalidates its local session first and persists best-effort token-revocation retries; it does not silently revoke all Minecraft sessions. Global/security logout must have an explicitly validated SSO signal and D3 gateway execution contract. Dependency unavailability alone never kicks existing gameplay.

## 5. One-minute service-access observation

[W06-C](w06-authorization-catalog-contract.md) now shares release capability/source definitions with actual platform checks and current self/ordinary-admin known-target explanations under exact SSO/login/platform/profile/resource proofs.470 local tests/zero skips,401PG+6Linux;frontend55+54. It supplies a path-specific CANDIDATE, not reusable ALLOW or completed command validation. Resource evaluation is VISITOR only, with planned/absent domains unavailable; full domain member-owner-role-service policies/cache/live identity/game remain owning gates. Earlier shared-evaluation-pending statements retain their historical boundary.

[W06-B](w06-sso-reconciliation-contract.md) supplies the local V20 periodic execution omitted by the historical slices below: deduplicated current-browser/known-principal tasks, reserved active/inactive/foreground query quotas, leases/restart/retry and durable429 cooldown. User confirmed first100 active/1000 known and24h inactive discovery; current449 tests/zero skips,384PG+6Linux, local HTTP/PG first active round16,720ms. Query application still uses the exact W06-A fence; task status is not authority or completed deletion. Registered game sources/physical60s execution and live SSO throughput remain pending. Shared evaluation, full lifecycle and host restore remain separate.

[W06-A](w06-sso-security-fence-contract.md) extends the historical D1-A primitive with V18 atomic subject/issuer login-client-password-recovery invalidation, V19 freshness/watermark separation and server-owned authorization initiation checkpoints. Trusted fresh denial ends every matching browser custody; epoch block/reconciliation cannot revive old logins or pending initial callbacks. Expired responses retain ordering evidence without applying new security effects. A new signed callback may query restored eligibility outside custody locks, while its original checkpoint still rejects old flows. Independent finite physical-container cleanup cannot delay token revocation. Current421 tests/zero skips,364PG+6Linux; live SSO/TLS, active/inactive query budgets, host coordinated restore, complete deletion/suppression and game execution remain pending. The slice-time statements below are historical where they describe session invalidation as unimplemented.

### D1-A implemented consumer boundary (2026-10-08)

The LASLOG query/observation primitive is implemented in `identity.access`, behind default-disabled `laslog.sso-access`. V3 extends V2 with an epoch namespace, durable issuer barrier/random local generation, retired epochs and minimal confirmed-deletion evidence. No OIDC/profile/member/role/gateway tables or permit rules are added. The backend build passes 47 tests with zero failures/errors/skips: 8 loopback HTTP, 25 real PostgreSQL D1-A, 2 foundation database and 12 MVC/security/version tests. This includes real V2-to-V3 upgrade, transaction rollback and HTTP-to-PostgreSQL epoch reconciliation. Actual dedicated-client SSO-04/restore acceptance remains separate.

The query client validates exact issuer/subject/field/type/reason shapes, uses finite full-body deadlines and a 16 KiB limit, refuses credential redirects and accepts plain HTTP only on loopback. Observations start their 60-second lifetime at query start. Microsecond-normalized timestamps, row-locked versions and a durable conflict marker prevent lower or contradictory responses from extending authority; terminal deletion cannot be followed by ALLOW. Query coalescing is process-local. Clock divergence over one second invalidates local proof; restart re-queries while preserving the durable version high-watermark. Returned ACCOUNT_DELETED/PRINCIPAL_NOT_FOUND records do not yet execute domain cleanup, session invalidation or game disconnection.

Version ordering is restricted to `(issuer, subject, stateEpoch)`; epoch strings and changedAt never order restoration. Every query captures a durable local generation before HTTP. A non-retired unexpected epoch blocks the entire issuer and rotates that generation, invalidating old qualification and in-flight acceptance. Ordinary refresh cannot reopen the issuer. Internal `reconcileEpoch(subject, expectedLocalGeneration, expectedEpoch)` requires a post-block generation, independently verified recovery epoch and a fresh new authenticated query. One transaction retires the old epoch, rotates the local generation, clears all previous issuer observations and records the first new result; restored versions may be lower. Delayed old-generation/retired-epoch responses cannot overwrite or re-block the reconciled generation. Concurrent reconciliation has one winner; error/mismatch/expiry leaves the barrier closed.

Freshness is rechecked after acquiring the database barrier lock and before returning from the transaction; lock waits cannot turn an expired result into an epoch transition. Reconciliation that contradicts confirmed permanent deletion is rejected before switching. Real PostgreSQL lock-wait/rollback tests cover both boundaries.

V3 discards unscoped V2 cache rows while preserving ACCOUNT_DELETED evidence in a minimal high-watermark keyed by issuer/subject. Epoch changes never remove it; PRINCIPAL_NOT_FOUND creates none. This is not the domain deletion-time/audit tombstone or a disaster-recovery-independent suppression ledger. The recovery primitive has no HTTP/host endpoint and is not automatically called per response. D1-B/C must invalidate local sessions, authorized clients, unfinished callbacks and recent-password evidence before restoring protected use; operator tooling, key/JWKS/SSO recovery, LASLOG restore suppression and real integration remain pending. Restoring SSO without rotating epoch is unsupported and not detectable from this contract.

The following propagation/lifecycle requirements still need active/inactive schedules and protected-use integration; consumer tests are not acceptance of live identity or the idle-game one-minute bound.

The response must match the configured issuer and requested verified subject. Unknown decision/reason shapes or invalid versions fail closed. Allow is usable only while fresh; version 0 is limited to explicit PRINCIPAL_NOT_FOUND denial. changedAt is metadata, not a new cache lifetime.

**Proposed timing:** start the at-most-one-minute validity interval when the authoritative query starts, not when a delayed response arrives. Use monotonic elapsed time in-process and a stored UTC deadline for restart; refuse cached observations after clock uncertainty or expiry. Coalesce requests per issuer/subject but do not allow an older response/event to overwrite a newer version. Same-version conflicting decisions are an integration failure. A delayed ALLOW cannot supersede a observed newer DENIED.

On no/expired observation, synchronously refresh for the protected request. Network, credentials or malformed responses yield 503 SSO_STATE_UNAVAILABLE; they do not become an allow and do not masquerade as a verified account denial. Once a valid denial is applied, local protected use stops and affected browser/game security sessions are invalidated according to domain rules.

Requests alone cannot enforce the one-minute propagation rule for idle Minecraft connections. Since durable SSO state notifications are deferred, initial gameplay integration must define and verify periodic authoritative queries for principals with active connections, with scheduling and query latency bounded to meet the unchanged one-minute denial requirement. A later event stream may reduce polling; do not claim the query endpoint or generic BFF freshness alone provides the guarantee. Before lifecycle handling is complete, also define query-based reconciliation for known inactive principals so permanent deletion is not discovered only on a future login. Cadence, batching, outage recovery and database cleanup acceptance remain open.

## 6. Onboarding schema/transaction proposal

W05-A–[H](w05-scoped-invitation-contract.md) locally implements V10–V17 basic/member entry, host/admin/access governance, safe inbox, own profile, individual scoped assignments and sealed invitation snapshots/atomic redemption,396/zero skips,340PG+6Linux/front52+50. Callback/current auth pins service epoch. Actual owners remain absent/unavailable; proposal below is not a delivered all-domain transaction. Member-attached server rules, issuer recovery/periodic lifecycle/game and real SSO/client/TLS remain open.

Logical records: immutable `(issuer,subject)` principal anchor; profile created only through explicit entry/bootstrap; platform-member relationship separate from roles; invitations with protected token digest, configuration version, expiration, capacity/target and terminal status; unique principal/link redemption; independently expiring visitor assignments; audit/outbox in the owning transaction.

Redeem sequence:

1. Authenticate the browser, validate CSRF and current SSO/LASLOG restrictions, inspect the exact invitation and target without revealing another account.
2. Lock invitation/capacity and the principal anchor consistently. Recheck expiry, target, terminal state and relationship; the same principal cannot consume one link twice.
3. Create a missing profile and required relationship or add the allowed visitor assignments; a member invitation requires explicit acceptance. Existing member results do not consume a member invitation.
4. For any attached server entitlement, require current rule acceptance and the reviewed D2 prerequisites; do not invent server grants to bypass that design.
5. Commit capacity/redemption, relations/assignments, audit and notification work atomically. Failure consumes no place; repeats return the safe original result without extending access.

Proposed APIs: own `/api/v1/entry-state`, invitation inspect/redeem, and administrator issuance/revocation. Exact payloads, one-time secret delivery, targeting fields, schemas and keys are still to be frozen. Shared link does not create arbitrary roles. No pre-login GET, callback or Minecraft challenge substitutes for an invitation.

## 7. Password reauthentication and bootstrap — factor policy decided

The user explicitly decided that V1 does not require MFA; [ADR-0023](adr/0023-use-password-reauthentication-without-mfa-in-v1.md) replaces the earlier second-factor requirements. Bootstrap, recovery and existing high-risk step-up actions use recent SSO password authentication, with current business authority, explicit confirmation, reasons and audit where required. Host confirmation and restricted recovery authority remain unchanged.

Confirmed product rule: recent password authentication may be reused across high-risk operations within **15 minutes**, but independent browser or login sessions of the same principal cannot share the window. Session A's evidence does not satisfy session B's operation, and an actor-level cache keyed only by issuer/subject is insufficient.

D1 must implement evidence verification for LASLOG's own issuer/subject/current session, exact expiry, invalidation, return correlation and replay handling. SSO's internal fifteen-minute gate is not automatically relying-party evidence. Token issue/refresh time, BFF session creation, `amr=[pwd]`, an existing SSO Cookie or a confirmation dialog alone never establish or restart the window.

### 7.1 Verified SSO-side prerequisite

The current SSO worktree and Docker-backed tests establish:

- The authorization request is validated before password interaction. `prompt=login` or `max_age=0` forces password verification; positive `max_age` checks the actual password time. Invalid/duplicate ages are rejected; `prompt=none` returns `login_required` rather than opening a page when evidence is insufficient.
- `/oauth2/reauthenticate` collects only the current SSO account's password at SSO, with CSRF, same-origin and shared user/IP reauthentication limits. Wrong passwords leave evidence unchanged; success rotates HTTP Session ID while retaining stable SSO `sid`.
- A five-minute challenge is bound to the browser, subject/sid and original authorization parameters, including state/nonce/PKCE. Each SSO browser has one pending challenge; a different request replaces it. Spring Session JDBC stores correlation and PostgreSQL V14 atomically completes/consumes challenges. JDBC reload and competing-copy consumption are tested; no deployed multi-instance or live-browser claim is made.
- Password time is persisted as an initial Authorization snapshot and returned as signed ID Token `auth_time`. Refresh retains that time; later password checks do not upgrade old token families. Missing/future session evidence cannot satisfy `max_age`, and an old authorization without evidence does not receive an invented timestamp.

The original prerequisite report had 126 server tests; it is historical. The fixed `.20261007.1` delivery records 505 server + 193 starter + 37 sample BFF = 735 tests, zero failures/errors/skips with required PostgreSQL. LASLOG inspected this return read-only and did not rerun SSO. These verify the SSO prerequisite, not a running LASLOG OIDC flow; current provenance and consumer evidence are in the handoff/backend README.

### 7.2 LASLOG relying-party flow — W04-B local implementation verified

[B](w04-password-evidence-contract.md) V9/login-generation/publicSDK-forced-pwd/publicSpring-conversion/originalClient/exact900s-clock-end-restart/frontend-resubmit: **243/zero skips211PG**, frontend27unit+17browser. Local evidence not realSSO/TLS/authority; W05 host-bootstrap/eligibility still owning work.

Create a dedicated server-side reauthentication transaction for the **initiating local BFF session**, with fresh state/nonce/PKCE, expected issuer/subject/sid and an allowlisted return route. Request `prompt=login` plus `max_age=0`; accept only the verified, one-time correlated callback for that session and reject account/session mismatch. A shared SSO Cookie or ordinary login/refresh must not silently populate another independent LASLOG session's step-up window.

W04-B stores validated auth_time only for the initiating login and enforces auth_time≤now<auth_time+900seconds, no issue/refresh/latency/skew extension, transactional end/sid/startup deletion, mismatch/old callback refusal, clock latch and atomic single consumption with realPG tests. Actual edge/SSO and owning-command integration remain pending.

Password stays at SSO, no host/gateway/LASLOG password/delegated credential. W04-B returns for explicit resubmission/current permission/resource recheck. W05 bootstrap still host-confirmed single-use, never default/allowlist/manual role/shared admin/fixture. Local freshness exists, real/W05 pending; no MFA requirement.

## 8. Implementation slices and acceptance

The [consolidated delivery schedule](v1-design-delivery-plan.md) places SSO-01 through SSO-06 into D1-A/B/C/D after overlap review. The handoff owns external request contracts, this document owns LASLOG behavior, and the schedule owns task status/dependencies. These are views of the same work, not three implementation backlogs. SSO-03's server prerequisite is reused; shared client hooks come from SSO-01/02.

1. Starter delivery verified in D0; request public security-chain/persistence extension contracts through the separate SSO session (SSO-01/02/06). LASLOG implements its own adapters after reviewing the returned contract, preserving sample behavior without editing the SSO library here.
2. Start the LASLOG service-access query/observation and monotonic version module with local HTTP fixtures and real PostgreSQL restart/race tests while SSO delivery is pending. Keep denied/unavailable distinct. This can be implemented before OIDC wiring, but fixture results neither authenticate a real principal nor close live SSO contract acceptance.
3. Specify and implement LASLOG-owned session isolation/security work. After SSO-01/02/06 supported delivery, connect public adapters. Finalize public origin/proxy routes and SSO-05 registration; use SSO-03 evidence and SSO-04 acceptance for protected opt-in OIDC. Verify state/nonce/PKCE, subject mapping, secure-cookie/path proxying, safe return, runtime isolation, current/global logout, restart-ending login and old-callback rejection. Unconfigured deployments retain the probe-only boundary.
4. Implement and verify the password-reauthentication/bootstrap contract selected by ADR-0023, finalize onboarding payloads/schema, then implement invitations/profile/relations. Database races cover final-capacity, same-principal replay, expiration, wrong target and denial rollback; no MFA extension is required.
5. Enable human protected operations only when the corresponding identity, eligibility, invitation and authority gates work together; gateway gameplay remains D3.

D1 is not complete because a starter JAR resolves or a mocked authenticated test passes. No MFA, fifteen-minute isolated reuse and restart-ending local login are confirmed choices. Remaining work: local password evidence, session/token ownership, restart invalidation and durable security-work adapters, query/lifecycle/security revocation integration, onboarding wire/schema and active-principal propagation proof. Independent lifecycle events and optional cross-restart login preservation are later work.
