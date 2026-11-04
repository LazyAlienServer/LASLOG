# LASLOG V1 Complete Technical Implementation

Latest implementation: [W07-P](w07-business-text-retention-contract.md)/ADR-0032, **V36/w07-p1/46;837 JVM/SDK/BFF/host zero failures/errors/skips;153unit+148browser**. Fixed owning text catalogue/private field-erasure context preserves facts/root guards; final-clock projections/current strong tags and BUSINESS platform-gate transactions extend root→retention startup without marker inversion. Full/module-POM/static/V36 isolation and actual old-dump reconciliation pass. Content/investigation-paging/production/live and complete W07/M2 remain open; earlier snapshots below historical.

- Date: 2026-10-08
- Status: implementation proposal derived from accepted designs. Plain MyBatis is accepted and its baseline integrated under ADR-0025 (2026-10-09); other proposed technology choices, logical tables, APIs and operating parameters remain recommendations until their owning gates are resolved.
- Chinese: [完整技术实现方案](zh-CN/v1-technical-implementation.md)
- Execution: [Final implementation plan](v1-final-implementation-plan.md)
- Sources: [scope](v1-scope.md), [permission matrix](permission-matrix.md), owning domain documents and ADRs; SSO: [D1](d1-identity-onboarding-contract.md) and [handoff](sso-integration-handoff.md).

## 1. Architecture and delivery boundary

Current [W07-O](w07-retention-audit-export-contract.md)/ADR-0031 delivers V35 / `w07-o1` /46 definitions, fixed90-day inbox/history policy with safety pins, controlled shared expiry versus old-generation marker-lane cleanup, progress/startup reconciliation and explicit ordinary audit CSV/recent password/required immutable generation evidence. **822 JVM/SDK/BFF/host zero failures/errors/skips;145unit+145browser**, full/module-POM/separate BFF/static/V35 isolation and actual old-business expiry reconciliation pass. Export is a bounded snapshot, not manually extended retention or restricted investigation; other owner retention/content/production recovery/game/live acceptance and full W07/M2 remain open. N and earlier snapshots below are historical.

Current [W07-N](w07-server-deletion-contract.md)/ADR-0030 delivers V34 / `w07-n1` /45 definitions: same PostgreSQL service/separate independently restored ledger database, least-privileged constrained append, governed irreversible claim/no locks across ledger I/O/root-local immutable descendant purge/minimal tombstones, mandatory onboarding replay and explicit versioned governance/history. **798 JVM/SDK/BFF/host zero failures/errors/skips;141unit+141browser**, module-POM/separate BFF/static/V34 isolation and actual old pg_dump recovery pass. [Operations](server-deletion-operations.md) retains production latest-ledger/whole-instance/retention/current-SSO release gates. General retention/content/game/live acceptance and full W07/M2 remain open; M and earlier snapshots are historical.

Current [W07-M support reminders/preferences](w07-whitelist-reminders-contract.md)/ADR-0029 supplies V33 / `w07-m1` /42 definitions: actual-source queue/monotonic bounded rotation, current union30/7/1-day stages/global ordinary mute/closest-stage catch-up, receipt-SYSTEM90d audit-intent-inbox atomic/final current checks, stable own preference ETag/CAS and historical notification metadata/UI. **778 JVM/SDK/BFF/host zero failures/errors/skips;137unit+136browser**, module/POM/separate BFF/static/V33 isolation pass. Retention/paging/deletion suppression/recovery/content/game/live acceptance and full W07/M2 remain separate. L and earlier snapshots below are historical.

W07-L is current: [member-invitation independent sources](w07-member-invitation-entitlements-contract.md), V32 / `w07-l1` /41 definitions. Sealed administrator offers/current password+versions/reason-confirm, verified purpose-bound rule views and exact recipient consents compose atomic membership/all source grants/capacity/required effects; per-source attribution, old visitor source preservation, ban/pending/archive/deadline/stale consent gates and historical nonrevival are verified.753 JVM/SDK/BFF/host zero failures/errors/skips,133unit+132browser and module/POM/static/V32 isolation pass. Deletion/suppression/retention/reminders/content/registeredgame/liveSSO-host and full W07/M2 remain separate; K and earlier boundaries below are historical.

Current [W07-K](w07-multiple-entitlements-contract.md)/ADR-0028 supplies V31 / `w07-k1` /41 definitions: independent sources/current support union and fallback, atomic rebuildable temporal factors plus original state/version/membership/visitor/deadline checks; existing operation-specific gates and external restrictions remain.735 JVM/SDK/BFF/host zero failures/errors/skips,129unit+128browser and module/POM/static/artifact checks pass. Member-invitation attached sources/current-rule consent remain next (signing original-login recent password confirmed); no game ACK/full W07 completion is implied. J and earlier boundaries are historical.

W07-J is current: [archive/restoration](w07-server-archive-contract.md), V30 / `w07-j1` /41 definitions, platform-only/original-login password/reason-confirm/server CAS, atomic pending closure/no new cooldown/required effects, independent record+expiry preservation, restorePAUSED/nonrevival and continued archived moderation.720 JVM/SDK/BFF/host zero failures/errors/skips plus125unit+125browser/module-POM/static/artifact isolation pass. Physical game ACK, permanent deletion/independent suppression/retention, member-invitation entitlements/reminders/content and live SSO-host remain separate; full W07/M2 is open. I and earlier boundary paragraphs below are historical.

Latest [W07-I](w07-visitor-qualification-contract.md) supersedes the H visitor-owner boundary below: unconditional actual SERVER owner/qualification-only availability, V29 immutable visitor origins and local last-support entitlement/application effects; current command and final deadline checks, promotion nonconversion, MEMBER-only entitlement demotion cleanup and pre-manual-ending support reconciliation.698 zero failures/errors/skips plus120unit+120browser and module/POM/artifact checks pass. `server.content.read` remains unavailable; local effects are not physical game ACK. Server lifecycle/member-invitation entitlements/reminders/retention/content and registered game/live SSO-host remain owning work; full W07/M2 stays open.

