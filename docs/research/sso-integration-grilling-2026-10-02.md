# SSO Integration Grilling — 2026-10-02

Status: interview record; incomplete integration contract. This record captures explicit answers and open questions, not implemented endpoints or approval to fix SSO code.

中文对应：[SSO 接入设计访谈](../zh-CN/research/sso-integration-grilling-2026-10-02.md).

## Confirmed interview constraints

- Focus the current interview on SSO integration.
- SSO does not add MFA at present. Do not make adding MFA a prerequisite for this design session.
- Recent password authentication may be reused across high-risk operations within a 15-minute window, explicitly confirmed by the user. Protocol binding, invalidation and the exact enforcement contract remain open; accepting the duration does not approve those details automatically.
- The 15-minute recent-authentication window is not shared by different browser or login sessions belonging to the same principal. A password authentication in session A cannot satisfy a high-risk operation initiated by session B.
- ADR-0023 replaces earlier LASLOG MFA requirements with recent SSO password authentication. The confirmed duration and independent-session isolation are synchronized to that ADR, D1, identity rules and the permission matrix. Bootstrap/recovery-specific evidence transport, protocol binding and invalidation still require explicit closure.
- SSO administrator promotion requires the user to cancel an effective `PENDING`/`HELD` deletion request first; SSO ADR-0002 records this decision and S4 remains pending implementation.
- Existing QQ groups provide the contact channel for administrator-assisted account recovery. The administrator contacts and checks the person using existing community relationships and records the outcome under SSO's recovery procedure. This does not introduce QQ authentication or account linking.
- Independent `SERVICE_ACCESS_CHANGED` lifecycle events are deferred. Initial LASLOG integration uses the authenticated service-access query, monotonic versions, expiry/restart compensation and an explicitly verified active-session refresh policy; Back-channel Logout remains session revocation only.
- The user accepted new top-level SSO login after an initial LASLOG business restart. Old local browser login/Token associations, reauthentication transactions and step-up evidence become invalid under ADR-0024; SSO JDBC sessions and reliable security work are separate.
- The consolidated [SSO status/plan](sso-status-and-plan-2026-10-02.md) incorporates the returned password-reauthentication delivery and preserves all original open defect IDs.

## Existing issue baseline

Read together with [SSO status, issues and plan](../../../LASSSO/docs/implementation/status-issues-and-plan-2026-10-02.md), [OIDC/BFF contract](../../../LASSSO/docs/architecture/oidc-and-bff-contract.md) and [service-access ADR](../../../LASSSO/docs/adr/0001-sso-owns-service-access-eligibility.md).

- The issue report records 14 code issues and a separate dependency advisory. Its five P1 items are A1, A2, S1, S2 and B1; the report says they were not fixed at publication. Reading the report does not establish their latest repair status.
- B1 concerns Token ownership shared between independent browser sessions. Recent-auth evidence must not inherit freshness from another session. Token renewal/issue time is not evidence of password re-entry.
- B2–B4 concern logout registration, delivery acknowledgements and Logout Token validation. Their existing issue IDs remain authoritative; this interview does not authorize their implementation.
- Service-access query and monotonic versions exist. Independent lifecycle event delivery is a later phase, not an implemented capability of the query or back-channel logout.
- At the latest source check, the SSO worktree also contains OIDC `prompt=login`/`max_age` handling and authorization-bound password timestamps for ID Token `auth_time`. This is newer source evidence than the initial inspection, not a claim of LASLOG integration or acceptance. Evidence consumption in a business BFF remains integration work.

## Open questions, in interview order

1. Exact expiry and invalidation of the confirmed 15-minute password-authentication window.
2. Evidence binding to principal, SSO session, relying party and local business session; behavior on account switching, logout and credential changes.
3. Reauthentication redirect/callback and return target; explicitly resuming confirmation rather than automatically replaying a high-risk mutation.
4. Service-access query freshness, query-only initial integration, outage/restart reconciliation and later lifecycle events.
5. Session-scoped versus principal-wide revocation and persistent receiver state.

Confirmed policy changes must be synchronized to English/Chinese requirements, affected ADRs and the permission matrix before marking the integration contract complete.
