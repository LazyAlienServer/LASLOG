# LASLOG Requirements-First Technology Stack Selection

- Date: 2026-10-08
- Decision lens: ignore current implementation, already-added dependencies and migration/sunk costs; choose from confirmed V1 business and operational requirements only.
- Chinese: [需求优先技术栈选型](../zh-CN/research/requirements-first-stack-selection-2026-10-08.md)
- Scope/design sources: [V1 scope](../v1-scope.md), [permission matrix](../permission-matrix.md), [lifecycle/recovery](../operations-and-data-lifecycle.md), [identity/Minecraft](../identity-and-minecraft-access.md), [common API](../common-api-contract.md).
- Primary-source comparison: [full stack](technology-stack-selection-2026-10-08.md), [backend/persistence evidence](backend-persistence-stack-comparison-2026-10-08.md).
- Validation update (2026-10-09): [OSS/MyBatis candidate result](persistence-candidate-validation-2026-10-09.md), 33 tests passed/zero skipped in an isolated build. Both candidates pass representative PostgreSQL correctness; jOOQ generated-type compiler checks also pass. Commercial-only Policy/audit/hidden/redacted/readonly/computed features are excluded, not silently counted as OSS benefits.
- Final decision (2026-10-09): the user selected **plain MyBatis** under [ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md). Starter 4.1.0 and UUID/UTC Instant handlers are integrated in the actual backend; six real-PostgreSQL integration cases bring its build to 53 tests, zero failures/errors/skips, with the isolated SDK probe passing. New domains follow the [persistence contract](../persistence-contract.md); D1-A JdbcClient remains. The original rankings below are historical research, superseded for persistence by this accepted decision. Production domain schemas/mappers and full-domain acceptance remain pending; frontend selection remains a separate W03 gate.

## 1. Requirement Profile

V1 requires relational ownership and grants; unique active Minecraft identity ownership; atomic invitation capacity/application review/ballot replacement; multi-domain mutation + audit + outbox; append-only audit and field-restricted views; keyset pagination over changing authorized collections; grant/reduction asymmetry and revision barriers; external SSO freshness/session state; durable deletion suppression and restore; and a real-time proxy connection coordinator that confirms target transfers and disconnects.

V1 does not require public SEO, general mailboxes, 2–10GB file distribution, multi-region data, or initially independent deployments. Constraints are relation-heavy transactional operations with privacy and recovery invariants, not merely HTTP CRUD throughput. [D1][D2][D3][D4][D5][D6]

## 2. Original Requirements-First Recommendation (2026-10-08)

```text
Architecture: modular monolith, initially one business application boundary
Language: Java 21 LTS baseline
Backend: Spring Boot 4.x, Spring Security, Spring MVC / Servlet
Database: PostgreSQL 18
Persistence: jOOQ 3.21 OSS as the default new-domain candidate; MyBatis 4.1.0 as the lower-complexity SQL-preserving alternative
Schema migrations: Flyway versioned SQL
Build: Gradle with dependency locking
Identity: independent SSO; confidential server-side BFF and HttpOnly local session
Frontend: Vue 3 + TypeScript + Vite + Router + Pinia, client-rendered behind same-origin BFF routing
Durable work: PostgreSQL transactional outbox, leased jobs and idempotent execution receipts
Cache: local, authorization-revision-bound projections; shared cache only for measured multi-instance need
Files: private blob abstraction; start with controlled volume, object storage when sharing/capacity/recovery requires it
Message broker: none initially; RabbitMQ for proven task routing, Kafka for event log/replay/multiple independent consumers
Gateway: Velocity + LASVCPlugin, separate scoped service identity and receipt-backed transfer execution
Verification: JUnit/MockMvc/PostgreSQL Testcontainers/Vitest/Playwright/isolated real-proxy tests
Operations: Micrometer/Actuator, Prometheus-compatible metrics, structured protected logs and independent deletion ledger
```

## 3. Why These Choices Fit the Requirements

### 3.1 Modular Monolith

Membership demotion, project governance, whitelist reduction and permanent deletion affect multiple records that must change atomically. A single relational transaction is the simplest initial correctness boundary. Logical modules keep policy and ownership separated. Split services only when there is a measured organizational, availability or scaling reason and an explicit distributed-consistency contract.

### 3.2 Java/Spring MVC

