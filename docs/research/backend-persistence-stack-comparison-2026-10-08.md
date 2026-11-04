# LASLOG Java Backend and Persistence Stack Comparison

- Research date: **2026-10-08**. Primary-source inspection only; no application, build, benchmark, SSO publication or runtime integration was executed.
- Status: findings and recommendations for synthesis, not an ADR, technology change or revision of accepted user decisions.
- Scope: Java backend execution and persistence libraries. Frontend, database-engine selection and operations remain outside this assigned comparison.
- Chinese findings: [后端与持久层专项](../zh-CN/research/backend-persistence-stack-comparison-2026-10-08.md); full-stack synthesis: [Technology stack selection](technology-stack-selection-2026-10-08.md).
- Update2026-10-09: [executed OSS/MyBatis comparison](persistence-candidate-validation-2026-10-09.md) passes33 tests with no skips, including PG18.4 auto-configuration/type/transaction/locking/codegen cases. Exact tested boundaries now have runtime evidence; untested whole-domain/performance claims remain excluded. Commercial Policies/audit/hidden-redacted-readonly-computed automation are not OSS capabilities.
- Accepted outcome (2026-10-09): plain MyBatis starter 4.1.0 is selected in [ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md) and integrated into the actual backend with six real-PG cases (53 backend tests, zero failures/errors/skips, isolated SDK probe passing). New domains use the [persistence contract](../persistence-contract.md); existing D1-A JdbcClient remains. Baseline, rankings and unverified lists below preserve the original research snapshot, not current candidate status. Domain schemas/mappers/authorization and workload acceptance remain pending.
- Evidence notation: `[L*]` identifies inspected LASLOG sources; other IDs identify official documentation, tagged source or publisher POMs. All were accessed on 2026-10-08; publication/version limits are recorded below.

## 1. Domain Constraints Before Technology Preferences

LASLOG's owning services must derive current authority from verified human identity and authoritative scope, keep business grants outside SSO tokens, and enforce reductions before reporting success. A cursor, version or receipt never grants authority. These are domain requirements, independent of persistence library. [L5] [L6]

| Required behavior | Evaluation criterion for every candidate |
| --- | --- |
| Exclusive first identity claim | Database-enforced active-owner uniqueness plus an atomic claim/credential-consumption transaction; an application precheck alone is insufficient. Logical active-link records remain proposals. [L5] [DB1] |
| Invitation capacity, terminal review, ballot replacement | Serialize the relevant existing anchors or perform guarded writes; inspect affected rows and recheck eligibility/deadlines after waits. The technical proposal specifies a lock graph, not a completed domain schema. [L5] |
| `FOR UPDATE` | Obtain actual database locks inside the owning transaction. PostgreSQL locks selected rows, not an absent future claim; uniqueness must cover competing inserts. [DB1] [DB2] |
| `FOR UPDATE SKIP LOCKED` | Suitable for proposed queue/outbox claims; PostgreSQL explicitly warns that skipping gives an inconsistent view and is unsuitable for general-purpose reads. It is not a substitute for first-claim conflict resolution. [L5] [DB3] |
| Mutation, successful audit and outbox | Commit all three in the same local database transaction. Claim work briefly, commit before external execution, and use durable lease/version receipts. These facilities remain proposed. [L5] |
| Authorized cursor paging | Apply current audience/scope/lifecycle predicates before limiting; use stable ordering and a tie-breaker, bind cursor context, reauthorize each page and any count. Signed cursors remain unfinished. [L6] |
| Authority freshness and reductions | Query/entity caches cannot become a second authorization authority; database commit does not itself prove browser/game invalidation or physical gateway enforcement. [L5] [L6] |

**Assessment:** JdbcClient, MyBatis, MyBatis-Plus custom mappers, JPA native/custom repositories and jOOQ all provide routes to these SQL operations and transaction boundaries. Explicit SQL is therefore **not an argument against MyBatis**. The comparison concerns mapping, cache behavior, generated SQL, integration and maintenance costs. [S1] [S2] [M6] [M7] [P1] [P3] [H2] [J4]

## 2. Actual LASLOG Baseline

| Item | Inspected source truth |
| --- | --- |
| Java/build | Toolchain and compiler release **21**; wrapper **Gradle 9.6.1** with distribution checksum. [L2] [L4] |
| Web/security | Catalog Boot **4.1.1**, Security **7.1.1**, Jackson **3.1.7**, Tomcat **11.0.26**; build imports Security/Jackson BOM overrides and overrides Tomcat. [L1] [L2] |
| Resolved framework | Lockfile records Spring Framework/JDBC/MVC/TX **7.0.9**, the above versions, HikariCP **7.0.2**, PostgreSQL JDBC **42.7.13**, Flyway core/PostgreSQL **12.4.0**. Jackson annotations remain separately versioned at **2.21**, not 3.1.7. [L3] |
| Database/migrations | Compose specifies PostgreSQL **18.4-alpine**. V1 creates the namespace, V2 observations, V3 epoch/generation barriers and deletion high-watermarks. Future domain tables are not implemented by these migrations. [L4] [L7] [L8] |
| Persistence implementation | `JdbcSsoAccessObservationRepository` uses named JdbcClient parameters, explicit mapping, `ON CONFLICT`, `FOR UPDATE` and public `@Transactional` entry methods. This is implemented evidence, not a hypothetical JDBC choice. [L8] |
| SSO input | Fixed `org.las:las-sso-spring-boot-starter:0.1.0-dev.20261007.1` appears only in `ssoStarterProbe`; the build compiles public SDK APIs, checks its hash/alignment and keeps it outside production runtime. [L1] [L2] [L3] [L7] |
| Implementation boundary | Health only, other routes denied; common API helpers and opt-in D1-A observations exist, while OIDC/onboarding/domain routes, persistent idempotency and signed cursors remain pending. The README records 47 tests with zero skips; this research did not rerun them. [L7] |

