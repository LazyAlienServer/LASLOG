# W07-G Member renewal applications

- Date:2026-10-16
- Status:local implementation and acceptance verified; full W07/M2 and external SSO/game remain open
- [中文](../zh-CN/servers/renewal-contract.md)
- User-confirmed:administrative removal/voluntary surrender atomically close pending renewals without new rejection cooldown; natural expiry preserves reviewability. Approval defaults indefinite, optionally a later absolute UTC deadline.

## Rules and model

Renewal is an immutable member-owned application attached to an existing finite effective MEMBER entitlement in `[expiresAt−30 absolute days,expiresAt)`. Submission requires ACTIVE/OPEN server, own exact current-rule acknowledgement, required plain statement≤2000 codepoints, no blocking same-server cooldown and no submitted application. Initial and renewal requests share the existing same-principal/server one-pending boundary (therefore at most one per entitlement), lifecycle,24h receipts, review queue and own history. Only the original holder submits/withdraws; no additional password. Withdrawal adds24h, rejection7d and both leave the entitlement unchanged. F's exact cooldown-source waiver covers both kinds without changing original outcomes.

Append V27; keep V1–V26 unchanged. Add nullable immutable renewalEntitlementId to existing applications, with same holder/server composite ownership, finite submission expiry snapshot and unique pending-per-entitlement. Initial records remain null. Receipt fingerprints distinguish initial/renewal/original entitlement/revision, accepted rules and normalized statement. Renewal POST checks server If-Match plus explicit expectedEntitlementRevision; return reauthorizes but never resubmits/renews a historical receipt. Pending renewal never changes expiry.

Approval shares actual server scope/platform inheritance, current actor/target SSO/member/suspension, self-approval reason, exact application If-Match and immutable first-terminal review. No extra review password. A renewal-specific review also binds inspected current original entitlement revision, preventing silent decisions after direct extension or expiry-worker materialization. If original is effective finite ACTIVE at execution, extend the same ID to a strictly later expiry or indefinite; original grant/application source stays unchanged. Final SQL must still precede that **old** deadline, otherwise rollback/reinspect. If original is naturally due/EXPIRED, materialize expiry when needed and create a new APPLICATION_APPROVAL entitlement owned by this renewal; old entitlement never revives. Existing effective other entitlement blocks replacement. Immutable renewal outcome records EXTENDED/REPLACED, original/result IDs, result revision and expiry. Reviewed rows/outcomes/entitlement effects/audit/required intents commit together. Reject needs no entitlement mutation or target eligibility grant; terminal winner never rewrites/regrants.

Administrative removal/surrender closes a SUBMITTED renewal for that exact entitlement as CLOSED/ENTITLEMENT_ENDED within the same gate/transaction, with SYSTEM audit/intents and no added cooldown; rollback of either side restores both. Demotion continues to close all pending applications via the existing unconditional owner and end all member entitlements; natural EXPIRED deliberately preserves pending review. Direct extension alone preserves the pending application and shifts subsequent review to the current original revision; an already indefinite original cannot be approved again. No ban/visitor/game/lifecycle endpoint is enabled by renewal.

## API and UI

- GET existing `/api/v1/servers/{server}/applications/me`:adds `renewalCandidate:null|{entitlementId,revision,expiresAt,windowOpensAt}`; this is time-varying no-store status, not a permit. Existing pending ID/history includes initial/renewal kinds.
- POST `/api/v1/servers/{server}/entitlements/{entitlement}/renewals`:strict `{statement,rulesId,rulesVersion,expectedEntitlementRevision,confirmed:true}` + server If-Match/Idempotency-Key. Never caller-supplied holder/actor.
- Existing application detail/preview adds stable `renewal:null|{entitlementId,submittedExpiresAt}` and `renewalOutcome:null|{mode,entitlementId,revision,expiresAt}`. Preview separately supplies original current stable entitlement facts/version for renewal review; because those vary independently, renewal preview is no-store envelope rather than strong application-ETag representation. Initial preview remains unchanged.
- POST existing application `/review` for renewal additionally requires `expectedEntitlementRevision`; initial review retains its exact four-field body. Own withdrawal and current-rules acceptance retain existing contracts.
- Catalog `w07-g1` adds `server.whitelist.renew` MEMBERSHIP/SERVER_APPLICATION with owning rules/window/version/cooldown checks, total36 definitions; candidate is source only.

Participant page explicitly chooses initial or renewal using checked own candidate/current rules/version; changing action/body/target/rules clears confirmation/key. It warns pending is not extension, withdraw/reject do not shorten existing entitlement, natural expiry ends access, removal/surrender closes pending. Management shows original/current source revision and EXTENDED versus REPLACED immutable outcome; explicit reason/deadline/confirmation, no return replay/retry/storage. Escape all text; verify375px/24px/reduced-motion/keyboard/landscape and original regressions.

## Acceptance

Real PG:V26 upgrade/no seed/source ownership/append-only/deferred complete outcome; exact30d/expiry/UTC microseconds/intake/rules/member/cooldown/one-pending/receipt replay-race; before-expiry same-ID extension and after-expiry new-ID replacement without original-source rewrite; direct-extension/current-version conflicts/no halfapproval/final old-expiry-role-target-SSO deadlines; approve-reject-withdraw terminal winner; no-shortening reject/withdraw; removal/surrender close exact renewal and required audit/intent rollback; complete overlapping member demotion; cooldown union/waiver. BFF strict bodies/refs/CSRF-Origin/version/privacy/default-off; frontend checked explicit workflows/conflict/no auto replay/escaped text/mobile, full regressions/module-POM/ordinary-host-BFF isolation. Counts after execution only. Full W07/M2, bans/appeals/visitors/lifecycle/reminders/retention/real SSO-game remain owning work.

## Executed evidence —2026-10-16

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