LASLOG needs secure browser sessions, OIDC/BFF, CSRF, blocking relational transactions and background work. Spring MVC is the most direct model for those Servlet and JDBC interactions. It avoids a reactive execution/context boundary without a demonstrated all-nonblocking database and HTTP workload. This is a requirement fit, not a performance claim. Java21 is an LTS baseline for a long-lived service and permits considering virtual threads for measured blocking I/O concurrency; it does not make JDBC pool, SSO rate or gateway execution unbounded. [S1][S2]

WebFlux/R2DBC is viable when end-to-end reactive I/O/streaming is itself required; it changes transaction, cancellation, security and SDK integration and must be evaluated as a whole. WebFlux/JDBC alone retains blocking database operations. Quarkus/Micronaut provide credible Java REST/transaction/AOT options, but selecting one replaces the Spring security/BFF integration surface as well as persistence wiring. No LASLOG workload demonstrates those framework migrations as necessary. [S1][S3]

### 3.3 PostgreSQL

Choose PostgreSQL for domain fit: relational membership/role/scope queries, constraints for one current owner, partial unique indexes for pending/current records, row-level locks for final invitation capacity and terminal review, guarded version writes and transactional audit/outbox. `SKIP LOCKED` is useful for queue-like work claims, not a general authorization read. These properties reduce application-only race handling. MySQL/InnoDB can implement transactions and locking reads; it is not categorically incapable. SQLite's one-writer-per-file model is poorly matched to the shared concurrent business/gateway workload. MongoDB supports multi-document ACID transactions; it is less natural for LASLOG's relationship/authorization joins and cross-record constraints. [D1][D2][D3][D4][D5][D6]

### 3.4 Original Persistence Recommendation and Trade-offs

The original new-domain recommendation was **jOOQ 3.21 OSS**, because the designed product has many current-authority predicates, audience-specific projections, dynamic filters, keyset pages, PostgreSQL locks and typed UUID/time/version values. Its SQL DSL/code generation can make query structure and schema types visible to Java while retaining explicit PostgreSQL SQL. The user subsequently chose MyBatis's explicit SQL/mapper workflow; this section preserves the comparison rationale, not the current default.

Requirements already present include:

| Designed feature | Query/mapping demand |
| --- | --- |
| `MEMBER_VISIBLE` / `PROJECT_PRIVATE` discovery | Combine active platform membership, project membership, inherited administrator read, visitor assignment/admission, project status and published lifecycle before page limiting |
| Visitor double gate | Exact resource/scope assignment + owner admission + audience + expiration predicates |
| Server self/admin views | Different scope and disclosed projection for applications, entitlements, bans, appeals and audit |
| Works/announcements/polls | Current vs historical/withdrawn revisions, own ballot vs aggregate vs protected association, with distinct field disclosure |
| Cursor pages | Stable order/tie-breaker plus authorized predicate, query context and reauthorization on every page |
| Shared values | UUID, nullable timestamps, decimal-string versions, enums and lifecycle values need consistent mapping |

These are requirements now; exact endpoint filter fields and actual repetitive mapper volume are still design/implementation work. They are sufficient to select and verify a new-domain approach before broad implementation.

**jOOQ costs/conditions:** maintain reproducible Flyway-to-codegen output and train the team on the DSL. Generated schema types do not prove authorization; raw SQL escape hatches still require bound values and review. Official 3.21 OSS matrices list Java21/PostgreSQL18 and Apache2.0 licensing; that is not a PG18.4 feature test or a performance result. [J1][J2][J3]

