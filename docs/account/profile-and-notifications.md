# Profile and notifications

[简体中文](../zh-CN/account/profile-and-notifications.md)

Sign in with an active, [onboarded](../getting-started/join-laslog.md) visitor or member account. These settings belong to LASLOG; they do not edit your SSO identity or Minecraft links.

## Edit your display profile or avatar

1. In **Personal profile** (`/me/profile`), explicitly read your profile. Enter a display name or plain-text bio as desired. Confirm and save; an empty field clears its saved value. Check the returned profile for the new values.
2. To replace the avatar, choose a static JPEG or PNG (up to 2 MiB and 2048 pixels on each side). Review the local preview, then confirm and upload. LASLOG saves a centered 256×256 PNG, not the original file. To clear it, discard any selected image, confirm removal and choose **Remove avatar**; the page shows a generic icon when no image is set. A local preview alone is not a saved change.
3. If the server reports a version conflict, re-read your profile before editing again. For invalid or oversized images, choose a supported file. A service or permission error does not mean your profile or avatar is missing.

A link such as `/profiles/{principalId}` is not a public profile or a grant. An eligible member can view another eligible user’s display name, bio and avatar; a visitor viewing someone else can see the avatar but not the text. Your own display view can include the text. These views never show QQ.

## Update your private QQ contact

In **Personal profile**, read your current record, enter 5–12 digits with a nonzero first digit, confirm the private contact change and choose **Save QQ**. Visitors may leave or clear this field; members cannot clear a saved number. An existing member missing QQ can add it without a new invitation and can still edit display fields. Saving the number does not verify ownership or bind a QQ account.

This number is not shared in the directory or inbox. Authorized membership administrators can read it for an eligible member only in a separate audited contact action with a reason, explicit confirmation and recent SSO password evidence. See [platform governance](../administration/platform-governance.md) for that administrator task.

## Read notifications and set expiry reminders

1. Open **Notification center** (`/notifications`) and choose **Check my notifications**. Reading the inbox neither acknowledges a notice nor performs the underlying business action. Choose **Mark as read** for each item you want to acknowledge and verify its read status.
2. Read reminder preferences explicitly, set the global ordinary whitelist expiry reminder switch, confirm and save. Re-read on conflict. This switch does not silence security or lifecycle notices. The ordinary in-app thresholds are 30, 7 and 1 day for the server’s current combined support, not one reminder per source. A later or indefinite source can extend that support.
3. Notifications are local and in-app, not email, SMS or QQ messages. If a notice is missing or late, check the underlying invitation, access or entitlement directly. Inbox delivery status does not prove that you read the notice or that a game-side action completed.

## Related specifications

- [Profile, avatars and member contact](../../specs/platform/profile-contract.md)
- [Local in-app notification delivery](../../specs/platform/notification-contract.md)
- [Whitelist reminders and preferences](../../specs/servers/whitelist-reminders-contract.md)
