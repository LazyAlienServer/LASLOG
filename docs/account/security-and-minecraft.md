# Session security and Minecraft identity

[简体中文](../zh-CN/account/security-and-minecraft.md)

## Check this browser or verify your password

Open **Session and security** (`/me/security`) and check the displayed SSO account. To end only this LASLOG browser session, choose local sign-out. The separate SSO sign-out option takes you to the SSO provider. Neither control is the way to end one exact in-game connection.

1. When a sensitive LASLOG action requires recent authentication, choose **Verify password at SSO**, either here or in the relevant management area. Enter your password only at SSO, using the same account.
2. On return, recheck password status. The evidence is valid for up to 15 minutes and belongs to the initiating LASLOG login; another browser’s verification does not count. This is verification, not a password change. Use the SSO provider’s own account service to change a password.
3. Return to the intended task, read its current record again, confirm and submit explicitly. Successful password verification never resumes or submits a pending task. If the evidence is missing or expired, repeat verification in the same login. If the browser session expired or the service restarted, establish a new login first.

## Read or end one of your LASLOG browser logins

1. On `/me/security`, choose **Read my browser logins**. Your current browser appears separately from other usable LASLOG logins. The other list is paged and shows known deadlines, not devices, online presence or ended history.
2. To end a login, select the exact current or other row, check its reference and version, then explicitly confirm. You do not need a reason or extra password for this action. Ending another login leaves this browser available; reread the inventory to check the updated list.
3. If the current login ends or its result is uncertain, the page only rechecks this browser’s session; it never retries the end. If another login’s result is uncertain, reread the inventory before deciding whether to explicitly retry the retained original command. A rejected retry need not resolve the original result. Ending one LASLOG login does not end SSO or an established game connection and does not prove remote-token cleanup.

## Read your Minecraft identities

Choose **Read my Minecraft links and account status** to inspect active PREMIUM and OFFLINE identities and this read’s account status. Use **Next page** when offered. A bound identity does not prove current server access or that the player is online; unavailable does not mean no links. This panel does not unlink identities.

## Confirm a connection started in Minecraft

You need an active [onboarded LASLOG account](../getting-started/join-laslog.md) and a current confirmation link issued for your game connection. Some already-linked connections may be confirmed without a browser step; follow the game’s prompt if it issues a link.

1. Keep the game connection open. Open the private link from the game in the browser (`/minecraft-confirm`). Sign in if needed; reopen the current game link if the token is no longer present. Opening the page or checking the token does not bind anything.
2. Choose **Check connection details**. Compare the shown game name and mode with your connection, check validity and verify the current LASLOG account before checking the acknowledgment.
3. Choose **Explicitly confirm this connection** and read the result. Success confirms that connection’s identity, not admission to a target server. Return to the game; the target checks current policy and your [server access](../servers/player-access.md) separately.

If you are not onboarded, obtain and accept a separate platform invitation. If the identity belongs to another account, use the current owner’s account; confirmation does not transfer ownership. If the link is expired, used, unavailable or the connection ended, get a fresh link for the current game connection. On a service error, recheck the session and current link instead of assuming success or sending repeated confirmations.

## Read your Minecraft connections in the browser

Open **My access** at `/me/access` and in **Minecraft connection records** choose **Read my Minecraft connection records**. Select the exact record to inspect its status version and any accepted physical close, or explicitly request the next page. This is retained history for the signed-in owner, not a live list or another player’s records. Creation, identity confirmation and the last allowed admission do not prove actual arrival or current gameplay. Missing physical evidence is unknown. If the read fails or a continuation expired, explicitly start from the first page; do not treat the failure as an empty inventory.

## Exact connection ending and PREMIUM unlink: API only

This read UI does not provide own or server-scoped END or PREMIUM unlink. OFFLINE release is available through the separate [own identity workflow](release-offline-identity.md). The other actions are for authorized API consumers using the current session and same-origin and CSRF protection.

| Task | Inspect, then act |
| --- | --- |
| Inspect your connections | Read `/api/v1/me/minecraft/connections`, then the exact `/{connectionId}` detail; keep the inspected revision. This is not a list of other players. |
| End one confirmed connection | Submit to `/api/v1/me/minecraft/connections/{connectionId}/end` with the inspected revision, explicit confirmation and an idempotency key. No extra password is required. It does not unlink the identity or end your other sessions. |
| Release an OFFLINE link | Read `/api/v1/me/minecraft/offline-identities/{identityUuid}`, then submit to `/api/v1/me/minecraft/offline-identities/{linkRef}/release` with the inspected revision, key, explicit confirmation **and** save-handover acknowledgment. Existing UUID-based saves are not erased or migrated: a later valid claimant of that offline identity may access those saves. Verify your SSO password in the initiating login before submitting. |
| Release a PREMIUM link | Read `/api/v1/me/minecraft/premium-identities/{identityUuid}`, then submit to `/api/v1/me/minecraft/premium-identities/{linkRef}/release` with the inspected revision, key and one explicit confirmation. Recent password evidence is required; the OFFLINE save-handover acknowledgment does not apply. This does not transfer Mojang credentials or game data. |

Read the original operation’s status by its returned reference. `ENDED` or `RELEASED` is the recorded result; execution can still be pending and `APPLIED` is not proof of physical closure. Only `PHYSICAL_CLOSED` confirms closure for the operation’s exact applicable connection(s); `NOT_REQUIRED` means no closure was required, while `UNKNOWN` remains unconfirmed. After a lost reply, use original-key lookup where supported (connection end and PREMIUM release) or follow the contract’s explicit same-key, same-input replay. Never reuse the key for a later connection or link, and do not take a missing status as proof that the command did not commit. If the inspected version is stale, inspect the current object again before deciding whether to issue a new command.

## Related specifications

- [Recent password evidence](../../specs/web-security/password-evidence-contract.md)
- [Minecraft browser confirmation](../../specs/minecraft-gateway/minecraft-browser-confirmation-contract.md)
- [Human connection reads](../../specs/minecraft-gateway/human-connections-contract.md)
- [Own connection ending](../../specs/minecraft-gateway/own-minecraft-connection-end-contract.md)
- [OFFLINE identity release](../../specs/minecraft-gateway/offline-identity-release-contract.md)
- [PREMIUM identity release](../../specs/minecraft-gateway/premium-identity-release-contract.md)
