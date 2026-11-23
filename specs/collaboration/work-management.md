# Work Management

## Contract and delivery boundary

The approved T10/T11 single-instance private-files contract replaces the former **work** immutable revisions, two-year body history and ten-files/20 MB-per-file rules. Announcement and poll contracts are unchanged. This page defines the approved contract; the contract by itself is not acceptance evidence. No work pages, upload UI or Markdown renderer are delivered by the frontend caller adaptation.

## Ownership, current reading and authority

A work has exactly one immutable PERSONAL principal owner or PROJECT owner. Project works retain an immutable server-recorded creator principal UUID; clients cannot set it and ordinary detail does not expose it. Creation does not automatically create author attribution. Attribution, project membership and creator identity never transfer ownership or grant editing.

Personal creation/management requires a current active Platform Member, and management belongs to the owner. MEMBER_VISIBLE is the initial personal visibility; PRIVATE restricts normal reading to owner/platform and effective two-sided visitors. PROJECT inherits the parent's current visibility/admission. Platform read may inherit; ordinary mutation does not. Platform mutation uses the separate reasoned intervention endpoints, current formal administrator identity, context VIOLATION/SECURITY_EVENT/OWNER_UNAVAILABLE/DISPUTE/OWNER_REQUEST and a required single-line reason of at most 512 codepoints, with owner notification/audit. No MFA or ordinary-edit password gate is introduced.

The existing visitor key `work.read` applies only to an exact published personal work with owner-enabled admission and an effective platform-issued assignment. Project children use existing `project.content.read` with WORK resource bound to its PROJECT scope. Neither grant opens personal archives/drafts or provides management. Owner restriction disables visitor reading without deleting the assignment.

Six exact project keys are ORDINARY and assignable: `project.work.create`, `project.work.edit`, `project.work.publish`, `project.work.archive`, `project.work.attribution.manage`, `project.work.draft.delete`. Ordinary roles allow only these six; the single administrator configuration allows its existing `project.member.manage`, `project.role_assignment.manage`, `project.profile.update` plus these six. Owners have project authority; `project.work.deletion.request/cancel` remain OWNER_RESERVED. Unknown/governance/announcement/poll keys cannot enter ordinary roles.

Manager-read is the current union of edit/publish/archive/attribution.manage/draft.delete support, not create. Multiple valid supports preserve the latest expiry (or no expiry if any is indefinite), with original proof deadlines rechecked. A PROJECT DRAFT also permits its exact creator to read while that caller still has current `project.work.create` support in that same project. This read-only exception survives unpublication but not lost membership/role/expiry, parent read restrictions, suspension or deletion hiding. It grants no mutable/edit/publish action, inventory management, UNUSED/summary, audit or unrelated pending requests.

`GET /api/v1/works` uses SQL authorization before keyset pagination:
- READABLE (default): current readable works.
- MANAGEABLE: current manager/owner/platform management authorization, retaining governed frozen read-only summaries; not an assertion that every mutation is executable. Creator-read/create alone is excluded.
- MINE: current readable AND (PERSONAL owner is caller OR PROJECT immutable creator is caller). Joined projects, ownership of a project, managing another creator's work or attribution alone do not add it. A former member's own created published work may remain MINE if another normal audience path still permits reading.

Owner/state filters only narrow these sets. Modes may overlap; none grants authority. Cursors bind normalized relationship, owner/state/order/limit as well as current principal/login/process/time generation, with a five-minute original deadline.

## Current text and future rendering

Title is required single-line plaintext, maximum 128 Unicode scalar values; optional multiline summary maximum 2000; nullable body maximum 100000. Reject invalid surrogates, NUL and nontext controls; do not truncate or normalize NFC/NFKC. Body converts CRLF/CR to LF only, preserves indentation/leading/trailing whitespace/TAB, and maps all-whitespace to null. Saving does not reject unfinished Markdown, HTML source or unsupported formatting. The API returns raw body as application/json, never bodyHtml, rendered preview, template/script or notification HTML.

