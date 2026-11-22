# Platform Onboarding

[W07-P](w07-business-text-retention-contract.md) V36 extends the required root→retention startup with an independent BUSINESS lane before activation. Exact-source pending work/shared invitations remain protected; only eligible historical text/digests are erased, not membership/current authority or key/outcome tombstones. Ordinary probe-only defaults and independent ledger provisioning/recovery obligations remain;837 local JVM/SDK/BFF/host tests verify this boundary, not complete production recovery. Earlier release snapshots below historical.

## Boundary

V35 / [W07-O](w07-retention-audit-export-contract.md) extends the startup gate: after validated independent root replay, eligible shared/security retention is reconciled at a fixed cutoff before business activation. Safety-pinned work is preserved and visible in aggregates; this is not whole-platform or production restore release. Platform-only ordinary CSV export and explicit status are part of the current822-test/145unit+145browser local boundary; earlier release snapshots below are historical.

V34 / [W07-N](w07-server-deletion-contract.md) requires explicit independent ledger configuration and completed server-root replay before onboarding business activation. The user selected a separate independently backed-up database on the existing PostgreSQL service, not a second required instance. Missing/wrong/older/incomplete ledger state blocks startup; disabling a deletion setting cannot bypass restoration. Ordinary probe-only mode has no ledger dependency. [Operator procedure](server-deletion-operations.md);798 JVM/SDK/BFF/host zero skips and141unit+141browser locally verify this boundary, not full production restore/retention or SSO acceptance. Earlier release snapshots below are historical.

