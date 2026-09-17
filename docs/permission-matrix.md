# LAS LOG V1 Permission Matrix

## Decision Model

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
| `session.self.manage` | `BASELINE` | Yes | Yes | Yes | Views and ends the current principal's LAS LOG sessions and Minecraft connections; it does not manage SSO sessions. |
| `authorization.self.explain` | `BASELINE` | Yes | Yes | Yes | Explains the current principal's own effective LAS LOG decision without exposing restricted evidence. |
| `platform.content.read` | `MEMBERSHIP` | No | Yes | Yes | Covers ordinary published member-audience platform and server content, not project-private content, voting, drafts, audit, or management. It is never visitor-grantable. |
| `project.create` | `MEMBERSHIP` | No | Yes | Yes | Also requires an active member relationship and no project-creation restriction. |
| `platform.invitation.manage` | `SYSTEM_ROLE` | No | No | Yes | Creates, inspects, and revokes LAS LOG visitor links and member invitations. |
| `platform.visitor_access.manage` | `SYSTEM_ROLE` | No | No | Yes | Establishes, extends, shortens, and removes visitor access assignments. |
| `platform.membership.manage` | `SYSTEM_ROLE` | No | No | Yes | Governs platform-member admission and removal; promotion still requires invitation acceptance. |
| `platform.access_suspension.manage` | `SYSTEM_ROLE` | No | No | Yes | Applies and removes LAS LOG platform access suspension with reason, notification, and audit. |
| `platform.administrator.manage` | `SYSTEM_ROLE` | No | No | Yes | Governs the Platform Administrator role while preserving at least one usable platform administrator. |
| `platform.audit.read` | `SYSTEM_ROLE` | No | No | Yes | Reads platform audit within field-level privacy and investigation restrictions. |
| `platform.audit.export` | `SYSTEM_ROLE` | No | No | Yes | Requires step-up authentication and creates immutable export audit evidence. |
| `platform.authorization.explain` | `SYSTEM_ROLE` | No | No | Yes | Explains another principal's decision without impersonating that principal or issuing a session. |

Platform announcement and poll capabilities are listed in their owning content-domain sections rather than hidden inside a broad platform-management permission.

## Platform Role Rules

- V1 defines no independently assignable invitation administrator, membership administrator, or audit administrator role.
- Every ordinary platform-wide administrative capability is supplied by the Platform Administrator system role. Platform administrators also inherit business authority in server and project scopes, subject to the already defined intervention, reason, notification, step-up, and audit requirements.
- Baseline and membership capabilities remain explicit permission checks so endpoints and tests use stable action names, but they cannot be inserted into arbitrary roles or assignments.
- Recovery Administrator is excluded from the ordinary matrix. It is a short-lived host-authorized recovery capability with its own constrained action set and cannot exercise inherited platform business authority.

## Managed Server Lifecycle Capabilities

These capabilities belong only to the Platform Administrator system role. A Server Administrator cannot receive or delegate them.

| Permission key | Platform administrator | Server administrator | Boundary |
| --- | ---: | ---: | --- |
| `server.create` | Yes | No | Creates a new managed-server identity and initial configuration. |
| `server.lifecycle.archive` | Yes | No | Archives an active server with reason, notification, and audit. |
| `server.lifecycle.restore` | Yes | No | Restores an archived server; application intake remains paused until explicitly reopened. |
| `server.deletion.request` | Yes | No | Starts the 30-day permanent-deletion waiting period for an archived server. |
| `server.deletion.cancel` | Yes | No | Cancels a pending deletion request before execution. |
| `server.deletion.hold` | Yes | No | Places or removes an audited administrative hold on pending deletion. |
| `server.administrator.manage` | Yes | No | Grants, expires, or revokes the fixed Server Administrator role for one server. |
| `server.credential.rotate` | Yes | No | Rotates the dedicated game-gateway service credential for one server. |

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
| `server.whitelist_entitlement.grant` | Yes | Yes | Directly grants an entitlement when no submitted application must be reviewed. |
| `server.whitelist_entitlement.extend` | Yes | Yes | Extends an effective entitlement with reason, notification, and audit. |
| `server.whitelist_entitlement.remove` | Yes | Yes | Administratively ends an entitlement with reason, notification, and audit. |
| `server.ban.manage` | Yes | Yes | Imposes or lifts a server-scoped account ban, subject to self-conflict rules. |
| `server.ban_appeal.review` | Yes | Yes | Decides an appeal, except when the acting administrator is the ban subject. |
| `server.session.read` | Yes | Yes | Reads active and recent Minecraft connections for this server with restricted source evidence. |
| `server.session.end` | Yes | Yes | Ends a connection in this server with a recorded reason and audit. |
| `server.audit.read` | Yes | Yes | Reads server-scoped business audit with network evidence redacted by policy. |
| `server.announcement.manage` | Yes | Yes | Uses the announcement lifecycle only within this server. |
| `server.poll.manage` | Yes | Yes | Uses the poll lifecycle only within this server. |

