# Announcement Management

## T12 backend API and isolated acceptance

The isolated T12 worktree contains real announcement services/controllers and shared private content storage. These API definitions are not independent acceptance evidence; see **Local backend slice evidence** below for the actual compiled/runtime scope. The accepted policies below remain authoritative. On 2026-11-18 the user excluded manual security-incident retention extensions and independent incident-evidence preservation from V1; this is not an unresolved implementation gate. Ordinary management is not restricted-history investigation authority. Audited investigation reads remain available only within the existing authorization, fixed retention and parent-deletion boundaries. Frontend pages/rendering, real-user SSO and production recovery remain separate.

| Route | Contract |
| --- | --- |
| `POST /api/v1/announcements` | Create draft: `scopeKind` (`PLATFORM`, `SERVER`, `PROJECT`), nullable `scopeId`, `title`, `body`, `priority`, `requiresAck`, `visitorAdmission`, nullable `expiresAt`, `confirmed`. |
| `GET /api/v1/announcements/{id}` | Stable current detail with strong representation ETag; caller acknowledgement/authority is not mixed into that representation. Withdrawn ordinary detail excludes title, body and revision identifier. |
| `GET /api/v1/announcements` | Current-authorized list: `scopeKind`, optional `scopeId`, `archived`, `limit`, `cursor`. Exact paging semantics remain subject to implementation review and real acceptance, not the common API proposal. |
| `GET /api/v1/announcements/{id}/authority` and `/draft` | Separate current management availability and manager-only editable draft. |
| `POST /api/v1/announcements/{id}/commands` | `SAVE_DRAFT`, `PUBLISH`, `CORRECT`, `PRESENTATION`, `ARCHIVE`, `RESTORE`, `WITHDRAW`; body contains decimal-string `version`, `action`, nullable title/body/priority/expiry/explanation/revisionId, booleans `requiresAck`, `visitorAdmission`, `notifyAudience`, `confirmed`. Inspected strong `If-Match` required; current implementation compares body version and representation tag, treating either stale condition as a failed precondition rather than separate competing CAS outcomes. |
| `PUT /api/v1/announcements/{id}/pin` | Decimal-string `version`, nullable decimal-string `position` (1–3 or unpin), `confirmed`, inspected `If-Match`. Same-scope pin capacity must serialize. |
| `POST /api/v1/announcements/{id}/acknowledgements` | Exact `revisionId`, `confirmed`; current audience and current required revision, not page-open analytics. |
| `GET/POST /api/v1/announcements/{id}/files` | GET current references or manager `draft=true`; POST raw `application/octet-stream` with `fileName`, `mediaType`, decimal `size`, `confirmed=true` query fields. Upload directly references the editable draft; limits use 20000000/50000000 SI bytes and ten references per revision. No work-style aggregate historical-inventory quota or unused-file TTL. |
| `GET/HEAD /api/v1/announcements/{id}/files/{fileId}/content` | Current-authorized private binary stream; ordinary current-revision references only, no opaque-ID bearer access. Actual socket range/HEAD scope is recorded in Local backend slice evidence. |
| `GET /api/v1/me/announcement-operations/{operationId}` or `/by-key` | Original-actor operation receipt, current disclosure rechecked; by-key uses the original `Idempotency-Key` header. |
| `GET /api/v1/announcements/{id}/acknowledgements` | Manager-only paged current-required-revision audience inventory: principal, acknowledged flag and nullable acknowledgement time; no general named page-open analytics or historical acknowledgement roster. |
| `GET /api/v1/announcements/{id}/acknowledgements/self` | Own current-revision acknowledgement state, separate from stable detail/ETag and manager audience inventory. |
| `PUT /api/v1/announcements/{id}/draft/files` | Replace the complete editable attachment set: decimal-string `version`, `fileIds` array, `confirmed`, exact detail `If-Match`. Current published references remain unchanged until correction submission. |
| `DELETE /api/v1/announcements/{id}/draft` | Delete only a never-published initial draft: decimal-string `version`, `confirmed`, exact detail `If-Match`. No published-content independent permanent deletion. |