Latest [W07-H](w07-ban-appeal-contract.md) adds V28 independent server bans/own appeals/current expiry-MOOT/24h receipts, exact pending initial-renewal SYSTEM rejection/null human reviewer/causing ban, and authoritative application/approval/direct-grant/extension barriers. Create no extra password, lift/ACCEPT original-login recent password; no self-conflict bypass, imposing actor may review another holder. Independent entitlements/history survive bans and member demotion. Catalog `w07-h1`39 definitions;673 zero failures/errors/skips and frontend116unit+116browser/immutable/lint-type-static/module-POM SDK-BFF/separate BFF/artifact isolation pass. Local state is not physical game ALLOW/disconnect ACK. Complete visitor qualification/server lifecycle/reminders-retention/registered game/live SSO-host follow; preserve V1–V28, ordinary probes/BFF-onboarding defaultoff.

Use **one LASLOG modular monolith, one Nuxt/Vue/TypeScript static SPA under ADR-0026, and the independent LASVCPlugin**. SSO remains separate; Spring BFF/business authorization/gateway/jobs belong to LASLOG. Initial deployment is single-instance/PostgreSQL/bounded attachments, no legacy migration. W03 frontend and W04 local CSRF/OIDC/password runtime are verified; dedicated real client/origin/HTTPS acceptance remains pending. Business/backend code does not assume Windows or Linux; only host infrastructure adapters differ.

Complete V1 includes identity/sessions, invitation entry, profiles, platform governance, servers/whitelist/bans, Minecraft links/admission, projects, works, announcements, polls, in-app notifications, audit, retention/deletion and recovery. The first SSO-to-game vertical slice is an intermediate milestone, not the complete release.

### 1.1 Accepted invariants

1. Human identity is verified `(issuer, sub)`, never login name or Minecraft UUID. SSO owns credentials/authentication/account lifecycle; LASLOG owns business relationships and authority.
2. Login does not create profiles, visitors/members, administrators, invitation redemptions or game bindings. Ordinary initial entry uses invitations; the first administrator uses the accepted host bootstrap.
3. No V1 MFA. Existing high-risk gates require recent SSO password evidence, reusable for fifteen minutes only in the initiating browser/local login session. The user explicitly resubmits afterward.
4. Initial backend restart ends local browser login, authorized-client associations, unfinished callbacks and password evidence. Durable revocation/replay/audit/account observations survive independently.
5. LASLOG reductions become effective before success; grants may become usable within one minute. SSO denial enforcement is bounded to one minute; independent lifecycle events are deferred.
6. Dependency outages refuse new protected use/transfers without disconnecting established gameplay solely for the outage. Confirmed denials and explicit termination commands still require execution.
7. Premium/offline identities remain separate. Original UUID-first comparison selects routing, not identity. Offline UUID uses the exact name; compatibility name keys use `Locale.ROOT` lowercase.
8. One public Velocity entry. Configured Paper provides waiting; absent configuration selects Limbo. Every new offline connection needs current-owner browser confirmation; backend changes within the same connection preserve that session but reauthorize each target.
9. Unlink/permanent principal deletion releases offline identities without clearing UUID-keyed game saves. A later owner may receive that character data without inheriting prior LASLOG authority, entitlement or account ban. No automatic merging, migration or erasure.
10. V1 excludes mailboxes/SMTP, draw-and-guess, 2–10 GB distribution and project/game-server association. In-app notifications are required; unsupported email is `CHANNEL_UNAVAILABLE`.

### 1.2 Actual implementation baseline

W02 security custody/refresh/back-channel/known-token work, W03 frontend, W04 opt-in runtime/password and W05-A–B local entry/recovery are implemented. The ordinary artifact excludes the SDK; the explicit `-bff` artifact packages reviewed runtime/adapters. Session/refresh-history retention, operational tooling and real registration/SSO/TLS acceptance remain follow-ups. Earlier W02-only counts below are historical, not current totals.

| Component | Current evidence | Remaining work |
| --- | --- | --- |
| Backend | Java21/Boot4.1.1/Gradle9.6.1/MyBatis/JDBC/Flyway/PG18.4, V1–V24 | Append owning domain modules/migrations |
| Persistence | ADR-0025 plain starter 4.1.0, explicit cache/type configuration; six real-PG fixture cases | Domain schemas/mappers, authorized projections and workload acceptance |
| Security | Public liveness/readiness only; other routes denied | Enable only completed endpoint classes, never blanket `/api/**` |
| Common API | JSON/errors/request-ID/page parameters/ETag/business UUIDv7; invitation-specific idempotency | General signed cursor/operation receipts/domain contracts |
| SDK | Fixed `.20261007.1`, reviewed hashes/module/POM/version graph; in explicit BFF only | Dedicated LASLOG registration/live integration |
| D1-A | Seven-field query, V1–V3 and durable epoch barrier; historical 47-test backend build before MyBatis | Session/lifecycle/host recovery and active/inactive scheduling |
| W02–W07-D | V4–V24 security/platform/invitations/query/catalog/server configuration/applications/scoped review/independent member expiry/cleanup | Direct grant/correction/ending/renewal/bans/visitors/game/lifecycle/history;RTdeferred |
| Frontend | Nuxt session/platform/invitations/catalog/server management/rules/applications/scoped review/own entitlement history,84unit+84browser/HTTP | Remaining domain pages/real external acceptance |
| Plugin | Java/Kotlin25/Velocity4.1.0; 17 HTTP/event tests | Legacy boolean listener active; JSON client not wired to real registration/authentication |

SSO's 735-test return is separate engineering evidence, not LASLOG acceptance. Counts are this snapshot, updated from actual subsequent reports.

## 2. Topology and modules

