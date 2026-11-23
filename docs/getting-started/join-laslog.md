# Join LASLOG

[简体中文](../zh-CN/getting-started/join-laslog.md)

Use this guide if you received a LASLOG invitation. You need an account at the deployment’s SSO provider, current SSO access to LASLOG, and a valid invitation intended for you. SSO registration and LASLOG entry are separate: signing in does not create a visitor or member relationship. If you are setting up the first administrator rather than joining an existing deployment, use the [operator recovery and setup guide](../operations/recovery.md).

## Sign in and inspect the invitation

1. Open LASLOG and sign in through **Login** (`/login`). Enter your password only at SSO. On the workspace (`/workspace`), verify that the displayed account is the one you intend to use. Sign out and switch accounts if necessary; accepted access cannot be transferred.
2. Open **Entry and invitations** (`/onboarding`). Paste the invitation credential and choose **Check invitation**. Opening the invitation or inspecting it does not redeem it. Keep the credential private.
3. Review the invitation type and expiry, and any visitor assignments or attached servers shown. A visitor link can grant only its configured scope. A member invitation can admit a new member or promote an existing visitor; it does not replace independent visitor assignments.

## Confirm redemption

1. For a membership invitation, supply your private QQ number when requested: 5–12 digits, with a nonzero first digit. It is contact information, not a login credential.
2. For a first redemption with attached servers, read and acknowledge each server’s current rules. Check the server and expiry details as well. You cannot accept just some of the attached servers in this flow.
3. Check the confirmation for the displayed SSO account and choose **Confirm redemption**. Recheck entry state to verify **Visitor** or **Member**. If the result lists independent server entitlement references, inspect them on the corresponding server page. An entitlement record is not proof of admission to Minecraft.

Once admitted, use the same SSO account for later logins without a new invitation. Start with [your profile and notifications](../account/profile-and-notifications.md) or [server access](../servers/player-access.md). **My access** (`/me/access`) explains your visitor assignments and permission sources; it is not your whitelist inventory.

## If you cannot enter

- **Expired, revoked, exhausted or not for this account:** verify the current SSO account and contact the issuer for a suitable invitation. Do not try someone else’s credential.
- **Attached server changed, expired, is unavailable, or has a current ban or pending application for you:** the first redemption does not partially succeed or consume a place. Inspect again for updated rules and acknowledge them anew; for unresolved restrictions ask the issuer or the relevant server administrator.
- **Confirmation response lost:** recheck entry state and inspect the original invitation before acting again. A displayed prior redemption is not a second grant or a second use; accepting a member invitation as an existing member does not create attached grants.
- **SSO denied, session lost or platform access suspended:** check the session and sign in again if it expired; contact the SSO or LASLOG administrator for the applicable restriction. “Entry state not confirmed” means LASLOG could not verify it, not that you have no relationship.

## Related specifications

- [Platform onboarding](../../specs/platform/platform-onboarding.md)
- [Entry invitations](../../specs/platform/entry-invitation-contract.md)
- [Attached server entitlements](../../specs/servers/member-invitation-entitlements-contract.md)
- [SSO, session and onboarding](../../specs/web-security/identity-onboarding-contract.md)
