# LASLOG Technology Stack Selection and Horizontal Comparison

- Research date: 2026-10-08; primary documentation, released POM/source and local worktree inspection.
- Status: evidence and engineering recommendations, not a new product ADR, dependency upgrade or framework migration. No candidate build, benchmark, browser/game run or SSO build was executed.
- Chinese: [技术栈选型调研](../zh-CN/research/technology-stack-selection-2026-10-08.md).
- Detailed backend evidence: [backend/persistence comparison](backend-persistence-stack-comparison-2026-10-08.md) / [中文专项](../zh-CN/research/backend-persistence-stack-comparison-2026-10-08.md).
- Owning [technical proposal](../v1-technical-implementation.md) and [implementation plan](../v1-final-implementation-plan.md).
- Subsequent executed evidence: [2026-10-09 OSS/MyBatis probe](persistence-candidate-validation-2026-10-09.md),33 tests/zero skipped. This supersedes only the original no-candidate-build boundary; no performance winner or production adoption is implied. Commercial Policy/audit/column conveniences are explicitly unavailable in OSS.
- Current decision (2026-10-09): [ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md) accepts plain MyBatis starter 4.1.0 for new domains. Actual backend wiring and six PostgreSQL integration cases pass in its 53-test build, with zero failures/errors/skips and the isolated SDK probe passing. The recommendations and untested-candidate statements below describe the original 2026-10-08 snapshot; the accepted decision and [persistence contract](../persistence-contract.md) govern current implementation. D1-A JdbcClient remains; production domain work and W03 frontend selection remain pending.

## 1. Recommendation and confidence

**Retain Java21 + Spring Boot/MVC + PostgreSQL + Flyway + Gradle. Preserve the implemented JdbcClient slice, but decide the new-domain data-access default now against complete V1 requirements. Recommend plain MyBatis as the leading SQL-preserving candidate for dynamic predicates/result mappings; prefer evaluating jOOQ if generated-schema SQL type checking is a primary goal. Exact candidate acceptance remains pending. Nuxt is an unimplemented recommendation; Vue+Vite is its closest simpler alternative.** This does not claim that every current technology is universally best.

Reasons are domain fit and incremental cost: atomic cross-domain transitions, active-owner uniqueness, explicit locks, mutation/audit/outbox in one transaction, reduction-before-success, session-owned tokens and a fixed Spring Servlet SDK. No controlled LASLOG comparison establishes that JDBC is faster than MyBatis, MVC faster than WebFlux or Nuxt faster than React. [L1][L2][B]

| Layer | Current fact/proposal | Confidence | Recommendation and reconsideration trigger |
| --- | --- | --- | --- |
| Architecture | Initial single-instance modular monolith | High | Retain; separate services for proven independent ownership/release/isolation/scaling needs |
| Backend | Java21/Boot4.1.1/Framework7.0.9 | High | Retain fixed-SDK/platform fit; JDK vendor/patch update is distinct from compiler baseline |
| HTTP | MVC/JDBC | High | Retain Servlet SDK/imperative transactions; reconsider with measured nonblocking streaming/concurrency benefit |
| SQL access | JdbcClient implemented; new-domain choice pending | Adjustable | V1 already requires composable visibility predicates and multiple projections; evaluate MyBatis/jOOQ before expansion, not after requirements appear |
| DB | PostgreSQL18.4 development/test | High for engine | Retain constraints/partial uniqueness/restore path; review production patches separately, no automatic latest-doc upgrade |
| Migration/build | Flyway12.4.0/Gradle9.6.1 | High | Retain migrations/locks/probe; multi-DB change governance or organizational standards may favor Liquibase/Maven |
| Identity | Independent SSO/Spring confidential BFF | High | Retain accepted ownership; public SPA+PKCE is valid but changes token/session responsibilities |
| Frontend | Proposed Vue3/TS/Nuxt4 static CSR | Medium, not implemented | Retain Vue/TS direction; Vue+Vite preferable when Nuxt routing/layout conventions add little |
| Tasks/cache | Proposed PG outbox/jobs/version-aware local cache | Medium, measured budget needed | Avoid initial broker; backlog/many independent consumers/multiple app instances may justify broker/shared cache |
| Files | Proposed private file volume | Medium | Bounded single-instance start; shared-instance/managed backup/capacity may justify S3-like storage |
| Plugin | Velocity4.1.0/Java-Kotlin25 | Retain entry choice, runtime unaccepted | Build and deployed artifact differ; verify early outcomes/both waiting/all transfers |
| Verification/metrics | JUnit/MockMvc/PG Testcontainers; proposed Vitest/Playwright/Micrometer | Strong domain fit, new config pending | Match proof layer; metrics are not audit and container tests are not live game proof |

