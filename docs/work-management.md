# Work Management

## Confirmed Ownership Boundary

- A work has exactly one ownership scope: `PERSONAL` or `PROJECT`.
- A personal work belongs directly to one LAS LOG authorization principal and does not require a project.
- A project work belongs to exactly one project and follows that project's governance, visibility, archive, suspension, and permanent-deletion rules.
- Authorship and contribution attribution are separate from ownership. Multiple contributors do not create multiple owners.
- Deleting or removing a contributor does not delete a project-owned work.

## Account-Lifecycle Boundary

- SSO account deactivation and SSO account deletion pending are reversible restrictions. Personal works and their attachments remain stored, retain their current visibility, and cannot be managed by the restricted owner.
- Cancellation or reactivation makes those unchanged works manageable again after a new valid login; it does not create restored copies or new work identifiers.
- Confirmed permanent SSO account deletion permanently removes every personal work owned by that principal together with its attachments.
- The deleted principal acts as the deletion root for personal works. The deletion-suppression ledger prevents those works and attachments from being revived by historical recovery, while the account-deletion audit supplies the minimal evidence for their removal.
- Project works are shared business content and are not deleted when an author or contributor's account is permanently deleted.

## Attribution After Principal Deletion

- Authorship and contribution relationships on retained project works remain in their original positions.
- Username, display name, avatar, QQ identifier, and other removed profile fields are not retained as attribution snapshots.
- User-facing attribution for the deleted principal becomes `已删除用户` and resolves only to the minimal deleted-principal representation.
- This substitution changes presentation, not the historical authorship or contribution relationship.

## Personal-Work Visibility

- A personal-work draft is readable only by its owner and platform administrators.
- A published personal work has one of two visibility modes: `MEMBER_VISIBLE` or `PRIVATE`.
- `MEMBER_VISIBLE` is the default on first publication and permits every active platform member to discover and read the work.
- `PRIVATE` permits discovery and reading only by the owner, platform administrators, and visitors satisfying both the work's visitor-admission gate and a separately defined effective grant.
- A platform administrator may directly read a draft or private personal work through inherited platform authority. Read-only access alone requires no intervention reason or owner notification; editing or disposition on the owner's behalf is a separate audited administrative action.
- V1 provides no anonymous-public personal-work mode.
- A visitor receives no personal-work visibility merely by being a visitor. Visitor access requires both owner-enabled visitor admission for the work and an explicit visitor-grantable assignment.
- Changing visibility grants no management, publishing, voting, project, or server authority.
- A project work does not use personal-work visibility; drafts follow project management authority and published works follow the owning project's current content visibility.

## Visitor Personal-Work Grant

- The stable visitor-grantable capability is `work.read`, scoped to exactly one personal-work identifier.
- Only a platform administrator may establish, extend, shorten, or remove the grant, either through a visitor access link or by editing an individual visitor access assignment.
- Only the Personal Work owner may enable or disable visitor admission for that work. Admission is disabled by default and cannot be enabled by a visitor grant alone.
- One visitor access link may contain grants for multiple existing works; redemption creates one independently governed assignment per work.
- The grant may remain indefinite or have an explicit expiration. Expiration and removal take effect immediately for subsequent authorization decisions.
- The grant covers only the identified published work. It never covers that owner's drafts, other current works, or future works.
- A visibility change does not create or remove the grant or visitor admission. A visitor may read in either published visibility mode only while both gates remain effective; disabling admission denies visitor reading without deleting the grant.
- Unpublishing, archiving, owner restriction, or permanent deletion overrides the grant according to the work lifecycle rules. The grant never permits management, publishing, attribution changes, audit access, project authority, or server qualification.

## Content Format and Attachments

