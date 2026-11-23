# LAS LOG V1 Permission Matrix

## Decision Model

The tables define business authority, not route availability. Use the [authorization catalog contract](authorization-catalog-contract.md) for explanations and the [V71 backend API index](../api/README.md) for routes and runtime gates. Explanations identify candidate sources, validated revisions and recheck deadlines, not a reusable ALLOW. Other-principal explanations require current `platform.authorization.explain`, minimal 90-day access audit and no private text, session or password evidence.

- **Login and step-up.** Verified identity, local sessions, SSO or administrative tokens, CSRF proof, navigation, IDs, versions, cursors and receipts do not supply business authority. The [BFF](../web-security/bff-runtime-contract.md), [SSO fence](../web-security/sso-security-fence-contract.md) and [state custody](../web-security/security-state-contract.md) apply independently of the resource check. Step-up is [recent SSO password evidence](../web-security/password-evidence-contract.md) from the initiating login, at most 15 minutes from authentication; refreshing tokens does not renew it. V1 has no MFA gate ([ADR-0023](../adr/0023-use-password-reauthentication-without-mfa-in-v1.md)); initial process restart ends old local login and password evidence ([ADR-0024](../adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)). Epoch mismatch blocks the issuer pending fresh explicit reconciliation; identical replacement facts cannot reuse old ALLOW. Sid logout is not account eligibility or game termination. [SSO reconciliation](../web-security/sso-reconciliation-contract.md) is internal; only current ordinary administrators may inspect its aggregate status, not subjects or credentials. Local refusal does not depend on remote revocation receipts or deferred historical refresh-token cleanup.
- **Entry, profiles and notifications.** [Invitation redemption](entry-invitation-contract.md) grants only the accepted relationship. [Scoped invitations](scoped-invitation-contract.md) apply sealed assignments on explicit acceptance, without granting management authority, renewing on replay, or revoking committed assignments when the link ends. [Member invitations with entitlements](../servers/member-invitation-entitlements-contract.md) allow only purpose-bound current-rule review: signing requires initiating-login password, reason, confirmation and inspected server revisions; redemption pins issuer and recipient attribution on independent sources. [Administrator](administrator-governance-contract.md) and [access governance](access-governance-contract.md) preserve the last usable admin and enforce atomic role and dependent cleanup on demotion. Suspension preserves relationships; restoration lifts only the restriction. [Own profile](profile-contract.md) text, avatar and contact share a strong ETag; no proxy writes. Other-principal presentation gives eligible members display name, biography and avatar, and visitors only avatar availability/bytes; anonymous, unentered, suspended, terminal and stale logins have no profile read. QQ is not presentation or ordinary member metadata. [Notifications](notification-contract.md) are recipient-only; GET does not acknowledge, and another recipient's ID returns 404. Admin backlog counts grant no inbox access; [ordinary reminders](../servers/whitelist-reminders-contract.md) never control security or lifecycle notices.
- **Minecraft human control.** [Connection history](../minecraft-gateway/human-connections-contract.md) uses stored confirmed ownership or exact server association, including eligible archived history. Known-principal discovery is an existing ACTIVE-server GRANT-purpose lookup, not a directory. [Own Minecraft END](../minecraft-gateway/own-minecraft-connection-end-contract.md) reuses `session.self.manage` for a single stored own confirmed connection, with current login/SSO/epoch/profile, Origin/CSRF, inspected version, confirmation, key, required audit and exact operation-command mapping, but no extra password. [Platform END](../minecraft-gateway/platform-connection-end-contract.md) uses nondelegable `platform.minecraft_connection.manage` (`SYSTEM_ROLE` / `PLATFORM` / `PLATFORM_ADMIN`) for bounded confirmed-history inspection on a selected gateway and exact single global END. Mutation and replay require initiating-login password, reason, confirmation, version, key and current role; GET adds no password. Availability follows the actual onboarding, gateway and execution owners. [Scoped END](../minecraft-gateway/scoped-connection-end-contract.md) uses nondelegable `server.session.end` for the same current native arrival at the exact managed server; unknown, elsewhere or superseded means no action, not global fallback. `server.session.read` exposes only associated masked source; [full retained source](../minecraft-gateway/minecraft-network-source-contract.md) is a separate nondelegable `platform.minecraft_source.investigate` operation (`SYSTEM_ROLE` / `PLATFORM` / `PLATFORM_ADMIN`) requiring initiating-login password, reason, confirmation and mandatory audit. None grants bulk END, admin binding or SSO control.
- **Gateway ownership.** [Credentials](../minecraft-gateway/gateway-service-credentials-contract.md) are one per gateway; replacement immediately stops the old key. [Endpoint discovery](../minecraft-gateway/gateway-endpoints-contract.md) exposes only the gateway's own Velocity targets and is not business binding; private metadata and endpoint binding use `platform.gateway.manage`, with initiating-login password, reason, confirmation and endpoint version for changes. Scoped administrators cannot bind gateway endpoints. [Attempt/connection](../minecraft-gateway/login-attempt-connection-contract.md), [confirmation](../minecraft-gateway/minecraft-browser-confirmation-contract.md) and [direct admission](../minecraft-gateway/direct-minecraft-admission-contract.md) are separate checks: native result is not binding, confirmation is not qualification or target admission, and current SSO, link, branch, scope, server, ban and support still govern ALLOW/replay. [Legacy retry windows](../minecraft-gateway/legacy-retry-window-contract.md) reuse only the authenticated exact native result and current time/process/attempt/name-head proof; unknown, closed, stale, UUID_HINT or established-route inputs never open a window. Original facts or deadlines cannot be replayed into fresh authority. Safe END, UI navigation, configured mappings and plugin requests grant no authority ([entry wiring](../minecraft-gateway/configured-plugin-entry-contract.md)).
- **Reduction is not a physical receipt.** [Execution](../minecraft-gateway/gateway-execution-command-contract.md) and [native closure](../minecraft-gateway/native-closure-recovery-contract.md) require the current service identity and exact owner, not continued access to the withdrawn target. Journal replay recovers only observed historical closure. [Human execution inspection](../minecraft-gateway/game-reduction-reporting-contract.md) rechecks current caller authority, grants no admission and reveals no raw connections. Internal link/SSO invalidation can feed subject status without granting human SSO mutation authority. [Natural expiry](../minecraft-gateway/natural-expiry-contract.md) is system-owned; independent remaining sources preserve support. Native arrival/permit, a database tick and a pending command do not prove physical enforcement. [ADR-0006](../adr/0006-apply-authorization-reductions-before-success.md) requires the applicable barrier and physical evidence; existing gameplay and new access during outage have separate rules, with no finite physical-enforcement SLA ([ADR-0037](../adr/0037-preserve-established-gameplay-during-laslog-outages.md)).
- **Servers and whitelist.** See [server management](../servers/server-management-contract.md), [rules](../servers/rules-acceptance-contract.md), [whitelist](../servers/whitelist-management.md) and [visitor qualification](../servers/visitor-qualification-contract.md). Creation and role changes require initiating-login password; ordinary configuration and ordinary own rule acknowledgement do not. Rules revisions do not revoke existing access. Initial applications require no effective entitlement and statements are at most 2,000 code points. Ordinary review adds no password; rejection and self-approval require a reason and the first terminal result wins. [Independent sources](../servers/multiple-entitlements-contract.md) retain their own deadlines and dependencies. Renewal extends the original before expiry or creates a new record after natural expiry; removal/surrender closes attached renewal without adding a renewal cooldown. Loss of last visitor support ends dependent entitlements and closes pending visitor applications without new cooldown; membership change does not rewrite origin or remove independently granted visitor support/bans. A current [ban](../servers/ban-appeal-contract.md) blocks submit, approve, direct grant and extend regardless of cooldown relief; creation rejects exact pending initial and renewal applications. [Archive and restore](../servers/server-archive-contract.md) close pending applications without new cooldown and restore as PAUSED without revival.
- **Retention and recovery.** [Server deletion](../servers/server-deletion-contract.md) requires the independently configured suppression owner and retains the original 30-day deadline under hold. [Audit export](retention-audit-export-contract.md) is ordinary platform administrator metadata CSV only (31 days, 1,000 rows, 4 MiB; no free reason, credential or protected body), with immutable generation evidence committed before bytes. [Business text expiry](business-text-retention-contract.md) retains minimal metadata, not expired text; only the fixed system process erases it. [Host recovery](host-recovery-contract.md) is bound to initiating login/password and host confirmation, at most one hour, with no ordinary inheritance. Security clock faults reject proof-dependent authority until controlled restart; readiness, recovery and reconciliation receipts do not grant authority.
- **Other owning limits.** Own browser security permits only current-generation own inventory and exact local END, not SSO termination or impersonation; it uses a protected purpose-bound five-minute cursor (see the [browser API](../../docs/integration/browser-api.md)). [Visitor assignment](visitor-assignment-contract.md) mutations require a current ordinary platform administrator, initiating-login password, reason, confirmation, revision and an actual owner for the exact allowed scope. [Server qualification](../servers/visitor-qualification-contract.md) supports `server.access.qualify`, not the separate `server.content.read` path. [Project profile](../collaboration/project-management.md) edits use the approved required name (1–64 Unicode code points) and optional summary (at most 500), with no other fields or project-to-server/game authority.

