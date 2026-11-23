# W07-F Member entitlement extension and exact cooldown governance

[W07-P](../platform/business-text-retention-contract.md) governs historical extension/waiver reasons. Extensions follow their exact source/pending-resolution+two years and expose nullable reason plus `reasonExpired`; fixed renewal default codes remain. Waiver reasons follow existing two-year history while exact source/digest/cooldown facts stay immutable. This adds no extension, waiver or manual text-editor authority; earlier slice-time evidence below historical.

- Date:2026-10-16
- Status:local implementation and acceptance verified; renewal application lifecycle remains the next owning slice
- [中文](../zh-CN/servers/extension-cooldown-contract.md)
- User-confirmed:direct extension needs no extra password; early cooldown ending requires initiating-browser/login recent password (15min). An effective finite entitlement may become indefinite.

## Scope

Actual scoped Server Administrators or platform inheritance may extend an effective MEMBER entitlement with a required single-line reason≤512 characters, explicit confirmation and strong entitlement If-Match. Only a finite, currently effective ACTIVE record can extend:the new expiry is later than the current expiry, or explicitly null for indefinite. Indefinite records have nothing to extend; equal/earlier deadlines and all terminal/due records reject. The exact existing ID/source/application/grant attribution remain unchanged. New immutable extension evidence records actor/before-after expiry/time/revision; prior application approval and original grant facts never change. PAUSED intake does not block this separately authorized command. Extension does not accept rules for the holder, change membership, clear cooldowns or grant visitor/game authority.

Extension rechecks current target SSO/member/nonterminal/nonsuspended eligibility like direct grant. Current actor SSO/login/epoch/scope and target observations precede transactions; platform exclusive gate, ordered profiles/server/entitlement locks, If-Match, extension/history/audit/required intents commit atomically. Original finite expiry must remain in the future through final SQL; extension cannot race past expiry and resurrect access. Expiry worker and removal/surrender/demotion serialize with the same gate. No automatic retry or inferred success from notification delivery.

Only an ordinary usable Platform Administrator may end a same-principal/server application cooldown early. New key `server.whitelist_cooldown.end` is SYSTEM_ROLE/SERVER_PLATFORM_ADMIN, never scoped/delegable/visitor authority. Require known target, ACTIVE server, initiating-login recent password, reason, explicit confirmation, server If-Match and the digest of the exact inspected active cooldown sources. Current sources are WITHDRAWAL24h, REJECTION7d, ADMINISTRATIVE_REMOVAL7d. Waive those exact immutable sources only:later sources, including equal-timestamp events, remain effective. Application/entitlement outcomes and original endedAt are never rewritten. No active cooldown, changed/expired source snapshot or mismatched digest/version rejects. The command grants no application, entitlement, membership or ban bypass. Self-target is permitted under the same platform checks.

## Persistence and API

Append V26, preserve V1–V25. Allow only justified ACTIVE→ACTIVE expiry extension/revision+1 plus existing terminal transitions. Deferred extension-evidence integrity, append-only history, exact actor/source/scope ownership and unique entitlement revision protect against partial writes. Separate append-only cooldown override event/source rows retain reasons in owned storage, not generic audit or notifications. Existing cooldown queries ignore only explicitly waived source IDs; no time watermark can waive a future event. Required safe audit/in-app intents and server/platform revisions commit with each mutation. Existing finite expiry/demotion owners cover extended records unchanged.

- GET `/api/v1/servers/{server}/entitlements/{id}/extensions` and own `/extensions/me`:authorized exact record, recent100 immutable extension facts, no other holder's history.
- POST `/api/v1/servers/{server}/entitlements/{id}/extend`:strict `{expiresAt:null|futureUTC,reason,confirmed:true}`, entitlement If-Match; no added password. Returns existing stable detail with advanced version/new expiry.
- GET `/api/v1/admin/servers/{server}/cooldowns/targets/{principal}`:platform-only no-store envelope of `{principalId,serverId,serverRevision,cooldownUntil,impactDigest,sources}`; no resource ETag because current sources expire independently of the stored server revision. Sources are exact active unwaived `{kind,sourceId,endedAt,cooldownUntil}`, maximum100; overflow is unavailable, never truncated. POST binds both the reported serverRevision as If-Match and exact source digest; no caching/ALLOW.
- POST same target `/end`:strict `{reason,confirmed:true,expectedImpactDigest}` + server If-Match; recent password. Returns non-authorizing `{overrideId,endedSources}` receipt. Subsequent own application status re-evaluates remaining cooldowns/current eligibility.

Catalog `w07-f1` adds `server.whitelist_entitlement.extend` (SCOPED_ASSIGNMENT/SERVER_ADMIN,no password) and `server.whitelist_cooldown.end` (SYSTEM_ROLE/SERVER_PLATFORM_ADMIN,operation-specific password), total35 definitions. CANDIDATE is source only; version/target/reason/digest/password/final deadlines remain owning command checks.

## UI and acceptance

Extend only after exact target/detail inspection, show original expiry and optional indefinite choice explicitly, reason/confirmation and escaped history. Platform-only cooldown control checks target/server/sources/deadlines/digest before reason/password/confirmation; no automatic command on return. Target/action/body/version changes clear checked confirmation; errors require fresh inspection, no retry/storage. Both mutation successes invalidate dependent application/entitlement snapshots. Native labelled controls,375px/24px large text/reduced motion/keyboard/landscape remain supported.

Real PG checks:V25 upgrade/preserved direct+approval attribution/no seed; strict later/indefinite/no terminal revival, current target/scope, duplicate/version/expiry-worker/removal/demotion races, independent extension history/constraints, required no-row audit/notification rollback/final role-SSO-old-expiry deadline; cooldown union/exact-source waiver/new equal-time source/old-source immutability/expiry/digest/CAS/password session isolation/required-effect rollback. BFF checks strict JSON/UTC/canonical UUID/CSRF-Origin/default-off/privacy/ETag; frontend explicit inspection, no password claim/no replay/conflicts/escaped reasons/mobile, prior regression and artifact isolation. Counts only after execution.

Renewal application submission/review/withdrawal/30d window and before-versus-after-expiry approval are not delivered by F. They will consume this history-preserving extension foundation under their own frozen contract; bans/appeals/visitor/lifecycle/game/retention/live SSO remain owning work.

## Executed evidence —2026-10-16

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
