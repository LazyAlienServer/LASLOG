# W07-J Managed server archive and restoration

[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md) adds archive/restore202 pending and server-inspection-authorized cumulative execution GET. The scope includes retained target commands,including earlier restrictions not settled by restoration. Actual active Paper termination on archive passes;lifecycle history and detail tags remain independent,original recent-password/nonrevival rules unchanged.

[W07-P](../platform/business-text-retention-contract.md) erases only expired lifecycle free reasons at existing `retain_until`; history keeps action/actor/revision/time/closure/channel facts with nullable reason and explicit `reasonExpired`. Archive/restore current password and request/version gates remain, and restoring a server cannot revive erased text. Earlier physical-retention-pending descriptions are historical for these delivered fields.

- Date: 2026-10-20
- Status: local implementation and acceptance verified; full W07/M2 and physical game enforcement remain open
- Baseline: V30 / `w07-j1` /41 definitions; preserve V1–V29.
- [中文](../zh-CN/servers/server-archive-contract.md)

## Policy

Current extension: [W07-N](server-deletion-contract.md) V34 implements the server deletion/suppression workflow that J left pending. Ordinary RESTORE now requires prior explicit cancellation of a WAITING/HELD deletion request; EXECUTING cannot be restored or cancelled. This does not turn archive into a countdown. J's executed counts and pending-next-work statements below remain historical slice evidence; general retention/game/production recovery remain separate.

Only a current platform administrator may archive/restore. The user confirmed both operations require the initiating browser/login's recent15-minute SSO password evidence, and that ban/lift/appeal governance continues while archived under existing exact-scope/self-conflict/password rules. Archive always blocks gameplay admission; accepting an appeal during archive never permits entry.

ACTIVE→ARCHIVED forces intake PAUSED and atomically closes every SUBMITTED member/visitor initial/renewal as CLOSED/SERVER_ARCHIVED without new cooldown or fabricated rejection. Existing entitlements, rules, assignments, bans, appeals and history remain; independent deadlines and reductions continue. ARCHIVED→ACTIVE leaves intake PAUSED, revives no ended record, and requires a later explicit OPEN action after current rules/operating state are checked. Archive starts no deletion countdown. Permanent deletion/suppression, reminders/retention and physical game enforcement remain separate owning work.

Ordinary configuration/role changes, rule acceptance, new qualification/whitelist establishment, extension/renewal and application review remain unavailable while archived. Scoped administrators retain read-only server configuration/history and existing ban/appeal governance. Own relationship/history/appeals remain private. No new content access or gateway authority is granted.

## Persistence, API and transaction

Catalog adds existing specified keys server.lifecycle.archive/restore as SYSTEM_ROLE/SERVER_PLATFORM_ADMIN; CANDIDATE is source only. POST `/api/v1/servers/{s}/archive` or `/restore` accepts only `{reason,confirmed}`, exact server If-Match; GET `/lifecycle-history` exposes recent100 immutable changes only to current platform/scoped server administrators. Result `{serverId,state,intake,revision,changed,closedApplications,emailStatus}` counts closures in this call; authorized same-state/current-version no-op changes nothing. Stale requests fail412, never replay an opposite later lifecycle action. Reason is canonical required single-line≤512, no client actor/state/password claims.

Current SSO outside locks→observation/login/epoch/password barriers→exclusive platform gate→server→ordered pending applications→state/revision/history/audit/required notification intent. Required writes, including zero-row failures, roll back the whole transition. Post-SQL checks preserve current identity/password/authority deadlines. Explicit local bounds:1000 pending closures/1000 distinct recipients per command (read1001 and refuse before partial commit); scale/paging is a future operational expansion. History reasons have two-year retention, append-only; bounded history listing is not retention execution. Notify actor/current server administrators, affected stored-active entitlement/ban holders and archived-closed applicants; delivery is independent after commit. CHANNEL_UNAVAILABLE never means email sent/queued.

Responses prove local database effects only. No registered-game connection or physical disconnect ACK exists; enabling live archive enforcement still requires the reviewed game execution protocol. Frontend uses explicit checked state/version/reason/confirmation, initiating-session password and reinspection after failures; no retry/return replay/storage. The executed evidence below covers PG races/rollback/deadlines/upgrade, actual BFF/DTO/privacy and mobile/keyboard/terminal presentation.

## Executed evidence —2026-10-20

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
