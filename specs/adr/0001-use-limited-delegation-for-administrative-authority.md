# Use limited delegation for administrative authority

LAS LOG will use limited delegation for platform and server authority: platform administrators exclusively grant and revoke those administrative roles, while server administrators handle business operations only within their assigned server scopes and cannot grant administrative authority to others. Projects are an explicit autonomous exception: each project may define and assign project-local roles, but those roles can never grant platform, server, or other-project authority. This gives servers operational independence without delegation chains while allowing project teams to organize their own collaboration inside a bounded project.

## Considered Options

- Centralized management was rejected because all routine server and project operations would become platform-administrator work.
- Full delegation was rejected because recursive grants and revocation inheritance would substantially complicate authorization and auditing.

## Consequences

- Project roles and their assignments are distinct from platform-defined system roles and administrative assignments.
- Each server has one fixed server-administrator role that may be assigned to multiple people. Its holders manage all routine content and business operations within that server but cannot delegate the role, alter audit evidence, or exercise authority in another scope.
- Server administrators may approve their own whitelist application or directly grant their own entitlement only under the explicit reason/self-review audit exception in whitelist-management and the permission matrix. They cannot impose/lift their own ban, punishment or decide their own ban appeal; another scoped administrator or platform administrator handles those conflicts.
- Server administrators may edit server descriptions, rules, announcements, and all routine server business content. Creating, archiving, or permanently deleting a server, rotating service credentials, and appointing server administrators remain platform-only lifecycle authority.
- V1 defines no project-to-server association. If a future release introduces one, the relationship must preserve project autonomy and cannot allow server administration to edit, archive, delete, or govern the project without separate project authority.
- Project delegation has two controlled levels: each project has one owner-configured project-administrator role that may be assigned to multiple people; project administrators manage only the ordinary members and ordinary project-role assignments allowed by their configured permissions. Projects may define multiple ordinary roles but no additional administrative tier.
- Owners may configure project-administrator roles only from a system-classified set of delegable project-administration permissions. Owner membership, project-role definition, project-administrator appointment or removal, project archive, and permanent deletion are owner-reserved and cannot be delegated through a role.
- Project administrators cannot appoint peers, transfer ownership, exercise owner-reserved authority, or elevate their own authority.
- Project-role assignments require active project membership. Removing an ordinary member immediately revokes all dependent project roles, while project administrators cannot remove owners or other project administrators through member management.
- Owners explicitly mark which ordinary roles project administrators may assign. Project administrators cannot assign owner or administrator authority, assign an owner-only ordinary role, or grant a role to themselves.
- A project may have multiple owners with equal authority; owner membership does not expire automatically, while project-administrator and ordinary project-role assignments may have optional expiration times.
- Creating a project automatically makes its creator the first project owner. The creator does not also receive a redundant project-administrator assignment because owner authority already covers the full project scope.
- Every active SSO principal may create a project without prior approval or role assignment. Minecraft server bans do not affect project creation; abuse is handled through a separate platform-imposed project-creation suspension rather than account deactivation or unrelated role changes.
- Only platform administrators may impose or lift a project-creation suspension. It requires a reason, user notification, and audit; it may expire or remain indefinite, affects no existing project authority, and restores creation eligibility immediately when lifted.
- An unexpired assignment may have its expiration extended with authorization-change audit. Granting authority again after expiration creates a new assignment record and leaves the expired record unchanged.
- Adding a project owner requires unanimous agreement from all current owners. Owners may leave voluntarily, but involuntary owner removal is reserved for a reauthenticated, reasoned, and fully audited platform-administrator intervention.
- Ordinary ownership changes must retain at least one owner. If the sole owner's SSO account is permanently deleted, the project is archived until a platform administrator appoints a new owner or completes the separate project-deletion process.
- Any project owner may independently create or change project roles and appoint or remove project administrators. These routine governance actions take effect immediately, notify every other owner, and remain fully auditable.
- Owner membership changes and destructive project-lifecycle operations are not routine governance actions and follow separate rules.
- Platform administrators retain inherited authority across projects but do not perform routine project governance. Intervention is reserved for violations, security events, owner unavailability, disputes, or owner requests; it requires a reason, notifies every project owner, and remains fully auditable.
- No project role or project-owned permission may authorize an operation outside its project scope.
- The first version has no generic role-request center. Platform, server, and project administrative roles are appointed by their governing authority, while whitelist applications remain a separate business workflow; project-specific ordinary-role requests may be added later only when enabled by project owners.

## Local server implementation evidence —2026-10-14

[W07-H](../servers/ban-appeal-contract.md) enforces the separate self-ban/appeal conflict boundary for actual scoped and inherited platform authority:no one imposes/lifts/reviews a ban targeting themselves. Imposing an administrator's ban does not remove the role; another eligible administrator must govern it. The actor who imposed another person's ban may review that person's appeal. Create uses current scope/reason/version/confirmation without added password; lift/ACCEPT additionally requires original-login recent password. No delegation or fixture-derived authority is created.

[W07-E](../servers/entitlement-governance-contract.md) implements the already accepted scoped self-grant exception with immutable actual-grantor/reason/self-grant attribution and independent member entitlements. It creates no administrative role/delegation. Administrative removal is reasoned, exact-version and initiating-login-password protected; only the holder surrenders their own entitlement. The separate self-ban/appeal conflict rules remain unchanged.

[W07-D](../servers/whitelist-review-contract.md) implements scoped member review and the previously confirmed self-approval exception, requiring a reason and explicit immutable self-review evidence. Other self-conflict rules remain unchanged. Approval source is an independent account/server entitlement, not a platform/server administrative role or game-admission response.

[W07-A](../servers/server-management-contract.md) implements the fixed nondelegable role for actual persisted servers. Only current ordinary platform administrators appoint known eligible members or revoke roles, with initiating-login recent password/reason/confirmation/If-Match. Effective member Server Administrators edit only their own profile/rules/HTTPS links; ordinary edits have no additional recent-password requirement. Suspension overrides stored roles, demotion ends them atomically and expired/ended assignments require new records. This local slice does not implement player business, project delegation, gateway credentials or server lifecycle.
