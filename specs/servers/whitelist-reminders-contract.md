# W07-M Whitelist support reminders and own preferences

- Date: 2026-10-20
- Status: local implementation and acceptance verified; production capacity/retention/live acceptance remain open
- Baseline: append V33 after V32; `w07-m1`,42 definitions
- [中文](../zh-CN/servers/whitelist-reminders-contract.md)

## Confirmed policy

The user selected one reminder per principal/server's current effective support union, not per source. Ordinary in-app reminders use absolute30/7/1-day thresholds. A longer/unbounded supported source suppresses a shorter source's advance reminder; original source-ending/security/lifecycle notifications remain unchanged and cannot be muted. The own global whitelist-reminder switch defaults enabled and applies across servers, never to security/lifecycle notifications. No password step-up is required to change one's own ordinary reminder preference.

After downtime or enabling, send only the currently closest crossed stage: remaining time in (7d,30d]→30, (1d,7d]→7, (0,1d]→1. Outside30d, unbounded support or already expired support produces no advance reminder. Each exact principal/server/aggregate-deadline/stage is delivered at most once, including across restart, mute/re-enable or a deadline returning to a previous value. A different deadline is a new schedule, without replaying missed earlier stages. Preferences do not alter support, source expiry, cooldown, renewal eligibility or game admission.

## Persistence and worker

V33 adds an independent preference revision, a rebuildable round-robin scan queue populated by owning support-head triggers/backfill only for scopes with actual entitlement sources, and append-only minimal delivery receipts containing event/principal/server/deadline/stage/time. Qualification-only heads do not create reminder work. No audit reason, server name/rules, bearer or source snapshot is copied. Queue writes are required; existing scan position is preserved on source updates. No database wall-clock authorizes a reminder. A bounded1–100-scope DB-only worker takes the existing exclusive platform gate before queue/resource reads, thereby serializing all owning support/preference/governance changes. Monotonic scan order prevents starvation even with a stationary application clock. Suspended/terminal profiles and archived servers receive no new ordinary reminders; restoration considers the current stage only. Bans remain independent restrictions, not source removal or a reminder-based access decision.

For an eligible finite current union, receipt + required SYSTEM/null-human-subject90-day minimal audit + safe-kind outbox intent + inbox insert + DELIVERED transition commit in one independent transaction. Receipt identity does not depend on an expiring audit row; retention execution is not delivered here. The worker rechecks original/current support, preference, lifecycle and current stage after all SQL, then all written deadlines again at the final application-clock instant. No advance-reminder intent remains queued separately for stale later delivery: expiry, ending, extension, qualification loss, mute or stage change before commit invalidates the attempt; rollback/retry evaluates the current facts. Committed historical inbox hints retain their original deadline/stage, explicitly not a current support/renewal/game claim; they are not silently rewritten or replayed. Delivery failure never rolls back an earlier independent business reduction. Existing generic notification delivery remains independent and cannot be filtered by this preference.

Separate finite nonoverlapping scheduling uses the existing opt-in BFF worker interval/batch bounds, without delaying security/revocation work. Round-robin discovery is bounded, not a promise of production notification latency/capacity. Retention/paging/deletion suppression remain separate owning work.

## APIs and UI

- GET `/api/v1/me/notification-preferences`: stable own `{whitelistRemindersEnabled,revision,updatedAt}` with strong ETag/no-store and no varying requestId body. Missing persisted row means enabled/revision0/updatedAt null, not a seeded profile.
- PUT same path: exactly `{whitelistRemindersEnabled:boolean,confirmed:true}`, exact If-Match, current SSO/login/epoch/platform/profile and `notification.self.preferences.update` BASELINE/SELF. Only current principal; no target selector or administrator override. Identical normalized value is an authorized version-checked no-op. Changes have required90-day minimal audit, no extra notification/password. Failure and stale versions require explicit reinspection.
- Existing own recent100 notification DTO adds nullable `reminder:{serverId,effectiveUntil,stageDays}` only for these receipts. This is original historical metadata, no server name/protected content/other recipient. GET never acknowledges or executes anything; own read/status authorization is unchanged.

Workspace explicitly loads preferences, confirms/saves inspected revisions, resets confirmation on edits/errors/session changes, and never auto-retries/persists/replays commands after auth return. Reminder labels distinguish historical threshold/deadline from current eligibility and link only to the fixed server-rules page, requiring explicit current inspection. Native controls/escaped text/keyboard/375px-large-text/reduced-motion remain required.

## Executed acceptance —2026-10-20

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
