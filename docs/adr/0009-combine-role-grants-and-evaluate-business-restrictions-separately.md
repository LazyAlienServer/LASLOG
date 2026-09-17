---
status: accepted
---

# Combine role grants and evaluate business restrictions separately

Within an authoritative scope, LAS LOG computes a person's effective permission set as the union of every currently effective role assignment. Roles contain grants only and have no priority or negative permissions; account deactivation, assignment expiration, project archive, deletion state, and other applicable mandatory business restrictions are evaluated separately and can prevent an operation regardless of the granted permission set.

## Considered Options

- Role priority and explicit deny permissions were rejected because their interaction across multiple global, server, and project assignments would make effective authority difficult to predict and audit.
- Copying a project role's permission set into each assignment was rejected because later role changes would create inconsistent members and require mass reassignment.

## Consequences

- Changing a project role definition automatically changes the effective permissions of all current assignments of that role.
- Project role changes record the before-and-after definition and affected membership, notify every project owner, and require an explicit impact confirmation before adding high-risk permissions.
- Possessing a permission is necessary but not sufficient for an operation: the resource's current business state and mandatory restrictions must also allow it.
- Platform-wide inherited authority does not bypass account deactivation, permanent deletion, or other explicitly applicable mandatory restrictions. A Minecraft server ban restricts gameplay access to that server but does not remove independently held platform, project, or administrative authority.
