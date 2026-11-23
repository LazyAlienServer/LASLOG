# Stage implementation and verification — minecraft-gateway

[简体中文](../../zh-CN/implementation/minecraft-gateway/history-through-v70.md) · [Implementation records](../README.md)

These stage-specific findings are not current policy. Provenance is the tracked pre-restructure documentation in V71 baseline `17f0e19` (original `docs/` paths and their `zh-CN/` counterparts). This record does not redistribute logs, private fixtures, configuration or build artifacts.

## V40–V45: direct admission, durable commands, closure recovery and inventory

2026-10-28–11-03: Isolated backend/provider fixtures exercised exact admission, stale responses, physical closure and closure-journal recovery. The V43 historical crash exercise recorded four modes / 38 named assertions including replay after captured closure and keeping uncaptured facts pending. Fixed provider inputs do not certify stock or modern Velocity, target environment or real accounts.

[Current owning contract](../../minecraft-gateway/native-closure-recovery-contract.md)

## V63–V70: own, platform and scoped END, release, retry and source

2026-11-19–22: Isolated backend HTTP/PostgreSQL suites covered exact ownership and receipts, claim-lane separation, unknown versus physical facts, original retention, key nonreuse and surviving redactions during restore. One earlier fixed experimental P/Limbo/protocol 758 scoped END reached a physically observed exact close; a later cold gameplay run disconnected before that check. Source verification used original DIRECT provenance only, not production forwarding. Neither historical run certifies a supported provider matrix or current configuration.

[Current owning contract](../../minecraft-gateway/scoped-connection-end-contract.md)
