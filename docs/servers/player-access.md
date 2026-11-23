# Get and manage your Minecraft server access

[简体中文](../zh-CN/servers/player-access.md)

For LASLOG members and visitors with a qualifying assignment for a specific server. First [complete platform entry](../getting-started/join-laslog.md) and sign in. Being a member, holding a visitor assignment, accepting rules, holding whitelist support and having a confirmed Minecraft connection are different facts. The target server still makes its own admission decision.

## Find your server and accept its rules

1. Open **Servers** (`/servers`), load the participant list and choose your server. The detail page (`/servers/{serverId}`) shows **Rules and my access**. You can also use **Server rules** (`/server-rules`) to load the available server selector. A visitor’s assignment must cover this exact server; check your assignments under **My access** (`/me/access`).
2. Explicitly read the current rules. Check the server, rule version and intake status. Read the text, tick the current-version acknowledgment and submit. Verify the recorded acceptance matches the current version. If rules change, read and accept the new version rather than relying on historical consent.
3. If a server no longer appears, use `/server-rules` and your existing server reference for available **own historical** reads. History is not participant access. If a read fails, do not assume the server or your records were deleted.

## Apply, read a decision or withdraw

1. In the own application panel, explicitly load your application state for the server. For a first application, select **Initial application**, enter a plain-text statement (required, up to 2,000 characters), confirm and submit. The server must be active with intake open, your current rules accepted, and your eligibility current. A ban, cooldown, pending application or already effective support can block a new initial request.
2. Reload your applications and select the submitted record for details. `SUBMITTED` means waiting for review, not a grant. If approved, follow the result to your entitlement records. If rejected, inspect the decision and cooldown; a rejection normally starts a seven-day application cooldown. Closure (for example, archive or loss of visitor support) is not a rejection.
3. To withdraw a still-submitted request, read its detail, confirm and withdraw. A paused intake does not itself stop withdrawal. Withdrawal cannot be undone and starts a 24-hour same-server application cooldown. It does not shorten an existing entitlement. Only one initial or renewal request can be pending per person and server.

## Renew or surrender an exact source

1. Read both **current support summary** and **own independent whitelist entitlements**. Check each source’s expiry, origin and status; one ended source does not imply all support ended. Visitor-origin support stays dependent on qualifying visitor assignments even after promotion to member.
2. Load the application panel. If a finite effective source is within 30 days of expiry and not yet expired, select **Renewal** and the exact candidate source. Use current rules, a statement and explicit confirmation as for an initial application. Pending renewal does not extend the deadline. Approval may extend the same source (`EXTENDED`) or, after natural expiry, award a new source (`REPLACED`); check the result and the support summary. Rejection or withdrawal does not shorten the original source.
3. To surrender support, read the exact active entitlement and confirm surrender. This ends only that source, closes any pending renewal attached to it and adds no cooldown of its own. Another source or a previous cooldown can remain. Review execution status separately if enforcement is pending; recording an end does not prove the game connection is closed.

## Appeal your own current server ban

1. In **My server bans and appeals**, load your bans, choose the exact active ban and read its appeal status. A ban is separate from existing entitlement history. Do not file a new whitelist application to bypass it.
2. If eligible, enter a statement, confirm and submit. Only one appeal can be pending for that ban. Reopen its detail to check status or explicitly withdraw a pending appeal. Rejection or withdrawal starts a seven-day cooldown for the same ban; no recent password is needed for your own submission or withdrawal.
3. `ACCEPTED` ends that ban; `MOOT` means it no longer needed a decision (for example, after lift or expiry), not that an administrator accepted it. Neither outcome creates whitelist support or guarantees admission.

If a rule, application, entitlement or ban changes while you are acting, reload the current record and reconsider before submitting. After a lost response, first read your own records for the result. If LASLOG shows effective support but the game denies entry, check current rules, bans, server availability and [Minecraft confirmation](../account/security-and-minecraft.md); report the server reference and result to its administrator without sharing credentials.

## Related specifications

- [Rules acceptance](../../specs/servers/rules-acceptance-contract.md)
- [Whitelist applications](../../specs/servers/whitelist-application-contract.md)
- [Renewals](../../specs/servers/renewal-contract.md)
- [Visitor qualification](../../specs/servers/visitor-qualification-contract.md)
- [Independent entitlement sources](../../specs/servers/multiple-entitlements-contract.md)
- [Entitlement governance and surrender](../../specs/servers/entitlement-governance-contract.md)
- [Server bans and appeals](../../specs/servers/ban-appeal-contract.md)
