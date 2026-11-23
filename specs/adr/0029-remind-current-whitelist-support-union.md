---
status: accepted
---

# Remind current whitelist support union with global ordinary preference

The user confirmed on2026-10-20 that30/7/1-day advance reminders concern the current effective principal/server support union from ADR-0028. A shorter independent entitlement is not separately reminded while longer or unbounded support exists. This is presentation/notification policy, never an authority source or an alternative to exact-source renewal.

## Considered options

- Per-source reminders were not selected: they warn of apparent access loss while another independent source still supports the server.
- Per-server preferences were not selected: V1 uses one own global ordinary whitelist-reminder switch.
- Replaying every missed threshold was not selected: after downtime/enabling, send only the currently closest crossed stage and never send advance reminders for already expired support.

## Consequences

- Default enabled; disabling affects only ordinary advance reminders across all servers. Security, bans, source-ending and lifecycle notices cannot be muted by it. No extra password or administrator override for one's own preference.
- Absolute30/7/1 days, current finite eligible union and exact application-clock deadlines govern each attempt. Infinite support produces no advance reminder; current restrictions and source eligibility remain independent.
- Exact principal/server/deadline/stage dedup survives restart, mute/re-enable and return to an earlier deadline. New deadlines may produce a new current-stage hint; earlier missed stages are not replayed.
- Receipt, SYSTEM audit, required intent and local inbox delivery are atomic, with final current-support/stage checks and no separately queued stale reminder. Later failure cannot undo an already committed source reduction. Historical delivered hints retain original deadline/stage, never masquerade as current support or game permission.
- [W07-M](../servers/whitelist-reminders-contract.md) implements V33/`w07-m1`,42 definitions, own versioned preferences and workspace controls. Retention/paging/deletion suppression/production capacity and physical game execution remain owning work.
