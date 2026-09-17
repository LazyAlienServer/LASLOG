# Operations and Data Lifecycle

## Authorization Change Effect

- Authorization reductions take effect before a successful mutation response is returned.
- Revocation, expiration, demotion, suspension, ban, archive, and visitor-admission removal invalidate affected current authorization state.
- Cached authority may be used only while demonstrably current. Once validity expires and the authoritative state cannot be resolved, protected operations fail closed.
- Existing Minecraft connections follow their explicit availability rule and are not disconnected solely because an authorization dependency becomes temporarily unavailable.

## Audit

- Audit evidence is append-only to human administrators and cannot be edited or manually deleted before policy expiry.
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

## Deletion Suppression

- A permanently deleted project, managed server, principal-owned personal-work set, or independently deleted published work is represented as a deletion root where its domain requires one.
- The independent deletion-suppression ledger records the root type, non-reusable identifier, deletion time, deletion-scope version, and audit reference rather than every deleted row.
- The ledger is not an ordinary application backup. Recovery reapplies it to prevent deleted roots and descendants from becoming visible after historical data is restored.
- Automatic retention reconciliation also removes content whose retention period expired after the restored backup was created.

## Backup and Restore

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

- Loss of every usable Platform Administrator is repaired through the constrained host-authorized Recovery Administrator flow, not a hidden web account or manual database edit.
- A recovery claim is single-use and valid for ten minutes. After SSO and MFA plus host confirmation, the Recovery Administrator assignment lasts at most one hour and ends immediately after one formal Platform Administrator is established.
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

- A notification failure never rolls back a valid business action or access reduction.
- In-app notification delivery is retried, and persistent failure is surfaced to Platform Administration.
- V1 does not send high-risk email notifications because SSO exposes no supported verified-email notification contract. The unavailable channel is recorded explicitly rather than queued for unexpected later delivery.
- Operational alerts, metrics, and concrete retry schedules remain deployment contracts rather than business permissions.

## Still Open

- Backup topology, backup frequency, recovery-point objective, recovery-time objective, encryption, and storage-retention implementation.
- Monitoring metrics, alert thresholds, on-call ownership, runbooks, and deployment topology.
- Concrete release pipeline, database migration tooling, and rollback automation.

