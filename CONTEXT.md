# LAS LOG Authorization

LAS LOG authorization defines who may perform business actions within the platform and its managed scopes. Identity authentication belongs to the SSO system; authorization decisions belong to LAS LOG.

## Language

**Business Text Erasure（业务文字擦除）**:
System-governed expiry of a historical statement, human note or free reason while preserving the business decision, source, actor and minimum provenance. “Expired text” is distinct from an originally absent optional note and from a fixed SYSTEM decision code; it does not mean the original permission or restriction was removed.
_Avoid_: Decision deletion, silent blank input, permission revocation, manual audit editing

**SSO Identity Token（SSO 身份令牌）**:
An SSO-issued assertion that identifies an authenticated person and the token's intended audience and lifetime. It does not contain or grant LAS LOG platform, server, project, role, ownership, or whitelist authority.
_Avoid_: Permission token, LAS LOG role token

**Authorization Principal（授权主体）**:
The immutable SSO subject identifier to which a person's LAS LOG memberships, roles, ownership, and administrative assignments belong. Username, QQ ID, email address, and Minecraft UUID are attributes or linked identities and never replace the authorization principal.
_Avoid_: Username principal, Minecraft principal, QQ account

**LAS LOG Onboarding Invitation（LAS LOG 入站邀请）**:
A LAS LOG authorization that permits a successfully authenticated SSO principal to establish their first LAS LOG profile and initial platform relationship. A member invitation is single-recipient and single-use, while a bounded visitor access link may admit multiple principals as visitors. It controls access to LAS LOG only and never creates or restricts the independently owned SSO account.
_Avoid_: SSO registration invitation, login link, unlimited public access code

**Visitor Access Link（访客访问链接）**:
A platform-administrator-issued, bounded link that combines visitor onboarding with additive visitor-grantable access. Redemption creates a platform-visitor profile when none exists, or adds or extends an independent visitor access assignment for an existing LAS LOG principal without changing that principal's visitor or member relationship. It may allow one or multiple distinct redeemers, but each principal redeems it at most once and it never removes or reduces existing authority.
_Avoid_: Member invitation, reusable administrator link, permission-revocation link

**Platform Visitor（平台访客）**:
An invited LAS LOG participant with a persistent SSO-backed profile but no platform-member relationship. A visitor may use baseline visitor capabilities and explicitly assigned visitor-grantable capabilities; those assignments may expire or be removed without deleting the profile. The relationship is not a role and grants no administrative authority by itself.
_Avoid_: Anonymous user, temporary SSO account, ordinary role

**Visitor Access Assignment（访客访问授权）**:
A removable, optionally expiring assignment of explicitly visitor-grantable capabilities to one authorization principal. It may be prepared on a visitor access link and becomes bound independently to each redeeming principal, or be changed later by a platform administrator; it never changes a visitor into a platform member or administrator. A visitor whitelist entitlement dependent on `server.access.qualify` cannot remain effective after the last supporting assignment ends.
_Avoid_: Platform membership, unrestricted custom role, temporary SSO account

**Visitor-Grantable Capability（访客可授权能力）**:
A platform-defined safe business capability that a platform administrator may include in a visitor access link or visitor access assignment. The release-controlled catalog may cover scoped content viewing, explicitly visitor-eligible polling, temporary server participation, and personal self-service, but excludes project creation, publishing and management, administrative or invitation authority, moderation, role or ownership governance, audit access, and lifecycle deletion.
_Avoid_: Arbitrary permission key, visitor role, delegated administration

**Visitor Content Admission（访客内容准入）**:
The content-owner-controlled decision that one published resource or governing content scope may be read by explicitly authorized platform visitors. It grants no visitor access by itself: reading requires both effective visitor admission and a matching visitor access assignment, while either side defaults to denial when absent.
_Avoid_: Public visibility, visitor permission grant, member visibility

**Platform Member（平台正式成员）**:
An invited LAS LOG participant with an active platform-member relationship. Membership is owned by LAS LOG rather than SSO, is distinct from every administrative role and scoped server or project relationship, and directly permits viewing ordinary published platform and server content intended for members. Minecraft server qualification, voting eligibility, project-private content, drafts, audit evidence, and administrative actions remain separate decisions.
_Avoid_: SSO user, platform administrator, default role

**Platform Member Content Baseline（平台成员内容基线）**:
The read access every active platform member has to ordinary published platform and server announcements, works, and visible polls without per-server whitelist qualification or an additional content grant. It grants no Minecraft entry, vote submission, project-private visibility, draft access, audit access, or management authority.
_Avoid_: Server whitelist, global content administration, unrestricted visibility

**Restricted Rich Content（受限富文本内容）**:
Audience-controlled Markdown content with safe formatting, external links, and approved attachment references, rendered without raw HTML, executable script, embedded frames, or server-fetched external previews. Attachments inherit the owning resource's audience and revision or publication lifecycle rather than becoming public files.
_Avoid_: Raw HTML, unrestricted embed, public attachment URL, trusted user markup

**Announcement（公告）**:
A managed, scope-owned publication used to communicate information to an audience without itself granting authority, changing server qualification, or creating a governance decision. An announcement belongs to exactly one platform, managed-server, or project scope.
_Avoid_: Notification, poll, permission grant, chat message

**Announcement Audience（公告受众）**:
The people permitted to discover and read one published announcement. Active platform members belong to the audience of ordinary platform and server announcements without server qualification, project announcements follow their project's effective content visibility, and visitor access requires both visitor admission by the content authority and a matching effective visitor access assignment.
_Avoid_: Server whitelist, notification recipient list, management role

**Announcement Management Authority（公告管理权）**:
The current scoped authority to create, edit, publish, and govern announcements: platform administrators govern platform announcements, server administrators govern announcements for their assigned servers, and project owners govern project announcements and may delegate that authority to a project administrator. Authorship grants no authority that survives loss of the governing role or assignment.
_Avoid_: Announcement author ownership, global content editor, read access

**Announcement Revision（公告版本）**:
An immutable snapshot of an announcement's published content created whenever that content is first published or later corrected. The audience reads the current revision and sees its update time, while prior revisions remain governed history rather than additional announcements.
_Avoid_: Draft autosave, separate announcement, mutable history

**Archived Announcement（已归档公告）**:
A published announcement removed from default listings while remaining read-only and available to its audience. It may return to published listing without changing identity or revision history.
_Avoid_: Withdrawn announcement, deleted announcement, draft

