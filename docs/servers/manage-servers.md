# Manage LASLOG servers

[简体中文](../zh-CN/servers/manage-servers.md)

Use **Server management** (`/manage/servers`) with an active Platform Administrator account or a current Server Administrator assignment for the exact server. Read the management list, select a server, then explicitly read its detail. The selected server, checked version and current authority govern each submission. Platform-only actions are called out below. Players should use the [player access guide](player-access.md) instead.

## Create and configure a server

1. **Platform only:** after loading the list, open the create form; enter a name (1–64 characters) and optional summary (up to 500), verify your recent SSO password in this browser, confirm and create. Check the new server reference and `ACTIVE` / `PAUSED` state. This creates a LASLOG business record, not a Minecraft deployment, gateway credential, role assignment or grant. See [gateway registration and binding](../gateway/register-and-bind.md) for that separate task.
2. Under **Configuration and administrators**, select the operation: edit name/summary, publish plain-text rules (up to 10,000 characters), or replace the resource links (up to 20 HTTPS links). Confirm and save, then verify the updated detail. Publication creates a current rule version; inspect that version before directing players to accept it.
3. To open intake, first publish rules. Choose **Change application intake**, select `OPEN` or `PAUSED`, give a reason and confirm. Verify the returned state. Pausing stops new submissions, not pending review or permitted withdrawal; it is not archive.
4. **Platform only:** appoint a fixed Server Administrator by eligible member’s LASLOG principal reference, or revoke an inspected assignment. Provide a reason, optional UTC expiry for appointment, explicit confirmation and recent password evidence. Verify the assignment history/current list. A scoped administrator cannot delegate the role.

## Review whitelist applications

1. Select an `ACTIVE` server, then **Application review**. Load its review queue and explicitly inspect one pending application. Review the applicant, statement, current restrictions and rules, and for renewal the exact source and its inspected revision. Reviewing may continue with intake paused.
2. Choose approval or rejection. Supply a reason for rejection or self-approval; other approvals may leave the note blank (maximum 512 characters). For approval, the optional expiry uses UTC with `Z`; leaving it unset grants indefinite support. For a still-effective renewal, an explicit deadline must extend the existing expiry. Confirm the exact inspected application and submit. Ordinary review needs no extra password.
3. Verify the terminal decision and resulting entitlement. Initial approval creates a source; eligible renewal extends the source in place (`EXTENDED`) or, after natural expiry, creates a replacement (`REPLACED`). If someone else reviewed it, the applicant withdrew it, or its source changed, reread and respect the current result rather than overwriting it. Approval is not game admission.

## Grant, extend, remove or waive cooldown

In **Entitlements and cooldown**, inspect the target’s LASLOG principal reference and current eligibility, then inspect the exact entitlement for extension or removal. Use the separately displayed support summary to see whether other sources remain. Supply a reason (up to 512 characters) and explicitly confirm the chosen action.

| Action | Requirements and result |
| --- | --- |
| Direct grant | Grant an independent source to a currently eligible member or server-qualified visitor, with an optional future UTC expiry. It can add support alongside existing sources, but cannot bypass a pending application or active ban, accept rules for the player, or qualify an otherwise ineligible visitor. Verify the new source. |
| Direct extension | Select a current finite effective source and choose a strictly later UTC expiry or indefinite. No extra password. Verify the same source and new expiry; ended or already indefinite records cannot be extended. |
| Administrative removal | Requires recent password. Ends only the exact source and closes any pending renewal attached to it. It starts a seven-day same-server application cooldown, not a ban. Check other support and execution state separately. |
| End application cooldown early | **Platform only.** Inspect the exact current cooldown sources, give a reason, verify recent password and confirm. This waives only the inspected sources; subsequent cooldowns, bans and other eligibility checks still apply. It does not grant access. |

## Govern bans and appeals

Under **Bans and appeals**, inspect a target by LASLOG principal reference to create a ban or lift an exact ban. A ban has a required reason and may be indefinite or use a future UTC expiry. To review an appeal, load the queue, inspect the appeal and exact ban, then choose acceptance or rejection. Give a rejection reason. Lift and acceptance require recent password evidence. Do not act on a ban targeting yourself. Verify the exact terminal state: acceptance ends the ban, whereas `MOOT` or `EXPIRED` is not manual acceptance or lift. Lifting a ban does not reopen applications, grant support or cancel previously queued enforcement. Existing ban and appeal governance remains available while archived; new gameplay admission does not.

## Archive or restore

**Platform only.** Open **Lifecycle**, read server detail/history, verify your recent password in the initiating browser, give a reason and confirm the checked server version.

- **Archive:** blocks admission, forces `PAUSED` intake and closes pending initial and renewal applications without creating rejection cooldowns. Existing sources, bans and other history remain and deadlines still apply. Archive alone does not start deletion.
- **Restore:** first cancel any `WAITING` or `HELD` deletion request. Verify the restored server is `ACTIVE` with intake still `PAUSED`. Restoration revives no ended records; explicitly reopen intake only after checking rules and operating state.

For enforcement, use the displayed execution inspection when available. A database change, queued command or `APPLIED` state is not evidence that a particular player was physically disconnected. A pending or unavailable result must not be reported as closure.

## Request, hold or cancel permanent deletion

**Platform only; the deletion API must be enabled and the independent suppression ledger operational.** In **Lifecycle**, use the separate deletion panel to inspect the archived server. Keep its reference: the panel can query execution even when the server is absent from the ordinary list. Every mutation uses the checked versions, a single-line reason and explicit confirmation.

1. **Request** deletion of the archived server using recent SSO password evidence. Verify `WAITING` and the deadline, 30 days after request. No administrator can manually execute or shorten the wait.
2. **Hold** prevents execution but does not pause the clock. **Unhold** requires recent password and keeps the original deadline; an overdue request can execute immediately. **Cancel** a pending or held request before restoring the server. Hold and cancel do not require extra password evidence.
3. Once `EXECUTING`, cancellation and restoration are no longer possible. Read deletion status and history by reference; `DELETED`, not absence from the list, confirms completed deletion. There is no email delivery channel for this flow. If execution is stuck or the ledger is unavailable, follow the [operator recovery guide](../operations/recovery.md); do not substitute a manual purge or assert completion.

If authority expires, the version changes, or a response is lost, verify the current session and reread the exact server and affected record. After [recent-password verification](../account/security-and-minecraft.md), re-inspect and explicitly confirm again; the password return does not submit anything. Never assume a failed read is proof of no change.

## Related specifications

- [Managed server configuration](../../specs/servers/server-management-contract.md)
- [Whitelist review](../../specs/servers/whitelist-review-contract.md) and [renewals](../../specs/servers/renewal-contract.md)
- [Independent entitlement sources](../../specs/servers/multiple-entitlements-contract.md) and [entitlement governance](../../specs/servers/entitlement-governance-contract.md)
- [Extension and cooldown governance](../../specs/servers/extension-cooldown-contract.md) and [visitor qualification](../../specs/servers/visitor-qualification-contract.md)
- [Bans and appeals](../../specs/servers/ban-appeal-contract.md)
- [Archive and restoration](../../specs/servers/server-archive-contract.md) and [permanent deletion](../../specs/servers/server-deletion-contract.md)
- [Game reduction reporting](../../specs/minecraft-gateway/game-reduction-reporting-contract.md)