## 2. Evaluation method and baseline

Priority: **domain correctness, fixed SDK/platform compatibility, inspectable SQL/transactions/cache semantics, maintenance/operations, measured capacity, actual team familiarity, version/license cost**. No staffing/familiarity/concurrency data supports numerical scores or speculative cost/benchmark rankings. [L1][L2]

Inspected source: Boot4.1.1/Security7.1.1/Jackson3.1.7/Tomcat11.0.26 catalog; Framework7.0.9/pgJDBC42.7.13/Flyway12.4.0 locks; Java21/Gradle9.6.1/PG18.4. SDK `.20261007.1` is compile-probe only, non-probe routes deny-all and no new frontend exists. Previous47-backend/17-plugin tests are historical evidence, not rerun here. [L3][B]

Boot4.1.1 requires Java17–26/Framework7.0.9+, supports Gradle8.x8.14+ and9.x/Maven3.6.3+, and embedded Tomcat11.0.x or Jetty12.1.x Servlet6.1. Platform range compatibility is not exact third-party-override acceptance. [S1]

## 3. Architecture, language and web comparison

| Option | Primary-source mechanism | LASLOG assessment/cost |
| --- | --- | --- |
| Modular monolith | Spring Modulith models public/internal/dependent modules and validates/tests structure; installing that library is not mandatory. [S2] | One DB transaction coordinates demotion/roles/links/entitlements/audit/outbox; larger release/failure unit requires module/resource budgets |
| Multiple services | Separate network/persistence/execution boundaries; broker delivery alone does not give exactly-once external effects. [Q1][Q2] | Independent teams/scaling/isolation can benefit; current design adds compensation/protocol/version/operations costs without proven need |
| Java21 | Fixed SDK/backend baseline; virtual threads favor many waiting I/O tasks, not faster individual code. [S3][L3] | Retain bytecode/language baseline; virtual threads optional/measured, database pool and SSO rate budget remain bounded |
| Java25/new runtime | JEP491 delivered in24 removes most synchronized virtual-thread pinning; Boot range includes25. [S1][S4] | Credible runtime candidate, requires SDK/drivers/deployment regression, no measured upgrade gain or approval here |
| Kotlin JVM | Java interoperability/nullability/platform types, Boot Kotlin support. [S5][S1] | DTO/nullability convenience if fluent team; compiler/serialization/proxy conventions, Java platform types still need review. SDK is not Java-language-only |
| MVC/JDBC | Spring recommends MVC for common blocking JDBC/JPA architectures and allows nonblocking HTTP clients. [B] | Existing Servlet SDK/filter/error/transaction fit; bounded I/O and async long-poll still need capacity proof |
| WebFlux/JDBC | Event-loop assumptions require nonblocking execution; offloading blocking calls does not fully exploit model. [B] | Adds scheduler/transaction-context boundaries while DB remains blocking |
| WebFlux/R2DBC | Reactive SQL/connection/transaction context is real transaction support. [B] | Consider full-chain nonblocking streaming benefit; SDK/reactive session/cancellation/driver/lock behavior unverified |
| Quarkus/Micronaut | REST/transactions/AOT or compile-time repositories officially exist. [B] | Viable Java alternatives; change Spring SDK adaptation as well as data access, no measured startup/memory advantage in LASLOG |

OIDC is framework-independent; choosing Spring uses the delivered HttpSecurity/Servlet hook surface with lower adaptation cost, not exclusive protocol capability. [B][S6]