All writes require `Idempotency-Key`, current browser/Origin/CSRF and domain authority. An editable draft or the single correction draft directly owns files; submission freezes revision references, and cancellation must remove only exclusively owned objects. Shared storage retains the existing `laslog.work.storage.root`/`id` configuration, `.laslog-store-id` marker and FULL recovery verification, with domain-specific references and quotas. The common API document remains a proposal except for explicitly adopted implementation contracts.

`CANCEL_DRAFT` is an additional frozen management action: discard the single correction draft, never the published revision; only exclusive draft objects may become deletion candidates. A never-published initial draft uses the distinct DELETE route above, not cancellation that silently erases published history. Physical cleanup uses the unified content deletion-intent owner; retained historical references prevent orphan deletion. Executed runtime scope is recorded below rather than implied by these API definitions.

The shared Tomcat transport uses a **finite** rejected-body drain budget `max(configured work inventory quota, 20000000)` bytes (currently50000000), so an ordinary client posting20000001 bytes can receive the complete413 `FILE_LIMIT_EXCEEDED` response instead of losing it to a concurrent socket-write abort. This is transport cleanup, **not** an announcement upload-limit increase: each attachment remains at most20000000 bytes and each revision50000000 bytes. Bodies beyond the finite transport envelope may receive an explicit rejection followed by controlled connection close; an asynchronous client still writing may report a transport abort. No unlimited drain is enabled. The original ordinary-client failure is retained in execution evidence and the c1 fix has a separate same-client narrow regression; no whole-domain acceptance is implied.

### Local backend slice evidence

Frozen runtime-b2 exercised actual current-authorized HTTP/PG18.4/private-FS lifecycle, visitor double/project triple gates, server scope, pin capacity/concurrency, stale/current acknowledgement races,1002-hidden-row paging, restricted attachment validation and exact revision quotas. Its separate file-tail run passed correction cancellation/exclusive physical cleanup, old-only file disclosure denial, direct never-published deletion and required audit/outbox rollback. Runtime-c1 then passed the original ordinary-client20000001-byte rejection regression (complete413, no Expect/IOException), and a separate136.98-second real parent-root/independently latest ledger/old paired DB+blob FULL restore reconciled expired withdrawn revisions/acknowledgements while preserving unrelated work. These are distinct fixed-runtime observations, not one invented all-green full suite. First failures, exact commands, executed/UP-TO-DATE counts, owned cleanup and limits are retained in `AI-WORKSPACES/t12-t13-execution/t12-slice-final-status.md` outside the repository. Later s1 restricted historical-file download and success/denial investigation-audit evidence are recorded in `AI-WORKSPACES/t12-t13-execution/delivery-status.md`; those content investigation reads are implemented, not a blanket claim of complete T15. Incident-retention extensions are excluded from V1 by the 2026-11-18 decision. Synthetic identity fixtures do not certify frontend or production recovery.

## Confirmed Boundary

- An announcement communicates information and belongs to exactly one authoritative scope: platform, managed server, or project.
- Publishing or reading an announcement never grants a role, server qualification, project membership, visitor capability, or other business authority.
- An announcement is distinct from an in-app notification: the announcement is durable scoped content, while a notification is a delivery record or prompt for a recipient.
- An announcement is distinct from a poll and produces no vote, quorum, passed/failed conclusion, or governance action.

## Scope and Audience

- Every active platform member may discover and read ordinary published platform announcements.
- Every active platform member may discover and read ordinary published server announcements without an additional content grant or Minecraft server qualification.
- A project announcement follows the project's effective content visibility. Platform membership alone does not expose a project-private announcement.
- A visitor may read an announcement only when its audience explicitly admits visitors and a matching effective visitor access assignment covers that announcement or its governing content scope. Neither condition is sufficient alone.
- Draft, moderation, audit, and management information remain outside every ordinary audience.
- Audience visibility is read access only and never implies announcement-management authority or Minecraft access.

## Management Authority