Every protected decision evaluates the authorization principal, requested action, authoritative target resource, authoritative scope, and current restrictions. A role, membership, ownership relationship, or visitor assignment supplies candidate authority; it never bypasses account state, suspension, ban, lifecycle, expiry, or other applicable restrictions.

Authorization is deny-by-default. The resource-owning service derives the target scope from authoritative data rather than trusting a client-supplied scope. A permission key names one stable business capability and does not itself identify the resource instance on which it may be exercised.

## Capability Sources

- `BASELINE`: fixed self-service capability available to every onboarded principal who is currently permitted to use LAS LOG. It cannot be individually granted or removed; platform access suspension is the mechanism that disables protected use.
- `MEMBERSHIP`: capability derived from an active platform-member relationship rather than an assignable role.
- `SYSTEM_ROLE`: capability supplied by a release-controlled system role. V1 has one ordinary platform-wide administrative role, Platform Administrator.
- `SCOPED_ASSIGNMENT`: capability supplied by a server or project assignment and limited to that authoritative scope.
- `VISITOR_ASSIGNMENT`: explicitly visitor-grantable capability limited to its recorded resource scope and optional expiration.
- `SERVICE_ASSIGNMENT`: capability supplied to a dedicated non-human service principal and limited to its configured integration scope.

## Platform and Self-Service Capabilities

| Permission key | Capability source | Visitor | Platform member | Platform administrator | Boundary |
| --- | --- | ---: | ---: | ---: | --- |
| `profile.self.read` | `BASELINE` | Yes | Yes | Yes | Reads only the current principal's LAS LOG profile. |
| `profile.self.update` | `BASELINE` | Yes | Yes | Yes | Updates only LAS LOG-owned, user-editable profile fields. |
| `notification.self.read` | `BASELINE` | Yes | Yes | Yes | Reads and acknowledges only the current principal's notifications. |
| `notification.self.preferences.update` | `BASELINE` | Yes | Yes | Yes | Changes only own global ordinary whitelist-reminder preference; exact version/confirmation/audit, no extra password. Never mutes security/lifecycle events or targets another principal. |
| `session.self.manage` | `BASELINE` | Yes | Yes | Yes | Views and ends the current principal's LAS LOG sessions and Minecraft connections; it does not manage SSO sessions. |
| `authorization.self.explain` | `BASELINE` | Yes | Yes | Yes | Explains the current principal's own effective LAS LOG decision without exposing restricted evidence. |
| `platform.content.read` | `MEMBERSHIP` | No | Yes | Yes | Covers ordinary published member-audience platform and server content, not project-private content, voting, drafts, audit, or management. It is never visitor-grantable. |
| `project.create` | `MEMBERSHIP` | No | Yes | Yes | Also requires an active member relationship and no project-creation restriction. |
| `platform.invitation.manage` | `SYSTEM_ROLE` | No | No | Yes | Creates, inspects, and revokes LAS LOG visitor links and member invitations. |
| `platform.visitor_access.manage` | `SYSTEM_ROLE` | No | No | Yes | Establishes, extends, shortens, and removes visitor access assignments. |
| `platform.membership.manage` | `SYSTEM_ROLE` | No | No | Yes | Governs platform-member admission and removal (promotion still requires invitation acceptance); allows explicit audited QQ contact lookup of a current eligible member with initiating-login recent password, reason and confirmation. |
| `platform.access_suspension.manage` | `SYSTEM_ROLE` | No | No | Yes | Applies and removes LAS LOG platform access suspension with reason, notification, and audit. |
| `platform.administrator.manage` | `SYSTEM_ROLE` | No | No | Yes | Governs the Platform Administrator role while preserving at least one usable platform administrator. |
| `platform.audit.read` | `SYSTEM_ROLE` | No | No | Yes | Reads platform audit within field-level privacy and investigation restrictions. |
| `platform.audit.export` | `SYSTEM_ROLE` | No | No | Yes | Requires step-up authentication and creates immutable export audit evidence. |
| `platform.gateway.manage` | `SYSTEM_ROLE` | No | No | Yes | Current platform-only gateway identity/server-scope/credential governance;mutations require initiating-login recent password,reason,confirmation and exact version/idempotency. Service identities cannot exercise it. |
| `platform.authorization.explain` | `SYSTEM_ROLE` | No | No | Yes | Explains another principal's decision without impersonating that principal or issuing a session. |

