# Govern platform access

[简体中文](../zh-CN/administration/platform-governance.md)

Use these pages as a current platform administrator signed in through SSO and admitted to LAS LOG. Know the exact LAS LOG principal and resource IDs before acting; a display name is not a safe selector. The member governance form is not a directory of SSO users. When a form asks for recent password verification, complete it at SSO with the same initiating login, return, recheck the target and explicitly submit. Verification alone changes nothing.

## Pick the right page

| Page | What to do | How to confirm the result |
| --- | --- | --- |
| **Invitations** (`/admin/invitations`) | Choose the basic, member or scoped visitor invitation form. Check the recipient's intended access, expiry and exact resource grants before issuing. Handle the first-response secret privately; it is not recoverable from history. | Read the invitation state. Issuance is not acceptance or proof that access has been granted. If the response containing the secret is lost, inspect the issued record and use the appropriate replacement process; do not expect a retry to reveal it. |
| **Member access governance** (`/admin/members`) | Enter the known LAS LOG principal reference, inspect impact, then explicitly suspend or restore platform access, or remove membership, as appropriate. Check the reason and confirmation against the inspected target. | Reload the checked principal facts. Restoring access is not reinstating removed membership. Inspect independent visitor assignments separately. If game execution is shown, assess it separately from the committed business change. |
| **Visitor access** (`/admin/visitor-access`) | Load the exact resource and principal; inspect the grant sources before adding or revoking the intended assignment. | Read back the specific source and check for other still-active sources. Removing a member relationship or one grant does not by itself clear independent grants. A project/poll grant does not add a collaboration page to the app. |
| **Platform administrators** (`/admin/administrators`) | Read the current administrators and inspect eligibility of the exact target before appointment or removal. Review impact, reason and confirmation. | Refresh the administrator list. The last usable administrator is protected; a refusal is not a reason to work around that check. |
| **Audit and retention** (`/admin/audit`) | Inspect retention status and request an ordinary audit CSV for the intended scope, with recent password verification. Treat the download as restricted data. | Check the scope and returned export. This is not an unrestricted export of private content or a backup; retention status is not evidence that a specific record was erased. |
| **Execution and operations** (`/admin/operations`) | Use the exact principal or gateway reference for game execution inspection. Check the separate SSO reconciliation and notification-delivery panels for failures in those systems. | Keep business commit, notification delivery and game execution results separate. Pending or unknown is not a physical disconnect. See the [operations runbook](../operations/runbook.md). |

## Understand permission diagnostics

The administrator panel under **Execution and operations** and the self panel under **My access** (`/me/access`) expose permission diagnostics, not permission editors. The current frontend only accepts catalog `w09-a1` with its fixed capability list and metadata. The current backend returns `t03-scoped-source-a1`; the UI rejects that response and does not proceed to the explanation form. The explanation decoder also validates version, capability, path, decision and dependency shape. An HTTP success that the UI rejects is a frontend/backend contract mismatch, not a denial or proof the resource API is unavailable. Do not bypass the decoder or ask for wider roles; report the mismatched versions to the operator.

On a compatible deployment the catalog describes paths; an explanation is for one capability, principal and scope. `CANDIDATE` means a possible authority path, not approval to execute. `DENIED` and `UNAVAILABLE` are different from a response that could not be decoded. The owning action rechecks current authority and business conditions, including applicable password, confirmation and version requirements.

## If a change is refused or uncertain

Check current login, role, exact target and scope. On a conflict, reload impact and explicitly confirm against the new state. After a lost response, look up the operation where available or read the owning record before submitting again. Use [Server management](../servers/manage-servers.md) for server roles, application intake and whitelist policy, and [Gateway registration](../gateway/register-and-bind.md) for machine credentials and endpoint bindings.

## Related specifications

- [Platform access governance](../../specs/platform/access-governance-contract.md) and [administrator governance](../../specs/platform/administrator-governance-contract.md)
- [Entry invitations](../../specs/platform/entry-invitation-contract.md), [scoped invitations](../../specs/platform/scoped-invitation-contract.md) and [visitor assignments](../../specs/platform/visitor-assignment-contract.md)
- [Authorization catalog](../../specs/platform/authorization-catalog-contract.md) and [audit export and retention](../../specs/platform/retention-audit-export-contract.md)
