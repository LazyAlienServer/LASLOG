# Whitelist Management

The whitelist governs LAS LOG account eligibility for one managed Minecraft server. It does not replace Minecraft identity and authentication. Local business state or a pending execution command is not proof of physical admission or disconnection; [W09-I schedules natural-expiry enforcement](../minecraft-gateway/natural-expiry-contract.md).

- [Business text retention](../platform/business-text-retention-contract.md) ([ADR-0032](../adr/0032-retain-ended-business-text-for-two-years.md)): covered application/review, entitlement, member-invitation and ban/appeal text is retained until two calendar years after the record ends and related pending work resolves. A protected entitlement can preserve its shared invitation reason across servers. Logical expiry masks text and changes the current ETag before the worker erases it; the UI distinguishes expired from never provided. Numeric revisions, decisions, rule/source/actor references and cooldown/ban facts survive text cleanup.
- [Permanent deletion and recovery](server-deletion-contract.md): governed execution erases only the server root and its dependent data. The independently restored suppression ledger on the existing PostgreSQL service is replayed on startup so older business restores cannot revive deleted roots; unrelated sources and profiles survive.
- [Whitelist reminders and preferences](whitelist-reminders-contract.md) ([ADR-0029](../adr/0029-remind-current-whitelist-support-union.md)): reminders use the current support union. Required receipt, audit, outbox and inbox writes commit atomically, with a final deadline check.

## Confirmed Domain Boundary

[Independent entitlement sources](multiple-entitlements-contract.md) ([ADR-0028](../adr/0028-preserve-independent-whitelist-entitlement-sources.md)): support is the union of eligible sources, never an overwrite or merge. A direct grant adds a source; a pending application still prevents bypass. Ending one source does not end other sources. Initial applications require no effective support; renewals target an exact source. Ban, archive and account restrictions are separate, and derived support is checked against current deadlines rather than treated as game admission.

[Member-invitation entitlements](member-invitation-entitlements-contract.md) use the independent `MEMBER_INVITATION` source with no artificial application or direct-grant actor. The sealed issuer, reason and invitation and the recipient's exact rule acceptance remain immutable provenance, subject to the business text retention policy. Signing requires recent password evidence from the initiating login; redemption requires explicit current consent per server and commits membership, all grants, capacity, audit and notification atomically. Existing sources and visitor-support dependencies are preserved. Bans, pending applications, archive, expiry and stale rules cannot be bypassed; historical redemption cannot extend or revive a source. Invitation-specific rule preview exposes only verified offered scopes and grants no content-reading authority.

- A whitelist application is submitted by one LAS LOG authorization principal for their own account on one Minecraft server.
- An application never targets a Minecraft UUID.
- Neither a premium nor an offline UUID link is required to apply. Actual gameplay admission requires the applicable identity link and authentication; an offline player must be the current binding owner and confirm every new gateway connection in the browser.
- An approved application and a current whitelist entitlement are separate facts.
- Approval creates a whitelist entitlement.
- Removing an entitlement does not rewrite the outcome of the application that originally created it.
- A later application is a new historical record rather than a reopened application.

## Application Lifecycle

An application begins in `SUBMITTED` and may make exactly one terminal transition:

- `SUBMITTED -> APPROVED`: the reviewer approves the request and a separate whitelist entitlement is created.
- `SUBMITTED -> REJECTED`: the reviewer rejects the request.
- `SUBMITTED -> WITHDRAWN`: the applicant withdraws the request before review.
- `SUBMITTED -> CLOSED`: the system ends the request because the server entered a lifecycle state in which review can no longer proceed; this is not a rejection and creates no rejection cooldown.

V1 has no server-side draft, additional-information, in-review, automatic-expiry, or reopen state.

## Invariants

- One principal may have at most one `SUBMITTED` application for the same server.
- A principal with any currently effective whitelist support cannot submit another initial application for that server; renewal selects one exact independently governed source.
- Only the applicant may withdraw their own `SUBMITTED` application.
- `APPROVED`, `REJECTED`, `WITHDRAWN`, and `CLOSED` applications are immutable terminal records.
- A principal applies as an account and may not select a UUID as the application subject.

