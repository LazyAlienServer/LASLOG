---
status: accepted
---

# Use a constrained recovery administrator

When no usable platform administrator remains, LAS LOG recovers through a local host tool rather than a hidden web account or manual database edit. Privileged host access starts recovery; a short-lived claim is completed through recent SSO password authentication, the host operator confirms the verified issuer/subject, and LAS LOG grants a constrained recovery assignment for at most one hour. ADR-0023 removes the V1 second-factor requirement.

## Considered Options

- Directly granting permanent platform-administrator authority from the recovery tool was rejected because selecting the wrong account or compromising the recovery path would leave permanent, unrestricted authority.
- A permanent break-glass web account was rejected because it would be a continuously exposed alternate authentication path.
- Manual database modification was rejected because it would bypass invariants, notification, recovery-mode closure, and reliable audit evidence.
- A separate offline recovery-signing key was rejected for the first version because the small team already treats privileged local host access as the infrastructure trust boundary; the extra key would add custody and loss risk without protecting against a fully compromised host administrator.

## Consequences

- The local tool generates a ten-minute, single-use claim. The intended user completes recent SSO password authentication; no password, cookie or token is handed to the operator. The claim grants nothing until the operator confirms the displayed identity on the host.
- The recovery command is local-only and restricted to operating-system administrators. There is no remote recovery API and no additional recovery private key in the first version.
- Local bootstrap and recovery commands are available only to `root/Administrator` and individually identified members of a dedicated `laslog-recovery` operating-system group. Shared host, SSH, remote-desktop, and cloud-console accounts are prohibited.
- A recovery administrator may inspect administrator state, suspend an inaccessible administrator, create exactly one formal platform administrator, close recovery mode, and inspect this recovery's audit. It cannot exercise ordinary inherited platform authority, access project or server business data, delete content, reveal user data, export normal audit, extend itself, or create another recovery administrator.
- The assignment expires after one hour and ends immediately after a formal platform administrator is successfully established. Recovery actions are written to an independent append-only security audit and later notify all platform administrators.
- The first platform administrator uses the same host-confirmed claim with recent SSO password authentication. Bootstrap exists only before any successful initialization and with zero platform administrators; success closes it permanently, and it cannot replace later recovery.
- Bootstrap and recovery evidence must be written to both LAS LOG security audit and the protected operating-system log before authority activates. A separate remote append-only log service may be added later but is not required in the first version.
- SSO failure follows the SSO recovery procedure, and LAS LOG data loss follows database recovery; this mechanism addresses only the absence of a usable LAS LOG platform administrator.

## Local implementation evidence — 2026-10-12

[W05-B](../platform/host-recovery-contract.md) adds V11 original-browser/login/generation claims, explicit activation, per-operation host evidence, one self establishment and independent append-only LASLOG security audit. One non-web artifact selects Windows/Linux at runtime and never migrates/restarts custody. Windows uses pre-provisioned protected Event Log with restricted DACL/retain/archive/write-readback; Linux uses actual UID/groups/kernel loginuid and a root-provisioned kernel append-only file with protected directories/mode/no extra ACL/force+readback. Linux native positive/negative/concurrency tests run in isolation; Windows native drill, target-host retention and real SSO remain pending. Shared-account prohibition is operational, not proved by recorded identity. Ordinary last-admin governance/notification delivery/retention administration remain separate; accepted capabilities are unchanged.