- A work title and summary are plain text. Its body uses the shared restricted Markdown content model.
- V1 Markdown supports headings, paragraphs, emphasis, lists, tables, quotations, code blocks, and ordinary links.
- Raw HTML, executable script, iframe, active embed, and other user-supplied executable content are rejected.
- A work may select one uploaded JPEG, PNG, WebP, or GIF as its cover image.
- V1 attachments are limited to JPEG, PNG, WebP, GIF, PDF, plain text, and Markdown. Executables, archives, SVG, HTML, audio, video, and macro-enabled office documents are rejected.
- One work revision may reference at most ten uploaded files including its cover, each no larger than 20 MB and no more than 50 MB in total.
- External links, including links to externally hosted audio, video, or large files, are allowed, but LAS LOG does not fetch their contents or generate server-side previews.
- File extension, declared media type, and observed file signature must agree with an allowed type. A user-supplied filename is presentation metadata and never determines storage or execution behavior.
- Every cover and attachment inherits the work's audience and current lifecycle. Each download re-evaluates authorization, and an attachment identifier never acts as a public access token.

## Lifecycle and Revisions

- A work has exactly one lifecycle state: `DRAFT`, `PUBLISHED`, or `ARCHIVED`.
- A `DRAFT` is editable and visible only to its currently authorized managers. A draft that has never been published may be permanently deleted directly.
- First publication changes `DRAFT` to `PUBLISHED` and creates the first immutable work revision.
- A `PUBLISHED` work is readable under its effective personal or project visibility. Every later content or attachment change creates a new immutable revision atomically; ordinary readers see only the current revision.
- Prior revisions are governed history, not separately discoverable works, and cannot be edited in place.
- Unpublishing changes `PUBLISHED` back to `DRAFT`, immediately ends ordinary member and visitor reading, and preserves the work identity and prior revision history.
- Archiving changes `PUBLISHED` to `ARCHIVED`. An archived work is read-only and absent from default listings, but remains accessible through its detail view to the audience that can currently read it.
- Restoring an archived work returns it to `PUBLISHED` without changing its identifier or revision history.
- A project archive or platform suspension overrides each descendant project's work state and access without rewriting the individual work states. Lifting that outer restriction reveals the unchanged prior states again.

## Permanent Deletion

- A draft that has never been published may be permanently deleted directly by a currently authorized manager. It has no published revision history and receives no deletion-suppression ledger entry.
- A personal work that has ever been published requires a seven-day deletion request initiated by its owner.
- A project work that has ever been published requires a seven-day deletion request initiated by any project owner. Project administrators cannot receive published-work permanent-deletion authority.
- Starting a deletion request records the preceding lifecycle state and visibility, immediately hides the work from ordinary readers and visitors, and freezes all content and lifecycle changes other than cancellation or an administrative hold.
- Every project owner is notified when a project-work deletion request begins. Any project owner may cancel it; the personal owner may cancel their personal-work request.
- Platform administration may place a reasoned, audited hold on either kind of request. Acting on behalf of an owner to start a request is also a reasoned, audited intervention.
- Cancellation restores the exact preceding lifecycle state and visibility without creating a new work revision.
- When seven days expire without cancellation or hold, LAS LOG permanently deletes the work, every revision, cover, attachment, and work-scoped visitor grant.
- Independent permanent deletion leaves a permanent minimal tombstone containing only the non-reusable work identifier, ownership-scope type, deletion time, and deletion-audit reference. Deletion audit evidence is retained for two years.
- An independently deleted work is a deletion root in the deletion-suppression ledger so historical recovery cannot revive its content or descendants.
- Permanent deletion of a project deletes its works as descendants of the project deletion root after the project's own 30-day process; separate work requests or tombstones are unnecessary.
- Permanent SSO account deletion deletes that principal's personal works under the deleted-principal root after the SSO waiting period and does not begin an additional seven-day work request.

## Management Authority

### Personal Works

- The personal-work owner may create, edit, publish, unpublish, archive, restore, change visibility, manage attribution, delete a never-published draft, and initiate or cancel permanent deletion.
- A named author or contributor receives attribution only and no management authority.
- V1 has no personal-work collaborator or editor assignment. Multi-person managed work uses project ownership instead.

### Project Works

- Every project owner automatically has every project-work management capability.
- Ordinary project membership and attribution grant no work-management authority.
- Project owners may include these project-scoped capabilities in ordinary project roles or, where classified as delegable administration, in the single project-administrator role:
  - `project.work.create`
  - `project.work.edit`
  - `project.work.publish`, covering publication and unpublication
  - `project.work.archive`, covering archive and restoration
  - `project.work.attribution.manage`
  - `project.work.draft.delete`, limited to never-published drafts