Platform announcement and poll capabilities are listed in their owning content-domain sections rather than hidden inside a broad platform-management permission.

## Platform Role Rules

- [Legacy route governance](../minecraft-gateway/legacy-route-governance-contract.md) implements `minecraft.authentication_route.change` (`SYSTEM_ROLE` / `PLATFORM` / `PLATFORM_ADMIN`), exclusive to current Platform Administrators, not delegable or visitor-grantable. The browser owner requires configured BFF, onboarding and gateway login, including the actual `OfficialNameProfiles` service. GET requires current authority but no extra password. CLEAR and explicit SWITCH (including same-key command replay) require initiating-login 15-minute password evidence; a new mutation requires specific reason, confirmation, acknowledged impact, inspected revision, key and required audit. CLEAR removes an existing route or residual retry window; it does not switch to OFFLINE. SWITCH requires an existing route and an explicit mode; both clear residual retry state. Only future legacy-name selection for all case variants changes; UUID_HINT is independent. Unknown official lookup or conflicting current owners fail closed. Already-confirmed exact connections are preserved as specified by the owner; no kick, binding CRUD, SSO management, transfer of identity/authority/saves, or user request workflow is provided.

- V1 defines no independently assignable invitation administrator, membership administrator, or audit administrator role.
- Every ordinary platform-wide administrative capability is supplied by the Platform Administrator system role. Platform administrators also inherit business authority in server and project scopes, subject to the already defined intervention, reason, notification, step-up, and audit requirements.
- Baseline and membership capabilities remain explicit permission checks so endpoints and tests use stable action names, but they cannot be inserted into arbitrary roles or assignments.
- Recovery Administrator is excluded from the ordinary matrix. It is a short-lived host-authorized recovery capability with its own constrained action set and cannot exercise inherited platform business authority.

## Managed Server Lifecycle Capabilities

These capabilities belong only to the Platform Administrator system role. A Server Administrator cannot receive or delegate them.

| Permission key | Platform administrator | Server administrator | Boundary |
| --- | ---: | ---: | --- |
| `server.create` | Yes | No | Creates a new managed-server identity and initial configuration. |
| `server.lifecycle.archive` | Yes | No | Archives with initiating-login recent password/reason/confirmation/server version, atomic pending closure/no new cooldown/notification/audit. |
| `server.lifecycle.restore` | Yes | No | Same current password/reason/confirmation/version gates; intake stays paused, no ended record revives. |
| `server.deletion.request` | Yes | No | Starts30 absolute days only after archive; recent initiating-login password, reason/confirmation, exact server/request versions. |
| `server.deletion.cancel` | Yes | No | Before EXECUTING, protective cancellation needs no extra password, but current authority/reason/confirmation/versions remain. |
| `server.deletion.hold` | Yes | No | HOLD needs no extra password; UNHOLD needs recent initiating-login password and preserves original deadline, potentially already due. No human execute override. |
| `server.administrator.manage` | Yes | No | Grants, expires, or revokes the fixed Server Administrator role for one server. |
| `platform.gateway.manage` | Yes | No | Implemented W09-A gateway-wide credential rotation and server-scope governance;supersedes the earlier proposed `server.credential.rotate` spelling. No separate per-server credential key is published. |

Permanent deletion after the waiting period is executed by the governed retention process, not by a separate human `execute` permission. Platform administrators control the request, cancellation, and hold rather than bypassing the waiting period.

## Server Administration Capabilities

Every capability below is supplied by the fixed Server Administrator system role as a `SCOPED_ASSIGNMENT` for exactly one server. Platform administrators inherit the same business authority across servers. V1 does not allow a Server Administrator to split or delegate this role.

| Permission key | Server administrator | Platform administrator | Boundary |
| --- | ---: | ---: | --- |
| `server.profile.update` | Yes | Yes | Updates ordinary server presentation and non-secret configuration. |
| `server.rules.manage` | Yes | Yes | Publishes and replaces the rules whose acceptance may gate qualification. |
| `server.resources.manage` | Yes | Yes | Manages ordinary server resources and links, excluding gateway credentials and server lifecycle. |
| `server.application_intake.manage` | Yes | Yes | Opens or pauses new whitelist application intake. |
| `server.whitelist_application.review` | Yes | Yes | Approves or rejects submitted initial and renewal applications. |
| `server.whitelist_entitlement.grant` | Yes | Yes | Adds an independent MEMBER/qualified-VISITOR source with reason/confirmation/current target/server version/key; no pending application, no additional password, no implicit change to other sources. |
| `server.whitelist_entitlement.extend` | Yes | Yes | Exact effective finite source; later expiry or explicit indefinite, reason/confirmation/entitlement If-Match/current original eligibility/notification/audit; no added password, other-source change or terminal revival. |
| `server.whitelist_entitlement.remove` | Yes | Yes | Exact source version/reason/confirmation/initiating-login recent password;7d new-application cooldown and immutable history/required effects. Other effective sources continue; use ban for principal-wide exclusion. |
| `server.ban.manage` | Yes | Yes | Exact server/known target/reason-confirm/version/key; no self-conflict override. Create no extra password; manual lift initiating-login recent password. No entitlement deletion. |
| `server.ban_appeal.review` | Yes | Yes | Exact ban+appeal versions/current scope, never own-subject review; imposing actor may review another's appeal. ACCEPT recent password, REJECT required reason/no extra password. |
| `server.session.read` | Yes | Yes | Reads retained connection history associated with this server by actual ALLOW, including permitted archived history. This is not live presence; associated network source is masked only. |
| `server.session.end` | Yes | Yes | Exact conditional native close: current server arrival, same-login recent password, version, reason, confirmation, key and audit. No global fallback. |
| `server.audit.read` | Yes | Yes | Reads server-scoped business audit with network evidence redacted by policy. |
| `server.announcement.manage` | Yes | Yes | Uses the announcement lifecycle only within this server. |
| `server.poll.manage` | Yes | Yes | Uses the poll lifecycle only within this server. |

