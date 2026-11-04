# Whitelist Management

Current [W07-P](w07-business-text-retention-contract.md)/[ADR-0032](adr/0032-retain-ended-business-text-for-two-years.md), V36/w07-p1/46, implements the confirmed end/pending-resolution+two-calendar-year policy for application/review, exact entitlement provenance and ban/appeal text, with cross-server member-invitation protection. Numeric revisions, decisions, rule/source/actor references and cooldown/ban facts survive irreversible text-only cleanup. Logical expiry/current ETag masks precede workers and explicit UI distinguishes expired from absent.837 JVM/SDK/BFF/host zero skips;153unit+148browser/full-module-POM/static/V36 isolation pass. Earlier snapshots are historical; game/content/investigation/production/live and complete W07 remain separate.

Current [W07-N](w07-server-deletion-contract.md) is V34 / `w07-n1` /45 definitions: archived-server30-day request/cancel/hold/unhold, user-confirmed original-deadline hold/password split, independently restored ledger database on the existing PostgreSQL service, governed execution/root-local erasure/tombstone/startup replay and explicit governance/history UI.798 JVM/SDK/BFF/host zero failures/errors/skips plus141unit+141browser pass, including real older-business backup replay and other-source/profile preservation. General retention/production whole-instance recovery/content/game/live acceptance remain open. M and earlier snapshots below are historical.

Current [W07-M reminders/preferences](w07-whitelist-reminders-contract.md)/[ADR-0029](adr/0029-remind-current-whitelist-support-union.md): V33 / `w07-m1` /42 definitions;778 JVM/SDK/BFF/host zero failures/errors/skips and137unit+136browser pass. Current support-union30/7/1-day reminders, global own ordinary mute and closest-stage-only catch-up are delivered with atomic receipts/audit/outbox/inbox and final deadline checks. Earlier local boundaries below are historical; full W07/M2, deletion/suppression/retention/content/game/live acceptance remain open.

## Local implementation boundary —2026-10-16

Latest [W07-H](w07-ban-appeal-contract.md) (2026-10-17) delivers independent server bans/own appeals/current expiry enforcement and exact application barriers. Create needs no extra password; manual lift/appeal acceptance require original-login recent password. No self-ban/lift/review; imposing actor may review another's appeal. Ban creates atomic SYSTEM rejection of pending initial/renewal with ban reference, preserves independent entitlements, and blocks initial/renewal/approve/direct grant/extension. Appeal2000/one pending/first terminal/same-ban reject-withdraw7d, expiry/lift→MOOT/no new cooldown.673 backend/SDK/BFF/host plus116unit+116browser pass, zero skips. Physical game enforcement, complete visitors/server lifecycle/reminders/retention/live SSO remain owning work; earlier slice boundaries below are historical.

Latest [W07-G](w07-renewal-contract.md) delivers own member renewal submit/withdraw/review in the exact30d-before-expiry window, sharing current-rule/OPEN/one pending/cooldown/receipt/history. Before-expiry approval extends original ID preserving grant/source/application; natural-expiry approval creates a new record. Current original version and application version both bind review; self-approval requires reason. User confirmed removal/surrender atomically close pending renewal/no new cooldown while natural expiry keeps it reviewable; default approval is indefinite or later UTC expiry.645 backend/SDK/BFF/host and108unit+108browser pass, zero failures/errors/skips. Local commit is not game ACK; bans/appeals/visitor/server lifecycle/reminders/retention/live SSO/game remain owning work. Earlier F/E boundaries below are historical.

Latest [W07-F](w07-extension-cooldown-contract.md) delivers direct extension of current finite MEMBER entitlements to later UTC expiry or indefinite without extra password, preserving source/application attribution and immutable extension history. Platform-only exact cooldown-source ending requires initiating-login recent password/reason/confirmation/server version/source digest and never waives future events.620 backend/SDK/BFF/host and100unit+100browser tests pass, zero skips. Cooldown status is time-sensitive/no-store/no ETag; mutation binds version and digest. Renewal application lifecycle/30-day window/bans/visitors/server lifecycle/game/retention/live SSO remain owning work; earlier slice boundaries below are historical.

Latest [W07-E](w07-entitlement-governance-contract.md) adds MEMBER direct grants with immutable actual grantor/reason/self-grant attribution and no artificial application; known current target/no pending/no effective entitlement/server version/key remain mandatory. Administrative removal requires initiating-login recent password, reason/confirmation and exact entitlement version, adds7d cooldown and preserves APPROVED history. Own warning/confirmation/version surrender adds no cooldown or extra password and cannot erase prior cooldown. Default expiry/demotion cleanup covers both sources.594 backend/SDK/BFF/host and92unit+92browser cases pass, zero skips; local facts are not physical game ACK. E supersedes D's direct-grant/ending-pending boundary below; renewal/extension/cooldown override/bans/visitors/lifecycle/game/retention remain owning work.

