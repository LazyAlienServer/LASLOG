# Minecraft population and observed playtime

[Canonical Chinese contract](zh-CN/minecraft-gateway/activity-contract.md) · [Permission matrix](zh-CN/platform/permission-matrix.md) · [People disclosure](zh-CN/platform/people-directory-and-handle-contract.md) · [C2 browser sessions](browser-session.md) · [Established gameplay during outages](zh-CN/adr/0037-preserve-established-gameplay-during-laslog-outages.md)

## What counts

Only confirmed arrivals at managed game servers count. A waiting connection or an unused admission does not count. If a transfer is refused and the player stays on the original server, observation continues there. Idle play counts; telemetry does not establish eligibility, grant or extend whitelist access, or prove a physical disconnect. Both community and per-server population count distinct LASLOG people, not connections; server counts cannot be added to obtain the community count.

Playtime credits the interval between consecutive valid snapshots with consecutive sequence numbers for the same arrival in the same reporting generation, strictly below the stale threshold. An observation gap or reporter restart is not backfilled. Each person, server, Minecraft identity, and identity-by-server total unions overlapping intervals independently; breakdowns need not add up to the total. The confirmed owner and Minecraft mode/UUID identify the historical account; renaming or rebinding does not reassign historical playtime. Timestamps are stored in UTC and daily totals split at Asia/Shanghai midnight. A calendar year is not a rolling 365-day window.

## Gateway HTTP and configuration

`laslog.activity.enabled` defaults to `false` and requires the gateway, connection reporting, binding, and direct admission to be enabled. Browser reads also require the configured BFF and onboarding. `laslog.activity.heartbeat-seconds` defaults to `60` (whole seconds from 30 through 60); `laslog.activity.sample-minutes` defaults to `5` (1, 5, 10 or 15). Changes take effect on restart and do not reinterpret old samples. Freshness and time credit both stop at three heartbeat intervals, including equality.

The gateway's current machine bearer authenticates `POST /api/v1/gateway/activity/session` with `{}`. The response supplies `generation`, `heartbeatSeconds`, and `freshnessToken`. The stock Velocity plugin uses the server-provided interval; this is separate HTTP traffic, not WebSocket. Each `POST /api/v1/gateway/activity/heartbeat` carries that generation, a positive decimal string `sequence`, the token, and a complete `active` list of `connectionId`, `serverId`, `transferId`, and positive decimal string `arrivalSequence`. Successful reports supply the next token. An exact retry neither credits time twice nor renews freshness. Replaced generations, expired tokens, and older or conflicting sequences cannot overwrite the current state. An accepted empty snapshot observes nobody. Requests exceeding 512 entries or 128 KiB are rejected, not truncated. Statistics failures do not change game admission or enforcement.

At settlement, exclude individually verified arrivals that have since been retired; reject the snapshot if an arrival cannot be verified. An older confirmed arrival cannot replace a newer one, even if the connection was omitted from a later report. A denied or unused transfer is not an arrival. Archiving a server ends observation continuity there; restoring it neither makes previous observations current nor credits the intervening time.

**Lost heartbeat response:** retry the exact payload only if the observed state is unchanged. A retry of the last fully accepted snapshot returns the same next token while the generation is current, the session is fresh and the receipt digest remains available. Partial acceptance leaves no whole-payload digest containing excluded arrivals. The original request can therefore succeed and its retry return `409`; this does not imply rollback. Deletion or expiry can also invalidate the receipt. On `409`, discard the old token, back off and negotiate a new session. Do not take over a still-fresh session or backfill the gap.

## Browser reads and limits

Open **Minecraft activity** from the workspace shortcuts (`/activity`); it is not a primary navigation tab. The viewer needs a current browser login, platform entry and completed profile initialization. Under C2 independent mode these are ordinary local reads: temporary OP unavailability alone does not deny a valid login with current local permission. An ended login, a locally known restriction, or an unavailable security or authorization check does not degrade to anonymous or empty results. Legacy logins still require the current SSO eligibility observation.

An archived server visible only through inherited platform administration still requires current SSO authority. Having a platform administrator title does not impose that requirement on ordinary reads that are already authorized without the inherited grant.

| Read | Scope and limits |
| --- | --- |
| `GET /api/v1/minecraft/activity/overview` | Entered members can see the community aggregate. Members and visitors see only servers where they currently have participant or scoped manager history access. Visitors do not receive the community aggregate. |
| `GET /api/v1/minecraft/activity/history` | Same scope rules; omit `serverId` for the member-only community aggregate. `24h` (default) uses the configured sampling resolution, at most 1,440 points; `7d` and `30d` use hourly points; `year` uses Shanghai calendar days. |
| `GET /api/v1/me/playtime` | Current viewer only; no target selector. Includes private Minecraft accounts and server breakdowns. A server entering irreversible deletion is hidden from the breakdowns even before cleanup; totals without a server reference are retained. |
| `GET /api/v1/minecraft/playtime/leaderboard` | Current members only, including single-server boards, with current scope checked on every page. Up to 20 entries per page; ranks and scores are fixed for a snapshot lasting at most five minutes. The cursor is bound to the current login and filter; restart, expiry or invalidation requires reading again from page one. No Minecraft account identity or internal person UUID is returned. |

Personal playtime and leaderboards support `today` (default), `7d`, `30d`, `year`, and `all`. The 7- and 30-day time totals include today and the preceding 6 or 29 Shanghai calendar days. `year` is optional only with `range=year`: it defaults to the current Shanghai year and accepts 2000 through that year. `all` means all retained recorded time, not time before collection. Totals are shown in whole seconds. Browser responses are not cacheable.

A leaderboard name is a current label, not cached in the ranking snapshot. Only a locally active, initialized, entered person can have a name disclosed: prefer their LASLOG `displayName`, otherwise show their current `@handle`, never a UUID. Local suspension, terminal suppression and incomplete initialization hide the label (the score may remain). OP freeze or pending deletion is not by itself a reason to hide the label; the leaderboard does not query the OP for ranked people or require recent per-person SSO approval. Confirmed permanent deletion removes personal statistics and invalidates affected snapshots. This projection does not grant access to a profile or eligibility for a business action.

If a profile is being updated and its current label cannot be read safely, that entry is anonymous for this read. Other rows, ranks and scores remain available. Reading the same snapshot again may show the updated name.

## Coverage and retention

`COMPLETE` can show a measured zero. `PARTIAL` means only some of the expected observations were available. `UNAVAILABLE` means a missing observation; `NOT_CONFIGURED` means collection was not configured for the period or scope. Missing observations remain gaps, not zeros. Sample means and peaks exclude incomplete observations; the peak is sampled, not instantaneous.

Keep current gateway state only, not a heartbeat archive. Closed observation segments and population samples expire after 90 days; daily playtime and daily population summaries have no scheduled expiry. Permanent account deletion removes owned personal statistics. Permanent server deletion removes statistics referencing that server without retroactively subtracting server-free personal or community totals. Reapply deletion suppression before restored data is exposed; restored observations are not current presence.