## Application Intake

An active server has one of two application-intake modes:

- `OPEN`: eligible principals may submit new applications.
- `PAUSED`: no new application may be submitted, and the user is shown that the server has paused applications rather than a generic authorization error.

A server administrator for that server or a platform administrator may switch the mode with a recorded reason. Switching to `PAUSED` does not archive the server, remove or suspend any current whitelist entitlement, prevent entitled players from joining, or terminate review of existing `SUBMITTED` applications. Existing applications remain available for approval, rejection, or withdrawal.

V1 does not include invite-only intake, quotas, or scheduled intake windows.

[Server configuration](server-management-contract.md) starts `ACTIVE`/`PAUSED` and uses immutable rules, ordinary HTTPS links and nondelegable server-scoped administrators subject to expiry and demotion cleanup. Creation and role changes require recent password evidence from the initiating login; ordinary configuration edits do not. The management page does not submit or approve applications, accept rules for players or grant entitlements as a side effect of configuration.

## Application Form

Server rules are authored plain text, neither executable game behavior nor automatic violation detection. [Rule acceptance](rules-acceptance-contract.md) belongs to the participant, not an administrator. Preview is for current members and independently [qualified visitors](visitor-qualification-contract.md), apart from purpose-bound invitation preview. Publishing a replacement does not suspend or remove existing access; future applications, renewals and member-invitation entitlements require explicit acceptance of the current version. Historical acceptances and applications retain their exact rule version. Accepting rules creates neither an application nor an entitlement.

V1 uses one fixed application form rather than server-defined questions.

The applicant provides:

- A required plain-text statement of at most 2,000 Unicode code points; the [application contract](whitelist-application-contract.md) also covers own recent history and detail, and atomic demotion closure without a rejection cooldown.
- Explicit acceptance of the server's current rules.

The system records the immutable authorization principal, target server, submission time, accepted server-rules version, submission source, and required security-audit context. It may retain the person's display name at submission as historical presentation data, but that snapshot never identifies the principal or receives authority.

The form does not request a UUID, QQ identifier, email address, real-world identity, or attachment. Submitted content cannot be edited; an applicant must withdraw an incorrect submission and observe the withdrawal cooldown before submitting another. Current premium UUID links may be shown separately to an authorized reviewer as live account context, but they are not copied into the application and are not required for approval.

A server must have a current effective rules version before its application-intake mode can be `OPEN`.

## Review

- A server administrator for the target server or a platform administrator may review a `SUBMITTED` application. Platform administrators provide fallback authority but do not ordinarily replace server administration.
- V1 defines no separate whitelist-reviewer role.
- An approval may include a review note; a rejection requires a reason.
- The applicant may see the outcome, reviewer, review time, and review reason or note.
- The first terminal transition committed for an application wins. A concurrent reviewer receives an already-processed result and cannot overwrite it.
- A terminal review result is never edited. An erroneous approval is corrected by ending the resulting entitlement; an erroneous rejection requires a later new application after the applicable cooldown.
- Because server administrators may directly grant their own whitelist access, they may also approve their own application. Such an approval is explicitly identified as self-review and requires an approval reason and complete audit evidence.

[Review](whitelist-review-contract.md) is exact-server scoped and requires no additional password for ordinary decisions. The outcome, reviewer and note are immutable subject to text retention; own entitlement history is separate from application history. Required review effects commit atomically.

## Entitlement Lifetime

- A whitelist entitlement is indefinite by default.
- Its approver may instead set an explicit expiration when granting it.
- A source is ineffective at its deadline, even before its scheduled worker runs. An independently effective source preserves gameplay. When the last support expires, the worker records the ending and queues exact-owner closure for previously admitted connections; the command remains pending until physical execution/closure evidence is accepted ([W09-I](../minecraft-gateway/natural-expiry-contract.md)).
- Automatic expiration and administrator removal are distinct outcomes and are distinguished in audit evidence.
- Expiration does not alter the terminal `APPROVED` outcome of the application that created the entitlement.

## Direct Grant