## 4. Persistence comparison

JdbcClient, MyBatis, MP custom mappers, JPA native/custom repositories and jOOQ can implement explicit locks/guarded writes/transactions. **Explicit SQL or FOR UPDATE cannot justify excluding MyBatis.** No library automatically supplies LASLOG policy, active-owner uniqueness, signed cursor or outbox protocol. [B][D1]

| Candidate | Benefit | Cost/limit | Recommendation |
| --- | --- | --- | --- |
| JdbcClient/Spring JDBC | Small dependency surface/named binding/fixed SQL near transaction code | Manual dynamic composition/mapping; schema strings runtime-checked | Retain D1-A/near-term security work; not immutable full-V1 standard |
| MyBatis | Mapper/XML/ResultMap/TypeHandler/dynamic SQL, exact PostgreSQL and Spring transactions | Mapper configuration/runtime SQL/nested-select N+1/cache governance | Leading new-domain candidate for already-designed conditional visibility and result mapping |
| MyBatis-Plus | Generic CRUD/wrappers/optional plugins/custom SQL | Mutation/count rewrites/logical deletion/interceptor scope require review | Conditional on actual CRUD benefit/team familiarity, not automatic companion to MyBatis |
| JPA/Hibernate | Entities/relations/repositories/dirty checking | Persistence context/flush ordering/custom native queue paths, N+1 possible | Viable, lower incremental fit for present lock/state/queue-heavy slices |
| jOOQ | Codegen/schema-typed SQL composition/seek/lock DSL | DSL and reproducible migration-codegen upkeep, raw SQL still runtime-checked | Strong complex-projection candidate, no PG18 commercial-license requirement |

### 4.1 Exact compatibility evidence

Starter4.x official ranges: Boot4.0+/Java17+, MyBatis-Spring4.x Framework7.0+/core3.5+. Released **starter4.1.0** parent POM specifies Boot4.1.0/MyBatis-Spring4.1.0/core3.5.19/Java17, placing LASLOG4.1.1/7.0.9/21 within supported-line ranges. The site still shows4.0.0; exact release/POM supersedes stale page headers, and starter3.x Boot3 ranges do not invalidate4.x. [M1][M2][M3][B]

LASLOG's exact resolved graph/mapper scan/UUID/nullable timestamptz/records/rollback/cache bypass is untested for this candidate. MP also has a Boot4 starter from3.5.13 (3.5.17 inspected), not locally accepted. Official range compatibility is not completed runtime acceptance. [B]

MyBatis adoption conditions: same DataSource/transaction manager; service-owned multi-statement transactions; `#{}` values and allowlisted SQL structure rather than unsafe `${}`; local SESSION default separate from second-level regions; authoritative locking reads prefer STATEMENT/no second-level/bypass. `cacheEnabled=false` does not disable local cache. Cross-namespace/JDBC/maintenance writes need coherence. PostgreSQL RETURNING mapped as SELECT needs correct affectData/flush/cache treatment and actual type round trips. [M3][M4][M5][B]

**Existing-slice JdbcClient rationale:** fixed D1-A SQL/few mappings/verified transaction-recovery behavior support preserving that implementation. They do not justify the complete V1 default. Required project discovery, visitor double gates, own-versus-admin server records and restricted content/ballot views already imply conditional query predicates and multiple result projections. Exact user-selected search fields are still contract work; actual mapping duplication has not been measured. Evaluate the next-domain choice now using those planned workloads. [L1][L2][B]

### 4.2 Designed Demand Already Exists