**Edition correction:**3.21 OSS excludes automatic Policies, audit/client-computed/hidden/redacted/readonly column conveniences, advanced transformations, selected procedural/spatial features and historical-version support. Basic generation/Condition/seek/locks/RETURNING were executed using OSS3.21.7; authorization/list-count predicates, safe DTO columns and business audit remain explicit application code. Paid audit-column automation would not replace domain reason/outcome/denial audit anyway. [Official edition list](https://www.jooq.org/doc/3.21/manual/reference/commercial-only-features/), [Policies](https://www.jooq.org/doc/3.21/manual/sql-building/queryparts/policies/), [actual validation](persistence-candidate-validation-2026-10-09.md).

**MyBatis 4.1.0 is a strong alternative** if the team favors mapper interfaces/XML and explicit SQL with less DSL/codegen upkeep. It supports ResultMap, TypeHandler, dynamic SQL, Spring transactions and PostgreSQL locking SQL. It is not “incompatible with Boot4”: the official4.x range covers Boot4/Spring7/Java17+, and released4.1.0 declares Boot4.1.0/Spring7.0.8/MyBatis-Spring4.1.0/core3.5.19. Exact LASLOG graph/type/cache behavior still requires a candidate integration test. MyBatis Java types do not compile-check mapper XML columns/joins; locking queries must bypass caches. [M1][M2][M3][M4]

JdbcClient remains suitable for focused fixed queries and can stay in existing D1-A; it is not the needs-based default for every future domain. MyBatis-Plus fits repetitive CRUD only when its interceptors/count rewrites/logical-delete conventions are reviewed. JPA/Hibernate remains viable for aggregate/entity lifecycle, but LASLOG still needs explicit native SQL for lock-sensitive claims/queue work and precise flush control. None wins without a focused same-schema correctness/maintenance probe. [B]

### 3.5 Flyway and Gradle

Flyway's versioned SQL, ordered history and checksums fit explicit PostgreSQL DDL, reviewable irreversible boundaries and isolated restore exercises. Liquibase is a valid alternative when changeset metadata, heterogeneous databases or organization-wide change governance are requirements; none is currently established. [G1][G2]

Gradle is selected on dependency graph locking, toolchain declaration and fit for a Java application plus separate plugin build. Maven can also manage BOMs/transitives reproducibly; it is not rejected for lacking capability. Lockfile is the resolved dependency contract, while changing/SNAPSHOT bytes still need immutable version/provenance/hash. [G3][G4]

### 3.6 Frontend and BFF

Choose a client-rendered **Vue3/TypeScript/Vite** application behind the same-origin Java BFF. Included pages are authenticated management/workflow screens; V1 does not include anonymous public content SEO. Vue/Vite has fewer framework/server conventions to justify than Nuxt when routes/layouts remain directly manageable. Nuxt4 is a good alternative if route/layout conventions materially reduce a multi-domain interface; its default universal mode is not required. Next.js can static-export but disables request-dependent server features in that mode; SvelteKit static deployment is also viable. No candidate page/build was run, so frontend choice has lower confidence and must be frozen at W03. [F1][F2][F3][F4]

Keep OAuth tokens/client secrets in the confidential BFF and browser in a host-scoped HttpOnly session cookie with CSRF protection. Public SPA+PKCE is standards-valid, but transfers refresh/session/recent-password isolation responsibilities to the browser architecture and does not match the accepted local BFF session model. [S4]

### 3.7 Work queues, cache and object storage

The transactional outbox keeps business state and accepted delivery work in PostgreSQL. Leased `SKIP LOCKED` jobs are adequate until measured backlog, independent consumer ownership or separate scaling requires RabbitMQ/Kafka. Rabbit publisher confirms and consumer ACK solve different delivery legs; neither is native transfer completion. Kafka transactions cover Kafka records/offsets, not arbitrary PostgreSQL plus game connection effects. [D3][Q1][Q2]

Redis Pub/Sub is explicitly at-most-once and therefore cannot be the only account revocation/disconnect transport. Redis Streams can persist messages but still needs idempotency, authorization revisions and execution receipts. Local version-bound cache is simpler for initial single-instance; multi-instance chooses shared cache only with a consistency protocol. [Q3]

Bounded private attachments begin behind a blob interface with staged upload/validation/reference states. A local volume fits single-instance operation; S3-like object storage becomes valuable with shared hosts/capacity/managed retention. S3 strong read-after-write for a key is not a transaction across objects or PostgreSQL, so application reconciliation remains necessary. [O1]

Micrometer/Actuator provides JVM/application instrumentation and registry portability; export to an available metrics platform. Keep metrics labels bounded; audit records remain a separate protected data product. [O2]

## 4. Executed Candidate Test

The original selection gate called for a small jOOQ/MyBatis probe using the same representative schema and PostgreSQL transactions before the first new business mapper:

1. Authorized project list: member-visible/private, admin read, visitor double gate and expiration.
2. Self/admin whitelist projections with distinct disclosure fields.
3. Invitation last-capacity race and binding active-owner uniqueness.
4. `FOR UPDATE`, guarded version update, audit+outbox atomic rollback.
5. UUID, nullable `timestamptz`, revision string, enum and JSON mapping.
6. Keyset authorization paging and separate authorized count behavior.
7. Cache bypass for authoritative/locking query; secret values absent from logs/results.
8. Repeated filter/projection/column change effort and generated-code maintenance.

These representative cases are now executed in the isolated [probe](../../tools/persistence-probe/README.md):33 tests passed/zero skipped, including real lock waits, one-query projections, mixed transaction rollback and generated-schema compilation. This is not full-domain authorization, secret-log or performance acceptance. Only compare p95/p99, plans/pool waits and memory with a representative workload; no measured performance winner exists.

## 5. Current Decision Summary (2026-10-09)

| Decision | Requirements-first result | Confidence |
| --- | --- | --- |
| Relational database | PostgreSQL18 | High |
| Java server/runtime model | Java21 + Spring MVC/Boot4 | High for integration/transactions; operational performance still unmeasured |
| New-domain persistence | Plain MyBatis starter 4.1.0 selected under ADR-0025 | Backend integration and six real-PG cases pass; explicit SQL/authorization/projection review and domain tests remain required |
| Existing D1-A persistence | Keep as-is | High for scope, not a claim it is the universal best |
| Migrations/build | Flyway + Gradle locks | High for explicit SQL/reproducible current build, Maven/Liquibase remain capable alternatives |
| Frontend | Vue3 + TypeScript + same-origin BFF; freeze Vue+Vite versus Nuxt at W03 | Medium; original research favored Vite, no accepted frontend choice or page build yet |
| Broker/cache/storage | PG outbox/local version cache/private blob interface first | Conditional on capacity, topology and RPO evidence |
| Plugin runtime | Velocity + LASVCPlugin single coordinator | Business decision retained; production runtime still must be proven |

## Primary Sources

The detailed reports record exact version/POM boundaries and the backend candidate matrix; the following are primary sources for the cross-stack claims:

- Database: [PostgreSQL locks](https://www.postgresql.org/docs/18/explicit-locking.html), [partial indexes](https://www.postgresql.org/docs/18/indexes-partial.html), [SELECT locking](https://www.postgresql.org/docs/18/sql-select.html), [MySQL InnoDB locking](https://dev.mysql.com/doc/refman/8.4/en/innodb-locking-reads.html), [SQLite appropriate uses](https://sqlite.org/whentouse.html), [MongoDB transactions](https://www.mongodb.com/docs/manual/core/transactions/).
- Java/Spring: [Boot4.1 system requirements](https://docs.spring.io/spring-boot/4.1/system-requirements.html), [JDK21 virtual threads](https://docs.oracle.com/en/java/javase/21/core/virtual-threads.html), [Spring MVC/WebFlux comparison](https://docs.spring.io/spring-framework/reference/web/webflux/new-framework.html), [Spring OAuth client](https://docs.spring.io/spring-security/reference/servlet/oauth2/client/authorization-grants.html).
- Persistence: [MyBatis ranges](https://mybatis.org/spring-boot-starter/mybatis-spring-boot-autoconfigure/), [4.1.0 POM](https://repo.maven.apache.org/maven2/org/mybatis/spring/boot/mybatis-spring-boot/4.1.0/mybatis-spring-boot-4.1.0.pom), [Spring transactions](https://mybatis.org/spring/transactions.html), [jOOQ DB/JDK/license](https://www.jooq.org/download/support-matrix).
- Migration/build: [Flyway versioned migrations](https://documentation.red-gate.com/flyway/flyway-concepts/migrations/versioned-migrations), [Liquibase Community changesets](https://docs.liquibase.com/community/user-guide-5-0/what-is-a-changeset), [Gradle9.6.1 dependency locks](https://docs.gradle.org/9.6.1/userguide/dependency_locking.html), [Maven dependency management](https://maven.apache.org/guides/introduction/introduction-to-dependency-mechanism.html).
- Frontend: [Nuxt CSR/SSR](https://nuxt.com/docs/4.x/guide/concepts/rendering), [Vue/Vite tooling](https://vuejs.org/guide/scaling-up/tooling.html), [Next static export limits](https://nextjs.org/docs/app/guides/static-exports.md), [SvelteKit static adapter](https://svelte.dev/docs/kit/adapter-static), [TypeScript type erasure](https://www.typescriptlang.org/docs/handbook/2/basic-types.html).
- Delivery/operations: [RabbitMQ confirms/ACK](https://www.rabbitmq.com/docs/confirms), [Kafka4.1 semantics](https://kafka.apache.org/41/design/design/), [Redis Pub/Sub](https://redis.io/docs/latest/develop/pubsub/), [S3 consistency](https://docs.aws.amazon.com/AmazonS3/latest/userguide/Welcome.html), [Micrometer](https://docs.micrometer.io/micrometer/reference/concepts.html), [Playwright isolation](https://playwright.dev/docs/browser-contexts).

The original 2026-10-08 research ran no candidate build. Subsequent 2026-10-09 evidence consists of the separate 33-test candidate probe and the selected backend's 53-test build including six MyBatis cases. These counts are distinct; no benchmark, production image/license inventory or live domain/SSO/game integration was performed.
