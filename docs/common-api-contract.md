# Common V1 API Contract — Proposal

[W09-G](w09-game-reduction-reporting-contract.md) extends202/X-Game-Execution to existing ban/archive/platform/visitor/gateway reductions while retaining original response data. Object status GETs return current-caller-guarded cumulative counts,no-store/no-ETag. Cumulative scope APPLIED is not an operation-specific receipt;unresolved prior/cascade work keeps pending. Explicit status reads never replay mutations.

Implemented W09-F reporting:[execution contract](w09-gateway-execution-command-contract.md) keeps stable entitlement details/ETags separate from dynamic execution. Ending200/202 envelope data stays the detail;X-Game-Execution reports NOT_REQUIRED/APPLIED/ENFORCEMENT_PENDING. Authorized no-store/no-ETag status uses decimal-string counts. Gateway long-poll/ACK is stateless Bearer-only and reauthenticates async redispatch;no blanket redirect/stream wrapping. Other D0 proposal items below retain their scope.

- Date: 2026-10-01
- Status: D0 review proposal; not implemented or accepted by its examples
- Implementation: envelope/error/request-ID/page-boundary/If-Match helpers now exist in the new backend, with test-only probe controllers. Persistent cursor security, UUID-v7 generation and idempotency transactions remain design work; production business routes remain denied.
- Scope: LASLOG-owned JSON business/gateway endpoints, not SSO's APIs, OIDC redirects, file streams or existing legacy endpoints

## 1. Paths and envelopes

Use `/api/v1/...` with paths preserved through the frontend/reverse proxy. The starter's `/api/auth/...` session/login/logout paths retain their own documented shape; a common envelope must not break redirect endpoints or OIDC callbacks. The legacy `code/msg/data` contract is not reused for V1.

Proposed JSON success:

```json
{"requestId":"req-example","data":{"id":"resource-example"}}
```

Proposed JSON error:

```json
{"requestId":"req-example","error":{"code":"VERSION_CONFLICT","message":"The resource changed. Refresh before retrying."}}
```

No `success=true` or numeric HTTP code is repeated in the body. Validate HTTP status and endpoint payload; 200 does not itself mean gateway ALLOW. Use application/json and UTF-8; 204 has no body. Creation returns 201 and a safe Location where appropriate. X-Request-Id correlates every response. **Versioned detail representations with a strong ETag omit the variable body requestId and use that header**, retaining `{data: ...}`; otherwise per-request metadata would change representation bytes while incorrectly claiming the same strong tag. Strong tags must also account for every changing representation variant, not just a database row number.

The server owns the request ID. It may accept a syntax/length-validated trace hint, but trace IDs do not identify a principal or confer idempotency. Errors never include stack traces, credentials, private owner identities or inaccessible resource details. Optional validation details are `fields: [{field, code, message}]`; they are field paths, not echoed request values.

## 2. Identity, identifiers, values and time

- Business principals have server-generated, non-reusable internal IDs and a unique verified `(issuer, subject)` identity. Usernames, QQ, client fingerprints and Minecraft UUIDs are never the human primary key. Login alone does not create an invited member/administrator.
- Recommend UUID v7 for newly generated persistent entity IDs, serialized as canonical hyphenated strings. Clients treat them as opaque; an ID is not authority, a chronological permission, or proof of existence. Domain APIs may retain different opaque temporary IDs with explicit field constraints. Do not reinterpret legacy IDs or official/name-derived Minecraft UUIDs as UUID v7.
- JSON field names use camelCase. Enum values and stable error keys use UPPER_SNAKE_CASE. Database naming is a separate persistence convention, not an excuse to expose table columns.
- Versions/generations potentially exceeding the JavaScript safe-integer range serialize as decimal strings. Gateway `transferSequence` and event `sequence` remain positive JSON integers bounded to `2^53-1` under their separate operation contract; reject overflow rather than rounding. Expected-version headers/values are compared exactly.
- Times use RFC 3339 UTC instants (wire suffix Z); server-derived deadlines are enforced at `now >= expiresAt`, independent of cleanup-job timing. The domain owns the deadline and retention policy; client clocks do not prolong them. No local-zone millisecond number replaces an instant silently.
- Missing versus null fields are explicit in endpoint schemas. Reject unknown mutation fields to catch client mistakes and avoid accidental privilege assignment. Display-name normalization does not change identity; precise offline names remain case-sensitive for UUID calculation.