```mermaid
flowchart LR
    U[Browser] --> P[Public TLS reverse proxy]
    P --> F[New Vue / TypeScript frontend]
    P --> B[LASLOG BFF / domain APIs]
    U --> S[Independent LAS SSO]
    B -->|OIDC / service-access| S
    S -->|Signed Back-channel Logout| B
    B --> D[(Separate LASLOG PostgreSQL)]
    B --> A[Controlled attachment storage]
    B --> L[Independent suppression ledger / protected host log]
    M[Minecraft client] --> V[Velocity + LASVCPlugin]
    V -->|Dedicated service auth / registered connection ID| B
    V --> W[Configured Paper waiting or virtual Limbo]
    V --> G[Proxy-protected gameplay backends]
```

Keep backend at `back-end/laslog-server` and the active Nuxt app at `front-end/`; backup remains reference. Preserve `/api/v1`, `/api/auth`, `/oauth2`, `/login/oauth2` through same-origin routing. Exact `/logged-out` belongs to BFF state validation; `/signed-out` is SPA. Route exact back-channel protocol handler, optionally restrict source networks, and always verify its signed token.

Development backend/DB are loopback8090/54330; frontend3000 remains an origin candidate to freeze. SSO9000/54329 and reference BFF8088 are independent. Production recommendation is TLS proxy to loopback app, independent DB/blob/log volumes; host/domain/capacity/forwarded-header trust freeze in D6. Backends prohibit player direct access and use authenticated forwarding supported by the selected stack.

Retain one Gradle application, grouped by domain. Use `api/application/domain/infrastructure` where useful without empty layers. Modules coordinate through application services rather than editing each other's tables; cross-domain business changes share the same database transaction.

| Module | Responsibilities |
| --- | --- |
| `api/common` | Errors/request-ID/time/IDs/cursors/versions/idempotency |
| `identity` | OIDC/sessions/authorized clients/password evidence/SSO observations and lifecycle |
| `authorization` | Release-controlled capability catalog, grant union, restrictions, revisions/barriers/explanations |
| `onboarding/platform` | Profiles/invitations/visitor-member/admin relationships/suspension/host recovery |
| `server` | Servers/rules/admins/applications/entitlements/cooldowns/bans/appeals |
| `minecraft/gateway` | Links/routing/retry/attempts/connections/challenges/passes/admission/execution |
| `project` | Membership invitations/owner consensus/delegated roles/visibility/archive/suspension |
| `work` | Personal/project works/immutable revisions/consented attribution/deletion |
| `announcement` | Scoped publication/revisions/pins/acknowledgements/withdrawal |
| `poll` | Frozen published contract/ballots/results/protected associations/retention |
| `content/attachment` | Restricted Markdown/media validation/private blobs/references |
| `notification/audit` | Durable in-app delivery/append-only evidence/restricted investigations |
| `operations` | Job leases/retention/deletion roots/maintenance/backup and recovery tooling |

Use Spring MVC/Security, plain MyBatis, explicit transactions, PostgreSQL locks/constraints and JUnit/MockMvc/Testcontainers; JdbcClient remains available for focused infrastructure. ADR-0026 selects Nuxt static SPA. Its current session plugin holds display state only; Pinia can be introduced when a concrete presentation need arrives. Pin compatible dependencies and locks rather than copying archived authentication/proxy configuration. The initial implementation introduces no Redis, Kafka, microservices or general workflow engine.

The user selected plain MyBatis on2026-10-09 under [ADR-0025](adr/0025-use-plain-mybatis-for-domain-persistence.md). The starter4.1.0/core3.5.19/Spring4.1.0 runtime integration is now catalog/lock-pinned. [Persistence contract](persistence-contract.md) governs explicit SQL, ResultMaps, UUID/UTC time handlers, scope projections and shared Spring transactions. Existing D1-A JdbcClient remains; MyBatis-Plus and jOOQ are not production dependencies. Earlier research rankings are historical selection evidence, not the current default.

Complete V1 already needs composable visibility predicates, reusable database conversions and multiple audience-specific projections. MyBatis supplies the selected mapper/SQL workflow without a schema-codegen pipeline. Mapper Java types do not constitute compile-time checking of XML SQL; AI assistance does not eliminate SQL or permission errors. Explicit authorization, actual PostgreSQL tests and query-plan review remain required.

The [isolated comparison](research/persistence-candidate-validation-2026-10-09.md) passes 33 tests/zero skipped. Initial backend MyBatis wiring adds six PostgreSQL configuration/mapping/RETURNING/rollback/lock/version cases, yielding the historical 53-test build before production mappers. W02-A then adds V4 custody and 18 cases (historical 71-test build); W02-B adds V5–V6 refresh storage and 17 cases. Current backend88/zero skips and SDK verification pass. Business controllers and live OIDC/game acceptance remain pending.

## 3. Data, API and transaction foundations

### 3.1 Persistence

Keep isolated `laslog` and applied V1–V20 unchanged. Append next version, logical groups reserve none. Security IDs retain random semantics; businessIDs UUIDv7. Verified issuer/subject unique, deletedIDs never reused.

Use bigint revisions serialized as decimal strings, UTC timestamptz/microsecond precision, explicit CHECK constraints and partial unique indexes for active records. `now >= expiresAt` is expired independent of job timing. Immutable terminal states/revisions use bounded write entry points and appropriate constraints/triggers.

Design a documented lock graph before each cross-domain migration. General direction: operation reservation, platform/principal anchors, resource/relationship locks in type/ID order, connections/credentials, audit/outbox. Incorporate existing issuer-barrier ordering explicitly rather than mechanically applying that list. No transaction waits for SSO/gateway HTTP or uploads; obtain bounded evidence first, then check its generation/freshness inside the transaction, including after lock waits.

### 3.2 Wire contracts

Freeze domain OpenAPI/JSON Schema against [common API](common-api-contract.md): `/api/v1`, camelCase, explicit nulls, strict mutation fields, UTF-8 and server request-ID. Strong-ETag details omit varying body requestId. OIDC/starter protocol responses and file streams are explicit exceptions.