User-confirmed W07-E password policy (2026-10-15): direct grant has no additional password step-up; administrative removal requires the initiating browser/login's recent15-minute SSO password evidence. Own surrender has no additional password step-up. All current authority/eligibility/version/confirmation/reason/audit requirements remain operation-specific and mandatory.

- A server administrator for the target server or a platform administrator may grant a whitelist entitlement without an application.
- The actor selects the target authorization principal, records a reason, and may set an optional expiration.
- A direct grant creates no artificial application; the entitlement records `DIRECT_GRANT` as its source and the actor responsible for it.
- If the target already has a `SUBMITTED` application, the administrator must approve that application instead of bypassing it with a direct grant.
- The affected person is notified and the complete change is audited.
- As an explicit exception to ordinary self-conflict rules, a server administrator may directly grant its own account an entitlement for that server. The self-grant requires the same reason, notification, and audit evidence as any other direct grant.
- A direct grant to a platform visitor requires an independently effective `server.access.qualify` assignment for that server. Server administration cannot create or expand that visitor capability through the whitelist operation itself.

[Entitlement governance](entitlement-governance-contract.md) requires a known current target, exact server version and idempotency key for direct grants; an independent source can be added under the current multiple-source model. Administrative removal requires reason, confirmation and exact entitlement version. Own surrender requires warning, confirmation and version, and does not erase a prior cooldown.

## Ending an Entitlement

A whitelist entitlement may end in five distinct ways:

- `VOLUNTARY_SURRENDER`: the holder gives up their own entitlement after an explicit warning and confirmation.
- `ADMINISTRATIVE_REMOVAL`: a server administrator or platform administrator removes it with a recorded reason.
- `EXPIRATION`: its optional expiration time is reached automatically.
- `MEMBERSHIP_REMOVAL`: a platform member becomes a visitor, so every whitelist entitlement held under member eligibility ends.
- `VISITOR_ACCESS_ENDED`: the final `server.access.qualify` assignment supporting a visitor's entitlement expires or is removed.

Every outcome makes that entitlement source ineffective immediately and preserves entitlement/application history. Losing all support, or a separate overriding restriction, blocks admission and queues exact-owner closure for affected established connections. A queued command remains pending until physical closure or execution evidence is accepted ([game execution reporting](../minecraft-gateway/game-reduction-reporting-contract.md)). Ending one source alone does not queue closure while another independent source still supports access. Voluntary surrender, membership removal, and visitor-access ending are not punishments or bans. Administrator removal and automatic lifecycle outcomes remain distinguishable in audit evidence; an application cooldown never cancels another existing source.

## Platform Relationship and Visitor Support

- An active platform member may submit an initial or renewal application to any `OPEN` server, subject to cooldown and ban rules.
- A platform visitor may apply only when an effective visitor access assignment grants `server.access.qualify` for that server.
- A visitor entitlement created through approval or direct grant is effective only while at least one matching `server.access.qualify` assignment remains effective, and may never outlive its own separately recorded expiration.
- Multiple supporting visitor assignments may overlap. Ending one does not stop access while another qualifying assignment for the same server remains effective.
- When the last supporting assignment ends, the visitor entitlement ends as `VISITOR_ACCESS_ENDED`; a later access assignment does not revive it and a new application or grant is required.
- User-confirmed W07-I clarification (2026-10-17): last-support loss also closes pending visitor-origin initial/renewal applications as `CLOSED`/`VISITOR_ACCESS_ENDED` without adding a cooldown. Visitor-origin applications/entitlements retain their source after member promotion; existing visitor entitlement renewal/extension continues to require visitor support. Promotion does not convert old records; a new member application/grant may establish a new MEMBER record after the old entitlement ends. [W07-I](visitor-qualification-contract.md) owns the local qualification implementation; content reading and physical game execution remain separate.
- When a member becomes a visitor, every existing member-held entitlement ends as `MEMBERSHIP_REMOVAL`, and pending initial or renewal applications transition to `CLOSED` without a cooldown. The last-support rule above governs whether affected connections require closure.
- Server bans remain effective across membership removal and continue to block visitor applications and access.
- A demoted person can apply again only through visitor eligibility for the target server. Approval creates a new visitor entitlement rather than restoring the member entitlement.
- Server administrators enforce but cannot grant `server.access.qualify`. Only a platform administrator may create or expand the visitor access assignment that makes application approval or direct grant eligible.