`server.whitelist_cooldown.end` is a separate **SYSTEM_ROLE/SERVER_PLATFORM_ADMIN** capability, not part of the fixed Server Administrator role:only a current ordinary platform administrator may waive exact inspected application cooldown sources with initiating-login recent password/reason/confirmation/server If-Match/source digest. It grants no whitelist or ban bypass.

During archive, scoped ban creation/lift/appeal review and own appeal actions remain available under all existing restrictions; accepting/lifting never overrides server archive. Ordinary configuration, role changes and new/extended whitelist authority stop. Independent automatic expiry and history reads continue.

## Server Participant Self-Service

| Permission key | Visitor | Platform member | Boundary |
| --- | ---: | ---: | --- |
| `minecraft.identity_link.self.manage` | Yes | Yes | Reads own ACTIVE PREMIUM/OFFLINE links and confirms mode-specific challenges. [OFFLINE release](../minecraft-gateway/offline-identity-release-contract.md) and [PREMIUM unlink](../minecraft-gateway/premium-identity-release-contract.md) are separate current-owner operations. Mutation/replay requires the initiating login's recent password, inspected revision and confirmation; reads do not. OFFLINE requires explicit save-handover acknowledgement; PREMIUM does not accept it. Release does not attribute pending connections by UUID. Legacy CLEAR/SWITCH is separately governed above and grants no administrator binding CRUD. |
| `server.relationship.self.read` | Yes | Yes | Reads only the current principal's applications, entitlements, cooldowns, bans, appeals, and disclosed outcomes. |
| `server.rules.self.accept` | With effective `server.access.qualify` | Yes | Own explicit acknowledgement of the current immutable rules; no qualification, whitelist or game grant. Participant presentation follows the same audience. |
| `server.whitelist.apply` | With effective `server.access.qualify` | Yes | Also requires open intake, accepted current rules, no blocking ban or cooldown, and other application eligibility. |
| `server.whitelist.withdraw` | Own submitted application | Own submitted application | Explicit own withdrawal with checked application version;24h same-server reapplication cooldown. No administrator withdrawal on another's behalf. |
| `server.whitelist.renew` | With effective `server.access.qualify` | Yes | Explicit own finite source ID/revision in exact30d window/current original eligibility, own rules/OPEN/no pending or cooldown/server version/statement/confirmation; no extra password. |
| `server.whitelist.surrender` | Yes, for own entitlement | Yes, for own entitlement | Own exact source version/warning/confirmation, no extra password/new cooldown; other sources and prior cooldowns/bans/visitor assignments remain independently governed. |
| `server.ban_appeal.submit` | Yes, for own ban | Yes, for own ban | Own effective ban/checked version/statement≤2000/confirmation/key, one pending; same-ban reject/withdraw7d. No extra password, membership or visitor qualification invented. |
| `session.self.manage` | Yes | Yes | Reads and ends only the current principal's LAS LOG and Minecraft sessions, as defined in the platform baseline. |

A visitor's whitelist entitlement is effective only while at least one matching `server.access.qualify` assignment remains effective. Server administration may process an eligible visitor's whitelist business but cannot create or expand that outer visitor scope.

## Minecraft Gateway Service Capabilities

ADR-0035 removes the formerly planned human key `server.offline_join_pass.issue`; it was not in the47-key implemented catalogue. Browser owner confirmation and target eligibility remain required, but there is no separate ticket issuance permission or endpoint.

Each game gateway authenticates as a dedicated `SERVICE_ASSIGNMENT` limited to its own managed server. A gateway credential is never shared with a human account or reused as a browser client credential.

| Permission key | Game gateway | Boundary |
| --- | ---: | --- |
| `minecraft.binding_challenge.create` | Yes | Creates a short-lived, single-purpose identity binding or offline connection-confirmation challenge for its server connection flow; login mode and observed identity come from the gateway, and challenge creation never reserves or replaces an owner. |
| `minecraft.access.evaluate` | Yes | Requests the actual target's current decision for its recorded confirmed connection; identity/owner derive from stored state. No Join Pass or caller-selected human/UUID. |
| `minecraft.connection.report` | Yes | Reports connection establishment, termination, and permitted minimal source signals for its own server. |
| `minecraft.disconnect.execute` | Yes | Receives and executes a LAS LOG disconnect instruction only for a connection owned by that gateway. |

## Server Permission Rules

- Server Administrator covers routine content, rules, player access, bans, connections, announcements, polls, and resources in the assigned server, but never server creation, archive, permanent deletion, administrator appointment, service-credential rotation, or project governance.
- A Server Administrator may approve or directly grant their own whitelist entitlement with explicit self-review audit, but cannot impose, lift, or review an appeal for a ban against themselves. Another administrator for that server or a Platform Administrator must act.
- Server archive blocks mutable routine server operations without deleting historical relationships. Restoration does not automatically reopen application intake.
- Server announcement and poll permissions do not widen their audience or voting eligibility and do not confer Minecraft qualification.
- No project role, project ownership, whitelist entitlement, or server content visibility implies Server Administrator authority.

## Project Membership Admission

Ordinary project membership is established by invitation and acceptance rather than direct addition. Only an active Platform Member may accept and become a Project Member; a Platform Visitor cannot hold project membership. The sole direct-membership exception is explicit narrow replacement for a zero-owner project archived specifically as `SOLE_OWNER_DELETED` or `SOLE_OWNER_DEMOTED`, described below.

| Permission key | Project owner | Project administrator | Invited or current member | Boundary |
| --- | ---: | ---: | ---: | --- |
| `project.member.manage` | Yes | Only when delegated | No | Creates or revokes membership invitations and removes ordinary members. It grants no direct-addition, role, administrator, or owner authority. |
| `project.member_invitation.respond` | No | No | Yes, if targeted | Accepts or declines the actor's own still-valid invitation after current eligibility is rechecked. |
| `project.membership.leave` | Yes, subject to owner rules | Yes | Yes | Ends the actor's own membership and dependent ordinary role assignments; owner departure follows owner-governance invariants. |

