# Parallel-session delivery plan

- Prepared: 2026-11-04. [中文](zh-CN/session-delivery-plan.md).
- Status: allocation and copyable task instructions; no implementation session has been launched by this document.
- Expanded after the time-recovery design discussion: [current completed/partial/missing inventory](project-status-and-backlog.md). This version adds E and concrete later-wave task prompts;the earlier four-role allocation is superseded by section 8.
- Sources: current repository `AGENTS.md`, [delivery plan](v1-design-delivery-plan.md), [W01–W18 dependencies](v1-final-implementation-plan.md), [endpoint contract](gateway-endpoints-contract.md), [manual acceptance guide](local-vc-management-test.md). Dated implementation evidence supersedes older progress snapshots. A requirement is not proof of an implemented endpoint.

## 1. Remaining work

| Track | Current gap | Scheduling |
| --- | --- | --- |
| A — gateway UI | Registration/discovery/binding exist; credential rotation/revocation forms are missing | First wave; existing API consumer |
| B — Minecraft connections | Machine lifecycle exists; human own/scoped listing, detail and explicit disconnect are missing | First wave; freeze authority/API contract first |
| C — provider/compatibility | Only exact experimental native-P + original LimboAPI + protocol758 verified; cold Paper/Via keepalive failure unresolved | First wave; isolated plugin work |
| D — application distribution | Complete website backend requires opt-in BFF build/classifier; ordinary JAR is staged foundation | First wave; exclusive LASLOG build ownership |
| E — time reliability | Runtime clock fault recovered by restart;shared failure/invalidation/controlled recovery remains unimplemented | First wave E1 contract/implementation;E2 automatic policy separately gated |
| I — integration | Real-user confirmation, whitelist, usable gameplay and live governance acceptance remain | Coordinator plus actual users |
| Discovery/investigation | Known-principal selection, authorization-filtered paging and restricted investigation incomplete | Subsequent consumer-led slices |
| W12–W16 | Project governance/roles/visibility, files, works, announcements and polls absent | Second wave; dependency gates in section 6 |
| W17–W18 | Whole-domain lifecycle/restore/latestness, observability and release acceptance incomplete | Integrate each domain, then full-system acceptance |
| Login duration | Local idle30min/absolute8h are configuration, not settled remember-me policy | User decision before persistence implementation |
| Q — offline retry window | Read/clear exists;eligible native-failure-driven opening/retrigger contract and writer are not complete | Q1 decision gate,then Q2 backend/plugin integration |

A–E can progress concurrently with isolated builds and disjoint source ownership. Freeze E1's shared time contract early so B/new domains can consume it rather than inventing additional latches. B's human API needs its own authority contract gate;C may deliver a demonstrated unsupported seam rather than a false support claim. Neither blocks A.

Current baseline is V45 / `w09-a1` /47 capabilities. Previous results (686 ordinary backend,107 selected EntryBff,109 plugin,166 frontend unit/171 browser and7 configured native scenarios/104 checks) remain historical evidence, not new tests of these tasks. Complete V1 is still open.

## 2. Baseline and execution rules

1. LASLOG and LASVCPlugin are separate repositories. The user requested versioned active-source baselines on2026-11-04. Inspect both statuses before allocation:if the intended source is committed and the trees are clean,use the reviewed current commits for independent branches/worktrees and record both hashes. If meaningful dirty/untracked work exists,a HEAD-only worktree omits it;provide a reviewed complete source snapshot with intended deletions,untracked sources/tests/docs,status and path/hash manifest. Do not commit subsequent work without user authorization. `backup/` contains local ignored legacy snapshots;original tracked implementations remain in Git history,not in the new task baseline.
2. Exclude secrets, private runtime configuration, databases/worlds and generated outputs from source handoffs. In particular retain the original protected `back-end/laslog-server/build/local-sso/` and `LASVCPlugin/runs/management-test/` in place; never copy them into task packages or run `clean` against them. Reproducibility inputs such as the reviewed SDK and pinned native artifacts are explicit read-only inputs, not assumed contents of a fresh worktree.
3. Prefer separate full-source snapshots with independent `build/`, `.gradle`, `.nuxt`, `.output` and test outputs. In a shared tree, source ownership alone is insufficient: serialize builds/generation/tests and coordinate shared fixture edits. Do not force recompilation while another session tests the same output.
4. The coordinator records each session's source root, baseline manifest, owned paths, migration reservations and test ports before it starts. Existing frontend fixtures use13000/18090/18091; serialize them or arrange isolated port configuration. Native suites also reserve their ports and processes. Do not assume random test HTTP ports isolate every child process.
5. Reserve the operator environment ports: SSO9000, LASLOG8090/HTTPS3443, PostgreSQL54330 and proxy/Paper25565–25567. I coordinates LASLOG/gateway runtime; SSO remains with its separate owner. Other sessions use disposable fixtures and their own databases/containers; no operator DB mutations, credential rotation, JAR replacement or service restart. Recheck process identity before any authorized action.
6. LASSSO remains separately owned: no edits, builds, publishing, migrations or startup here. Use the pinned reviewed SDK delivery. Collect genuine external gaps in the paired SSO handoff for user review.

