# ADR-0023: Use Password Reauthentication without MFA in V1

2026-10-12 implementation: [W04-B](../w04-password-evidence-contract.md) locally verifies originating-login/strict signed900s, no ordinary login-refresh shortcut or business grant. True SSO/TLS/host bootstrap/recovery remain owning gates, no MFA added.

- Date: 2026-10-02
- Status: Accepted product decision; relying-party reauthentication integration pending
- Amends: ADR-0003, ADR-0010 and ADR-0014 where they previously required MFA

## Decision

W07-H operation policy (user-confirmed2026-10-17):creating a server ban requires current scope/reason/confirmation/version/audit but no additional recent-password step. Manual lift and ACCEPT appeal both require the current initiating browser/login's15-minute SSO password evidence; rejection and own appeal submission/withdrawal do not. No factor or MFA gate is introduced; password freshness never bypasses self-conflict or current authority. [Local contract](../w07-ban-appeal-contract.md).

The user explicitly decided that LASLOG V1 does not require MFA. Neither ordinary login nor platform administration, bootstrap, recovery, identity unlinking or security investigations requires a second factor or an elevated MFA assurance claim. Adding SSO MFA is not a V1 dependency or release gate.

Retain existing step-up gates as **recent SSO password authentication**. SSO owns password collection and verification; LASLOG verifies the resulting evidence for the same immutable issuer/subject and current session. Existing business permission checks, explicit confirmations, reasons, notifications, audit, host confirmation, single-use recovery claims and last-administrator invariants remain unchanged. This decision does not require reauthentication for every ordinary request or every Minecraft connection; the existing per-connection owner confirmation is a separate flow.

## Integration boundary

Current SSO password-only `amr=[pwd]` / `acr=urn:las:loa:1` is compatible with the chosen factor policy, but those claims alone prove neither recent password entry nor successful reauthentication. Token issue time, token refresh, BFF session age and a confirmation dialog must not be used as substitutes.

The user confirmed that recent password authentication may be reused across high-risk operations within a **15-minute window**, with no sharing between independent browser or login sessions of the same principal. A password authentication in session A cannot satisfy an operation initiated by session B. Evidence must be verified for the current session, not looked up by subject alone. Token issue/refresh time does not restart the window.

D1 must specify and verify the evidence flow, exact expiry and invalidation rules. SSO-side PostgreSQL tests now verify OIDC `prompt=login`/`max_age`, browser/request-bound password challenges and signed ID Token `auth_time` snapshots preserved at refresh. This prerequisite does not validate LASLOG's local-session isolation or freshness boundaries; the relying-party implementation remains pending. See D1 §7 for verified behavior and the proposed callback/expiry contract.

Unknown/expired evidence blocks only the operation requiring reauthentication. Reauthentication must not automatically replay the pending high-risk command. Users explicitly resubmit after successful authentication; current business authority is checked again. Passwords and reusable credentials are not handed to LASLOG, a host operator or a gateway.

## Consequences

Earlier MFA requirements are replaced, not deferred. Independent administrator accounts remain required; there is no shared default administrator, alternate password database or role grant based only on authentication. Bootstrap and recovery still use the restricted host-confirmed flow. Signed identity/freshness evidence and its implementation tests remain D1 work; no authentication code is enabled by this documentation change.
