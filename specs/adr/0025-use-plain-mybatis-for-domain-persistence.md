# ADR-0025: Use Plain MyBatis for Domain Persistence

- Date: 2026-10-09
- Status: Accepted by the user ("Then MyBatis"); backend integration verified, domain implementation remains pending.
- Chinese: [普通 MyBatis 数据访问](../zh-CN/adr/0025-use-plain-mybatis-for-domain-persistence.md).
- Implementation rules: [Persistence contract](../engineering/persistence-contract.md).

## Decision

Use **plain MyBatis**, not MyBatis-Plus, as the default for new LASLOG business persistence. Application services own authorization and Spring transactions. Mapper interfaces/XML own explicit parameterized SQL and result mapping; PostgreSQL/Flyway remain the constraint/schema authority. JdbcClient is permitted for small fixed infrastructure queries and the existing D1-A repository. Both must use the same Spring-managed DataSource and transaction manager when coordinated.

Pin `org.mybatis.spring.boot:mybatis-spring-boot-starter:4.1.0` in the version catalog and generated locks. The resolved core is3.5.19/MyBatis-Spring4.1.0 on Boot4.1.1/Framework7.0.9. Runtime contains no jOOQ or MyBatis-Plus. The separate jOOQ/MyBatis probe remains historical selection evidence.

## Rationale

Complete V1 already needs conditional authorized queries, scope-specific projections, keyset paging and precise PostgreSQL lock/guarded-write semantics. Explicit SQL is directly reviewable and can be examined/tuned with PostgreSQL plans. MyBatis adds reusable XML fragments, ResultMaps and TypeHandlers without requiring a schema-codegen pipeline or an additional SQL DSL.

AI assistance can generate mapping/CRUD boilerplate, but does not eliminate SQL, authorization or race errors. Real database tests, negative permission cases, explicit disclosure and query review remain mandatory. This decision is not a claim that MyBatis has higher throughput than jOOQ or JDBC.

## Alternatives

- jOOQ OSS passes the representative probe and offers earlier generated-schema type checking; its codegen/DSL/edition constraints are not selected for the default workflow. Commercial Policy/audit/column conveniences are not assumed available.
- JdbcClient is appropriate for focused fixed SQL, but does not provide the selected reusable mapper/mapping organization for the complete domain layer.
- MyBatis-Plus adds generic CRUD and optional rewriting plugins; these are not required by V1. Do not introduce it implicitly or replace domain transitions with generic services/logical deletion.
- JPA/Hibernate remains capable, but its managed-state/flush model is not the chosen approach for lock-sensitive explicit SQL commands.

## Consequences and Evidence

Second-level caches are disabled; local cache is STATEMENT; MyBatis parameter logging is disabled. Mapper discovery requires `@Mapper`; XML lives under `mybatis/<domain>/`. UUID and UTC Instant handlers are registered centrally. Lock queries use `useCache=false/flushCache=true`; mutable RETURNING selects use `affectData=true`. Domain result projection, pagination/count authorization, deadlines and affected-row checks remain explicit.

On 2026-10-09 actual backend `build verifySsoStarterDependency --offline --no-daemon --console=plain` passed **53 tests, zero failures/errors/skips**, including six new real-PostgreSQL mapping/configuration/RETURNING/mixed rollback/cache/version race tests. The SDK probe requires the reviewed repository supplied externally via `-PlasSsoArtifactRepository`; see the [backend run guide](../../back-end/laslog-server/README.md#plain-mybatis-persistence-baseline--2026-10-09). These tests use only test-source fixture tables/mappers. No production domain mapper/controller/schema migration or OIDC flow was added. Default deny-by-default routes and default-disabled D1-A remain intact. SSO was consumed read-only, not built or started.

The 05:27 UTC revalidation used `--rerun-tasks`: all 10 build/probe tasks executed, and seven fresh XML suites again report 53 tests with zero failures/errors/skips. Actual PostgreSQL accounts for 33 backend cases, including the six MyBatis cases; this is distinct from the separate 33-test candidate comparison. Boot JAR inspection confirms the selected MyBatis libraries/configuration/handlers are packaged and test fixtures/jOOQ/MyBatis-Plus/SSO starter are excluded.

At 06:49 UTC the subsequent [W02-A custody slice](../web-security/security-state-contract.md) added the first production internal MyBatis Mapper/XML and V4 security-state tables, reaching the historical 71-test build. W02-B then added V5–V6 refresh state and 17 cases; the current complete backend passes 88 tests with zero failures/errors/skips and SDK verification. The above 53-test/no-production-mapper statement is initial integration evidence. Custody remains default-disabled; business/OIDC routes and complete domain acceptance remain pending.
