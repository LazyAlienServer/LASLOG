# Whitelist Management

## Confirmed Domain Boundary

- A whitelist application is submitted by one LAS LOG authorization principal for their own account on one Minecraft server.
- An application never targets a Minecraft UUID.
- A premium UUID link is therefore not required to apply; offline-mode players can apply without creating a durable UUID link.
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
- A principal that already holds the server's whitelist entitlement cannot submit another application for that server.
- Only the applicant may withdraw their own `SUBMITTED` application.
- `APPROVED`, `REJECTED`, `WITHDRAWN`, and `CLOSED` applications are immutable terminal records.
- A principal applies as an account and may not select a UUID as the application subject.

## Application Intake

An active server has one of two application-intake modes:

- `OPEN`: eligible principals may submit new applications.
- `PAUSED`: no new application may be submitted, and the user is shown that the server has paused applications rather than a generic authorization error.

A server administrator for that server or a platform administrator may switch the mode with a recorded reason. Switching to `PAUSED` does not archive the server, remove or suspend any current whitelist entitlement, prevent entitled players from joining, or terminate review of existing `SUBMITTED` applications. Existing applications remain available for approval, rejection, or withdrawal.

V1 does not include invite-only intake, quotas, or scheduled intake windows.

## Application Form

V1 uses one fixed application form rather than server-defined questions.

The applicant provides:

- A required plain-text application statement, with its length limit defined by the later API contract.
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

## Entitlement Lifetime

- A whitelist entitlement is indefinite by default.
- Its approver may instead set an explicit expiration when granting it.
- At the expiration time it becomes ineffective automatically and affected active connections to that server are ended.
- Automatic expiration and administrator removal are distinct outcomes and are distinguished in audit evidence.
- Expiration does not alter the terminal `APPROVED` outcome of the application that created the entitlement.

## Direct Grant

- A server administrator for the target server or a platform administrator may grant a whitelist entitlement without an application.
- The actor selects the target authorization principal, records a reason, and may set an optional expiration.
- A direct grant creates no artificial application; the entitlement records `DIRECT_GRANT` as its source and the actor responsible for it.
- If the target already has a `SUBMITTED` application, the administrator must approve that application instead of bypassing it with a direct grant.
- The affected person is notified and the complete change is audited.
- As an explicit exception to ordinary self-conflict rules, a server administrator may directly grant its own account an entitlement for that server. The self-grant requires the same reason, notification, and audit evidence as any other direct grant.
- A direct grant to a platform visitor requires an independently effective `server.access.qualify` assignment for that server. Server administration cannot create or expand that visitor capability through the whitelist operation itself.

## Ending an Entitlement

A whitelist entitlement may end in five distinct ways:

- `VOLUNTARY_SURRENDER`: the holder gives up their own entitlement after an explicit warning and confirmation.
- `ADMINISTRATIVE_REMOVAL`: a server administrator or platform administrator removes it with a recorded reason.
- `EXPIRATION`: its optional expiration time is reached automatically.
- `MEMBERSHIP_REMOVAL`: a platform member becomes a visitor, so every whitelist entitlement held under member eligibility ends.
- `VISITOR_ACCESS_ENDED`: the final `server.access.qualify` assignment supporting a visitor's entitlement expires or is removed.

Every outcome makes the entitlement ineffective immediately, ends the principal's affected active connections to that server, and preserves the entitlement and application history. Voluntary surrender, membership removal, and visitor-access ending are not punishments or bans. Administrator removal and every automatic lifecycle outcome remain distinguishable in audit evidence.

## Platform Relationship and Visitor Support

- An active platform member may submit an initial or renewal application to any `OPEN` server, subject to cooldown and ban rules.
- A platform visitor may apply only when an effective visitor access assignment grants `server.access.qualify` for that server.
- A visitor entitlement created through approval or direct grant is effective only while at least one matching `server.access.qualify` assignment remains effective, and may never outlive its own separately recorded expiration.
- Multiple supporting visitor assignments may overlap. Ending one does not stop access while another qualifying assignment for the same server remains effective.
- When the last supporting assignment ends, the visitor entitlement ends as `VISITOR_ACCESS_ENDED`; a later access assignment does not revive it and a new application or grant is required.
- When a member becomes a visitor, every existing member-held entitlement ends as `MEMBERSHIP_REMOVAL`, affected connections terminate, and pending initial or renewal applications transition to `CLOSED` without a cooldown.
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

- An expiring entitlement enters its renewal window 30 days before expiration.
- During that window, its holder may submit one renewal application using the same `SUBMITTED`, `APPROVED`, `REJECTED`, and `WITHDRAWN` lifecycle.
- At most one renewal application may be `SUBMITTED` for an entitlement.
- Approval before expiration extends the current entitlement's expiration.
- Rejection or withdrawal does not shorten the current entitlement; it remains effective until its existing expiration.
- A pending renewal never extends access automatically. If the entitlement expires before review, access ends and affected connections are terminated normally.
- Approval after expiration creates a new entitlement rather than reviving the expired record.
- A server administrator or platform administrator may directly extend an effective entitlement with a recorded reason, notification, and audit evidence.
- An entitlement ended by voluntary surrender, administrative removal, or expiration is never reactivated. Any later approval or direct grant creates a new entitlement record.

## Server Ban Interaction

- A server ban is an independent access restriction and never deletes a whitelist entitlement.
- It prevents joining the target server and immediately ends the principal's affected active connections.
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

- Only a platform administrator may archive or restore a managed server.
- Archive stops LAS LOG from granting new Minecraft access and ends the server's LAS LOG-managed active connections.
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
- Server administrators, current entitlement holders, and people with another still-relevant pending server relationship are notified.
- Execution permanently removes the server's whitelist applications and renewals, entitlements, bans and appeals, rules and configuration, service credentials, server-owned announcements and other dependent content.
- SSO principals, LAS LOG profiles, and global premium UUID links are not deleted with a server.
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

## Still Open

No whitelist-domain decision remains open before the permission matrix is defined.

## Notifications

- Application and renewal submission creates an in-app confirmation for the applicant and a review item for the target server's administrators.
- Approval, rejection, direct grant, extension, voluntary surrender, administrative removal, expiration, ban, unban, and appeal outcome create in-app notifications for the affected person.
- An expiring entitlement is reminded when its 30-day renewal window opens, seven days before expiration, and one day before expiration. Ending or renewing it cancels obsolete reminders.
- Changing application intake is shown on the server page and notified to server administrators without broadcasting to every user.
- Server archive, restoration, permanent-deletion request, cancellation, hold, and execution notify server administrators and affected users.
- Ordinary application, renewal, and natural-expiration events require only in-app delivery.
- Ban, administrative entitlement removal, server archive, and permanent deletion are high-risk events intended to use both in-app delivery and a verified external contact channel.
- Ordinary reminders may be muted; security and lifecycle notifications may not be muted.
- A failed notification never rolls back a successful access reduction or lifecycle transition. Transient failures are retried and persistent failures are surfaced to platform administration.

### V1 Email Capability Constraint

SSO currently exposes no verified-email notification capability. V1 therefore requires in-app delivery but does not send the intended high-risk email messages. LAS LOG must not create its own email identity store or general SMTP mailbox capability to bypass this boundary.

Each high-risk notification records the email channel as `CHANNEL_UNAVAILABLE`, never as delivered or transiently failed. These records are not queued for surprise historical delivery when email support is introduced later. Platform administration can see that the external security-notification channel is unavailable. Once SSO exposes a supported verified-contact notification contract, new high-risk events may use it and transient delivery failures then follow the normal retry policy.
