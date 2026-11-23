# W07-D Member application review and independent entitlements

Current [W07-P](../platform/business-text-retention-contract.md) governs human-note/application expiry using the exact result source and pending renewal dependencies. Initial preview shares the current field-mask strong tag; renewal preview remains a varying no-store envelope. Historical/repeated review responses redact eligible text, preserve decision/reviewer/result references and fixed SYSTEM rejection codes, and never reopen/regrant. Earlier non-null text/purge-pending descriptions are superseded for eligible expiry only.

- Date:2026-10-14
- Status:local member-review/independent-entitlement slice implemented and verified; full W07 remains owning follow-up
- [中文](../zh-CN/servers/whitelist-review-contract.md)
- Inputs:whitelist-management, W07-A/B/C, permission matrix, ADR-0003/0006/0011/0023

## Slice

Current usable fixed Server Administrator for the exact server or ordinary Platform Administrator may inspect its pending member applications and explicitly APPROVE/REJECT one. PAUSED intake does not prevent review. Server must remain ACTIVE; actor SSO/login/epoch/profile/role and optional role expiry are rechecked after SQL. Ordinary review introduces no additional recent-password gate. Reason/note uses existing governance bound512 characters/no control text: rejection and self-approval require a nonblank reason; other approval may leave note null. The applicant may read reviewer principal reference/time/note/self-review/result and separately read own entitlement history.

Approval additionally queries exact known applicant SSO outside locks and checks the current eligible nonsuspended/nonterminal platform member under the command transaction. It atomically terminalizes the application and creates an independent entitlement sourced from that application, indefinite by default or with an explicit future microsecond UTC deadline. Existing effective entitlement prevents another initial application or duplicate grant. Expired stored ACTIVE rows reconcile to terminal before a new approved grant, never revive. Application-approved history survives entitlement expiry or member demotion.

First terminal transition wins. A concurrently stale reviewer receives the already-processed immutable outcome rather than overwriting it; no repeated review changes reviewer/note/expiry or reissues an ended entitlement. Withdrawal/closure wins equally. Rejection creates no entitlement and blocks new same-server applications for7 absolute days from terminal decision, combined with any later existing withdrawal cooldown. Publishing new rules does not invalidate the original accepted-rule snapshot or existing pending application; new application/renewal uses current rules per the confirmed policy.

This slice has no direct grant/renewal/extension/administrative removal/surrender/ban/appeal/archive-delete endpoint, and no visitor entitlement or gateway consumer. Member entitlements are local durable records, not gameplay ALLOW. No registered live connection or gateway credential exists; no physical ACK is fabricated. Before any game admission/source is enabled, the owning registration/reduction execution contract must consume these scope revisions and expiry fences. Later correction of an erroneous approval requires entitlement termination, not rewriting its terminal review; that governance is the immediate follow-up.

## Storage, locks and effects

Append V24 after preserved V1–V23. Extend permitted application states/transitions with immutable APPROVED/REJECTED and safe end codes. Separate append-only review note/reviewer/source facts and independent unique application/principal/server entitlement ownership. Entitlement state ACTIVE→EXPIRED/MEMBERSHIP_REMOVAL is terminal, with immutable expiry/source/identity and revision CAS. Required entitlement change evidence, safe application/entitlement audit and in-app intents share transaction; failures roll back all facts. No statement or review note is copied into generic platform audit.

SSO outside locks→exact evidence→BFF/login/epoch→shared read or exclusive write platform gate→server/current actor role/profile→application/target profile→entitlement/review/audit-intents→final source/time/target recheck. Positive source explanations still retain concrete target/statement/state/version/expiry/confirmation checks. Dedicated unconditional server-entitlements cleanup owner registers even with HTTP disabled; member demotion ends every member-held ACTIVE entitlement (due rows EXPIRED, others MEMBERSHIP_REMOVAL), advances entitlement/server/platform revisions and commits history/intents before success. Required cleanup failure rolls back membership, pending applications, roles and entitlements. Bounded independent SYSTEM expiry worker does not replace direct now>=expiry refusal and cannot delay security token work.

## API/UI

- GET `/api/v1/servers/{server}/applications/review-queue`: management-scoped oldest100 pending minimal references and a server-derived selfReview marker, no statement text or other-server data. The marker is page guidance; the command derives self-review again from actual principal facts.
- GET `/api/v1/servers/{server}/applications/{application}/review-preview`: actual management projection of application/statement/original rules/applicant principal/review, stable strong application ETag/no-store/request-ID header.
- POST same application `/review`: strict `{decision:APPROVE|REJECT,note:null|string,expiresAt:null|UTC,confirmed:true}` + application If-Match. REJECT requires expiresAt null; no actor/principal/entitlement claims. Missing version428, malformed400, changed pending version412; already-terminal exact projection is read-only processed result after current management authorization.
- GET `/api/v1/servers/{server}/entitlements/me`: own bounded recent100 records with runtime expired state and absolute deadlines; no reusable effective/game permission, no other-person targeting.
- Existing own application detail adds an optional immutable review projection; no variable requestId/current entitlement state enters its strong ETag.

`server.whitelist_application.review` is actual fixed scoped/inherited administration, no separate reviewer role. Management page explicitly inspects case/version, chooses decision/deadline/note and confirms; changing action/target/body clears confirmation, errors require reinspection/no retry. Own page renders escaped result/note and separate entitlement lifecycle, distinguishing rejection cooldown, approval history and current record expiry. Current SSO/account/lifecycle eligibility is still independently enforced. Plain text/HTTPS/native controls/375px large text/reduced motion/keyboard tests accompany the slice.

## Verification

Catalog release is `w07-d1`/30 definitions. Review CANDIDATE supplies the actual management source, not preauthorized target eligibility or another user's consent. Own overview adds activeEntitlementId as a time-bounded local-record reference blocking another initial submission, not a game allow. Variable entitlement state stays in separate no-store history; application detail adds immutable review for APPROVED/REJECTED and null for other states. It includes neither current entitlement state nor varying requestId/identity presentation in its strong ETag.

PG V23 upgrade/no seed/ownership/append-only/approved-source integrity, current source/cross-server/role-expiry/target current SSO/member/suspension, self-review reason, optional expiry/default lifetime, PAUSED review, first-terminal approve-reject-withdraw races, historical replay nonrevival,7d boundary/no approval-body rewrite, existing entitlement submit barrier, pre-new-grant due reconciliation, bounded SYSTEM expiry/demotion/multiple cleanup rollback, mandatory no-row intents/audit and final SQL deadlines. Strict BFF input/method/Origin/CSRF/ETags/privacy, frontend explicit escaped review/own-history/expiry/conflict/mobile and full regressions/artifact isolation. Local evidence never claims real SSO/TLS/game execution or complete W07/M2.

## Executed evidence —2026-10-15

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
