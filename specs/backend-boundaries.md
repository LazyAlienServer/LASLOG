# Backend boundaries and acceptance

[中文规范](zh-CN/engineering/backend-boundaries.md) · [Decision](zh-CN/adr/0040-guard-application-boundaries.md)

This is a modular monolith. Keep the Java 21, Spring Boot, MyBatis and PostgreSQL stack. The application and non-web host tool depend on core, not on each other or on integration tests. SSO owns credentials and identity. Browser, machine and host requests do not share authority.

| Owner | Data and decisions |
| --- | --- |
| identity | Local sessions, token custody, password evidence, SSO observations and synchronization generations. No business roles. |
| platform | Entry, invitations, membership, profiles, administrators, visitors, recovery, audit, notifications, retention and deletion coordination. |
| authorization | Capability catalog, fact evaluation and shared current-caller checks. The owning service still checks current resource permissions and limits. |
| server | Server rules, applications, entitlement sources, bans, reminders, deletion and the separate suppression ledger. |
| gateway | Machine identities, endpoints, bindings, connections, execution receipts and activity. Server eligibility is not physical execution. |
| project | Projects, visibility, ownership, memberships, fixed governance, progress and tasks. |
| work | Works, attribution, file references and access to work content. Storage inventory is not content authorization. |
| announcement | Drafts, revisions, pins, file links and acknowledgements. Reading a notification does not acknowledge an announcement. |
| poll | Polls, options, ballots, results, de-identification and closure. Check reading, voting and investigating separately. |
| bulletin | Common restricted text, attachment inspection and authorized numbered-page mechanics for announcements and polls. Each owner supplies and checks its own lifecycle filters. |
| storage | Shared physical file mechanics. Consumers own file authorization, reference SQL and business lifecycle. |
| storageadmin | Authorized, read-only storage administration. Neither file access nor physical storage ownership. |
| api, time, persistence, config | Protocol, cursors, deadlines, adapters and wiring, not business workflows. |

## Change one use case at a time

Keep HTTP handling at the edge, orchestrate transactions in application operations and extract policies where invariants merit it. Prefer owner contracts or consumer-defined ports to passing storage rows across domains. Do not wrap every mapper. A read composition calls authorized in-process queries, not internal HTTP or a second set of business rules. Batch only when visibility, snapshot, order, cursor and final expiry checks survive. Unavailable does not mean empty.

Record the original transaction propagation, external proof collection, locks in acquisition order, rechecks and failure exits first. Keep owner-specific ordering and sorted multi-target locks, including final checks inside the protected transaction. Domain writes, idempotency outcomes, required audit and durable notification intents succeed or fail together. External effects use their own acknowledgement protocol. Verify concurrency, expiration, denial and rollback on PostgreSQL and report skips. Compare SQL counts and service timings on equivalent inputs. Revert a slice as one change; append migrations only with a compatibility and rollback plan.

## Enforcement and inventory

With the [pinned SDK](../back-end/laslog-server/README.md), run `verifyModuleBoundaries verifyDomainBoundaries`. Both participate in Gradle check. The second uses JDK 21 jdeps on core, host and all three application production source sets. Outside configuration it freezes [domain directions](../back-end/laslog-server/gradle/domain-boundaries.txt) except targets api and time. A cross-owner Mapper or infrastructure dependency fails directly, including nested types. No entry in the directions file can override that check. Controllers also cannot depend on local persistence, direct JDBC, MyBatis or Spring transactions. SQL, reflection, method calls within approved directions, lock order and authorization still need separate review and behavioral tests.

Scoped END is also a persistence boundary inside the gateway domain. The same bytecode check rejects Mapper and infrastructure references across the scoped END package boundary; it does not add domain directions or inspect SQL. Scoped END obtains exact confirmed connection evidence from the login owner, retaining the native lock and re-read on creation. A claim keeps its existing authorization and arrival checks, then rechecks the connection version and evaluates link, account, observation and execution floor in the same target query as before. This evidence is not a grant. The claim remains one-shot, expires at the original bounds, and an executed receipt still requires exact physical closure evidence.

The existing onboarding, gateway, gateway login and scoped END switches are still required; there is no migration, new capability, or provider change.

At 941e0e6: 469 production Java sources (301 core, 166 application and 2 host), 60 MyBatis XML files and 87 migrations. Of 56 core Service files, 14 span at least 800 lines. This prioritizes inspection, not mechanical splitting. The original ceiling has 45 domain directions and 204 distinct persistence exceptions: 199 cross-owner dependencies and 6 controller dependencies with one overlap. These include signature types, not necessarily queries. EntryMapper and AuthorizationFactsMapper account for 56 and 51 cross-owner edges respectively.

## Coverage and open work

The counts in the comparisons below describe their own revisions. The checked-in direction table is the source of truth for allowed edges; cross-owner persistence and controller persistence have **no** exceptions. This is not a release sign-off.

The reference graph owns edges, not target authorization. Resource owners own visibility SQL for their reference projections. In particular, announcement and poll target and backlink reads use current owner checks; they do not reuse center browse or direct-management predicates as grants. Preserve the intended differences in effective state and redacted display. Publishing commits required reference and notice changes together. Completion history, private legacy evidence, ordered post images and credit consent remain with their exact owners.

V105 keeps the same suppression roots, lock order, transaction guards and retention policy. For each repeated purge step, one ordered manifest supplies both the checked owner list and the only table names allowed to execute. Catalog checks can reject an unknown owner but never supply a table name to the purge. Special cleanup stays explicit. Amend the owner's literal manifest, SQL or reviewed FK in an additive migration; do not patch rendered function definitions. See [ADR-0030](zh-CN/adr/0030-separate-server-suppression-database-from-business-restores.md).

The V104 receiver inventory contained 103 Flyway migrations (V1–V104, excluding V72). Its local compatibility checks covered a fresh PostgreSQL 18.4 install, a seeded V102 upgrade that blocked unresolved credits before continuing through V103 and V104, and the built core and its executable embedding. Post-image reads still require the exact live owner. That evidence does not verify a V105 ZIP, runtime image, or target-site authorization.