Project Member invitations expire after seven days and may be revoked before acceptance. Acceptance fails without consuming or transferring the invitation if the invited person is no longer an active Platform Member, the project is not mutable, the invitation has expired or been revoked, or the target identity does not match. An invitation creates membership only; role assignment is a separate action after membership exists. Project ownership changes follow Owner Consensus and never use this invitation flow.

A Project Administrator holding `project.member.manage` may remove only an ordinary Project Member, must record a reason, and causes notification to that member. They cannot remove themselves through this permission, another Project Administrator, or a Project Owner. They leave through `project.membership.leave`. A Project Owner may govern ordinary members and, through the separate administrator-governance capability, remove a Project Administrator assignment before or atomically with ending that person's membership; ownership changes always remain in the owner-governance flow.

## Project Governance and Delegation

Project Owners automatically hold every permission in their project. The single Project Administrator role may contain only release-classified delegable administration permissions selected by the owners. Ordinary project roles may contain ordinary collaboration and content permissions but no owner-reserved governance capability.

| Permission key | Project owner | Project administrator | Ordinary project role | Platform administrator | Boundary |
| --- | ---: | ---: | ---: | ---: | --- |
| `project.profile.update` | Yes | Only when delegated | No | By intervention | Updates ordinary project presentation; visibility and lifecycle are separate. |
| `project.member.manage` | Yes | Only when delegated | No | By intervention | Follows the invitation and ordinary-member limits defined above. |
| `project.role_assignment.manage` | Yes | Only when delegated | No | By intervention | Owners may assign ordinary roles; administrators may assign only roles explicitly marked administrator-assignable and never assign a role to themselves. |
| `project.role_definition.manage` | Yes | No | No | By intervention | Creates, changes, retires, and classifies ordinary roles and configures the single Project Administrator role from allowed capabilities. |
| `project.administrator.manage` | Yes | No | No | By intervention | Appoints or removes Project Administrator assignments; administrators cannot appoint peers. |
| `project.owner.manage` | Owner Consensus | No | No | Forced intervention only | Adds an owner only by unanimous current-owner consent; voluntary exit and forced removal follow owner invariants and always retain or restore responsible ownership. |
| `project.visibility.manage` | Yes | No | No | By intervention | Changes between `MEMBER_VISIBLE` and `PROJECT_PRIVATE` with the defined impact confirmation and notification. |
| `project.visitor_admission.manage` | Yes | No | No | By intervention | Enables or disables the content-owner side of visitor access; it never creates a visitor assignment. |
| `project.lifecycle.archive` | Yes | No | No | By intervention | Archives the project as read-only without starting deletion. |
| `project.lifecycle.restore` | Yes | No | No | By intervention | Restores an owner-archived project without changing its identifier or visibility. |
| `project.deletion.request` | Yes | No | No | On an owner's behalf only by intervention | Starts the separate 30-day deletion request. |
| `project.deletion.cancel` | Yes | No | No | By intervention | Cancels a pending request during the waiting period. |
| `project.deletion.hold` | No | No | No | Yes | Places or removes a reasoned, audited platform hold. |
| `project.suspension.manage` | No | No | No | Yes | Applies or lifts a platform safety suspension; it is not project archive. |
| `project.audit.read` | Yes | No general audit; managed-resource history only | No | Bounded inherited review | Project business evidence only; no Minecraft source, protected ballot, or platform security disclosure. |

### Project Governance Rules

- V1 has no project-to-managed-server association, server project directory, or project-to-game-server integration permission.
- Project Administrator assignments and ordinary project-role assignments may expire. Project Owner status does not expire automatically.
- Losing Project Membership immediately ends every dependent administrator and ordinary-role assignment. Ownership is governed separately and cannot be silently removed as an ordinary membership side effect.
- Platform Administrator actions shown as intervention are not routine project governance: they require an applicable violation, security event, owner unavailability, dispute, or owner request, together with a reason, owner notification, and audit.
- Project archive blocks mutation except the owner-reserved restoration and deletion-governance actions that are valid for the archived state. Platform suspension overrides normal owner and delegated operation until lifted.
- Project works, announcements, and polls use separately listed content capabilities. Holding one content capability grants no role-definition, member-management, visibility, archive, or deletion authority.

### Implemented T09 source paths and review boundary

The accepted policy table now has real approved profile/create source paths; future content owners remain unavailable. Current t09-a2 project governance definitions are:

| Exact keys | Source / PROJECT path | Delegable |
|---|---|---|
| `project.member.manage`, `project.role_assignment.manage`, `project.profile.update` | `SCOPED_ASSIGNMENT` / `PROJECT_ADMIN` | Yes, configured effective project administrators only; never ordinary role grants |
| `project.member_invitation.respond`, `project.membership.leave` | `BASELINE` / `PROJECT_SELF` | No; exact own target/relationship |
| `project.role_definition.manage`, `project.administrator.manage`, `project.owner.manage`, `project.visibility.manage`, `project.visitor_admission.manage`, `project.lifecycle.archive`, `project.lifecycle.restore`, `project.deletion.request`, `project.deletion.cancel` | `SCOPED_ASSIGNMENT` / `PROJECT_OWNER` | No |
| `project.deletion.hold`, `project.suspension.manage` | `SYSTEM_ROLE` / `PROJECT_PLATFORM_ADMIN` | No |
| `project.audit.read` | `SCOPED_ASSIGNMENT` / `PROJECT_READ`; lawful platform review inherits `SYSTEM_ROLE` | No |

The six Sources remain BASELINE, MEMBERSHIP, SYSTEM_ROLE, SCOPED_ASSIGNMENT, VISITOR_ASSIGNMENT, SERVICE_ASSIGNMENT; closed exact domain paths remain, without enum/source refactor. project.content.read retains VISITOR_ASSIGNMENT/VISITOR plus current admission/lifecycle. Existing project.create is now implemented true, MEMBERSHIP / PLATFORM scope / PROJECT_CREATE path, nondelegable, requiring current active Platform Membership/no effective creation restriction. New project.profile.update is implemented true, SCOPED_ASSIGNMENT / PROJECT / PROJECT_ADMIN, delegable only through administrator configuration. Normal profile writes need owner or that configured effective source plus mutable/version/If-Match/key; inherited platform review alone uses explicit PUT /platform/projects/{p}/interventions/profile with context/reason, not the owner endpoint. No extra recent password. Dynamic profileUpdate is source-only independently of mutable. Exact PROFILE history requires resourceId=projectId/current profile authority, not member.manage or role_assignment.manage, and never retains copied old/new profile text. Future content keys remain unassignable; explanations are not reusable permits.