Official Boot 4.1.1 requirements cover Java 17 through 26, Spring Framework 7.0.9+, Gradle 8.14+ in 8.x or 9.x, and embedded Tomcat 11.0.x/Servlet 6.1. Thus the inspected baseline fits the published platform ranges; that is not verification of every overridden/transitive dependency. [S3]

## 3. Verified Compatibility Facts

### 3.1 MyBatis: The Boot 4 Incompatibility Claim Is Outdated

1. The official starter requirements table lists starter **4.0**, MyBatis-Spring **4.0**, **Spring Boot 4.0+**, **Java 17+**. Its older starter **3.0** row lists Boot **3.2-3.5**, so the Boot 3 starter line must not be used as evidence against the Boot 4 line. [M1]
2. The official GitHub release is **MyBatis Spring Boot 4.1.0**, published **2026-07-16**, non-prerelease. Release notes explicitly update Boot to **4.1.0** and MyBatis-Spring to **4.1.0**. [M2]
3. Both the release-tag parent POM and publisher's Central POM declare Java/release **17**, MyBatis core **3.5.19**, MyBatis-Spring **4.1.0**, and Boot BOM **4.1.0**. The actual starter module depends on Boot starter/JDBC, MyBatis autoconfigure, core and Spring integration. [M3] [M4]
4. MyBatis-Spring's official requirements list its **4.0** line with MyBatis **3.5+**, Framework **7.0+**, Java **17+**. The released **4.1.0** POM targets Framework **7.0.8**, Boot **4.1.0**, MyBatis **3.5.19** and Java **17**; Spring context/JDBC are provided dependencies. [M5]

**Conclusion, with limits:** `org.mybatis.spring.boot:mybatis-spring-boot-starter:4.1.0` is a credible supported-line candidate for LASLOG **Boot 4.1.1 / Framework 7.0.9 / Java 21**. Boot 4.1.1 and Framework 7.0.9 lie within the published ranges, and Java 21 exceeds the baseline. The release is built against the immediately preceding Boot/Framework patches, not an official certificate for LASLOG's exact locked graph. [M1] [M2] [M3] [M5]

The starter site still displays **4.0.0**, last published **2025-12-01**, while the released POM/GitHub show **4.1.0**. Treat the table as line-level requirements and the released artifact as exact version evidence. Moving `master` identifies a snapshot and is not the proposed artifact. No LASLOG compilation/startup/race probe with MyBatis was performed. [M1] [M2] [M3]

### 3.2 Other Candidates

| Candidate | Verified evidence and exact limit |
| --- | --- |
| JdbcClient | Framework 7.0.9 Javadoc exposes the fluent prepared-statement facade; already locked and implemented locally. [S1] [L3] [L8] |
| MyBatis-Plus | Official installation explicitly offers `mybatis-plus-spring-boot4-starter`, starting **3.5.13**, currently showing **3.5.17**. Its published 3.5.17 POM imports Boot **4.0.1** and depends on MyBatis-Spring **4.0.0**. Boot 4 support exists; exact Boot 4.1.1 alignment is untested here. Do not stack the plain MyBatis starter alongside it; official docs warn against duplicate integration dependencies. [P1] [P2] |
| Spring Data JPA/Hibernate | Boot 4.1.1 SQL docs support JPA; its published Hibernate module depends on Hibernate ORM **7.4.5.Final** and Spring ORM **7.0.9**. JPA is not installed in LASLOG; local `hibernate-validator` is validation, not Hibernate ORM. [S2] [H1] [L3] |
| jOOQ | Boot 4.1.1's published module depends on OSS `org.jooq:jooq:3.21.7`. Official jOOQ 3.21 matrices list OSS **PostgreSQL 18** and **Java 21**. The matrices establish major-version/platform support, not feature-by-feature PostgreSQL 18.4 acceptance. [J1] [J2] |

## 4. Horizontal Persistence Comparison

The capabilities column is sourced fact. Strengths, costs and fit are engineering assessments against section 1, not measured performance rankings.

