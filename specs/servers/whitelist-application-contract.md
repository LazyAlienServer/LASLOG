# W07-C Member initial applications, intake and withdrawal

Current retention extension: [W07-P](../platform/business-text-retention-contract.md), V36/w07-p1. Ended statements/human notes become nullable only with explicit `expiredTextFields` after owning protection/two-year expiry. Current field-mask strong tags replace the old text-bearing tag without advancing the numeric revision; applicable withdrawal If-Match binds that representation. SUBMITTED text/input validation, rule/source/decision/cooldown facts and original authority remain. Earlier slice-time evidence below historical.

- Date:2026-10-14
- Status:local member initial-submission/intake/withdrawal slice implemented and verified; review/entitlement remains owning follow-up
- [中文](../zh-CN/servers/whitelist-application-contract.md)
- User-confirmed statement maximum:2000 Unicode codepoints, required plain multiline text. No UUID/contact/attachments or server-defined questions.

## Delivered slice boundary

Current eligible platform members may explicitly submit one initial application for an ACTIVE/OPEN server after their own acceptance of its exact current rules. Submission is not approval/whitelist/game authority. Applicant-only current/history reads and explicit withdrawal are included; withdrawal imposes24 absolute hours of per-principal/server application cooldown. Terminal statement/source/identity/rules history is immutable. Member demotion atomically closes every pending member application with SYSTEM/MEMBERSHIP_REMOVAL and no new cooldown; later membership never reopens it. Platform suspension preserves pending history and blocks protected use.

Fixed Server Administrators or current platform administrators may switch ACTIVE server intake OPEN/PAUSED with reason/confirmation/strong server If-Match and current scope. OPEN requires current published rules. Ordinary intake switching does not add recent-password step-up; it creates minimal safe audit and required administrator intents. PAUSED is a specific visible application state/error, never a generic privilege refusal, and does not close pending applications or prevent owner withdrawal.

Review/approval/rejection/renewal/direct entitlement/ban/cooldown override/archive/delete/game execution remain owning immediate follow-ups. No production entitlement or ban writer exists yet; their absent delivery is explicit and no synthetic default permission/whitelist is added. Before those writers open, they must atomically enforce submitted/entitlement/ban conflicts and all delivered cleanup. SERVER visitor owner remains unavailable: this slice never grants visitor qualification or supplies a no-op last-support cleanup. No management queue/reviewer endpoint is advertised as delivered.

## Persistence and concurrency

Append V23 after preserved V1–V22. Extend intake constraint to OPEN/PAUSED with OPEN→published rules condition. Immutable initial application principal/server/accepted-rules/source/statement/time; one SUBMITTED row per principal/server, revision CAS and only SUBMITTED→WITHDRAWN/CLOSED transitions in this slice. Exact acceptance ownership is a DB FK. Unique24h submission receipts bind actor/server/key to normalized statement+rules ID/version; replay reauthorizes and returns the original historical application rather than creating another or renewing a terminal record. Reused key with different data or expired receipt conflicts.

Current SSO query outside locks→exact observation→BFF marker/sid/login/epoch→exclusive platform gate for writes/shared for reads→profile/server/application rows→audit/outbox. Submit pins current OPEN server/If-Match/current rules+own acceptance and no submitted application/current withdrawal cooldown. Recheck current prerequisites after all SQL. Withdrawal needs own exact application strong If-Match/confirmation; authorized same terminal WITHDRAWN is a no-op with the original deadline. CLOSED cannot be withdrawn or revived. Terminal cleanup and required intents/history fail atomically, independent of downstream inbox delivery.

An installed unconditional `server-applications` responsibility owner is registered for delivered pending application effects, including when HTTP is disabled. Demotion impact contains exact application IDs/revisions; closes all pending records/advances platform revision/required SYSTEM audit-intents before membership commits. Missing/changed/remaining impact fails. No domain transaction waits for remote I/O.

## API and page contract

- PUT `/api/v1/servers/{id}/intake`: `{intake:OPEN|PAUSED,reason,confirmed:true}` + server If-Match; bare updated server detail/ETag.
- GET `/api/v1/servers/{id}/applications/me`: own recent100 minimal application metadata + pending reference/cooldown/time/current intake/rules; own history remains readable after demotion without creating qualification.
- GET `/api/v1/servers/{id}/applications/{applicationId}`: own exact detail/body/immutable accepted-rule version + strong application ETag/request-ID header; other person/foreign server404.
- POST `/api/v1/servers/{id}/applications`: exactly `{statement,rulesId,rulesVersion:string,confirmed:true}` + server If-Match/Idempotency-Key; current member only in this slice, authorizes replay before returning original reference.
- POST `/api/v1/servers/{id}/applications/{applicationId}/withdraw`: `{confirmed:true}` + application If-Match; own state/no-store business response.

`server.whitelist.apply` candidate means current member path only, not complete intake/rules/cooldown/one-pending validation; `server.relationship.self.read` baseline owns only personal server relationships, no other records; `server.application_intake.manage` uses actual scoped/inherited administrator source. Explicit submit/withdraw confirmation and no automatic retry/GET mutation. Safe statement display uses Vue escaping; action/target/body/version changes invalidate checked facts/confirmation/key. Generated participant rules page includes own application submission/history/detail/withdraw; management page includes intake selection/reason.

## Executed evidence —2026-10-14

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.

## Acceptance

Real PG V22 upgrade/no seed/constraints/immutable history/receipt replay/current rule acceptance/intake/CAS/duplicate races/exact cooldown/paused withdrawal/privacy/audit-outbox rollback/finalSQL deadlines/complete demotion closure and failed cleanup rollback. BFF strict JSON/UUID/method/scope/CSRF-Origin/version/owned detail. Frontend statement codepoint limits/escaped rendering/explicit no-retry/current-body/history-terminal conflict/mobile and full regression/isolation checks. Local application commit does not prove review, entitlement, visitor or game admission.