Current eligible Platform Administration may read governance, member/owner rosters, manager invitation details, role definitions/configuration/assignments, owner proposals/responses, and lawful business audit/history without an intervention reason or recent password. Reads recheck current SSO/login/platform, exact project/resource and retention; they reveal only the business DTO and confer no ordinary owner/delegated write.

Actual platform write families are explicit intervention routes for membership invitation/removal, role/administrator governance, forced owner removal/narrow recovery, visibility/admission, archive/restore, and deletion request/cancellation on an owner's behalf. Each requires applicable context and reason, inspected versions/confirmation, required audit and owner-notification intents; operation-specific eligibility/state limits still apply. Ordinary member exit and invitation response remain exact self actions, not platform impersonation. Each owner-add approval, forced owner removal, recovery appointment and deletion initiation uses the initiating login's 900-second password evidence; no blanket password gate is added to reads or ordinary governance.

Ordinary owner addition requires an existing eligible project member and unanimous current owners under the project lock and `ownerSetVersion`; proposals have no artificial expiry, and owner-set changes stale pending consent. Last-owner voluntary exit/forced removal refuses. Only the zero-owner sole-deletion/demotion archive recovery may atomically create a new membership and `PLATFORM_INTERVENTION_REPLACEMENT` ownership, without revival, automatic restore/suspension lift/deletion reset/other-role grants.

Root deletion preserves required minimal immutable project audit, visibility attempts and owner-consent facts to their original two-year deadlines, with logical read expiry and existing BUSINESS retention. Deleted-project audit/history and the minimal tombstone are current-platform-review-only, not a former-owner ACL. This source mapping makes no final test, browser, deployment or whole-T09 acceptance claim.


## Work Capabilities

Approved T10/T11 catalog `t10-t11-a1` clean cutover; implementation/evidence remains separately tracked in . [Work contract](../collaboration/work-management.md) specifies the exact current-read and mutation boundaries. Six existing Sources remain unchanged; these are closed definitions, never prefix-derived grants.

| Exact keys | Source / scope / path | Delegation |
|---|---|---|
| `work.create` | MEMBERSHIP / PLATFORM / WORK_CREATE | No; current Member creates own PERSONAL |
| `work.edit`, `work.publish`, `work.archive`, `work.visibility.manage`, `work.visitor_admission.manage`, `work.attribution.manage`, `work.draft.delete`, `work.deletion.request`, `work.deletion.cancel` | BASELINE / WORK / WORK_OWNER | No; personal owner, explicit SYSTEM_ROLE intervention candidate only |
| `work.attribution.respond`, `work.attribution.withdraw` | BASELINE / WORK / WORK_SELF | No; exact self relation/request, no general read or manage |
| `work.deletion.hold` | SYSTEM_ROLE / WORK / WORK_PLATFORM_ADMIN | No |
| `project.work.create/edit/publish/archive/attribution.manage/draft.delete` (six exact keys) | SCOPED_ASSIGNMENT / PROJECT / PROJECT_WORK | Yes; ORDINARY, assignable; administrator configuration also permits these six |
| `project.work.deletion.request`, `project.work.deletion.cancel` | SCOPED_ASSIGNMENT / PROJECT / PROJECT_OWNER | No; OWNER_RESERVED |
| `work.read` | Existing VISITOR_ASSIGNMENT / WORK / VISITOR | Existing personal-work double gate, not an eighth visitor key |

Ordinary roles allow only the six project work business keys. Administrator configuration allows the old member.manage/role_assignment.manage/profile.update three plus those six; governance/unknown keys cannot leak into ordinary. `platform.content.read` remains unimplemented as a general content-domain capability: actual work Member audience reading does not claim its whole-domain installation.

WORK explanations bind exact WORK resourceId; project.work.* binds PROJECT resourceId=projectId and child execution additionally checks work.projectId. PLATFORM create has no resourceId. WORK_SELF accepts BASELINE only; WORK_OWNER and project work owner/business paths permit explicit SYSTEM_ROLE intervention candidates, never ordinary admin write bypass. Every write retains CURRENT_STATE_ON_EXECUTION/OPERATION_VALIDATION/CONFIRMATION_VERSION_AUDIT; deletion request additionally OPERATION_SPECIFIC_PASSWORD.

Manager-read is current support union of edit/publish/archive/attribution.manage/draft.delete, never create. PROJECT DRAFT exact creator with current same-project create support has only current-read, including after unpublish; not mutable/edit/publish, UNUSED/summary/MANAGEMENT/audit or unrelated pending access. Membership/role removal/expiry and parent read/suspension/deletion barriers still apply. Attribution does not grant read/manage. Personal/platform reading and published audience paths remain independent.

READABLE is current readable; MANAGEABLE is current manager/owner/platform authorization with frozen summaries, not every action executable; MINE is current readable AND personal owner=caller or project immutable creator=caller. Joining/owning/managing a project or attribution does not include another creator's work; former members may retain own created published works only through a still-valid normal audience path. Filters only narrow, cursor binds relationship. Files with uses follow current work read; UNUSED and inventory summaries require manager-read. Read never grants mutation.

## Announcement Capabilities

V1 uses one management capability per authoritative announcement scope. It does not split authoring, review, and publication into separate roles.

| Permission key | Ordinary authority | Platform administrator | Boundary |
| --- | --- | ---: | --- |
| `platform.announcement.manage` | None | Yes | Manages platform announcements. |
| `server.announcement.manage` | Server Administrator for that server | Yes | Manages announcements only in the assigned server. |
| `project.announcement.manage` | Project Owner, or Project Administrator when configured | By intervention | Manages announcements only in that project; no ordinary Project Role receives it in V1. |

Each management capability covers draft creation and editing, publication and correction, priority, pinning and pin order, expiration, acknowledgement requirement, archive and restoration, and withdrawal in its scope. It never changes the announcement's authoritative scope or audience through a role side effect.

### Announcement Reading and Acknowledgement

