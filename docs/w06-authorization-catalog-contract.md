# W06-C Shared capability catalog, current-authority evaluation and explanations

Latest [W07-H](w07-ban-appeal-contract.md) locally verifies `w07-h1`/39 definitions with actual ban management/appeal review scoped paths and own appeal baseline. Candidate retains current scope/self-conflict/exact ban-appeal versions/reason-confirm/operation-specific password, never grants game access; create needs no extra password but lift/ACCEPT does. G and earlier release evidence below is historical.

Latest [W07-G](w07-renewal-contract.md) is `w07-g1`/36 definitions with own member `server.whitelist.renew` source path. Candidate preserves exact original/source revision/current rules/window/OPEN/one pending/cooldown/confirmation and all owning review/expiry effects; no identity token, explanation or pending application grants whitelist/game admission. F and earlier release evidence below is historical.

Latest [W07-F](w07-extension-cooldown-contract.md) locally verifies `w07-f1`/35 definitions, adding current scoped/inherited entitlement extension and platform-only exact cooldown ending. Extension preserves version/target/reason/confirmation/deadlines; cooldown ending additionally preserves original-login password and exact source digest. CANDIDATE remains source-only, never reusable admission or game ALLOW. E/D/C/B/A release descriptions below are historical.

Current [W07-D](w07-whitelist-review-contract.md) is `w07-d1`/30 definitions with actual fixed-scoped/platform-inherited member review. Candidate remains source-only, not target eligibility/terminal decision/game allowance. D records exact application version/selfreason/current SSO-role expiry/confirmation/atomic review-entitlement checks; earlier C/B/A releases below are historical.

Current [W07-C](w07-whitelist-application-contract.md) advances to `w07-c1`/29 definitions with actual intake management, member application source and own history/withdrawal paths. CANDIDATE remains source/path-only, preserving current-rule/intake/one-pending/cooldown/ownership/version/confirmation/operation checks and never whitelist/game admission. Earlier B/A/C totals below are historical.

Latest [W07-B](w07-rules-acceptance-contract.md) is `w07-b1`/25 definitions, adding own rule acknowledgement BASELINE/SERVER_PARTICIPANT with current participant audience and exact current-rule operation checks. It is not administration, another person's consent or whitelist/game authority. Earlier C/A releases below retain historical evidence.

Current release update: [W07-A](w07-server-management-contract.md) advances runtime/client metadata to `w07-a1`/24 definitions and adds actual server management/create/platform-role paths, including SYSTEM_ROLE inheritance and SCOPED_ASSIGNMENT. The `w06-c1`/19-definition evidence below is the historical C acceptance; CANDIDATE semantics and visitor-owner separation remain unchanged.

- Date:2026-10-14
- Status:shared catalog/platform source enforcement/path-specific explanations and BFF/Nuxt flows verified locally; actual resource domains/full authorization integration remain owning gates
- Inputs:permission matrix, W05 platform/profile/visitor contracts, W06-A/B, ADR-0003/0006/0018/0023

## Scope and meaning

Release-controlled immutable definitions are shared by actual platform/self-service enforcement, visitor-key validation, catalog presentation and explanations. Initial definitions cover profile.self.read/update, notification.self.read, authorization.self.explain; platform invitation/visitor-access/membership/suspension/administrator management and platform.authorization.explain; seven fixed visitor capabilities; planned platform.content.read/project.create membership capabilities.19 definitions, no arbitrary permission/role creation or inherited Recovery Administrator authority.

Metadata specifies stable key, source category, authoritative scope type, visitor grantability, delegation policy, implementation path and required supporting capabilities. Self/platform sources are implemented; resource keys describe the VISITOR_ASSIGNMENT path only. Member/owner/scoped-role/platform-admin inheritance for resource operations requires the actual domain's complete authorization contract and remains unavailable here. Planned definitions never produce candidate authority. Current production resource owners remain absent. No catalog entry/Token/frontend state/ID grants authority.

