---
status: accepted
---

# Bound SSO lifecycle propagation and terminalize deleted principals

SSO remains authoritative for whether an identity may use first-party services. SSO applies a freeze or lifecycle restriction locally at once, while a running LAS LOG service may take at most one minute to enforce the resulting service-access decision through durable notifications and authoritative status queries; strict synchronous acknowledgement from every business service and an SSO query on every request were rejected as disproportionate coupling and availability costs for the small team.

## Consequences

- SSO state changes use durable, retryable delivery, while LAS LOG records idempotent, version-ordered observations and queries SSO whenever an observation is absent or expired. A recovering service never extends an expired observation, and protected operations fail closed when current state cannot be confirmed.
- Back-channel Logout clears existing relying-party sessions but does not replace the account-state contract. Once LAS LOG observes a denial, it invalidates local sessions and authorization caches and disconnects affected Minecraft sessions; dependency failure alone does not disconnect established Minecraft sessions.
- A pending or held SSO account-deletion request denies protected access and ends current LAS LOG and Minecraft sessions but preserves roles, memberships, ownership, Minecraft identity links, whitelist entitlements, and server bans. Cancelling the request allows those unchanged relationships to apply again after a new login; it never resurrects an old session or an independently revoked LAS LOG relationship.
- LAS LOG owns its non-blocking impact view and notices, listing the principal's current platform, server, and project responsibilities so the person can arrange a voluntary handover before or during the waiting period. SSO provides only a general warning and links to first-party services; it neither aggregates nor interprets their business responsibilities.
- An unavailable business service or incomplete impact notice never blocks SSO deletion. LAS LOG roles and ownership never veto deletion and never trigger automatic authority transfer.
- Permanent SSO account deletion terminalizes the LAS LOG authorization principal. Its active assignments, memberships, and ownership cease to be effective. Personal works owned directly by that principal and their attachments are permanently deleted, while project-owned and other shared business content remains with deleted-user attribution and audit history.
- The deleted-principal tombstone is permanent and contains only SSO issuer, immutable subject, deletion time, and audit reference. Username, email, QQ identifier, avatar, display profile, and other unnecessary personal fields are removed, while user-facing attribution becomes "已删除用户".
- The deleted principal is the deletion root for its personal works, so one deletion-suppression ledger record prevents those works and attachments from being revived by historical recovery. Reversible deactivation and deletion-pending states do not delete them.
- Projects with another owner continue operating. A project that loses its sole owner is archived until platform administration appoints a new owner or follows the separate permanent-project-deletion process.
- A server that loses its only server administrator remains managed by platform administrators until one appoints a replacement. If the final usable platform administrator is lost, LAS LOG uses its host-authorized recovery process rather than blocking SSO deletion or promoting another person automatically.
- Permanent SSO account deletion removes the principal's Minecraft identity links, server whitelist entitlements, and server bans. A later SSO subject is treated as a fresh principal and may rebind the same UUID through the normal challenge without inheriting the deleted account's bans; this deliberately accepts account-deletion ban evasion rather than converting account-scoped bans into durable UUID punishment.