**Withdrawn Announcement（已撤回公告）**:
A formerly published announcement whose content is no longer available to its ordinary audience because it was erroneous, non-compliant, or sensitive. Its audience receives only a withdrawal explanation; governed history remains restricted for audit, and the announcement cannot return to published or archived state.
_Avoid_: Archived announcement, corrected announcement, silent deletion

**Announcement Withdrawal Record（公告撤回记录）**:
The minimal durable representation left after a withdrawn announcement's retained content expires, containing only its non-reusable identifier, authoritative scope, withdrawal time, audience-safe explanation, and audit reference. It contains no former title, body, attachment, or audience-member data.
_Avoid_: Withdrawn content archive, announcement revision, deletion tombstone

**Announcement Priority（公告优先级）**:
The publication importance classified as normal, important, or urgent for presentation, delivery, and optional acknowledgement behavior. Priority does not widen audience, grant authority, or override notification and content-access boundaries.
_Avoid_: Permission level, server severity, automatic pin

**Announcement Read Acknowledgement（公告已读确认）**:
An audience member's explicit record that they viewed one specific published revision of an important or urgent announcement. A later revision requires a new acknowledgement, and acknowledgement never means agreement, acceptance, consent, or completion of a separate required action.
_Avoid_: Notification delivery, policy consent, vote, read receipt

**Poll Audience（投票可见范围）**:
The people permitted to discover and read one published poll and its audience-visible information. Every active platform member belongs to the audience of ordinary published platform and server polls, but being in the audience does not by itself permit vote submission.
_Avoid_: Voter list, voting permission, server whitelist

**Voting Eligibility（投票资格）**:
The independently evaluated right of one authorization principal to submit a vote in one poll. Platform polls derive ordinary eligibility from active platform membership, server polls from effective qualification for that server, and project polls from active membership in that project; a poll may define a narrower eligible group but visibility never widens eligibility.
_Avoid_: Poll visibility, content read access, administrator role

**Live Poll Electorate（实时投票人范围）**:
The non-snapshotted set of principals who satisfy a poll's frozen eligibility rule at the time they act before effective closure. A person who gains the qualifying relationship during an open poll may participate, while later loss prevents new ballot actions without retroactively removing an already accepted ballot.
_Avoid_: Opening-time voter list, invitation list, permanent electorate

**Accepted Ballot（已接受选票）**:
A ballot successfully submitted while its voter held voting eligibility. Later loss or expiration of the qualifying platform, server, project, or visitor relationship prevents later submission or modification but does not retroactively remove the accepted ballot from the result.
_Avoid_: Current voter eligibility, provisional vote, revocable membership vote

**Current Ballot（当前有效选票）**:
The sole accepted ballot version that currently represents one voter in one open poll and contributes to participation and results. An eligible voter may atomically replace it or withdraw it while voting remains open; superseded and withdrawn versions become audit history and never contribute to the current or final result.
_Avoid_: Ballot revision history, multiple votes, permanent first choice

**Published Poll Contract（已发布投票契约）**:
The title, restricted rich description, supporting attachments, choices, authoritative scope, audience, voting-eligibility rule, and voting mode that become fixed when a poll opens. Closing the poll early or extending its deadline changes timing only and requires a recorded reason; a closed poll cannot be reopened, and later substantive changes require a new poll.
_Avoid_: Editable announcement, mutable survey, reopened poll

**Cancelled Poll（已作废投票）**:
A formerly open or closed poll declared invalid because its configuration, conduct, compliance, or result cannot be trusted. It produces no valid result, visibly retains its cancellation reason, preserves its ballots only as governed audit evidence, cannot return to an active or closed-valid state, and may only be replaced by a new poll.
_Avoid_: Normally closed poll, deleted poll, corrected poll

**Archived Poll（已归档投票）**:
A published poll in closed or cancelled state that is removed from default listings while remaining read-only and available to its audience with its valid result or cancellation explanation. Archiving does not erase its ballots, evidence, identity, or underlying lifecycle outcome.
_Avoid_: Draft deletion, permanent deletion, reopened poll

**Poll Management Authority（投票管理权）**:
The current scoped authority to create, edit, publish, close, extend, or cancel polls: platform administrators govern platform polls, server administrators govern polls for their assigned servers, and project owners govern project polls and may delegate that authority to a project administrator. Creating a poll grants no authority that survives loss of the governing role or assignment.
_Avoid_: Poll creator ownership, global poll administrator, voter permission

**Named Ballot（公开实名选票）**:
An accepted ballot whose voter and selections remain intentionally associated as ordinary poll information. While the poll is open, result visibility releases aggregate information only; after valid closure, the final voter-to-selection association is disclosed to the poll audience.
_Avoid_: Protected ballot, cryptographic secret ballot, public poll audience

**Protected Ballot（受保护选票）**:
An accepted ballot whose voter and selections remain associated inside LAS LOG for duplicate prevention and exceptional investigation, while ordinary participants and poll managers receive only aggregate results and a voter may inspect only their own ballot. Access to another person's ballot detail is a platform-level security investigation requiring step-up authentication, a recorded reason, and immutable audit evidence; it is not a cryptographically untraceable secret ballot.
_Avoid_: Anonymous ballot, publicly named ballot, cryptographic secret ballot

**De-identified Protected Ballot（已去标识受保护选票）**:
A protected ballot whose voter-to-selection association has been irreversibly removed after its retention period while the selection remains available for the preserved aggregate result. It can no longer be attributed through ordinary operation or exceptional investigation and is not restored to an identifiable form from historical backup.
_Avoid_: Active protected ballot, encrypted identity link, deleted result

**Poll Abstention（投票弃权）**:
An optional explicit ballot choice that records participation without supporting any candidate option. It is mutually exclusive with every ordinary selection, contributes to participation and quorum when those measures apply, and never contributes to an option's approval count.
_Avoid_: Missing ballot, blank submission, rejected ballot

**Poll Result Visibility（投票结果可见时机）**:
The immutable rule that determines when aggregate poll results become visible to the poll audience: only after closure, after a person has submitted an accepted ballot, or live while the poll is open. Poll-management authority does not bypass this timing rule, and a cancelled poll has no valid result to disclose.
_Avoid_: Poll audience, ballot privacy mode, administrator preview