Recommend keyset pagination default20/max100, signed context-bound cursor containing filter/sort/position/format-generation/expiry. Every page reauthorizes; counts disclose no inaccessible resource. Cursor is not authentication. Limits/deadlines remain common-contract decisions.

Recommend `operation_receipts(actorType, actorId, operation, keyDigest, requestDigest, state, lease, resultRef, retainUntil)`: different semantics conflict; identical concurrent operations commit once; reauthorize before replay. Suggested ordinary replay horizon24h must be frozen per endpoint; domain uniqueness lasts independently. No plaintext token/challenge/pass/confirmation URL in generic replay bodies. Secrets are first-delivery only; loss requires explicit replacement. Do not automatically replay high-risk commands.

### 3.3 Jobs and audit

Commit facts, successful audit and outbox in the owning transaction. Claim outbox/domain/revocation work with `FOR UPDATE SKIP LOCKED`, short leases, attempt count and next-run time; commit claim before external execution, then CAS the receipt using lease/version. Delivery is at-least-once with receiver deduplication, not network exactly-once.

Record denied/failed protected actions through a separate audit transaction after domain rollback. Freeze concurrency/backoff/backlog/dead-letter alerts and distinguish credential expiry from evidence retention. A queued task is not delivery success. Notification failure never rolls back a valid domain action/reduction.

## 4. Identity, sessions, recent password and entry

### 4.1 D1-B storage and public SDK adapters

Implemented [W02-A–F](w02-security-state-contract.md) covers stable login/generation/encrypted custody/refresh CAS/late results/durable back-channel/replay/known-token worker; [W04](w04-bff-runtime-contract.md) composes the opt-in runtime and scheduler. Generic history retention/operational tooling and actual SSO/browser acceptance remain follow-ups. Accepted lost-result remote residue/historical RT compensation deferral is unchanged.

Recommend ephemeral HttpSession/SecurityContext with persistent, process-generation-invalidated security indexes/token records. Login does not survive restart; crash recovery still retains revocation materials.

| Logical record | Invariant |
| --- | --- |
| `local_login_sessions` | Random loginId/processGeneration/issuer-sub-sid/state/idle and absolute deadlines; HTTP Session ID rotation keeps loginId |
| `authorized_clients` | Unique loginId+registration; encrypted AT/RT/necessary ID Token, times/version/revocation state; never subject-owned sharing |
| `reauth_transactions` or equivalent HttpSession state | One-time state/nonce/PKCE, expected loginId/identity/sid, local return path and expiry; no restart restoration |
| `recent_password_evidence` | loginId-owned auth_time/correlated transaction/deadline/clock proof; may be ephemeral, never actor-wide |
| `logout_replay` | Unique issuer/jti/digest/lease/result/retainUntil; failure releases execution claim, retains digest |
| `token_revocation_jobs` | Encrypted token/registration reference/hint/digest/state/lease/retry, never plaintext client secret |

Use public SDK authorized-client/session/replay/process/revocation/error interfaces and success/lifecycle hooks once. Recommend AEAD token encryption (AES-GCM, unique nonce/keyId, AAD binding loginId/registration/type), with external host secret custody rather than storing the master key alongside ciphertext.

**Proposed logout crash-window closure:** repository removal atomically marks the durable session index unusable, copies its token into an encrypted revocation job and removes its active association. The SDK's later sink submission deduplicates by digest. If DB is unavailable, HttpSession still ends immediately, durable token material remains for recovery, all reads fail closed, and startup reconciliation invalidates/queues it instead of restoring login. Session expiration/destruction, back-channel and startup invalidation reuse this operation. Verify actual public-SDK callback order/ID rotation rather than copying hidden implementation.

During a database outage, local logout also installs an irreversible process-local invalidation latch. Reconnection reconciles those loginIds/orphan tokens before allowing their stored reads; a crash instead lets the next startup generation invalidate them. Do not defer all repair until a future restart or treat failed persistence as restored in-memory login.

V5–V6 implement internal single-flight refresh intent per loginId/registration, current-generation/revision CAS and encrypted late-result queuing after logout. Same-process recovery retains a received result when local persistence fails. The accepted crash baseline ends local login, durably retries known tokens and records uncertain remote-family cleanup; a lost successor may remain until existing expiry/other supported revocation. Verify SDK hooks and local failure handling. Historical RT compensation is deferred, not a runtime gate; repository CAS is not claimed to provide that stronger guarantee.

Back-channel first validates signature/issuer/audience/events/time via SDK; replay `process` reserves execution and performs idempotent invalidation. Mark SUCCESS only after durable target invalidation and committed acceptance of necessary revocation jobs, not completion of remote OP revocation. Crash retry replays against those facts. Never use accept-only as execution evidence. Retention covers SDK token acceptance age/skew and documented retry behavior, frozen in D1-B. Only exact POST back-channel is a narrow CSRF exception; browser writes keep CSRF/Origin validation.

### 4.2 D1-C login and fifteen-minute evidence

Register a real LASLOG confidential client with exact public origin/callback/logout/reachable back-channel and controlled local return targets, separate from8088. Use top-level Code+PKCE and public SDK/standard Spring issuer/signature/audience/nonce/state/time/request validation. `LasUserPrincipal.getName/getUsername` return UUID; display login name with `loginUsername()`.

Callback creates restricted identity session only: own entry-state/logout/invitation redemption are allowed without automatic onboarding. High-risk reauthentication gets a dedicated initiating-loginId transaction and trusted `prompt=login,max_age=0`; password stays at SSO. Consume a one-time callback matching issuer/sub/sid/loginId and signed `auth_time`, with exact `auth_time <= now < auth_time+900s`. Ordinary login/refresh/amr/cookie never fills or extends the gate. Return to the page for explicit command resubmission, current authority/version/reason/confirmation rechecks.

