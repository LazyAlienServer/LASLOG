# Archive managed servers before permanent deletion

A managed server must be archived before a platform administrator may request its permanent deletion. Permanent deletion waits 30 days, removes server-owned and server-scoped business data and credentials, preserves independently governed users, projects, and global Minecraft identity links, and retains only a minimal server tombstone and required audit evidence. This protects against accidental loss while keeping server identity and deletion boundaries unambiguous.

## Considered Options

- Immediate permanent deletion was rejected because a mistaken or compromised platform-administrator action could destroy whitelist, moderation, configuration, and relationship data without time to intervene.
- Treating archive as an automatic deletion countdown was rejected because reversible operational retirement and irreversible erasure express different intent.

## Consequences

- W07-N / [ADR-0030](0030-separate-server-suppression-database-from-business-restores.md) (policy2026-10-20, local acceptance2026-10-21): the user selected a separate independently backed-up database on the existing PostgreSQL instance, original-deadline hold semantics and recent initiating-login password for REQUEST/UNHOLD only. CANCEL/HOLD still need current platform authority/reason/confirmation/versions but no extra password. [V34 server-root execution/replay](../servers/server-deletion-contract.md) verifies798 JVM/SDK/BFF/host zero skips and141unit+141browser; actual business pg_dump recovery cannot revive an independently deleted root. Production ledger freshness/whole-instance recovery, general retention and physical game execution remain separate. Earlier J's unimplemented-deletion statement below is historical.

- W07-J clarification (2026-10-20): user confirmed both archive and restore require initiating-login recent15-minute SSO password evidence, reason, confirmation and exact version. Archive atomically closes pending initial/renewal applications without new cooldown, preserves independent entitlements/bans/deadlines, and restoration leaves intake PAUSED without revival. Scoped ban/lift/appeal governance continues during archive, never granting gameplay access. [Local V30 acceptance](../servers/server-archive-contract.md) is720 tests/zero skips and125unit+125browser; it does not start a deletion countdown or prove physical game disconnect. The deletion/suppression/retention process below remains unimplemented owning work.

- Only an archived server can enter a 30-day permanent-deletion waiting period; the request requires step-up authentication and a reason.
- Any platform administrator may cancel or hold the request during the waiting period.
- Execution deletes dependent whitelist, ban, appeal, rule, configuration, credential, and announcement data, while removing no user, project, project content, or global Minecraft UUID link.
- A permanent tombstone retains only the non-reusable server identifier, deletion time, and deletion-audit reference.
- The deleted server is one deletion root in the independent deletion-suppression ledger, preventing historical recovery from reviving the server or its descendants.
- A later server may reuse the former display name only with a new identity and no inherited authority or relationships.