**Survey Poll（意见调查）**:
A poll that gathers and reports participant preferences without quorum, passage, failure, or a governance conclusion. Its result informs later judgment but creates no authorization or mandatory action.
_Avoid_: Decision poll, binding command, approval workflow

**Decision Poll（决策投票）**:
A poll whose frozen contract defines a passage rule and may define a quorum, and whose valid closure records a passed, failed, or no-quorum governance conclusion. That conclusion is evidence for authorized governance and never itself grants permission or automatically performs a ban, assignment, deletion, or other protected operation.
_Avoid_: Survey poll, automatic administrative command, permission grant

**Poll Quorum（投票法定人数）**:
An optional fixed minimum number of current ballots required for a decision poll to reach a passed or failed conclusion. Abstentions count toward it, withdrawn ballots do not, and failure to reach it produces a distinct no-quorum outcome rather than rejection of the proposal.
_Avoid_: Approval threshold, eligible-population percentage, survey participation

**Decision Approval Rule（决策通过规则）**:
The frozen binary rule that compares approve and reject ballots after quorum evaluation. It uses strict simple majority by default or a configured higher approval ratio, excludes abstentions from the approval denominator, and treats a tie or absence of any non-abstention ballot as failure.
_Avoid_: Poll quorum, plurality winner, survey result

**Platform Membership Removal（平台成员资格移除）**:
A platform-administrator action that ends a person's platform-member relationship and returns the persistent LAS LOG profile to platform-visitor status. It removes member-only eligibility without deleting the SSO account, LAS LOG profile, or independently effective visitor access assignments; any simultaneous access reduction is a separate explicit and audited action.
_Avoid_: SSO account deletion, platform access suspension, profile deletion

**LAS LOG Platform Access Suspension（LAS LOG 平台访问限制）**:
A LAS LOG-owned safety restriction that prevents one authorization principal from performing protected LAS LOG operations regardless of platform membership or visitor access assignments, without disabling or deleting the independently owned SSO account. It is distinct from membership removal and preserves the profile and business history for review.
_Avoid_: SSO account deactivation, visitor demotion, role revocation

**Deleted Authorization Principal（已删除授权主体）**:
The terminal LAS LOG representation of an authorization principal whose SSO account has been permanently deleted. It permanently retains only issuer, subject, deletion time, and audit reference for identity and deleted-user attribution; its former assignments and ownership cease to be effective, and personal profile fields are removed.
_Avoid_: Archived user, disabled account, reusable account record

**Minecraft Login Server（Minecraft 登录服）**:
A restricted waiting environment for players completing Minecraft identity binding or LAS LOG authentication before entering a gameplay server. Presence in this environment grants neither LAS LOG platform admission nor gameplay access.
_Avoid_: Whitelisted gameplay server, platform invitation, SSO server

**Minecraft Identity（Minecraft 游戏身份）**:
A premium or offline game identity distinguished by its authentication mode and UUID rather than its display name. Premium and offline identities sharing a name remain separate, regardless of whether they belong to the same LAS LOG principal.
_Avoid_: Minecraft username, SSO account, merged premium/offline identity

**Minecraft Identity Link（Minecraft 身份绑定）**:
The LAS LOG-owned exclusive association of a Minecraft identity, including its premium or offline mode and UUID, with one SSO authorization principal. Premium links require official connection authentication, while offline links reserve a name-derived identity through first browser-confirmed binding and still require owner authentication on every new connection.
_Avoid_: SSO Minecraft account, username binding

**Offline Minecraft Identity Link（离线 Minecraft 身份绑定）**:
A persistent Minecraft Identity Link reserving a standard name-derived offline UUID for one LAS LOG principal until the link ends; different UUIDs are independent identities even when their names differ only in case. It records local ownership, not official Minecraft authentication, and alone grants no connection or server access.
_Avoid_: Offline access session, join pass, premium identity proof

**Offline Minecraft Access Session（离线 Minecraft 访问会话）**:
A server-managed authentication state of one active offline-mode gateway connection confirmed in the browser by its current Offline Minecraft Identity Link owner. It survives backend-server changes within that gateway connection while each target server receives a fresh access decision; the same principal may authorize multiple independently audited connections.
_Avoid_: Offline identity link, shared join pass, permanent login

**Minecraft Binding Challenge（Minecraft 绑定凭证）**:
A five-minute, single-use, opaque credential delivered by the login gateway to one active Minecraft identity session as a LAS LOG link. Browser confirmation establishes a mode-specific identity link only when the identity is available and the applicable premium or offline binding rules pass; use, expiry, or termination of the gateway session invalidates it.
_Avoid_: UUID query parameter, permanent activation link, SSO binding

**Offline Join Pass（离线临时通行证，历史术语）**:
A former proposal for a single-use offline entry credential, superseded by direct per-target admission from a confirmed connection. V1 has no independent Join Pass credential.
_Avoid_: Offline binding, reusable session token, shared whitelist token

**Minecraft Access Record（Minecraft 访问记录）**:
The 90-day evidence of one Minecraft access attempt and resulting connection, including principal, server, gateway connection, login mode, observed UUID and username, decision and reason, non-secret operation reference, and connection times. Records promoted to a security incident follow the two-year security-event retention policy.
_Avoid_: Permanent player profile, authorization assignment, raw token log

**Connection Source Signal（连接来源信号）**:
A gateway-observed game IP, LAS LOG-observed browser IP, or random browser-session marker used only to correlate access and identify anomalies. It is not proof of a physical device, IP mismatch alone never denies access, full IP addresses are restricted and retained for at most 30 days, and hardware fingerprinting is excluded.
_Avoid_: Device identity, player identity, hardware fingerprint

**Minecraft Session Control（Minecraft 会话控制）**:
The ability of a person to view and end their own active Minecraft connections, or of a server administrator to end a connection within their server with a recorded reason. Platform administrators may act across servers, and every administrative termination is audited.
_Avoid_: Server ban, account deactivation, silent disconnect

**Security Session Revocation（安全会话撤销）**:
An SSO-originated or user-requested security action, such as global sign-out, security password reset, or account deactivation, that terminates every LAS LOG and Minecraft session for the affected principal once LAS LOG observes the action. Ordinary browser sign-out ends only that browser session, and dependency unavailability alone terminates no established Minecraft connection.
_Avoid_: Browser logout, service outage, server switch