The future display subset is GLFM-style headings/paragraphs/emphasis/strikethrough/lists/tasks/quotes/code/tables/links/standard images, not GitLab includes/issue/notification semantics. A future shared preview/detail renderer must disable and escape raw HTML, sanitize generated HTML and dangerous attributes/URLs, allow ordinary links only http/https/fragment without userinfo, and preserve disabled math/diagram syntax literally. This is an output-chain requirement, not an implemented renderer or a reason to reject source storage.

Standard local image syntax is `![alt](/api/v1/works/{workId}/files/{fileId}/content?disposition=inline)`. CommonMark image-node traversal (not regex) derives the complete INLINE_IMAGE set, including reference-style images, deduplicated. Code, HTML nodes, ordinary links, unused definitions and nested images inside alt are not uses. Accept the exact root-relative content path or same-configured-public-origin absolute HTTPS, strict UUIDs, no userinfo/fragment, no query or unique disposition=inline. Do not trust request Host. A recognized local path to another work, missing or DELETING file fails uniformly 404 and preserves old body/uses. Unsupported image URLs stay source but must not be fetched by the future renderer.

Future images permit canonical local inline URLs or absolute HTTPS without userinfo; reject protocol-relative/http/data/file/javascript and arbitrary site-page src. External HTTPS is browser-direct, lazy and no-referrer, not fetched/proxied by LASLOG, does not consume inventory and may disclose reader IP or fail. CSP may permit self/HTTPS images, not scripts/iframes. Body save atomically updates current body and INLINE_IMAGE difference after fresh authorization/version/file checks; clients do not submit inlineImageFileIds.

## Unified private inventory and purposes

Each work owns independent opaque files. A file may have INLINE_IMAGE, one work-wide unique COVER, and/or DOWNLOAD_ATTACHMENT. All three purposes share one fileId/blob/size charge. No cross-work reuse or hash-based deduplication. An image embedded in body is not automatically a reader download attachment. Removing a purpose never deletes inventory; zero purposes means UNUSED, derived rather than stored. UNUSED remains across restarts without TTL until explicit manager deletion or root purge, and **still consumes capacity**.

Default per-work maximum is **50,000,000 SI bytes**, configurable positive long below 2,000,000,000 in this release. It counts every distinct ACTIVE file, including UNUSED, once; no permanent file-count, individual 20 MB, personal cumulative or project cumulative quota. Lowering the limit does not erase files or revoke existing reads/text/use edits, but new uploads must fit the current total. Overflow counts as over-limit. Physical DELETING bytes awaiting unlink are not ACTIVE logical capacity.

Any opaque bytes may be stored: HTML/SVG/EXE/ZIP/PDF/audio/video/non-UTF8/NUL are not blocked by extension or content allowlists, unpacked, scanned or certified safe. Filename is display metadata only: 1–255 codepoints, no malformed Unicode/control/U+2028/U+2029/path or HTTP-dangerous characters `<>:"/\\|?*`, dot/dot-dot, trailing ASCII space/dot. Generated UUIDs alone select paths. Default reading is application/octet-stream attachment with nosniff; storing HTML does not permit executing it inline.

Only JPEG/PNG/WebP/GIF positive first-image dimensions are lightly identified for inline/cover using a bounded 262144-byte header prefix, without pixel/frame decode/transcode or full-file memory buffering. Extension need not match. Invalid/over-budget headers produce IMAGE_NOT_DISPLAYABLE 422 after authorization; opaque download remains allowed. A readable header may precede a corrupt tail; this is neither full image validation nor antivirus.

## Lifecycle, versions and consent

Only current content is stored; no immutable work revisions, historical body endpoint, old attachment-set snapshots or historical attribution collections. DRAFT → PUBLISHED (PUBLISH) sets sticky everPublished; UNPUBLISH returns PUBLISHED → DRAFT; ARCHIVE/RESTORE toggle PUBLISHED ↔ ARCHIVED with the same ID. ARCHIVED is default-list-hidden/read-only but current audiences may read details subject to visitor rules. Parent archive/suspension/deletion overrides child state without rewriting it.

`version` describes current content/governance; `filesVersion` describes inventory/purposes. Initial values are zero. Content, lifecycle, visibility and active-attribution changes advance work version. Content image differences additionally advance filesVersion. Explicit file-uses advances both. Pure upload and UNUSED delete advance only filesVersion/fileBytes, never body version/updatedAt/detail strong ETag. Editors must retain original draft vN through upload; never replace it from receipt/summary. Real concurrent edits still fail 412. Dynamic inventory is absent from stable work details.

