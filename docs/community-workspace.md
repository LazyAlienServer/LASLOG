# Community workspace and content

[中文](zh-CN/community-workspace.md) · [Browser API](../specs/zh-CN/api/README.md)

Sign in and open /workspace. Complete entry and profile initialization first. The dashboard shows your handle and membership, up to six previewable servers, three game identities, three participating projects, three works you created and five published platform announcements. Game identities show their UUID, not a guessed name. Pinned announcements precede newer updates.

- Open the server dialog to review the current rules and application. Opening the dialog neither accepts rules nor applies. See your access page for actual entitlements.
- Explore announcements, polls, works, people and game statistics from the header. The top-right inbox shows 99+ for larger unread counts. Only current platform or scoped server administration reveals the global management shortcut. The sidebar hides inaccessible groups. Project stewardship by itself opens project management from Projects, not the administrative workspace. Returning to the tab rechecks the overview; an unavailable overview clears old shortcuts. Nothing in this menu authorizes a command.
- The icon dock separates administration from regular destinations. Hover, focus or hold for a label. It stays visible in the workspace, moves away while scrolling down in reading and project views, and hides while editing Markdown. Administration uses its own navigation.
- /announcements supports scoped lists, drafts, publication and revision acknowledgements. /polls supports open decisions, voting and authorized results. /works supports personal and project drafts, publishing, files, credits and lifecycle actions. Each operation rechecks current permissions and its own version.
- The Markdown toolbar supports editing and preview. Raw HTML stays text. External images are not loaded; inline images must identify a file of the current work. Preview does not save, upload or publish.

## Read contract

GET /api/v1/overview/home accepts one optional comma-separated sections parameter: PROFILE, IDENTITIES, SERVERS, PROJECTS, WORKS, ANNOUNCEMENTS, MANAGEMENT. Default: all. Empty, duplicate and unknown parameters are rejected; there is no lookup by another user. Returned sections contain items and status DATA, EMPTY, RESTRICTED or UNAVAILABLE. Cards carry only an ID, title, detail and time. They exclude private contact details, credentials, applications, ballots and full text. Navigation requests only MANAGEMENT. Login, SSO or global authorization uncertainty fails the whole request. An entry change during assembly causes a conflict; section reads are not a cross-domain snapshot. Use the owner API for details and commands.