Latest [W07-D](w07-whitelist-review-contract.md) delivers exact-scoped member APPROVE/REJECT, immutable outcome/reviewer/note, independent approval-sourced MEMBER entitlements/default indefinite or explicit expiry,7d rejection cooldown and separate own entitlement history. Self-approval requires a reason and self-review audit; ordinary review adds no password step-up. Expiry/demotion end entitlements without rewriting APPROVED history; required effects are atomic. This is local state, not physical game admission/ACK. Direct grants/corrections/ending governance/renewal/bans/visitors/game/lifecycle follow; prior C no-review statements are historical.

Latest [W07-C](w07-whitelist-application-contract.md) delivers member-only initial submission after own current-rule acceptance, statement≤2000 Unicode codepoints (user confirmed), own recent history/detail, explicit withdrawal/24h cooldown and actual administrator OPEN/PAUSED switching. Member demotion closes pending applications atomically without a rejection cooldown. Submission is not approval or entitlement; reviewer/renewal/entitlement/ban/visitor/game/lifecycle remains subsequent owning work. B below delivers current member rules and A management configuration; their earlier “no application endpoint” statements are historical slice boundaries.

[W07-A](w07-server-management-contract.md) delivers only actual managed-server configuration, immutable rules, ordinary HTTPS links and nondelegable scoped administrators with expiry/demotion cleanup. The server starts ACTIVE/PAUSED; creation and role changes need initiating-login recent password, ordinary configuration edits do not additionally need it. The management page does not submit/approve an application, accept rules for a player or create a whitelist entitlement. The lifecycle/qualification/application/renewal/ban/game requirements below remain the full owning contract, not implemented routes.

## Confirmed Domain Boundary

[W07-L](w07-member-invitation-entitlements-contract.md) adds MEMBER_INVITATION as a separate independent entitlement source with no artificial application/direct-grant actor. The original sealed issuer/reason/invitation and recipient's exact current-rule acceptance are immutable provenance. User-confirmed signing requires recent initiating-login password; receiving needs explicit current per-server consents and atomic membership/all grants/capacity/audit/notification. Existing sources remain independent, including visitor support dependencies. Ban/pending/archived/expired/stale-rule conditions cannot be bypassed, and historical redemption never extends/revives sources. General participant rule preview remains member/qualified-visitor only; purpose-bound invitation rule disclosure is restricted to verified offered scopes, not content-reading authority. V32 local753 tests/zero skips and133unit+132browser pass; game ACK is still separate.

W07-K / [ADR-0028](adr/0028-preserve-independent-whitelist-entitlement-sources.md) (2026-10-20) supersedes historical single-source persistence: one principal/server may hold multiple independent entitlements. Current support is their eligible union, not an overwritten/merged record. Direct grant explicitly adds a source, while a pending application still prevents bypass. Ending one source and its attached renewal preserves other sources; a still-effective shorter source may remain after a longer source ends. Initial self-application remains blocked while any effective support exists, renewal targets an exact source, and bans/archive/account restrictions are separate. [Contract](w07-multiple-entitlements-contract.md) implements derived temporal factors with current deadline checks; a positive summary is not a game ALLOW.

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

## Application Form

User-confirmed rule policy (2026-10-14): server rules are plain authored text, not executable game behavior or automatic violation detection. Participant preview is for current members and independently qualified visitors. Publishing a replacement version does not by itself remove/suspend existing whitelist access; future applications, renewals and member-invitation attached entitlements must explicitly confirm the current version. Historical acceptances/applications retain their exact original versions. [W07-B](w07-rules-acceptance-contract.md) now delivers member preview and own immutable acknowledgement, with visitors pending complete qualification hooks; it creates no application or entitlement.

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

User-confirmed W07-E password policy (2026-10-15): direct grant has no additional password step-up; administrative removal requires the initiating browser/login's recent15-minute SSO password evidence. Own surrender has no additional password step-up. All current authority/eligibility/version/confirmation/reason/audit requirements remain operation-specific and mandatory.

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

Every outcome makes that entitlement source ineffective immediately and preserves entitlement/application history. Other independently effective sources may still support the same server. Only loss of all support, or a separate overriding restriction, blocks and ends the affected server connections; ending one source must not disconnect a principal still supported by another. Voluntary surrender, membership removal, and visitor-access ending are not punishments or bans. Administrator removal and automatic lifecycle outcomes remain distinguishable in audit evidence; an application cooldown never cancels another existing source.