Startup invalidates prior generation/custody/password state, and W04 browser/unfinished-callback ownership refuses old login. W05 pins login service-access epoch and protects callbacks/requests. Issuer-wide coordinated recovery/invalidation and active/inactive scheduling remain W06; the query primitive alone does not complete them.

An unexpected runtime epoch immediately makes old qualification/login-authorized-client associations/unfinished callbacks/recent-password evidence unusable rather than postponing cleanup until reconciliation. Completing the barrier does not restore them. Browsers need new login; game execution follows the accepted security-revocation/outage rules.

### 4.3 Principal, invitations and platform governance

Proposed tables: principals (unique issuer/sub/terminal marker), profiles, platform memberships, visitor assignments, platform admins/restrictions, onboarding invitations/capability snapshots/redemptions and initialization state. A security principal anchor is not a profile or membership; only explicit redemption/bootstrap creates business entry. Separate editable LASLOG profile from SSO identity presentation, freezing fields/limits in D1-D.

Invitation secrets are high-entropy/digest-only. Default7d/max30d, finite capacity, targeting only known issuer/sub, configuration immutable after first redemption and invitation/principal unique. Lock invitation/principal, check account/suspension/target/deadline/capacity/server rules; commit profile/relationship/all grants/capacity/audit/outbox together. Existing members do not consume member invitations; repeat does not extend access; revoking a link does not revoke existing assignments.

Visitor capabilities use the release allowlist. Demotion atomically ends prohibited admin/project/member/owner authority, archives sole-owner projects, ends member entitlements/closes applications and records game enforcement work; preserve independent visitor assignments and bans/shared history. Ordinary governance cannot remove/demote the last usable platform administrator. SSO independent deletion is never vetoed; losing all usable administrators invokes constrained recovery.

### 4.4 Host bootstrap and recovery

Tools require root/Administrator or individually identified `laslog-recovery` members. A ten-minute one-time claim is completed with recent SSO password evidence and host confirmation of immutable identity; operator receives no password/cookie/token.

W05-B implements host claims/operations/immutable security audit: prepare DB event→protected native append/readback→DB receipt→explicit browser activation. Windows Event Log and Linux kernel append-only audit file are runtime adapters in one host artifact. Async enqueue is not dual evidence; retry correlates operationId. Target-host/real SSO acceptance remains separate.

Bootstrap requires never initialized/zero admins, creates necessary platform entry/first admin atomically and permanently closes. Later recovery lasts at most1h, limited to admin-state inspection, suspending an inaccessible admin, establishing exactly one formal admin, closing mode and reading its own audit; successful repair ends immediately without inherited business authority.

## 5. Authorization and lifecycle execution

`AuthorizationService.evaluate(actor, action, resourceRef, context)` resolves real owning scope and returns safe decision/reason, explainable candidate sources, dependent revisions and earliest expiry. Effective grants are a union; mandatory restrictions remain separate, with no role priority/negative permission.

Release catalog classifies BASELINE/MEMBERSHIP/SYSTEM_ROLE/SCOPED/VISITOR/SERVICE, delegation and owner-only actions; unknown/retired keys grant nothing. Role assignments reference definitions rather than copy permissions. Platform inheritance never bypasses account/suspension/lifecycle/game bans/visitor double gates/poll privacy. Project mutations on behalf of owners remain intervention.

### 5.1 Recommended revision barrier

- Durable authorization revisions cover affected principal/platform/server/project/link scopes; mutations update facts/revisions/audit/outbox together.
- Single-instance scope gates guard revision-aware read projections. A cached result is usable only when every dependency revision matches and deadlines remain valid; irreversible high-risk actions recheck authoritative facts inside the transaction.
- Reduction holds the write gate, commits, publishes revision/evicts caches, then reports success. Publication failure enters affected capability maintenance/rebuild instead of claiming enforcement complete. Startup initializes generation/projections before traffic. TTL/async outbox alone is insufficient.
- Fix gate/lock order for cross-domain operations. JVM barriers are not a multi-instance protocol; shared invalidation requires a later design.

### 5.2 SSO polling and terminal cleanup

Reuse D1-A query-start60s validity/epoch barrier, adding active-principal refresh, inactive checkpoints and lifecycle work. Valid denial creates local invalidation and gateway execution tasks; permanent cleanup requires ACCOUNT_DELETED, never not-found/dependency failure.

Permanent deletion terminalizes principal, removes personal profile/relationships/roles/links/entitlements/bans, deletes personal works as a root and retains only minimal deleted-user attribution on shared content. Sole-owner projects archive; loss of server admin falls to platform governance. Reversible frozen/deletion-pending states preserve relationships but end security sessions; cancellation never revives old sessions.

Budget **I(schedule)+Q(worst queue)+H(query)+E(application/gateway execution)<=60s**, with jitter margin and deduplicated browser/idle-game principals, finite concurrency/spread scheduling/backoff that never extends allow evidence. The SSO small-load observation near60queries/s is not promised capacity. Confirmed-denial disconnect tasks remain durable and tracked. Physical one-minute termination cannot be guaranteed when SSO/gateway execution is unreachable merely by TTL; D4 must state reachability assumptions/uncompleted enforcement/alerts rather than kicking all established users and violating outage policy. Freeze inactive scan batching/cadence/deletion-discovery target and recovery prioritization in the follow-up D1 budget.

These physical limits do not amend the accepted one-minute requirement. If a target deployment cannot meet it under the accepted outage policy, keep R09/R11 open until reachable enforcement/operational measures are proven or the user explicitly revises the contract. Pending retry is not acceptance of the bound.

## 6. Servers, whitelist, bans and sessions

Table groups: managed servers, immutable rule revisions/acceptances, server admins, applications, entitlements, cooldowns, bans/appeals and resource links.