| Capability source | Boundary |
| --- | --- |
| `platform.content.read` | Lets an active Platform Member read ordinary published platform and server announcements in their effective lifecycle. |
| Project visibility or Project Membership | Determines member access to published project announcements. |
| `project.content.read` plus project and announcement visitor admission | Lets an explicitly authorized Platform Visitor read a published announcement in exactly one project. |
| `announcement.read` plus announcement visitor admission | Lets an explicitly authorized Platform Visitor read exactly one published platform or server announcement. |
| Announcement audience relationship | Lets a current audience member acknowledge a current revision that requires acknowledgement. It grants no agreement, vote, or management authority. |

### Announcement Permission Rules

- Announcement management grants no project role, server qualification, visitor assignment, voting eligibility, or authority over another scope.
- An announcement manager may inspect acknowledgement status only for the current revision when acknowledgement is required.
- Management authority alone does not permit browsing superseded revisions or withdrawn content. Such access requires the applicable audit or security-investigation authority and is itself audited.
- A Platform Administrator manages a project announcement only as Platform Project Intervention; direct read access alone is inherited and is not intervention.
- Losing the role or scoped assignment that supplied management authority ends it immediately; creating an announcement gives no lasting creator override.

## Poll Capabilities

V1 uses one management capability per authoritative poll scope. It does not split poll drafting, review, and opening into separate roles.

| Permission key | Ordinary authority | Platform administrator | Boundary |
| --- | --- | ---: | --- |
| `platform.poll.manage` | None | Yes | Manages platform polls. |
| `server.poll.manage` | Server Administrator for that server | Yes | Manages polls only in the assigned server. |
| `project.poll.manage` | Project Owner, or Project Administrator when configured | By intervention | Manages polls only in that project; no ordinary Project Role receives it in V1. |

Each management capability covers draft creation and editing, opening, early closure, future-deadline extension, cancellation, and archive in its scope. It cannot alter the frozen published poll contract, reopen a closed or cancelled poll, cast or alter another person's ballot, or execute a downstream governance action.

### Poll Participation and Results

| Capability source | Boundary |
| --- | --- |
| Poll audience | Permits discovery and reading of audience-visible poll information but never proves voting eligibility. |
| Current voting eligibility | Permits the principal to submit, atomically replace, or withdraw their own current ballot before effective closure. |
| `poll.read` plus poll visitor admission | Lets an explicitly authorized Platform Visitor discover and read exactly one published poll. |
| `poll.vote` plus a visitor-admitting frozen poll contract | Permits that visitor to satisfy the visitor portion of the eligibility rule for exactly one poll; it does not replace read access. |
| Frozen result-visibility rule | Determines when the audience may see aggregates; management authority does not bypass it. |
| Closed named-ballot rule | Exposes final current voter-to-selection associations to the poll audience only after valid closure. |
| Protected-ballot self access | Lets a voter inspect only their own currently retained protected-ballot association. |

### Poll Permission Rules

- Platform polls derive ordinary voting eligibility from active Platform Membership, server polls from an effective qualification for that server, and project polls from active Project Membership. Administrative authority alone grants none of these relationships.
- A poll manager obeys the same aggregate-result timing as the ordinary audience and cannot preview hidden results.
- A poll manager cannot inspect another person's protected ballot. That requires a platform-level security investigation with step-up authentication, a specific reason, and immutable audit evidence.
- Passing a decision poll records a governance conclusion only. A separately authorized actor must perform any role grant, whitelist change, ban, archive, deletion, session termination, or other protected operation.
- Losing the role or scoped assignment that supplied poll management ends that authority immediately; creating a poll gives no lasting creator override.
- A Platform Administrator manages a project poll only as Platform Project Intervention; inherited read access does not itself constitute intervention.

## Visitor Capability Catalog

Visitor content access is deny-by-default and requires two independent approvals: the content owner or manager must admit visitors for the resource or governing scope, and Platform Administration must give the principal a matching effective Visitor Access Assignment. Neither approval is sufficient alone.

| Visitor-grantable permission | Assignment scope | Additional content-side requirement | Boundary |
| --- | --- | --- | --- |
| `server.content.read` | One managed server | The individual announcement or poll admits visitors | Reads visitor-admitted published content for that server; grants no whitelist or vote. |
| `project.content.read` | One project | The Project Owner has enabled project visitor admission; announcements and polls must also admit visitors | Reads the project profile and eligible published project content; grants no membership or management. |
| `work.read` | One personal work | The Personal Work owner has enabled visitor admission | Reads that one published work only. |
| `announcement.read` | One announcement | The announcement manager has included visitors in its audience | Reads that one published platform or server announcement only. |
| `poll.read` | One poll | The frozen poll audience includes visitors | Reads that one published poll only. |
| `poll.vote` | One poll | The frozen poll contract admits visitors as eligible voters | Permits the visitor to vote only while separately able to read the poll and otherwise currently eligible. |
| `server.access.qualify` | One managed server | None; this is an access-qualification gate rather than content admission | Allows the visitor to apply for or hold a whitelist entitlement for that server; it does not itself grant Minecraft entry. |

### Visitor Capability Rules

- `platform.content.read` is membership-derived and never appears in a Visitor Access Link or Visitor Access Assignment.
- A missing, expired, shortened, or removed visitor assignment denies access even when content still admits visitors. Disabling visitor admission denies access even while an assignment remains recorded.
- Content admission never grants authority to every Platform Visitor automatically and never creates a visitor assignment.
- Visitor reading grants no publication, management, project membership, server qualification, audit, role, archive, or deletion authority.
- `poll.vote` never implies `poll.read`; `server.content.read` never implies `server.access.qualify`; and `server.access.qualify` never implies a whitelist entitlement.
- The double gate is evaluated on every protected read or vote using current state. Either reduction takes effect immediately for subsequent decisions.

## Audit and Investigation Capabilities

| Permission key or authority | Ordinary principal | Scoped administrator | Project owner | Platform administrator | Boundary |
| --- | --- | --- | --- | --- | --- |
| `audit.self.read` | Own records only | Own records | Own records | Own records | Reads only audit and security records explicitly disclosed to the current principal, with protected fields redacted. |
| `server.audit.read` | No | Server Administrator, assigned server only | No | Yes | Reads server business audit and redacted source indicators; full network evidence remains restricted. |
| `project.audit.read` | No | No general access for Project Administrator | Yes, own project | Yes | Reads project business audit, excluding Minecraft network evidence, another person's protected ballot, withdrawn restricted content, and platform security material. |
| `platform.audit.read` | No | No | No | Yes | Reads platform-wide ordinary audit under field-level restrictions. |
| `platform.audit.export` | No | No | No | Yes | Recent initiating-login SSO password/reason/confirmation/exact validated UTC query; ordinary retained metadata CSV only,31days/1000rows/4MiB. Immutable actor/query/count/digest evidence, no credential/free-reason/protected-content export or general audit-read delegation. |
| `platform.security_investigation.read` | No | No | No | Yes | Temporarily reveals specifically justified restricted evidence, such as recent full IP data, another person's retained protected-ballot association, or retained withdrawn content. |