Attribution requires a known LASLOG principal and AUTHOR/CONTRIBUTOR consent; one effective PENDING tuple per work/principal/type, original 30-day deadline. Duplicate pending returns the original request without renewed TTL/audit/notification (even when work version changed). Accept/reject belongs to exact target; managers cancel pending/remove current relations; principals withdraw own current relation. Self actions require current login/known profile and exact binding, not work body reading or project membership. They do not grant general access. Inbox/own relationships expose identifiers/owner scope/type/deadline, not private title/body/other subjects. Current relations keep position; withdrawal/removal deletes the current row, retaining minimal consent/action evidence only.

Archive, suspension and deletion waiting/held/executing freeze ordinary mutations including self acceptance/rejection/withdrawal. Automatic expiry continues and never renews 30 days; current reads/writes enforce the original deadline even if workers lag. Never-published draft direct deletion and work-archive restore/published deletion exceptions do not bypass frozen parents. A deleted principal on retained project works projects only minimal 已删除用户/UUID/position, no old username/avatar/contact snapshots. Reversible restriction and Member demotion do not delete owned personal works; trusted eligible permanent-account deletion does.

## HTTP contract

All routes below are under `/api/v1`. Current actor comes from BFF custody, never client ownership fields. Strict known query/body/primitive/UUID/decimal-string version handling applies; nullable fields remain explicit. JSON mutations require confirmed:true, Idempotency-Key `[A-Za-z0-9._:-]{8,128}`, CSRF/Origin and applicable strong If-Match. Duplicate sensitive headers are rejected, not arbitrary extension headers. Missing version precondition 428, malformed 400, weak/stale 412.

| Method / route | Contract |
|---|---|
| POST /works | `{ownerType,projectId,title,summary,body,confirmed}`; PERSONAL projectId=null, PROJECT UUID; no If-Match; 201 receipt |
| GET /works | relationship/ownerType/ownerId/state/limit/cursor; default20/max100 |
| GET /works/{w} | `{workId,owner:{type,id},title,summary,body,state,everPublished,visibility,visitorAdmission,coverFileId,version,createdAt,updatedAt}`; PROJECT visibility/admission=null; stable work ETag |
| GET /works/{w}/authority | Dynamic readable/mutable/actions/owner/platformReview; no-store/no ETag, not permit |
| PUT /works/{w}/content | `{version,title,summary,body,confirmed}` + work If-Match |
| PUT /works/{w}/lifecycle | `{version,action,confirmed}`; PUBLISH/UNPUBLISH/ARCHIVE/RESTORE |
| PUT /works/{w}/visibility | PERSONAL `{version,visibility,confirmed}` |
| PUT /works/{w}/visitor-admission | PERSONAL `{version,enabled,confirmed}` |
| GET /works/{w}/files | DOWNLOADS default (download-purpose only) or MANAGEMENT (manager/all ACTIVE); MANAGEMENT alone accepts purpose and usage ALL/USED/UNUSED; UNUSED+purpose400; filesVersion-bound cursor |
| GET /works/{w}/files/{f} | `{fileId,name,size,sha256,uses,usageState,createdAt}`; decimal size, fixed INLINE_IMAGE/COVER/DOWNLOAD_ATTACHMENT ordering; envelope ETag filesVersion |
| POST /works/{w}/files | Raw application/octet-stream; required query fileName,size(nonnegative decimal long),confirmed=true; key/CSRF, no client hash or work If-Match; optional Content-Length must match size; legal chunked accepted; 201 UNUSED receipt |
| POST /works/{w}/file-uses | `{version,addDownloadFileIds,removeDownloadFileIds,coverFileId,confirmed}` + work If-Match; each array≤100/no duplicates/overlap; same-work ACTIVE; preserves INLINE_IMAGE |
| DELETE /works/{w}/files/{f} | `{filesVersion,confirmed}` + files If-Match; current edit, zero uses only; 409 FILE_IN_USE otherwise; logical DELETING/intention, not proof of unlink |
| GET/HEAD /works/{w}/files/{f}/content | Only binary route; disposition=attachment(default)/inline; used inventory follows current read, UNUSED manager-only; cross-scope/DELETING/unauthorized404 |
| GET /works/{w}/files/summary | Manager-only `{filesVersion,fileBytes,usedBytes,unusedBytes,maxTotalBytes}` all decimal strings; used/unused mutually exclusive, not purpose-row sums; no-store/no ETag |
| GET /works/{w}/attributions | Current relations, profile/minimal deleted-user; dynamic no ETag |
| GET /works/{w}/attributions/{a} | Current reader/exact self/manager; `{attributionId,workId,principalId,type,position,revision,acceptedAt}` relation ETag, no dynamic profile |
| GET /works/{w}/attribution-targets | Current attribution manager, known profile pagination |
| GET/POST /works/{w}/attribution-requests | Manager list items `{requestId,workId,principalId,type,createdAt,expiresAt,effectiveState,initiatorId}` have no ETag/revision/requestVersion; inspect child detail before writing. POST `{version,principalId,type,confirmed}` + work If-Match |
| GET /works/{w}/attribution-requests/{r} | Manager/exact target, fixed request fields/request revision ETag |
| POST /works/{w}/attribution-requests/{r}/response | `{requestVersion,decision,confirmed}` ACCEPT/REJECT + request If-Match |
| DELETE /works/{w}/attribution-requests/{r} | Manager `{requestVersion,confirmed}` + request If-Match |
| DELETE /works/{w}/attributions/{a} | Self/manager `{attributionVersion,confirmed}` + relation If-Match |
| GET /me/work-attribution-requests | Own requests; effective pending default, optional state |
| GET /me/work-attributions | Own current relations; optional type/workId, no private title/body |
| GET /works/{w}/audit | Current personal owner/project owner/work manager/platform; minimum metadata, no body history; after root only current platform |
| GET /me/work-operations/by-key, /me/work-operations/{op} | Current actor's own minimum receipt; by-key original header |

