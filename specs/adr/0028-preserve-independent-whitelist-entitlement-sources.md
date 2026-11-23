---
status: accepted
---

# Preserve independent whitelist entitlement sources

On 2026-10-20 the user selected multiple independent entitlement sources for one LAS LOG principal and managed server, with derived current-support aggregation. A longer grant does not overwrite, shorten, convert or terminate another source. The union of current eligible sources supplies whitelist support; business restrictions and final game admission remain separate.

## Considered options

- Replacing a short source with a long source was not selected: it couples otherwise independent provenance and makes removal of the long source destroy fallback support that should still exist.
- Skipping a new source solely because another record exists was not selected: independently granted member/invitation and visitor paths can have different lifetimes and dependencies.
- A precomputed permanent ALLOW was rejected: source expiry, visitor support, membership, bans, archive, SSO and platform restrictions must still be current when used.

## Consequences

- [ADR-0029](0029-remind-current-whitelist-support-union.md)/[W07-M](../servers/whitelist-reminders-contract.md) use this current union for30/7/1-day reminders, not each short source; global ordinary mute never changes sources or security/lifecycle notifications. Exact-source renewal remains independent of aggregate reminder timing.

- Every source keeps its identity, immutable grant/application attribution, MEMBER/VISITOR eligibility, independently governed lifetime and terminal history. Promotion alone converts nothing; demotion ends MEMBER sources and final visitor-support loss ends dependent VISITOR sources.
- Removing or surrendering one source affects that source and its attached renewal only. Another still-supported source may continue, including fallback to a shorter source. UI must distinguish a source-ending action from principal-wide exclusion; a server ban remains principal-wide.
- Authorized direct grant can explicitly add a source. The pending-application anti-bypass gate, exact versions/reasons/confirmation/idempotency/current eligibility/ban and operation-specific password requirements remain. Initial self-application is still blocked while any effective support exists; the one-pending-per-principal/server rule is unchanged.
- Renewal targets an exact source ID/revision. Before expiry approval extends that source; after natural expiry approval creates a new source without changing other independent sources.
- Derived projection factors are rebuildable data maintained atomically by owning persistence changes. Current reads check source state/version, membership/qualification and deadlines. Aggregate union expiry and earliest recheck are time-sensitive facts, not strong-ETag detail bodies or reusable permission tokens. Projection failure/required zero-row writes roll the owning transaction back.
- [W07-K](../servers/multiple-entitlements-contract.md) implements V31/`w07-k1` locally and replaces the former single-ACTIVE-per-principal/server persistence constraint. Historical E–J acceptance counts and single-source descriptions remain slice-time evidence. No legacy business data is imported.
- Member-invitation attached entitlements will use independent sources; their already-confirmed recent initiating-login password signing requirement remains. This decision does not implement that invitation workflow, physical game execution, content admission or full W07/M2.
