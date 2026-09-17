---
status: accepted
---

# Use a constrained recovery administrator

When no usable platform administrator remains, LAS LOG recovers through a local host tool rather than a hidden web account or manual database edit. Operating-system administrator access to the deployment host authorizes starting recovery; the tool creates a short-lived claim, an existing user completes SSO and MFA, the host operator confirms the verified issuer and subject, and LAS LOG grants a constrained recovery-administrator assignment for at most one hour.

## Considered Options

- Directly granting permanent platform-administrator authority from the recovery tool was rejected because selecting the wrong account or compromising the recovery path would leave permanent, unrestricted authority.
- A permanent break-glass web account was rejected because it would be a continuously exposed alternate authentication path.
- Manual database modification was rejected because it would bypass invariants, notification, recovery-mode closure, and reliable audit evidence.
- A separate offline recovery-signing key was rejected for the first version because the small team already treats privileged local host access as the infrastructure trust boundary; the extra key would add custody and loss risk without protecting against a fully compromised host administrator.

## Consequences

- The local tool generates a ten-minute, single-use claim. The intended user authenticates through SSO and MFA; no password, cookie, or token is handed to the operator, and the claim grants nothing until the operator confirms the displayed identity on the host.
- The recovery command is local-only and restricted to operating-system administrators. There is no remote recovery API and no additional recovery private key in the first version.
- Local bootstrap and recovery commands are available only to `root/Administrator` and individually identified members of a dedicated `laslog-recovery` operating-system group. Shared host, SSH, remote-desktop, and cloud-console accounts are prohibited.
- A recovery administrator may inspect administrator state, suspend an inaccessible administrator, create exactly one formal platform administrator, close recovery mode, and inspect this recovery's audit. It cannot exercise ordinary inherited platform authority, access project or server business data, delete content, reveal user data, export normal audit, extend itself, or create another recovery administrator.
- The assignment expires after one hour and ends immediately after a formal platform administrator is successfully established. Recovery actions are written to an independent append-only security audit and later notify all platform administrators.
- The first platform administrator is created by the same host-confirmed SSO and MFA claim pattern, but bootstrap is available only while the installation has never been initialized and has zero platform administrators. A successful bootstrap closes the path permanently; it cannot replace recovery later.
- Bootstrap and recovery evidence must be written to both LAS LOG security audit and the protected operating-system log before authority activates. A separate remote append-only log service may be added later but is not required in the first version.
- SSO failure follows the SSO recovery procedure, and LAS LOG data loss follows database recovery; this mechanism addresses only the absence of a usable LAS LOG platform administrator.