| Option | Mechanism and capabilities | Main benefit for LASLOG | Main cost or constraint |
| --- | --- | --- | --- |
| **JdbcClient / Spring JDBC** | Named/positional prepared parameters; explicit SQL, RowMapper or class mapping; delegates to JdbcTemplate/NamedParameterJdbcTemplate. Lower-level templates handle batches and stored procedures. [S1] | Smallest adoption cost; existing SQL/transaction behavior remains easy to inspect. | SQL/schema names and complex mappings need explicit upkeep; many optional-filter variants can accumulate hand-built composition. |
| **MyBatis** | Typed mapper interfaces, XML/annotation/provider SQL, result/constructor mappings, TypeHandlers and OGNL dynamic SQL; integrates with Spring transactions. [M6] [M7] [M8] [M9] | Preserves exact PostgreSQL SQL while reducing repeated mapping and conditional-query boilerplate. | Adds mapper/configuration lifecycle and cache rules; ordinary XML SQL is not schema-checked by javac. Nested-select mappings need query-count review. |
| **MyBatis-Plus** | MyBatis enhancement with universal single-table CRUD mapper/service, lambda wrappers, optional pagination and optimistic-lock interceptors; custom SQL remains available. [P1] [P3] [P4] [P5] | Strong convenience for repetitive, stable CRUD modules if the team already understands its conventions. | Plugin order, count rewrites and generic mutation methods add review surface; state transitions still need dedicated services/SQL. |
| **Spring Data JPA / Hibernate** | Repository/derived queries, JPQL/native SQL, locking metadata, ORM persistence context, dirty checking and deferred flushing; service-level transactions span repositories. [S2] [H2] [H3] [H4] | Useful when entity relationships, aggregates and repeated entity lifecycle work dominate development. | Introduces flush ordering and managed-state semantics into lock-sensitive workflows; SQL-native queue/claim paths still require careful custom work. |
| **jOOQ** | SQL DSL, optional schema code generation, typed columns/projections, bind values, `forUpdate().skipLocked()` and `seek()`. Boot supplies DataSource/transaction integration. [J3] [J4] [J5] [J6] [J7] | Strongest schema-oriented composition for complex authorized joins, filters and projections. | Requires DSL expertise and reproducible migration-to-codegen workflow to realize schema type-safety; raw SQL escape hatches remain runtime-checked. |

### 4.1 Transactions and Locking Are Shared Capabilities

- Spring JDBC templates obtain/reuse the transaction-associated connection through Spring resource synchronization; JdbcClient delegates to those templates. [S1] [S4]
- MyBatis-Spring creates one SqlSession for a Spring transaction, commits/rolls it back with that transaction, and requires the transaction manager and SqlSessionFactory to use the **same DataSource**. Injected `SqlSessionTemplate` is thread-safe and selects the current transaction's session. [M6] [M10]
- MyBatis mapper calls outside a Spring transaction are automatically committed. Direct `commit`, `rollback` or `close` on the Spring-managed session is prohibited. Therefore, a mapper alone does not create the multi-statement domain/audit/outbox unit of work. [M6]
- **Assessment:** JdbcClient and MyBatis can participate in one transaction when correctly wired to the same DataSource/transaction manager. Mixing them needs cache coordination because plain JDBC writes do not execute MyBatis mapper invalidation logic. [S4] [M6] [M11]
- Spring Data JPA supports `@Lock`, native queries and custom repository implementations. Hibernate documents pessimistic locking and its provider-specific SKIP LOCKED mode; portability of JPA alone does not guarantee the exact generated lock query. [H2] [H3]
- Boot's jOOQ configuration uses a `TransactionAwareDataSourceProxy` and supplies a Spring TransactionProvider when a PlatformTransactionManager exists. Custom DSLContext/ConnectionProvider configuration must preserve that participation. [J7]
- Spring's default proxy transaction mode intercepts external calls through the proxy; self-invocation does not start the annotated transaction. Imperative transactions do not propagate automatically to new threads. These limits apply regardless of mapper branding. [S5]

### 4.2 Domain Mapping by Candidate

| Constraint | JdbcClient | MyBatis / MyBatis-Plus | JPA / Hibernate | jOOQ |
| --- | --- | --- | --- | --- |
| Exclusive insert/first claim | Explicit constraint + insert/conflict SQL. | Same constraint and explicit mapped SQL; MP generic save is not the whole claim transaction. | Same constraint; flush/exception timing and native claim path need deliberate handling. | Same constraint + DSL insert/conflict or bound SQL. |
| Lock graph / CAS | Explicit lock/guarded-update SQL and affected-row checks. | Identical SQL available; bypass mapper caches for lock/authority queries. | Pessimistic lock or native SQL; verify flush order and lock coverage. | DSL lock/guarded update; inspect rendered PostgreSQL SQL. |
| Audit/outbox atomicity | Owning service transaction. | Owning service transaction with same DataSource. | Owning service transaction; persisted audit/outbox entities or coordinated native writes. | Owning service transaction with Boot-integrated DSLContext. |
| Queue claim | Direct SKIP LOCKED query. | Direct mapped SKIP LOCKED query, including MP custom mapper. | Native query or verified Hibernate-specific lock mode. | `forUpdate().skipLocked()`. |
| Authorized keyset page | Auth predicates + keyset SQL. | Auth predicates + keyset SQL; RowBounds/Page alone is not a secure cursor. | Auth predicates + custom query or supported Scroll API; string-query scrolling has documented limits. | Auth predicates + `seek()`; cursor signing remains application work. |