### Shared files and decisions

| Shared area | Owner / workflow |
| --- | --- |
| LASLOG `back-end/laslog-server/build.gradle.kts`, build locks/settings | D owns distribution changes; B requests any source-set/task additions through D and I |
| Plugin build/settings/locks/provider packaging | C; coordinate cross-repo runner expectations with I and D |
| Shared time mechanism and existing clock guards | E owns exact agreed time-only edits to GatewayLoginClock,PasswordEvidenceCustody,SsoReconciliationService,SsoAccessObservationService and new shared time package;I integrates security-chain/operational wiring,D owns build task changes |
| `CapabilityCatalog`, evaluator, permission matrices, visitor/responsibility registries | I reviews B/new-domain contract, then explicitly assigns exact edits; no parallel catalog increments |
| Flyway migrations | I allocates globally ordered numbers after reviewing dependency order; preserve applied V1–V45; no self-assigned V46 |
| `BffRuntimeConfiguration`, foundation/gateway security chains | I integrates exact route/bean changes; no blanket API permits |
| `BrowserReturnPaths`, frontend `navigation.ts`, DB return-path CHECK | I coordinates all three; adding a page does not make it an approved authentication return |
| `app.vue`, global CSS, workspace navigation, fixture `bff.mjs`, shared execution components, documentation indexes/AGENTS | I coordinates; domain sessions provide small integration requests rather than competing rewrites |

An integration request states exact paths, required contract, caller, error/privacy/version semantics, migration dependencies and tests. Work on owned independent parts continues while shared edits are coordinated.

## 3. Common task prompt

Copy this block plus exactly one role block from section 4 or 7 into a new session. Replace source-root placeholders only after section 2 is satisfied. For a split role,select the exact subtask (for example C1,E1,L1 or M1),not its undecided successor.

```text
Work from the coordinator-assigned reviewed commits or complete dirty-source snapshot. A HEAD-only checkout is valid only when it includes all intended current implementation.
Read workspace/repository AGENTS.md,docs/project-status-and-backlog.md and docs/session-delivery-plan.md,then the owning contracts and actual code. Implement the assigned role/subtask end to end within its file ownership. Start by reporting the baseline,owned files,external inputs,test-port plan and any contract gate. Do not launch additional agents unless explicitly authorized.
Preserve existing dirty work. No commit/push/production deployment. Do not modify/build/start LASSSO or use the persistent operator environment as an automated fixture. No secrets in output or source. Use disposable PostgreSQL fixtures and inspect skipped counts.
Identity, LASLOG membership/roles, Minecraft linking, target qualification and native execution are independent facts. Tokens/navigation/SSO admin status never grant business permission. Keep exact Origin/CSRF, initiating-login15min recent-password evidence and no automatic mutation replay. No MFA release gate.
Keep ADR-0035 direct confirmed-connection admission, ADR-0037 outage-preserved established gameplay and ADR-0038 exact gateway/name discovery plus explicit binding. Pending/queued/HTTP ACK/business END is not physical disconnect. Do not add Join Pass, manual target UUID mapping or guessed identity provenance.
Request shared edits and migration numbers from I. Update the owning English and zh-CN contract together; provide affected ADR/permission changes for coordinated integration. Run meaningful focused checks, then relevant broader checks once. Report exact commands, new versus retained results, failure/error/skip counts, changed files, artifacts and remaining gaps. Do not claim real-user or production acceptance from fixtures.
```

## 4. First-wave role prompts

### A — Complete gateway management UI

```text
Goal: complete credential rotation and terminal gateway revocation in the existing website using implemented backend APIs.
Own LASLOG/front-end/app/utils/gateways.ts, app/pages/admin/gateways.vue, GatewayRegistrationPanel.vue, GatewayEndpointPanel.vue and new GatewayCredentialPanel.vue; add role-specific unit/browser tests. Shared fixture bff.mjs changes go through I. Own paired docs/session-a-gateway-ui-contract.md once created; reference the existing gateway service/endpoint contracts.
Read GatewayManagementController and GatewayManagementService rather than guessing response shapes. GET /api/v1/admin/gateways/{id} supplies current detail/version; POST .../{id}/credentials/rotate and POST .../{id}/revoke require If-Match, Idempotency-Key, reason and confirmed. Reuse current platform-admin/recent-password enforcement; no backend permission or schema redesign in this role.
Rotation replaces the sole active credential immediately, with no overlap; raw replacement is first-response-only, memory-only and explicitly clearable. Replaying an issuance must not expose its secret again. An uncertain network outcome is not a reason to silently issue another key. Explicit retry of the identical submission keeps its operation key; edited input/new operation requires renewed inspection/confirmation. Handle 412, password refusal and ended session without automatic command replay.
Show that rotation requires coordinated plugin credential installation; do not operate on Main_LAS yourself. Revocation is terminal; old key remains unauthorized and unresolved physical execution may stay pending. Preserve automatic endpoint-derived scopes and existing execution inspection. Never offer editable manual scopes for inventory-mode gateways.
Verify typed response rejection, first-secret clearing/replay, stale version, explicit confirmation, no-authority/outage states, mobile/keyboard and revoke pending display in focused tests; run frontend lint/type/static and relevant browser checks. Deliver no synthetic support claim for other providers.
```

