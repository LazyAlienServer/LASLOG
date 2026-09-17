# Coordinate incompatible component upgrades

LAS LOG will coordinate upgrades of components affected by an incompatible contract change instead of maintaining long-lived mixed-version compatibility. During such a release, partial maintenance keeps existing game sessions running while new logins, bindings, whitelist changes, and other contract-sensitive operations pause until the supported component combination is deployed and verified.

## Considered Options

- Long-lived mixed-version compatibility was rejected because dual contracts, deprecation windows, and expanded test matrices impose disproportionate cost on the small team.
- Full maintenance was rejected because existing game sessions do not need to be interrupted when only admission and management contracts are changing.

## Consequences

- Every participating component must have an identifiable version and be tested as a supported release combination.
- LAS LOG product releases use semantic versioning, while the release record identifies the exact versions of every participating component and database migration.
- SSO participates only when its shared identity contract changes; ordinary LAS LOG releases do not require an SSO upgrade.
- Incompatible releases require a planned maintenance state and an explicit failure-recovery procedure.
- A failed release rolls back when no irreversible migration or new-version business data prevents it; otherwise partial maintenance remains active while the team repairs forward. Confirmed data corruption requires writes to stop and recovery from a verified backup.
- Permission keys are versioned business contracts. An unknown or retired key grants nothing; an upgrade reports affected roles before deployment, explicitly migrates reviewed successors where safe, and otherwise requires project owners to reconfigure the affected roles.
- Retiring an assigned project role shows its affected members, requires owner confirmation, immediately removes its effective authority, and preserves its non-reusable identifier and final definition in authorization audit evidence.
