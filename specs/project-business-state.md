# Project type and business status

[中文](zh-CN/collaboration/project-management.md#项目类型与业务状态v6) · [Archive and deletion decision](zh-CN/adr/0004-archive-projects-before-permanent-deletion.md) · [Browser API](api/openapi.json)

Project type is `LONG_TERM` or `ENGINEERING`. It is independent of games and servers and cannot change once recorded. A newly classified creation selects `PREPARING` or `IN_PROGRESS`. A legacy project owner records the actual current status at classification, rather than restarting the project from a guessed initial state. `PREPARING`, `IN_PROGRESS` and `PAUSED` can switch freely or become `COMPLETED`. Explicit completion can include an optional plain-text note, up to 512 Unicode code points after normalization. The only way out of `COMPLETED` is reopening to `IN_PROGRESS`. No status is derived from time, task progress or any game event. Business pause and completion do not freeze other business writes, change audience, archive, suppress, or suspend anything. Existing archive, platform suspension, deletion and suppression gates still block status changes.

## Compatibility and authority

V92 leaves both fields null for existing projects. Null means unclassified, not long-term, engineering, or preparing. The existing three-field creation payload still works and produces an unclassified project. Current clients send type and initial status together. No migration determines type, changes a permission source, revives an appointment, or modifies prior history. No role conversion or delegation cleanup is included.

A current project owner with project membership may explicitly classify an unclassified writable project once. The owner previews non-owner, unexpired administrator terms, including terms that may be locally blocked and later resume. The preview contains only term dates, a local eligibility indicator and an opaque snapshot proof. It exposes no names, handles, account or appointment IDs. It does not assert every affected administrator has live SSO or command authority. The owner must acknowledge the effect on affected terms. A stale project version, owner set, membership, term, expiry or changed preview requires a new inspection. A rejected command does not classify or grant anything.

All typed projects use one fixed rule: a current owner or a valid project administrator with active membership may change business status. No per-project switches, ordinary-role grants, individual extensions or implied platform intervention exist for these operations. Current login, SSO, eligibility, platform and project restrictions and administrator terms still govern each execution and replay. Core governance and legacy delegated operations use their separate existing permissions.

## Browser and integration contract

| Operation | Use |
| --- | --- |
| `POST /api/v1/projects` | Optionally add both `projectType` and `businessStatus` to the existing body. Latest UI always explicitly selects both. The original creation key and old payload remain replayable within the existing window. |
| `GET /api/v1/projects/{project}` | Authorized detail adds `projectType` and `businessStatus`, which are both null for unclassified rows. The representation still uses the project management ETag. |
| `GET /api/v1/projects` | Authorized `READABLE`, `MINE`, and `MANAGEABLE` pages project both fields; optional `projectType` and `businessStatus` filters intersect with authorization and with each other. The exact value `UNCLASSIFIED` selects null. Cursors bind both filters; changing a filter starts at page one. |
| `GET /api/v1/projects/{project}/authority` | Read-only indicators `classificationAvailable` and `businessStatusManage`; never permits. |
| `GET` / `POST /api/v1/projects/{project}/classification` | Inspect exact current terms and versions without a preview ETag; commit type, status, `impact`, `acknowledged` and `confirmed:true`. A successful original classification is replayable without allowing reclassification. |
| `POST /api/v1/projects/{project}/business-status` | Provide `businessStatus`, optional completion `note`, and `confirmed:true`; same-status submissions and forbidden transitions are conflicts. |

Both commands use same-origin browser session and CSRF checks, the checked decimal-string `managementVersion` and `ownerSetVersion`, strong project `If-Match`, and `Idempotency-Key`. No new password step. Authorization and term checks precede returning a replay; an exact authorized replay uses the original accepted receipt within 24 hours, not a second transition. Missing `If-Match` is 428. Stale version or changed impact is 412; same status, disallowed transition, or conflicting key is 409. Out-of-scope targets are not disclosed. For an uncertain result, read the caller's receipt by original key before explicitly retrying the original command.

The same transaction advances the management version, appends business and central audit, records owner notification intent in the existing Outbox, and stores the original receipt. The business audit preserves the selected type/status or previous/resulting status and classification acknowledgement; the optional note is subject to existing business text retention. Delivery is not implied by a successful receipt. Rollback to old software may ignore the additive columns but must not undo a recorded decision or restore a permission from history. Test upgrades on isolated copies only; the preflight report is not permission or a data migration.
