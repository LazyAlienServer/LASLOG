# Project Content Visibility

## Confirmed Boundary

- V1 supports exactly two project-content visibility modes: `MEMBER_VISIBLE` and `PROJECT_PRIVATE`.
- `MEMBER_VISIBLE` is the default.
- V1 has no anonymous-public project-content mode.
- Visibility governs reading the project profile and its published works, announcements, and polls. It does not grant project membership, a project role, poll voting eligibility, administrative authority, or server qualification.

## Member-Visible Project

- Every active platform member may discover and read the project profile and its published works, announcements, and polls.
- Project membership and server qualification are not required.
- A platform visitor requires both effective project visitor admission and an explicit, effective project-content grant.

## Project-Private Project

- Project members may discover and read the project profile and its published works, announcements, and polls.
- A platform visitor may do so only through both effective project visitor admission and an explicit, effective project-content grant.
- A platform administrator may directly discover and read the content through inherited platform authority.
- A platform administrator's read-only access is not `Platform Project Intervention` and requires neither an intervention reason nor owner notification.
- Editing project content, changing project governance, or otherwise acting on the project's behalf remains `Platform Project Intervention` and follows its reason, notification, and audit requirements.

## Visitor Project-Content Grant

- The stable visitor-grantable capability is `project.content.read`, scoped to exactly one project identifier.
- Only a platform administrator may establish, extend, shorten, or remove the grant, either through a visitor access link or by editing an individual visitor access assignment.
- The grant may remain indefinite or have an explicit expiration. Expiration and removal take effect immediately for subsequent authorization decisions.
- An effective grant permits the visitor to discover and read the project profile and eligible published content in either member-facing visibility mode only while Project Owners have enabled project visitor admission. Published announcements and polls must additionally include visitors in their own audience.
- It grants no project membership, voting eligibility, publishing or content-management authority, project role, audit access, or server qualification.
- Changing project visibility neither creates nor removes the grant or visitor admission. Disabling admission denies visitor reads without deleting assignments; a project platform suspension still overrides both, and permanent deletion leaves no project content to read.

## Visitor Admission Governance

- Visitor admission is disabled by default for every project.
- Only a Project Owner may enable or disable it. It cannot be delegated to a Project Administrator or ordinary Project Role.
- Enabling admission creates no Visitor Access Assignment and exposes nothing until Platform Administration grants a particular visitor `project.content.read` for that project.
- Disabling admission takes effect immediately for subsequent visitor reads while preserving assignments so an owner may re-enable admission later without silently extending their recorded expiration.
- Every admission change requires impact confirmation, owner notification, and audit.

## Visibility Governance

- Only a project owner may change project visibility. A project administrator cannot receive this authority.
- Changing `MEMBER_VISIBLE` to `PROJECT_PRIVATE` reduces access immediately and invalidates affected cached authorization decisions.
- Changing `PROJECT_PRIVATE` to `MEMBER_VISIBLE` requires an explicit impact confirmation because it expands the audience to every active platform member.
- Every visibility change notifies all project owners. A normal owner-initiated change does not require a reason.
- Visibility changes do not add or remove project members, project roles, or visitor grants.
- Archiving retains the project's current visibility while making the project read-only.
- A platform suspension overrides ordinary visibility for everyone except the owner and platform review audiences defined by the suspension policy.

## Audit

- Every attempted and completed visibility change creates immutable audit evidence retained for two years.
- A completed event records the actor, project identifier, previous visibility, resulting visibility, time, and request source.
- A denied or failed attempt additionally records the outcome and stable reason code without changing visibility.
- Audit evidence follows the existing audit-visibility policy and cannot be edited or manually deleted before expiry.

## Cross-Domain Effects

- Project announcements use the project's current visibility for reading.
- Project polls use the project's current visibility for reading, while voting eligibility is evaluated separately.
- Published works use the project's current visibility for reading.
- Drafts, administrative material, and audit evidence are never exposed merely because project content is member-visible.

## Still Open

- API, persistence, cache-invalidation, and acceptance-test contracts