| Flow | Implementation invariant |
| --- | --- |
| Application | At most one principal/server SUBMITTED; explicitly reconcile initial/renewal slots; UUID not required; OPEN needs effective rules; fixed statement form |
| Review | Lock application/eligibility/entitlement; first terminal commit wins; approval and entitlement atomic; rejection reason; explicit self-review |
| Direct grant | Existing submitted request must be reviewed; no fake application; visitor qualify is independently platform-granted |
| Renewal | 30d window; extend only current effective entitlement, approval after expiry creates a new record; ended records never reactivate |
| Ending | Surrender/admin/expiry/demotion/visitor support ending have distinct audit reasons, immediate reduction and termination work |
| Cooldown | Withdraw24h; reject/admin removal7d; other domain rules preserved; precise deadline, audited platform override |
| Ban | Independent restriction preserves entitlement; pending initial/renewal reject with cooldown; no server-admin self-ban management |
| Appeal | One pending/ban; accept and unban atomic; independent end/expiry makes MOOT; reject/withdraw7d |
| Archive | Platform-only; PAUSED/application CLOSED/termination, preserved history; restore never automatically OPEN |
| Deletion | Archived server, recent password/reason,30d/cancel/hold/system execution/root/minimal tombstone |

Reminders at renewal-window opening,7d and1d; end/extend cancels obsolete work. Evaluate effective expiry on access, not cron alone. Final transaction rechecks scope/rules/self-conflict/visitor/account gates.

## 7. Minecraft and LASVCPlugin

### 7.1 Connection pipeline and data

Async PreLogin attempt registration→LASLOG UUID_HINT/LEGACY_NAME/mode selection→Velocity official handshake→original/final profile/mode evidence→real LASLOG connection registration→binding/owner waiting or premium admission→every actual target admission→serialized local execution→arrival/failure/heartbeat/disconnect reconciliation.

Plugin-local gatewayConnectionId correlates the actual physical connection, never impersonates LASLOG-issued connectionId. Authentication resolves gateway/allowed target scope/connection owner; request body never supplies trusted human identity.

Use delivered attempts/connections/name routes/windows/links/challenges and current admission operation/decision tables;ADR-0035 removes independent offline-session/pass credential tables. Service credentials/scopes follow W09-A,commands/physical receipts remain proposed. Active `(mode,uuid)` owner is unique;relink gets a new ID. Five-minute challenges reserve no owner;binding checks current connection/credential/entry/account/evidence/branch without requiring whitelist.

Unproven translated UUID provenance is unsupported,not silently CLIENT/ABSENT. ADR-0035 uses the browser-confirmed connection directly for first and later target decisions,no pass issuance/consumption. Same physical connection needs no repeat browser confirmation;every target rechecks current authority.

Recommend dedicated high-entropy opaque service secret over HTTPS Authorization with public keyId, server-side HMAC/digest/state/scope/expiry and constant-time verification, documented rotation overlap/active revocation. Credential scope is one or explicitly registered target set; any gateway-wide routing capability needs synchronized matrix/draft review before acceptance. Body serverId is never scope authority. Optional deployment mTLS does not replace contract design. Freeze DTO/API version, safe sequences, idempotency/secret replacement/deadlines in D3.

**Recommended command transport:** bounded gateway-initiated long polling retrieves durable ordered invalidation/disconnect/state-recheck commands using its command cursor, followed by separate execution-receipt POSTs; freeze exact paths/timeouts in W09. Command/ACK binds commandId, gateway process generation, connectionId and authorization revision floor. Browser-confirmation notices only trigger a fresh state read, never carry reusable ALLOW. Apply duplicates idempotently; reconnect reconciles acknowledged cursor and connection snapshot, and stale receipts cannot affect new connections. Poll interruption retains work/refuses unknown new admission without kicking established sessions. Heartbeat/liveness lease expiry means unknown/reconciliation pending, not synthetic DISCONNECTED. Freeze queue bounds and non-droppable safety-command behavior in the D3 budget.

### 7.2 Routing and waiting

UUID_HINT uses profile comparison then real official authentication or exact-name offline UUID; contrary name routes never block it. Recommend isolated writes: UUID_HINT changes no name route/window; LEGACY_NAME first browser-confirmed owner establishes it transactionally. R06 must confirm that write policy.

LEGACY_NAME case variants share lowercased route/window, but preserve exact names/independent UUIDs. Present/absent/error remain distinct. Official failure can precede Player creation; DisconnectEvent alone is insufficient. Spike invalid-credentials/client-abort/official-outage/shutdown/late-success, reporting INCOMPLETE_UNKNOWN honestly; R02/R03 choose eligible opening signals and reopening budget for the accepted five-minute window.

Recommend LASVCPlugin as sole routing/admission coordinator and Velocity as official authenticator. Select any minimal pinned early-outcome adapter after spike, not an assumed LimboAuth fork. Paper/Limbo implement one WaitingEnvironment abstraction; configured-unreachable Paper errors rather than switching topology, absent configuration selects Limbo. Validate LimboAuth/Rememberme/redirect plugins in isolation before supported-inventory decisions; no hot-unload production auth providers.

### 7.3 Recommended transfer/revocation protocol

Short ALLOW TTL, another HTTP query or arrival after the fact cannot alone close cross-system reduction races. Freeze this receipt/version barrier only after D3 live proof:

1. Serialize transferSequence per connection; decision/optional commit reservation binds transfer/target/link/revision/deadline. Apply only current local sequence/exact selected target.
2. LASLOG reduction commits revision and refuses new admissions, then creates affected gateway/connection commandId+revision-floor barrier.
3. The same plugin connection executor installs that barrier, cancels unused old decisions/pending continuations and rejects old revisions. If native transfer already started, wait for its terminal outcome and necessary disconnect instead of claiming cancellation early.
4. ACK only after subsequent-request denial is installed and required physical termination is complete. Distinguish facts changed/barrier installed/connection ended; outbox enqueue or HTTP receipt is not ENFORCED.
5. Mutations may wait within a declared bound; otherwise return explicit202 operationId/ENFORCEMENT_PENDING, not complete success. Keep reduction effective/retry and display pending instead of reverting authority.
6. Unreachable gateways never produce synthetic ACK. Retain pending work/alerts and approved operational isolation. Lease expiry does not automatically disconnect existing gameplay; physical-immediacy claims require a reachable termination path. R11 is a release gate.