### B — Human Minecraft connection management

```text
Goal: implement bounded own/scoped Minecraft connection inspection and explicit termination through the existing durable execution mechanism.
Before writes, propose and freeze with I: routes/DTOs, retained versus current/native-unknown state, self/scoped authority, disclosure fields, version/idempotency, exact termination scope and password policy. The permission matrix specifies session.self.manage and server.session.read/end, but these are not current catalog entries; obtain coordinated catalog/evaluator integration. If using session.self.manage for this Minecraft slice, describe its implemented operation surface without claiming the separate LASLOG browser-session management surface is complete. A broad platform investigation UI and SSO session management are separate work.
Own NEW gateway/management application classes, infrastructure mapper/XML, matching ssoRuntime human controller/configuration, focused tests, frontend MinecraftConnectionPanel.vue and utils/minecraft-connections.ts, plus paired docs/session-b-minecraft-connections-contract.md. I assigns exact existing execution/login/authorization touchpoints after the contract review. Do not rewrite machine connection registration/admission, PasswordEvidenceCustody, token custody, gateway UI or global navigation.
Expose only current-caller authorized self/scoped rows and allowlisted fields; no raw IP, native handle, credential, challenge or other subject's private waiting connection. Binding alone does not grant server-scoped staff a global list. Distinguish retained records from evidence of actual live gameplay; absence of physical evidence is UNKNOWN, not OFFLINE. Freeze treatment of multi-target attribution before implementing scoped termination.
Explicit disconnect must recheck current actor/ownership/scope inside the owning transaction, bind inspected state/version, record reason/confirmation/audit as required, and queue exact existing durable owner execution atomically. Database END or command creation never counts as disconnect success. Expose honest pending/status; lost replies/replay/owner outage cannot produce fake ACK or revive admission. No identity unlink, legacy route reset/change, whitelist edits or SSO global logout as a shortcut.
If pagination is needed, implement the concrete signed bounded cursor/authorization behavior for this consumer and request its shared API changes; do not merely label a recent100 list complete pagination.
Prove real PostgreSQL cross-subject/cross-server denial, stale/concurrent termination, required-write rollback, current authority loss, replay and pending/status privacy. Add focused browser tests including explicit action after reauthentication, no auto retry, mobile/keyboard. Coordinate a disposable native test with I showing exact physical effect and healthy unrelated-target preservation; report this separately from human acceptance.
```

### C — Provider support and client compatibility

```text
Goal: C1 resolves the cold Paper/Via unmatched-keepalive failure;C2 establishes an evidence-based supported-provider/client path. Assign C1 or C2 explicitly and report them separately. One provider owner controls their shared files;parallel discovery-only work is allowed but simultaneous provider edits are not.
Own LASVCPlugin native provider sources/packaging, provider-focused tests and tools/w08-probe or tools/w09-login compatibility runners as specifically needed. Main gateway runtime/coordinator edits require an exact request to I because B may need execution seams. Own a new paired LASLOG/docs/session-c-provider-compatibility-contract.md report; do not rewrite shared documentation indexes. Coordinate LASLOG runner source-set changes through I/D.
Preserve exact experimental P, original LimboAPI and existing protocol758 baseline as controls. Retain historical failed captures paper-transfer-ad40e20b... (actual unmatched keepalive) and paper-transfer-6d056cc4... (external PaperVersionFetcher timeout). A successful rerun does not repair either failure.
Build a red-capable cold/handoff reproduction and differentiate natural failure from delay-injection controls. Change one variable per control; show real client-usable Paper arrival/teleport and subsequent transfer, not just HTTP ALLOW or server log join. Do not hide errors, drop unmatched packets, increase product timeouts or silently substitute artifacts to declare compatibility.
For stock/upstream provider or modern protocol support, identify the supported immutable original UUID/native-attempt evidence and lifecycle/owner execution seam first. Do not guess provenance from mutated GameProfile/name/UUID, use reflection to evade the boundary or enable unknown versions. If the seam is unsupported, deliver a concrete evidence-backed gap and external contract proposal rather than a false implemented provider.
Keep HTTP nonblocking and exact owner/sequence/floor/closure semantics. Rejecting B must preserve established A; late/superseded allow cannot apply. No direct DB/checkpoint service dependency for the plugin. Paper waiting/AUTO is a separately gated adapter, not proven by using Paper as gameplay target.
Run focused plugin regressions plus relevant isolated actual native/Limbo/Paper matrix; report artifact hashes, versions, cold/warm controls and limitations. Never replace the persistent operator proxy/JAR or rotate its credential during this work.
```

### D — Make the complete application the normal backend distribution

