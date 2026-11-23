---
status: accepted
---

# Verify backups through recovery exercises

LAS LOG treats recoverability as an operational property that must be demonstrated, not inferred from successful backup jobs. The V1 recovery point objective (RPO) for ordinary business data is at most one hour, measured against a consistent recovery point across the business database and private attachments. The recovery time objective (RTO) remains at most four hours, measured until the service can safely accept traffic. Backup retention remains 14 daily copies, eight weekly copies, 12 monthly copies, and at least 30 days of PostgreSQL WAL coverage.

The business RPO does not allow confirmed permanent deletions to be lost. Independently verify the latest deletion-suppression ledger, then replay it before reopening traffic. If its latestness cannot be established, keep the recovered service isolated.

## Considered Options

- Checking only that backup jobs produced files was rejected because it cannot prove that WAL, encryption keys, database versions, cross-store consistency, and application startup all work together.
- Editing historical backups whenever production data is deleted was rejected because it weakens backup immutability; expired backups are destroyed as complete units, while the independent deletion-suppression ledger prevents permanently deleted roots from being revived during recovery.

## Consequences

- Backup integrity, WAL continuity, and recovery-key availability are checked automatically every month.
- A complete isolated recovery exercise is performed every quarter and after material database or backup-system changes.
- An exercise restores PostgreSQL and MongoDB, reapplies the deletion-suppression ledger, rebuilds Redis, starts an application version compatible with the restored schema, validates critical business behavior, and measures the achieved recovery point and recovery time.
- Recovery exercises cannot contact production email, Minecraft servers, webhooks, or users, and their temporary data and credentials are destroyed afterward.
