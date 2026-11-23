---
status: accepted
---

# Use fixed shared retention and bounded ordinary audit export

On2026-10-21 the user selected90 days after notification delivery for read/unread alike and90 days after login/refresh termination/completion when safety dependencies permit cleanup. After clarification, the user proposed export rather than manually extending selected audit retention. [W07-O](../platform/retention-audit-export-contract.md) implements V35/`w07-o1`; manual preservation remains deferred, not replaced by an unrestricted export.

## Consequences

- Existing90-day/two-calendar-year audit deadlines remain policy. Pending delivery/security, current-generation in-memory recovery and permanent minimal evidence stay protected; read acknowledgements do not renew retention, unknown legacy delivery starts conservatively rather than being fabricated.
- Shared audit/reason/inbox and security history use bounded independent transactions with platform-gate versus process-marker ordering. Cleanup is system-only, no human early-delete endpoint/global trigger-disable flag. Other business sources keep their owning provenance/retention contract.
- Current platform administration/initiating-login recent password/reason/confirmation authorize `platform.audit.export`, never identity-token claims. Retained ordinary metadata only,31days/1000rows/4MiB, over-limit refusal not truncation, immutable two-year generation evidence.
- Explicit CSV snapshot uses safe quoting/formula handling and omits credentials/free reasons/protected bodies. It does not extend server retention, prove browser receipt or become a hidden app archive. Expired records cannot later be exported; downloaded files are separate operator copies.
- Startup follows independent root replay with shared/security reconciliation before business activation; API logical expiry precedes worker deletion. Replay must not recreate expired detailed deletion audit without pending local work; permanent ledger/tombstones remain.
- Full paging/restricted investigation/manual preservation/other owner retention/production recovery remain separate; no MFA or deferred historical RT compensation gate is introduced.
