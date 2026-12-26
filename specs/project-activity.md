# Project activity and likes (V97)

[中文](zh-CN/collaboration/project-activity.md) · [Permissions](zh-CN/platform/permission-matrix.md#项目动态与统一点赞v97) · [OpenAPI](api/openapi.json) · [Using the activity tab](../docs/community-workspace.md#project-activity-and-likes)

## What the timeline shows

The Activity tab is scoped to one currently readable project. `GET /api/v1/projects/{project}/activity` accepts `filter=ALL|POST|WORK|EVENT`, `limit` (1–100, default 20) and an opaque `cursor`. Posts, work releases and events sort newest first by timestamp, stable ID and source. A pinned post occupies a separate first-page position and is not duplicated in the time-ordered list. Continue with the same login, project, filter and limit; if the pin has changed, restart from the first page. The browser checks on entry or on request, not by polling for new posts. There is no Minecraft activity or cross-project subscription here.

- **Member posts** have restricted Markdown, at most 2,000 Unicode code points. Editing retains publication time and likes and shows an edited label. A current reader can still see posts by members who left. An unavailable author is not reconstructed from audit. The manual post owner is the `(project_id, post_id)` pair; V97 does not add a physical media store or accept raw image URLs. Project media references belong to V99.
- **Work releases** are the current work, not a snapshot or a second like target. Only a currently readable, published work with a known `firstPublishedAt` appears. Unpublishing (or archiving/hiding the work) removes its card without changing its original position on republishing. No historical time is inferred if V96 could not establish it. The card shows the current title, summary and cover from the Work owner, not the work body.
- **Project events** are the approved project start/completion and explicit stage/milestone completions. They contain no audit actor, private reason, permissions, or completion-note text. If the current progress item is unavailable, the approved event can remain with a generic title only. An ordinary edit, pause/resume or pin does not create a public event row.

## Permissions and requests

| Operation | Current proof |
| --- | --- |
| Read timeline or manual post | Parent audience, independent visitor grant and admission where applicable; suppression/deletion checks and final live scope. Work/ progress fields are withheld if not independently readable. |
| Create a post | Ready current full member with a current project membership and mutable parent. `POST /projects/{project}/posts` requires an `Idempotency-Key`. |
| Edit / remove own post | The same qualified current author; `PUT` / `DELETE /projects/{project}/posts/{post}` require the exact post `ETag` as `If-Match`. Removal also requires explicit confirmation. |
| Pin / unpin or moderate another post | Current project owner or current eligible administrator of a classified project. No ordinary rewrite of another author's text or inherited platform moderation. Use `PUT .../pin` with the post's inspected tag. |
| Like / unlike | Ready full member plus the target's read and mutation conditions. Project membership is not needed to like a readable target. `PUT .../like {"liked":true|false}` is desired-state and idempotent; it creates no permissions or progress. |
| Read people | Current full member with target read. `GET .../likes` returns a bounded keyset page of disclosable community identities, not private profile fields. Visitors can see counts but not the people list. |

Paths in the table are relative to `/api/v1`. Work likes use `/works/{work}/like` and `/works/{work}/likes`. The sole targets are `WORK` and `PROJECT_POST`; drafts, security records and system events are not targets. Archived or platform-suspended projects are read-only for this feature; a project marking itself completed or paused is not an archive. Current session, platform scope and owner authority are checked independently from the page or a notification. Stale post edits cannot overwrite newer content.

## Notifications and retention

A first project-work publication, pin, explicit stage/milestone completion or project completion writes its required audit and outbox intents in the originating transaction, for a deduplicated eligible current project audience. Ordinary posts, edits, unpins and ordinary project progress changes do not send feed notices. A reverted/failed mandatory write rolls back the operation. Existing security/governance notices remain separate.

For producer-side grouping only, a new like can create one fixed-kind notice per exact target, eligible creator and UTC hour. Other targets, other recipients and other event types are independent. Personal work recipients are the current owner and current confirmed creators; project work recipients are its current confirmed creators; a post recipient is its author. The actor and unlike operations are excluded. Committed intents deliver normally; grouping never rewrites history or read state. An explicit `GET /me/work-like-notices/{event}` or `/me/post-like-notices/{event}` rechecks the recipient and target before returning a link, the current displayed like total, and the number of still-active likes added during the original window. Under the same current liker-list rules it can also show up to three recent liker names or handles from the target, not historical names or internal person IDs. Missing or unauthorized details are unavailable. No body, name or target identifier is added to generic inbox rows.

V97 is additive except for the internal project-receipt notice flag rename. It requires the V96 first-publication schema/write. The project purge manifest registers posts and milestones; target-owned like data and notice windows follow their target, and confirmed profile suppression erases the subject's likes and private windows. Windows are reclaimed in bounded retention batches after 90 days; archived projects retain visible history. The ordinary inbox remains under its existing independent retention. Stop writes and use a compatible forward repair or a matched backup for rollback; do not reverse migrations in place or restore a known deleted scope.
