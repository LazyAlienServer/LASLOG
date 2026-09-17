---
status: accepted
---

# Limit audit visibility and prohibit user impersonation

LAS LOG exposes audit evidence only within the viewer's authorized scope and never allows a human administrator to edit an event or delete it before policy expiry. Platform support can inspect authorization explanations and audit evidence but cannot log in as a user or acquire a user's session, preserving actor attribution and avoiding an unnecessarily powerful support mechanism.

## Considered Options

- Giving every scoped administrator complete connection-source data was rejected because project governance does not require Minecraft network evidence and ordinary server operations rarely require full IP addresses.
- Administrator-controlled audit editing or early deletion was rejected because it would allow the same authority being investigated to alter the evidence.
- User impersonation was rejected because it would blur actor identity, increase session-theft impact, and bypass the normal authorization model.

## Consequences

- A person may inspect their own recent connection sources. Server administrators see redacted source data and anomaly indicators only for their server; project owners and project administrators cannot see Minecraft connection IP data.
- Project owners may inspect business audit for their project. Project administrators have no general project-audit permission: they see ordinary history exposed by resources they may manage and receipts for their own actions, but not owner governance, unrelated operations, restricted evidence, or audit exports.
- Platform administrators may reveal full IP data from its restricted 30-day window only for security investigation. Queries and exports are audited, and exports must retain equivalent access protection.
- Audit expiry is automated by retention policy. No administrator-facing operation mutates an event or removes it early.
- Support tooling explains the identity, assignments, scope, applicable restrictions, and resulting decision without issuing a user session or executing an operation as that user.
