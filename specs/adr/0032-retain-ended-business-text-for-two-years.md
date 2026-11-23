---
status: accepted
---

# Retain ended business text for two years without deleting decisions

On2026-10-21 the user selected two calendar years after the business is fully ended and related pending work resolved for application/renewal statements, human review notes, entitlement reasons, shared invitation attribution and ban/appeal text. [W07-P](../platform/business-text-retention-contract.md) implements V36/`w07-p1`,46 definitions; it adds no human deletion authority.

## Consequences

- Exact-source ACTIVE/pending dependencies protect their own evidence, independent sources do not protect each other's ended text. Shared invitation reasons consider every attached server. Existing explicitly timed operation histories keep their two-year deadlines.
- System-only, bounded text/flag updates preserve decisions, actors, times, immutable source/rule references, numeric revisions, cooldown/ban facts and permanent root/tombstone evidence. Flags cannot be inserted or reversed. Original owning guards and root deletion coexist, with no general audit-editor or caller-controlled bypass.
- Current-clock projections precede workers and explicitly distinguish expired text from absent optional input and fixed SYSTEM codes. Fixed field-mask strong ETags and applicable If-Match checks reflect the current representation, not extra authorization revisions. Final SQL/time checks prevent publication of stale private text.
- Expired24h fingerprints are erased while key/outcome/expiry tombstones remain; expiry-first replay refusal prevents new grants from old keys. Ordinary metadata CSV does not retain a hidden text archive.
- Business cleanup joins startup after independent root replay and uses its own platform-gated transaction, separate from marker-first security cleanup. Restored eligible text is reconciled before activation; this is not production whole-instance restore acceptance.
- Local837 JVM/SDK/BFF/host plus153unit/148browser verification does not close content, investigation/paging, live game/SSO/host or complete W07/M2 delivery.
