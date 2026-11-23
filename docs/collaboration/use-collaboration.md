# Use collaboration features through the API

[简体中文](../zh-CN/collaboration/use-collaboration.md)

Projects, works, announcements and polls have backend APIs but **no collaboration workflow pages in the current web app**. A notification, visitor assignment or permission diagnostic is not a project browser, editor or ballot form. This guide is for participants and authorized resource managers working through an approved API client or with the operator of an instance that exposes the relevant backend.

## Before you begin

Use your own current LAS LOG login. Use the immutable ID of the project, work, announcement or poll, not a display name. Start by reading the resource (and its authority or governance view where provided). Membership, ownership, visitor grants, visibility and the resource lifecycle are separate checks. For writes, use the route's browser-session protections, current revision, explicit confirmation, reason, recent same-login password evidence or idempotency key where required. Don't put passwords or secrets in API payloads; password verification belongs to SSO.

## Choose the workflow

- [Manage projects](manage-projects.md): create a project, invite members, and check visibility and governance.
- [Publish works and manage files](publish-works.md): prepare content, attach private inventory files, and verify publication.
- [Publish and acknowledge announcements](publish-announcements.md): publish an exact revision and check acknowledgement.
- [Run polls and cast ballots](run-polls.md): prepare a poll, check voter eligibility, and verify ballots or results.

Platform interventions and sensitive-content investigations are separate, audited API paths, not a substitute for ordinary resource authority. Never use an intervention to work around a normal refusal.

## If a step fails

- **Not visible or refused:** Check your login, exact resource scope, eligibility and lifecycle. Do not infer existence or try other IDs from a safe not-found response.
- **Revision or state conflict:** Read again, compare the new state to your intent and confirm an updated action explicitly. Do not replay a stale mutation just because you refreshed or reauthenticated.
- **Response lost:** Use the domain's operation lookup where provided and the original operation key, or read the owning resource before deciding what to do. Do not start a second change just to see whether the first succeeded.

For membership and visitor grant administration, see [Platform governance](../administration/platform-governance.md).

## Related specifications

- [Project management](../../specs/collaboration/project-management.md) and [project visibility](../../specs/collaboration/project-visibility.md)
- [Work management](../../specs/collaboration/work-management.md)
- [Announcement management](../../specs/collaboration/announcement-management.md)
- [Poll management](../../specs/collaboration/poll-management.md)