## Server Participant Self-Service

| Permission key | Visitor | Platform member | Boundary |
| --- | ---: | ---: | --- |
| `minecraft.identity_link.self.manage` | Yes | Yes | Views, completes, or removes the current principal's premium UUID links through the binding-challenge rules. |
| `server.relationship.self.read` | Yes | Yes | Reads only the current principal's applications, entitlements, cooldowns, bans, appeals, and disclosed outcomes. |
| `server.whitelist.apply` | With effective `server.access.qualify` | Yes | Also requires open intake, accepted current rules, no blocking ban or cooldown, and other application eligibility. |
| `server.whitelist.renew` | With effective `server.access.qualify` | Yes | Requires an effective expiring entitlement inside its renewal window. |
| `server.whitelist.surrender` | Yes, for own entitlement | Yes, for own entitlement | Ends only the current principal's entitlement and does not remove a ban or visitor assignment. |
| `server.ban_appeal.submit` | Yes, for own ban | Yes, for own ban | Requires an appeal-eligible current ban and follows rate and lifecycle rules. |
| `server.offline_join_pass.issue` | With effective `server.access.qualify` and entitlement | With effective entitlement | Issues a short-lived pass for the current principal and target server; it grants no new qualification. |
| `session.self.manage` | Yes | Yes | Reads and ends only the current principal's LAS LOG and Minecraft sessions, as defined in the platform baseline. |

A visitor's whitelist entitlement is effective only while at least one matching `server.access.qualify` assignment remains effective. Server administration may process an eligible visitor's whitelist business but cannot create or expand that outer visitor scope.

## Minecraft Gateway Service Capabilities

Each game gateway authenticates as a dedicated `SERVICE_ASSIGNMENT` limited to its own managed server. A gateway credential is never shared with a human account or reused as a browser client credential.

| Permission key | Game gateway | Boundary |
| --- | ---: | --- |
| `minecraft.binding_challenge.create` | Yes | Creates a short-lived, single-purpose premium UUID binding challenge for its server connection flow. |
| `minecraft.access.evaluate` | Yes | Requests an authoritative allow-or-deny decision for one presented server, UUID, and connection. |
| `minecraft.connection.report` | Yes | Reports connection establishment, termination, and permitted minimal source signals for its own server. |
| `minecraft.disconnect.execute` | Yes | Receives and executes a LAS LOG disconnect instruction only for a connection owned by that gateway. |

## Server Permission Rules

- Server Administrator covers routine content, rules, player access, bans, connections, announcements, polls, and resources in the assigned server, but never server creation, archive, permanent deletion, administrator appointment, service-credential rotation, or project governance.
- A Server Administrator may approve or directly grant their own whitelist entitlement with explicit self-review audit, but cannot impose, lift, or review an appeal for a ban against themselves. Another administrator for that server or a Platform Administrator must act.
- Server archive blocks mutable routine server operations without deleting historical relationships. Restoration does not automatically reopen application intake.
- Server announcement and poll permissions do not widen their audience or voting eligibility and do not confer Minecraft qualification.
- No project role, project ownership, whitelist entitlement, or server content visibility implies Server Administrator authority.

## Project Membership Admission

Project membership is established by invitation and acceptance rather than direct addition. Only an active Platform Member may accept and become a Project Member; a Platform Visitor cannot hold project membership.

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

### Project Governance Rules

- V1 has no project-to-managed-server association, server project directory, or project-to-game-server integration permission.
- Project Administrator assignments and ordinary project-role assignments may expire. Project Owner status does not expire automatically.
- Losing Project Membership immediately ends every dependent administrator and ordinary-role assignment. Ownership is governed separately and cannot be silently removed as an ordinary membership side effect.
- Platform Administrator actions shown as intervention are not routine project governance: they require an applicable violation, security event, owner unavailability, dispute, or owner request, together with a reason, owner notification, and audit.
- Project archive blocks mutation except the owner-reserved restoration and deletion-governance actions that are valid for the archived state. Platform suspension overrides normal owner and delegated operation until lifted.
- Project works, announcements, and polls use separately listed content capabilities. Holding one content capability grants no role-definition, member-management, visibility, archive, or deletion authority.

## Work Capabilities

### Personal Works

Personal-work management authority comes from ownership by the current authorization principal and is not assignable to another role. V1 has no personal-work collaborator role.

