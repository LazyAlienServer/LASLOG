# Server deletion ledger provisioning and isolated recovery

Runtime extension [W07-P](w07-business-text-retention-contract.md), V36/w07-p1: root replay now precedes eligible shared/security/BUSINESS retention before activation. Older business backups must also lose known expired historical text without losing minimum decisions or unrelated active invitation attribution. The independently latest ledger/whole-instance/current-SSO/security/projection release checks below remain required; green837 local tests/progress or CSV does not prove production recovery acceptance. Provisioning below remains outside business Flyway.

- Applies to [W07-N](w07-server-deletion-contract.md), V34 / `w07-n1` /45 definitions.
- [中文](zh-CN/server-deletion-operations.md)
- These are operator procedures, not automatically executed deployment commands. Local acceptance used isolated PostgreSQL18.4 databases/roles only.

[W07-O](w07-retention-audit-export-contract.md) V35 now runs eligible shared audit/inbox/old-generation terminal-history reconciliation after root replay and before business activation. Current-generation recovery and unfinished work remain protected; completed expired detailed deletion audit is not recreated just to satisfy a permanent reference.822 JVM/SDK/BFF/host and145unit+145browser verify this scoped boundary. Other owning retention, current SSO/security/projection checks and latest-ledger/whole-instance release evidence below still apply; an export or green progress aggregate is not a recovery release.

## Provision once, on the existing PostgreSQL service

Use a distinct database, a non-login schema owner and a least-privileged runtime login. Provision its password through the existing external secret mechanism. The application must not receive the owner/superuser credentials. Database names/role names below describe roles, not workstation defaults.

1. An infrastructure operator creates the ledger database and roles separately from LASLOG's business database. Configure its independent backup/WAL continuity and restore ownership; exclude it from ordinary business restore/reset jobs.
2. Generate one ledger UUID externally and preserve it with independent recovery configuration. Connect to the ledger database as its schema owner, then explicitly run [`tools/deletion-ledger/schema.sql`](../tools/deletion-ledger/schema.sql) with psql variables `ledger_id` and `ledger_role`. It is a one-time initialization script, not a reset command and not a business migration. Never initialize a fresh empty ledger to bypass a recovery failure.
3. The script grants only schema USAGE, table SELECT and EXECUTE on `append_server` to the runtime role. UPDATE/DELETE/direct INSERT/head modification are not granted. Backups need the owner/operator role, not expanded runtime grants.
4. Merge [`config/server-deletion.yml.example`](../back-end/laslog-server/config/server-deletion.yml.example) with the reviewed explicit BFF/onboarding configuration. Supply `LASLOG_SUPPRESSION_LEDGER_ID`, `LASLOG_SUPPRESSION_DB_URL`, `LASLOG_SUPPRESSION_DB_USER`, `LASLOG_SUPPRESSION_DB_PASSWORD`, `LASLOG_SUPPRESSION_TIMEOUT_SECONDS` externally. Timeout is1–30seconds; connection/read/query waits are bounded. The independent pool is limited to one connection and does not replace Spring's business DataSource.
5. Startup refuses the business database as the ledger database, wrong ledger UUID, a ledger behind the local checkpoint, incomplete sequence prefix, or replay failure. V34 onboarding requires this configuration/replay even when no deletion is currently pending. Probe-only mode still has no ledger dependency.

## Normal work and failure

REQUEST starts30 absolute days only after archive. CANCEL/HOLD protect data without extra password; REQUEST/UNHOLD require the initiating login's recent15-minute SSO password. All require current platform authority/reason/confirmation/exact root and request versions. An overdue UNHOLD can allow immediate governed execution. There is no human execute-now endpoint.

The independent scheduler processes1–10 roots per tick. It commits EXECUTING under the platform gate, releases business locks, appends/verifies the independent root, then atomically cleans delivered descendants and records tombstone/required lifecycle intent. Retries keep the same execution/audit identity. Ledger/unknown-owner/cleanup failure leaves ordinary root views suppressed; correct the actual dependency and allow a later bounded tick. Do not delete ledger entries, reopen requests, disable triggers or seed a replacement ledger as a repair. Safe operational warnings contain no token/reason/content; SQL/domain errors remain fail-closed.

## Restore a business backup

1. Keep the recovered app/network isolated. Restore only the business backup into the recovery database; leave the latest independent ledger intact. For whole-instance recovery, restore the latest independently retained ledger first and verify ledger UUID/continuity/freshness from external backup/WAL evidence.
2. Use the compatible V34-or-later application and approved external identity/ledger settings. Startup replays the complete pinned prefix in pages100 (local maximum100000 roots), purging roots even when the old business snapshot predates their actual deletion. Tombstone status wins over an old cancelled request; cancellation history itself is not revived or rewritten into a new request.
3. Verify that deleted server IDs/content/entitlements are absent, tombstones match the independent root and unrelated profiles/servers remain. Attempts to reuse a deleted server ID are rejected. Missing manifest owners or inconsistent roots stop replay/startup rather than exposing partial recovery.
4. Finish the separately required retention reconciliation, current SSO/epoch/key/security-state checks, old-login invalidation and projection rebuilds before ordinary traffic. This slice supplies server-root suppression, not a whole-platform retention/restore release or physical game ACK.
5. Record backup identity, ledger UUID/head and independently verified latestness, operator, isolated results and remaining defects without copying secrets. The local test used an actual pg_dump/restore in a separate database and replayed a later deletion over a snapshot retaining an earlier cancellation; it did not restore a production instance or prove deployed RPO/RTO.

If both business and ledger were rolled back together, their mutual consistency is insufficient to prove latestness. Keep the service isolated until independently retained ledger/WAL evidence is recovered and verified; a green health check cannot substitute for that evidence.

## Gateway execution restore boundary — 2026-10-29

The existing independent deletion ledger covers suppression roots only. It does not prove that gateway credentials/scopes,whitelist/ban facts,execution-version floors,pending commands or accepted physical closures are current after restoring an older business snapshot. W09-H's plugin journal recovers known captured close signals;it is not a complete independent copy of these backend facts.

The user requires no new independent external plugin dependency:Velocity uses only LASLOG HTTP APIs and the local journal. The proposed online gateway-checkpoint extension to a separate backend store remains unselected and unimplemented. This clarification adds no runtime/database provisioning or automatic restore release.

Gateway restore therefore remains within the existing isolated recovery procedure:the operator verifies the selected backup and independently retained WAL/recovery point,checks that relevant later restriction/security changes are present or resolves the known gap before restoring new-entry/transfer traffic. A known older recovery point does not become current because its internal execution tables are mutually consistent. Without independently verified latestness,the recovered gateway path has not passed release verification. Do not infer new plugin connections,automated checkpoint reconciliation,automatic policy reconstruction or physical ACK from this procedure.