These are suitability assessments derived from the mechanisms above, not executed examples. Constraints/locks are database facts; library support is established by [DB1] [DB2] [DB3] [S1] [M7] [M9] [P3] [H2] [H3] [J4] [J5]. No library supplies LASLOG's authorization policy, signed cursor or durable outbox protocol automatically. [L5] [L6]

## 5. Cache, Mapping and Parameter Safety

### 5.1 MyBatis Cache Semantics

- **Local/first-level:** created per SqlSession, caches repeated queries with the same inputs, default scope **SESSION**. Cleared on update, commit, rollback and close. SESSION can return the same cached object references; mutation affects subsequent reads. [M9]
- `localCacheScope=STATEMENT` limits sharing to one statement execution, preserving internal nested-query/cycle handling. `cacheEnabled=false` must not be described as disabling this local cache; local scope is a separate setting. [M8] [M9]
- **Second-level:** disabled by default in the sense that no namespace cache is installed until `<cache/>`/cache annotations or references configure it. Global `cacheEnabled` defaults true and allows configured caches; this does not mean every query has second-level caching by default. [M7] [M8] [M9]
- Default namespace cache uses LRU, capacity 1024 and no timed flush interval; select `useCache=true` and DML `flushCache=true` are statement defaults. Cache regions/invalidation are namespace-bound; `cache-ref` can share a region. [M7]
- Second-level changes are buffered transactionally. Core source stages entries/clears for commit and discards pending changes on actual rollback; the manual also documents read-only session completion nuance. This is **not database-wide coherence** or a guarantee that cached reads follow current authorization/locks. [M7] [M11]
- **Assessment:** locking SELECTs must hit PostgreSQL, not return a cached result. For authoritative/security repositories, prefer no second-level regions (`cacheEnabled=false` if appropriate for the factory), STATEMENT local scope, and explicit `useCache=false` on locking reads; review `flushCache=true` where a session-wide local cache might otherwise be reused. [M7] [M8] [M9] [L5]
- **Assessment:** writes through another mapper namespace, JdbcClient, maintenance SQL or another process need explicit coherence if caches are later enabled. A namespace TTL or transaction-aware cache alone does not meet LASLOG's reduction-before-success rule. [M7] [M11] [L5]

### 5.2 Binding and Typed Mapping

- JdbcClient binds positional/named **values** through PreparedStatement execution. Keep variable sort/column/table choices in server-owned allowlists; value binding is not a general SQL-structure sanitizer. [S1]
- MyBatis `#{value}` creates a PreparedStatement parameter; `${value}` substitutes unescaped text. Official docs warn against direct user input in substitution. Use `#{}` for values and fixed/allowlisted structural choices, including ORDER BY. [M7]
- MyBatis explicitly supports PostgreSQL DML `RETURNING` through a mapped `<select>`; core3.5.12+ provides `affectData=true` for transaction tracking. Its documented example also uses `flushCache=true`; review `useCache=false` for mutation/credential results. [M7]
- MyBatis TypeHandler/BaseTypeHandler customizes parameter and result conversion, including explicit JDBC/null types. Built-ins include Java-time handlers and enum-name handling; typed mapper signatures/constructor mappings improve Java contracts but do not prove SQL schema correctness. [M8] [M9]
- For LASLOG, verify UUID, nullable `timestamptz`, numeric revisions and enum persistence explicitly. pgJDBC documents `timestamptz` as `OffsetDateTime` and does not provide direct native `Instant` support; a generic framework Instant handler must not be assumed equivalent without round-trip checks. Existing LASLOG code converts UTC OffsetDateTime to/from Instant. [T1] [M8] [L8]
- MP lambda wrappers reference entity properties, but raw SQL methods/fragments remain escape hatches. Official wrapper docs prohibit trusting frontend SQL fragments and discourage transporting Wrapper objects as request contracts. [P3]
- JPA supports named/positional query parameters and native queries, but dynamically appended unsafe sort expressions require the same structural control. Modifying queries can leave managed entities outdated unless persistence-context handling is deliberate. [H2]
- jOOQ normally uses typed SQL construction and bind values. Its plain-SQL APIs can accept untreated strings and still require binding/review; generated schema metadata does not establish authorization or eliminate all runtime errors. [J3] [J6]

### 5.3 Generated SQL and Lifecycle Costs

MyBatis nested selects can produce N+1 queries; nested result mappings can instead assemble joins. Lazy loading does not eliminate N+1 when every nested value is subsequently accessed. This is a query-shape issue, not a universal MyBatis performance property. [M7]

Hibernate's persistence context is a transactional write-behind cache. Dirty checking emits DML on flush; the ActionQueue ordering can differ from Java mutation order, including insert-before-delete. For replace/release/reclaim flows, flush ordering and constraints must be reviewed together. [H4]

MP pagination defaults include count/join optimizations, and documentation warns about removed LEFT JOINs in count queries and interceptor ordering. Its optimistic-lock plugin supports specified method/parameter shapes, not every arbitrary custom update. Review authorized counts and guarded transitions explicitly. [P4] [P5]

**Assessment:** keep Flyway as the inspected schema authority for every candidate. Generated entity CRUD, logical-delete conveniences, timestamps or ORM auditing are not substitutes for LASLOG's terminal-state, privacy-retention, audit and outbox contracts. [L5] [L6] [L7]

