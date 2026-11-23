# W05-G Scoped Visitor Assignment Foundation

[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md) adds revoke/expiry-change202 pending and manager/exact-holder execution GET. The cumulative holder/server scope includes cascade entitlement commands and global END,not only the assignment's direct trigger. Independent remaining support does not create a false last-support disconnect. Actual last-qualification active gameplay closure passes;existing qualification/password/source policy remains.

- Date: 2026-10-13
- Status: V16 assignment governance, owner adapter/gate, expiry worker and BFF/UI verified locally; W05-H now supplies invitation snapshots, actual resource domains remain open
- Rules: [visitor catalog](permission-matrix.md#visitor-capability-catalog), [ADR-0018](../adr/0018-require-two-sided-visitor-content-authorization.md), [onboarding](platform-onboarding.md)

## Scope

W07-I (2026-10-17) supersedes the all-domains-absent boundary of this historical foundation. A real SERVER owner now supports only `server.access.qualify`, with required local entitlement/application reductions and explicit no-game-ACK boundary. Capability-specific availability keeps `server.content.read` and other absent content domains unavailable. See the [current qualification contract](../servers/visitor-qualification-contract.md).

This slice supplies individually governed Visitor Access Assignments and an internal resource-owned gate. It does not create server/project/work/announcement/poll resources. Those domains are absent, so production catalog reports all owner types unavailable and mutations cannot authorize arbitrary UUIDs. Future modules register their scope type through migration and supply an exact matching `VisitorResourceOwner`; missing/duplicate/unregistered owners fail closed.

The release catalog is exactly seven existing keys: server.content.read→SERVER; project.content.read→PROJECT; work.read→WORK; announcement.read→ANNOUNCEMENT; poll.read/poll.vote→POLL; server.access.qualify→SERVER. No wildcard, arbitrary key, ordinary role, admin/entry or membership grant is permitted. One assignment has immutable principal/capability/scope and independent optional expiry; multiple assignments may overlap and their effective support is a union. Null expiry means indefinite. Expired/revoked records are terminal and cannot be renewed; a new record does not revive prior ended entitlements. Member promotion/demotion preserves independent visitor assignments, platform suspension overrides use. Capability record alone never means resource admission/whitelist/voting eligibility.

## API and governance

- GET `/api/v1/visitor-capabilities`: current ordinary administrator only, seven entries `{key,scopeType,ownerAvailable}`.
- GET `/api/v1/admin/visitor-assignments/targets/{principalId}`: known nonterminal profile's issuer/subject/principalId, bounded100 assignment metadata and platform revision. No SSO search/unentered admission.
- POST `/api/v1/admin/visitor-assignments`: `{principalId,capability,scopeId,expiresAt:null|UTC,reason,confirmed:true,expectedRevision}`; current ordinary admin/recent initiating-session password and exact platform revision.
- PUT `/api/v1/admin/visitor-assignments/{id}`: `{expiresAt,reason,confirmed:true,expectedRevision}` for explicit extend/shorten; scope/capability/recipient never change.
- POST `/api/v1/admin/visitor-assignments/{id}/revoke`: `{reason,confirmed:true,expectedRevision}`; authorized already-revoked no-op, cannot revive terminal records.
- GET `/api/v1/me/visitor-assignments`: existing own profile only, bounded100 minimal `{id,capability,scopeType,scopeId,state,expiresAt,revision,ownerAvailable}`. ACTIVE here means assignment time/state only, not a resource ALLOW.

Mutation has current actor SSO/login/epoch/profile/admin and recent password, reason1–512/no controls/confirmation/no automatic retry. Establishment additionally requires current eligible target SSO/nonterminal/nonsuspended profile. Management checks actual assignable scope through its installed owner, not request-supplied type or UUID. Lifetime has no invented default/max; finite UTC deadline must be future at commit and never before createdAt. Revision is exact decimal string; stale platform state412 requires fresh inspection. Catalog availability is presentation, not authorization. Endpoint scope derives from catalog and resource-owning storage; no request flag can claim content admission.

## Transactions, resource gate and expiry

SSO query outside DB locks→exact observations→BFF marker/sid/login/epoch/password→exclusive platform gate→assignment/actual owner scope→assignment change/revision/history/success audit/notification. Rows, owner reduction participants, gate revision, two-year management evidence and safe recipient/admin outbox intents commit atomically. Failed mutations separately audit90days. Limit100 records per principal is explicit local operational bound; complete paging/retention arrives before expanding it.

V16 explicitly distinguishes HUMAN versus SYSTEM platform audit actors. Existing human evidence keeps its immutable subject; expiry has SYSTEM with null actor subject, never impersonates a recipient or fabricates an SSO account. The DB constrains these two shapes. Worker authority is internal expiration only, not a browser/service business permission. Terminal rows and append-only assignment-change evidence preserve distinct administrative removal versus expiration.

`withVisitorAccess(actor,resourceType,resourceId,capability,operation)` joins current identity transaction and a shared platform gate, asks the actual resource owner to derive the authoritative assignment scope and current lifecycle/visitor-admission facts, then requires effective assignment support. It executes the owning operation in that same transaction and rechecks resource/assignment deadlines afterward; it is not a reusable ALLOW token. Content needs owner visitor admission AND a matching assignment; poll.vote also separately requires poll.read on the same poll. server.access.qualify has no content-admission requirement but is never a gameplay entitlement. Owners must take actual storage locks for lifecycle/admission, follow the shared platform lock graph and perform no remote I/O.

Actual resource and assignment-scope owners must both be installed. Direct work/announcement/poll/server-qualification keys require the exact original resource/type; broad server/project content scopes are derived by the actual child owner. Its admission must include all relevant parent/child audience conditions and other current restrictions; an assignment cannot override them. Management receives an existing/tombstoned scope from the owner; closed/deleted scopes may be nonassignable but must remain resolvable for governed reduction/history reconciliation before cleanup. The gate is a visitor-assignment path only, never a general member/admin authorization evaluator.

Time expiry is denied at now>=expiresAt independently of a job. Bounded local reconciliation materializes EXPIRED under the exclusive gate and calls the owning scope's atomic `assignmentsChanged` hook before reporting effects. Management first reconciles due support for that recipient/scope before any new grant, preventing later grants from reviving an old visitor entitlement. Overlapping effective support is passed to the owner after each change; server owners must end the last-supported entitlement as VISITOR_ACCESS_ENDED and implement physical enforcement/ACK before their feature claims success. Missing owner never becomes silent successful cleanup. Automatic scheduling uses a separate finite one-thread worker with externally configured BFF interval/batch, and cannot delay security revocation work.

The current hook/200 response proves local assignment and local owner-effect commit only. It is not a gateway ACK or proof of physical disconnection. Before a real server/game owner is enabled, W07/W09 must close the reviewed reduction/execution receipt protocol, adapt mutation responses for pending enforcement where needed and verify it live. No transaction waits for gateway HTTP and no proposed cross-system protocol is silently approved by this foundation. End-to-end game expiry/termination cannot be inferred from the worker tick.

## UI and remaining work

Admin panel lists capabilities/installed availability, explicitly checks known target, creates by one scoped key/resource ID/optional UTC expiry, and explicitly changes/revokes by reference/revision/reason/confirmation. Own panel states that recorded grants are not resource permissions or Minecraft access. No unavailable domain selector is enabled and no fake resources are seeded. Failed/conflicting operations clear checked facts and require new query; exact versions/deadlines remain authoritative on the server. No secret, role or persistent browser credential is added.

[W05-H](scoped-invitation-contract.md) now supplies sealed scoped invitation snapshots and atomic redemption using these independent assignments and owner hooks. Production scoped issuance remains unavailable until actual owners exist. Actual resource domains, content audience/page/API enforcement, server entitlements/game execution, full-history paging/retention/lifecycle and real SSO/TLS remain owning gates. Test-only PostgreSQL owner fixtures prove protocol/concurrency/rollback, never production resource availability. The G evidence below is historical; H records current combined totals.

## Executed evidence — 2026-10-13

See the [stage implementation record](../implementation/platform/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
