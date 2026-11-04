# W07-A Managed server configuration and fixed administrator scopes

- Date:2026-10-14
- Status:local slice implemented and verified; full W07 remains in progress
- Inputs:whitelist-management/permission-matrix/platform cleanup, W06 catalog, ADR-0001/0003/0006/0023
- User-confirmed fields:name1–64 codepoints, optional summary500, versioned plain rules10000 and at most20 label64/HTTPS2048 resource links. Create/admin appointment-removal require initiating-login recent password; ordinary profile/rules/link editing does not additionally require it.

## Scope

Actual persisted managed-server anchors, management-only detail/list, profile edit, immutable published rules, replaceable ordinary links, explicit fixed Server Administrator assignment/revocation/expiry and platform-demotion cleanup. A server is created ACTIVE with PAUSED intake and no administrator/whitelist/credential/game seed. Name is presentation, not unique routing or identity. No application/intake-open/archive/delete/gateway/rule-acceptance endpoint in this slice; configuration does not provision Minecraft or authorize gameplay. Later archive/deletion must apply complete application/entitlement/game effects before success.

Read access here is management-only: current ordinary platform administrator sees all bounded100 servers; current eligible member with an effective Server Administrator assignment sees only matching server scopes. Other onboarded users get an empty managed list; missing/inaccessible detail is404. Ordinary member/visitor presentation/rule acceptance/content admission is owning W07 follow-up, not implied by management access. Server visitor owner remains unavailable until complete visitor qualification/content/entitlement hooks exist.

Fixed server role is not delegable, never grants platform/project administration. Only ordinary platform administrator may assign known current eligible member with optional absolute UTC expiry and reason/confirmation. No self/peer appointment by server admin; platform fallback means no per-server last-admin prerequisite. Ended/expired assignments are terminal; new assignment first reconciles due old rows and does not revive prior authority. Suspension overrides stored assignments; member demotion ends them atomically. No automatic role transfer from SSO lifecycle.

## Persistence, locks and evidence

Append V21 after unchanged V1–V20. Tables own server/profile revision, current-rule reference, immutable rule bodies/versions, ordered link rows, server-admin assignments/history and24h create idempotency receipts. Creation fingerprint binds normalized name/summary; replays reauthorize and return same reference without another server. UTC24h uses an absolute24-hour SQL interval, including non-UTC/DST sessions. This bounded first slice admits at most100 managed servers and100 assignment records per server; overflow fails unavailable rather than truncating cleanup or history. Defaults/seeds contain no legacy data/permission/proxy route.

SSO queries outside locks → exact actor/target evidence → BFF marker/sid/login/epoch → optional same-login password → platform gate → server/profile/assignment rows → immutable audit/outbox. All mutations use exclusive platform gate in this first single-instance slice. Every detail/update rechecks current scope and deadlines; high-risk target observations pin issuer/sub/profile/version. Strong ETag detail contains only resource facts (no varying requestId/per-user allow); all writes except create require If-Match. Stale versions reject; normalized identical profile/link/rules input is no-op. Role changes and cleanup advance server revision and platform authority revision; lower authority must apply before subsequent requests.

Create/ordinary management/role change record two-year safe platform audit and notification intents in the same transaction, without copying rule/profile/link text into audit. Required intent/history/expiry failure rolls back; PENDING is not delivered. Role expiration has SYSTEM/null actor subject, immutable reason EXPIRATION; administrative removal/MEMBERSHIP_REMOVAL remain distinct. Register `servers` cleanup participant in platform responsibility registry and supply its owning Bean even when HTTP is default-disabled; missing owner must fail, not produce empty impact. Current participant covers all delivered server-role effects; future W07 relationships extend it before enabling their operations. No transaction waits for SSO/gateway/OS I/O.

## API

- GET `/api/v1/servers`: own managed list with bounded100 items and server/resource revisions, no player/application/network records.
- POST `/api/v1/servers`: `{name,summary:null|string,confirmed:true}` + Idempotency-Key; ordinary admin/recent password.
- GET `/api/v1/servers/{id}`: authorized management detail/strong ETag/no-store; name/summary/state/PAUSED/current rule version/body/links.
- PUT `/api/v1/servers/{id}`: `{name,summary,confirmed:true}` + If-Match; server.profile.update.
- POST `/api/v1/servers/{id}/rules`: `{text,confirmed:true}` + If-Match; server.rules.manage, new immutable version.
- PUT `/api/v1/servers/{id}/resources`: `{links:[{label,url}],confirmed:true}` + If-Match; server.resources.manage. URLs are HTTPS/no userinfo/control text; render as escaped links, never fetch/embed remote content.
- GET `/api/v1/servers/{id}/administrators`: management-scoped minimal assignment references/principal IDs/state/deadlines.
- POST `/api/v1/servers/{id}/administrators`: `{principalId,expiresAt:null|UTC,reason,confirmed:true}` + If-Match; platform-only server.administrator.manage/recent password.
- POST `/api/v1/servers/{id}/administrators/{assignmentId}/revoke`: `{reason,confirmed:true}` + If-Match; same platform-only gate.