Receipt is `{operationId,workId,action,targetId,outcome,acceptedAt,repeated,workVersion,filesVersion}`; versions are original successful transaction decimal strings or explicit null, not current permits. Upload/UNUSED delete set workVersion:null and targetId=fileId. Actor+original key successful replay lasts 24h; same key different intent409, key after24h409, receipt readable for two calendar years, digest nonreuse permanent. Upload fingerprints contain metadata/context/reason but no client hash/body version: same key/name/size with different content replays the first success; changing file requires a new explicit key. Successful replay does not read retry body or resurrect deleted inventory. In-progress same key409 FILE_UPLOAD_IN_PROGRESS; failed uncommitted upload can restart from byte zero with same intent/key; no offsets/stage/READY protocol.

Platform mutations use `/platform/works/{w}/interventions/{content|lifecycle|visibility|visitor-admission|file-uses|attribution-requests|attribution-requests/{r}|attributions/{a}|draft}` with matching method/body plus context/reason (draft DELETE). Raw upload uses `.../interventions/files` query context/reason; file DELETE `.../interventions/files/{f}`. Project intervention creation is POST `/platform/projects/{p}/work-interventions`; never create PERSONAL for another owner.

## Transfer, storage and failure semantics

Single application/single writer/exclusive private volume only. Required `LASLOG_WORK_STORAGE_ROOT` is an existing absolute private directory, never source/build/static/ephemeral; `LASLOG_WORK_STORAGE_ID` is explicit UUID, matched against DB and `.laslog-store-id`. Existing data with missing/wrong marker/volume fails closed; no empty replacement. `.writer.lock` remains held until shutdown; second writer refused. UUID paths are staging/{fileId}.part and objects/{last-two-hex}/{fileId}.bin, with no-follow/root/regular-file checks; operator ACL, POSIX0700/0600 or managed Windows inherited ACL.

Uploads obtain nonblocking global4/per-actor2 slots and reserve declared disk bytes in memory; download slots8. Full slots503 FILE_TRANSFER_BUSY, no unbounded queue. Disk baseline reserve1GiB. Stream fixed65536-byte buffer, actual length/SHA-256, detect declared size+1; over declaration/cap413, short EOF422, zero bytes valid. Force file and same-volume ATOMIC_MOVE without overwrite; unsupported atomic move503, no copy fallback. Final short transaction freshly checks identity/current exact edit/parent barriers/capacity before ACTIVE/receipt/audit/required intents. No DB locks/connections span long I/O. Commit-unknown final blobs stay private until reconciliation; failure does not erase possibly committed inventory. Successful reply lost requires original-key inspection/retry, not automatic POST/new-key replay. Upload progress100% means transmitted/committing, not complete until201/original successful receipt.