## 6. jOOQ Licensing and PostgreSQL 18 Support

Verified official facts: OSS runtime, meta and codegen are **Apache-2.0**; generated output is the application's own code/license. Official licensing explicitly permits OSS use in commercial software. Commercial editions have separate terms, versioned dialect support and support offerings. [J8]

The RDBMS matrix lists **jOOQ 3.21 OSS minimum PostgreSQL 18**; 3.20 lists PostgreSQL 17. The JDK matrix lists `org.jooq` 3.21 for **Java 21**, while development 3.22 requires Java 25 for OSS. Do not infer Java 21 support for every future OSS release or perpetual support for older PostgreSQL versions. [J2]

**Assessment:** PostgreSQL 18 does not itself force LASLOG to buy commercial jOOQ. Boot's managed 3.21.7 is a plausible Java21/PG18 starting point, subject to exact artifact/codegen and needed-feature verification. The matrices do not promise PostgreSQL 18.4 bug-free acceptance or free contractual support. [J1] [J2] [J8]

The inspected Spring Framework7.0.9, MyBatis3.5.19, MyBatis-Plus3.5.17 and Hibernate ORM7.4.5 source licenses are also **Apache-2.0**. Do not import older Hibernate licensing claims into this version comparison. These license grants include an as-is warranty disclaimer; **assessment:** license compatibility and a purchased support SLA are separate questions, and no application-wide transitive-license or paid-support inventory was performed. [X1]

## 7. Spring MVC, WebFlux/R2DBC and Alternatives

| Stack | Official mechanism | LASLOG assessment |
| --- | --- | --- |
| **Boot / Spring MVC + JDBC** | Servlet/imperative web model; Spring recommends MVC for common architectures using blocking JDBC/JPA. MVC can also call WebClient and return reactive values. [S6] | Best current fit: retains the existing servlet security/common-API/transaction code and fixed Spring SDK surface. [L2] [L7] |
| **WebFlux + JDBC** | WebFlux assumes nonblocking event-loop work; blocking calls can be moved to a separate scheduler, but Spring says this does not make full use of the model. [S6] | Adds scheduling/context boundaries while JDBC remains blocking. No evidence that this improves LASLOG. Avoid transaction work straddling arbitrary threads. [S5] |
| **WebFlux + R2DBC** | DatabaseClient uses reactive SQL/binding; R2dbcTransactionManager binds a connection to subscriber context. Reactive transaction participants must share the same Reactor pipeline/context. [S5] [S7] | Mechanically capable of transactional SQL/locks, but changes repository, security/session and cancellation/error integration. Exact SDK reactive support and PG18 driver behavior are unverified. |
| **Quarkus** | Quarkus REST uses Jakarta REST/Vert.x and build-time integration; Narayana supplies declarative/programmatic Jakarta transactions. [Q1] [Q2] | Credible Java alternative with transaction support, but a framework migration and SSO adapter redesign, not a persistence-library swap. No LASLOG footprint/startup/latency advantage has been measured. |
| **Micronaut** | Micronaut Data precomputes repository queries at compilation; JDBC/R2DBC mappers explicitly omit ORM lazy loading, dirty checking, persistence contexts and first-level caching. Complex queries can use SQL DSLs. [N1] [N2] | Credible lower-overhead-mechanism alternative; introduces another compiler/integration model and requires the same domain SQL/transaction proof and SSO adaptation. No LASLOG capacity claim follows from AOT alone. |

The fixed SDK compilation probe uses `HttpSecurity` and servlet authentication-success contracts. This establishes the inspected Spring integration surface, not official WebFlux/Quarkus/Micronaut portability. SSO's OIDC protocol can remain independent, but replacement client/session/replay/revocation integration is a separate unverified cost. [L2] [L7]

Spring explicitly states reactive/nonblocking generally does **not** make applications run faster; expected benefits concern concurrency with fewer threads/memory under suitable I/O latency. Boot also supports opt-in virtual threads on Java21+, with documented Java21-era pinning caveats. Either change requires measured benefit, not a default migration recommendation. [S6] [S8]

## 8. Recommendations, Performance Evidence and Unknowns

### 8.1 Ranked Recommendations (Engineering Judgment)

1. **Retain Spring MVC and preserve the implemented JdbcClient slice.** Existing inspected transaction/recovery behavior supports retaining D1-A, not choosing the full V1 default by the size of today's scaffold. Lock sensitivity does not distinguish it from correctly configured MyBatis. [L5] [L7] [L8]
2. **Evaluate MyBatis 4.1.0 now as the leading SQL-preserving new-domain candidate.** V1 already designs conditional project visibility/visitor gates, own-versus-admin server records and multiple restricted content projections. Actual duplicate mapper volume and exact user-selected filters remain unmeasured/unfrozen; their implementation status does not negate the designed demand. Preserve cache bypass and service transactions, not a false Boot 4 incompatibility or lack-of-locks premise. [L5] [L6] [M1] [M3] [M6] [M7]
3. **jOOQ 3.21 is the strongest targeted alternative for composable, schema-typed complex queries.** It can outrank MyBatis when dynamic authorized joins/projections dominate and migration-to-codegen upkeep is acceptable. Its value proposition is query maintainability/type safety, not an unmeasured throughput claim. [J2] [J3] [J5]
4. **MyBatis-Plus is conditional on substantial repetitive CRUD benefit and existing team fluency.** It remains SQL-capable, but generic services/plugins must not define domain authority or transitions. The extra interceptors and Boot4.0.1-aligned POM need evidence before adoption. [P1] [P2] [P3] [P4] [P5]
5. **JPA/Hibernate is viable, but lower priority for these state/lock/queue-heavy slices.** Choose it when aggregate/entity-lifecycle benefits demonstrably outweigh persistence-context and flush-control costs; native SQL support means it is not technically excluded. [H2] [H3] [H4]

