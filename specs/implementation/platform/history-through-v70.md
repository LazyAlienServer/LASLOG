# Stage implementation and verification — platform

[简体中文](../../zh-CN/implementation/platform/history-through-v70.md) · [Implementation records](../README.md)

These stage-specific findings are not current policy. Provenance is the tracked pre-restructure documentation in V71 baseline `17f0e19` (original `docs/` paths and their `zh-CN/` counterparts). This record does not redistribute logs, private fixtures, configuration or build artifacts.

## V2–V19: session custody, invitations, governance, notification, reconciliation and authorization

2026-10-09–14: Early isolated Java/real PostgreSQL and browser tests exercised same-login password evidence, transactional invitation/admission, visitor boundaries, notifications and SSO reconciliation. The historical catalog run recorded 470 JVM and 55 unit + 54 browser tests. A Docker-unavailable run skipped 43 database checks and did not count. These were stage-local suites and not the V71 wire version, live account or deployment acceptance.

[Current owning contract](../../platform/authorization-catalog-contract.md)

## V35–V36: shared and business text retention

2026-10-21: The V35 stage recorded 822 JVM tests; recovery against an old business snapshot exercised expired inbox/audit/history and repeated reconciliation. V36 extended cleanup to eligible ended business text while preserving decisions. The snapshot did not prove whole-platform retention, independent latestness, or production recovery.

[Current owning contract](../../platform/retention-audit-export-contract.md)

## Historical W06/W07 catalog snapshots (2026-10-14 to 17)

These revisions and counts are stage snapshots, not the V71 wire contract.

| Revision | Definitions | Scope added at that stage |
| --- | ---: | --- |
| `w06-c1` | 19 | Initial self, platform and visitor metadata plus pending membership; no general resource owner path. |
| `w07-a1` | 24 | Server creation, fixed server scope and platform inheritance. |
| `w07-b1` | 25 | Own rules acknowledgement on SERVER_PARTICIPANT; not someone else’s consent or game grant. |
| `w07-c1` | 29 | Application intake, member submission, own history and withdrawal. |
| `w07-d1` | 30 | Exact application review and independent approval entitlement; self-review requires a reason. |
| `w07-f1` | 35 | Scoped entitlement extension and platform cooldown end with step-up and exact source. |
| `w07-g1` | 36 | Own renewal using original entitlement, rules and deadline; no admission while pending. |
| `w07-h1` | 39 | Scoped ban/appeal review and own appeal; no self-target moderation or physical grant. |
