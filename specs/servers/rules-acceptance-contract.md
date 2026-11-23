# W07-B Server participant preview and own rule acceptance

- Date:2026-10-14
- Status:local member-preview/own-acceptance slice implemented and verified; full qualification/whitelist remains owning follow-up
- English/Chinese pair:[中文](../zh-CN/servers/rules-acceptance-contract.md)
- Inputs:[W07-A](server-management-contract.md), [whitelist](whitelist-management.md), [permission matrix](../platform/permission-matrix.md), [visitor assignment hooks](../platform/visitor-assignment-contract.md)

## Delivered local slice

Participant-facing server presentation/current plain rules and explicit own version-bound acceptance, before application/entitlement operations. The existing management API remains management-scoped. User confirmed the participant audience as current members plus independently qualified visitors; this slice delivers current member preview/acceptance. Visitor support remains unavailable until its complete resource owner is delivered, rather than widening the chosen audience to all visitors.

Current confirmed prerequisites remain separate: current SSO identity/account eligibility and initiating local login, existing nonsuspended/nonterminal LASLOG profile, current resource lifecycle and the owning participant audience. A member may later apply to an OPEN server; a visitor additionally needs an independent effective server.access.qualify assignment. Reading or accepting rules grants neither visitor assignment, membership, administrator authority, whitelist entitlement nor gameplay access.

The SERVER VisitorResourceOwner remains unavailable in this slice until the complete delivered qualification/content/entitlement reduction hooks and relevant execution contract exist. Do not enable it by supplying a no-op cleanup, a fixture or arbitrary resource UUID. Participant presentation must not advertise visitor/content/game admission merely because a server configuration exists.

## Persistence and transaction invariants

Append V22 after preserved V1–V21; no resource/role/acceptance seed. Persist immutable own acceptance keyed by actual principal/server/rule revision with server-rule ownership constraints, original acceptance time and source. Acceptance is a historical acknowledgement of one exact immutable body, not a reusable authorization proof.

Query SSO outside locks, then exact observation/BFF login/epoch/platform gate/current principal and actual server/current rule revision. Explicit confirmation must bind the checked rules ID/version and strong server If-Match. A missing, stale, foreign, replaced or unpublished revision cannot be accepted as current. Identical current acceptance reauthorizes and returns the original acknowledgement without renewing it or adding duplicates. Recheck all current prerequisites after required SQL before commit.

Resource detail has only stable resource facts and a strong ETag, with request ID in the header. Per-person current-acceptance state is a separate no-store business response, never embedded in a shared resource ETag. Own acceptance endpoints accept no principal/actor/role/visitor/whitelist claims. Historical acknowledgement alone cannot reopen ended relationships or bypass current account, membership, visitor, lifecycle, ban or cooldown checks.

Successful acceptance and necessary minimal audit/in-app intent commit atomically; no body text or credentials enter audit. Plain rules remain escaped; links keep W07-A HTTPS rules. Normal self acknowledgement does not add a recent-password requirement. No GET/login/password return/refresh auto-accepts or automatically continues an application.

## Confirmed decisions —2026-10-14

1. Participant preview audience is current members and independently qualified visitors. This determines presentation only, not application eligibility. There is no administrator-only bypass of member/visitor participant audience.
2. Replacement rule text is required only for future application/renewal/member-invitation attached entitlement confirmation; publishing it alone does not remove, suspend or change existing whitelist access. Immutable acceptances/application records retain their original versions. Rules are plain server-authored text, not executable game behavior or automatic violation detection.

This local slice supplies only current acknowledgement facts, not application/admission checks or whitelist data. Any later workflow must apply these confirmed version semantics together with its own authority/lifecycle constraints. English/Chinese domain, permission and ADR records track the same decisions.

## API and UI contract

- GET `/api/v1/servers/available`: own participant-scoped bounded100 `{qualificationOwnerAvailable,items:[{serverId,name,revision}]}`. Current members see active servers; unavailable visitor owner produces an explicitly empty list for visitors. Unentered/suspended/terminal identities remain protected-route refusal.
- GET `/api/v1/servers/{id}/preview`: bare stable presentation/current-rules/link resource and strong server ETag/no-store/request-ID header. No role/principal/acceptance or permission fields are embedded; missing/inaccessible/nonactive detail is404.
- GET `/api/v1/servers/{id}/rule-acceptance`: own no-store envelope `{serverId,rulesId:null|UUID,rulesVersion,acceptedAt:null|UTC}` for the current rule. `rulesVersion=0/rulesId=null/acceptedAt=null` means unpublished, not automatically accepted. Replacement rules return their new reference with no acceptedAt while old rows remain immutable.
- POST same rule-acceptance path: exactly `{rulesId,rulesVersion:decimal-string,confirmed:true}` plus checked strong If-Match. Current rules must exist and match actual server ownership/ID/version. Missing If-Match428, stale/weak/wildcard412, foreign/replaced rule409; no caller-supplied principal. Recent password is not required for ordinary own acknowledgement.

V22 adds only immutable acceptance storage/ownership reference, no domain/role grant. New `server.rules.self.accept` BASELINE/SERVER_PARTICIPANT capability means own consent within current participant audience, never server management or whitelist/game admission. Catalog `w07-b1` has25 definitions; CANDIDATE retains CURRENT_RULES_VERSION/confirmation/operation guards and no platform-admin inherited consent for someone else. Participant source policy is shared by endpoint and explanation. Minimal safe SERVER_RULES_ACCEPTED inbox notice and two-year success audit are required atomically; denied/unavailable mutation attempts have90-day evidence without rule body text.

`/server-rules` is a separate static page linked from the workspace. Reads never accept; explicit checkbox and submit bind inspected current rules ID/version/ETag. Reading preview and own status with different rule versions is refused, and publication between reads and submit causes a conflict requiring fresh inspection. Already accepted records show original time and no fresh submit. Selection/session/end/error clears checked facts and confirmation; no storage/retry/auto application. Rules render escaped and links use HTTPS/noopener/noreferrer. Only fixed login return `/server-rules` is added; no new password-return slot or assurance window is needed.

## Acceptance

Real PG V21 upgrade/no seed/ownership/append-only/unique acknowledgement, current-user audience and cross-user/server negatives, strict current version/CAS/no-op, concurrent acceptance versus publication and platform reductions, post-SQL SSO/resource deadlines, required audit/intent rollback and historical nonrevival. BFF canonical references/types/Origin/CSRF/strong ETags and explicit actor-free input. Frontend actual participant page/escaped text/current-version confirmation/draft invalidation/no auto retry/storage/375px-large text-keyboard, then full existing regressions and artifact isolation.

## Executed evidence —2026-10-14

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
