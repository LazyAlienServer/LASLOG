# W07-H Server bans and own appeals

[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md) adds ban creation/replay202 pending and current manager/exact-holder execution GET,without changing stable ban detail/ETag or self/password/appeal policy. Active native/Paper ban termination is verified. Lifting a ban does not cancel an older floor or pending command;new admission remains current-policy checked.

[W07-P](../platform/business-text-retention-contract.md) adds explicitly expired nullable reasons/statements/notes and current field-mask strong tags. ACTIVE bans/pending appeals protect their evidence; ended family/resolved work+two years permits text-only erasure while actor/state/deadline/cooldown facts and fixed SYSTEM codes remain. Own/management scope, self-conflict and password rules remain. Earlier non-null text/purge-pending descriptions are superseded only for eligible expired historical text.

- Date:2026-10-17
- Status:local implementation and acceptance verified; full W07/M2 and real SSO/game remain open
- [中文](../zh-CN/servers/ban-appeal-contract.md)
- User confirmed:creation needs no extra password; manual lift and ACCEPT appeal require initiating-login recent password15min. Appeal statement is required multiline plain text≤2000 Unicode codepoints.

## Rules

Actual server administrators/platform inheritance manage known LASLOG principals in their exact ACTIVE server. Bans are independent restrictions across membership changes:ACTIVE→LIFTED/EXPIRED/APPEAL_ACCEPTED terminal, no revival, indefinite default or future microsecond UTC expiry. Required single-line reason≤512/confirmation/server If-Match/key24h bind create; one stored ACTIVE per principal/server, reconcile due prior record before replacement. Same actor cannot impose/lift/review a ban targeting themselves, including inherited authority; imposing actor may review another person's appeal. Lift requires ban If-Match/reason/confirmation/recent original-login password. Create/lift/end/expiry audit and required in-app intent are atomic; creation emailStatus=CHANNEL_UNAVAILABLE, never delivered/queued. No identity or Minecraft UUID is synthesized.

Effective ban blocks initial/renewal submission, approval, direct grant and direct extension at command execution, including historical command receipt reauthorization. Entitlements and original APPROVED outcomes remain unchanged and expire normally. Ban creation atomically rejects every pending initial/renewal of exact principal/server as SYSTEM rejection referencing ban, generates normal7d application cooldown, and sends ban notification rather than duplicate application-review notices. Expiry/lift does not reopen applications or create/renew entitlements. Cooldown waiver never overrides active ban. Local state has no game consumer/physical disconnect ACK; future registered gateway must consume same restriction before enabling admission.

Own appeals target an exact currently effective ban and preserve holder/ban/server/statement/time. One SUBMITTED per ban, terminal ACCEPTED/REJECTED/WITHDRAWN/MOOT;24h own actor/ban/key normalized receipts/no replay of mutation. Reject/withdraw impose7absolute days for the same ban only; reason required on reject, optional on accept. Own submit/withdraw and rejection need no extra password; ACCEPT requires current scope/original-login password and ban+appeal versions. Owner-only withdrawal, current checked versions/confirmation. Natural expiry/lift atomically makes pending appeal MOOT, without cooldown; ACCEPT atomically ends ban APPEAL_ACCEPTED with accepted appeal, never MOOTs itself. First terminal wins; reauthorized terminal repeats only return history. Direct current time denies use even before bounded independent expiry worker materializes terminal states. Restriction/scope/SSO/password/deadlines are rechecked after final SQL.

## Persistence/API/UI

Append V28; preserve V1–V27. Add bans/appeals/receipts/immutable terminal evidence, composite ownership/partial uniqueness/append-only triggers/deferred acceptance consistency. Application review gains HUMAN/SYSTEM actor and ban reference; system ban rejection has null human reviewer, safe fixed note and exact causing ban. No arbitrary system-human UUID. Shared exclusive platform gate→ordered profile/server/ban/application/appeal rows, no HTTP within locks. Production responsibility cleanup leaves independent ban/appeal history intact on member demotion. Only own records/current scoped management visible, recent100 histories, strong ETag stable detail, time-varying lists no-store envelope.

- Management GET `/api/v1/servers/{s}/bans/targets/{principal}` known-target status/server revision/recent100 bans; GET `/bans/{ban}` stable detail; POST `/bans` `{principalId,reason,expiresAt,confirmed}` server If-Match/key; POST `/bans/{ban}/lift` `{reason,confirmed}` ban If-Match.
- Own GET `/bans/me`; GET `/bans/{ban}/appeals/me`; POST `/bans/{ban}/appeals` `{statement,confirmed}` ban If-Match/key; GET `/appeals/{appeal}/me`; POST `/appeals/{appeal}/withdraw` `{confirmed}` appeal If-Match.
- Management GET `/appeals/review-queue`; GET `/appeals/{appeal}`; POST `/appeals/{appeal}/review` `{decision:ACCEPT|REJECT,note:null|string,expectedBanRevision,confirmed}` appeal If-Match. Replies are safe business envelope except stable detail bare ETag. Successful reconcile may return EXPIRED/MOOT rather than claiming requested manual lift/accept.
- Catalog `w07-h1` adds server.ban.manage/server.ban_appeal.review scoped SERVER_ADMIN and server.ban_appeal.submit baseline SERVER_SELF,39definitions. Candidate retains OPERATION_SPECIFIC_PASSWORD for management/review (only lift/ACCEPT actually require it), never game ALLOW.

Management explicitly inspect server/known target/ban/appeal before reason/expiry/password/versions/confirmation; own warning and explicit submit/withdraw; escaped content/native controls. Changes invalidate confirmation/keys, errors require inspection/no retry/storage/return replay. Verify375px/large text/reduced-motion/keyboard/landscape, exact scopes/privacy/self-conflict/time/concurrency/rollback/upgrade/default-off/full regression/module-POM/artifact isolation. Counts only after execution. Full W07/M2/visitor qualification/server lifecycle/reminders/retention/real SSO-game remain open.

## Executed evidence —2026-10-17

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
