# LAS LOG V1 Requirements Documentation

## Purpose

This directory is the current requirements and domain-design baseline for LAS LOG V1. It describes intended product behavior, authorization boundaries, lifecycle rules, audit, and operational safety. It does not claim that the legacy frontend or backend already implements these requirements.

中文对应版本：[`docs/zh-CN/`](zh-CN/)。中文目录按本目录结构整理，完整 ADR 原文仍以本目录英文文件为源。

## Recommended Reading Order

1. [V1 Scope](v1-scope.md) — release goal, included capabilities, and explicit exclusions.
2. [Domain Language](../CONTEXT.md) — canonical terminology used across every requirement and decision.
3. [Platform Onboarding](platform-onboarding.md) — invitation-only entry, visitors, members, promotion, and demotion.
4. [V1 Permission Matrix](permission-matrix.md) — complete subjects, capability sources, permission keys, scopes, and restrictions.
5. [Identity and Minecraft Access](identity-and-minecraft-access.md) — SSO boundary, UUID binding, offline passes, gateway decisions, sessions, and account lifecycle.
6. [Whitelist Management](whitelist-management.md) — applications, direct grants, renewals, bans, appeals, and managed-server lifecycle.
7. [Project Management](project-management.md) — creation, membership invitations, owners, roles, administrators, archive, suspension, and deletion.
8. [Project Content Visibility](project-visibility.md) — member/private visibility and two-sided visitor admission.
9. [Work Management](work-management.md) — personal/project works, attribution, revisions, attachments, archive, and deletion.
10. [Announcement Management](announcement-management.md) — scoped publication, revisions, priority, acknowledgement, withdrawal, and retention.
11. [Poll Management](poll-management.md) — eligibility, ballot privacy, results, quorum, decisions, cancellation, and retention.
12. [Operations and Data Lifecycle](operations-and-data-lifecycle.md) — audit, deletion suppression, backup recovery, exercises, and coordinated upgrades.
13. [Architecture Decision Records](adr/) — durable decisions and rejected alternatives that explain the model.

## V1 Requirement Areas

| Area | Business-design status | Primary document |
| --- | --- | --- |
| Release scope | Confirmed | [V1 Scope](v1-scope.md) |
| SSO and account lifecycle | Confirmed | [Identity and Minecraft Access](identity-and-minecraft-access.md) |
| Invitation-only onboarding | Confirmed | [Platform Onboarding](platform-onboarding.md) |
| Roles and permissions | Confirmed | [V1 Permission Matrix](permission-matrix.md) |
| Minecraft identity and sessions | Confirmed | [Identity and Minecraft Access](identity-and-minecraft-access.md) |
| Whitelist, bans, and servers | Confirmed | [Whitelist Management](whitelist-management.md) |
| Project governance | Confirmed | [Project Management](project-management.md) |
| Project visibility | Confirmed | [Project Content Visibility](project-visibility.md) |
| Works | Confirmed | [Work Management](work-management.md) |
| Announcements | Confirmed | [Announcement Management](announcement-management.md) |
| Polls | Confirmed | [Poll Management](poll-management.md) |
| Audit, deletion, and recovery policy | Confirmed | [Operations and Data Lifecycle](operations-and-data-lifecycle.md) |
| API and error contracts | Not yet designed | Future contract documents |
| Persistence and cache contracts | Not yet designed | Future contract documents |
| Page flows and acceptance criteria | Not yet designed | Future UX and acceptance documents |
| Deployment topology and monitoring details | Partially designed | Future operations contract |

## Explicit V1 Exclusions

- Unique user mailboxes and general SMTP mailbox service.
- Draw-and-guess game.
- Large-resource uploads and object-storage-backed 2–10 GB file distribution.
- Project-to-managed-server association, server project directories, and project-to-game-server integration.

Ordinary bounded attachments remain included where their owning content document permits them.

## Requirement Layers

- `CONTEXT.md` is a glossary. It defines domain terms and must not contain API or database design.
- Domain requirement documents define user-visible behavior, authority, lifecycle, failure, notification, and retention rules.
- `permission-matrix.md` is the canonical catalog for V1 permission keys and role-to-capability boundaries.
- ADRs explain hard-to-reverse decisions and trade-offs. They do not replace the detailed domain requirements.
- Future API, schema, and UI documents must implement these rules without silently redefining them.

If documents appear to conflict, treat that as a design defect: resolve it explicitly and update every affected document rather than relying on file order or an undocumented precedence rule.

## Next Design Stage

The next stage converts the confirmed business model into development contracts in this order:

1. Common API envelope, error taxonomy, identifiers, pagination, concurrency, and idempotency.
2. SSO session, lifecycle-event, and reconciliation contracts.
3. Domain APIs and persistence schemas, beginning with onboarding and whitelist management.
4. Authorization policy inputs, cache invalidation, and audit-event schemas.
5. Page flows and acceptance criteria.
6. Deployment, monitoring, backup implementation, and recovery runbooks.