## 3. Error taxonomy (proposed)

| HTTP | Stable code examples | Meaning |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | Malformed JSON, missing required fields, wrong primitive shape |
| 401 | `AUTHENTICATION_REQUIRED`, `SESSION_EXPIRED` | Browser/service authentication is absent or invalid |
| 403 | `ACCESS_DENIED`, `ONBOARDING_REQUIRED`, `RECENT_AUTHENTICATION_REQUIRED` | An authenticated caller lacks current authority or required entry/assurance; secret ownership details are not disclosed |
| 404 | `RESOURCE_NOT_FOUND` | Absent or not discoverable under the resource's disclosure policy |
| 409 | `VERSION_CONFLICT`, `STATE_CONFLICT`, `IDEMPOTENCY_CONFLICT`, `IDENTITY_UNAVAILABLE`, `ROUTE_CHANGED` | Valid request conflicts with authoritative lifecycle, version, operation or exclusive identity state |
| 410 | `CHALLENGE_EXPIRED`, `CHALLENGE_USED` | A temporary credential can no longer be used, only when the caller may receive this information |
| 412 | `VERSION_CONFLICT` | An HTTP If-Match precondition does not match the current representation |
| 422 | `VALIDATION_FAILED`, `UUID_SOURCE_UNSUPPORTED` | Parsed input fails a declared domain/value constraint |
| 428 | `PRECONDITION_REQUIRED` | Required optimistic-concurrency precondition is missing |
| 429 | `RATE_LIMITED` | Caller/operation rate exceeded; include Retry-After where appropriate |
| 503 | `SSO_STATE_UNAVAILABLE`, `AUTHORIZATION_STATE_UNAVAILABLE`, `PROFILE_LOOKUP_UNAVAILABLE` | A required authoritative dependency cannot currently be resolved; never grant authority |

This is a shared starting catalog, not a replacement for domain-specific reason codes. A successfully evaluated game-policy DENY uses HTTP 200 with `decision: DENY`, as the gateway contract specifies. Authentication failure, invalid JSON and backend unavailability must not masquerade as an ALLOW or policy evaluation.

Errors should be safe for their audience; status/response shape must not reveal whether another private identity is bound. Unavailable/missing resource details can use 404 according to an explicit endpoint disclosure rule. List counts/filters must not include unauthorized resources.

## 4. Pagination and filtering

Propose keyset/cursor pagination for changing collections, with `limit` default 20, maximum 100; values outside the declared range return 422 rather than silently truncate. Response data is `{items, nextCursor}`; nextCursor is null at the end. Do not require totalCount unless the domain explicitly needs and authorizes it.

Use a server-selected stable sort with an ID tie-breaker. Cursor encodes the last authorized ordering position and binds the query/filter/sort context; it is opaque and tamper-detected, never a bearer authorization. Reauthorize every page using current scope/membership and resource state. A cursor grants no stale access and does not promise snapshot consistency. Domain contracts specify allowed filters, null ordering and changes during pagination.

## 5. Optimistic concurrency

