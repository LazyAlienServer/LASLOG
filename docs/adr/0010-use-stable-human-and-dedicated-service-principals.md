---
status: accepted
---

# Use stable human and dedicated service principals

LAS LOG binds every person's business authority to the immutable SSO subject, never to username, QQ ID, email address, or Minecraft UUID. Velocity plugins, scheduled jobs, and backend components use separate non-human service principals with minimum service capabilities, while sensitive governance operations require fresh SSO step-up authentication in addition to current LAS LOG authorization.

## Considered Options

- Binding roles to mutable usernames or linked identities was rejected because renames, relinking, and multiple Minecraft UUIDs would make authority ambiguous or transferable.
- Sharing a platform-administrator account among services was rejected because it would prevent least privilege, individual revocation, and reliable actor audit.
- Relying only on a long-lived authenticated session for irreversible or platform-wide changes was rejected because a stolen or unattended session would retain excessive power.

## Consequences

- SSO identity tokens may carry stable subject, authentication time, and authentication-assurance claims, but LAS LOG still resolves all business authority locally.
- Platform-administrator assignment or revocation, forced owner removal, each approval adding an owner, permanent-deletion initiation, and changes to backup, audit-retention, or deletion-ledger policy require recent authentication and the required MFA assurance.
- Every service principal has independent credentials, capability limits, rotation, revocation, and audit identity; it cannot sign in to the human management interface or impersonate a user.
