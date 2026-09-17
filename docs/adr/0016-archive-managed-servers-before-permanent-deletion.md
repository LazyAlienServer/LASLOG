# Archive managed servers before permanent deletion

A managed server must be archived before a platform administrator may request its permanent deletion. Permanent deletion waits 30 days, removes server-owned and server-scoped business data and credentials, preserves independently governed users, projects, and global Minecraft identity links, and retains only a minimal server tombstone and required audit evidence. This protects against accidental loss while keeping server identity and deletion boundaries unambiguous.

## Considered Options

- Immediate permanent deletion was rejected because a mistaken or compromised platform-administrator action could destroy whitelist, moderation, configuration, and relationship data without time to intervene.
- Treating archive as an automatic deletion countdown was rejected because reversible operational retirement and irreversible erasure express different intent.

## Consequences

- Only an archived server can enter a 30-day permanent-deletion waiting period; the request requires step-up authentication and a reason.
- Any platform administrator may cancel or hold the request during the waiting period.
- Execution deletes dependent whitelist, ban, appeal, rule, configuration, credential, and announcement data, while removing no user, project, project content, or global Minecraft UUID link.
- A permanent tombstone retains only the non-reusable server identifier, deletion time, and deletion-audit reference.
- The deleted server is one deletion root in the independent deletion-suppression ledger, preventing historical recovery from reviving the server or its descendants.
- A later server may reuse the former display name only with a new identity and no inherited authority or relationships.