Public explanations use CANDIDATE, DENIED or UNAVAILABLE: CANDIDATE means current authority exists on the stated evaluatedPath, not complete command admission or reusable ALLOW. Remaining checks explicitly retain owning operation validation, current facts, confirmation/version/audit and operation-specific recent password. No other browser's password evidence is inspected; no password window is created. Poll.vote requires matching independent poll.read; server.access.qualify remains qualification only, never whitelist/game admission.

Catalog version is `w06-c1`. Fixed source categories are BASELINE/MEMBERSHIP/SYSTEM_ROLE/SCOPED_ASSIGNMENT/VISITOR_ASSIGNMENT/SERVICE_ASSIGNMENT; initial implemented paths are SELF, PLATFORM_ADMIN and VISITOR, with MEMBERSHIP_PENDING unavailable. Current19 definitions are not the complete implemented V1 permission matrix. A denied VISITOR explanation describes only that path, not an unimplemented member/owner/admin alternative. No runtime grant, delegation or inheritance rule is changed.

## API and privacy

- GET `/api/v1/authorization/capabilities`: current eligible onboarded browser; `{catalogVersion,capabilities:[{key,source,scopeType,visitorGrantable,delegable,path,implemented,ownerAvailable,requiredCapabilities,remainingChecks}]}`. Fixed definitions only, no per-user ALLOW.
- POST `/api/v1/me/authorization/explain`: exact `{capability,resourceType,resourceId:null|UUID}`. SELF null means caller's own profile; PLATFORM requires null. Resource keys receive actual resource ID/type, never client-asserted assignment scope.
- POST `/api/v1/admin/authorization/explain`: same plus known LASLOG `principalId`; current ordinary administrator under platform.authorization.explain, no SSO admin search/impersonated login. Unknown/cross-issuer/unentered targets404; target account state is queried outside locks. Success stores90-day fixed audit of the access, without request body/resource contents or credentials.

POSTs require existing exact Origin/fresh CSRF; no mutation or automatic retry. Result fields are `{catalogVersion,capability,evaluatedPath,decision,reason,sources,scopeType,scopeId,dependencies:[{kind,revision}],recheckAt,remainingChecks}`. Versions are exact decimal strings; recheckAt is at most locked SSO proof/caller login/support deadline, not grant extension. Public sources expose categories only, no assignment IDs, role/audit reasons, SSO epoch/version or another person's private text/session/password state.

Resource refusal coalesces missing/inaccessible/closed/unmatched-resource evidence as RESOURCE_ACCESS_NOT_ESTABLISHED; no private scope or resource revisions are returned on refusal. Owner absence is UNAVAILABLE, never fake DENIED or CANDIDATE. On candidate authority, actual owner derives scope/lifecycle/admission and pins resource revisions. Broad scope derives from child storage; direct keys bind exact original resource. Overlapping assignments are a union; indefinite or later support is preserved. Explanation is a point-in-time display; execution reauthorizes in its owning transaction.

Dependency kinds are PLATFORM/PROFILE plus RESOURCE/SCOPE for a positive visitor path and SUPPORT_RESOURCE/SUPPORT_SCOPE for poll.vote's independent read proof. Denied/unavailable results expose only platform/profile revisions and null scope. Frontend rejects unknown/duplicate/wrong-source definitions, delegation/visitor-grant claims, omitted execution checks, ALLOWED/allowed fields, wrong sources/scopes, unsafe integer versions and private resource dependencies on refusal. The UI marks recheckAt expiry and requires an explicit new query.

## Transactions and integration

SSO query → exact observations → initiating BFF marker/sid/login/epoch → shared platform gate → ordered caller/target profile SHARE locks → actual resource locks/assignments → optional minimal explanation audit. Recheck identity/SSO/login/resource/support after work; no remote calls inside locks, no detached cached decision. Platform/profile revisions come from actual PG facts. Actual business services keep their target/impact/last-usable/password/confirmation/version/audit/outbox checks while sharing release capability/source policy. Visitor enforcement and explanation share the same resource/admission/effective-support predicate.

