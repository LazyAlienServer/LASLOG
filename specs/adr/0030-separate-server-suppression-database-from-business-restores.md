---
status: accepted
---

# Separate server suppression database from business restores

On2026-10-20 the user selected a separately credentialed/backed-up ledger database on the existing PostgreSQL instance, avoiding a second PostgreSQL service. Independence concerns backup/restore lifecycle, not a compulsory second database process. The user also confirmed that a hold keeps the original30-day deadline, REQUEST/UNHOLD use recent initiating-login password, and CANCEL/HOLD require no additional password.

## Alternatives and consequences

- A second PostgreSQL instance was not required: it adds operating cost without itself proving independent latest-ledger recovery. An append-only file remains an alternative, not the selected V1 implementation.
- Ledger provisioning is explicit and separate from business Flyway. Its runtime role can only read and call a constrained append function, not overwrite/delete roots or reset the head. Owner credentials never configure the application. Pin the ledger UUID outside business backups.
- Business restore must not overwrite the ledger. Whole-instance restore first recovers and independently verifies the latest ledger/continuity; unavailable or unverified evidence keeps recovery isolated. Two simultaneously rolled-back stores cannot themselves prove latestness. Startup identity/prefix/checkpoint checks are not an external backup-freshness oracle.
- The executor commits local EXECUTING before independent append, holds no business transaction across ledger I/O, then idempotently purges only that verified root. Failure leaves a suppressed retryable root, not a completed deletion or permission to cancel irreversible work.
- V34 onboarding requires configured identity/database validation and root replay before business activation; disabling a deletion setting cannot bypass this gate. Normal probe-only mode needs no ledger. Global retention/current SSO/target-host recovery release remain separately required.
- Only platform administrators govern requests. Absolute30-day waiting cannot be shortened; hold stops execution, not time. After execution claims the request no human cancel/hold/restore revives it. Restore while pending requires explicit prior cancellation. Exact current versions/reason/confirmation/audit remain mandatory without MFA.
- [W07-N](../servers/server-deletion-contract.md) owns the delivered manifest/current local acceptance; future storage/credentials/content/game domains must extend deletion and replay before becoming available.