Per-request synchronous read scope pins the immutable blob and all substreams through Spring converter completion, including multipart tail, HEAD/304/416/error/disconnect. All unlink paths share the pin coordinator. Child-stream close does not release pin; request-finally closes all handles, then pin, then slot. Unsafe handle close retains deletion blocking and marks health DOWN. Logical deletion denies new pins, existing pinned reading can finish. No transaction spans copying. Soft PT30M budget/current proof checks occur after I/O returns, including read/skip/transferTo; not hard cancellation of blocked socket/disk, not instantaneous revocation or recall of emitted/proxy-buffered bytes.

Spring Framework7.0.9 Resource/ResourceRegion converters own GET Range/copying: ordinary200, valid single/multipart206; malformed/unsatisfiable/unknown-unit generally416 with bytes */N and an explicit empty body/Content-Length:0 adaptation. No application Range parser/custom error code. Framework limits include at most100 ranges and multi-range total<N. Explicit HEAD opens/authenticates metadata but reads no body, ignores Range, returns200/full size/Accept-Ranges; conditional If-None-Match may304. GET honors Range under If-Range only for the sole matching strong SHA ETag; weak/date/mismatch hides Range, returning full200. Binary headers include no-store/nosniff/X-Request-Id/safe UTF-8 disposition/content SHA strong ETag; no Last-Modified. Once handed to binary conversion, failures abort/rethrow and never append JSON, even before response committed. Pre-handoff errors remain ordinary JSON.

FILE_LIMIT_EXCEEDED413; FILE_CONTENT_INVALID422; IMAGE_NOT_DISPLAYABLE422; FILE_IN_USE409; FILE_UPLOAD_IN_PROGRESS409; FILE_TRANSFER_BUSY/FILE_STORAGE_UNAVAILABLE/FILE_TRANSFER_FAILED503; WORK_READ_ONLY409. No client-hash-mismatch or required-length/custom Range code. Proxy413/408/502/504 may not be JSON. Errors/logs contain stable codes/request references, not paths/body/file bytes/exception messages. Tomcat connection-timeout30s, threads200/queue100/connections256/accept100 are bounded-container defaults, not a whole-upload deadline. Exact proxy configuration and log privacy are in [operations](../../docs/operations/recovery.md).

Reconciliation follows suppression/retention first: surviving ACTIVE regular files must match store and size; explicit recovery FULL additionally streams SHA and verifies aggregate fileBytes, uses/unique cover/body image set. Default SIZE avoids startup-wide hashing. Mismatch503/DOWN/isolation, never repair size/hash/empty files to hide corruption. Only after inventory verification may intents/unowned generated-format part/final files older than PT24H be reclaimed, excluding active writer/pins; unknown paths/DB outage never authorize deletion. Cleanup PT15M/batch100 never expires UNUSED. Disabled onboarding is INACTIVE/UP; storage failure affects file readiness, not liveness.

## Permanent deletion, audit and recovery

DELETE `/works/{w}` with `{version,confirmed}` + work If-Match/key permits only never-published DRAFT under owner/project.work.draft.delete; true current-data purge/file intents, no independent ledger root. everPublished remains sticky after unpublish.

POST `/works/{w}/deletion-requests` with `{version,confirmed}` requires personal/project owner, work If-Match/key and initiating-login password evidence within15min; fixed7×86400s. Waiting/held/executing hides ordinary audiences including creator-only read and freezes mutations; managers retain governed read-only inspection. GET `.../current` gives management request/ETag. POST `.../{r}/cancel` `{version,requestVersion,confirmed}` + request If-Match restores exact preceding state/visibility until irreversible claim, even after due if unclaimed. PUT `/platform/works/{w}/deletion-requests/{r}/hold` `{version,requestVersion,held,reason,confirmed}` uses current formal platform admin/request If-Match; hold/unhold preserves original dueAt. Platform request/cancel use `.../interventions/deletion-requests[/{r}/cancel]` with context/reason and their own password evidence for request; no execute-now.

