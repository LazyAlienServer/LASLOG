# Project Management

## Confirmed Boundary

- A project is an independently governed LAS LOG collaboration scope.
- V1 has no project-to-managed-server association or game-server integration.
- Every active Platform Member may create a project unless a platform project-creation suspension applies. A Platform Visitor cannot create or join a project.
- Creating a project makes its creator the first Project Owner. It does not create a redundant Project Administrator assignment.

## Membership Admission

- Project Membership is created only when an active Platform Member accepts a valid Project Membership Invitation.
- A Project Owner may create or revoke invitations. A Project Administrator may do so only while holding delegated `project.member.manage`.
- An invitation targets one known authorization principal, expires after seven days, and cannot be transferred.
- Acceptance rechecks the invitation, target identity, Platform Membership, project state, and applicable restrictions. Failure creates no membership.
- Acceptance creates membership only. Ordinary roles and the Project Administrator role are assigned separately.
- A member may leave voluntarily. Ending membership immediately ends dependent ordinary-role and administrator assignments.

## Member Removal

- A Project Owner may remove ordinary members.
- A Project Administrator holding `project.member.manage` may remove an ordinary member with a recorded reason and notification.
- A Project Administrator cannot use member management to remove themselves, another Project Administrator, or a Project Owner.
- Removing a Project Administrator's membership requires a Project Owner to remove the administrator assignment before or atomically with the membership.
- Ownership changes never use ordinary member removal.

## Owners

- A project may have multiple equal Project Owners.
- Adding an owner requires unanimous agreement from all current owners.
- An owner may leave voluntarily only when the project will retain at least one owner.
- Involuntary owner removal is a step-up-authenticated Platform Project Intervention with a reason, notification to every owner, and immutable audit evidence.
- If permanent SSO-account deletion removes the sole owner, the project is archived for platform intervention. Platform Administration may appoint a new owner or proceed through the separate deletion process; ownership is never transferred automatically.

## Roles and Controlled Delegation

- Project Owners may define multiple ordinary Project Roles and one Project Administrator Role.
- The Project Administrator Role may be assigned to multiple Project Members, but V1 has no additional administrator tier.
- Owners configure the administrator role only from release-classified delegable project-administration capabilities.
- Owner membership, role-definition authority, Project Administrator appointment, project visibility, archive, and permanent deletion remain owner-reserved.
- Owners may mark an ordinary role as administrator-assignable. A Project Administrator holding `project.role_assignment.manage` may grant or revoke only those marked roles.
- A Project Administrator cannot assign a role to themselves, appoint peers, create another administrative tier, transfer ownership, or grant authority outside the project.
- Project Administrator and ordinary-role assignments may have optional expiration. Project Owner status does not expire automatically.
- The canonical permission keys and exact boundaries are in the [V1 Permission Matrix](../platform/permission-matrix.md).

## Routine Governance

- Any Project Owner may independently update normal project governance, role definitions, and Project Administrator assignments where owner consensus is not explicitly required.
- Routine owner actions take effect immediately, notify every other owner, and remain auditable.
- Platform Administrators inherit project business authority but do not perform routine project governance. Acting on a project's behalf is Platform Project Intervention and requires a valid reason, owner notification, and audit.
- Platform-wide project-creation suspension affects only creation of new projects and does not remove authority in existing projects.

## Visibility and Visitor Admission

- Project content uses `MEMBER_VISIBLE` or `PROJECT_PRIVATE`, as defined in [Project Content Visibility](project-visibility.md).
- Only a Project Owner may change visibility or enable and disable Visitor Content Admission.
- A visitor can read eligible project content only when both project visitor admission and a matching Platform-Administrator-issued `project.content.read` assignment are effective.
- Visitor reading grants no Project Membership, voting eligibility, role, content-management, audit, or server authority.

## Archive and Platform Suspension

- Project Archive is reversible and read-only. It retains the project's existing visibility and does not start a deletion countdown.
- Any Project Owner may archive or restore the project. Both actions notify every owner and are audited.
- Project Platform Suspension is separate from archive and may be imposed or lifted only by Platform Administration with a reason, owner notification, and audit.
- Suspension stops ordinary modification and visibility while preserving the project for owner and platform review. Lifting it restores the preceding project state and visibility.

## Permanent Deletion

- Permanent deletion is available only through a separate request initiated by any Project Owner.
- The waiting period is 30 days. Every owner is notified, any owner may cancel, and Platform Administration may place a reasoned hold.
- Expiry without cancellation or hold triggers governed automatic deletion; no human permission bypasses the waiting period.
- Deletion removes project membership, roles, works, announcements, polls, attachments, visitor assignments, and other dependent project business information.
- It preserves independently governed users and retains only the non-reusable project identifier, deletion time, deletion-audit reference, and required audit evidence.
- The project becomes one deletion root in the deletion-suppression ledger so historical recovery cannot revive it or its descendants.

## Account-Lifecycle Effects

- SSO deactivation and deletion-pending states deny protected use but preserve project membership, roles, and ownership for possible reactivation.
- Permanent SSO-account deletion ends the principal's membership, assignments, and ownership without deleting shared project content.
- Project works and other shared content retain historical attribution using the minimal deleted-user representation.
- If another owner remains, the project continues. Loss of the sole owner archives it as described above.

## Audit and Notifications

- Membership invitations, membership changes, role definitions, assignments, ownership changes, visibility, visitor admission, archive, suspension, deletion requests, cancellation, holds, and execution are audited.
- Project Owners may inspect project business audit. Project Administrators have no general audit permission and see only normal history for resources they manage plus receipts for their own actions.
- Project authority never reveals Minecraft connection-source evidence, another person's protected ballot, or platform security material.
- Notification failure does not roll back an otherwise valid governance change; failed in-app delivery is retried and persistent failure is surfaced to Platform Administration.

## Still Open

- API, persistence, cache-invalidation, notification-event, and acceptance-test contracts.
- Exact user-facing project profile fields and list/search interaction details.

