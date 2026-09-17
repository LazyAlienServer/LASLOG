# Platform administrators inherit all business authority

Platform administrators automatically possess every LAS LOG business permission across every management scope, in addition to assigning and revoking administrative roles. The small team accepts the larger compromise impact of this role in exchange for simpler operations and the ability to resolve cross-scope incidents without first creating additional assignments.

## Considered Options

- Separating platform administration from scoped business authority was rejected because it would require additional assignments before platform administrators could handle routine cross-scope support and incidents.

## Consequences

- Granting or using the platform-administrator role is a highest-risk action and requires strong confirmation, reauthentication, and complete audit history.
- A compromised platform-administrator account affects every server, project, and global operation.
- Scoped assignments remain the normal authority source for all non-platform administrators.
- LAS LOG maintains at least one platform administrator, and ordinary administration cannot remove the last active platform administrator. Multiple administrators, when present, use independent accounts and independent MFA; shared administrator credentials remain prohibited.
- Any current platform administrator may independently grant or revoke another platform administrator after MFA step-up authentication and supplying a reason. The change takes effect immediately, notifies every platform administrator, and retains permanent minimal audit evidence; the final platform administrator remains protected from ordinary removal.
- SSO account deletion is not an ordinary LAS LOG administrator removal and cannot be vetoed by the platform-administrator assignment. If it eliminates the final usable platform administrator, the host-authorized recovery process restores administration without transferring authority automatically.