## Pending Applications When a Ban Begins

- When a server ban becomes effective, every `SUBMITTED` initial or renewal application for the same principal and server transitions automatically to `REJECTED`.
- The rejection reason states that the account was banned from the server, identifies the system as the decision actor, and references the ban that caused the transition.
- The applicant receives the ban notification rather than a duplicate ordinary rejection notification.
- Lifting or expiring the ban never reopens the rejected applications.
- If no effective entitlement remains after the ban ends, the principal must submit a new application. The normal seven-day rejection cooldown begins when the automatic rejection occurs, but an effective ban blocks application regardless of that elapsed cooldown.

## Reapplication Cooldown

V1 uses one platform-wide fixed policy rather than per-server or per-reviewer cooldown choices:

- After `WITHDRAWN`, the applicant may submit again after 24 hours.
- After `REJECTED`, the applicant may submit again after 7 days.
- After `VOLUNTARY_SURRENDER`, the former holder may submit again immediately.
- After `EXPIRATION`, the former holder may submit again immediately.
- After `ADMINISTRATIVE_REMOVAL`, the former holder may submit again after 7 days.
- An effective server ban prevents application regardless of whether a cooldown has ended.
- A platform administrator may end a cooldown early only with a recorded reason and audit evidence.

A cooldown only prevents a new application for the same principal and server. It is not a ban and has no effect on applications or access for other servers.

## Renewal and Historical Identity

Direct administrative extension has no additional password gate and may move a currently effective finite entitlement to a later UTC expiry or explicitly make it indefinite. It requires reason, confirmation, exact entitlement version and current target eligibility. Already indefinite, due and terminal records cannot be extended or revived. Original grant/application attribution stays immutable, with separate before/after history. Early cooldown ending is platform-only and requires initiating-login recent password, reason, confirmation, server version and the exact inspected-source digest. It waives only those sources, not later events with the same timestamp. [Cooldown status](extension-cooldown-contract.md) is time-sensitive, no-store and has no ETag.

- An expiring entitlement enters its renewal window 30 days before expiration.
- During that window, its holder may submit one renewal application using the same `SUBMITTED`, `APPROVED`, `REJECTED`, and `WITHDRAWN` lifecycle.
- At most one renewal application may be `SUBMITTED` for an entitlement.
- Approval before expiration extends the current entitlement's expiration.
- Rejection or withdrawal does not shorten the current entitlement; it remains effective until its existing expiration.
- A pending renewal never extends access automatically. If the entitlement expires before review, that source stops contributing support; closure follows the last-support rule above.
- Approval after expiration creates a new entitlement rather than reviving the expired record.
- A server administrator or platform administrator may directly extend an effective entitlement with a recorded reason, notification, and audit evidence.
- An entitlement ended by voluntary surrender, administrative removal, or expiration is never reactivated. Any later approval or direct grant creates a new entitlement record.

Administrative removal or voluntary surrender atomically closes the original entitlement's pending renewal as `CLOSED`/`ENTITLEMENT_ENDED`, without a new rejection cooldown; an administrative-removal cooldown still applies. Natural expiry leaves a submitted renewal reviewable. Renewal submission checks current rules, `OPEN` intake, the one-pending rule and cooldown; receipts and history follow the [renewal contract](renewal-contract.md). Review binds both current original-entitlement and application versions; self-approval requires a reason. Before expiry, approval preserves the original ID and attribution. Approval defaults to indefinite; an explicit deadline must be later than the current expiry for an extension, or in the future for a replacement.

## Server Ban Interaction

User-confirmed W07-H (2026-10-17):create has no added password gate; manual lift and ACCEPT appeal use current-browser/login recent SSO password evidence15min. Appeal statement is required multiline plain text≤2000 Unicode codepoints, immutable after submission/no attachments. Reject/withdraw need no added password and impose same-ban7d. Server bans also block direct grants, extensions and pending approval; safe audit/required in-app intents commit with state, independent delivery does not roll back an already committed reduction. Email remains CHANNEL_UNAVAILABLE, not sent/queued. Local record acknowledgement is not a physical game disconnect/admission ACK.