Denied/unavailable A-to-B transfer preserves a healthy independently authorized A; confirmed A revocation ends it. Every initial/command/portal/plugin/fallback target follows the same gate. An unintegrated late target rewrite is an unsupported plugin combination.

## 8. Projects and visibility

Tables: projects/memberships/targeted invitations/owners/owner proposals+approvals/role definitions+capabilities+assignments/restrictions/visitor admission and owner-set revision.

Creation requires active member/no creation restriction, creates first owner without redundant admin. Seven-day membership invitation establishes membership after acceptance, not role. Owner addition proposal binds candidate/current ownerSetVersion/unanimous approvals; changing the owner set invalidates stale approvals. Ordinary admins receive only delegated capabilities/admin-assignable roles, never self/peer/owner governance.

Platform intervention has explicit context/reason/applicable recent password/owner notification/audit; inherited read-only access is not intervention. MEMBER_VISIBLE/PROJECT_PRIVATE and visitor double gate are independent; reductions use immediate barrier. Archive is read-only, platform suspension overrides descendants without rewriting stored lifecycle. Thirty-day root deletion removes dependent works/announcements/polls/attachments/roles/grants, not independent users; losing sole owner archives for governance.

## 9. Content, attachments, works, announcements and polls

### 9.1 Shared storage/rendering

Restricted Markdown uses AST allowlist, rejects raw HTML/script/iframe/embed, validates URL schemes and escapes rendering; frontend HTML-off or regex alone is insufficient. Do not fetch links/preview pages server-side.

Attachments use random internal storage keys, extension/MIME/media parsing or UTF-8 text validation. Allow JPEG/PNG/WebP/GIF/PDF/text/Markdown; ten files/revision including work cover,20MB each/50MB total. Filename is presentation, never path. Reject SVG/HTML/archive/executable/audio/video/macro documents.

Stream into isolated staging, validate and persist before referencing READY blobs in a content transaction. DB/filesystem are not atomic: staging/ready/referenced states, idempotent finalization and orphan cleanup close failure gaps. Download reauthorizes owning resource/current lifecycle/audience with safe disposition/nosniff/private stream. No public blob directory or durable public download URL.

### 9.2 Works

Tables: works with single PERSONAL/PROJECT owner scope/lifecycle/visibility/everPublished, drafts, immutable revisions, attribution requests/active relations, file references and deletion requests. First/later publication, attachment or active-attribution change creates revision atomically. Readers see current only; unpublish hides immediately, archive details retain authorized current audience. Personal works have no collaborator role; project capability is current. Attribution requests30d/pending work-principal-type unique/accept before display; attribution grants no read/manage. Deleted identity gets minimal attribution without personal snapshots.

Never-published draft may delete directly; ever-published independent work deletion7d hides/freezes, cancellation restores prior state without revision, holds separate. Parent/principal root deletion adds no extra wait. Superseded revisions2y; delete blobs only when no other valid reference remains.

### 9.3 Announcements

Tables: scoped announcements/immutable revisions/pins/current-revision acknowledgements/history/withdrawal records. Manual publication; NORMAL/IMPORTANT/URGENT; published scope immutable. Archive can restore; WITHDRAWN terminal exposes explanation only. IMPORTANT/URGENT may require acknowledgement of current revision, changes reset requirement; notification/page-open is not acknowledgement.

Effective expiry archives independently of scheduler and removes pins. Lock scope/pin ordering to enforce maximum three published pins. Management does not authorize superseded/withdrawn body access; audit/investigation is separate. No independent deletion after publication, parent roots remove descendants; restricted historical/withdrawn content expires2y, leaving permitted minimal explanation.

### 9.4 Polls

Tables: poll/frozen contract/options/current-ballot slot/ballot versions/selections/separate protected voter association/final results/retention work. Ordinary queries/DTOs never join other protected associations. Removing associations preserves de-identified selections/aggregates.

OPEN freezes question/options/scope/audience/eligibility/selection/privacy/results/outcome/quorum, without scheduled publish or typo exception. Deadline effective closure cannot extend after expiry or reopen. Vote/replace/withdraw locks poll+principal slot, checks current eligibility/deadline and atomically replaces full selections; only current ballots count. Closure uses same serialization.

Read/vote separate; later eligibility loss does not remove accepted ballot. Protected own retained association is visible, others require step-up investigation. NAMED associations appear only after valid closure, not while LIVE/AFTER_VOTE aggregates are shown. SURVEY/DECISION separate; DECISION fixed approve/reject/optional abstain/single-choice/quorum-first. Defaultapprove>reject; higher ratios use exact integer cross-products and frozen comparison semantics; no approve/reject means FAILED. Outcome executes no domain command automatically.

Superseded/withdrawn versions expire90d after closure/cancel. Protected final associations irreversibly expire2y after valid closure. Cancelled ballots expire2y unless incident hold. Audit/notifications must not copy protected selections into ordinary records and evade privacy retention.

## 10. Notifications, audit, deletion and recovery

### 10.1 Delivery and privacy

In-app notifications/recipient deliveries uniquely identify event+recipient, state/seen/expiry/preferences; transactional outbox fanout deduplicates retries. Notification text must not disclose content no longer authorized; deep links reauthorize. Security/lifecycle cannot mute, ordinary reminders may. Unsupported email is CHANNEL_UNAVAILABLE, never later surprise replay.

Structured audit records actor/resource/scope/outcome/reason/before-after refs. Ordinary denials90d, management/required domain evidence2y; full IP<=30d, minimized source/access90d, necessary incident evidence2y. Redact tokens/full links/secrets from logs/traces/replay. Server/project audit has restricted fields; export/investigation separately requires recent password/reason/immutable access evidence. Never impersonate users.

### 10.2 Independent deletion suppression