A Project Administrator may see the normal revision, membership, or workflow history presented by a resource they are currently authorized to manage and receipts for their own actions. That operational history is not `project.audit.read`, does not expose unrelated governance or denied attempts, and cannot be exported as project audit.

### Implemented content investigation boundary — 2026-11-17

`platform.security_investigation.read` is a current Platform Member/Administrator operation, not ordinary content management or `platform.audit.read/export`. The concrete owners accept one announcement retained revision, or one protected-poll principal with bounded signed pagination. Every request requires a specific reason, explicit confirmation and password evidence from the initiating login within fifteen minutes. Missing or expired password evidence is `403 RECENT_AUTHENTICATION_REQUIRED`; unavailable custody/DB/session state remains unavailable under its existing authentication contract. No read ticket, prior receipt or prior successful investigation grants future disclosure.

Announcement historical-file disclosure uses a separate JSON POST carrying the exact revision, reason and confirmation; it rechecks the same authority and exact file reference before the private binary response. Descriptor access never authorizes an ordinary history download. Successful and denied attempts require immutable private exact-evidence and matching platform audit writes; a required audit failure releases no content. Expiry is checked logically before disclosure, not only by a background purge.

At valid protected closure plus two UTC calendar years, the governed process atomically moves final selections to fresh random identifiers with no actor, acceptance time, original UUIDv7 identifier/order or old-to-new mapping. All reconstructible ballot receipt/key/fingerprint/vote-audit/notification chains are destroyed. A still-retained investigation event is **not deleted early**: its original event ID, investigator, time and outcome remain until its own two-year expiry, while poll/subject/free reason and central target/before/after linkage are irreversibly removed in the exact internal hard-cutoff context. This narrow linkage expiry is not human audit editing. No incident exception can extend that hard final-association deadline.

UTC calendar-year retention is evaluated per anchor. Around leap-day closure, a pre-close ballot audit/receipt can expire slightly **after** the final-association hard cutoff. Such unexpired domain/platform events are not deleted early: exact governed hard-cutoff unlink clears poll/target/relations/free reason, and the actor-owned minimal receipt returns `pollId: null` without choices or access authority; key fingerprints are erased. Original actor/time/outcome and the original event/receipt deadline remain, with normal deletion at that deadline. This does not extend any protected association or allow a receipt to reconstruct it.

**V1 scope decision, 2026-11-18:** no role receives incident confirmation/preservation WRITE authority, manual retention extension or independent evidence-custody permission. `platform.security_investigation.read` permits audited reads only within existing retention and deletion boundaries; it never renews deadlines or preserves a hidden business copy. Existing server/project/work deletion-hold permissions remain separate and do not pause age-based retention or protected de-identification. This is an explicit V1 exclusion, not an unimplemented release gate; see [ADR-0031](../adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md).


## Deletion and Retention Authority

| Permission key or executor | Authority | Boundary |
| --- | --- | --- |
| `server.deletion.hold` | Platform Administrator | Places or removes a reasoned hold on a pending managed-server deletion. |
| `project.deletion.hold` | Platform Administrator | Places or removes a reasoned hold on a pending project deletion. |
| `work.deletion.hold` | Platform Administrator | Places or removes a reasoned hold on a pending personal- or project-work deletion. |
| Governed deletion process | Internal system process only | Executes an eligible request only after its waiting period and only when no cancellation or hold is effective; no human role receives a bypass permission. |
| Governed retention process | Internal system process only | Expires data according to its policy and cannot be manually directed to delete selected audit evidence early. |
| Deletion-suppression reconciliation | Internal recovery process only | Reapplies deletion roots and retention expiry after restore before recovered business data may be exposed. |

Permanent SSO-principal deletion is initiated and governed by SSO rather than a LAS LOG permission. LAS LOG consumes the authoritative lifecycle outcome, terminalizes the local principal, and performs the already defined descendant cleanup without allowing a LAS LOG role to veto the SSO decision.

## Recovery Authority

Recovery Administrator is a short-lived host-authorized authority and not a temporary Platform Administrator. Its capabilities cannot be inserted into a system role, project role, visitor assignment, or remote API client.

| Recovery capability | Recovery Administrator | Ordinary Platform Administrator | Boundary |
| --- | ---: | ---: | --- |
| Inspect platform-administrator state | Yes | Yes through ordinary administration | Recovery view contains only the state needed to repair administration. |
| Suspend an inaccessible platform administrator | Yes | Yes through ordinary administration | Requires the active recovery claim and independent recovery audit. |
| Create one formal Platform Administrator | Yes | Yes through ordinary administration | Recovery may create exactly one and ends immediately after successful repair. |
| Close recovery mode | Yes | Not applicable | Ends the claim and all remaining recovery authority. |
| Read this recovery's audit | Yes | Yes after recovery | Does not grant access to ordinary platform, server, project, content, or export data. |

Backup restoration, database repair, and host recovery are infrastructure operations authorized by operating-system access, not LAS LOG business permissions. A restored service remains unavailable to ordinary users until deletion-suppression and retention reconciliation complete.

## Cross-Domain Enforcement Rules

- Audit evidence is append-only to human administrators. No permission permits editing an event or deleting it before governed expiry.
- No human or service may impersonate a user or acquire a user's LAS LOG session to exercise that user's authority.
- Platform Administrator inheritance never bypasses SSO denial, permanent-principal deletion, platform suspension, resource lifecycle, a server ban applicable to gameplay, visitor double-gating, poll privacy, or a deletion waiting period.
- Authorization reductions are enforced before a success response and invalidate affected current authorization state according to the established immediate-effect rules.
- A dependency outage never creates authority. Protected operations fail closed after any permitted current cache expires; established Minecraft connections follow their separately defined availability rule.
- Every service principal is dedicated, scoped, independently revocable, and prohibited from receiving a human administrative role.

## Matrix Status

The V1 business permission catalog and role-to-capability boundaries are complete. API routes, persistence schemas, policy-evaluation inputs, error codes, cache contracts, and acceptance tests remain implementation contracts and are designed separately.
