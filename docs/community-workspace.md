# Community workspace and content

[中文](zh-CN/community-workspace.md) · [Browser API](../specs/zh-CN/api/README.md)

Sign in and open /workspace. Complete entry and profile initialization first. The dashboard shows your handle and membership, up to six previewable servers, three game identities, three participating projects, three works you created and five published platform announcements. Game identities show their UUID, not a guessed name. Pinned announcements precede newer updates.

- Select a server status to open its rules and application. Opening the dialog neither accepts rules nor applies. View independent entitlement records in the access panel.
- Explore announcements, polls, works, people and game statistics from the header. The top-right inbox shows 99+ for larger unread counts. Only current platform or scoped server administration reveals the global management shortcut. The sidebar hides inaccessible groups. Project stewardship by itself opens project management from Projects, not the administrative workspace. Returning to the tab rechecks the overview; an unavailable overview clears old shortcuts. Nothing in this menu authorizes a command.
- The header checks unread notifications every 60 seconds while visible, after returning to the tab and after a successful read. Opening or filtering the inbox does not mark anything read. Click an unread notice or use its related action to mark just that notice read. Marking everything read requires confirmation. None of these operations accepts an invitation or rules, acknowledges an announcement or votes.
- The icon dock separates administration from regular destinations. Hover, focus or hold for a label. It stays visible in the workspace, moves away while scrolling down in reading and project views, and hides while editing Markdown. Administration uses its own navigation.
- /announcements supports scoped lists, drafts, publication and revision acknowledgements. /polls supports open decisions, voting and authorized results. /works supports personal and project drafts, publishing, files, credits and lifecycle actions. Each operation rechecks current permissions and its own version.
- The Markdown toolbar supports editing and preview. Raw HTML stays text. External images are not loaded; inline images must identify a file of the current work. Preview does not save, upload or publish.

## Platform delivery

Platform administrators can open /admin/delivery from Operations or the notification card. This reads the delivery queue, not anyone's inbox. The existing Operations count shows retained deliveries separately. Pending means the business action committed but inbox delivery is not yet confirmed. Delivery does not imply that the user has read the notice.

- Failed and delayed intents are subsets of pending, not additional rows. Groups cover platform, servers, projects, works, announcements and polls. Attempts count failures on still-pending intents, not a daily error total. The first attributable failure is eligible next tick; repeated failures wait 30 seconds, doubling to a one-hour cap. This is an earliest retry, not a delivery deadline.
- The last run describes this process only and is absent before its first attempt after restart. An empty queue alone says nothing about worker availability. A failed refresh clears previous results. Investigate persistent errors in the service and database; this screen cannot resend messages, change recipients or read bodies.

## Read contract

GET /api/v1/overview/home accepts one optional comma-separated sections parameter: PROFILE, IDENTITIES, SERVERS, PROJECTS, WORKS, ANNOUNCEMENTS, MANAGEMENT. Default: all. Empty, duplicate and unknown parameters are rejected; there is no lookup by another user. Returned sections contain items and status DATA, EMPTY, RESTRICTED or UNAVAILABLE. Cards carry only an ID, title, detail and time. They exclude private contact details, credentials, applications, ballots and full text. Navigation requests only MANAGEMENT. Login, SSO or global authorization uncertainty fails the whole request. An entry change during assembly causes a conflict; section reads are not a cross-domain snapshot. Use the owner API for details and commands.

Workspace and notifications share the same action list. Open the precise invitation, credit request or rules receipt in a dialog. A project proposal, poll or announcement opens its original detail. Opening a target does not submit a response. The workspace shows up to three items per tab. In notifications, use the matching group’s continuation or refresh if it has expired. A plus sign means a lower bound, a dash means no count can be confirmed.

The Reminders tab is not a third counter. It leads to profile setup if it is incomplete; otherwise it checks current expiring whitelist access on demand, including pending renewals whose original deadline is near. An unavailable result is not an empty list. Opening a server rechecks its rules and personal application; it never submits an automatic renewal.