V3 deletion high-watermark is not the full recovery-independent ledger. Recommend protected append-only independent storage/backup lifecycle recording rootType/id/deletedAt/scopeVersion/auditRef/executionId and integrity checks, writable only by governed host/internal processes.

Execution locks root/rechecks cancellation/hold/deadline, commits EXECUTING and blocks exposure, durably appends/verifies independent suppression, idempotently deletes rows/files preserving minimal tombstone/audit, then reports completion. Ledger failure leaves hidden pending execution, not a false completed deletion. Recovery replays independent roots despite older business snapshot. Never-published drafts follow their no-root domain rule. Cleanup may batch, but root suppression prevents exposure from the start.

### 10.3 Restore and operations

Isolated DB/blob/config/key restore→consistency verification→independent deletion roots→overdue lifecycle/retention→current SSO/epoch/key reconciliation→old local login/evidence invalidation→projection rebuild→readiness and representative cases→reopen affected traffic. SSO owners execute their epoch/signing-key procedure; LASLOG does not edit its database.

Freeze backup topology/frequency/RPO/RTO/encryption/key custody/retention in D6; DB/blob need a traceable consistency point. Recommend Actuator/Micrometer/Prometheus/Grafana and protected structured logs, no subject/name/token high-cardinality labels. Measure query age/timeouts/blocked epoch, outbox/revocation/replay, gateway lag/ACK/expiry, DB/blob capacity and retention/restore status.

Release a compatible backend/frontend/plugin set with API/permission/schema changes, migration sequence, partial-maintenance scope and irreversible rollback boundary. Auth-provider switching needs planned proxy restart; old JARs alone cannot safely restore already-used UUID/save semantics. Remain in maintenance/repair forward when necessary.

## 11. Frontend and endpoint families

Deliver pages with each domain/API/database slice. Cookies own browser sessions, no OAuth token/password localStorage; Pinia is not authority. Recommend typed client generated/validated from reviewed OpenAPI, same-origin CSRF fetch, no-store security views and CSP/referrer policy. Challenge/invitation secrets preferably enter URL fragment, are removed from history and POSTed for inspection; freeze SSO-round-trip custody in D1/D3 without third-party analytics/assets leaking them.

| Page group | Pages/API families (new names proposed) |
| --- | --- |
| Identity/entry | Login/logged-out/restricted entry-state/invite inspect-redemption/switch-account/password return; `/api/auth`, `/api/v1/entry-state`, invitations |
| Self-service | Profile/notifications/authorization explanations/browser+game sessions/links+unlink; `/api/v1/me/**`, minecraft |
| Platform | Invitations/grants/membership/admin/suspension/audit/investigation/claim confirmation; admin/platform |
| Servers | List/profile/rules/application-renewal/own relationship/ban-appeal/review/grant/resources/lifecycle |
| Game confirmation | Mode/exact name/purpose/conflict/expiry/disconnect/replacement/no-entitlement guidance, never GET confirmation |
| Projects | Members/invites/owner consensus/roles/visibility/admission/archive/suspension/deletion/intervention |
| Content | Personal/project works/Markdown/files/revisions/attribution, scoped announcements/polls/ack/ballot/results/privacy |
| Operations | Authorized maintenance/jobs/delivery failure/audit, without a generic remote host-recovery API |

Show pending/success/version conflict/unavailable/lost eligibility/expiry/enforcement pending distinctly. Service-authorized lists/counts; hidden buttons are UX only.401 re-login,403 recent password returns to explicit resubmission,409/412 reload/confirm, no automatic high-risk replay. Impact pages identify actual affected resources/connections, distinguishing revoked facts from pending gateway execution.

## 12. Decisions to freeze and verification

| Decision | Recommendation | Gate |
| --- | --- | --- |
| Frontend/origin | Nuxt4/Vue3/TS static SPA, preserved paths/exact versions and URI | Before frontend/D1-C |
| Session/replay/revocation/refresh failure | Protected durable state plus restart invalidation; handoff any public-interface gap | Before D1-B runtime |
| Active/inactive SSO budget | Deduplicated bounded queries, measured60s bound/failure semantics | Follow-up D1/before D3 |
| IDs/cursor/idempotency | UUIDv7/signed contextual cursor/suggested24h replay, per-endpoint review | Before first dependent slice |
| Service auth/scope | Dedicated opaque credential/digest/owned connections+target mapping | Before D3 |
| R01–R06 routes | Reset/change/request/conflict/live-session/write isolation/lifecycle | Before routing implementation |
| R02/R03 retry | Spike exact/unknown failure outcomes and reopening limits | Before compatibility retries |
| R07 times/leases/replacement/cache | Preserve accepted5min challenge/window, measure other parameters; illustrative5s is not policy | Before temporary-state implementation |
| R11 transfer/reduction | Revision floor/serialized execution/terminal ACK/pending operation | Before D3 wiring; D4 live closure |
| R13/R14 provider/collision | Dedicated plugin recommendation/minimal early hook/both waiting/single decision owner | After D3 spike |
| D6 deployment/backup/RPO/RTO | Single instance/protected DB+blob/independent ledger, restoration drill | Before release |

Verification layers: pure policy/time/state unit cases; MockMvc scope/CSRF/disclosure/DTO/protocol exceptions; actual PostgreSQL constraints/lock/race/idempotency/crash/upgrade/deadline cases with no skipped persistence acceptance; fixed real SSO/two-browser Code/PKCE/logout/refresh/reauth/restart/epoch; isolated real Velocity/Paper/Limbo/protocol clients including1.18.2/UUID provenance/early failures/rewrites/all transfers/unlink/one-minute denial/physical ACK; whole-domain page/API/privacy tests and isolated root/retention/blob/epoch/key restore exercises.

Complete means every included designed behavior has implementation, domain transaction/data, pages, authorization negatives, failure/recovery/audit/retention and traceable acceptance. Resolving a JAR, counting tests or obtaining fixture ALLOW is insufficient.
