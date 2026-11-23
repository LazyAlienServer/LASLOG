# Separate project archive from permanent deletion

Project archive and permanent deletion are separate lifecycle states. Archive is a reversible, read-only state in which project information can still be viewed but cannot be changed; it does not automatically start a deletion countdown. Permanent deletion is irreversible and removes all project business information while retaining only a minimal tombstone and audit evidence.

## Considered Options

- Treating archive as automatic delayed deletion was rejected because long-term read-only preservation and irreversible data removal serve different user intents.
- Immediate permanent deletion was rejected because one mistaken or compromised owner action could cause unrecoverable loss.
- Requiring unanimous owner approval was rejected because an unavailable owner could indefinitely block legitimate project cleanup.

## Consequences

- Archive preserves the project's existing visibility rules, and any project owner may restore it; archive and restoration notify every owner and remain auditable.
- Platform suspension is distinct from owner archive: only a platform administrator may impose or lift it, it immediately stops modification and ordinary visibility, and only owners and platform administrators may inspect the preserved project. It requires a reason, owner notification, and audit; it may expire or remain indefinite, and lifting it restores the preceding lifecycle state and visibility.
- Permanent deletion requires a separate request initiated by any project owner. Every owner is notified, any owner may cancel during the waiting period, and platform administration may place the request on hold.
- The waiting period is fixed at 30 days. When it expires without cancellation or hold, permanent deletion proceeds automatically.
- A minimal tombstone containing only the non-reusable project ID, deletion time, and deletion-audit reference is retained permanently.
- Detailed deletion audit evidence is retained for two years after permanent deletion.
- Historical recovery must not revive a permanently deleted project. An independent, append-only deletion-suppression ledger records the project as one deletion root and is reapplied after recovery.
- A deletion-root record covers all dependent project information; individual project rows, members, content items, and attachments are not entered separately. The record retains only the object type, non-reusable identifier, deletion time, deletion-scope version, and audit reference.