**Minecraft Access Anomaly（Minecraft 访问异常）**:
A pattern such as unusually frequent confirmation or admission requests, a new connection source, or unexpected concurrency that triggers rate limiting, notification, or administrator attention without itself becoming an automatic ban or a fixed account concurrency limit.
_Avoid_: Confirmed compromise, automatic ban, shared-IP violation

**Minecraft Identity Unlink（Minecraft 身份解绑）**:
A step-up-authenticated removal of a Minecraft identity link that immediately ends the UUID's access inherited from the former principal and disconnects its affected active game sessions. It imposes no rebinding cooldown and transfers no authority.
_Avoid_: Account transfer, whitelist transfer, delayed unlink

**SSO Service Access Decision（SSO 服务访问决定）**:
The SSO-owned decision that explicitly allows or denies one authorization principal access to first-party business services after considering the complete SSO account lifecycle. It communicates no LAS LOG role, scope, whitelist, ban, or other business authority.
_Avoid_: SSO role decision, raw account status, LAS LOG permission

**Observed SSO Account State（已确认 SSO 账号状态）**:
The latest SSO service access decision known to LAS LOG, obtained from a state-change notification or direct status query and usable for at most one minute without refresh. A restarted service must not extend an expired observation, and an unconfirmed state grants no protected access.
_Avoid_: LAS LOG account status, indefinite account cache

**Step-Up Authentication（二次认证）**:
Fresh evidence of SSO password authentication demanded before LAS LOG accepts a high-risk governance or security operation. V1 requires no second factor or MFA assurance. It proves the actor again but does not itself grant LAS LOG business authority.
_Avoid_: Permission recheck, confirmation dialog

**Service Principal（服务主体）**:
A non-human identity dedicated to one Velocity plugin, scheduled job, or backend service and limited to explicitly assigned service capabilities. It cannot hold human roles, sign in to management pages, or impersonate a person.
_Avoid_: Shared administrator account, technical user, user impersonation

**LAS LOG Authorization State（LAS LOG 授权状态）**:
The LAS LOG-owned assignments, scopes, ownership relationships, bans, and other business facts from which LAS LOG determines whether an identified person may perform an action.
_Avoid_: SSO claims, JWT permissions

**Protected Operation（受保护操作）**:
A LAS LOG business action that requires a current authorization decision. It is denied when current authorization state cannot be resolved after any still-valid authorization cache has expired.
_Avoid_: Public operation, authenticated-only operation

**Authorization Enforcement Boundary（授权执行边界）**:
The resource-owning business service that makes the final authorization decision for a protected operation after identity validation. An upstream gateway check does not replace this decision.
_Avoid_: Gateway-only authorization, trusted internal request

**Authoritative Scope（权威范围）**:
The server or project scope derived by the owning service from the requested resource and its stored relationships. A client-supplied scope identifier is input for locating a resource, not proof of the scope in which authorization should be evaluated.
_Avoid_: Client-declared scope, token scope

**Limited Delegation（有限委派）**:
A governance model in which platform administrators exclusively grant and revoke platform and server administrative roles, while those scoped administrators cannot delegate authority to others. Project-local roles are governed separately by project autonomy and can never grant authority outside their project.
_Avoid_: Full delegation, administrator self-appointment

**Platform Administrator（平台管理员）**:
An individually authenticated administrator whose authority covers LAS LOG as a whole, automatically includes every business permission in every scope, and includes governing administrative assignments. LAS LOG maintains at least one platform administrator and never permits ordinary administration to remove the last one; multiple administrators use independent accounts, and high-risk actions require recent SSO password authentication without MFA in V1.
_Avoid_: Super administrator, root user

**Platform Administrator Change（平台管理员变更）**:
A step-up-authenticated grant or revocation performed by an existing platform administrator with a recorded reason and notification to every platform administrator. It takes effect immediately, can never remove the final platform administrator through ordinary administration, and retains permanent minimal audit evidence.
_Avoid_: Shared administrator access, unrecorded role edit

**Platform Recovery Claim（平台恢复认领）**:
A ten-minute, single-use recovery link generated on the LAS LOG host and completed through recent SSO password authentication by the intended existing user. It identifies the user by verified issuer and subject but grants nothing until the host operator confirms the displayed identity.
_Avoid_: Username recovery, emailed administrator link, password handoff

**Platform Bootstrap（平台初始化）**:
The one-time host-confirmed claim with recent SSO password authentication that creates the first formal platform administrator only while LAS LOG has never been initialized and has no platform administrator. Successful bootstrap closes this path permanently; later loss of administration uses platform recovery instead.
_Avoid_: Recovery mode, default administrator, reusable setup link

**Recovery Host Operator（恢复主机操作员）**:
An individually identified operating-system administrator or member of the dedicated `laslog-recovery` host group who may run the local bootstrap and recovery tools. Shared host, SSH, remote-desktop, and cloud-console identities are excluded.
_Avoid_: Platform administrator, shared server account, remote recovery caller

**Recovery Audit（恢复审计）**:
The security evidence written both to LAS LOG and to the protected operating-system log before bootstrap or recovery authority becomes active. It identifies the host operator, verified SSO subject, reason, actions, timing, and outcome.
_Avoid_: Application debug log, single-destination recovery record

**Recovery Administrator（恢复管理员）**:
A host-authorized, maximum-one-hour emergency assignment limited to inspecting platform-administrator state, suspending an inaccessible administrator, creating one formal platform administrator, closing recovery mode, and viewing the recovery audit. It has no ordinary platform, server, project, deletion, user-data, or audit-export authority and ends immediately after successful repair.
_Avoid_: Temporary platform administrator, break-glass superuser, permanent recovery account

**Scoped Administrator（范围管理员）**:
An administrator whose authority is limited to an assigned business scope and excludes granting or revoking administrative roles.
_Avoid_: Sub-administrator, local super administrator

**Administrative Assignment（管理授权）**:
The association that gives a person an administrative role within a defined business scope. A person may hold multiple independent assignments, each of which can be revoked separately.
_Avoid_: Permission string, admin flag

**Assignment Expiration（授权到期）**:
An optional end time after which an administrative assignment no longer grants authority. Long-term assignments may have no expiration, while temporary assignments end automatically.
_Avoid_: Reminder date, manual review date

**Authorization Change Effect（授权变更效力）**:
The asymmetric visibility rule for LAS LOG-owned authorization changes: newly granted authority must become usable within one minute, while revocation, scope reduction, and bans must prevent every new request from exercising the former authority before the change is reported as successful. An assignment expiration becomes ineffective at its recorded end time; SSO-owned account-state changes follow the separate SSO propagation window.
_Avoid_: Eventual revocation, immediate grant guarantee