- Platform announcements are created and managed by platform administrators.
- A server administrator may create and manage announcements only for a server within their current administrative assignment. Platform administrators inherit that authority across servers.
- A project owner may create and manage announcements for their project and may include announcement management in an owner-defined project-administrator role.
- A project administrator without the delegated announcement-management permission has no such authority.
- Platform administration may manage a project announcement only under the existing platform-project-intervention rule, including a recorded reason, owner notification, and audit.
- Ordinary members and readers receive no management authority from visibility or authorship.
- If an author's governing role, scope, membership, or delegated assignment ends, their ability to manage the announcement ends immediately; another currently authorized manager continues governance.

## Lifecycle and Revisions

- A `DRAFT` announcement is visible only to authorized managers and may be edited freely before publication.
- V1 supports manual publication only and has no scheduled-publication state.
- Publishing a draft changes it to `PUBLISHED` and creates its first immutable published revision.
- Authorized managers may correct the content of a published announcement. Each correction creates a new immutable revision, makes that revision current, and displays the latest update time to the audience.
- Correction preserves the announcement identifier and does not rewrite prior revisions. An announcement cannot move to a different platform, server, or project scope after first publication; a cross-scope publication is a new announcement.
- A published announcement may change to `ARCHIVED`. Archive removes it from default listings but keeps the current revision read-only and available to its audience.
- An archived announcement may return to `PUBLISHED` without reopening or replacing its revision history.
- A published or archived announcement may change to terminal `WITHDRAWN` when error, violation, or sensitive information requires the content to stop being available.
- The ordinary audience of a withdrawn announcement sees only that it was withdrawn and the public withdrawal explanation, not the current or prior content.
- A withdrawn announcement cannot return to published or archived state. A corrected replacement is a new announcement that may reference the withdrawn one.
- Prior and withdrawn revisions are governed history and are not automatically exposed to the ordinary audience.

## Priority, Pinning, Expiration, and Acknowledgement

- V1 announcement priority is exactly `NORMAL`, `IMPORTANT`, or `URGENT`.
- Priority affects presentation, notification, and whether acknowledgement may be required; it never changes the announcement audience or grants authority.
- Each platform, managed-server, or project scope may have at most three simultaneously pinned published announcements. Authorized managers may reorder them within that scope.
- Only `PUBLISHED` announcements may be pinned. Archive, withdrawal, or effective expiration removes the pin automatically.
- An announcement may have no expiration or an explicit automatic expiration time.
- Expiration is a content-visibility boundary rather than merely a scheduled job: once the time passes, the announcement is effectively archived even if the background state update is delayed or LAS LOG is unavailable.
- Recovery materializes overdue announcements as `ARCHIVED`; an outage never extends their published lifetime. Returning one to `PUBLISHED` requires that it have no past expiration.
- Only an `IMPORTANT` or `URGENT` announcement may require explicit read acknowledgement.
- Acknowledgement is bound to the current immutable announcement revision. Publishing a correction makes every earlier acknowledgement insufficient for the new revision and requires acknowledgement again from affected audience members.
- Acknowledgement proves only that the person explicitly viewed that revision. It is not agreement, consent, a vote, or completion of another business action.
- Archive, withdrawal, and expiration do not wait for outstanding acknowledgements.

## Notification and Acknowledgement Visibility

- Publishing or revising a `NORMAL` announcement sends no direct notification by default. An authorized manager may choose to send an in-app notification to its current audience.
- Publishing or revising an `IMPORTANT` or `URGENT` announcement creates an in-app notification for its current audience.
- A person who enters the audience of an already-published important or urgent announcement later is shown the active announcement on their next LAS LOG access. If acknowledgement is required, the prompt remains pending until that revision is acknowledged or the announcement is archived, withdrawn, or expires.
- For a revision that requires acknowledgement, an authorized announcement manager may view the audience members who have or have not acknowledged that current revision and their acknowledgement time.
- LAS LOG does not collect or expose named reading analytics for announcements that do not require acknowledgement. Notification delivery and opening a page are not treated as acknowledgement.
- A notification failure does not roll back publication or revision. Transient in-app failures are retried and persistent failures are surfaced to platform administration.
- V1 guarantees only LAS LOG in-app notification. Important and urgent announcements neither depend on email nor queue unavailable email for later surprise delivery.

