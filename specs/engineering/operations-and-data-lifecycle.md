# Operations and Data Lifecycle

[W07-P](../platform/business-text-retention-contract.md)/ADR-0032 now supplies V36 BUSINESS retention after root replay: UTC end/exact pending-resolution+two years, shared invitation protection and existing operation-history deadlines. Fixed private transaction/row/field erasure leaves minimum decisions/actors/source references/current authority intact. Independent bounded BUSINESS platform-gate transactions preserve the separate SECURITY marker lane; zero-row/final-clock failures roll back, and old-business restoration is reconciled before activation. Aggregate progress is not a production recovery release.837 JVM/SDK/BFF/host zero skips;153unit+148browser/full/module-POM/static/V36 isolation verified; earlier retention-pending snapshots below are historical for these owners.

## Authorization Change Effect

[W05-G](../platform/visitor-assignment-contract.md) adds individual visitor-scope reductions and exact expiry refusal under shared/exclusive platform gates. Resource owner hooks handle lost support, overlapping assignments and expiry-before-new-grant nonrevival; worker reconciliation has an explicit SYSTEM audit actor, never a fabricated user. Actual resource/game execution remains owning work; unavailable/missing owners cannot silently report cleanup or allow.

[W05-E](../platform/access-governance-contract.md) supplies local suspend/restore/demote with checked preview, last-usable and atomic registered cleanup/audit/notifications. Future registration must match cleanup Beans/postconditions; missing or omitted member cleanup cannot report success. Existing protected auth/business routes check platform gate, logout/CSRF remains usable. Game disconnect/full future-domain cleanup is not supplied here.

- Authorization reductions take effect before a successful mutation response is returned.
- Revocation, expiration, demotion, suspension, ban, archive, and visitor-admission removal invalidate affected current authorization state.
- Cached authority may be used only while demonstrably current. Once validity expires and the authoritative state cannot be resolved, protected operations fail closed.
- Existing Minecraft connections follow their explicit availability rule and are not disconnected solely because an authorization dependency becomes temporarily unavailable.

## Audit

Current [W07-O](../platform/retention-audit-export-contract.md)/[ADR-0031](../adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md), V35 / `w07-o1` /46 definitions, implements shared central audit/administrator-reason/host-audit/export-evidence expiry and dependency-safe notification/session history. User-selected notification delivery+90days/read-unread alike and terminal login/refresh+90days apply with active/pending/current-generation recovery protection. Explicit bounded ordinary CSV export was selected instead of manual audit preservation.822 JVM/SDK/BFF/host zero failures/errors/skips and145unit+145browser pass, including actual old-business restoration reconciliation. Other owning business-body/reason retention, restricted investigation and production recovery remain separate; this does not silently delete authority or all domain history.

- Audit evidence is append-only to human administrators and cannot be edited or manually deleted before policy expiry.
- `platform.audit.export` requires current ordinary platform administration, initiating-login recent password, explicit UTC interval/filter/reason/confirmation; ordinary metadata only,31days/1000rows/4MiB, no silent truncation or credentials/free reasons/protected bodies. Export records immutable two-year generation evidence and does not extend source retention. No early-delete or manual preservation endpoint is delivered.
- Stable events record actor or service principal, target, authoritative scope, time, request source, outcome, and applicable before-and-after state.
- Denied and failed protected actions record stable reason codes without leaking inaccessible resource details.
- Ordinary authorization denials are retained for 90 days. Management and deletion-governance evidence is generally retained for two years where the owning domain specifies it.
- Full network evidence, protected ballots, withdrawn content, and exports follow restricted investigation rules rather than ordinary administrator visibility.

## Archive and Permanent Deletion