**SSO Account State Propagation（SSO 账号状态传播）**:
The bounded interval between an SSO service access decision taking effect at SSO and a running LAS LOG service enforcing it, which may last at most one minute. A recovering LAS LOG service reconfirms expired observations before protected use, while an unavailable dependency never turns an unknown state into permission.
_Avoid_: Immediate distributed revocation, indefinite account-state synchronization

**Permission（权限点）**:
A stable, named business capability that may be included in one or more roles. Its key describes a scoped business action, such as `server.whitelist.review` or `project.content.edit`, and remains independent of route, API, page, and component names.
_Avoid_: Role, permission group, API route permission, page permission

**Effective Permission Set（有效权限集）**:
The union of permissions provided by all of a person's currently effective role assignments in the authoritative scope. LAS LOG roles grant capabilities and do not contain negative permissions; mandatory restrictions such as bans, account deactivation, expiration, and lifecycle state are evaluated separately and may still prevent an action.
_Avoid_: Highest role, role priority, negative role permission

**Authorization Explanation（授权解释）**:
A read-only account view that groups the person's own effective roles, permission sources, scopes, expirations, applicable restrictions, and allow-or-deny reasons. It reveals no other person's authorization details.
_Avoid_: Permission editor, administrator impersonation, public role list

**Authorization Change Notification（授权变更通知）**:
A notice of a role, ownership, ban, or other authorization change. Every event uses in-app notification, while high-risk administrative, ownership, ban, and permanent-deletion events also use a verified external contact channel when that capability is available. An unavailable channel and an actual delivery failure are recorded distinctly and never presented as successful delivery; neither reverses a successful reduction of authority or safety restriction.
_Avoid_: Authorization transaction, audit evidence, approval

**Project Role Definition Change（项目角色定义变更）**:
An owner-governed change to the permissions included in a project role that applies automatically to every current assignment of that role. The change and its affected membership are visible through notification and authorization-change audit.
_Avoid_: Individual reassignment, new project role

**Project Role Retirement（项目角色停用）**:
An owner-confirmed end to a project role that immediately makes every assignment of that role ineffective while preserving the role's non-reusable identifier and final definition in audit evidence.
_Avoid_: Role rename, silent role deletion

**Retired Permission Key（已退役权限键）**:
A formerly recognized permission key that no longer grants any capability. It grants no replacement authority unless a coordinated, explicit migration maps it to a reviewed successor.
_Avoid_: Unknown permission fallback, automatic privilege mapping

**Authorization Change Audit（授权变更审计）**:
Tamper-resistant evidence of a permission or role assignment being granted, revoked, changed, or allowed to expire, including its actor, target, scope, time, and before-and-after state. It is retained for two years under the authorization governance policy.
_Avoid_: Application log, permission record

**Authorization Denial Log（授权拒绝日志）**:
Evidence that a requested business action was denied by authorization rules. Ordinary denial records are retained for 90 days, while a denial escalated as a security incident follows the security-event retention policy.
_Avoid_: Authentication failure, authorization change audit

**Audit Visibility（审计可见范围）**:
The maximum audit scope visible to an authorized viewer: a person may inspect their own records, a project owner may inspect project business audit, a server administrator may inspect redacted records for their server, and a platform administrator may inspect platform-wide records and temporarily reveal restricted evidence for a security investigation. Project administrators have no general audit permission, and no project authority exposes Minecraft connection-source data or another person's protected ballot.
_Avoid_: Global administrator log access, public audit history

**Audit Immutability（审计不可变性）**:
The rule that no human administrator may edit an audit event or delete it before its governing retention period expires. Authorized export is permitted and is itself audited, while expiry is performed only by the retention process.
_Avoid_: Administrator log edit, manual early deletion

**User Impersonation（用户模拟）**:
The ability for an administrator or service to obtain or act through another person's session. LAS LOG does not provide this capability; support uses authorization explanations and audit evidence without becoming the user.
_Avoid_: Support login, administrator login-as, session takeover

**Account Deactivation（账号停用）**:
A reversible global identity state that prevents the person from performing every LAS LOG protected operation regardless of assigned authority once propagated from SSO. LAS LOG retains the person's business relationships so they may become effective again after the same SSO principal is reactivated.
_Avoid_: Minecraft server ban, role revocation

**SSO Account Deletion Pending（SSO 账号待删除）**:
A reversible SSO lifecycle restriction that denies LAS LOG protected operations and ends current sessions during the account-deletion waiting period without ending roles, ownership, Minecraft identity links, whitelist entitlements, or server bans. Cancellation permits those unchanged relationships to become effective again through a new login but never restores an old session.
_Avoid_: Permanent account deletion, early business-data deletion, account deactivation

**SSO Account Permanent Deletion（SSO 账号永久删除）**:
A terminal SSO lifecycle outcome that cannot be vetoed by LAS LOG roles or ownership and makes the corresponding authorization principal permanently unusable. Only when deletion executes does LAS LOG end its active relationships, remove its personal profile data, Minecraft identity links, whitelist entitlements, and server bans, and treat every later SSO subject as a new principal without deleting shared business content.
_Avoid_: Account deactivation, project deletion, ban transfer

**Account Deletion Impact Notice（账号删除影响提示）**:
A non-blocking, business-system-owned notice that identifies the principal's current platform, server, and project responsibilities before and during the SSO deletion waiting period. SSO provides only a general warning and links to each service; an unavailable service or incomplete notice neither transfers authority nor delays or vetoes permanent SSO account deletion.
_Avoid_: Deletion approval, automatic responsibility transfer, SSO deletion veto

**Minecraft Server Ban（Minecraft 服务器封禁）**:
A restriction on one authorization principal within one Minecraft server that prevents every currently or subsequently linked Minecraft UUID from joining that server or receiving its gameplay whitelist. It is indefinite by default but may have an explicit expiration. It neither deletes a whitelist entitlement nor pauses that entitlement's expiration; when the ban ends, an independently still-effective entitlement grants access again. It does not affect other servers or remove independently held platform, project, or administrative authority.
_Avoid_: Account deactivation, platform ban