## Content Format and Attachments

- The announcement title is plain text and the body uses the shared restricted Markdown content model.
- V1 Markdown supports headings, paragraphs, emphasis, lists, tables, quotations, code blocks, and ordinary links.
- Raw HTML, executable script, iframe, active embed, and other user-supplied executable content are rejected rather than sanitized into partially trusted output.
- External links are allowed, but LAS LOG does not fetch their pages or generate server-side previews.
- V1 upload types are JPEG, PNG, WebP, GIF, PDF, plain text, and Markdown. Executables, archives, SVG, HTML, and macro-enabled office documents are rejected.
- One announcement revision may reference at most ten attachments, each no larger than 20 MB and no more than 50 MB in total.
- File extension, declared media type, and observed file signature must agree with an allowed type. A user-supplied filename is presentation metadata and never determines storage or execution behavior.
- Every attachment inherits the announcement audience. Each download re-evaluates current access; an opaque or guessed attachment identifier never bypasses authorization.
- Editing body content or changing the attachment set creates a new immutable announcement revision. An attachment retained only by a prior or withdrawn revision follows that revision's restricted visibility and retention.

## Deletion and Withdrawn-Content Retention

- A draft that has never been published may be permanently deleted directly. It is not entered in the deletion-suppression ledger.
- An announcement that has ever been published cannot be permanently deleted as an independent V1 operation. It may be archived or withdrawn under the lifecycle rules above.
- A platform announcement has no owning deletion root in V1 and therefore supports archive or withdrawal but no permanent deletion.
- When a managed server or project is permanently deleted, its announcements, revisions, attachments, and acknowledgement records are deleted as descendants of that server or project deletion root. They are not entered separately in the deletion-suppression ledger, and historical recovery must not revive them.
- A superseded published revision and attachments referenced only by that revision remain restricted to governed history for two years after supersession and then expire automatically.
- The original content, revisions, and attachments of a withdrawn announcement remain restricted for two years after withdrawal and then expire automatically.
- After withdrawn content expires, LAS LOG retains only the announcement's non-reusable identifier, authoritative scope, withdrawal time, audience-safe withdrawal explanation, and audit reference. The former title, body, attachments, and audience-member data are removed.
- No administrator may browse withdrawn or superseded content merely because they manage the announcement; access requires the applicable audit or security-investigation authority and is itself audited.
- After historical recovery, retention reconciliation and deletion-root suppression complete before the recovered service may expose announcement data. Expired revisions, withdrawn content, attachments, or deleted parent scopes must not reappear from an older backup.
- V1 does not classify content as incident evidence during deletion, accept manual incident-retention extensions, or keep an independent evidence copy after its parent is permanently deleted. An investigation, reason or access audit never renews the content deadline. Existing explicitly authorized parent-deletion holds remain separate; they do not suspend age-based content expiry or create independent evidence custody. See [ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md).

## Audit and Operational Retention

- Publication, correction, priority change, pinning or pin reorder, expiration change, archive, restoration, withdrawal, and acknowledgement-requirement changes create immutable management audit events retained for two years from the event.
- An acknowledgement record remains available while its revision is current and required, then remains governed evidence for two years after the revision is superseded or the announcement is archived, withdrawn, or expires.
- In-app notification delivery records are retained for 90 days under the shared delivery and dependency-safety rules. V1 has no incident-promotion retention exception.
- Every access or attempted access to a superseded revision or withdrawn content is audited and retained for two years.
- LAS LOG records no named page-open history for an announcement that does not require explicit acknowledgement.
- No administrator may edit audit evidence or delete it before expiry. Retention expiry is performed only by the governed automatic process.
- Permanent deletion of an owning server or project removes announcement business records as described above while preserving only audit evidence required by the parent deletion policy.

Project-announcement audiences now follow the shared project content-visibility model defined in `docs/project-visibility.md`.
