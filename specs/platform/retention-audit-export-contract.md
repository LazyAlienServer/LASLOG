# W07-O Shared retention and ordinary audit export

- Date: 2026-10-21
- Status: local implementation and acceptance verified; other owning retention/production recovery remain open
- Baseline: append V35 after V34; `w07-o1`,46 definitions; preserveV1–V34
- [中文](../zh-CN/platform/retention-audit-export-contract.md)

Current scope update, 2026-11-18: [ADR-0031](../adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md) explicitly excludes manual incident-retention extensions and independent incident-evidence custody from V1. The earlier deferral below records the W07 slice-time decision, not an outstanding V1 implementation gate. Existing fixed deadlines, dependency-safe cleanup, bounded ordinary export and later audited content investigation READ remain unchanged.

## Selected policy and scope

The user confirmed90 days after in-app delivery, equally for read/unread notifications, and90 days after termination/completion for old login/refresh history when safety dependencies permit deletion. The user requested log export instead of the proposed manually extended retention. This slice implements a bounded ordinary audit CSV export, not manual evidence preservation, unrestricted audit reading, early-delete controls or exports of protected business bodies. Existing90-day/two-calendar-year audit deadlines remain authoritative.

Shared cleanup covers central platform audit, expired administrator free-reason rows (permanent minimal administrator changes stay), host-security audit, export evidence, delivered inbox/outbox and safely removable ended-login/refresh families. Active business source/decision/reason records in other owners are not silently reclassified as disposable audit; their retention/redaction still requires their owning contracts. Independent ledger/tombstones/security fences/watermarks/current profiles/roles, active sessions and pending security work never enter generic age deletion. No historical RT compensation or MFA gate is added.

## Temporal/dependency contract

New inbox delivery records a separate retention anchor with the application clock in the same delivery transaction. V34 inboxes have no proven delivery time: first governed observation starts a conservative90-day anchor, explicitly not invented historical delivery evidence. No migration uses event creation time as an asserted delivery time. Missing anchors are preserved; pending delivery is never discarded. Own list/read applies expiry directly before worker cleanup; opening/read does not extend retention.

Shared batches take the exclusive platform gate; session-history batches separately take the exclusive process marker, never platform→marker lock inversion. Each lane has bounded table work1–100 and required-delete counts; skipped writes/SQL failure roll its transaction back. Marker/generation and original terminal dates/dependencies are checked, not token issue time. Current-generation session/refresh rows remain pinned because of in-memory recovery relationships; old-generation ENDED rows and terminal refreshes age90 days independently and can be deleted only after all clients/password slots/revocation sources/recovery dependencies permit it. Existing W02 secret/receipt/backchannel cleanup retains its own explicit policy and execution.

Refresh acceptance receipts also meet their own90-day age; a pending refresh protects its family. Progress means completed scans/protected counts, never remote-family revocation success. Notification backlog `delivered` now counts retained logically live inboxes, not retained outbox receipts or lifetime delivery totals.

Expired central audit cannot remove a pending outbox's required parent or an EXECUTING deletion's audit. A DELIVERED outbox may be removed once an identical inbox and established anchor prove custody, allowing expired audit cleanup without shortening inbox retention. Ninety-day inbox cleanup removes any matching delivered outbox too. Minimal reminder dedup/source receipts remain where their owner requires nonreplay; expired deletion replay does not recreate aged-out detailed audit unless still required to complete pending local work. No deletion root or permanent tombstone is aged out.

Startup orders independent root replay before bounded shared/security retention reconciliation at a fixed application cutoff, before business activation. Protected dependencies can remain; status distinguishes them from purgeable data and does not claim all platform retention/restore complete. Unknown-age legacy notifications start conservatively. Clock reversal during a batch refuses completion. Failures keep startup closed or periodic work pending; prior committed domain changes/reductions are not rolled back.

## Export/API/UI

GET `/api/v1/admin/retention/status` is current ordinary-platform-admin-only aggregate policy/progress/backlog, no identities/log bodies. No human cleanup endpoint.

POST `/api/v1/admin/audit/export`: exactly `{fromAt,untilAt,action:null|string,reason,confirmed:true}`; absolute UTC interval(0,31days], not future, optional exact safe action key, reason single-line≤512. Current SSO/login/epoch/platform/member/admin and `platform.audit.export` SYSTEM_ROLE/PLATFORM, initiating-login15-minute password, Origin/CSRF/strict JSON. At most1000 retained ordinary events; read1001 and refuse the whole export, never silently truncate. Query filters logically expired rows even before physical cleanup. No actor selector, token/session data/full IP/ordinary free-reason/business text/protected association export.

CSV is a bounded buffered UTF-8 attachment/no-store/nosniff, fixed `laslog-audit.csv` filename,4MiB limit and spreadsheet-formula escaping. Columns are `eventId,occurredAt,actorKind,actorIssuer,actorSsoSubject,action,targetId,outcome` only, without JSON wrapping. Immutable two-year export evidence records actor/reason/interval/filter/count/result digest; required evidence and final selected-row retention/SSO/password/authority checks commit before bytes return. `X-Export-Id` is correlation, not a download bearer. SUCCEEDED means authorized generation, not browser receipt. Export does not extend source retention; the downloaded snapshot is the operator's file, not an app archive.

Workspace offers explicit aggregate inspection and a separate confirmed export form; no automatic export/retry/storage/SSO-return continuation. Native labels/escaped feedback/keyboard/mobile-large-text/reduced-motion apply. Manual audit preservation is explicitly deferred at the user's steering. Full historical paging, other owner retention, restricted investigation/export, production backup/whole-instance recovery and full W07/M2/game/live SSO remain open.

## Executed acceptance —2026-10-21

See the [stage implementation record](../implementation/platform/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
