# W05-D Local In-app Notification Delivery

Current [W07-O](w07-retention-audit-export-contract.md) V35 adds user-confirmed delivery+90day retention/read-unread alike, explicit same-transaction anchors/conservative legacy observation, direct logical list/read expiry and controlled physical expiry. Pending delivery/necessary parents remain, read never renews retention. Retained live inbox counts replace lifetime/outbox-receipt interpretations of admin `delivered`.822 JVM/SDK/BFF/host and145unit+145browser pass; D's no-expiry statements below are historical. Other owning content/paging/production recovery remain open.

Current extension: [W07-M](w07-whitelist-reminders-contract.md) V33 supplies own global ordinary preferences/current support-union reminders with atomic checked delivery and historical safe metadata. Security/lifecycle delivery remains unchanged; the reminder/preference-pending descriptions below record D's historical scope. General paging/retention/content notifications remain open.

- Date: 2026-10-12
- Status: V13 local inbox/outbox delivery, opt-in BFF scheduler/APIs and workspace verified; domain-rich notifications/retention/production acceptance remain open
- Rules: [operations](operations-and-data-lifecycle.md), [permission matrix](permission-matrix.md), W05-A–C event owners

## Delivered boundary

V13 adds an inbox for already committed platform outbox intents (invitation redemption, host bootstrap/recovery and administrator changes). Delivery is local PostgreSQL only, no email/network provider. A fixed kind derives generic text; notification rows/API never copy audit reasons, tokens, actor/target identity or protected business content. A generic event ID is correlation, never an authorization credential. Opening/listing notification does not acknowledge it or execute its business event.

The worker locks a bounded pending batch with `FOR UPDATE SKIP LOCKED`, inserts each `(eventId,recipientId)` inbox once, validates identical existing rows on repair, and changes corresponding outbox to DELIVERED in the same independent transaction. Crash/DB failure rolls the batch back to PENDING. DELIVERED means the notification is durably available in the recipient's inbox, not browser viewed/read or external delivery. Retry cannot undo a committed business action/authority reduction. Unknown kind displays a generic hint, never raw reason/body. The inbox has no foreign key to expiring audit bodies; prior audit cleanup must not remove still-needed notification facts.

Opt-in onboarding/BFF supplies a separate one-thread finite fixed-delay scheduler, independent of revocation work, using externally configured BFF worker interval/batch capped100. No overlapping ticks; DB failures produce a safe operational warning and pending status for retry on the next tick. No automatic secret/role repair, endless immediate retry or blanket web permit. Target deployment backlog/alert thresholds/retention and dead-letter tooling remain operations work. Current historical kinds are material-free and notifications are not auto-expired in this slice; follow owning retention policy before release.

## APIs and authorization

- GET `/api/v1/me/notifications`: newest100 of current principal only, `{requestId,data:[{id,eventId,kind,createdAt,readAt}]}`. It is explicitly a bounded recent inbox, no total/count/cursor claim. Full historical paging follows common cursor design.
- POST `/api/v1/me/notifications/{id}/read`: `{confirmed:true}`, no-store204. ID must belong to actor. Unknown/other person's ID returns identical404 without disclosing owner. Repeat preserves original `readAt`.
- GET `/api/v1/admin/notifications/status`: ordinary active administrator only, aggregate `{pending,delivered,oldestPendingAt}` with decimal-string counts; no recipient/payload disclosure. Backlog status surfaces stalled delivery to platform administration without granting access to another user's inbox.

Current SSO/issuer/login/epoch → shared platform gate → existing nonterminal nonsuspended profile; visitor/member both may read their own inbox via `notification.self.read`. Unentered users have no profile/inbox and get403, not synthetic entry. Recovery authority has no general inbox/admin-status grant. POST exact Origin/session CSRF/strict JSON, GET never marks read. Normal account denial ends current browser, outage blocks503 without invented denial. No password step-up for own notification read acknowledgement.

## UI and remaining work

Workspace shows own recent notifications after explicit query, safe type labels/time/unread state and per-item explicit read action. Loading/failure never means empty/read. Read commands never auto-retry; successful response triggers a checked inbox refresh. Ordinary administrator may independently query aggregate backlog. End/unmount/failure drops displayed state and rejects late results. No event deep link impersonation or automatically executed command.

This supplies minimal W05 platform notification delivery/views. Domain-specific content audiences/reminders/preferences, full-history cursors, governed retention/purge, alerts and production capacity remain owning slices/operations. It does not claim general external notification, email or full V1 notification acceptance.

## Executed evidence — 2026-10-12

**156 normal +105 SDK adapters +52 BFF +7 host =320 tests, zero failures/errors/skips**, including276 PostgreSQL and6 real Linux native container cases. D adds8 PG cases (atomic/idempotent delivery/read, failed inbox/ack rollback, committed authority preservation, recipient privacy, account gates, concurrent batches, bounded list, restart/upgrade),1 BFF PG own-route/CSRF case and2 finite/nonoverlap/retry scheduler JVM cases. V12→V13 preserves PENDING intent and invents no delivered inbox; V1–V12 unchanged. Existing SDK/hash/version and host-context isolation regressions pass.

Frontend lint/type/static generation and **39 unit +33 browser/HTTP** pass. D adds3 DTO/privacy/aggregate/kind-label cases and3 browser cases (GET no-read, explicit acknowledgement, failure not empty, safe aggregate/mobile). Test identity/query and isolated transport fixtures do not prove real SSO/client/TLS or production delivery capacity. Latest BFF artifact/hash/POM-only build passes. Reproduce existing backend `build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime` with Java21/Docker/external reviewed repository and frontend README commands.
