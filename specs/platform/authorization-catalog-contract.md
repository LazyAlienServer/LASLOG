# Shared capability catalog and authority explanations

[简体中文](../zh-CN/platform/authorization-catalog-contract.md) · [Permission matrix](permission-matrix.md) · [Stage history](../implementation/platform/history-through-v70.md)

## Scope and meaning

The backend [capability definitions](../../back-end/laslog-server/src/main/java/org/las/log/authorization/CapabilityCatalog.java) own stable keys, source and scope, visitor grantability, delegation, implementation path, dependencies and remaining checks. The permission matrix and owning domain contracts establish who may act. Wired paths include browser-self and platform controls, managed-server paths, project and work paths, and visitor keys for their respective owners. A grantable visitor key, an implemented definition, and a currently available owner are distinct.

`implemented: false` is an unavailable definition (for example `platform.content.read`), not a denied user. Runtime `ownerAvailable` also depends on owning resources and configuration. For example, scoped `server.session.end` is an implemented `SERVER_ADMIN` definition whose owner is unavailable when its backend switch is off. Read-only source investigation has its separate feature gate; neither opt-in establishes provider acceptance. Catalog metadata, a token, a UI control or a resource ID never grants authority.

Public explanations use CANDIDATE, DENIED or UNAVAILABLE: CANDIDATE means current authority exists on the stated evaluatedPath, not complete command admission or reusable ALLOW. Remaining checks explicitly retain owning operation validation, current facts, confirmation/version/audit and operation-specific recent password. No other browser's password evidence is inspected; no password window is created. Poll.vote requires matching independent poll.read; server.access.qualify remains qualification only, never whitelist/game admission.

Both responses carry numeric `protocolVersion: 1` and a lowercase SHA-256 `catalogRevision`. The backend computes it once from immutable definitions sorted by key, using length-prefixed UTF-8 fields and sorted dependency/check sets. It covers key, source, scope, visitor grantability, delegation, path, implementation and both sets. Runtime `ownerAvailable`, callers, time and resource decisions are not hashed. The digest is a correlation stamp, not authority or a signature over untrusted responses.

## API and privacy

- GET `/api/v1/authorization/capabilities`: current eligible onboarded browser; `{protocolVersion,catalogRevision,capabilities:[{key,source,scopeType,visitorGrantable,delegable,path,implemented,ownerAvailable,requiredCapabilities,remainingChecks}]}`. Fixed definitions only, no per-user ALLOW.
- POST `/api/v1/me/authorization/explain`: exact `{capability,resourceType,resourceId:null|UUID}`. SELF null means caller's own profile; PLATFORM requires null. Resource keys receive actual resource ID/type, never client-asserted assignment scope.
- POST `/api/v1/admin/authorization/explain`: same plus known LASLOG `principalId`; current ordinary administrator under platform.authorization.explain, no SSO admin search/impersonated login. Unknown/cross-issuer/unentered targets404; target account state is queried outside locks. Success stores90-day fixed audit of the access, without request body/resource contents or credentials.

POSTs require existing exact Origin/fresh CSRF; no mutation or automatic retry. Result fields are `{protocolVersion,catalogRevision,capability,evaluatedPath,decision,reason,sources,scopeType,scopeId,dependencies:[{kind,revision}],recheckAt,remainingChecks}`. Versions are exact decimal strings; recheckAt is at most locked SSO proof/caller login/support deadline, not grant extension. Public sources expose categories only, no assignment IDs, role/audit reasons, SSO epoch/version or another person's private text/session/password state.

Resource refusal coalesces missing/inaccessible/closed/unmatched-resource evidence as RESOURCE_ACCESS_NOT_ESTABLISHED; no private scope or resource revisions are returned on refusal. Owner absence is UNAVAILABLE, never fake DENIED or CANDIDATE. On candidate authority, actual owner derives scope/lifecycle/admission and pins resource revisions. Broad scope derives from child storage; direct keys bind exact original resource. Overlapping assignments are a union; indefinite or later support is preserved. Explanation is a point-in-time display; execution reauthorizes in its owning transaction.

Dependencies include PLATFORM and PROFILE. Owning domains add exact resource/scope revisions for candidates, including independent SUPPORT_RESOURCE and SUPPORT_SCOPE for `poll.vote`. A refusal must not expose private scope or resource revisions. A client must not invent `ALLOWED`, claim unsupported source/scope, use unsafe numeric revisions or reuse a candidate past `recheckAt`.

## Transactions and integration

SSO query → exact observations → initiating BFF marker/sid/login/epoch → shared platform gate → ordered caller/target profile SHARE locks → actual resource locks/assignments → optional minimal explanation audit. Recheck identity/SSO/login/resource/support after work; no remote calls inside locks, no detached cached decision. Platform/profile revisions come from actual PG facts. Actual business services keep their target/impact/last-usable/password/confirmation/version/audit/outbox checks while sharing release capability/source policy. Visitor enforcement and explanation share the same resource/admission/effective-support predicate.

Visitor assignment and invitation validation share the immutable definitions. Actual domain services retain their own complete policies; there is no arbitrary permission creation, Recovery Administrator inheritance, generic authorization cache, reusable decision receipt or game ACK. Browser routes depend on explicit BFF/onboarding activation rather than application packaging alone.

## UI and acceptance

Explanations must match the checked catalog protocol/revision, selected definition and request. The client validates all row structures but does not display or query unknown additive capabilities. Supported keys cannot change source, path, scope or mandatory checks silently. Candidates must match owner availability, request scope and exact path-specific revision evidence; refusals do not disclose private scopes. Conflicting known rows, mismatched versions and explanations fail closed. The user may explicitly reload the catalog; there is no automatic requery or execution. The old `catalogVersion` is not a compatibility contract.

Acceptance requires checking scope/source invariants, absence of token/fixture/Recovery grants, outsider privacy, visitor admission and poll dependencies, deadline/overlap/reduction and late responses, audit rollback, precise Origin/CSRF and default denial, and usable fail-closed UI. Domain mutations and target-environment acceptance remain independent.

## Executed evidence —2026-10-14

See the [stage implementation record](../implementation/platform/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
