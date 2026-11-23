---
status: accepted
---

# Deliver game reductions through durable gateway commands

2026-11-20/V67 [platform exact single connection END](../minecraft-gateway/platform-connection-end-contract.md) is approved separately: cross-server current platform-admin inspect, reason and initiating-login15m password on END/replay. It reuses one exact CONNECTION/global END and immutable operation mapping with existing owner/physical ACK; free administrator reason stays private audit only, machine reason fixed. No plugin/wire change or scoped-manager retention-of-VC effect is implied.

V68 implements [scoped conditional exact END](../minecraft-gateway/scoped-connection-end-contract.md): the native owner must prove the same current arrival before and after the one-shot claim. Elsewhere/unknown/superseded results in no action; lost claim confirmation remains uncertain. The independent command/receipt lane never falls back to global END or FENCE. One exact current-arrival fixed experimental provider close was witnessed, not a production/provider matrix.

T03 self-only follow-up (2026-11-19/V63): [explicit own connection END](../minecraft-gateway/own-minecraft-connection-end-contract.md) atomically captures exactly one existing global END_CONNECTION command for the stored own connection/native owner. Operation reads use that immutable mapping, not cumulative source counters; accepted exact closure alone permits PHYSICAL_CLOSED. This changes no machine wire or provider behavior. No recent-password gate is added to this approved self-reduction; manager current-target conditional ending remains separate and unavailable.

W09-J2026-10-30:[configured plugin entry](../minecraft-gateway/configured-plugin-entry-contract.md) makes execution polling and durable close capture mandatory in the configured runtime,with separate network lanes and provider-owned exact channels. This is wiring of the existing decision,no new permission or external plugin dependency. Experimental provider/modern provenance/production gates remain explicit.

W09-I2026-10-30:[scheduled natural expiry](../minecraft-gateway/natural-expiry-contract.md) verifies existing domain workers driving exact-owner physical closure without a new admission. Last-source/overlap/visitor/outage/batch1 cases pass6/89;independent scheduling overrides add no capability or plugin dependency. Local latency observations are not a production SLA and do not bound outage enforcement.

Dependency clarification2026-10-29:the plugin uses LASLOG HTTP and its local journal only. The user does not want an additional independent external plugin dependency. A backend restore-checkpoint service/store was discussed but remains unselected/unimplemented;this ADR does not require the plugin to connect to it. The [isolated recovery boundary](../../docs/operations/recovery.md#verify-a-matched-backup-and-restore) still requires independently verified backup/WAL latestness and does not claim automatic rollback detection.

W09-H2026-10-29:[observed physical-close recovery](../minecraft-gateway/native-closure-recovery-contract.md) adds forced opaque close capture and exact historical replay/read after process death,V43 independent physical evidence. Business END/reason-only rows never prove physical closure. [ADR-0037](0037-preserve-established-gameplay-during-laslog-outages.md) now explicitly preserves established gameplay during LASLOG outages while refusing new entry/transfers;pending execution is not successful enforcement.

W09-G follow-up2026-10-29:[source-wide reporting](../minecraft-gateway/game-reduction-reporting-contract.md) applies this decision to existing source mutations and guarded cumulative object status,retains opaque subject ownership through detail cleanup,and verifies18/184 native active reductions. Gateway revocation does not exempt invalid credentials from current authentication;uncollected work remains pending. No decision change or new human capability.

After W09-E reproduced a timely issued ALLOW arriving after committed reduction,the user accepted gateway-initiated long polling with durable commands,owner-installed fences and physical execution receipts (2026-10-28).

- Persist the affected exact connection/native handle/target and monotonic execution-version floor in the same transaction as the implemented restriction. Never send browser credentials,raw identity or reusable game permits in commands.
- Gateway long polling uses its current service credential and short independently committed reads. Wait outside database transactions,on a bounded independent executor. Delivery is at least once until execution is acknowledged;no inbound proxy HTTP port is required.
- ALLOW carries a numeric execution version in addition to its current-policy fingerprint. On the exact native owner,the gateway installs a target/global floor before late callbacks may claim old permits. An old in-flight or active target below the floor requires ending the exact physical connection;an unrelated healthy target is preserved. A restored grant does not revive old versions.
- A receipt is complete only after fencing and settling old native work,or actual physical close. Backend accepts physical-close receipts only with its independently accepted native close signal/fact. Already accepted CLOSED facts can reconcile lost command ACKs;mere DB/session expiry or missing local context is not physical evidence.
- Retry the same secret-free command receipt idempotently if its reply is lost. Client work/HTTP/queues are bounded;crash without durable local evidence can remain ENFORCEMENT_PENDING rather than inventing ACK. Minimal immutable command/source references and execution tombstones survive detail/root deletion.
- Domain changes and game execution are separately reported. Initial integration exposes pending/applied status for entitlement endings without changing stable detail ETags. This does not claim production-wide physical enforcement for unimplemented resource/provider/restore boundaries.

Implementation contract:[W09-F](../minecraft-gateway/gateway-execution-command-contract.md). ADR-0006 is not relaxed;long-poll delivery alone is not an execution acknowledgement.

Local verification2026-10-29:V41 and bounded main HTTP/poller/owner-floor/physical-close receipt are implemented. Backend672,selected BFF95,plugin91,frontend160unit/16 affected browser and three isolated native tasks pass zero failures/errors/skips. Transfer10/96 blocks E's delayed old ALLOW,verifies active physical termination and lost-ACK replay. Before delivery/execution work remains pending;production provider/restart/latestness/full-source response integration remain separate.