```text
Goal: make the configured full LASLOG website backend the normal application artifact/run path so an operator need not select a special BFF classifier. BFF remains the architecture inside the same process, not a second backend service.
Own LASLOG/back-end/laslog-server/build.gradle.kts and approved build locks/settings, build-isolation tests, backend README and paired docs/session-d-application-distribution-contract.md. Coordinate source-set requests from B and runner expectations from C through I. Existing security chain behavior and domain code are not a build cleanup opportunity; request any unavoidable bootstrap edits explicitly.
The full configured app uses the reviewed pinned external SSO SDK, not a sibling source build or moving HEAD. Preserve exact delivery/hash verification, dependency alignment and useful SDK adapter/probe verification. Keep host-tool.jar separately non-Web with no custody startup or Flyway migration; preserve test-only probe/fixture exclusion from all runtime artifacts. If a foundation-only artifact remains useful, name it explicitly rather than presenting it as the complete website backend.
Normal packaging must include the intended full application while runtime features still require explicit valid configuration; missing secrets/configuration must fail closed, not seed users/keys/admin or permit routes. No hardcoded workstation paths/proxy settings/private config. No remember-me/persistent-cookie/session-duration change; ADR-0024 restart-ending login and15min password evidence stay intact.
Verify default and explicit tasks/run instructions, artifact contents/manifest, pinned dependency resolution, full configured startup using disposable fixtures, forbidden test/probe classes absent, host-tool separation and missing-config refusal. Update local launch script references only through I after artifact names are frozen. Do not run clean or restart the operator BFF; use isolated outputs and give I the exact migration from old artifact commands.
```

### E — Time-fault state and controlled recovery

```text
Goal E1: implement the first user-agreed time-reliability stage: shared fault/recovery state,security readiness,precise invalidation and controlled manual recovery,initially retaining the current detection threshold. E2 bounded automatic recovery is a later gate,not part of E1 by implication.
Read the paired local clock-incident/recovery guide and current GatewayLoginClock,PasswordEvidenceCustody,SsoReconciliationService,SsoAccessObservationService plus custody/deadline/high-watermark consumers. Own new org/las/log/security/time classes,matching tests and paired docs/session-e-time-recovery-contract.md. Obtain an exact lease from I for time-only changes in those four existing classes;shared BFF/config/security route wiring stays coordinated. M/B/new domains must consume the agreed time interface,not add independent latches.
Before implementation freeze state transitions,UTC versus monotonic responsibilities,affected evidence,local time generation versus SSO epoch/process generation,transaction final checks and manual recovery authority. Evaluate adjacent-increment jump detection plus accumulated drift monitoring;do not blindly rebase startup time and renew old proofs. Preserve durable version/deletion/gateway time high-watermarks. Changing durable layout needs an I-assigned migration and real upgrade tests.
An incident may invalidate uncertain SSO observations,password slots,pending challenges/callbacks and old in-flight proof generations,not erase membership/roles/whitelist or accepted reduction work. Ended/expired objects never revive;recovery cannot restart15min freshness or turn old ALLOW into new admission. Snapshot/check time generation at final commit without remote I/O under locks. Do not expose an unauthenticated/reset-all HTTP route or guess recovery permission. If initial manual recovery remains orderly restart,document that limitation rather than claiming hot recovery.
Separate liveness from affected security readiness;safe reasons/incident metrics/rate-limited logs must identify time fault and recovery without token/session secrets. Established gameplay follows ADR-0037;no outage-only mass kick or false physical ACK. Do not modify SSO or OS time service policy.
Prove +1.003s reproduction,backward/large/repeated steps,drift,sampling/suspend behavior,concurrent old-request commit,password/challenge/admission non-extension/non-revival,preserved revocation work,readiness and controlled recovery using deterministic clocks plus meaningful PG/BFF seams. No runtime restart or live host clock mutation for tests.
E2 may be designed only after E1 evidence:freeze trusted-forward bounds,trust signal,stability requirement and operator-only cases. A stable short sample alone does not prove correct UTC. Do not silently enable automatic recovery or increase skew/tolerance as a substitute.
```

## 5. Coordinator I and integration order

I owns the baseline/shared-file ledger, runtime, cross-repo API decisions, final documentation/index updates and real-user acceptance. This role does not imply permission to create grants or operate the user's SSO account.