| Permission key | Active platform member | Personal-work owner | Platform administrator | Boundary |
| --- | ---: | ---: | ---: | --- |
| `personal.work.create` | Yes | Not applicable | Yes | Creates a personal work owned by the current principal; a Platform Visitor cannot create one. |
| `personal.work.edit` | No | Yes | By intervention | Edits the current draft or prepares a new revision subject to lifecycle rules. |
| `personal.work.publish` | No | Yes | By intervention | Publishes or unpublishes the work and creates immutable revisions where required. |
| `personal.work.archive` | No | Yes | By intervention | Archives or restores the work without changing its identity. |
| `personal.work.visibility.manage` | No | Yes | By intervention | Selects `MEMBER_VISIBLE` or `PRIVATE`; it does not create visitor grants. |
| `personal.work.visitor_admission.manage` | No | Yes | By intervention | Enables or disables the work-owner side of visitor access; it never creates a visitor assignment. |
| `personal.work.attribution.manage` | No | Yes | By intervention | Creates or cancels attribution requests and removes current attribution under the consent rules. |
| `personal.work.draft.delete` | No | Yes | By intervention | Permanently deletes only a draft that has never been published. |
| `personal.work.deletion.request` | No | Yes | On the owner's behalf only by intervention | Starts the seven-day request for a work that has ever been published. |
| `personal.work.deletion.cancel` | No | Yes | By intervention | Cancels that request before execution. |

An active Platform Member may create a personal work even when they hold no project role. Later loss or suspension of Platform Membership prevents new creation and management as defined by account lifecycle rules but does not silently transfer ownership.

### Project Works

| Permission key | Project owner | Project administrator role | Ordinary project role | Platform administrator | Boundary |
| --- | ---: | ---: | ---: | ---: | --- |
| `project.work.create` | Yes | If configured | If assigned | By intervention | Creates a work owned by this project. |
| `project.work.edit` | Yes | If configured | If assigned | By intervention | Edits drafts or prepares a replacement published revision. |
| `project.work.publish` | Yes | If configured | If assigned | Publishes and unpublishes project works. |
| `project.work.archive` | Yes | If configured | If assigned | Archives and restores project works. |
| `project.work.attribution.manage` | Yes | If configured | If assigned | Manages attribution requests and current attribution under the consent rules. |
| `project.work.draft.delete` | Yes | If configured | If assigned | Permanently deletes only a never-published project-work draft. |
| `project.work.deletion.request` | Yes | No | No | On an owner's behalf only by intervention | Starts the seven-day request for a project work that has ever been published. |
| `project.work.deletion.cancel` | Yes | No | No | By intervention | Cancels that request; no delegated role receives this authority. |

Owners select project-work capabilities independently when defining an ordinary role or configuring the Project Administrator role. Possessing `project.work.edit` does not imply create, publish, archive, attribution, or deletion authority.

### Work Reading

| Permission or source | Reader | Boundary |
| --- | --- | --- |
| Personal ownership | Personal-work owner | Reads the owner's own draft, published, archived, and deletion-pending representations permitted by lifecycle rules. |
| `platform.content.read` | Active Platform Member | Reads a published `MEMBER_VISIBLE` personal work, never a private work or draft. |
| `work.read` | Effective visitor assignment plus work visitor admission | Reads exactly one identified published personal work while both gates and its lifecycle permit; it grants no access to other or future works. |
| Project Membership | Active Project Member | Reads published project content according to the project's effective visibility and reads drafts only when a separate work-management capability requires it. |
| `project.content.read` | Effective visitor assignment plus project visitor admission | Reads eligible published content in exactly one identified project without management authority; an announcement or poll must also include visitors in its frozen audience. |
| Platform Administrator inheritance | Platform Administrator | Reads every work directly; mutation on an owner's behalf remains an audited intervention. |

### Work Permission Rules

- Read access never implies edit, publication, attribution, archive, or deletion authority.
- Authorship and contributor attribution grant no read or management capability beyond the audience rules that already apply.
- No Project Administrator or ordinary Project Role may receive permanent-deletion authority for a work that has ever been published.
- A project archive or platform suspension overrides descendant work operations without rewriting each work's stored role assignments or lifecycle state.
- Permanent deletion of a project or principal deletes descendant works under that deletion root rather than requiring independent work permission checks or new waiting periods.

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
| `platform.audit.export` | No | No | No | Yes | Requires step-up authentication and records the query, reason, actor, scope, time, and exported result. |
| `platform.security_investigation.read` | No | No | No | Yes | Temporarily reveals specifically justified restricted evidence, such as recent full IP data, another person's retained protected-ballot association, or retained withdrawn content. |

A Project Administrator may see the normal revision, membership, or workflow history presented by a resource they are currently authorized to manage and receipts for their own actions. That operational history is not `project.audit.read`, does not expose unrelated governance or denied attempts, and cannot be exported as project audit.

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