**Minecraft Server Ban Appeal（Minecraft 服务器封禁申诉）**:
A request by the banned authorization principal for review of one still-effective server ban. It is separate from a whitelist application, changes no entitlement by itself, and records whether the ban was lifted, upheld, withdrawn from review, or ended independently before review completed.
_Avoid_: Whitelist application, automatic unban, punishment deletion

**Server Whitelist Entitlement（服务器白名单资格）**:
One independently approved or granted source supporting an SSO authorization principal's qualification for one Minecraft server through currently linked premium identities or an owner-authenticated offline gateway session. Multiple sources may coexist, each preserving its provenance, eligibility and independently governed lifetime. A MEMBER source ends on membership removal; a VISITOR source also depends on effective `server.access.qualify` support. Ending one source does not end another or imply principal-wide exclusion while other support remains. UUID entries synchronized to Minecraft are derived access data, not authoritative grants.
_Avoid_: UUID whitelist approval, Minecraft whitelist entry

**Server Whitelist Support（服务器白名单支持汇总）**:
The union of one principal's currently effective, independently eligible entitlement sources for one server. A longer or indefinite source may dominate the current result without replacing shorter sources, and loss of that source may fall back to remaining support. This is not itself permission to enter: account and platform restrictions, server lifecycle, bans, identity links and connection authentication remain separate current conditions.
_Avoid_: Permanent allow cache, merged entitlement, principal-wide ban

**Server Whitelist Application（服务器白名单申请）**:
A person's recorded request for a server whitelist entitlement for their own authorization principal on one Minecraft server. It preserves the submitted request and its review outcome as history; approval creates a separate whitelist entitlement, while later removal of that entitlement never rewrites the earlier application outcome and a later attempt creates a new application.
_Avoid_: UUID application, whitelist entitlement, mutable approval record

**Minecraft Access Decision（Minecraft 访问决定）**:
The LAS LOG decision for one server and Minecraft UUID, derived from the UUID's current identity link, the linked principal's server whitelist entitlement, applicable server ban, and account state.
_Avoid_: SSO whitelist decision, UUID-only authorization

**Minecraft Whitelist Projection（Minecraft 白名单投影）**:
The replaceable set of Minecraft UUID entries synchronized from current account whitelist entitlements, identity links, bans, and account state for enforcement by a Minecraft server. It can be rebuilt and never grants authority independently.
_Avoid_: Authoritative whitelist, account approval

**Enforced Minecraft Disconnect（强制游戏断开）**:
The immediate termination of affected active Minecraft connections after LAS LOG observes an account deactivation or applies a Minecraft server ban. Authorization-storage unavailability alone does not trigger this termination.
_Avoid_: Maintenance disconnect, authorization outage

**System Role（系统角色）**:
A platform-defined bundle of permissions that platform administrators may assign but may not redefine at runtime. New system roles may be introduced as the platform evolves.
_Avoid_: Custom role, hard-coded administrator check

**Role Definition Authority（角色定义权）**:
The exclusive authority of the platform release process to create or change system role definitions; it is distinct from a platform administrator's authority to assign those roles.
_Avoid_: Role assignment, administrator role editing

**Management Scope（管理范围）**:
The business boundary within which an administrative assignment is effective. The recognized management scopes are global, server, and project.
_Avoid_: Module scope, unrestricted role

**Global Scope（全局范围）**:
The scope covering LAS LOG as a whole and its platform-wide governance.
_Avoid_: All servers scope, super scope

**Server Scope（服务器范围）**:
The scope covering one managed Minecraft server.
_Avoid_: Minecraft-wide scope, server group

**Server Administrator（服务器管理员）**:
A holder of the single fixed administrative role for one server, assignable to multiple people and responsible for every routine server-scoped business content and management operation. It cannot delegate server administration, alter audit evidence, decide its holder's own punishment or appeal, grant authority outside that server, or grant `server.access.qualify` to a platform visitor; it may explicitly grant its own account a whitelist entitlement with a recorded reason and audit evidence.
_Avoid_: Server reviewer, whitelist operator

**Server Administrator Self-Conflict（服务器管理员自身利益冲突）**:
A ban, punishment, or appeal whose subject is the acting server administrator. The administrator cannot decide that matter; another administrator for the same server or a platform administrator must act. Whitelist access is an explicit exception: a server administrator may grant its own account a whitelist entitlement with a recorded reason and audit evidence.
_Avoid_: Ordinary server administration, self-approval

**Server Lifecycle Authority（服务器生命周期权力）**:
The platform-only authority to create, archive, or permanently delete a managed server, rotate its service credentials, or appoint its server administrators. Routine server content, rules, announcements, and player operations are not lifecycle authority.
_Avoid_: Server content management, server administration

**Managed Server Archive（托管服务器归档）**:
A reversible platform-controlled lifecycle state that stops LAS LOG from granting new Minecraft access to one managed server and closes its pending whitelist work while preserving its independently expiring entitlements, bans, history, and configuration. Restoration never reopens closed applications and leaves new-application intake paused until server administration explicitly opens it.
_Avoid_: Server ban, permanent server deletion, maintenance mode

**Permanent Managed Server Deletion（托管服务器永久删除）**:
An irreversible platform-controlled lifecycle outcome available only after server archive and a 30-day deletion request. It removes the server and its dependent business information and credentials without deleting independently governed projects, users, or global Minecraft identity links, while retaining only a non-reusable server identifier, deletion time, deletion-audit reference, and required audit evidence.
_Avoid_: Server archive, project deletion, server reset

**Managed Server Deletion Tombstone（托管服务器删除墓碑）**:
The permanent minimal record of a deleted managed server, containing only its non-reusable identifier, permanent-deletion time, and deletion-audit reference. Reuse of the former display name does not reuse the deleted server's identity, whitelist, bans, or relationships.
_Avoid_: Archived server, deleted server snapshot, reusable server record

**Project Scope（项目范围）**:
The scope covering one LAS LOG project.
_Avoid_: Content scope, ownership

**Project Creation Eligibility（项目创建资格）**:
The baseline ability of every active platform member to create a project and become its first owner without prior role assignment or administrator approval. A platform visitor is ineligible, and a Minecraft server ban does not affect an otherwise eligible member.
_Avoid_: Project role, platform approval, server privilege

**Project Creation Suspension（项目创建限制）**:
A reasoned, audited platform-administrator restriction that prevents one principal from creating additional projects without deactivating the account or changing authority in existing projects. It notifies the person, may expire automatically or remain indefinite, and restores creation eligibility immediately when lifted.
_Avoid_: Account deactivation, server ban, project-role revocation