- Archive is reversible, read-only preservation. It is not a deletion request and starts no countdown.
- Permanent deletion uses the waiting period defined by the deletion root: seven days for an independently published work and 30 days for a project or managed server.
- Drafts that have never been published may be deleted directly where their owning domain permits it.
- Human administrators may request, cancel, or hold deletion only where explicitly authorized. Execution after the waiting period belongs to a governed internal process.
- Permanent deletion retains only the domain-defined minimal tombstone and required audit evidence; it does not retain deleted business content as a hidden archive.
- Permanent SSO account deletion removes LAS LOG identity links and the account-owned data specified by each domain, but does not delete backend offline-character game saves. The released UUID may be rebound and its retained character data taken over without an administrator-release step; this does not restore the deleted account or transfer its authority. See [Offline Identity Unlink and Rebinding](../minecraft-gateway/identity-and-minecraft-access.md#offline-identity-unlink-and-rebinding).

## Deletion Suppression

[W07-N](../servers/server-deletion-contract.md)/[ADR-0030](../adr/0030-separate-server-suppression-database-from-business-restores.md) (2026-10-21) supplies actual server-root suppression: a separate database on the existing PostgreSQL service, separately credentialed/backed up/restored, immutable minimal roots and bounded identity/prefix/checkpoint-verified startup replay. REQUEST/UNHOLD recent password, CANCEL/HOLD no extra password, hold retains original30-day deadline. Governed claim/independent append/root-local purge/tombstone and actual pg_dump recovery pass798 JVM/SDK/BFF/host zero skips plus141unit+141browser. V34 business onboarding requires replay/configuration; probes do not. General age-based retention and other deletion-root domains remain unimplemented owning work. [Operator/recovery procedure](../../docs/operations/recovery.md) distinguishes business restore from whole-instance/latest-ledger validation; startup is not proof that two jointly rolled-back stores are current.

- A permanently deleted project, managed server, principal-owned personal-work set, or independently deleted published work is represented as a deletion root where its domain requires one.
- The independent deletion-suppression ledger records the root type, non-reusable identifier, deletion time, deletion-scope version, and audit reference rather than every deleted row.
- The ledger is not an ordinary application backup. Recovery reapplies it to prevent deleted roots and descendants from becoming visible after historical data is restored.
- Automatic retention reconciliation also removes content whose retention period expired after the restored backup was created.

## Backup and Restore

Gateway dependency clarification2026-10-29:[W09-H](../minecraft-gateway/native-closure-recovery-contract.md) keeps Velocity integrated through LASLOG HTTP APIs and its own local closure file only;the user does not want another independent external plugin dependency. An online gateway restore-checkpoint store is an unselected proposal,not an implemented release requirement. Existing isolated recovery and independently verified backup/WAL latestness remain necessary before exposing recovered gateway authority. An internally consistent older business backup or the server-deletion ledger alone does not prove later bans/execution state are present. See [gateway restore boundary](../../docs/operations/recovery.md#verify-a-matched-backup-and-restore). This is a documented boundary,not new automatic rollback detection or restore acceptance.

- Backups protect recoverable active business data and the databases, logs, credentials, and configuration necessary to reconstruct the service.
- A backup is not authoritative over later deletion, expiry, or account-lifecycle decisions.
- Restore occurs into an isolated recovery environment. The operator validates storage and database consistency before the service can accept ordinary traffic.
- Deletion suppression, retention reconciliation, current SSO state reconciliation, and required projection rebuilds complete before recovered data is exposed.
- Restoration failures never justify disabling deletion suppression or making stale authorization state authoritative.

## Recovery Exercises

- Recovery exercises verify that backups are usable, complete, and operationally understood rather than merely present.
- An exercise restores representative data into an isolated environment, verifies database and attachment consistency, reapplies deletion suppression and retention, rebuilds derived projections, and records recovery time and defects.
- Exercises must include at least one permanently deleted root to prove that historical recovery cannot revive it.
- Exercise evidence records the backup used, operator, environment, steps, validation results, duration, defects, and remediation owner without copying unnecessary production secrets into the report.

## Administrative Recovery

The local [W05-B contract](../platform/host-recovery-contract.md) supplies V11 claims/operations/security audit, runtime-selected Windows/Linux non-web host adapters and browser confirmation. Linux native append-only/identity/write-readback/concurrency is tested in disposable containers; Windows protected Event Log, target-host storage/retention and SSO/client/TLS remain pending. Committed administrator outbox intents are not delivered notifications; retention purge and ordinary audit views remain follow-ups.

- Loss of every usable Platform Administrator is repaired through the constrained host-authorized Recovery Administrator flow, not a hidden web account or manual database edit.
- A recovery claim is single-use and valid for ten minutes. After recent SSO password authentication and host confirmation, the Recovery Administrator assignment lasts at most one hour and ends immediately after one formal Platform Administrator is established. V1 requires no MFA; other recovery constraints are unchanged by ADR-0023.
- Recovery can inspect administrator state, suspend an inaccessible administrator, create one formal administrator, close recovery mode, and inspect that recovery's audit only.
- It cannot access ordinary user, server, project, content, deletion, or audit-export authority.
- SSO failure and database loss have their own recovery procedures; LAS LOG administrative recovery addresses only the absence of a usable LAS LOG Platform Administrator.

## Coordinated Releases

- Components follow SemVer-compatible coordinated releases for incompatible API, event, permission-key, and persistence changes.
- Compatible components may be upgraded independently. An incompatible transition enters Partial Maintenance for only the affected capability while unaffected features remain available.
- Before an irreversible migration, rollback may restore the previous compatible release. After an irreversible migration, the system remains in maintenance and repairs forward rather than pretending rollback is safe.
- Permission keys removed from a release become retired and grant nothing unless an explicit reviewed migration maps them to a successor.
- Each release must document supported component versions, migration order, rollback boundary, health checks, and recovery action.

## Notifications and Operational Failure

W07-O delivery transactions now set a separate retention anchor. Existing inboxes without historical delivery evidence start conservatively at first governed observation; pending deliveries are preserved. List/read enforce90-day expiry before worker deletion and read does not renew it. Delivered outbox receipts may expire after identical anchored inbox custody without dropping that inbox; admin `delivered` is retained logically live inbox count, not lifetime delivery. Shared platform-gate cleanup and security process-marker cleanup use independent bounded transactions and a separate finite scheduler. Original W02 pending/material/receipt policy remains independent. Startup orders root replay before eligible shared/security expiry, while protected dependencies and other owner/production checks remain explicit.

[W07-M](../servers/whitelist-reminders-contract.md)/ADR-0029 delivers current whitelist support-union reminders and own global ordinary preferences. Required receipt/SYSTEM90d audit/intent/inbox delivery share an independent transaction, with final temporal checks; no stale separately queued advance hint or rollback of prior source reductions. Only actual-entitlement scopes enter the bounded monotonic round-robin scan; preference never filters security/lifecycle/source-ending events. Delivered original deadline/stage stays historical.778 JVM/SDK/BFF/host zero skips plus137unit+136browser pass. Paging, retention execution, independent deletion suppression/recovery and production alert/capacity remain open; W05-D's earlier preference/reminder-pending statement below is historical.

[W05-D](../platform/notification-contract.md) now delivers existing W05 platform outbox intents into a deduplicated local inbox transactionally, with owner-only recent100 list/explicit read and ordinary-admin aggregate backlog. A separate finite scheduler retries failed PENDING batches. DELIVERED means durable inbox availability, not viewed/read. Safe type hints contain no audit reason/other identity. Domain-rich content/preference/reminder/paging/retention/production alert/capacity follow-ups remain open.

- A notification failure never rolls back a valid business action or access reduction.
- In-app notification delivery is retried, and persistent failure is surfaced to Platform Administration.
- V1 does not send high-risk email notifications because SSO exposes no supported verified-email notification contract. The unavailable channel is recorded explicitly rather than queued for unexpected later delivery.
- Operational alerts, metrics, and concrete retry schedules remain deployment contracts rather than business permissions.

## Still Open

- Backup topology, frequency, encryption, storage-retention implementation, and target-environment verification of the recovery objectives in [ADR-0005](../adr/0005-verify-backups-through-recovery-exercises.md).
- Monitoring metrics, alert thresholds, on-call ownership, runbooks, and deployment topology.
- Concrete release pipeline, database migration tooling, and rollback automation.