- Each capability applies to works in that project only. It does not grant personal-work, other-project, project-governance, or server authority.
- No project role or project administrator receives authority to initiate or cancel permanent deletion of a work that has ever been published; that authority remains with project owners.
- Losing the supporting project membership, role assignment, or capability ends work-management authority immediately without changing existing works or attribution.

### Platform Administration

- Platform administrators may read every work through inherited authority. Read-only access requires no intervention reason or owner notification.
- Any platform-administrator mutation performed on behalf of a personal owner requires a recorded reason, notification to that owner, and immutable audit evidence.
- Any platform-administrator mutation performed on behalf of a project follows Platform Project Intervention and notifies every project owner.

## Attribution Consent and Removal

- Linking an existing LAS LOG principal as an author or contributor creates a pending attribution request rather than immediately publishing the relationship.
- A request expires 30 days after creation if it has not been accepted, rejected, or cancelled.
- At most one pending request may exist for the same work, proposed principal, and attribution type. A duplicate attempt returns the existing request instead of creating another notification or audit trail.
- A pending request is visible only to the proposed principal and currently authorized work managers. It grants no read or management authority and is not shown to the work's ordinary audience.
- Acceptance activates the linked attribution. Rejection closes the request without changing the work's displayed attribution.
- Expiration, rejection, and cancellation are terminal for that request. A currently authorized manager may later create a new request, which receives a new identifier, a new 30-day period, a new notification, and its own audit event.
- An attributed principal may later withdraw their own active attribution. A currently authorized work manager may also remove an active attribution and must notify the removed principal.
- Acceptance, withdrawal, and manager removal change the current attribution set. If the work is already published, each change creates a new immutable work revision.
- Prior revisions preserve their historical attribution relationship but remain governed history unavailable to ordinary readers. Withdrawal does not rewrite immutable prior revisions.
- Every request, acceptance, rejection, withdrawal, cancellation, and manager removal is audited. Attribution grants no ownership, editing, publishing, deletion, project, or server authority.
- A person without a LAS LOG profile cannot receive linked attribution in V1. A work may mention an external contributor in ordinary restricted-rich-content text, but that text is not an identity link, contributor record, invitation, or permission grant.
- Permanent deletion of an actively attributed principal follows the existing deleted-principal rule: the historical relationship remains, while user-facing presentation becomes `已删除用户` and removed profile fields are not retained.

## Revision Retention

- The current published revision remains with the work for as long as that work exists, including while the work is archived.
- A published revision that ceases to be current through replacement or unpublication remains available only to currently authorized work managers and platform administrators for two years from that transition.
- Ordinary readers and visitors can never select or retrieve a superseded revision.
- After two years, the retention process permanently removes the old revision body and every attachment referenced only by that revision, unless the material is governed by an active security-incident hold.
- Expiry never removes a file still referenced by the current draft, current published revision, or another independently governed resource.
- Permanent work or owning-root deletion overrides revision retention and follows the applicable deletion-suppression rules.

## Audit and Notifications

- Every attempted and completed creation, edit, publication, unpublication, archive, restoration, visibility change, attribution action, draft deletion, permanent-deletion request, cancellation, hold, and execution creates immutable audit evidence retained for two years.
- Audit evidence records the actor, work identifier, ownership scope, time, request source, outcome, and applicable before-and-after lifecycle, visibility, attribution, or revision identifiers. A denied or failed attempt records a stable reason code.
- Routine draft edits and ordinary published-content revisions create audit evidence but no audience-wide or owner-wide notification.
- Publication, unpublication, archive, restoration, permanent-deletion governance, and attribution changes are important events.
- For a personal work, important events notify the owner and every directly affected attribution principal.
- For a project work, important events notify every project owner and every directly affected attribution principal.
- A delivery failure does not roll back a valid work action. V1 guarantees only in-app notification; failures are retried and persistent failure is surfaced to platform administration.
- Work views and attachment downloads do not create named reader analytics. Security-relevant access denials follow the shared authorization-denial and incident-retention policies.
- No human administrator may edit audit evidence or delete it before expiry; expiry is performed only by the governed retention process.

## Still Open

- API, persistence, storage, and acceptance-test contracts