| Existing design | Data-access requirement | Evidence |
| --- | --- | --- |
| Member-visible/private project discovery | Combine current platform membership, project membership, administrator read, visitor assignment/admission and lifecycle before pagination | [Project visibility](../project-visibility.md), sections 1-3 |
| Own versus server/platform-admin records | Different authorized scopes/projections for applications, entitlements, bans and appeals; selected filters remain to be frozen | [Whitelist visibility](../whitelist-management.md#visibility) |
| Visitor content access | Resource-specific effective assignments plus content-side admission and exact expiration predicates | [Capability catalog](../permission-matrix.md#visitor-capability-catalog) |
| Work/announcement/poll representations | Current/superseded/withdrawn/own-ballot/aggregate projections with different field disclosure | [Works](../work-management.md), [announcements](../announcement-management.md), [polls](../poll-management.md) |
| Shared database value types | Consistent UUID, nullable timestamptz, numeric revisions and enums across domain mappings | [Common contract](../common-api-contract.md#2-identity-identifiers-values-and-time) |

Conditional authorization is a present designed need even when expressed with a finite fixed SQL template rather than arbitrary query generation. Reusable conversions and projection mappings are predictable; duplicated handwritten mappers are not yet measured. MyBatis supplies typed Java mapper signatures/result/type conversion, not generated-schema validation of XML SQL columns and joins. jOOQ with code generation supplies stronger SQL/schema compile-time checking, while authorization remains application policy for either choice. These needs warrant selection before broad implementation; they do not prove a benchmark winner or require rewriting D1-A.

**jOOQ correction:** official3.21 OSS matrices list Java21/PostgreSQL18 and Apache2.0 runtime/meta/codegen. PG18 does not require paid edition. OSS3.22 lists Java25; older dialect/contractual support has edition limits. No PG18.4 feature/codegen probe was run. [M6][B]

## 5. Database and migration comparison

| Engine | Verified facts | LASLOG judgment |
| --- | --- | --- |
| PostgreSQL | Transactions/row locks/partial unique indexes/SKIP LOCKED; skipped rows yield incomplete views, suited to queue claims. [D1][D2][D3] | Natural active-owner/pending-state uniqueness, current PG SQL/migration/restore verification; still needs index/lock wait/backup/capacity operations |
| MySQL8.4/InnoDB | FOR UPDATE/SHARE/NOWAIT/SKIP LOCKED, locks released on commit/rollback. [D4] | Can implement same rules; different conditional-uniqueness schema/isolation/lock semantics require retesting. Organizational operations advantage can justify it |
| SQLite | Valid web/embedded use, one writer per database file at a time. [D5] | Good local/low-writer contexts; current worker/ballot/claim design and PG locking schema not equivalent, cannot replace PG acceptance tests |
| MongoDB | ACID multi-document/collection transactions supported. [D6] | Not excluded for missing transactions; relationship-heavy authorization/joins/reference enforcement would need different modeling |

PostgreSQL wins current total domain/tooling cost, not an unmeasured universal speed contest.18.4 is development/test input; newer documentation patch labels do not approve a DB change. [L3][D1]

Flyway versioned migrations run once/in order with history/checksums and immutable applied-file practice. Liquibase uses author/id/path changesets, SQL/XML/YAML/JSON and precondition/context/label mechanisms. Retain Flyway for V1–V3 and inspectable PG SQL/upgrade tests; Liquibase may fit multi-engine/governed changes. Neither rollback syntax nor ORM auto-DDL can recover permanently deleted business facts. Flyway remains schema authority for any mapper/ORM. [G1][G2][L1]

## 6. Frontend and BFF

No frontend exists; archived Nuxt is reference evidence, not verified team preference or an accepted new stack. [L3]

| Option | Official mechanism | Assessment |
| --- | --- | --- |
| Nuxt4/Vue3/TS static CSR | Default universal; `ssr:false` CSR and generated static output without Nitro endpoints. [F1] | Routing/layout conventions help many pages; build/dev Node only. Extra framework/module conventions require review; protected V1 lacks anonymous SEO requirement, so SSR is not the rationale |
| Vue3+Vite+Router/Pinia | Official create-vue uses Vite/TypeScript/vue-tsc. [F2] | Closest simpler alternative for pure SPA with explicit routes/layouts; equally fits Spring BFF |
| React+Vite/Next | Next supports static export with dynamic/request-server feature limits. [F3] | Choose actual React skills/components, not universal quality ranking; Next does not necessarily require resident Node |
| SvelteKit | Static adapter/SPA fallback and SSR configuration documented. [F4] | Viable with team/control/library acceptance, no LASLOG bundle/performance claim |

Retain Vue/TS direction; Nuxt-vs-Vite confidence is lower than backend/DB. Before W03, compare the same list/form/protected route/deep-link return rather than rewriting a finished app later. TypeScript annotations erase at runtime; generated client types do not replace runtime parsing/server authorization. [F5]

Retain independent SSO/confidential Spring BFF/server-owned OAuth tokens and local session under accepted policy. Public SPA+PKCE is officially valid but reassigns token/refresh/step-up responsibility outside that model. Cookies still need CSRF/secure headers/path-preserving proxy and do not eliminate XSS. [S6][L1]

## 7. Tasks, caching, files and observability

| Option | Capability boundary | Recommendation/trigger |
| --- | --- | --- |
| PG outbox/jobs | Same business transaction; SKIP LOCKED/leases, external side effects still at-least-once/idempotent. [D3][L1] | Low initial process/dual-write overhead, needs pool/vacuum/index/cleanup budget; sustained backlog/independent consumers may justify broker |
| RabbitMQ | Publisher confirms independent of consumer ACK; redelivery requires idempotent consumers. [Q1] | Useful task routing/consumer scale; broker confirmation not physical game execution |
| Kafka | Partition replay/idempotent producer/transactions; exactly-once external destinations require cooperation. [Q2] | Large event streams/independent replay, not automatic PG+Kafka/native-transfer atomicity |
| Redis | Pub/Sub at-most-once loses disconnected delivery; Streams persists stronger delivery primitives. [Q3] | Version-aware local cache first; multi-instance may justify shared cache/stream, never PubSub-only reliable revocation |
| File volume | Private blob abstraction and staging/reference cleanup close DB-file non-atomic boundary. [L1] | Bounded single-instance start; aggregate size unknown, shared instances/managed storage/RPO can favor objects |
| S3-like object storage | AWS S3 private/strong read-after-write/single-key atomicity, not cross-key/PG transaction. [O1] | Supports small as well as large files; IAM/network/cost/version deletion/lifecycle need review, AWS facts not universal S3-compatible guarantees |
| Micrometer/Actuator | Metrics facade/multiple registries/Observation. [O2] | Fits Boot; Prometheus/Grafana proposed view/collector. Existing OTLP stack may replace output without domain-instrumentation rewrite |

No broker/shared cache is a conditional initial recommendation, not guaranteed capacity. Actual connections/attachment totals/task throughput/operations staffing drive W06/W09/W17 decisions. [L2]

## 8. Build, plugin and verification

Gradle9.6.1 resolved-version locking matches existing catalog/toolchains/checksum probe. Maven has explicit versions/BOM/dependencyManagement and can be reproducible. Retain Gradle because active repositories already use it and verified tasks/locks exist, not Maven incapability. Locks do not fix changing SNAPSHOT bytes; fixed version/provenance/hash still matter. [G3][G4][L3]

Velocity EventTask/Continuation suspends event handling for asynchronous I/O, not proof of final target/race correctness. Preserve accepted single entry/Java-Kotlin25 plugin; official authentication/early failure/both waiting/profile-target conflicts require real runtime proof. Plugin25 does not force backend21 upgrade. [V1][L1]

JUnit/MockMvc cover policy/HTTP-security; actual PG Testcontainers covers constraints/locks/migrations, unlike H2/mocks. Vitest shares Vite config; isolated Playwright BrowserContexts directly fit independent-session acceptance. None substitutes for Minecraft runtime tests. [T1][T2][T3][B]

## 9. Actions and evidence limits

Retain platform/DB/migrations/build/implemented D1-A without upgrading from research. Evaluate the new-domain default now: plain MyBatis4.1.0 for existing conditional predicates/projections, or jOOQ3.21 if generated-schema SQL checking takes priority, not all libraries together. Reuse schema/SQL/transactions/freshness tests: claim race/audit-outbox rollback/real lock query/type round trips/CAS/authorized keyset-count/secret handling. Compare filter/column/projection changes and mapping/configuration effort; performance requires identical query plans/round trips/caches/cardinality, measured p95/p99/pool/lock waits. Mixing JDBC/MyBatis requires shared transaction and coherent/no cache over shared facts. Freeze Nuxt-vs-Vite before W03, query/broker budgets before W06/W09 and storage/RPO in W17, preserving W/R IDs. [L2][B]

All sources accessed2026-10-08; latest references move, exact tags/POMs are stronger version evidence. Mechanisms do not establish benchmarks/security acceptance. No full transitive-license, production-image or paid-support inventory was performed. [B]

## 10. Primary sources

| ID | Source |
| --- | --- |
| L1 | [Technical proposal](../v1-technical-implementation.md), [matrix](../permission-matrix.md) |
| L2 | [Implementation plan](../v1-final-implementation-plan.md) |
| L3 | [Catalog](../../back-end/laslog-server/gradle/libs.versions.toml), [build](../../back-end/laslog-server/build.gradle.kts), [locks](../../back-end/laslog-server/gradle.lockfile) |
| B | [Detailed backend primary-source registry](backend-persistence-stack-comparison-2026-10-08.md) |
| S1 | [Boot4.1 requirements](https://docs.spring.io/spring-boot/4.1/system-requirements.html) |
| S2 | [Modulith](https://docs.spring.io/spring-modulith/reference/fundamentals.html) |
| S3 | [Java21 virtual threads](https://docs.oracle.com/en/java/javase/21/core/virtual-threads.html) |
| S4 | [JEP491](https://openjdk.org/jeps/491) |
| S5 | [Kotlin interop](https://kotlinlang.org/docs/java-interop.html) |
| S6 | [Spring OAuth grants](https://docs.spring.io/spring-security/reference/servlet/oauth2/client/authorization-grants.html) |
| M1 | [MyBatis ranges](https://mybatis.org/spring-boot-starter/mybatis-spring-boot-autoconfigure/) |
| M2 | [Released4.1.0 POM](https://repo.maven.apache.org/maven2/org/mybatis/spring/boot/mybatis-spring-boot/4.1.0/mybatis-spring-boot-4.1.0.pom) |
| M3 | [MyBatis-Spring transactions](https://mybatis.org/spring/transactions.html) |
| M4 | [MyBatis configuration](https://mybatis.org/mybatis-3/configuration.html) |
| M5 | [Mapper XML](https://mybatis.org/mybatis-3/sqlmap-xml.html) |
| M6 | [jOOQ DB](https://www.jooq.org/download/support-matrix)/[JDK](https://www.jooq.org/download/support-matrix-jdk)/[license](https://www.jooq.org/legal/licensing) |
| D1 | [PG18 locks](https://www.postgresql.org/docs/18/explicit-locking.html) |
| D2 | [PG18 partial indexes](https://www.postgresql.org/docs/18/indexes-partial.html) |
| D3 | [PG18 SELECT](https://www.postgresql.org/docs/18/sql-select.html) |
| D4 | [MySQL8.4 locking](https://dev.mysql.com/doc/refman/8.4/en/innodb-locking-reads.html) |
| D5 | [SQLite](https://sqlite.org/whentouse.html) |
| D6 | [MongoDB transactions](https://www.mongodb.com/docs/manual/core/transactions/) |
| G1 | [Flyway migrations](https://documentation.red-gate.com/flyway/flyway-concepts/migrations/versioned-migrations) |
| G2 | [Liquibase Community](https://docs.liquibase.com/community/user-guide-5-0/what-is-a-changeset) |
| G3 | [Gradle9.6.1 locks](https://docs.gradle.org/9.6.1/userguide/dependency_locking.html) |
| G4 | [Maven dependencies](https://maven.apache.org/guides/introduction/introduction-to-dependency-mechanism.html) |
| F1 | [Nuxt4 rendering](https://nuxt.com/docs/4.x/guide/concepts/rendering) |
| F2 | [Vue tooling](https://vuejs.org/guide/scaling-up/tooling.html) |
| F3 | [Next export](https://nextjs.org/docs/app/guides/static-exports.md) |
| F4 | [SvelteKit static](https://svelte.dev/docs/kit/adapter-static) |
| F5 | [TypeScript erasure](https://www.typescriptlang.org/docs/handbook/2/basic-types.html) |
| Q1 | [RabbitMQ receipts](https://www.rabbitmq.com/docs/confirms) |
| Q2 | [Kafka4.1 semantics](https://kafka.apache.org/41/design/design/) |
| Q3 | [Redis Pub/Sub](https://redis.io/docs/latest/develop/pubsub/) |
| O1 | [S3](https://docs.aws.amazon.com/AmazonS3/latest/userguide/Welcome.html) |
| O2 | [Micrometer](https://docs.micrometer.io/micrometer/reference/concepts.html) |
| V1 | [Velocity events](https://docs.papermc.io/velocity/dev/event-api/) |
| T1 | [PG Testcontainers](https://java.testcontainers.org/modules/databases/postgres/) |
| T2 | [Vitest](https://vitest.dev/guide/) |
| T3 | [Playwright contexts](https://playwright.dev/docs/browser-contexts) |

[L1]: ../v1-technical-implementation.md
[L2]: ../v1-final-implementation-plan.md
[L3]: ../../back-end/laslog-server/gradle/libs.versions.toml
[B]: backend-persistence-stack-comparison-2026-10-08.md
[S1]: https://docs.spring.io/spring-boot/4.1/system-requirements.html
[S2]: https://docs.spring.io/spring-modulith/reference/fundamentals.html
[S3]: https://docs.oracle.com/en/java/javase/21/core/virtual-threads.html
[S4]: https://openjdk.org/jeps/491
[S5]: https://kotlinlang.org/docs/java-interop.html
[S6]: https://docs.spring.io/spring-security/reference/servlet/oauth2/client/authorization-grants.html
[M1]: https://mybatis.org/spring-boot-starter/mybatis-spring-boot-autoconfigure/
[M2]: https://repo.maven.apache.org/maven2/org/mybatis/spring/boot/mybatis-spring-boot/4.1.0/mybatis-spring-boot-4.1.0.pom
[M3]: https://mybatis.org/spring/transactions.html
[M4]: https://mybatis.org/mybatis-3/configuration.html
[M5]: https://mybatis.org/mybatis-3/sqlmap-xml.html
[M6]: https://www.jooq.org/download/support-matrix
[D1]: https://www.postgresql.org/docs/18/explicit-locking.html
[D2]: https://www.postgresql.org/docs/18/indexes-partial.html
[D3]: https://www.postgresql.org/docs/18/sql-select.html
[D4]: https://dev.mysql.com/doc/refman/8.4/en/innodb-locking-reads.html
[D5]: https://sqlite.org/whentouse.html
[D6]: https://www.mongodb.com/docs/manual/core/transactions/
[G1]: https://documentation.red-gate.com/flyway/flyway-concepts/migrations/versioned-migrations
[G2]: https://docs.liquibase.com/community/user-guide-5-0/what-is-a-changeset
[G3]: https://docs.gradle.org/9.6.1/userguide/dependency_locking.html
[G4]: https://maven.apache.org/guides/introduction/introduction-to-dependency-mechanism.html
[F1]: https://nuxt.com/docs/4.x/guide/concepts/rendering
[F2]: https://vuejs.org/guide/scaling-up/tooling.html
[F3]: https://nextjs.org/docs/app/guides/static-exports.md
[F4]: https://svelte.dev/docs/kit/adapter-static
[F5]: https://www.typescriptlang.org/docs/handbook/2/basic-types.html
[Q1]: https://www.rabbitmq.com/docs/confirms
[Q2]: https://kafka.apache.org/41/design/design/
[Q3]: https://redis.io/docs/latest/develop/pubsub/
[O1]: https://docs.aws.amazon.com/AmazonS3/latest/userguide/Welcome.html
[O2]: https://docs.micrometer.io/micrometer/reference/concepts.html
[V1]: https://docs.papermc.io/velocity/dev/event-api/
[T1]: https://java.testcontainers.org/modules/databases/postgres/
[T2]: https://vitest.dev/guide/
[T3]: https://playwright.dev/docs/browser-contexts