Current [W07-L](w07-member-invitation-entitlements-contract.md) (2026-10-20) implements optional server attachments on single-recipient MEMBER_INVITATION, on [K's independent-source model](w07-multiple-entitlements-contract.md). Signing1–10 current server references requires initiating-login recent password, reason/confirmation/inspected versions; receiving requires explicit per-server current-rule consent. Membership, own acceptances, independent MEMBER_INVITATION sources, capacity and required audit/notification intents commit atomically. Verified invitation inspection gives only purpose-bound rule views for offered usable servers, including an unentered prospect; it does not widen general content/server audience. Existing member no-consumption and completed historical nonrevival remain. V32/`w07-l1`41 definitions;753 backend/SDK/BFF/host zero skips plus133unit+132browser pass. Earlier W05 snapshot boundaries below are historical; game/live SSO/retention remain open.

Local W05-A–H supplies invitations/host/admin/inbox/access/own profile/individual scoped assignments and atomic invitation snapshots. Migration/login/callback never seeds authority. [Latest H](w05-scoped-invitation-contract.md) records396 tests/zero skips,340PG+6Linux/front52+50. Actual resource owners/server rules/future cleanup/realWindows-SSO remain open; W05 is not complete.

[C](w05-administrator-governance-contract.md) implements assignment/lastusable. [E](w05-access-governance-contract.md) adds preview-bound suspend/restore/demote/atomic platform cleanup. Future owners register exact matching participants and prove complete effects before roles; registry does not implement absent domains. Suspension preserves identity/relationship facts but blocks protected use; restoration revives no ended relationship. Promotion after demotion requires a new invitation.

[D](w05-notification-contract.md) delivers safe recent100/explicitread/admin backlog, including E access/member hints. Suspended users retain notices but cannot read until restoration. [W07-M](w07-whitelist-reminders-contract.md) adds own global ordinary reminder preferences/current whitelist support-union hints, without changing entry or security/lifecycle notifications. General rich content/paging/retention remain open; DELIVERED is inbox, not viewed/read.

[Profile](w05-profile-contract.md) and [ADR-0027](adr/0027-own-profile-fields-are-laslog-owned.md) separate LASLOG display name, biography, optional avatar and private QQ from SSO identity and authority. A member can read eligible profiles' text and avatars; a visitor only sees another user's avatar. No anonymous profile or public lookup. QQ is for member contact, self-reported and not verified; only the owner and a currently authorized contact manager using an explicit audited lookup can see it.

[G](w05-visitor-assignment-contract.md) governs independent per-principal capability/scope/expiry assignments and resource-owned double gates, preserving them across membership changes. [H](w05-scoped-invitation-contract.md) adds `SCOPED_VISITOR`:1–10 sealed immutable capability/resource/absolute-expiry entries, recent initiating-session password for administrator issuance, and explicit atomic redemption into independent assignments. Replays return history without renewing ended grants; link expiry/revocation affects future redemption only. Absent production resource owners make scoped issuance unavailable; snapshot/grant metadata is not resource ALLOW. Member/basic invitations carry no visitor grants, and member-attached server entitlements remain future owning work.

- SSO owns account registration, credentials, authentication, and global account lifecycle.
- LAS LOG owns whether an authenticated SSO principal may establish a LAS LOG profile and whether that person enters as a platform visitor or platform member.
- A LAS LOG invitation never creates, prevents, or limits use of an SSO account in another first-party service.

## Invitation-Only Entry

- Every person's first entry to LAS LOG requires a valid LAS LOG onboarding invitation.
- Possession of a valid SSO account or identity token alone does not create a LAS LOG profile, visitor relationship, or member relationship.
- A person without an SSO account may follow the invitation through SSO registration; a person with an account signs in normally. Both return to LAS LOG to redeem the invitation after authentication.
- Redemption of a visitor access link creates a platform visitor relationship when the principal has no LAS LOG profile, then applies the configured visitor-grantable access.
- Redemption by an existing visitor or member preserves that platform relationship and only adds or extends the configured visitor access assignment.
- A single-recipient `MEMBER_INVITATION` establishes a platform member relationship.
- After successful onboarding, ordinary later login requires no new invitation.

## Invitation Authority and Issuance

- Only a platform administrator may create any LAS LOG onboarding invitation.
- A visitor access link may permit one or multiple distinct redeemers. A multi-redemption link has a mandatory maximum redemption count and link expiration.
- Each authorization principal may redeem the same visitor access link at most once. A repeated request returns the original result and never renews the grant again.
- The platform administrator configures visitor-grantable access and its lifetime before issuing the link.
- Link configuration becomes immutable after its first successful redemption; different access requires a new link.
- Each successful redemption creates an independent visitor access assignment bound to that principal. Concurrent redemption of the final available place must admit at most one principal.
- Revoking a link prevents later redemption but does not revoke assignments already created from it.
- A visitor access link may only add capabilities or extend effective access. Authority removal, scope reduction, or expiration shortening is performed directly by a platform administrator and takes effect without waiting for user redemption.
- After redemption, a platform administrator may change that visitor's access assignments individually.
- A visitor access assignment may have an explicit expiration or remain indefinite, and may be removed without deleting the visitor's SSO account or LAS LOG profile.
- Member invitations remain single-recipient and single-use and cannot be issued as shared links.
- Server administrators, project owners, and project administrators cannot create LAS LOG onboarding invitations.

## Link Lifetime and Redemption Accounting

- A member invitation and visitor access link is valid for seven days by default and may be configured for at most 30 days.
- Every visitor access link has a finite redemption limit. A single-person link has a limit of one; a shared link uses the finite limit selected by the platform administrator.
- Link expiration controls future redemption only and never shortens or ends assignments already created from it.
- A platform administrator may revoke an active link at any time. `EXPIRED`, `EXHAUSTED`, and `REVOKED` are terminal link outcomes and a new link is required for later issuance.
- Configuration becomes immutable after the first successful redemption.
- The same SSO issuer and subject may redeem one link at most once. Repeating a completed request returns the original result without consuming another place or extending access again.
- A redemption place is consumed only when profile onboarding, relationship establishment when needed, and every configured access assignment commit successfully as one transaction.
- A new member or visitor becoming a member must have a valid QQ number in the same redemption transaction; previously saved QQ can be reused without displaying it in invitation inspection. Visitor-link redemption never asks for QQ. Existing members without QQ are asked to fill it on their own profile without re-redeeming or blocking their other access.
- Authentication failure, eligibility denial, account-state denial, or transaction failure consumes no place.
- Concurrent attempts for the final available place admit at most one new principal.
- A principal under LAS LOG platform access suspension, SSO deactivation, or SSO deletion pending cannot redeem a link.
- Link history remains inspectable after its terminal outcome, including issuer, immutable configuration, successful redeemers, timing, and final state.

## Invitation Targeting

- V1 may create a targeted invitation only for an authorization principal already known to LAS LOG.
- Targeting binds the invitation to the known immutable SSO issuer and subject. Username, display name, QQ identifier, and Minecraft UUID are never targeting keys.
- A different authenticated principal receives a non-identifying target-mismatch result and consumes no redemption place.
- A person with an SSO account but no LAS LOG profile uses an untargeted invitation. Before confirmation, LAS LOG displays the currently authenticated SSO account and provides a switch-account path because successful redemption cannot be transferred.
- A member invitation may be targeted or untargeted but remains single-recipient and single-use. A single-person visitor link may be targeted or untargeted; a multi-redemption visitor link is necessarily untargeted.
- LAS LOG does not call or proxy SSO's human-administrator user-search API, and LAS LOG platform administrators are never elevated to SSO administrators for invitation targeting.
- A future requirement to target SSO principals unknown to LAS LOG requires a dedicated, least-privilege internal SSO lookup contract. Until that contract exists, the capability is unavailable rather than emulated with elevated credentials.

## Platform Relationships

- A platform visitor has a persistent SSO-backed LAS LOG profile but no platform membership.
- A platform member has a LAS LOG-owned platform-member relationship independent of SSO account status and administrative roles.
- Project creation requires an active platform-member relationship; describing eligibility positively prevents suspended or ended relationships from qualifying merely because they are not labelled as visitors.
- Audience and action eligibility must distinguish public users, authenticated platform visitors, and platform members.
- Platform membership, server access, project membership, and administrative authority are separate facts and never imply one another unless an explicit business rule says so.
- Every active platform member may read ordinary published platform and server announcements, works, and visible polls without an additional per-server content grant or Minecraft whitelist entitlement.
- The member read baseline excludes vote submission, project-private content, drafts, moderation material, audit evidence, and every administrative operation. Voting eligibility is evaluated separately by the poll's platform, server, or project scope.
- Minecraft server qualification is the only ordinary server-access item that may be attached to a member invitation; each configured server entitlement remains independent, may expire or be removed, and requires acceptance of the current server rules.
- Attached-member signing uses recent initiating-login15-minute password evidence, required reason/confirmation and exact inspected server revisions. Acceptance of all current offered rules is atomic with membership and every independent source; a ban/pending application/archive/expiry/stale consent/failure rejects the whole first redemption without consuming capacity. Existing visitor sources are neither overwritten nor converted; receiving alone requires no extra password. Already-member acceptance still consumes nothing and creates no attached grant.

## Visitor Promotion

- Only a platform administrator may issue a single-recipient, single-use member invitation to an existing visitor.
- The visitor must authenticate and redeem the invitation to accept platform membership; V1 does not silently promote a person without their participation.
- Redemption activates a platform-member relationship on the existing authorization principal and profile rather than creating a duplicate profile.
- Existing visitor access assignments remain independent and continue until their own expiration or removal, because platform membership does not imply every scoped activity or server capability.
- The new member receives baseline member eligibility, including project creation and member-audience access.
- A visitor access link never establishes or upgrades platform membership.
- Opening a member invitation as an existing member returns an already-member result without consuming the invitation.
- Promotion records and notifies the invitation issuer, accepting principal, time, and before-and-after platform relationship.

## Membership Removal and Platform Access

- A platform administrator may remove a platform-member relationship with a recorded reason and notification.
- Membership removal returns the persistent LAS LOG profile to platform-visitor status rather than deleting the profile or denying all login.
- Member-only eligibility, including member-audience content and project creation, ends immediately.
- Independent visitor access assignments remain effective until their own expiration or explicit removal.
- If the administrator also intends to remove visitor-grantable access, each reduction is explicit and audited rather than an implicit side effect of demotion.
- Becoming a member again requires acceptance of a new single-recipient member invitation.
- A separate LAS LOG platform access suspension prevents protected use regardless of membership or visitor grants while preserving the SSO account, LAS LOG profile, and business history.

### Responsibility Cleanup

- A platform visitor cannot retain a platform, server, or project administrative assignment, project ownership, project administration, or ordinary project membership.
- Before membership removal, the operator sees the complete affected-role, ownership, and membership impact and confirms it with step-up authentication.
- The final platform administrator cannot be demoted; another platform administrator must first become effective.
- Every other platform-administrator and server-administrator assignment held by the person ends with the membership relationship.
- Every ordinary project-role assignment, project-administrator assignment, and project-membership relationship held by the person ends with the membership relationship.
- If a project has another owner, the demoted person's ownership ends and the project continues under the remaining owners.
- If the person is a project's sole owner, that project is archived for platform intervention and may later receive a new owner or proceed through deletion governance.
- Authored works and historical shared content are not deleted; attribution continues to the persistent visitor profile.
- The affected person, remaining project owners, and affected server administrators receive the applicable notifications.
- Membership removal and every required responsibility transition commit atomically. Failure leaves the person as a member and avoids a state in which a visitor still holds prohibited authority.
- Every member-held whitelist entitlement ends when the person becomes a visitor, affected active server connections are terminated, and pending whitelist or renewal applications close without a rejection cooldown. Server bans and historical records remain unchanged. Any later access requires a new visitor-eligible application or grant and never revives the former entitlement.

## Visitor-Grantable Capability Boundary

- A platform administrator configures visitor access only from a release-controlled catalog explicitly classified as visitor-grantable; arbitrary permission keys are never accepted.
- The V1 catalog contains `server.content.read`, `project.content.read`, `work.read`, `announcement.read`, `poll.read`, `poll.vote`, and `server.access.qualify` with the resource scopes defined in the permission matrix.
- The catalog excludes project creation, publishing or content management, platform/server/project administration, invitation issuance, whitelist review or management, bans and appeal review, membership/role/ownership governance, audit access or export, archive, permanent deletion, and other lifecycle authority.
- The exact stable permission keys and resource scopes are defined with each owning business domain. An unknown or unclassified key grants nothing.
- Only platform administration may establish or expand a visitor's permitted server scope. A server administrator may process whitelist business inside an already effective visitor scope but cannot use a direct whitelist grant to admit a visitor for whom platform administration has not authorized that server.
- Every visitor content read requires both a matching effective visitor assignment and visitor admission by the content owner or manager. Neither side may bypass the other, and all absent combinations deny by default.

### Configuration Experience

Every onboarded visitor receives a non-configurable self-service baseline: ordinary LAS LOG login, permitted editing of their own profile, viewing their own notifications and authorization explanation, and security/session self-service. It includes no protected platform, server, project, work, announcement, or poll content. Removing that baseline requires a platform access suspension rather than individual permission deletion.

For additional access, the platform administrator starts from one of these V1 presets and may refine it only within the visitor-grantable catalog:

- `BASIC_VISITOR`: no additional capability beyond the visitor baseline.
- `INTERACTIVE_VISITOR`: visitor-eligible poll and activity participation.
- `SERVER_VISITOR`: application or direct visitor access for explicitly selected servers.

The interface displays human-readable capabilities together with their exact scope and expiration rather than an ambiguous broad-access label. Presets are creation aids, not roles: a link stores an immutable capability snapshot, later preset changes affect no existing link or assignment, and individual post-redemption changes create explicit assignment history.

## Still Open

No onboarding-domain authorization decision remains open before API, persistence, and acceptance-test contracts are defined.