GET `/works/{w}/deletion-requests/current` stable management data is flat `{requestId,workId,requestedAt,dueAt,state,revision}`, revision a decimal string and ETag the request revision. No dynamic work version is embedded: cancel/hold separately inspect manager-readable frozen work detail for body.version. New deletion request201, cancel/hold200. ARCHIVED never permits RESTORE across an additional WAITING/HELD/EXECUTING deletion freeze.

Executor commits irreversible EXECUTING/audit before independent ledger I/O; append failure stays suppressed/retryable with same executionId, never cancellation. Ledger **format3** roots have kind/rootId/sequence/deletedAt/scopeVersion/auditId/executionId/ownerType. WORK requires ownerType PERSONAL/PROJECT; SERVER/PROJECT/PRINCIPAL_WORKS require null; scopeVersion1. No old append overload or format2 acceptance. WORK replay can construct accurate minimal tombstone even if no local work/request survives. PRINCIPAL_WORKS uses LASLOG principal UUID and trusted eligible/nonconflicted ACCOUNT_DELETED facts, not ordering-only watermarks. It purges only personal works. Parent PROJECT purge truly removes all descendant work rows/uses/consent/visitor data and queues every inventory file; no extra independent root/tombstone per descendant. Existing independent claims survive parent purge and finish original append facts.

Purge first persists FK-independent storeId/fileId/expected-size/hash deletion intents for all files including UNUSED/DELETING, then erases current domain rows. Physical unlink retries after commit/pins, not falsely reported complete. Tombstone holds only workId/ownerType/deletedAt/auditId. Two-calendar-year UTC minimum audits/consent/receipts contain no old title/summary/body/attachment snapshots; fingerprint expires24h, permanent key nonreuse survives. Routine edits do not mass-notify; publication/lifecycle/attribution/deletion notify personal owner/all project owners/direct parties as appropriate. Required audit/intent/receipt failure rolls back mutation; later notification delivery failure does not undo it. No named view/download analytics.

Unique startup sequence is independent ledger identity/format/prefix → trusted permanent markers/personal roots → latest prefix → shared retention/consent expiry → SIZE/FULL surviving inventory verification → intents/orphans → readiness. [Operations](../../docs/operations/recovery.md) defines stopped-application PG+entire-volume COMPLETE manifest backup and isolated FULL restore. Independent latest-ledger/WAL evidence is mandatory before release: mutually consistent rolled-back business+ledger cannot prove freshness, and green health is not restore authorization. Production provisioning, proxy/ACL/capacity/keys/maintenance-window inputs and the recovery objectives in [ADR-0005](../adr/0005-verify-backups-through-recovery-exercises.md) remain deployment acceptance, not claims from local fixtures.

## Typed configuration reference

All properties use `laslog.work`; values are startup-validated, not per-handler scattered constants. Storage root/id have no workstation defaults. JSON size cap applies only to JSON mutation routes, never raw uploads.

| Property suffix | Initial value / constraint |
|---|---|
| storage.root / storage.id | Existing absolute private directory / explicit UUID; LASLOG_WORK_STORAGE_ROOT / LASLOG_WORK_STORAGE_ID |
| files.max-total-bytes | 50000000; positive long below2000000000, ACTIVE including UNUSED |
| text.title-max-codepoints / summary-max-codepoints / body-max-codepoints | 128 / 2000 / 100000 |
| transfer.soft-timeout / buffer-bytes | PT30M / 65536 upload buffer; no custom download converter |
| upload.concurrent / per-actor-concurrent / download.concurrent | 4 / 2 / 8, nonblocking slots |
| storage.min-free-bytes | 1073741824; conservative full active declared-byte reservations |
| cleanup.interval / batch / orphan-grace | PT15M / 100 / PT24H; never UNUSED TTL |
| http.json-max-bytes / uses.batch-max | 1572864 / 100, not permanent file-count limits |
| images.header-max-bytes | 262144 bounded prefix |
| storage.verification-mode | SIZE ordinary startup; explicit FULL isolated restore |