Strict JSON/UUID/UTC/types/Origin/fresh CSRF, no body scope/actor/admin/credential claims. Scope comes from actual server storage/current assignment. Catalog release advances to `w07-a1` with five implemented server keys and domain-specific source evaluator; resource management authority may derive from SYSTEM_ROLE platform inheritance or SCOPED_ASSIGNMENT, without requiring visitor grants. Core explanations remain path/current-source only; planned/member-content/visitor/game paths stay owning follow-ups.

List/create/administrator responses use the standard business envelope. Strong-ETag detail and profile/rules/resources update responses are the bare `Detail` resource, with varying request ID only in the header. Missing If-Match428, stale/weak/wildcard412; canonical UUID path and strict body types prevent shortened-reference/coercion acceptance. Notification kinds are SERVER_CONFIGURATION_CHANGED and SERVER_ADMINISTRATOR_CHANGED, safe kind/time only in the recipient inbox.

## UI and acceptance

Explicit list/select/detail/version editing; create/role actions require confirmation and password gate, ordinary edits explicit confirmed submit with checked ETag. Action/draft/target/version changes clear confirmation; conflict/uncertainty requires new inspection and no automatic retry. Raw profile/rules text is Vue-escaped, HTTPS links use noopener/noreferrer. No UUID player targeting or gateway configuration copied from archive. Unavailable intake/whitelist/game/archive/deletion clearly described. Test375px/large text/reduced motion/keyboard.

`/servers` is a separately generated static management page, linked from the workspace. Login/recent-password return allowlists and V21 custody constraint add only this fixed local route; password return does not execute a pending command. Drafts/checked authority disappear on session end/unmount, and unknown outcomes keep the same in-memory creation key until explicit reinspection or draft change. No persistent browser drafts, credentials or permission cache.

Verify PG create/key race/upgrade/no seed, actual scoped inheritance/cross-server negatives/member-suspension-SSO-password/expiry, immutable rules/CAS/duplicates/types/no-op, link safety/audit privacy, required history/outbox rollback, exact lock-wait deadlines, concurrent grant/revoke/expiry, complete demotion impact/cleanup and catalog scope evaluation. BFF strict routes/CSRF/Origin/ETags and frontend rendering/draft conflicts/no auto mutation/mobile. Real SSO/TLS, player qualification/whitelist/rules acceptance/content admission/lifecycle/game ACK and retention remain owning gates.

## Executed evidence —2026-10-14

**298 normal +105 SDK +87 BFF +7 host =497 tests, zero failures/errors/skips;428 PostgreSQL +6 Linux native cases.** A adds22 real PG domain cases and5 BFF PG cases to C470. Create/key races/replay reauthorization, exact scopes/inheritance/nondelegation, Unicode/link bounds/privacy, immutable rules/no-op/CAS, suspension-restoration, terminal expiry/regrant, bounded expiry/history-intent failure rollback, multi-server demotion/postconditions/actual platform revision, real gate/final-notification deadline waits, post-role-read list/detail deadlines, canonical routes/Origin/CSRF/If-Match and V20 upgrade/no seed/DST24h pass. The older V13→V14 no-domain test now explicitly targets14; production V21 keeps its required `servers` registration. All old regressions execute with new FK reset fixtures.

Module-metadata/POM-only SDK-BFF, separate opt-in BFF bootJar and ordinary/host/BFF artifact isolation pass with the same pinned SDK/hash/versions/locks. No SSO edits/build/startup or production mutation was performed. V1–V20 remain unchanged; delivered V21 is now preserved too.

Frontend lint/Stylelint/typecheck/static build and **64unit +64browser/HTTP** pass. A adds8 server DTO/transport unit cases,1 inherited-source DTO case,9 server-page browser cases and1 server explanation browser case. Escaped rules/safe external links, explicit checked ETags/confirmation/draft invalidation, password refusal/return/no replay, same-key manual create, role grant/revoke, conflict/no auto retry, unavailable ETAg, scoped controls and375px/24px/reduced-motion/keyboard/landscape verified. This is local configuration/role evidence, not complete W07/M2 or real SSO/game acceptance.

Browser run record: the initial10-worker full64 suite passed. A later full recheck, including the new generated `/servers` deep-link assertion, had4 existing entry/session visibility timeouts (one failure snapshot already contained the expected state). The final complete `yarn test:browser --workers=2` run passed64/64, including generated static deep links. No product change, test retry, increased assertion timeout or persisted workstation concurrency setting was used for that recheck; this is a test-timing observation, not a claimed production bug fix.