This ordering ranks **incremental fit to LASLOG**, not general ecosystem quality. A focused candidate spike, if later authorized, should use the same schema, transaction semantics, SQL/result shape and correctness tests. None was executed for this report.

### 8.2 Facts Versus Uncertainties

**Verified:** the local platform/locks/probe boundary; official MyBatis Boot4/Spring7/Java17+ support line and released 4.1.0 POM; MyBatis cache/binding/Spring transaction behavior; MP Boot4 artifact; Boot JPA/jOOQ integration; jOOQ3.21 OSS Java21/PostgreSQL18/Apache licensing. Citations above establish these facts, not deployment acceptance.

**Unverified:** MyBatis4.1.0 or MP3.5.17 with LASLOG's exact Boot4.1.1/Security7.1.1/Jackson3.1.7/Tomcat11.0.26 graph; custom mappings, lock-cache bypass and mixed JDBC rollback; jOOQ feature/codegen behavior on PG18.4; reactive/alternative-framework SDK contracts; native-image compatibility of the complete application.

**No measured library winner:** no controlled LASLOG benchmark exists in this research. Fewer mappings, AOT, caching or reactive I/O are mechanisms, not proof of lower p95/p99, higher throughput or less memory. Spring's reactive guidance explicitly requires a suitable workload. [S6]

Useful later measurements are statement/round-trip counts, query plans, lock/pool wait, transaction duration, mapping allocations, authorized paging under realistic cardinality, and sustained end-to-end latency/backlog under faults. Preserve identical correctness semantics, cache state and workload before comparing. These are proposed measurements, not reported results.

Remaining decision inputs: actual team familiarity, query complexity/volume, expected concurrent browser/game activity, hot-row contention and acceptable codegen/plugin upkeep. Keep current user decisions intact; this file supplies evidence for the user's separate bilingual synthesis.

## 9. Primary Source Registry

All links below were inspected on **2026-10-08**. Reference manuals can change; release-tag sources and versioned publisher POMs are stronger exact-version evidence. Local links are source truth for this worktree, not assertions about upstream defaults.