**Project Content Visibility（项目内容可见性）**:
The project-level rule that selects either member-visible or project-private access for the project profile and its published works, announcements, and polls. It changes who may read project content but never grants membership, voting eligibility, administrative authority, or server qualification.
_Avoid_: Project membership, project role, poll eligibility

**Project Content Read Grant（项目内容查看授权）**:
An optionally expiring visitor access assignment of the visitor-grantable capability `project.content.read` for one identified project. Together with effective project visitor admission, it permits reading that project's profile and eligible published content regardless of the member-facing visibility mode, but grants no membership, voting, publishing, management, audit, or server authority.
_Avoid_: Project invitation, project membership, project role, broad visitor access

**Member-Visible Project（成员可见项目）**:
The default project visibility under which every active platform member may read the project profile and its published works, announcements, and polls without project membership or server qualification. A platform visitor still requires both project visitor admission and an explicit project-content grant.
_Avoid_: Public project, project membership

**Project-Private Project（项目私有项目）**:
A project visibility under which project content is readable only by project members, platform visitors satisfying both visitor-admission gates, and platform administrators. A platform administrator's direct read follows inherited authority and is not Platform Project Intervention; changing content or exercising project governance on the project's behalf remains an intervention.
_Avoid_: Archived project, anonymous public access, platform intervention for read-only access

**Work Ownership Scope（作品所有范围）**:
The single authoritative owner of a work: either one LAS LOG principal as a Personal Work or one project as a Project Work. Contributors and authorship attribution do not create shared ownership or silently change that scope.
_Avoid_: Author list, permission scope, server ownership

**Personal Work（个人作品）**:
A work owned directly by one LAS LOG principal rather than by a project. It is preserved through reversible SSO restrictions but is permanently removed with its attachments when that owner's SSO account is permanently deleted.
_Avoid_: Unassigned work, project work, profile attachment

**Personal Work Visibility（个人作品可见性）**:
The member-facing reading boundary of a personal work: a draft is owner-private, while a published work is either member-visible or private. Visitor admission is a separate owner-controlled gate and changes no authorship, ownership, visitor assignment, or management authority.
_Avoid_: Publication state, project visibility, anonymous-public work

**Personal Work Read Grant（个人作品查看授权）**:
An optionally expiring visitor access assignment of `work.read` for one identified personal work. Together with that work's effective visitor admission, it permits reading the published work without covering drafts, other works by the same owner, future works, or any management authority.
_Avoid_: Author-wide access, project content grant, work collaboration

**Project Work（项目作品）**:
A work owned by exactly one project and governed through that project's authority, visibility, and lifecycle. Contributor departure or account deletion does not transfer or delete the project-owned work.
_Avoid_: Personal work, contributor-owned work

**Work Attribution（作品署名）**:
The authorship or contribution relationship displayed on a work without conveying ownership or authority. Permanent deletion of an attributed principal preserves that relationship but replaces removed personal presentation with the Deleted Authorization Principal representation.
_Avoid_: Work ownership, contributor permission, retained personal profile

**Pending Work Attribution（待确认作品署名）**:
A 30-day proposed authorship or contribution relationship awaiting the identified LAS LOG principal's acceptance. At most one may be open for the same work, principal, and attribution type; it is visible only to that principal and authorized work managers and grants neither public attribution nor work-management authority.
_Avoid_: Published attribution, project invitation, editor assignment

**Work Management Authority（作品管理权）**:
The current authority to change a work's content, publication, archive state, or attribution. A personal owner holds it directly, while project-work authority comes only from project ownership or explicit project-role capabilities; attribution and project membership alone grant none.
_Avoid_: Authorship, read visibility, permanent-deletion authority

**Work Revision（作品版本）**:
An immutable snapshot created whenever a work is first published or its published content later changes. The audience reads only the current revision, while a revision that ceases to be current remains restricted governed history for two years rather than becoming a separate work.
_Avoid_: Draft autosave, copied work, editable history

**Work Management Audit（作品管理审计）**:
Immutable two-year evidence of attempted and completed work creation, revision, lifecycle, visibility, attribution, and deletion-governance actions, including actor, work, time, source, outcome, and relevant before-and-after state.
_Avoid_: Work revision, reader analytics, application debug log

**Archived Work（已归档作品）**:
A formerly published work removed from default listings while remaining read-only and available to its existing audience through its detail view. It may return to published state without changing identity or revision history.
_Avoid_: Unpublished draft, deleted work, hidden private work

**Work Deletion Request（作品删除请求）**:
A seven-day request required before independently deleting a work that has ever been published. It temporarily hides and freezes the work, may be cancelled by its personal owner or any owner of its project scope, and may be held by platform administration before automatic execution.
_Avoid_: Draft deletion, project deletion request, archive

**Work Deletion Tombstone（作品删除墓碑）**:
The permanent minimal record of an independently deleted work, containing only its non-reusable identifier, ownership-scope type, permanent-deletion time, and deletion-audit reference. It contains no title, content, attachment, revision, visitor assignment, or contributor list.
_Avoid_: Archived work, deleted-work snapshot, revision history

**Project Autonomy（项目自治）**:
The bounded authority of a project to define and assign its own project-local roles without granting any platform, server, or other-project authority.
_Avoid_: Platform delegation, unrestricted project administration

**Project Role（项目角色）**:
A project-defined bundle of project-local permissions that is valid only within one project.
_Avoid_: System role, platform role

**Project Membership（项目成员关系）**:
A relationship established only after an active platform member accepts a valid project membership invitation, permitting that person to receive ordinary or administrative roles within one project. Ending membership immediately ends every dependent project-role assignment, but cannot be used by a project administrator to remove an owner or another project administrator.
_Avoid_: Role assignment, project ownership

**Project Membership Invitation（项目成员邀请）**:
A time-bounded request for an active platform member to join one project, issued by a project owner or a project administrator holding delegated member-management authority and requiring the invited person to accept before membership exists. It never adds an owner, assigns a role, or admits a platform visitor.
_Avoid_: Direct member addition, project-owner invitation, role assignment

**Administrator-Assignable Project Role（管理员可分配项目角色）**:
An ordinary project role that project owners have explicitly allowed project administrators to grant and revoke. Roles not so marked remain owner-assigned, and no project administrator may assign a role to themselves or assign administrative or owner authority.
_Avoid_: Project administrator role, unrestricted role assignment