## Platform Relationship and Visitor Support

- An active platform member may submit an initial or renewal application to any `OPEN` server, subject to cooldown and ban rules.
- A platform visitor may apply only when an effective visitor access assignment grants `server.access.qualify` for that server.
- A visitor entitlement created through approval or direct grant is effective only while at least one matching `server.access.qualify` assignment remains effective, and may never outlive its own separately recorded expiration.
- Multiple supporting visitor assignments may overlap. Ending one does not stop access while another qualifying assignment for the same server remains effective.
- When the last supporting assignment ends, the visitor entitlement ends as `VISITOR_ACCESS_ENDED`; a later access assignment does not revive it and a new application or grant is required.
- User-confirmed W07-I clarification (2026-10-17): last-support loss also closes pending visitor-origin initial/renewal applications as `CLOSED`/`VISITOR_ACCESS_ENDED` without adding a cooldown. Visitor-origin applications/entitlements retain their source after member promotion; existing visitor entitlement renewal/extension continues to require visitor support. Promotion does not convert old records; a new member application/grant may establish a new MEMBER record after the old entitlement ends. [W07-I](w07-visitor-qualification-contract.md) owns the local qualification implementation; content reading and physical game execution remain separate.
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

User-confirmed W07-F clarification (2026-10-16):direct administrative extension has no added password gate and may change a currently effective finite entitlement to a later UTC expiry or explicitly indefinite. It requires reason/confirmation/exact entitlement version/current target eligibility; already indefinite, due and terminal records cannot extend or revive. Original grant/application attribution stays immutable, with separate before/after extension history. Early cooldown ending is platform-only with initiating-login recent password/reason/confirmation/server version/exact inspected-source digest; only those sources are waived, including no blanket waiver for later equal-time sources. [W07-F](w07-extension-cooldown-contract.md) implements this foundation; renewal application submission/review remains the next owning slice.

- An expiring entitlement enters its renewal window 30 days before expiration.
- During that window, its holder may submit one renewal application using the same `SUBMITTED`, `APPROVED`, `REJECTED`, and `WITHDRAWN` lifecycle.
- At most one renewal application may be `SUBMITTED` for an entitlement.
- Approval before expiration extends the current entitlement's expiration.
- Rejection or withdrawal does not shorten the current entitlement; it remains effective until its existing expiration.
- A pending renewal never extends access automatically. If the entitlement expires before review, access ends and affected connections are terminated normally.
- Approval after expiration creates a new entitlement rather than reviving the expired record.
- A server administrator or platform administrator may directly extend an effective entitlement with a recorded reason, notification, and audit evidence.
- An entitlement ended by voluntary surrender, administrative removal, or expiration is never reactivated. Any later approval or direct grant creates a new entitlement record.

User-confirmed W07-G (2026-10-16):administrative removal or voluntary surrender closes the original entitlement's pending renewal as CLOSED/ENTITLEMENT_ENDED atomically, without a new rejection cooldown; existing administrative-removal cooldown remains. Natural expiration leaves a submitted renewal reviewable. Renewal approval defaults indefinite; an explicit before-expiry deadline must be later than the current entitlement expiry, and a replacement's deadline must be future. See the [renewal contract](w07-renewal-contract.md) for current original-version checks and preserved source/outcome evidence.

## Server Ban Interaction

User-confirmed W07-H (2026-10-17):create has no added password gate; manual lift and ACCEPT appeal use current-browser/login recent SSO password evidence15min. Appeal statement is required multiline plain text≤2000 Unicode codepoints, immutable after submission/no attachments. Reject/withdraw need no added password and impose same-ban7d. Server bans also block direct grants, extensions and pending approval; safe audit/required in-app intents commit with state, independent delivery does not roll back an already committed reduction. Email remains CHANNEL_UNAVAILABLE, not sent/queued. Local record acknowledgement is not a physical game disconnect/admission ACK.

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

User-confirmed W07-J policy (2026-10-20): archive and restore both require initiating-browser/login recent15-minute SSO password evidence, current platform administration, reason/confirmation/exact server version. Ban creation/lift and own/reviewer appeal governance continue while archived under the existing scope/self-conflict/password rules; ending a ban never overrides archive. Ordinary configuration/qualification/whitelist establishment and extension/renewal remain unavailable. [W07-J](w07-server-archive-contract.md) locally implements V30 closure/history/UI; physical game disconnect and permanent deletion/suppression remain separate gates.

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

## Still Open

No whitelist-domain decision remains open before the permission matrix is defined.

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