|Area|Evidence in this branch|Still needs verification or design|
|---|---|---|
|R01–02 · inventory and ownership|Production bytecode directions, data owners and baseline below|Follow allowed bidirectional contracts and SQL table reads separately. A permitted direction is not permission to call every method.|
|R03–04 · use cases and transactions|Gateway expiry, private retention and [native termination](#gateway-native-termination), role reads and commands, and cooldown waiver keep their owner transactions.|Keep login decision, target eligibility, physical end and replay separate. Extend race coverage when those flows change.|
|R05–06 · reads and authorization|Inbox, content, execution state, histories and gateway scopes retain ordered locks, page projections and final evidence checks; see also [gateway inventory sync measurements](#gateway-endpoint-inventory-synchronization).|Visitor grants and pending votes still need resource-level checks. Measure with mixed audiences; keep the original authorization deadline.|
|R07 · notifications and audit|Delivery retry, idempotent bulk insert and failed-batch isolation; disclosures recorded by platform audit|Verify recovery and delivery under sustained backlog. Never infer task completion from a read receipt.|
|R08 · overview|Home and personal actions recheck entry; the management overview requests only selected sections and separates platform and fixed server scope.|Navigation discovery and counts are not command authority. Task participation needs its own projection.|
|R09 · storage|Private local storage, bounded verification, previews, transfer budgets and authorized storage totals.|Exercise actual backup restore, capacity limits and target-environment alerting separately.|
|R10 · common rules|Keep existing versions, request errors, deadlines and idempotency semantics|No general transaction wrapper. Check replay, stale versions and redaction per command.|
|R11 · automation|Gradle module check and compiled domain gate; a gateway reference to the entry mapper is rejected even though gateway → platform is allowed|Neither check proves authorization, SQL efficiency, or absence of business cycles.|
|R12 · compatibility|The login cleanup, role split and cooldown batch do not change database shape or wire fields. Roll back each operation with its wiring and callers.|Before project or content migration, enumerate unclassified projects, effective permission gains/losses, creator/credit differences and file references. Do not guess assignments, reverse Flyway or use archived data as defaults.|

## Shared content boundaries

`ContentAccess` checks the current browser login, platform state, caller facts and applicable deadlines. It is neither a grant nor a replacement for owner locks and rechecks. Platform capability checks remain with the platform; identity does not call the authorization implementation. Bulletin state and priority, ballot disclosure and credit consent stay in their owners. Work credit detail can still record expiry and audit in the same locked transaction.

`InputText` shares neutral text validation and normalization. Owners still choose field semantics and limits; the server owner validates HTTPS links. Bulletin numbered paging shares its mechanism, not filters or lifecycle policy. Generic command checks preserve strong `If-Match` and body versions as separate conditions and keep the persisted fingerprint encoding. Each owner retains receipt and replay scope, cursor filters, audit and Outbox ordering.

`WorkAuthoring` keeps editing and publication with the work owner. `ProjectProfileQueries` serves profile reads; shared impact calculation does not decide project governance. `PollBallotCommands` handles ballot writes and `PollOperations` handles operation receipts inside the poll owner. `PlatformAccessTransition` keeps shared access-change effects in platform. Keep proof collection, ordered locks, re-reads and required writes in one protected flow; moving one step to another transaction can leave the final decision based on stale evidence.

Authorization reads identity and platform facts; platform operations consume current identity and authority evidence. Server supplies target eligibility and restrictions to gateway, and server and platform can consume confirmed gateway connection or execution evidence. These approved calls, including some in both directions, do not transfer ownership. A policy decision is not physical execution, and gateway evidence is not a business grant.

Announcement and poll consumers depend on `bulletin`; cross-feature scheduling uses named, bounded callbacks. Retention requires poll catch-up before cleanup, while periodic maintenance isolates failures. Keep `bulletin` and physical `storage` free of outgoing business dependencies. Review SQL joins, lock order and runtime wiring even for approved directions. To revert a slice, restore its Java callers and wiring, any affected SQL and cursor logic, and its direction table and route source locators together. Do not reverse migrations or change the wire representation to undo a code-only change.

## V104 bounded query comparison

Reference: `99e6776f14`. Same JDK 21, reviewed SDK, PostgreSQL 18.4 Alpine fixture on both runs: 12 projects, 1,200 tasks (near, far and no deadline), 128 bound task documents with one image each, 1,200 works and 1,800 work files. Five warmups, 21 serial samples; elapsed through the measured service or mapper call, including rollback for the activity transaction. Counts are MyBatis statement preparations, not all JDBC operations. These are local samples, not HTTP or capacity measurements.

| Measured path | MyBatis before → after | Median ms before → after | p95 ms before → after |
| --- | ---: | ---: | ---: |
| Restore proof, 128 documents | 408 → 24 | 277.876 → 60.039 | 336.953 → 83.506 |
| Activity audit and intents, 32 eligible recipients | 35 → 4 | 24.479 → 8.593 | 28.067 → 9.186 |
| Storage by bytes, 21 rows, one project | 1 → 1 | 3.572 → 2.472 | 6.302 → 5.930 |

Restore pages still check exact live owners, referenced image IDs and all retained usage. Post and completion owners retain their separate proof hooks. Activity keeps audit and all intents in the original transaction, writes recipients in order, rejects a short write and rechecks the exact recipient list. Scoped storage used `work_project` to read 100 instead of 1,200 work rows; its inventory join, authorization, keyset and tie order are unchanged. No migration or new dependency.

That comparison did not change the deadline candidate, catalogue, global storage sort or exact work lookup. With 108 already-recorded overdue notices, the deadline query's ordered index/lateral trial still took one SQL statement but regressed from 3.056/5.399 to 12.458/13.467 ms median/p95, so it was discarded. The catalogue used 20 statements for both one and 20 cards (baseline medians 24.553/24.844 ms), including locks and final authorization checks. At that baseline, the 21-row global storage sort took one statement (6.482 ms median) and exact-work lookup took one statement (1.984 ms median). Those timings do not measure the `storageadmin` query.

## Inbox service benchmark

Reference: 941e0e6. Use the recovery integration fixture with PostgreSQL 18.4 Alpine and successful bootstrap. Start with its delivered message, then deliver additional fresh audit-backed notification intents for that same recipient to reach 20 and 100. No reminder matches. For each size warm up five calls to PlatformNotificationService.list, then measure 21 serial calls through transaction completion. Count MyBatis StatementHandler.prepare calls per invocation (including authorization); the projection subset is reads against the inbox or reminders. Report sorted samples 11 and 20. Same SDK and JDK 21, isolated containers. This is not an HTTP, saturation or production measurement; JDBC outside MyBatis is not counted.

| Delivered | Projection SQL before → after | All MyBatis before → after | Median ms before → after | p95 ms before → after |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 2 → 1 | 11 → 10 | 10.039 → 8.733 | 12.921 → 11.568 |
| 20 | 21 → 1 | 30 → 10 | 17.319 → 8.677 | 18.221 → 10.626 |
| 100 | 101 → 1 | 110 → 10 | 47.394 → 8.904 | 52.686 → 9.768 |

A bounded recipient page now joins reminders by event and recipient. The existing body stays an array. Recipient checks, first-read time, retention and transaction guards remain independent of paging. Roll back frontend and backend together; no database migration is involved.

## Investigation ownership

Platform audit records announcement-history and poll investigations without a dependency from announcements to polls. The respective owners still authorize revision, file and ballot disclosure. Successful evidence and the platform event share one event ID and commit in the disclosure transaction. Failure is recorded independently after rollback. No changes to access rules, tables, retention or HTTP contracts. Revert the dependency manifest together with this slice.

## Bulletin centers

Announcement and poll centers apply distinct reader and direct-management predicates in one set projection per domain, then title search, ordering and numbered paging. The transaction pins the selected parents and content in order, repeats the authorized projection at the final time, and fails closed on a changed page; it also respects the caller’s session, profile and applicable expiry bounds. No per-scope fan-out, full bodies or ballot data. Announcement progress is aggregated for the selected managed page only; the protected roster and exact-revision summary require their own current manager check. Legacy scoped cursor contracts and commands remain independent. No schema or authorization capability change.

The center state filter uses each domain's effective lifecycle before counting and paging. Announcement priority uses the redacted projection, never a withdrawn row's former metadata. A console route requires a current platform or server management context, but its list and detail use the same individual domain authorization as the business routes. Project-only management remains on those business routes.

## Content list comparison

Same administrator login, 20 published platform announcements and 20 open decisions, two choices each and no existing ballots. MockMvc GET through the BFF includes session checks, authorization and serialization, not network time. Same environment, warm-up and sampling as the inbox. Counts include all intercepted MyBatis statement preparations. Median and p95 are milliseconds.

| Path | MyBatis before → after | Median before → after | p95 before → after |
| --- | ---: | ---: | ---: |
| /api/v1/polls | 37 → 18 | 30.689 → 26.538 | 37.865 → 30.244 |
| /api/v1/announcements | 37 → 18 | 26.111 → 22.551 | 29.314 → 30.829 |
| /api/v1/me/pending-decisions | 57 → 38 | 32.824 → 34.379 | 35.828 → 48.359 |

ID scans remain bounded at 1,001 candidates and can return an empty page with a continuation. Only selected rows feed version-bound text and option queries. Missing current revisions never fall back to unpublished drafts; withdrawn announcements disclose no text or revision. Poll options preserve per-poll positions. Missing versions fail closed. Pending decisions still check each current ballot, eligibility, bans and entitlement deadlines. Those queries are not claimed as eliminated. Project and server authorization costs are outside this sample. No data, API or permission changes; revert the slice together.

These observations do not establish a general latency improvement: pending decisions regressed at both quantiles and the announcement p95 increased. Recheck under representative load before drawing capacity conclusions.

## Project covers and pending decisions

Compared with dcf0229 on isolated PostgreSQL 18.4, the same member (not a platform administrator) owns one project with 20 published works, each with a cover. The 20 platform decisions have two options each and no ballots. MockMvc GET, 5 warm-ups and 21 timed calls; MyBatis statement preparation includes authorization, not every JDBC call. Do not compare absolute latency with the administrator sample above.

| List | MyBatis | Cover or ballot statements | Median (ms) | p95 (ms) |
|---|---|---|---|---|
| Project works | 34 → 15 | 20 → 1 | 31.039 → 24.989 | 45.853 → 27.837 |
| Pending decisions | 31 → 13 | 20 → 2 | 27.344 → 16.619 | 35.364 → 24.098 |

The cover lookup is confined to the authorized, locked page. The first ballot lookup is restricted to the current member and the bounded scan window. Eligibility is still checked per poll. An independent second read rejects a page if a returned decision now has a current ballot. Withdrawn and other members’ ballots do not suppress the item. No new storage or token format; revert the queries and mappers together. These measurements are local comparisons, not a production SLO.

## Aggregate and pending-decision measurements

T10/T09 comparison: `35de619a1e` → `b2fca07a72` / `2ed6addedc`. Same isolated PostgreSQL 18.4 Alpine fixture, Java 21 and verified SDK. MockMvc includes BFF authorization, request decoding and CSRF where applicable, response serialization and JSON decoding; no network. Five warmups and 21 serial samples per case; p50 and p95 are the 11th and 20th ordered times. Counts are MyBatis prepares, not all JDBC work.

**Fixture / 夹具:** projects / 项目 12 (private / 私有 6), servers / 服务器 6, assigned tasks / 已指派任务 6, works / 作品 96, files / 文件 96, published announcements / 已发布公告 8, surveys / 调查 8, open decisions / 开放决策 24 (platform, server and project / 平台、服务器及项目), project invitations / 项目邀请 6, owner proposals / 所有者提案 6, consent bundles / 同意邀请包 6, work-credit requests / 作品署名申请 12. Visitor cases include voting and read-only grants, expired and missing grants, two current ballots and one withdrawn ballot. Requests use 5 actions per group, all six search sections for `Station` with 3 hits per section plus one lookahead, 20 global storage rows by bytes plus one lookahead (route limit 50), and 3 pending decisions.

**Full Home correction / 完整首页修复.** `GET /api/v1/overview/home` with all sections and opt-in `ACTIONS` returned HTTP 500 at the baseline. Four work queries bypassed `singleReaderProof`, omitting the caller's `reader` binding and the `stateForReader` selection. Restoring that proof path yielded HTTP 200, with 204 MyBatis prepares and p50/p95 of 167.680/204.352 ms. There is no comparable successful baseline for Home.

| Successful request / 成功请求 | MyBatis prepares / 预备语句 前→后 | p50 / p95 ms 前→后 |
| --- | ---: | ---: |
| `/api/v1/me/action-items` · all six / 全部六类 | 73 → 73 | 81.112/93.167 → 59.007/82.613 |
| ↳ Project invitation / 项目邀请 | 22 → 22 | 21.910/24.379 → 16.467/19.609 |
| ↳ Owner proposal / 所有者提案 | 25 → 25 | 26.883/31.464 → 18.663/20.234 |
| ↳ Work credit / 作品署名 | 24 → 24 | 23.356/32.434 → 16.049/19.674 |
| ↳ Bundle consent / 邀请包同意 | 23 → 23 | 20.516/24.121 → 14.803/16.548 |
| ↳ Announcement acknowledgement / 公告确认 | 25 → 25 | 21.875/25.390 → 16.435/19.709 |
| ↳ Poll vote / 投票事项 | 34 → 34 | 26.663/31.150 → 21.968/29.858 |
| `/api/v1/overview/management` · all sections / 管理概览全部区块 | 71 → 71 | 72.309/77.901 → 53.009/64.925 |
| `POST /api/v1/overview/search` · global search / 全局搜索 | 81 → 81 | 70.192/77.897 → 57.947/75.514 |
| `/api/v1/admin/storage/summary` · storage summary / 存储摘要 | 11 → 11 | 14.446/19.757 → 10.839/13.287 |
| `/api/v1/admin/storage/resources` · global by bytes / 全局按字节排序 | 12 → 12 | 17.091/29.839 → 20.343/25.560 |
| `/api/v1/me/pending-decisions` · mixed visitor / 混合资格访客 | 482 → 333 | 238.470/257.187 → 145.480/170.012 |
| ↳ Read-only visitor / 只读访客 | 475 → 309 | 245.688/294.189 → 119.702/142.152 |
| ↳ Member / 正式成员 | 31 → 25 | 30.457/46.985 → 16.215/20.450 |

In that comparison, T09 removed a duplicate audience lookup only. The 1,001-candidate bound, cursor, current caller and role checks, visitor grants and expiry, bans and final current-ballot recheck remained; no ballot prefilter or index change. Selected mixed-visitor mapper invocations before→after: `VisitorMapper.domains` 216→152 and `scope` 92→60, `PollMapper.find` 108→76 and `currentPollIds` 2→2, `ProjectMapper.access` 10→6, `ServerMapper.shareScope` 13→8. Eligibility and owner rechecks still cost more in the visitor cases. Timing variation on the unchanged aggregate paths is not evidence of optimization. The storage rows predate the separate `storageadmin` query change; none of these samples establishes production latency or throughput.

### Current owner projections

- **Pending decisions and visitor servers.** The pending scan still uses the same 1,001-candidate window, ID cursor, open-decision predicate and final current-ballot recheck. Only the caller's current ballot excludes a decision; withdrawn or other callers' ballots do not. The initial pass batches raw grants and validates the owner registry once; final proof reads validate it independently and re-read current scope and grants. Neither pass caches authorization decisions. Reading and voting remain separate, and missing owner evidence is not an empty result. Server qualification batches keep the owner's lock order and recheck the eligible servers after projection.
- **Home and actions.** Work and announcement owners return only card fields, and management owners check whether an authorized link exists. The entry owner projects the same facts in one statement under the existing gate. Full Home with `ACTIONS` still observes entry four times, including the action read; standalone actions still observe it twice. Skip only the redundant local lookup of the already-qualified exact caller, not the independent authorization or deadline checks.
- **Search and recent audit.** The work owner hydrates the ordered candidate window with only the disclosable lead author and cover. In the four-candidate case, hydration went from two statements and three returned metadata rows to one statement and one row; candidate order and authorization stayed the same. The recent audit preview keeps the scope of the earlier T10 management read, not that of audit history or export. The driver still buffers up to the first 513 time-filtered metadata rows in one execute (`fetchSize=0`); mapping stops at five visible rows or the original scan and lookahead bound. No reduction in wire traffic was established. A fetch size of 64 would require nine executes for 513 restricted rows, so that alternative was not adopted.

Revert a query or fanout slice with its caller, owner mapper, SQL and wiring together. Keep cursor semantics and authorization checks; do not reverse migrations, replay business commands, or rewrite committed audit, Outbox or receipt records.

### Matched query measurements

`18d7881249` → `f086d204`, on isolated PostgreSQL 18.4 Alpine, Java 21 and the reviewed SDK. The primary MockMvc fixture has 12 projects, 6 servers, 96 works and 24 open decisions, with separate member, visitor and platform-admin requests. Times cover dispatch through JSON decoding, not network. Each case has five warmups and 21 serial timings; three separate traced requests count MyBatis prepares, not all JDBC work. Both primary runs include the same decoded `data` lookup. The supplemental envelope-only timings are not in this table.

| Request / 请求 | Prepares / 预备语句 before → after | p50/p95 ms before → after |
| --- | ---: | ---: |
| Home, all sections, no caller-created works / 完整首页，无本人创建作品 | 204 → 192 | 227.352/330.562 → 192.937/253.411 |
| Home, all sections, four caller-created works / 完整首页，本人创建四件作品 | 208 → 193 | 158.298/177.008 → 123.724/145.889 |
| Home `SERVERS`, mixed visitor / 首页服务器，混合资格访客 | 78 → 28 | 42.033/44.703 → 18.466/43.064 |
| Personal actions, six groups / 本人待办，六类 | 73 → 67 | 49.755/55.238 → 52.412/57.626 |
| Management, all sections / 管理概览，全部区块 | 71 → 68 | 57.779/67.611 → 59.743/63.492 |
| Global search, all six sections / 全站搜索，全部六类 | 81 → 74 | 67.481/78.798 → 62.233/71.186 |
| Pending decisions, mixed visitor / 待决投票，混合资格访客 | 333 → 150 | 154.707/188.558 → 67.577/87.122 |
| Pending decisions, read-only visitor / 待决投票，只读访客 | 309 → 136 | 135.842/147.396 → 57.564/75.197 |
| Pending decisions, member / 待决投票，正式成员 | 25 → 25 | 18.189/35.894 → 17.931/32.136 |

In the primary trace, mixed-visitor pending `VisitorMapper.domains` prepares fell 152 → 2 and `scope` fell 60 → 26, with one batched `scopes` prepare. Visitor Home `SERVERS` used 27 → 3 registry prepares. Full Home entry prepares fell 54 → 42; authorization, session and entry still account for 143 of its 192 prepares. Three work-list prepares were replaced by three `workspacePreview` prepares, not eliminated. These are prepared statements, not a count of removed authority checks. In that sample, the number of poll owner reads depended on the candidates visited in order. A missing broad-scope owner remains `503`, not a successful empty page.

The five focused BFF fixtures pair request-local prepare-count checks with response assertions for Home, personal actions, management, search and pending decisions. They check the expected items, visibility, scope, ordering and pagination where applicable, including mixed and read-only visitors. The larger trace is not a CI timing gate. Remeasure mixed-visitor pending first, then full actions and management: fewer statements did not lower all-actions latency or the management median. These samples do not establish production latency, capacity or release readiness.

### Pending decisions: check eligibility before loading descriptions

`GET /api/v1/me/pending-decisions` scans up to 1,001 candidates in ID order. It reads seven fields: the poll ID and version, scope kind, server and project IDs, and the two visitor flags. These fields identify what to check; they do not grant access. The poll owner checks current scope, state, version, deadline and visitor rules separately for reading and voting. Its nine-column query needs neither the title nor the description.

Only the polls on the returned page need full records. One batch fetches at most 100 matching ID and version pairs before the existing options query. This avoids fetching the same description once per option. A missing or changed version fails the request with `503` rather than silently shortening the page. The extra eligible poll used to detect a next page needs no description. An empty page skips the batch and can still carry a cursor if the scan limit was reached. The final check for the caller’s current ballot remains independent. If a selected poll reaches its deadline between filtering and the final pre-commit check, the request fails with `503 AUTHORIZATION_STATE_UNAVAILABLE` rather than returning an expired decision.

In a PostgreSQL 18.4 sample with 32 candidates, a page limit of three and 6,144 ASCII characters per description, a visitor eligible for two polls loaded 12,288 description characters instead of 196,608. A read-only visitor loaded none. The trade-off is one extra MyBatis prepare for a nonempty page (54 → 55 here), none for an empty one (46 → 46). These counts measure data read by the application, not bytes on the wire or a guaranteed latency improvement.

### Which Home reads can be shared?

In a separate member request for Home including `ACTIONS`, 178 MyBatis prepares ran in 23 Spring transactions. The four entry snapshots bracketed Home and its nested actions separately. A project with a type required the ordinary read to roll back and start again with current SSO evidence, before taking the login and project locks. Reusing the first result would bypass that ordering.

Compare the transaction, locks already held and the point of the check, not just the caller ID. For example, the identity list takes the same shared platform gate twice in one transaction. Only the second lock acquisition is redundant there. Reading the principal and profile again after loading the bindings still checks current authority. A request-wide cache would conflate those checks with the earlier ones.

## Storage boundary and recovery

Browser draft storage is a separate, non-authoritative boundary for existing work content, project profile text, announcement draft text and unopened poll draft editing. Only after the owning API confirms access and edit authority may the editor recover its single IndexedDB draft, keyed by this origin, the current issuer/account's LASLOG principal ID, resource type and resource ID. Ordinary readers and list titles use the server only. Lists annotate already readable rows without exposing draft content. Only editable content, its original server snapshot and version, relevant new work image blobs and their returned file IDs may be stored. Do not persist login claims, cookies, CSRF or operation proofs, contact data, ballots, authority results or intervention reasons. Device storage is not encrypted backup; expiry or quota/device failure must not appear as a successful local save.

A draft expires 30 days after its last local write; it is ignored and cleaned as the browser accesses the account's draft index. IndexedDB checks a generation in the same transaction as each write. Tabs announce changes without draft contents. A confirmed active logout clears only the current principal's drafts and invalidates outstanding writes in that transaction; a naturally expired login hides them without deleting them. Cloud saves are always explicit, with the owning API's strong version and required checks. Compare the original snapshot, local draft and latest server snapshot; merge independent field edits into a proposal, with explicit selection/editing for overlapping changes. Review does not issue a write. Retire only the exact local generation confirmed by a successful cloud save.

New inline work images are local until a manual text save uploads them through the existing private inventory API; linking verified IDs is part of the separately guarded work write. The editor processes one image at a time and selects a same-size quality-85 WebP only if it uses fewer bytes. Compare sizes, keep individual originals, or remove selected images without reordering the rest. Before committing the selection, all outputs must fit the owner's available image count, per-image budget, and remaining final-byte budget. The sum of unoptimized source files is not a quota. Adjustment over the byte budget is explicit; there is no enlargement, automatic downsize or animation conversion. APNG is accepted as PNG only after checking the bytes. Ordinary attachments are not optimized. New local images can use up to 50 MB per work draft and must also fit the remaining inventory. File-library, announcement and poll attachment workflows are unchanged.

Work readers can zoom, pan, reset and browse authorized displayed body images by button, keyboard, mouse or touch. The viewer fits long images and starts with a protected preview. It requests an original only on **Show original**, **Play animation** or an authorized download; closing or switching releases the original, and the reader restores focus. A hidden media denial triggers a fresh work-authority check: keep unrelated images only if the work remains readable, otherwise discard its protected blobs and cancel client requests. This does not forcibly end already-admitted server read leases. External image URLs are not fetched. A work image may be readable inline without being designated for download. The viewer's download action requires the current `DOWNLOAD_ATTACHMENT` purpose; removing that parameter never grants a reader attachment access to an inline-only file. Existing cover downloads and manager inventory paths retain their own access rules.

Shared `storage` owns the physical catalog and volume registration, paths, volume markers, the writer lock, durable writes, reader leases, transfer budgets, derivation and physical deletion. Announcements, polls, works and project media use this store without treating an inventory entry as proof of access. Each business owner retains its SQL for reference integrity, visible resources and file authorization. Dependencies point into storage from its consumers, never back to a business domain. The HTTP binary response handoff depends on neither work nor storage: `api → work` is removed and there is no `api → storage` dependency.

Recovery matches the volume marker to the registered store, with first registration permitted only for an empty active catalog. Only the recovery entry can open objects before readiness. Owner catalog checks, physical verification and required owner reference checks must all succeed before the store becomes ready. A mismatch or failed check leaves storage unavailable; never fabricate bytes or update a checksum to hide damage.

Committed deletion intents are the durable retry queue. A busy lease defers its intent without counting an I/O failure; actual I/O failures retain their retry records. Startup and scheduled orphan scans have a separate bounded budget even when the cleanup batch is one. Active catalog entries and queued deletions are not orphans. Scheduled poll reconciliation, attribution and announcement expiry, project-media expiry, file cleanup and storage sampling isolate failures so one failing operation does not prevent the others from being attempted. Startup recovery still fails closed.

- After suppression and retention, with writers stopped, read at most 256 active objects per file UUID window and 64 bodies and usage summaries per work UUID window. SIZE checks volume identity and file attributes without opening a content stream; FULL also streams SHA-256. Database page reads end before filesystem I/O. Validate byte totals, image metadata and exact inline references. Count a shared cover and inline file only once.
- Project media recovery checks both directions before allowing reads. It compares live image bindings with the current owner source, and checks project descriptions, task descriptions and completion notes, and stage and milestone descriptions without a matching live binding in pages of up to 64. A committed inline image whose entire inventory is missing blocks readiness; plain text and empty historical documents do not. Covers have no independent source to check, and deleting an uploader does not invalidate a retained project attachment. Post and project completion owners provide their own required check against their independently stored references.
- Each sweep resumes a staging/shard cursor with at most 64 directories, 4,096 directory entries and a five-second cooperative budget. Slow filesystem or database calls may overrun that budget. Directory changes are revisited on the next rotation; restart resets the cursor. Catalog membership and the final check under deletion claims use batches of up to 256 IDs. The 24-hour grace, deletion caps, active reader/writer protections and durable retry intents remain. An inventoried but unused attachment is not an orphan.
- Original file paths, database schema and per-domain upload limits are unchanged. The work, announcement and poll GET routes accept a `thumbnail` (480 px) or `preview` (1600 px). Only verified still images may fall back to the authorized source. Animation returns a static first frame or APNG poster marked `X-Image-Animated: true`. If the server confirms animation but cannot provide the still, `503 ANIMATED_PREVIEW_UNAVAILABLE` permits displaying an explicit Play option, not fetching the source. Play independently rechecks authorization. Unclassified animation never falls back to the source. Variants are disposable private companions, not independent inventory or grants. HEAD and retained announcement investigation do not accept variants. See [browser OpenAPI](api/openapi.json).
- Defaults are 32 total downloads, at most 24 originals/non-preview, and 8 total/4 ordinary downloads per human; uploads remain 4 total/2 per human. Only a real, ready derivative lease uses the reserved capacity. Original image fallback and every other original read remain ordinary. Busy transfers fail promptly rather than queue.
- The single local image worker queues at most 32 pending originals after commit or an authorized read. Its decode budget covers sources up to 20 MB, 17 megapixels and 8,192 px per side, with an eight-second cooperative deadline; these are not upload limits. Derivatives never enlarge the image and preserve transparency. Still-image derivatives are smaller-only; static animation previews can exceed the original byte count. APNG uses the default PNG image, whether that is the first animation frame or a separate poster. The [monitoring guide](../docs/operations/monitoring.md) describes aggregate-only sampling and its boundaries.
- Back up and verify originals, volume identity, inventory and deletion intents together; cache companions are not backup prerequisites. Stop the writer before removing disposable cache files or rolling back. Revert owner changes, API contract and runtime together; old binaries ignore companions, so discard them offline before rollback if space matters. Never remove original `.bin` files, the marker or the database inventory to recover a derivative. A local-volume check does not replace an isolated restore rehearsal.

### Storage administration

The physical originals sample groups by storage owner (`WORK`, `ANNOUNCEMENT`, `POLL`, `PROJECT_MEDIA`) and content classification (image or other/unclassified), at most eight buckets. `PROJECT_MEDIA` identifies physical project media, not an authorized resource row; the `PROJECT` resource is a rollup of current visible children, not a physical owner.

`storageadmin` houses the administration controller and authorized inventory queries, outside both `work` and physical `storage`. It uses the qualified current administrator login and protected snapshot. The global resource query assembles visible owner inventory and project rollups in a CTE, then applies one order and cursor across all kinds. Visibility precedes the page boundary; separate per-kind pages cannot preserve the global cut. A project filter still checks the exact parent, and an announcement draft still needs a current owner or delegated grant. This query reads metadata, not bodies or the filesystem. File drill-through still uses each owner's list and content authorization. Revert placement, query and cursor together with their direction entries and route source locators; the physical catalog and volume are not part of this rollback.

### Project media and restore (V99)

Project media uses the existing physical store, reader pins and deletion queue. The project or exact document owner authorizes and binds references in its own transaction. Work storage does not grant project access. Restore verifies both physical objects and their current owning documents before it enables reads; a missing owner or a reference mismatch fails closed. The V99 purge phase is anchored to the already-installed V98 manifest, deletes media before its bound owners, and queues exact physical deletion only under the verified project suppression context.

## Authorization subjects

Resource owners use AuthorizationSubjects for their caller and target projections, explicit readiness, ordered shared locks and active audience candidates. The MyBatis adapter implements this contract directly; no second persistence facade or request cache. A missing readiness projection is not a grant. sameAuthorization compares authorization state, not profile completeness. Locks, re-reads and decisions remain in the calling use case's transaction. The announcement domain still filters candidates using its own current scope and disclosure rules. No controller, certificate, claim, table or public response changes.

This historical slice removed 51 direct and signature-only cross-domain persistence references (203 → 152). Entry mapper, login row and controller references were handled by separate slices. The count is not a count of performance fixes.

## HTTP adapters

A browser controller composes the session reader and uses neutral request validation and response helpers, not a work superclass. It cannot take a persistence type, open a transaction, issue SQL or use another controller as a library. Scoped advice maps session and authorization-state failures only for opted-in controllers and does not rewrite a response after binary handoff. Preserve exact Origin and CSRF checks, validation, strong ETags and `If-Match` where the route requires them. Bulletin filters and intervention payloads stay with their owners. Runtime configuration wires adapters; it does not run a use case. The compiled gate recognizes controllers by annotation or name.

- ReadSsoReconciliationStatus uses fresh SSO qualification, a locked current login with its epoch pinned, then the platform gate, current administrator and shared profile/readiness checks. The response stays aggregate-only and non-cacheable.
- ScopedAvatarQuery performs thumbnail selection inside the work or poll owner’s authorized callback. A visible work does not make unrelated profiles visible. Named voter avatars require closed voting and a current ballot. The transport retains the original budget, deadlines and release lifecycle.
- Server links, recovery operations and audit entries, and announcement drafts are business records. Mapper XML and service results use the same field order and names. GatewayJson keeps duplicate-key rejection, strict UTF-8, a single JSON object and the 32 KiB limit. Individual protocols still validate their exact shapes.

## Delivery and retry boundaries (development V89)

- The outbox still uses one REQUIRES_NEW transaction per locked window (1–100 intents). Bulk inbox writes preserve the existing identity, read time and retention anchor on exact replay. A mismatched kind or timestamp never overwrites an existing inbox row. Acknowledgement and expiry anchoring commit with delivery. Claim locks precede the savepoint; rollback to it cannot give another worker a rejected row.
- Only invalid kinds, future event times, inbox mismatches and confirmed check or length violations on the inbox write allow subdivision. An isolated repeated failure delays that intent from 30 seconds up to an hour. Acknowledgement errors, connectivity and unknown failures roll back all groups, including retry evidence. Pending rows retain the parent audit. Diagnostics are aggregate-only; successful delivery clears the retry fields. Source grouping is shared with inbox filters.
- V89 adds fields and a constraint to the existing table. Quiesce the worker and take paired backups before migration. An older worker cannot honor delayed rows. Do not pair the RC4 inventory checker with a V89 JAR, drop columns in place, or restart the old worker on outstanding delayed rows. Fix forward or use the normal paired restore procedure. This is not a release upgrade claim.
- WhitelistInbox owns the preference and immediate-delivery interaction. It joins the existing eligibility transaction and retains its lock order, receipt, audit and final deadline checks. WhitelistReminderService no longer imports notification or entry persistence types. At the V89 checkpoint, the guard listed 50 directions and 144 remaining persistence exceptions.

Against 83ea5fa, isolated PostgreSQL 18.4, one recipient, fresh pending intents, 5 warm-ups and 21 measured calls per size. The fixture reset is outside the timed service call. Statement counts are MyBatis prepares, not total round trips; timings include JDBC savepoints. The single-notice path regressed. Measure the production batch distribution before tuning or claiming a throughput gain.

| Intents | Statements | P50 ms | P95 ms |
|---:|---:|---:|---:|
| 1 | 4 → 3 | 3.041 → 4.038 | 3.610 → 5.446 |
| 20 | 61 → 3 | 31.592 → 6.746 | 37.368 → 8.047 |
| 100 | 301 → 3 | 134.748 → 54.198 | 157.124 → 58.480 |

## Live activity reads (development V90)

V90 appends character columns to the live-presence view without changing cleanup, heartbeat evidence, or the people-only sampler interface. Roster pages and population share fresh, credential-matched observations. Profile disclosure stays with the profile owner; it batches current labels and does not return hidden profiles. Server participation locks and rechecks member directory candidates in the original name/ID order before falling back to archived-server authority. Visitor proofs remain individual.

Against 9a205a72, isolated PostgreSQL 18.4, active servers, one initialized member, no live players, 4 warm-ups and 21 timed MockMvc calls per size, always 1 → 20 → 100 servers. Counts are MyBatis prepares, not total round trips. One-server median and p95 regressed. The sample was small and one server always ran first; this does not isolate causes or predict production throughput.

| Servers | Statements (server locks) | P50 ms | P95 ms |
|---:|---:|---:|---:|
| 1 | 16 (2) → 16 (2) | 15.138 → 15.543 | 88.817 → 180.844 |
| 20 | 54 (40) → 16 (2) | 32.374 → 15.484 | 35.337 → 23.257 |
| 100 | 214 (200) → 16 (2) | 101.167 → 17.504 | 110.364 → 22.159 |

A separate warm SQL probe compared V87 and V90 on the same isolated PostgreSQL 18.4 database with one server. Each fixture used 20 warm-up pairs and 101 timed pairs, alternating which version ran first. Other worktrees could share host resources. The probe timed SQL inside PostgreSQL, not JDBC, application authorization, or HTTP.

| One-server fixture | V87 population p50 / p95 (ms) | V90 population p50 / p95 (ms) |
|---|---:|---:|
| No reporters (original fixture) | 0.769 / 1.253 | 0.692 / 1.024 |
| Fresh reporter, no arrivals | 0.735 / 1.244 | 0.774 / 1.218 |
| 512 fresh characters | 9.374 / 17.081 | 10.747 / 17.226 |
| Same 512 arrivals at the 90-second cutoff | 7.537 / 9.668 | 7.283 / 10.219 |

With no reporters, the lock-pair p50/p95 was 0.169/0.243 → 0.168/0.270 ms. With 512 fresh characters, the paired median population query took 1.352 ms longer in V90. At the stale cutoff both plans scanned all 512 arrivals but counted none. The original one-server HTTP p95 remains 88.817 → 180.844 ms; the warm SQL probe did not reproduce or explain that regression.

## Project progress and tasks

[Progress and task contracts](project-tasks.md) keep commands and page projections inside the project owner. The qualified SSO observation, initiating login, platform gate and caller profile precede the shared project-key and exclusive project-row locks. The fixed project authority proof remains current through audit, required outbox and receipt commit. Closing membership cuts outstanding assignments under the same project lock, including non-HTTP lifecycle flows. The project is the write-serialization root for task caps, ordering and dependency traversal; weak links never become execution requirements. Scoped project deletion purges tasks and owned children under its existing verified suppression root.

List count and page rows share an authorized statement snapshot. The owner-local gallery projection receives only the already-locked authorized project page; it does not inspect arbitrary client IDs or query individual projects. The only persisted completion facts are task state and its current completion evidence. Status and aggregate progress do not drive each other.

## Publishing a business notice

A domain decides whether an event requires a notice, determines its recipients under the existing authorization and locks, and selects a fixed kind. Use `NotificationPublisher` to write an intent, or `PlatformJournal` when the same use case also appends audit evidence. Neither contract starts a transaction or makes an HTTP call. Append audit before dependent intents. A required single insert must write one row. Zero is not a delivery receipt; project and work deletion replay accept it only after verifying the exact existing intent.

`MentionNoticePublisher` runs in the owning publication transaction; configuration only supplies the binding. The owner retains current recipient checks and rechecks. An empty audience writes no mention Outbox batch. Otherwise write ordered intents in one batch and require the exact recipient count. A short write rolls back publication and its required audit and intents, not just the batch. This adds no subscription policy or synchronous delivery; the Outbox carries only display-safe values.

An earlier narrow-contract slice migrated thirteen callers and removed eleven persistence exceptions (133 remained at that checkpoint), not eleven endpoints.

### Mention publication comparison

The same real PostgreSQL publication test counted mention Outbox insert statements separately from all MyBatis statement preparations, which include ordinary publication. This is a fixture comparison, not an HTTP latency or capacity measurement.

| Eligible recipients | Mention Outbox inserts before → after | Total MyBatis prepares before → after |
| ---: | ---: | ---: |
| 0 | 0 → 0 | 29 → 29 |
| 1 | 1 → 1 | 38 → 38 |
| 8 | 8 → 1 | 45 → 38 |
| 32 | 32 → 1 | 69 → 38 |

### Bounded lifecycle fanout

Poll close, extension and automatic closure page current, identified voters in UUID order (up to 256 per batch); withdrawn ballots do not enter that audience. Poll open/cancel and announcement publication page active candidates (up to 100) and keep the current owner audience checks and separate intervention rules. Opening a poll still checks eligibility. A short or duplicate write rolls back the originating change, required audit and all its intents; retry does not duplicate recipient intents. A later inbox delivery failure does not roll back a committed command.

In isolated PostgreSQL, automatic closure for 0/1/20/100/257 exact recipients used **8/9/28/108/265 → 8/9/9/9/11** MyBatis prepares; Outbox prepares were **0/1/20/100/257 → 0/1/1/1/2**. Announcement publication to 106 authorized recipients used **247 → 37** total and **106 → 2** Outbox prepares. The checks cover mixed and denied audiences, current versus withdrawn ballots, scoped or expired authority, and retry after whole-transaction rollback. These counts are not inbox delivery or throughput measurements.

## Login facts inside a business transaction

Use SessionTokenCustody.withCurrentLogin or BrowserLoginAuthority for the selected browser operation. LoginFacts exposes only login ID, process generation, issuer, subject and the earlier of idle and absolute expiry. The session row implements the view directly. The identity package retains session management, SSO session references, browser bindings and password evidence. Logging the backing row redacts its fields. This is a compile-time dependency boundary, not an authorization decision or serialized token.

Do not cache the view or use it to enter another transaction. The session owner still locks and checks the active login and rechecks invalidation and both deadlines after the callback. SSO observation, password, visitor and resource deadlines may be earlier. Domain checks, lock order, login generation pinning and rollback stay in the invoking flow. This historical slice removed 34 mapper references, including inferred callback signatures, with 99 exceptions left at that checkpoint.

For a persisted scoped-end request, capture the initiating login against the stored issuer and subject. No session row or digest crosses into the gateway. A missing or mismatched owner is an authority loss. The non-locking snapshot is not proof: after pinning SSO, the claim must still lock the login, validate the machine and recheck the recorded generation, authority and target.

## Entitlement extension history

EntitlementGovernanceService retains transaction and authorization order for the holder and the reviewer. EntitlementDetails builds the authorized detail and extension views. The latest 100 extensions in descending revision order now include the retention metadata from business_text_fields in the same query. A left join preserves system renewal markers excluded from human-text retention. Reuse the invitation attribution already read for the detail; independent conditional writes still compute and check their own current representation.

During one invocation the retention projection intersects the time ranges of the decisions already used. The earliest still-visible deadline is exclusive; the latest already-hidden deadline and invocation start form the inclusive lower bound. A crossed boundary fails the entire read, including when time moves back across a prior decision. No cross-request caching, schema or wire change. Revert the read model, mapping and retention projection together; no data reversal.

Compared with fc0b5e2 on isolated PostgreSQL 18.4, one member reading their own direct grant after consecutive extensions. Five warm-ups and 21 serial timings per size, including authorization and transaction completion, excluding setup. Counts cover MyBatis statement preparation, not the number of SQL functions evaluated or all JDBC traffic. The small one-row sample has a higher p95. These samples are not production capacity estimates.

| Extensions | MyBatis prepares | p50 (ms) | p95 (ms) |
| ---: | ---: | ---: | ---: |
| 1 | 13 → 12 | 12.860 → 10.756 | 14.821 → 16.742 |
| 20 | 32 → 12 | 46.518 → 12.090 | 50.447 → 13.326 |
| 100 | 112 → 12 | 167.841 → 10.535 | 182.069 → 11.482 |

## Platform authority in existing transactions

A background or gateway operation that only needs the shared or exclusive authority lock depends on `PlatformGate`. Browser operations use `BrowserGate` when they must also bind the initiating login's generation and service epoch. A command that needs both browser authority and the audit/outbox journal accepts `PlatformMutation`. Journal-only and notification-only collaborators still receive their narrower contracts.

These capabilities neither start transactions nor choose when to lock, refresh SSO state or authorize a resource. The existing mapper still issues the same locking reads and conditional login update, in the order chosen by the use case. A rejected command still records its failure in the existing separate transaction where required. The 27 removed cross-domain exceptions cover these cases only. Gateway membership, security and invitation readers that still use entry records require a separate data-ownership change.

The gateway's account observation reads only issuer and subject. It still checks the current link, issuer, subject, terminal and suspension state through the existing eligibility query before confirming. This removes one additional binding-adapter exception; inferring a Java local variable's type did not remove its bytecode dependency.

## Reading historical text as a page

Each owning service still selects and authorizes its rows. The platform supplies visibility metadata by record ID, within the existing transaction. The ban history, appeal history and queue, server lifecycle and deletion history queries fetch that metadata once per non-empty page (at most 100 records). A single detail or write precondition uses the same visibility rules. An empty result does not issue a metadata query. No business text or authorization decision is cached.

The appeal queue still locks and reconciles each ban in order, rereads the queue, excludes the reviewer's own submissions and rechecks the review permission. Read visibility still fails closed if a deadline or clock reversal invalidates the observed window. Do not infer a constant query count for the entire review queue.

Isolated PostgreSQL 18.4: one member reads their own lifted bans for one server, including authorization and transaction completion. Five warm-ups and 21 sequential samples per size, setup excluded. Counts refer to MyBatis statement preparations, not server-side SQL function invocations, network round trips or production capacity.

| Bans | Metadata reads | All prepares | P50 (ms) | P95 (ms) |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 1 → 1 | 14 → 14 | 12.775 → 13.575 | 15.078 → 16.196 |
| 20 | 20 → 1 | 33 → 14 | 48.934 → 14.664 | 54.683 → 15.958 |
| 100 | 100 → 1 | 113 → 14 | 193.663 → 21.741 | 200.102 → 24.617 |

The one-record sample has higher median and p95 latency at the same statement count. This change targets repeated work across multiple records, not a speedup at every size.

## Physical execution observations

Only the gateway execution query reads the command ledger. Select the exact scope (ban, server, gateway, principal, or principal on one server) after the owner's authorization checks. A server-scoped subject observation includes that person's global commands, not another person's or another server's targeted commands. Unknown pending ownership still prevents a definite subject result. A restriction that already committed may report pending; missing attribution must not undo it. Cumulative counts neither grant entry nor prove a specific operation physically succeeded.

## Authority revisions and assignment notifications

Lifecycle and purge operations that serialize a versioned authority change require the initialized flag and revision under FOR UPDATE, not an unversioned read. Advancing that revision still requires an initialized gate, and the owning service keeps its original affected-row checks. Administrator assignment notifications read only the IDs from the same set of administrator records, including historical ones. This is an event audience, never authority to manage or inspect a resource. Pre-change snapshots, final profile comparisons and recovery decisions still read the full facts.

## Content hosted by projects

Announcements and polls use the same project audience decision. A member path can admit the parent directly. A visitor path still requires child admission, a current grant and its own recheck. Being able to read a poll does not give a vote: member voting reads the current active participation again. Announcement delegation and explicit platform intervention remain distinct. The shared parent query reads suspension, deletion, version and admission under FOR SHARE; assigning a grant still takes the original exclusive lock. Work authority returns only project identity, versions and support expiry to explanations, keeping the complete original evidence for project-side equality checks.

## Gateway identity and server authority

Server ownership supplies the scope, current assignment, stored ban facts and ordered whitelist support. Admission still evaluates expiry at the original clock sample and rechecks the same evidence. The ordered source record representation is part of the existing fingerprint. Gateway self reads lock every non-suppressed scoped row, including archived rows, in PostgreSQL UUID order before returning active IDs only. An empty scope skips the batch. Scope mutation still checks active IDs under its original locks.

Isolated PostgreSQL 18.4, gateway self service with an authenticated proof, five warmups then 21 calls per size (nearest-rank ms). Counts are MyBatis prepared statements including authorization, not every driver interaction. The single-server median increased by 0.048 ms. This is a local comparative sample, not an HTTP latency guarantee.

|Servers|Statements|P50 ms|P95 ms|
|---:|---:|---:|---:|
|1|5 → 5|3.897 → 3.945|4.820 → 4.397|
|20|24 → 5|14.143 → 3.879|16.113 → 5.334|
|100|104 → 5|51.587 → 5.133|57.457 → 6.140|

## Gateway endpoint inventory synchronization

Full inventory sync still uses the exclusive platform gate and gateway row lock, compares the inventory revision before writing, and revalidates the machine proof after the work. The returned snapshot includes absent names and nullable bindings; it must contain every previous name with the same binding, and its present name/address/port tuples must match the request. Both checks run before commit. A stale sync waiting behind a binding is rejected; if a required update changes an existing binding, the entire sync rolls back. The 100 retained-name and request-item limits, endpoint identity, and revision rules are unchanged.

Before (`705284e2c9`) and after, the same fixture used PostgreSQL 18.4 Alpine, JDK 21, and an authenticated proof. At 1/20/100 retained names, 1/15/75 were present and 1/10/50 were bound; there were no admitted connections. The unchanged case repeats the current report. Mixed calls alternate an address change at size 1; at 20 and 100, one quarter each change address, disappear, reappear, or stay unchanged. There are no new names in the timed calls. Each case ran five warmups and 21 serial samples. Times cover the service call through commit, not HTTP. Counts are MyBatis prepares on that thread (including in-transaction authorization), not all driver traffic or trigger work. The runs were sequential, not interleaved; host load was not controlled, so latency is a local comparison, not a throughput or production claim.

| Retained names | Report | Prepares before → after | P50 ms before → after | P95 ms before → after |
| ---: | --- | ---: | ---: | ---: |
| 1 | Unchanged | 9 → 8 | 11.443 → 8.901 | 12.933 → 11.784 |
| 1 | Mixed | 11 → 10 | 12.572 → 9.760 | 16.432 → 15.219 |
| 20 | Unchanged | 28 → 8 | 24.768 → 8.687 | 28.311 → 10.033 |
| 20 | Mixed | 44 → 24 | 40.894 → 28.229 | 48.305 → 32.822 |
| 100 | Unchanged | 108 → 8 | 95.758 → 10.068 | 111.187 → 15.225 |
| 100 | Mixed | 184 → 84 | 217.345 → 76.868 | 248.379 → 117.791 |

## Current gate and entry boundary

The original 204 implementation exceptions were removed. Approved directions can still include two-way owner contracts; they are not persistence exceptions. The gate does not prove the absence of business cycles or certify that every service has been decomposed.

Entry owns the issuer/subject mapping, profile, readiness and suppression. Browser commands retain the same login epoch, gate, profile locks and final authorization checks. A membership grant receives only invitation ID, issuer ID and kind. It checks redemption and the original seal in the invitation transaction, not the token, digest, or contact fields. Deferred activation follows the same contract. Neither a read model nor a dashboard response grants a capability.

## Gateway login cleanup

The maintenance scheduler calls `GatewayLoginCleanup` directly. Machine END and closure reads call `GatewayNativeTermination` instead of going through the login service. Scoped END reads exact connection evidence from the login owner's `ScopedEndTargets`; the remaining package-local termination logic still enforces the shared terminal-record invariant. These internal entry points do not add routes or change provider requirements.

Online login and background cleanup share the end-of-business-records invariant, not a transaction across requests. Each expiry or private-data candidate runs under the platform shared gate and then the native row lock in a separate transaction. A candidate that ended while waiting is not expired a second time. After 90 days private data can be erased in dependency order, with terminal evidence and replay fences retained. Receipt and challenge expiry remain a separate bounded transaction. A business end is not a physical-close signal.

## Gateway native termination

Machine connection END, native END and physical closure reads are separate from login decisions and registration. END still checks the current gateway credential under the platform gate before taking the operation key and native row locks. Native termination and its receipt commit together; replays keep the original timestamp and fingerprint rules, and expiry does not make a tombstoned key reusable. The normal connection END does not record physical closure. Native END accepts only exact closure evidence for that gateway and handle. The eligible legacy retry is checked in a later transaction; its failure cannot roll back native termination or make a replay create another retry window.

These routes still require the existing gateway and gateway login configuration. No database or HTTP contract upgrade is required.

## Role governance

Role lists, details, candidate searches and the capability catalog are query operations. They keep the same cursor binding, filtered audience, batched capabilities and final scope check. A target search requires a mutable project even though the request itself is read-only. Role and assignment changes run under the existing idempotency key, project lock and version checks. Browser identity, SSO observations, delegated permissions and deadlines are checked by the same project role authority. Only the write operation records changes, audit and delivery intents. Platform intervention remains a different use case.

## Waiving application cooldowns

The authority, target, current revision, password evidence, ordered impact, exact source checks and audit remain in the same transaction as the waiver and notifications. The confirmation covers only the inspected source IDs, not future sources with equal timestamps. Over 100 sources fails closed. A partial insert rolls back the waiver and all preceding rows. Write up to 20 per statement in the same order. At 100 sources, one large statement took 67.334 ms median vs 25.849 ms for five batches. Two-source p95 rose from 18.538 to 22.508 ms. Do not extrapolate from this fixture to production latency.

Reference 186a4c2d, isolated PostgreSQL 18.4. Duplicate a withdrawn history row with new IDs outside the timed call. Five warmups, 21 calls per size. Count MyBatis statements during the end command including commit-time validation (database trigger work contributes to timing, not statement counts).

|Sources|Statements|P50 ms|P95 ms|
|---:|---:|---:|---:|
|1|27 → 27|18.052 → 18.214|20.623 → 20.246|
|2|28 → 27|16.852 → 16.962|18.538 → 22.508|
|20|46 → 27|25.397 → 18.446|27.755 → 20.550|
|100|126 → 31|61.587 → 25.849|65.873 → 29.256|

## Personal credit pages

Against 8cc8299 on isolated PostgreSQL 18.4, an ordinary member has one pending authorship request and one current contributor credit on each of 100 personal works. Same authenticated MockMvc GET for /me/work-attribution-requests and /me/work-attributions, four warm-ups and 21 serial timings per limit. Counts are MyBatis prepares, not every JDBC statement. Full work reads fell from one per returned item to zero. Only owner kind and ID are joined. The one-credit median was slightly higher; these are local samples, not production capacity estimates.

Both pages still select by the current principal even when the caller supplies a work ID. Keep the type or request-state filter, ID tie-breaker, original cursor and deadline checks including the extra pending row. No title, description or new permissions. Revert the mapper, XML and application changes together; no schema migration.

| Page | Limit | Statements | p50 ms | p95 ms |
|---|---:|---:|---:|---:|
|Requests|1|11 → 10|12.822 → 12.593|16.048 → 14.696|
|Requests|20|30 → 10|21.685 → 12.228|24.734 → 15.094|
|Requests|100|110 → 10|53.249 → 12.567|57.487 → 16.796|
|Credits|1|11 → 10|9.962 → 10.047|16.761 → 11.892|
|Credits|20|30 → 10|17.538 → 9.782|18.821 → 10.940|
|Credits|100|110 → 10|49.821 → 10.124|58.110 → 11.612|

## Project task deadline reminder batches

On isolated PostgreSQL 18.4 at V98, `ProjectTaskAlertsIntegrationTest` counted MyBatis `StatementHandler.prepare` calls inside `runBatch` for 1, 20 and 100 eligible notices. The path includes the platform gate, candidate query, batched receipts, SYSTEM audit, Outbox insert, inbox insert with retention anchors, and Outbox acknowledgement.

| Notices | Initial per-notice design (derived `2 + 6 × n`) | Batched prepares (measured) |
| ---: | ---: | ---: |
| 1 | 8 | 7 |
| 20 | 122 | 7 |
| 100 | 602 | 7 |

The initial design was not benchmarked and V95 had no deadline scheduler. These counts do not measure row scans, triggers, locks, latency or production throughput. The query bounds task deadlines before joining assignments; overdue creators are checked separately and deduplicated. A missing write or phase boundary crossing rolls back the source transaction. Whitelist reminders are unchanged.

## Single-server appeal review queue

The GET keeps its existing transaction, both queue reads, per-ban locks in submission order, own-appeal exclusion after the limit and final authorization check. `ServerRulesAcceptanceIntegrationTest.reviewQueueExpiryWinsWaitingReviewAndCommitsExactlyOnce` drives the GET and a review in separate transactions, with the clock crossing expiry while each waits on its existing lock. It checks that the GET does not disclose the stale appeal, the review reports `MOOT` rather than recording a rejection, and the ban and appeal revisions, audit events and required Outbox intents advance exactly once.

An **unadopted** SQL trial (`feb7bf807c`, against `93fa7d4e72`) narrowed the first queue read to ban IDs and moved own-appeal exclusion into a derived query after the limit. A scoped reviewer and synthetic accounts used the same service fixture on isolated PostgreSQL 18.4 Alpine and JDK 21, with three warm-ups and nine serial samples per size. Counts came from a separate invocation; the comparison did not time HTTP or individual SQL statements.

| Submitted candidates | SELECT prepares (ban row locks), unchanged | Median ms baseline → trial |
|---:|---:|---:|
| 1 | 17 (1) | 29.420 → 31.250 |
| 20 | 36 (20) | 48.536 → 46.891 |
| 100 | 116 (100) | 111.361 → 190.276 |

Each stable sample still needed two non-SELECT prepares. In the 100-candidate case the observed ranges did not overlap (94.257–132.945 vs. 161.625–237.944 ms). The three-candidate mixed fixture (visible, own and exactly due) kept 24 SELECT prepares, including three ban locks, and 14 non-SELECT prepares; the one timing per revision was 50.899 → 62.073 ms. The trial changed projection width and query shape, not lock count. It retained no execution plans or per-stage timings, so the latency difference cannot be attributed to either query or the lock path. Neither experimental query is part of the retained implementation.