| ID | Primary source and evidence boundary |
| --- | --- |
| [L1] | LASLOG version catalog, fixed versions. |
| [L2] | LASLOG build and [compile-only SDK probe](../../back-end/laslog-server/src/ssoSdkProbe/java/org/las/log/probe/SsoSdkCompilationProbe.java); toolchain, overrides and isolated checks. |
| [L3] | LASLOG dependency lockfile, exact resolved configurations/versions. |
| [L4] | LASLOG wrapper and [Compose source](../../back-end/laslog-server/compose.yml), Gradle9.6.1/PostgreSQL18.4. |
| [L5] | V1 technical proposal, sections 1/3/5/7/9; accepted invariants distinguished from proposed schema/jobs. |
| [L6] | Common API contract and [permission matrix](../permission-matrix.md), paging/concurrency/authority boundaries. |
| [L7] | Backend README, current implementation and historical verification limits. |
| [L8] | Actual JdbcClient observation repository and [V3 migration](../../back-end/laslog-server/src/main/resources/db/migration/V3__sso_access_epoch_barrier.sql). |
| [S1] | Framework7.0.9 JdbcClient Javadoc. |
| [S2] | Boot4.1.1 tagged SQL reference, JDBC/JPA/jOOQ/R2DBC integration. |
| [S3] | Boot4.1.1 published system requirements. |
| [S4] | Framework7.0.9 tagged resource synchronization. |
| [S5] | Framework7.0.9 transaction implementation and [tagged annotation/proxy rules](https://raw.githubusercontent.com/spring-projects/spring-framework/v7.0.9/framework-docs/modules/ROOT/pages/data-access/transaction/declarative/annotations.adoc). |
| [S6] | Framework7.0.9 tagged WebFlux applicability/performance/concurrency guidance. |
| [S7] | Framework7.0.9 tagged R2DBC SQL and transaction reference. |
| [S8] | Boot4.1.1 tagged virtual-thread reference. |
| [M1] | Official starter guide, site4.0.0 published2025-12-01; line-level compatibility table. |
| [M2] | Official GitHub release4.1.0, published2026-07-16. |
| [M3] | Release4.1.0 publisher parent POM and matching [tagged source](https://raw.githubusercontent.com/mybatis/spring-boot-starter/mybatis-spring-boot-4.1.0/pom.xml). |
| [M4] | Published starter4.1.0 module POM, actual dependency list. |
| [M5] | Released MyBatis-Spring4.1.0 POM (Framework7.0.8) and [official requirements table](https://mybatis.org/spring/), site4.1.1-SNAPSHOT published2026-06-27. |
| [M6] | Official MyBatis-Spring transactions reference. |
| [M7] | Official core3.5.19 mapper XML reference, parameters/RETURNING/cache/nested mappings. |
| [M8] | Official core3.5.19 configuration, localCacheScope/TypeHandlers/defaults. |
| [M9] | Official core3.5.19 Java API, local cache/typed mappers/RowBounds. |
| [M10] | Tagged MyBatis-Spring4.1.0 SqlSessionTemplate guide. |
| [M11] | Tagged core3.5.19 CachingExecutor and [TransactionalCache source](https://raw.githubusercontent.com/mybatis/mybatis-3/mybatis-3.5.19/src/main/java/org/apache/ibatis/cache/decorators/TransactionalCache.java). |
| [P1] | Official MP installation, Boot4 starter from3.5.13 and dependency guidance. |
| [P2] | Published MP Boot4 starter3.5.17 POM. |
| [P3] | Official MP wrapper/custom SQL guidance and [CRUD introduction](https://baomidou.com/en/introduce/). |
| [P4] | Official MP pagination plugin defaults/rewrite limits. |
| [P5] | Official MP optimistic-lock plugin method/parameter limits. |
| [H1] | Boot4.1.1 Hibernate module publisher POM, ORM7.4.5.Final. |
| [H2] | Tagged Spring Data JPA4.1.1 query reference, native/custom queries/paging/context limits. |
| [H3] | Tagged Hibernate7.4.5 locks and Spring Data JPA4.1.1 [locking](https://docs.spring.io/spring-data/jpa/reference/jpa/locking.html)/[transactions](https://docs.spring.io/spring-data/jpa/reference/jpa/transactions.html). |
| [H4] | Tagged Hibernate7.4.5 flushing reference, ActionQueue and dirty checking. |
| [J1] | Boot4.1.1 jOOQ module publisher POM, OSS3.21.7. |
| [J2] | Official jOOQ RDBMS and [JDK support matrix](https://www.jooq.org/download/support-matrix-jdk), 3.21/3.22 boundaries. |
| [J3] | jOOQ3.21 code-generation/type-safe SQL guide. |
| [J4] | jOOQ3.21 FOR UPDATE/SKIP LOCKED manual. |
| [J5] | jOOQ3.21 SEEK/keyset manual. |
| [J6] | jOOQ3.21 binding/plain-SQL injection reference. |
| [J7] | Boot4.1.1 tagged jOOQ auto-configuration source. |
| [J8] | Official jOOQ legal licensing and [edition/support terms](https://www.jooq.org/download/). |
| [DB1] | PostgreSQL18 constraints, uniqueness/partial indexes. |
| [DB2] | PostgreSQL18 explicit row locks and transaction boundaries. |
| [DB3] | PostgreSQL18 SELECT locking/SKIP LOCKED restrictions. |
| [T1] | pgJDBC official query/Java-time guide; GitHub documentation source used after website transport failure. |
| [Q1] | Official Quarkus REST guide source, moving main, mechanism only. |
| [Q2] | Official Quarkus transaction guide source, moving main, mechanism only. |
| [N1] | Official Micronaut Data introduction source, moving master, mechanism only. |
| [N2] | Official Micronaut Data JDBC/R2DBC source, moving master, mechanism only. |
| [X1] | Tagged [Spring7.0.9](https://raw.githubusercontent.com/spring-projects/spring-framework/v7.0.9/LICENSE.txt), [MyBatis3.5.19](https://raw.githubusercontent.com/mybatis/mybatis-3/mybatis-3.5.19/LICENSE), [MP3.5.17](https://raw.githubusercontent.com/baomidou/mybatis-plus/v3.5.17/LICENSE) and Hibernate7.4.5 licenses. |

[L1]: ../../back-end/laslog-server/gradle/libs.versions.toml
[L2]: ../../back-end/laslog-server/build.gradle.kts
[L3]: ../../back-end/laslog-server/gradle.lockfile
[L4]: ../../back-end/laslog-server/gradle/wrapper/gradle-wrapper.properties
[L5]: ../v1-technical-implementation.md
[L6]: ../common-api-contract.md
[L7]: ../../back-end/laslog-server/README.md
[L8]: ../../back-end/laslog-server/src/main/java/org/las/log/identity/access/JdbcSsoAccessObservationRepository.java
[S1]: https://docs.spring.io/spring-framework/docs/7.0.9/javadoc-api/org/springframework/jdbc/core/simple/JdbcClient.html
[S2]: https://raw.githubusercontent.com/spring-projects/spring-boot/v4.1.1/documentation/spring-boot-docs/src/docs/antora/modules/reference/pages/data/sql.adoc
[S3]: https://docs.spring.io/spring-boot/system-requirements.html
[S4]: https://raw.githubusercontent.com/spring-projects/spring-framework/v7.0.9/framework-docs/modules/ROOT/pages/data-access/transaction/tx-resource-synchronization.adoc
[S5]: https://raw.githubusercontent.com/spring-projects/spring-framework/v7.0.9/framework-docs/modules/ROOT/pages/data-access/transaction/declarative/tx-decl-explained.adoc
[S6]: https://raw.githubusercontent.com/spring-projects/spring-framework/v7.0.9/framework-docs/modules/ROOT/pages/web/webflux/new-framework.adoc
[S7]: https://raw.githubusercontent.com/spring-projects/spring-framework/v7.0.9/framework-docs/modules/ROOT/pages/data-access/r2dbc.adoc
[S8]: https://raw.githubusercontent.com/spring-projects/spring-boot/v4.1.1/documentation/spring-boot-docs/src/docs/antora/modules/reference/pages/features/spring-application.adoc
[M1]: https://mybatis.org/spring-boot-starter/mybatis-spring-boot-autoconfigure/
[M2]: https://github.com/mybatis/spring-boot-starter/releases/tag/mybatis-spring-boot-4.1.0
[M3]: https://repo.maven.apache.org/maven2/org/mybatis/spring/boot/mybatis-spring-boot/4.1.0/mybatis-spring-boot-4.1.0.pom
[M4]: https://repo.maven.apache.org/maven2/org/mybatis/spring/boot/mybatis-spring-boot-starter/4.1.0/mybatis-spring-boot-starter-4.1.0.pom
[M5]: https://repo.maven.apache.org/maven2/org/mybatis/mybatis-spring/4.1.0/mybatis-spring-4.1.0.pom
[M6]: https://mybatis.org/spring/transactions.html
[M7]: https://mybatis.org/mybatis-3/sqlmap-xml.html
[M8]: https://mybatis.org/mybatis-3/configuration.html
[M9]: https://mybatis.org/mybatis-3/java-api.html
[M10]: https://raw.githubusercontent.com/mybatis/spring/mybatis-spring-4.1.0/src/site/markdown/sqlsession.md
[M11]: https://raw.githubusercontent.com/mybatis/mybatis-3/mybatis-3.5.19/src/main/java/org/apache/ibatis/executor/CachingExecutor.java
[P1]: https://baomidou.com/en/getting-started/install/
[P2]: https://repo.maven.apache.org/maven2/com/baomidou/mybatis-plus-spring-boot4-starter/3.5.17/mybatis-plus-spring-boot4-starter-3.5.17.pom
[P3]: https://baomidou.com/en/guides/wrapper/
[P4]: https://baomidou.com/en/plugins/pagination/
[P5]: https://baomidou.com/en/plugins/optimistic-locker/
[H1]: https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-hibernate/4.1.1/spring-boot-hibernate-4.1.1.pom
[H2]: https://raw.githubusercontent.com/spring-projects/spring-data-jpa/4.1.1/src/main/antora/modules/ROOT/pages/jpa/query-methods.adoc
[H3]: https://raw.githubusercontent.com/hibernate/hibernate-orm/7.4.5/documentation/src/main/asciidoc/userguide/chapters/locking/Locking.adoc
[H4]: https://raw.githubusercontent.com/hibernate/hibernate-orm/7.4.5/documentation/src/main/asciidoc/userguide/chapters/flushing/Flushing.adoc
[J1]: https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-jooq/4.1.1/spring-boot-jooq-4.1.1.pom
[J2]: https://www.jooq.org/download/support-matrix
[J3]: https://www.jooq.org/doc/3.21/manual/getting-started/use-cases/jooq-as-a-sql-builder-with-code-generation/
[J4]: https://www.jooq.org/doc/3.21/manual/sql-building/sql-statements/select-statement/for-update-clause/
[J5]: https://www.jooq.org/doc/3.21/manual/sql-building/sql-statements/select-statement/seek-clause/
[J6]: https://www.jooq.org/doc/3.21/manual/sql-building/bind-values/sql-injection/
[J7]: https://raw.githubusercontent.com/spring-projects/spring-boot/v4.1.1/module/spring-boot-jooq/src/main/java/org/springframework/boot/jooq/autoconfigure/JooqAutoConfiguration.java
[J8]: https://www.jooq.org/legal/licensing
[DB1]: https://www.postgresql.org/docs/18/ddl-constraints.html
[DB2]: https://www.postgresql.org/docs/18/explicit-locking.html
[DB3]: https://www.postgresql.org/docs/18/sql-select.html
[T1]: https://raw.githubusercontent.com/pgjdbc/pgjdbc/master/docs/content/documentation/query.md
[Q1]: https://raw.githubusercontent.com/quarkusio/quarkus/main/docs/src/main/asciidoc/rest.adoc
[Q2]: https://raw.githubusercontent.com/quarkusio/quarkus/main/docs/src/main/asciidoc/transaction.adoc
[N1]: https://raw.githubusercontent.com/micronaut-projects/micronaut-data/master/src/main/docs/guide/introduction.adoc
[N2]: https://raw.githubusercontent.com/micronaut-projects/micronaut-data/master/src/main/docs/guide/dbc.adoc
[X1]: https://raw.githubusercontent.com/hibernate/hibernate-orm/7.4.5/LICENSE.txt