**Project Administrator Role（项目管理员角色）**:
The single owner-configured administrative role within a project, assignable to multiple project members and limited to delegable project-administration permissions. A project may define multiple ordinary roles but not multiple administrative tiers.
_Avoid_: Project owner, ordinary project role, administrator level

**Delegable Project Administration Permission（可委派项目管理权限）**:
A system-classified project-local management capability that project owners may include when defining a project-administrator role. It never includes owner membership, project-role definition, project-administrator appointment, project archive, or permanent-deletion authority.
_Avoid_: Owner authority, unrestricted project permission

**Owner-Reserved Project Authority（负责人保留权力）**:
A project-governance capability that cannot be included in any project role, including owner membership changes, project-role definition, project-administrator appointment or removal, project archive, and permanent-deletion decisions.
_Avoid_: Delegable administration permission, platform authority

**Project Owner（项目负责人）**:
A project member who shares equal ownership authority with the project's other owners, including defining project roles and appointing or removing project administrators. The creator becomes the first owner automatically; a project may later have multiple owners, ownership does not expire automatically, and owner membership changes follow owner consensus.
_Avoid_: Platform administrator, project editor

**Owner Consensus（负责人一致同意）**:
The agreement of every current project owner required to add another owner. An owner may leave voluntarily, while involuntary removal belongs exclusively to platform administration, and ordinary ownership changes must retain at least one owner; terminal loss of the sole owner's SSO account archives the project for platform intervention.
_Avoid_: Majority vote, unilateral owner removal

**Owner Governance Action（负责人治理操作）**:
A project-local governance change that any project owner may perform independently, including changing project roles or appointing project administrators. It takes effect immediately and is visible to every other owner through notification and audit history.
_Avoid_: Ownership change, owner vote

**Project Archive（项目归档）**:
A reversible, read-only project-lifecycle state in which project information retains its existing visibility but no project operation may change it. Any project owner may restore the project; archiving is distinct from requesting permanent deletion and does not itself imply a deletion deadline.
_Avoid_: Permanent deletion, deletion countdown

**Project Platform Suspension（项目平台管制）**:
A reasoned, audited platform-administrator restriction that stops project modification and ordinary visibility while preserving the project for owner and platform review. Owners cannot lift it; it may expire or remain indefinite, and lifting restores the project's preceding lifecycle state and visibility rather than deleting information.
_Avoid_: Project archive, permanent deletion

**Permanent Deletion Request（永久删除请求）**:
A 30-day request, initiated by any project owner, that precedes permanent project deletion. Every owner is notified, any owner may cancel it, platform administration may place it on hold, and deletion proceeds automatically only after the waiting period expires without cancellation or hold.
_Avoid_: Archive, immediate deletion

**Permanent Project Deletion（项目永久删除）**:
An irreversible project-lifecycle outcome that removes all project business information while retaining only the minimum tombstone and audit evidence needed to prove and explain the deletion.
_Avoid_: Archive, soft delete

**Project Deletion Tombstone（项目删除墓碑）**:
The permanent minimal record of a deleted project, containing only its non-reusable identifier, permanent-deletion time, and deletion-audit reference. It contains no project name, description, content, attachments, or membership list.
_Avoid_: Archived project, deleted project snapshot

**Deletion Root（删除根对象）**:
A business object whose permanent deletion defines the complete set of dependent information that must not be revived by a historical restore. One deletion-root record covers its descendants rather than recording every deleted database row separately.
_Avoid_: Deleted row, deletion item

**Deletion Suppression Ledger（删除抑制台账）**:
An independent, append-only collection of minimal deletion-root records used after historical recovery to prevent permanently deleted business objects and their descendants from being revived. It contains only the object type, non-reusable identifier, deletion time, deletion-scope version, and audit reference.
Independence means that restoring an ordinary business backup cannot overwrite later deletion evidence; a separate database process alone does not establish that property.
_Avoid_: Business backup, deleted-content archive, row deletion log

**Ordinary Audit Export（普通操作日志导出）**:
An explicitly authorized snapshot of retained ordinary event metadata for an administrator's stated purpose. Generation is audited; it neither changes the original events nor extends their retention, reveals protected business bodies or credentials, or proves the browser received the file.
_Avoid_: Evidence-preservation hold, unrestricted investigation, permanent application archive

**Managed Server Deletion Request（受管服务器永久删除请求）**:
A platform-administrator-governed request made after archive with a30-day waiting period. A hold stops execution without stopping that clock; cancellation protects the server before irreversible execution, while unholding may make an overdue request immediately due. It is separate from archive/restoration and never grants a human execute-now permission.
_Avoid_: Archive countdown, immediate deletion, restored cancelled request

**Project Deletion Audit（项目删除审计）**:
The detailed evidence of a permanent-deletion request and its outcome, including actors, reasons, holds, cancellations, times, and results. It is retained for two years after permanent deletion.
_Avoid_: Project content, permanent tombstone

**Project Administrator（项目管理员）**:
A project member assigned an owner-defined administrative role whose permissions are selected only from the system-classified delegable project-administration set. Project owners define and manage that role; a project administrator cannot exercise owner-reserved authority or elevate their own authority.
_Avoid_: Project owner, platform administrator

**Platform Project Intervention（平台项目介入）**:
An exceptional, reasoned exercise of a platform administrator's inherited project authority in response to a violation, security event, owner unavailability, dispute, or owner request. It notifies every project owner and remains fully auditable; routine project governance belongs to project owners.
_Avoid_: Routine project administration, silent platform override

**Project Role Assignment（项目角色授权）**:
A record that gives an active project member a project role within one project. It may have an optional expiration and becomes ineffective automatically when that time is reached; an unexpired assignment may be extended with audit, while a post-expiration grant creates a new record rather than reviving the old one.
_Avoid_: Administrative assignment, ownership

**Coordinated Release（协调发布）**:
A release in which every component affected by an incompatible contract change is upgraded and verified as one supported combination. Components unaffected by the contract change do not participate.
_Avoid_: Permanent mixed-version support, mandatory whole-platform upgrade

**Partial Maintenance（部分维护）**:
A release state in which existing game sessions continue while new logins and contract-sensitive management operations are temporarily unavailable.
_Avoid_: Zero-downtime compatibility, full platform shutdown