See the [ban and appeal contract](ban-appeal-contract.md) for current deadline enforcement and the atomic `SYSTEM` rejection of pending applications with a ban reference. Expiry or lifting makes a pending appeal `MOOT` without creating a cooldown.

- A server ban is an independent access restriction and never deletes a whitelist entitlement.
- It immediately blocks admission to the target server and queues exact-owner closure for the principal's affected active connections; the command is not proof that a connection has closed.
- It prevents new whitelist and renewal applications while effective.
- An entitlement's expiration continues normally during a ban.
- When the ban ends, access resumes automatically only if an independently existing entitlement is still effective.
- If the entitlement ended during the ban, lifting the ban creates no access and the person must later receive a new entitlement.
- A ban requires a reason, is indefinite by default, and may have an explicit expiration. Its creation, expiration, and early removal are notified and audited.
- A server administrator may not impose, lift, or decide an appeal for a ban against themselves. Another administrator for the server or a platform administrator must act.

## Ban Appeal

A ban appeal is independent of a whitelist application and begins in `SUBMITTED`. It may transition once to:

- `ACCEPTED`: the ban is ended immediately.
- `REJECTED`: the ban remains effective.
- `WITHDRAWN`: the appellant ends the pending review.
- `MOOT`: the ban expired or was ended independently before the appeal was decided.

Rules:

- Only the banned principal may appeal a still-effective ban.
- One ban may have at most one `SUBMITTED` appeal at a time.
- The appellant provides a required plain-text statement; V1 accepts no attachment.
- A server administrator for that server or a platform administrator may review the appeal.
- The administrator that imposed the ban may review its appeal so a server with one administrator is not blocked.
- A server administrator who is the subject of the ban may not review their own appeal; another server administrator or a platform administrator must act.
- Accepting the appeal ends the ban immediately and restores access only when a separate whitelist entitlement remains effective.
- Rejecting the appeal requires a reason; a new appeal may be submitted after seven days while the ban remains effective.
- Withdrawal also imposes a seven-day appeal cooldown.
- If the ban expires or is ended while review is pending, the appeal becomes `MOOT` automatically.
- An appeal never rewrites or deletes the original ban. The appeal and any resulting unban are separate audit records.

## Server Archive

User-confirmed W07-J policy (2026-10-20): archive and restore both require initiating-browser/login recent15-minute SSO password evidence, current platform administration, reason/confirmation/exact server version. Ban creation/lift and own/reviewer appeal governance continue while archived under the existing scope/self-conflict/password rules; ending a ban never overrides archive. Ordinary configuration/qualification/whitelist establishment and extension/renewal remain unavailable. [W07-J](server-archive-contract.md) locally implements V30 closure/history/UI; physical game disconnect and permanent deletion/suppression remain separate gates.

- Only a platform administrator may archive or restore a managed server.
- Archive immediately blocks new LAS LOG-managed Minecraft admission to the server and queues exact-owner closure for its affected managed connections; physical closure is tracked separately.
- Archive forces application intake to `PAUSED`.
- Every `SUBMITTED` initial or renewal application transitions to `CLOSED` with the server archive as its reason. This is not a rejection and creates no reapplication cooldown.
- Entitlements, bans, applications, and history are preserved. Their optional expirations continue normally while the server is archived.
- Restoring the server makes a still-effective entitlement usable again only when no other restriction applies. Ended entitlements and `CLOSED` applications never revive.
- After restoration, application intake remains `PAUSED` until a server administrator explicitly changes it to `OPEN` after confirming the effective server rules and operating state.
- Archive and restoration require reasons, notify the server administrators, and create audit evidence.

## Server Permanent Deletion