GET /api/v1/me/action-items reads pending invitations, owner proposals requiring my response, credit requests, deferred invitation rules needing renewed consent, unacknowledged current announcement revisions and eligible open polls without my current ballot (including intent polls). Reading a message never completes these items. Only the corresponding resource commands can change the outcome. There is no independent task status or dismissal. Project assignments, reminders and management queues are not in these six groups.

The first request returns one window per group (limit 1–100, default 5). Continue a group with its kind, unchanged limit and nextCursor. Cursors expire after five minutes and bind the user, login, process and filter. An empty window with a cursor is not the end. Count loaded visible items only; totals are unknown while a cursor remains or a group is unavailable. Current entry is checked again before returning. This is not a cross-domain snapshot.

## Server status and Minecraft activity

The workspace’s Server Status card shows observations for up to six authorized servers and links to the full Minecraft activity page. It refreshes independently every 60 seconds while the page is visible, or when you select Refresh. Returning to a visible tab refreshes only when the previous read is stale. A denied read is not retried automatically.

A complete observation can show zero. A partial observation shows only what was observed, not a total; unavailable or unconfigured observations are unknown. Members see both people and game characters, deduplicated separately across servers. One person can play as two characters; server counts are never added to get the all-server count. Visitors see only people counts for authorized servers. Members can select an online count to open the roster. It lists one row per observed game character, with member or visitor labels when available, and refreshes only on request.

Minecraft activity also shows participation for members with positive recorded playtime: today and the rolling 7 and 30 calendar days (Shanghai time), plus all-time unique participants and recorded duration. The leaderboard starts at all time. Refreshing the online overview preserves other filters and the current ranking page while their selected scopes remain available.

## My server access

The workspace shows up to six servers in priority order. Select a status to open the existing rules, application, renewal, entitlement and appeal forms. The server centre loads the full visible directory on entry. A review never extends access; expiration during review is still possible. A permanent source keeps the overall term permanent. A warning begins at 30 days, becomes urgent at seven days and shows “expiring” in the final day. Refresh to get a new observation; nothing on this screen grants entry to a game.

GET /api/v1/me/server-access accepts no target identity. It applies the same browser, membership or independent visitor qualification and suppression rules as /servers/available. An unavailable visitor qualification provider is not an empty directory. The participant read combines visible servers, current rule acceptance, pending applications, active bans, withdrawal/rejection/removal cooldowns after applicable waivers, and supported sources. It returns neither reasons nor another person's data. Ordered by restriction, expiry, renewal, application, normal access, cooldown, open intake and paused intake, then deadline and server ID. Workspace cards carry status and the corresponding deadline only. A changed access projection is a conflict; any action still requires the owning service's current checks, versions and confirmation.

## Sign in and join

The public home page leads to /login or, for a confirmed login, /workspace. The login card sends you to LAS SSO. LAS LOG does not collect a password or register a second account. On a shared device, clear the stay-signed-in option. A failed callback, unavailable session and anonymous browser have different recovery actions. Returning to /signed-out checks the server session; the URL itself is not evidence of logout.

Use /onboarding to inspect the supplied invitation with the correct SSO account. Check each attached server's current rules before confirming. An invitation is not a URL parameter, and inspection is not redemption. Only after a confirmed redemption and a fresh relationship read does the page show success. Finish missing profile fields separately. To check deferred rights, open the receipt section with the non-secret invitation reference. If a response is lost, read that receipt instead of submitting again. No automatic activation or game access is implied by the success screen.

## My access to one server

Choose a server on the workspace to open its participation dialog. The summary suggests a section, not a right: the dialog checks the available directory, server preview and current rules receipt again. You can also open a server from /servers and choose rules, applications and renewals, individual grants, or bans and appeals. Opening a section only reads your own records. To read older records that are no longer in the directory, use the original reference on /server-rules.

A pending application opens for inspection, not resubmission. A renewal is for one finite grant, not the whole account. Select a source if there are several. An active ban with no pending appeal or cooldown allows a separate appeal. Confirm each write explicitly. After a conflict or uncertain response, refresh the relevant records before acting. Approval, expiry, ban removal, and game admission are separate decisions.
