# W06-B Bounded SSO query scheduling and inactive reconciliation

- Date: 2026-10-13
- Status: V20 durable queue/shared budget/worker/status API and local100/1000 acceptance verified; deployed SSO/game acceptance remains open
- User-confirmed acceptance target:100 distinct active subjects /1000 known subjects; inactive state discovery within24h under normal reachable operation. Active denial retains the existing60s requirement.
- Inputs: D1-A/W06-A, ADR-0015, fixed SSO-04 query, W06 budget gate

## Scope and sources

One configured issuer, single LASLOG process, durable deduplicated `(issuer,subject)` tasks. Sources are existing nonterminal platform principal anchors and current-process ACTIVE browser custody whose authoritative idle/absolute deadlines have not expired. Multiple browsers/sids count once. An unentered verified browser is active but never receives business entry/roles. Suspended known principals remain eligible for inactive lifecycle discovery. No invented Minecraft connection, unknown-SSO search or new principal seed. W09 must later add registered game activity and physical execution.

Append V20 after preserved V1–V19. Bounded source reconciliation uses one storage-backed source snapshot and one batch upsert of at most1000 tasks, without changing identity/business state; it changes activity priority and stops tasks with no remaining source. Fresh ACCOUNT_DELETED completes terminal discovery; it is not completed domain deletion/independent suppression. Expired ordering watermarks or PRINCIPAL_NOT_FOUND are not terminal cleanup. More than100 active subjects flags capacity exceeded while existing tasks still run. More than1000 source subjects flags overflow and retains the previous complete source set, rather than silently omitting new identities or stopping old tasks from a truncated snapshot. Unsupported capacity never produces fake refusal or claimed timing acceptance.

## Budget and execution

Enable only with explicit external intervals, concurrency, lane rates, lease, backoff and application-latency reserve. No production timing/rate defaults. Active, inactive and foreground queries have separate sliding-window rate quotas and share a finite HTTP concurrency ceiling; foreground means browser/admin/host and explicit epoch reconciliation. Cache hits and same-subject single-flight followers do not spend another HTTP permit. Rate/concurrency exhaustion fails unavailable without queued unbounded waits or transparent HTTP retry. An upstream429 honors bounded valid Retry-After through an issuer-wide cooldown; failure is never DENIED.

Configuration checks the conservative planning sum: active interval + source tick + ceil(100/active worker slots)*(query timeout + application reserve) + ceil(100/active lane qps) seconds + margin <=60s. Inactive interval + tick + ceil(1000/inactive worker slots)*(query timeout + application reserve) + ceil(1000/inactive qps) seconds + margin <=24h. These are budget checks under reachable SSO/DB and measured application latency, not unconditional physical-game guarantees. Exceeded capacity, latency, backlog, outage/cooldown and blocked epoch remain observable unmet bounds.

Fixed-delay source/dispatch thread and bounded dedicated active/inactive worker pools; no unbounded executor queue or overlapping source ticks. Claim commits a unique lease before HTTP; HTTP is outside DB/session locks. Job result CAS checks process ownership, lease identity and exact expiry after row locks. Crash/restart/reclaimed or expired workers cannot acknowledge another claim. Successful next due is anchored to the actual query start, never receipt time. Failures retain tasks with capped retry; local admission exhaustion does not count as upstream failure. Inactive work has reserved slots/rate and cannot starve under active load. Neither worker touches browser idle/password deadlines.

Queue transactions take worker-generation row → task row, independent of the issuer/session/platform lock graph used by the query application. No task/worker lock is held during HTTP or D1-A/W06-A application. Observation effects may already commit before a queue-receipt failure; retry preserves nonrenewal/job deduplication and never rolls back committed denial. Clock uncertainty latches this dispatcher unavailable until restart. Task/cooldown metadata contains no bearer; stopped/terminal operational history retention remains the owning operations gate.

Every query reuses D1-A epoch/version/freshness and W06-A atomic all-session invalidation. Unexpected epoch remains blocked until separately verified explicit recovery; workers never auto-reconcile. Outage refuses new protected use through existing freshness gates without outage-only established-game disconnection. Known-token/container/notification workers remain independent.

## Operations and acceptance

GET `/api/v1/admin/sso-reconciliation/status` requires current SSO/login/epoch and a usable ordinary administrator under the platform gate. It exposes exact decimal-string aggregate `active,inactive,dueActive,dueInactive,leased,terminal,stopped,overdueActive,overdueInactive,unavailable,budgetDeferred`, nullable `lastDiscoveredAt` and boolean `capacityExceeded,epochBlocked,rateLimited,clockUnavailable,discoveryUnavailable`. No subject lists, credentials or reusable ALLOW; GET does not run reconciliation. Missing/stale discovery and dependency failures cannot become a successful empty operational picture. The route is registered/permitted only when reconciliation is enabled. Query attempts and fixed outcomes are operational metadata, not permissions. The production enable gate still requires supported SSO throughput/dedicated registration and reachable domain/game enforcement. Local fixture load is not a throughput promise from SSO.

Activation uses `laslog.sso-reconciliation.enabled` (defaultfalse) with approved BFF/onboarding/matching query issuer and complete explicit policy. External setting names are in `back-end/laslog-server/config/bff.yml.example`. Tests use15s active /20h staggered inactive /1s source tick,12 active slots +1 inactive slot +3 foreground slots, lane qps8/1/3,2s query timeout,1s application reserve,4s margin,10s lease and1s→30s backoff. The conservative configured sums are60s active and21h6m45s inactive. These are reviewed fixture operating inputs, not hardcoded runtime defaults or a verified deployment configuration. Actual source/app latency and unreachable dependencies still require measurement/operational treatment.

Verify real PG dedup/activity transitions, source isolation, expiry, final lease CAS/reclaim/restart, blocked epoch, rollback/retry, inactive discovery and all-session invalidation; HTTP429/full-body timeout/shared lane limits;100 active/1000 known finite-load/fairness; worker isolation/nonoverlap and V19 upgrade. Whole lifecycle/retention, live SSO/TLS and game timing remain owning gates.

## Executed evidence — 2026-10-13

See the [stage implementation record](../implementation/web-security/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