Actual shared-source adopters are invitation administrator checks, own-profile read/update, notification owner checks and visitor-management administrator checks. VisitorCapability initialization validates its seven keys/scope against the shared immutable definitions; assignment/invitation validation therefore cannot silently diverge from the catalog. Other governance/recovery services retain their existing complete owning checks, with no blanket replacement of business policy.

No migration/seed is needed: reuse V1–V20 and existing mappers/facts. New routes follow explicit onboarding/BFF activation; ordinary artifact stays denied. No new role definitions/assignments, domain resources, general member/admin resource evaluator, caches, persistent decision receipts or game ACK.

## UI and acceptance

Workspace provides explicit catalog loading and own explanation; ordinary administrator may explicitly select known target. Draft/target/capability/resource changes clear results; failure/lost session/unmount cannot apply late output. Planned/unavailable definitions disclose availability; labels distinguish candidate authority from complete execution. No auto-execution/reauthentication/retry/storage. Resource dependencies and long references wrap at375px/large text; accessible labels/status/errors and keyboard controls reuse current styles.

Verify catalog/source/scope/unknown-key invariants, actual platform enforcement, no fixture/identity/Recovery grants, self ownership, administrator other-target authorization/privacy, missing resources/admission/poll dependency, expiry/overlap/reduction, strong revision/freshness after waits, audit rollback and no personal-text disclosure. Verify strict BFF JSON/Origin/CSRF/default-deny and frontend DTO/no ALLOW/draft invalidation/failure/mobile. Real resource domains/scoped roles/eligibility/member baseline, live SSO/TLS/game and whole lifecycle remain owning gates.

## Executed evidence —2026-10-14

**276 normal +105 SDK +82 BFF +7 host =470 tests, zero failures/errors/skips**, including401 PostgreSQL and6 Linux native cases. C adds4 catalog/source JVM,12 PG explanation/policy cases and5 BFF PG cases over B449. Full ordinary/host/SDK/BFF, POM-only SDK/BFF and opt-in BFF bootJar pass with unchanged pinned SDK/hash/versions/locks. No migration or schema/data/role seed was added; applied V1–V20 are unchanged.

PG cases cover current definitions/no seeded authority/private-text absence, real admin/member/self ownership, own/other caller authorization, known-target/audit retention, target denial preserving inspector login, identical missing/closed/unmatched refusal, authoritative child-to-parent scope, independent poll.read before vote and complete proof revisions, overlapping later support/revoke/expiry, missing owner/qualification-not-game, actual platform-gate reduction wait, profile-row wait crossing SSO freshness and required audit failure rollback. BFF verifies strict exact JSON/coercion refusal/CSRF/Origin, onboarding/default deny, current ordinary admin, other private/session evidence absence, unavailable resource and password gate preservation, and suspended requester refusal.

Frontend lint/Stylelint/typecheck/static generation, **55 unit +54 browser/HTTP** pass;3 new DTO and4 browser cases cover exact immutable metadata, no reusable ALLOW/omitted checks/unsafe revisions/private-resource facts, explicit read-only requests/no business execution, target/draft invalidation, dependency failure/no retry and375px/24px text/reduced-motion/keyboard details. The design review reused existing semantic tokens/controls; no new external fonts/assets or runtime dependency was introduced. The published Nuxt Windows cache-driver warning remains the existing static-generation observation; built loading passes.

Reproduce Java21/Docker build/hostToolJar/verifyHostTool/verifySsoSessionAdapters/verifySsoBffRuntime, POM-only SDK/BFF and separate opt-in BFF bootJar; frontend README commands apply. Next owning work is real server/resource authorization and its operation contracts; a general multi-domain member/owner/scoped-role/service evaluator, revision-aware cache, complete lifecycle/live SSO/TLS/game remain open. This local slice does not claim full W06/M1/live completion.
