# Release your OFFLINE Minecraft identity

[简体中文](../zh-CN/account/release-offline-identity.md) · [Session security and Minecraft identity](security-and-minecraft.md)

This releases one active OFFLINE binding you own. It does not release a PREMIUM binding, change a legacy route, sign you out of SSO or clear game saves.

> **Save handover risk:** A later claimant who successfully binds the same offline UUID may gain access to that character’s existing inventory, ender chest, progress and other saved data. LASLOG does not erase, isolate or migrate those saves. This operation does not transfer your LASLOG account, roles, whitelist access or account bans. Discuss any separate save handling with the server operator before proceeding.

## Inspect and confirm

1. Open **Session and security** (`/me/security`). Read your Minecraft links, select the exact OFFLINE identity and choose **Read my OFFLINE binding details**. Check the UUID, distinct link reference, management revision and binding time. Selecting an identity alone does not authorize a release.
2. If needed, verify your password at SSO in this same LASLOG browser login. Evidence lasts up to 15 minutes. Return and read the current binding again; password verification never submits or resumes a release.
3. Separately acknowledge the save-handover risk and confirm release of only the inspected OFFLINE binding. Then explicitly submit. There is no reason field and no additional confirmation outside those two acknowledgments. If the binding or revision is rejected, reread and decide again; do not reuse the old confirmation for a later binding.

## Recover an uncertain result

If the reply is lost or unavailable, the original command may have committed. You may reread current details without altering the retained original command. To retry, explicitly renew both acknowledgments and retry only that original command. An already committed command returns the original receipt; it cannot release a newer link. A refused retry does not necessarily resolve the original outcome. You can discard the in-memory command; that does not cancel any operation that already committed. The page never retries, recreates the command after navigation, or guesses a missing operation reference.

## Read execution separately

After receiving the release receipt, choose **Read this OFFLINE release’s operation status**. The release fact and execution counts are for that exact operation, not a claim about later ownership or the current server state. A pending receipt, recorded release, applied command or database end does not by itself prove that any connection physically closed. Treat `UNKNOWN` as unconfirmed and `NOT_REQUIRED` as no required closure, not an observed disconnect. Only `PHYSICAL_CLOSED` reports accepted closure for that operation’s required exact targets. This guide does not assert a live-server physical result.

## Related specifications

[OFFLINE identity release contract](../../specs/minecraft-gateway/offline-identity-release-contract.md)
