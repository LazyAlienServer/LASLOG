# Backend boundaries and acceptance

[中文规范](zh-CN/engineering/backend-boundaries.md) · [Decision](zh-CN/adr/0040-guard-application-boundaries.md)

This is a modular monolith. Keep the Java 21, Spring Boot, MyBatis and PostgreSQL stack. The application and non-web host tool depend on core, not on each other or on integration tests. SSO owns credentials and identity. Browser, machine and host requests do not share authority.

| Owner | Data and decisions |
| --- | --- |
| identity | Local sessions, token custody, password evidence, SSO observations and synchronization generations. No business roles. |
| platform | Entry, invitations, membership, profiles, administrators, visitors, recovery, audit, notifications, retention and deletion coordination. |
| authorization | Capability catalog and fact evaluation. The owning service still checks current permissions and limits. |
| server | Server rules, applications, entitlement sources, bans, reminders, deletion and the separate suppression ledger. |
| gateway | Machine identities, endpoints, bindings, connections, execution receipts and activity. Server eligibility is not physical execution. |
| project | Projects, visibility, ownership, memberships, roles and governance. |
| work | Works, attribution, file references and private storage coordination. Storage access is not content authorization. |
| announcement | Drafts, revisions, pins, file links and acknowledgements. Reading a notification does not acknowledge an announcement. |
| poll | Polls, options, ballots, results, de-identification and closure. Check reading, voting and investigating separately. |
| api, time, persistence, config | Protocol, cursors, deadlines, adapters and wiring, not business workflows. |

## Change one use case at a time

Keep HTTP handling at the edge, orchestrate transactions in application operations and extract policies where invariants merit it. Prefer owner contracts or consumer-defined ports to passing storage rows across domains. Do not wrap every mapper. A read composition calls authorized in-process queries, not internal HTTP or a second set of business rules. Batch only when visibility, snapshot, order, cursor and final expiry checks survive. Unavailable does not mean empty.

Record the original transaction propagation, external proof collection, locks in acquisition order, rechecks and failure exits first. Keep owner-specific ordering and sorted multi-target locks, including final checks inside the protected transaction. Domain writes, idempotency outcomes, required audit and durable notification intents succeed or fail together. External effects use their own acknowledgement protocol. Verify concurrency, expiration, denial and rollback on PostgreSQL and report skips. Compare SQL counts and service timings on equivalent inputs. Revert a slice as one change; append migrations only with a compatibility and rollback plan.

## Enforcement and inventory

With the [pinned SDK](../back-end/laslog-server/README.md), run `verifyModuleBoundaries verifyDomainBoundaries`. Both participate in Gradle check. The second uses JDK 21 jdeps on core, host and all three application production source sets. Outside configuration it freezes top-level package directions (except targets api and time) and exact cross-owner Mapper/infrastructure edges. Controller persistence edges are tracked even within an owner. Direct JDBC, MyBatis and Spring transaction dependencies in controllers fail. Remove obsolete [exceptions](../back-end/laslog-server/gradle/domain-boundaries.txt); never regenerate the list to mask a violation. New contract directions require review. SQL, reflection, methods within allowed directions, lock sequencing and permissions require separate review and behavioral tests.

At 941e0e6: 469 production Java sources (301 core, 166 application and 2 host), 60 MyBatis XML files and 87 migrations. Of 56 core Service files, 14 span at least 800 lines. This prioritizes inspection, not mechanical splitting. The original ceiling has 45 domain directions and 204 distinct persistence exceptions: 199 cross-owner dependencies and 6 controller dependencies with one overlap. These include signature types, not necessarily queries. EntryMapper and AuthorizationFactsMapper account for 56 and 51 cross-owner edges respectively.

Address notification lookups, poll and announcement projections and the content investigation cycle first. Preserve the project list's existing projection and earliest expiry check. Keep login, project-role and entitlement transaction shells while extracting individual policies under concurrency and failure tests. Passing the guard does not eliminate historical debt.