For updates/governance on a versioned resource, GET/detail returns an opaque strong ETag and a version field. Require `If-Match` for its relevant mutations. Missing required precondition is 428; a failed If-Match is 412 VERSION_CONFLICT, following [RFC 9110 sections 13.1.1 and 15.5.13](https://www.rfc-editor.org/rfc/rfc9110.html#section-13.1.1). Disallow wildcard bypass for these governance operations. An endpoint may instead define a body expectedVersion (existing gateway admin drafts), whose stale value is 409 VERSION_CONFLICT; one endpoint must not ambiguously accept two competing precondition sources.

The implemented helper accepts a well-formed list of strong/weak tags, succeeds only on a matching strong tag, rejects wildcard as insufficient for an edit, and returns INVALID_REQUEST for malformed syntax. The current `v<number>` tag helper is appropriate only when that revision uniquely identifies the stable selected representation; if related data/audience/format changes independently, use an endpoint-specific representation revision or body expectedVersion instead. Re-evaluate current authorization before any conditional response; tags are not permission.

Apply version comparison, lifecycle validation, current authorization, mutation, version increment, audit and outbox atomically where the persistence boundary supports it. Expected version is concurrency protection, not authentication. Multi-owner approvals, ballot replacement and first-binding uniqueness require their domain transactions as well; ETag alone does not model them.

## 6. Idempotency and one-time secrets

Propose mandatory Idempotency-Key for creation and non-repeatable/state-transition commands. Scope records by caller/service principal, operation and key. A normalized fingerprint includes target IDs, precondition and semantic body fields; use protected hashing/HMAC if temporary secrets appear, never store their plaintext in generic request fingerprints/logs.

Suggested general replay horizon is 24 hours,subject to explicit owning overrides/retention. It does not extend five-minute challenges/windows,the separately configured admission deadline or domain uniqueness. ADR-0035 removes Join Pass. Same key/different semantics is409 IDEMPOTENCY_CONFLICT;concurrent identical operations serialize to one commit. W09-D's transfer-order/expiry/current-authority rules override generic replay suggestions.

Authorize and resolve current disclosure before replay. An idempotent result does not restore expired permission, an ended connection, a superseded link, deleted content or a revoked allow. A completed irreversible operation remains recorded even if the response delivery fails. State-derived rejection versus original-result metadata must be specified per endpoint; do not transparently retry a high-risk command after a CSRF/step-up error.

Consume protected challenges and commit required domain/audit/delivery writes in the owning transaction. Binding replay does not create a second owner;direct admission replay cannot extend its deadline or restore reduced authority. Expired/obsolete ALLOW replay returns ADMISSION_NO_LONGER_VALID under W09-D.

W09-C challenges use single secret delivery:replay returns metadata and explicit replacement is separate. Common replay storage never preserves raw confirmation URLs,passwords or OAuth tokens. W09-D admissions contain no pass secret. The general24-hour suggestion does not extend any challenge/admission authority.

## 7. Authorization, audit and secret handling

Every owning service resolves the principal, action, authoritative scope and current restrictions; neither an ID, expected version, cursor nor idempotency record supplies business authority. Clients cannot choose issuer/subject, administrative roles, identity mode or a verified game UUID in ordinary profile/binding mutations.

Browser mutations require current session and CSRF protection. Gateway authentication is separate and cannot carry human admin authority. ADR-0023 removes V1 MFA; existing step-up gates require recent SSO password evidence. D1 defines that freshness integration; the common 403 reason does not provide authentication by itself.

Audit and delivery are business facts, not debug logs. Log request ID, stable reason, operation and minimal permitted actor/scope references; never credentials or forbidden request/response bodies. Domain audit/denial retention and field visibility remain authoritative. Notification failure cannot roll back a successful authority reduction.

## 8. Review and validation before adoption

Agree on envelope/status and ID/version compatibility with Nuxt, the gateway client and the starter's explicit exceptions. Implement schema/serialization tests for malformed types, unknown fields, safe-integer boundaries, canonical times, authorized pagination, stale versions and replay/secret redaction after D0 acceptance. Real database tests must validate concurrent idempotency/version transactions; D2/D3 still close revocation and transfer races. No standalone wire specification is a claim of implemented authorization.
