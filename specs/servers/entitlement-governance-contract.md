# W07-E Member direct grants, removal and surrender

[W09-F](../minecraft-gateway/gateway-execution-command-contract.md) adds durable execution tracking to remove/surrender:the same authorized mutation returns202/X-Game-Execution=ENFORCEMENT_PENDING when commands await execution,with unchanged detail data. Current manager/exact holder can explicitly inspect no-store execution status;ACK changes neither detail body nor ETag. Other valid independent support does not create a false last-support command. Password/cooldown/source policy below remains unchanged;NOT_REQUIRED is not proof of physical disconnection.

[W07-P](../platform/business-text-retention-contract.md) adds nullable, explicitly expired grant/ending/invitation reasons and current representation masks without changing numeric source revisions. Exact live/pending sources protect their evidence; unrelated support does not pin an ended source. Receipt fingerprints expire but key/outcome tombstones remain, with expiry-first conflict checks. Original surrender/removal/password/cooldown/nonrevival rules remain; earlier slice-time evidence below historical.

- Date:2026-10-15
- Status:local implementation and acceptance verified; external SSO/TLS/game and remaining W07 domains stay open
- [中文](../zh-CN/servers/entitlement-governance-contract.md)
- User-confirmed password policy:only administrative removal adds initiating-login recent password (15min); direct grant and own surrender do not.

## Scope and policy

Actual server-scoped administrators/platform inheritance may grant an independent MEMBER entitlement to a known current eligible member with a required single-line reason≤512 characters and optional future microsecond UTC expiry. PAUSED intake does not prevent this separately authorized operation. No application is fabricated: source DIRECT_GRANT has null applicationId, actual grantor principal and immutable reason/self-grant facts. Self-grant is permitted with the same reason/audit/notification. No arbitrary identity/visitor qualification is created; visitor grants remain unavailable until complete owning qualification hooks are implemented.

Direct grant cannot bypass an existing SUBMITTED application or duplicate an effective entitlement. Expired stored ACTIVE rows are reconciled before any new grant. New grants after ending always get a new ID and never revive prior approval/entitlement. Current eligibility is independent of rules acknowledgement:an administrative direct grant does not accept rules for the target. It does not bypass a future ban gate; ban writers must wire complete direct-grant/application/admission restrictions before enabling that domain.

Administrative removal requires current actual server scope, reason/explicit confirmation, entitlement If-Match and recent password bound to the initiating browser/login. It ends only that exact entitlement as ADMINISTRATIVE_REMOVAL, preserving approved application/review/source history, and causes7 absolute days of same-server reapplication cooldown. This is a cooldown, not a ban; direct grant remains separate authority. A holder may explicitly surrender their own current entitlement with checked version and a warning, ending it as VOLUNTARY_SURRENDER without adding cooldown. Other still-applicable prior cooldowns are not erased. No administrator surrenders on another person's behalf. Already same-ended-state requests reauthorize and no-op at a current version with original endedAt; other terminal states cannot be rewritten. Exact expiry wins over manual end and must not be labelled administrative removal/surrender.

Correction of erroneous approval is administrative removal of its independent entitlement, never editing the APPROVED result. This local slice still has no gateway/game consumer, direct extension/renewal, bans/appeals, visitor or archive/deletion endpoint. Local mutation acknowledgement is not a physical disconnect/admission ACK. Retention and real SSO/TLS/game enforcement remain owning work.

## Persistence/transactions

Append V25 after preserved V1–V24. Extend entitlement source and terminal states; immutable grantor/reason/self-grant attribution for DIRECT_GRANT, explicit null application/source-shape checks and existing approval-source constraints. Extend append-only change evidence for ADMINISTRATIVE_REMOVAL/VOLUNTARY_SURRENDER with reason retained only in owned detail/change storage. Generic audit contains safe action/source codes, no private reason text. Admin removal records intended email as CHANNEL_UNAVAILABLE (no verified SSO contact support), not sent/queued; in-app intent is required atomically and delivery is independent.

24h actor/server/key direct-grant receipts bind normalized target/reason/expiry; replay reauthorizes current actor and target eligibility then returns the original source record, never grants again/renews/revives terminal state. Conflicting/expired key rejects. Shared read/exclusive mutation platform gate, exact SSO queries outside locks→observations→login/epoch→optional original-login password→actor/profile/server→target/entitlement→history/audit/intents→final scope/deadline recheck. All required facts/effects roll back together. Existing unconditional entitlement expiry/demotion owners cover both application and direct MEMBER sources.

## API/UI

- GET `/api/v1/servers/{server}/entitlements/targets/{principal}`:actual management-only known target minimal principal/eligibility snapshot and recent100 owned entitlement references plus server revision. No SSO search or synthetic membership.
- GET `/api/v1/servers/{server}/entitlements/{entitlement}`:management detail, stable stored facts/source/grant attribution and strong entitlement ETag; no runtime effective/expiry classification in that resource. Optional end reason/channel receipt stays owned and immutable with the terminal revision.
- POST `/api/v1/servers/{server}/entitlements`:strict `{principalId,expiresAt:null|UTC,reason,confirmed:true}` + server If-Match/Idempotency-Key; no role/actor/application claims.
- POST `/api/v1/servers/{server}/entitlements/{entitlement}/remove`:strict `{reason,confirmed:true}` + entitlement If-Match; originating-login password required.
- GET `/api/v1/servers/{server}/entitlements/{entitlement}/me`:own stable detail/ETag only, other user/server404.
- POST same entitlement `/surrender`:strict `{confirmed:true}` + entitlement If-Match; own current account/login, no extra password.

Catalog `w07-e1` adds grant/remove SCOPED_ASSIGNMENT/SERVER_ADMIN (platform inherited) and surrender BASELINE/SERVER_SELF. Candidate is source only; remove retains operation-specific password/current version/reason/audit checks. Existing own time-varying history supports DIRECT_GRANT and new terminal states separately from stable detail. Management explicitly checks target/server and exact entitlement before mutation; own surrender explicitly warns. Changes to target/action/body/version clear confirmation/key, failures require reinspection and never auto-retry/store secrets. No refresh/password return auto-executes a command. Escape all reasons/text and verify mobile375px/large text/reduced motion/keyboard.

## Acceptance

PG V24 upgrade/preservation/no seed/source ownership/append-only/receipt and constraint integrity; exact current member target/SSO/suspension, scopes/self-grant, pending-application collision, active/due expiry union, duplicate/racing grants/replays, terminal nonrevival, remove password/login isolation/If-Match/reason, surrender ownership/warning/no cooldown, administrative7d exact boundary, expiry versus removal races, required audit/no-row intents/channel receipt rollback, final SQL/role/password/target freshness deadlines, same-server demotion cleanup. BFF strict JSON/canonical refs/CSRF-Origin/version/default deny/privacy and frontend explicit escaped workflows/conflict/no automatic replay/mobile/full prior regressions/artifact isolation. Counts only after actual execution.

## Executed evidence —2026-10-15

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