1. Prepare source snapshots and the ownership/port ledger. Let A and C1 start;freeze E1's shared time contract and D's artifact/task interface early,and B's authority/API contract before central edits.
2. Assign required migrations in dependency order only when their schemas are reviewed. Each slice supplies actual upgrade tests from the preceding schema; never rewrite V1–V45 or collide on numbers.
3. Accept A against existing APIs independently. Integrate E1's reviewed shared time seam and D's distribution interface before B's affected shared wiring,then C's verified runtime changes. Unrelated source/test work can progress meanwhile;this is not a requirement to delay all B or C work until every E/D task finishes.
4. Run affected domain PostgreSQL/BFF/frontend checks in isolated or serialized outputs, then appropriate full regressions once. Docker-disabled skipped DB tests do not verify persistence. Use actual artifact hashes and distinguish newly run from retained evidence.
5. Keep the current operator environment until a coordinated replacement window. The [clock incident and orderly runtime recovery](local-vc-management-test.md#clock-guard-incident--2026-11-04) recovered the observed fault,not the mechanism. Fresh user login remains necessary. E tests use fixtures;no automatic operator restart/guard relaxation is delegated by these tasks.
6. With actual users, execute the manual guide: login/recent-password, business server creation, endpoint binding, game confirmation, rules/application/approval, usable A entry, denied B preserving A, permitted B, overlapping/last-source ending, ban/archive/unbind and actual physical receipts. Coordinate real SSO lifecycle tests with its owner. Record human acceptance independently of fixtures.
7. Return a combined status: implemented, automated verified, real-user verified, unresolved and production gates. Never relabel pending execution or unsupported provider behavior as complete.

### Session completion report

```text
Role / baseline manifest / source root:
Implemented and owning contract:
Changed paths; shared edits requested or applied by I:
API/schema/catalog/artifact changes and assigned migration numbers:
Commands, environment, newly executed test counts (failure/error/skip):
Actual native/browser artifacts and nonsecret evidence paths:
Observed failures and retained historical evidence:
Human acceptance performed / still pending:
Unresolved decisions, support limits and next dependency:
```

## 6. Second wave and decisions kept explicit

- **W12 project foundation:** current membership, owners/roles/delegation, visibility and lifecycle together. Read project-management/project-visibility and their Chinese pairs. Register real responsibility/visitor/resource owners and prove demotion/deletion effects; a project CRUD table is insufficient.
- **W13 plus first content consumer:** freeze restricted Markdown, attachment storage/download authorization, limits and revision/lifecycle ownership with a concrete work or announcement slice. No unused generic storage framework. Accepted V1 types/count/size limits remain in work/announcement/poll designs; no executable uploads, public attachment tokens or server-side external previews.
- **W14 works / W15 announcements / W16 polls:** can split by domain after W12/W13 contracts are stable. Each owns its package, pages/tests, immutable revisions, current authorization, notifications/audit, retention and root-deletion hooks. Shared registries, capability release and migration sequencing stay with I. Poll visibility is not voting eligibility; protected ballots do not become manager-readable.
- **W17/W18:** integrate independent suppression, retained evidence/expiry and isolated restore with independently verified latestness, active-game SSO freshness/scheduling, supported distribution, monitoring and actual release acceptance. Local process-crash tests do not prove power-loss/whole-instance restore or production SLA.
- **Decisions before implementation:** remember-me duration/close-browser behavior,optional cross-restart login preservation,identity unlink and legacy route reset/change/conflict workflow,R02/R03 early-failure/retrigger semantics,unsupported provider seams and unselected restore-checkpoint proposals. Do not assign guessed answers to an implementation session. Normal login duration,15min recent-password evidence and Minecraft gameplay lifetime remain distinct.

Recommended start is now **five implementation roles A/B/C/D/E plus coordinator I**,subject to section 8's resource/gate rules. The following blocks make later-wave work assignable without pretending those dependencies already exist.

## 7. Later-wave task prompts

Use the common prompt plus one block. Proposed new paths below are reserved by I before use;the owning bilingual task contract records exact routes/DTOs/locks/retention before shared integration.

### F — Project governance and visibility (W12)

```text
Goal: deliver actual projects,not a CRUD shell. Read project-management.md,project-visibility.md,permission matrix and lifecycle contracts in both languages. Own new backend project package/mapper/XML/tests,ssoRuntime project controllers,frontend project-specific pages/components/utils/tests and paired docs/session-f-project-contract.md. I owns shared catalog/registries/routes/migration numbers.
Freeze profile fields/search/API/lock/version/idempotency contracts first. Implement member-only creation,known-subject7day invitation/current acceptance,exit/removal,owner unanimity/addition/last-owner protection,classified roles/admin delegation and no self-escalation. Visibility,visitor double gate,platform intervention,archive/suspension,30day governed deletion/root suppression and SSO/member lifecycle must accompany their delivered operations. Future descendants use explicit extension hooks,not fake cleanup success for absent content.
Verify owner-set races,current authority loss,visitor/member read negatives,required audit/notification intent rollback,demotion/deletion participant completeness,actual upgrade/root replay and real pages. Freeze a project scope/authority/lifecycle interface for H/J/K;do not add project-to-game-server integration or unimplemented content capabilities as available.
```

### G — Restricted Markdown and private attachments (W13,with first consumer H)

```text
Goal: deliver restricted content and bounded private attachments against H's concrete work revision consumer. Own new content/attachment packages,mappers,protected storage adapter,shared editor/upload/download components and focused tests plus paired docs/session-g-content-files-contract.md. H owns work lifecycle and references;freeze the boundary together before writes. Storage/provisioning choice,keys/quotas/orphan policy require an explicit reviewed contract,not a workstation path default.
Keep accepted type/count/size limits:up to10 files including cover per work revision,20MB/file,50MB aggregate and approved JPEG/PNG/WebP/GIF/PDF/plain text/Markdown;cover only approved images. Validate actual signature/type/extension,opaque storage names,full size and interrupted uploads. No HTML/SVG/archive/executable/embed/server-fetched previews or public bearer attachment URLs. Markdown rendering and backend content validation must agree.
Download reauthorizes via the owning current audience/revision/lifecycle on every request;an attachment ID grants nothing. Define staging ownership/expiry,atomic DB reference acceptance,crash-safe file consistency and bounded orphan/retention/root cleanup with H/N. Prove unauthorized/stale download,malicious content,limit races,interruption/commit ambiguity and DB/file restore consistency. Do not build an unused generic file service without a real accepted consumer.
```

### H — Works and attribution (W14)

```text
Goal: complete personal/project works with actual publication/revisions/files and pages. Read work-management.md and paired policy. Own new work package/mapper/XML/controller/tests,work-specific frontend and paired docs/session-h-works-contract.md. Consume F project scope/authority and G attachment/reference contracts;do not clone their policy into work controllers.
Deliver exact personal-or-project ownership,owner versus attribution separation,draft/publish/unpublish/archive/restore,current member/private/visitor audience,immutable revisions and current-manager authorization. Attribution requires recipient consent/30day expiry and no implicit read/manage grant. Preserve deleted-user minimal attribution on shared works.
Implement7day published-work deletion/cancel/hold and appropriate external subject/project root purge,visitor assignment cleanup,revision/file retention and notification/audit hooks with N/G. Prove cross-owner/project denial,loss of authority,current/restricted historical reads,concurrent revisions/consent/delete and attachment atomicity. Never mark publication complete with temporary unprotected file URLs.
```

### J — Announcements (W15)

```text
Goal: complete platform/server/project announcements. Own announcement package/controller/mapper/tests,announcement frontend and paired docs/session-j-announcements-contract.md. Depend on stable F scope and G content/files;reuse current server/platform authority and notification/audit facilities through reviewed interfaces.
Implement audience independent of game whitelist,visitor double gate,current scoped management/platform intervention,immutable publication corrections,priority/pin concurrency,expiry/archive,explicit current-revision acknowledgements and irreversible withdrawal. Ordinary managers cannot browse restricted old/withdrawn bodies merely because they manage current content. Apply governing root deletion and two-year retained-history/body/attachment policy.
Verify fourth-pin race,stale revision acknowledgement,withdrawal disclosure/current audience,expiry without relying on scheduler timing,current authority loss,DB/file cleanup and page pending/conflict/errors. Freeze event/retention hooks with N;no separate mock announcement data as acceptance.
```

### K — Polls and ballot privacy (W16)

```text
Goal: complete platform/server/project polls. Own poll package/controller/mapper/tests,frontend polls and paired docs/session-k-polls-contract.md. Depend on F/G plus actual server/platform eligibility. Freeze read versus vote versus manage/investigation authority before implementation.
Implement immutable OPEN contract,current per-submission eligibility,one atomic current ballot/replace/withdraw,selection/abstention,NAMED/PROTECTED disclosure,result timing,quorum/decision calculations,deadline-as-authorization,close/cancel/archive and retained history. Accepted ballots remain historical after eligibility loss;manager/creator cannot preview hidden results,inspect others' protected choices or vote on their behalf. A passed decision never performs another business command.
Integrate notifications,root deletion,deleted-user representation,90day replaced/withdrawn and two-year protected/cancelled association retention according to owning policy. Verify vote-close/replace races,late eligibility,exact results/privacy/retention/restore and real pages. L2 investigation is a separate guarded consumer,not a hidden manager bypass.
```

### L1/L2 — Authorized discovery,paging and restricted investigation

```text
Assign L1 first:known LASLOG principal selection and one explicitly selected existing bounded-list consumer. Own new directory/discovery query/mapper/controller and frontend picker/paging modules/tests plus paired docs/session-l-discovery-investigation-contract.md. Read common-api/permission/privacy contracts. I chooses the initial consumer and exact existing-file leases;B and L1 must share one cursor contract,not invent two frameworks.
L1 provides only currently authorized local-LASLOG fields/rows,stable bounded signed cursor/filter binding,expiry/tamper handling and current authorization on each page. Counts/error/existence signals cannot reveal inaccessible principals/resources. Do not invent a cross-SSO search endpoint,enumerate credentials or replace immutable human UUIDs with usernames/Minecraft UUIDs.
L2 starts only after its authority/recent-password/specific-reason/immutable-access-audit/field/retention contract and a real evidence owner exist. Ordinary metadata CSV export is not general audit read or unrestricted investigation. Scope every exceptional reveal and prove denied/expired audit-write rollback/non-replay;future ballot/content owners are not considered available before delivery. No broad fetch-everything admin endpoint or empty implementation disguised as complete investigation.
```

### M1/M2 — Own browser sessions and Minecraft identity surface

```text
M1 delivers own LASLOG browser-session inventory/end plus linked Minecraft identity/account-state display. Own new identity/management package/controller/mappers/tests and dedicated SessionManagementPanel/MinecraftIdentityPanel utilities/tests with paired docs/session-m-own-security-contract.md. E owns time-evidence classes;I leases exact custody termination hooks,existing /me/security integration and capability/routes. B owns Minecraft connection list/disconnect;do not implement it twice.
Freeze current-versus-other local session termination,current actor/ownership,version/idempotency/CSRF,token work/container effects,privacy and current-session response behavior. Reuse existing durable custody/index/revocation work;do not expose raw token/session-cookie/sid/secret. Distinguish LASLOG sessions from SSO sessions and linked identity from current game qualification. No remember-me duration or restart-persistence change.
M2 unlink and legacy-route administration require explicit product decisions on risk/password/current-connection effects,owner conflicts/reset-versus-mode/request workflow. Deliver only the decided subtask;do not infer policy from a planned permission key. Identity release must not silently transfer ownership/saves or turn database END into physical closure. Prove cross-subject denial,races,current/other-session invalidation,accepted security-work preservation and page behavior.
```

### N — Recovery,observability and release operations (W17/W18)

```text
Goal: complete operational evidence/runbooks for the included domains,then release acceptance. Own isolated recovery/backup/verification tooling,operations-specific health/metrics/runbooks/tests and paired docs/session-n-operations-contract.md. E owns time readiness;domain owners own their purge/retention participants;shared registries/worker wiring remain with I. Start planning early but claim full restore only after all included domains exist.
Freeze actual topology/TLS/key custody,DB/blob consistency,independently backed suppression/latestness verification,RPO/RTO,query/capacity and alert/on-call inputs. Exercise actual old business DB+files with independently current suppression evidence,retention/de-identification,current SSO/epoch/key checks and repeated replay in isolated fixtures. Existing same-PG separate ledger does not prove jointly rolled-back stores are latest. Do not silently introduce the unselected online checkpoint service or a plugin DB dependency.
Observe security readiness,worker/backlog/pending-execution/time faults and retention/recovery blockers without secret/subject metric labels. Cleanup progress is not physical game ACK. Include reviewed artifact/config/migration/rollback-or-forward-repair instructions and missing-input refusal. No restore over operator DB/worlds,no production deployment or automatic SSO/OS changes. Final release requires I's full requirement/evidence matrix and user decision.
```

### P — Paper waiting/AUTO adapter

```text
Goal: implement the specified restricted Paper waiting adapter/AUTO selection separately from Paper gameplay-target tests. Own new plugin waiting adapter/configuration/tests and paired docs/session-p-waiting-contract.md;C retains native provider/core ownership and leases exact integration points through I. Begin after the required provider lifecycle seam and waiting contract are supported/frozen.
Keep native premium authentication before waiting,connection-bound browser challenge,all-target coordinator/current admission and restricted movement/commands/portals/plugin/fallback paths. Distinguish absent Paper configuration from configured-but-invalid/unavailable;never silently admit gameplay. AUTO selection is not proven by choosing any reachable backend. Preserve verified Limbo as a control and preserve established A on denied B.
Prove actual waiting enter/exit/timeout/challenge/reconnect,all target rewrite/fallback paths and client/proxy/Paper compatibility with native ownership. No unsafe reflection/UUID guessing,no legacy password database takeover and no deployment into the persistent operator proxy.
```

### Q1/Q2 — First-failure offline retry-window completion

```text
Q1 freezes the missing R02/R03 failure-to-window/retrigger contract;Q2 implements it only after that decision. Main login code reads an existing window,and browser binding establishes the confirmed route/clears the window,but that does not implement automatic opening after an eligible premium failure. Read ADR-0020/0021,current gateway/takeover and W09 login contracts;separate native definitive failure,profile lookup unavailable and incomplete/unknown close evidence.
Own paired docs/session-q-retry-window-contract.md and dedicated tests/new retry-window owner classes. Existing GatewayLoginService/Mapper/schema and plugin native-failure hooks need exact leases from I/C/E;do not race C provider edits or M2 legacy administration. Backend owns current machine/attempt/native evidence and authoritative case-insensitive5min window state,not client/IP/name guesses or plugin-local timers.
Keep UUID_HINT branch independent,established premium routes never auto-downgrade,successful confirmed binding ends the temporary window,and exact replay/duplicates cannot extend the original deadline. Freeze which failure/unknown causes qualify,late fact treatment and post-expiry reopening before writes. Prove cross-gateway races,case variants,route-binding competition,stale facts,expiry/replay/non-extension and current physical/identity separation. A fixture-seeded window is not production writer acceptance;no silent account/link/save transfer.
```

### R — Active-game SSO freshness and end-to-end evidence

```text
Goal: close query-to-native-effect/capacity/outage/recovery evidence for real registered active game connections. Reuse existing W06 reconciliation and W09 commands,not a second identity/permission implementation. Own dedicated integration/load/acceptance fixtures/reports and paired docs/session-r-active-game-contract.md. C owns native runner/core files;request exact test extension leases through I/D. E defines time semantics;N owns production capacity/alerts.
Verify active sources,query budget/scheduling/429/network latency,current denial/epoch effects,transaction queueing,delayed ALLOW fencing and exact owner physical receipt under supported load. Healthy communication must meet the accepted bound under explicit supported inputs;ADR-0037 outages preserve established gameplay and leave unresolved reductions pending. Do not make up a finite physical-enforcement deadline during communication loss.
Use synthetic identity only in explicit test sources,with actual PG/browser/native/Paper ownership. Report fixture identity versus real SSO/official-account acceptance separately. Real SSO account changes and registered users require its owner/user coordination. Prove idle-active connections,backlog,overlap,natural expiry,outage recovery and preserved accepted work;neither HTTP success nor command enqueue is final enforcement. Give I the exact remaining human matrix rather than seeding business grants in the operator database.
```

## 8. Launch waves and execution ledger

| Wave | Roles | Entry gate / useful concurrency |
| --- | --- | --- |
| 0 | I | Complete dirty-source snapshots,external SDK/native inputs,file/port leases,proposed contracts;no implementation has started here |
| 1 | E1,A,D,C1,B | Five source streams after isolation;E1/B freeze shared contracts before affected integration. With four implementation slots,use E1/A/D/C1,then B;do not hold A for provider completion |
| 2 | F,L1,M1,N preparation;C2 as provider follow-up | Consume stable platform/time/build contracts;L1/B share concrete cursor/selection semantics;M1/B split browser versus game sessions |
| 3 | G with H,then J/K | F scope/authority and G's consumer contract stable;G/H are a coordinated pair,not two incompatible file stores;J/K can proceed on frozen interfaces before every unrelated page is polished |
| 4 | P,Q2,R,L2,N full restore,I human/release | Relevant provider/evidence-owner/domain inputs exist;Q1 decisions can proceed earlier;R can start its current supported fixture slice earlier;final complete-V1 acceptance waits for all included domains |

C1/C2 share native ownership and are not two unconstrained provider editors. E2 and M2 remain decision-gated,not automatically started by E1/M1 completion. Full suites/native runners remain resource-scheduled even across independent source snapshots.

Each session gets this nonsecret ledger entry before writing:

```text
Task/subtask/status: NOT_STARTED / CONTRACT_FIRST / IN_PROGRESS / REVIEW_READY / VERIFIED / BLOCKED
Source roots + original HEADs + complete dirty-source manifest ID:
Owned paths (including new paths) + temporary exact shared-file leases:
Read-only SDK/native/component inputs and hashes:
Approved interface/decision version + dependencies + migration numbers:
Test database/container/ports/output roots + build execution slot:
Owning paired contract + acceptance commands + handoff destination:
Blocking questions (no guessed default) + next review gate:
```

## 9. Integration and acceptance rules

### Review-sized slices inside large roles

These are sequential integration checkpoints for a role,not permission for several agents to edit its shared files at once. A new agent may resume the next slice from an updated complete source baseline and the previous slice's report. Each exposed operation needs its own complete authorization/audit/lifecycle contract;unready capabilities/routes stay unavailable.

| Role | Suggested slice order |
| --- | --- |
| B | B1 authority/query/status contract and real filtered reads → B2 durable termination/status/native effect and UI |
| E | E1a contract/shared state/readiness → E1b evidence invalidation/final-write barrier/controlled recovery → E2 only after separate automatic-policy review |
| F | F1 creation/member invitations → F2 owner consensus/roles/delegation → F3 visibility/intervention/lifecycle/root effects and complete UI |
| G/H | Joint scope/file/revision contract → G1 staging/validation with H1 work draft/publication → G2 authorized downloads/repair with H2 revisions/attribution → H3 deletion/retention/root/file acceptance |
| J | J1 audience/publication/revisions → J2 pin/priority/ack → J3 withdrawal/lifecycle/retention/pages |
| K | K1 frozen publication/current ballot → K2 privacy/result/quorum → K3 closure/cancel/retention/restore/pages |
| L/M/Q | L1 before L2;M1 before decision-gated M2;Q1 decisions before Q2 writer. These are not automatic policy approvals |
| N | N1 topology/runbooks/observability → N2 complete-domain isolated restore/latestness → N3 explicit release evidence |

The following rules apply to every checkpoint:

- Merge by reviewed interface/dependency,not by whichever AI finishes first. I imports only intended changed/new/deleted source paths against the snapshot manifest;do not copy `.git`,private inputs or generated trees over another workspace.
- A contract-stable change can be integrated before unrelated tasks finish. Preserve failing evidence,review wire/schema/catalog changes together and rerun only affected checks before the scheduled full matrix.
- A task is VERIFIED only when actual API/persistence/current authorization/UI/error/replay/audit/notification/retention/lifecycle obligations of its declared slice pass. A report must name new executions and skips. Human/production acceptance are separate fields.
- Every new resource owner supplies demotion/deletion/visitor/retention effects with its own domain;N does not retroactively make incomplete lifecycle handlers safe. Shared missing-owner checks remain fail-closed.
- Completion of A–E is a usable-foundation milestone,not complete V1. F/G/H/J/K and the remaining applicable M/P/R/N/I work are still required. Out-of-scope or undecided features in the status snapshot must not become hidden implementation defaults.