- A managed server must be archived before a platform administrator may request permanent deletion.
- The request requires step-up authentication and a recorded reason, then waits 30 days.
- Any platform administrator may cancel the request or place it on hold during the waiting period.
- User-confirmed W07-N policy: REQUEST and UNHOLD require initiating-login recent15-minute SSO password; CANCEL and HOLD do not additionally. All require current platform authority/reason/confirmation/exact server and request versions. Hold stops execution but preserves the original deadline; overdue UNHOLD may immediately permit system execution. Pending deletion must be explicitly cancelled before RESTORE; no human cancellation/hold/restore can reopen EXECUTING.
- Server administrators, current entitlement holders, and people with another still-relevant pending server relationship are notified.
- Execution permanently removes the server's whitelist applications and renewals, entitlements, bans and appeals, rules and configuration, service credentials, server-owned announcements and other dependent content.
- SSO principals, LAS LOG profiles, and global premium or offline UUID links are not deleted with a server.
- A permanent minimal tombstone retains only the non-reusable server identifier, deletion time, and deletion-audit reference.
- The server is recorded as one deletion root in the independent deletion-suppression ledger so historical recovery cannot revive it or its descendants.
- Reusing the former display name creates a new server identifier and inherits no whitelist, ban, or credential relationship.

## Visibility

- A person may view only their own applications, renewals, entitlements, cooldowns, bans, appeals, outcomes, and the reasons disclosed with those outcomes.
- A server administrator may view every application, renewal, current and historical entitlement, ban, appeal, and related business audit record for their server.
- An authorized reviewer may see the applicant's relevant LAS LOG account presentation and current premium UUID links, but never credentials, SSO sessions, or records belonging to another server.
- Connection-source and network evidence remains redacted according to the platform audit policy; whitelist-management authority does not grant unrestricted IP access.
- Project ownership, project administration, and project membership grant no server whitelist visibility.
- A platform administrator may inspect whitelist-management data across every server.
- Historical records for a permanently deleted SSO principal display a deleted-user attribution and retain only the permitted minimal principal reference and audit evidence.
- Whitelist applications, reasons, entitlements, bans, and appeals are never public, and one ordinary user cannot inspect another user's records.

## API and implementation

See the [backend API index](../api/README.md) for the HTTP inventory and browser integration references. The owning contracts linked throughout this page define operation-specific behavior.

## Notifications

- Application and renewal submission creates an in-app confirmation for the applicant and a review item for the target server's administrators.
- Approval, rejection, direct grant, extension, voluntary surrender, administrative removal, expiration, ban, unban, and appeal outcome create in-app notifications for the affected person.
- Advance reminders concern current principal/server support-union expiry at30/7/1 absolute days, not every independent source's renewal window. Longer/unbounded effective support suppresses a short source's advance hint; source-ending notices remain. Ending/renewing sources invalidates obsolete undelivered hints; delivered records remain explicitly historical with original deadline/stage.
- Changing application intake is shown on the server page and notified to server administrators without broadcasting to every user.
- Server archive, restoration, permanent-deletion request, cancellation, hold, and execution notify server administrators and affected users.
- Ordinary application, renewal, and natural-expiration events require only in-app delivery.
- Ban, administrative entitlement removal, server archive, and permanent deletion are high-risk events intended to use both in-app delivery and a verified external contact channel.
- One own global ordinary whitelist-reminder preference defaults enabled across servers; no extra password/admin override. Security, bans, source-ending and lifecycle notifications cannot be muted. After downtime/enabling, only the current closest crossed stage is sent; already expired support has no advance catch-up. Exact principal/server/deadline/stage is deduplicated across restart/mute cycles; reminder timing does not alter exact-source renewal conditions.
- A failed notification never rolls back a successful access reduction or lifecycle transition. Transient failures are retried and persistent failures are surfaced to platform administration.

### V1 Email Capability Constraint

SSO currently exposes no verified-email notification capability. V1 therefore requires in-app delivery but does not send the intended high-risk email messages. LAS LOG must not create its own email identity store or general SMTP mailbox capability to bypass this boundary.

Each high-risk notification records the email channel as `CHANNEL_UNAVAILABLE`, never as delivered or transiently failed. These records are not queued for surprise historical delivery when email support is introduced later. Platform administration can see that the external security-notification channel is unavailable. Once SSO exposes a supported verified-contact notification contract, new high-risk events may use it and transient delivery failures then follow the normal retry policy.
