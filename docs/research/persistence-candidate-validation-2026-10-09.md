# jOOQ OSS / MyBatis Candidate Validation and Edition Limits

- Date: 2026-10-09.
- Purpose: execute the requested requirements-first candidate comparison and answer whether OSS lacks commercial capabilities.
- Status: isolated probe verified; no production mapper replacement, domain schema approval, controller or SSO runtime change.
- Chinese: [候选验证](../zh-CN/research/persistence-candidate-validation-2026-10-09.md).
- [Run guide](../../tools/persistence-probe/README.md), [build](../../tools/persistence-probe/build.gradle.kts), [database scenarios](../../tools/persistence-probe/src/test/java/org/las/log/probe/PersistenceCandidateTest.java).
- Subsequent decision: the user selected **plain MyBatis** under [ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md). The actual backend now has starter/configuration/type-handler integration and six PostgreSQL fixture cases, with 53 backend tests and the SDK probe passing. This report's 33-test comparison remains separate historical selection evidence.

## 1. Direct Answer

**Yes, OSS is not feature-equivalent to commercial jOOQ.** PostgreSQL support and Apache2.0 licensing alone do not establish availability of convenient Policy, audit/hidden/redacted/readonly/computed-column or transformation features. This update checks those boundaries explicitly.

Using only OSS artifacts, the probe establishes basic schema generation/typed fields/conditional SQL/keyset/locking/RETURNING/Spring transactions for representative LASLOG scenarios. It does not establish automatic authorization or business auditing. MyBatis passes the same correctness cases.

## 2. Executed Evidence

Fixed Java21/Boot4.1.1/Framework7.0.9/Jackson3.1.7/jOOQ3.21.7/MyBatis starter4.1.0(core3.5.19/Spring4.1.0)/Flyway12.4.0/pgJDBC42.7.13/PG18.4/Gradle9.6.1. Both starters are actually auto-configured, with independent Gradle-generated locks. The probe shares neither production sources nor migrations.

From `LASLOG/tools/persistence-probe`:

```powershell
& "../../back-end/laslog-server/gradlew.bat" build --offline --no-daemon --console=plain
```

**33 tests passed, zero failures/errors/skips:**30 database/configuration cases and3 compilation cases. Real PG Testcontainers run separately for codegen and tests against the same Flyway fixture. Two generation executions produce identical hashes for28 generated files. This is separate from prior47 LASLOG/backend and17 plugin counts.

| Scenario | jOOQ OSS | MyBatis |
| --- | --- | --- |
| Member/private/admin/visitor/suspended/unknown views | Explicit Condition passes | Shared XML predicate passes |
| Overlapping grants/no duplicate rows, one revoked/admission disabled | Pass | Pass |
| Authorization before LIMIT, keyset tie-breaker and authorized count | Pass | Pass |
| Quote/wildcard/attack-like filter text treated as literal bound value | Pass | Pass |
| Self/server-admin/platform-admin scopes and restricted column exclusion | Pass | Pass |
| One SQL execution for tested list/projection, no nested selects | Pass | Pass |
| UUID/enum/JSON/nullable and nonnull UTC microseconds/large revision | Generated types plus DTO conversion | ResultMaps/UUID-Instant handlers |
| Repeated actual FOR UPDATE after plain JDBC write in same transaction | Two executions | STATEMENT/no namespace cache, two executions |
| Last invitation place/unique completed redemption | Pass | Pass |
| Concurrent first claim/partial unique owner/RETURNING | Pass | affectData mapped SELECT passes |
| Competing guarded version update | Pass | Pass |
| Facts/audit/outbox rollback and mixed JDBC participation | Pass | Pass |
| Disjoint SKIP LOCKED worker claims | Pass | Pass |
| Exact deadline and recheck after verified DB lock wait | Pass | Pass |
| Missing schema field/wrong value type | javac refuses generated DSL | Deliberate bad column mapper loads but execution raises BadSqlGrammar |

Query capture stores templates, never bound values. It proves these projections/binds, not complete production error/trace redaction.

## 3. Edition Features Mapped to Requirements

| Feature | 3.21 OSS | LASLOG implication |
| --- | --- | --- |
| Basic table/record/enum generation/typed fields | Available, executed | Earlier schema/value error detection, still requires synchronized codegen |
| JOIN/EXISTS/Condition/bind values | Available, executed | Explicit reusable authorization predicates required on every applicable path |
| seek/FOR UPDATE/SKIP LOCKED/RETURNING | Available, executed | Covers representative paging/races/claims, not signed cursors/lease protocol |
| Automatic `Policy` row filtering/DML injection | Commercial only | Cannot rely on global auto-authorization; explicit list/count/detail/mutation policies and negatives |
| Audit-column actor/timestamp generation | Commercial only | Explicit columns/DB mechanism needed; paid audit columns are still not reason/outcome/denial/domain-event audit |
| Hidden/redacted/readonly/client-computed columns | Commercial only | Explicit DTO projections/restricted write entry points/DB permissions; generated records are not safe API objects |
| Advanced traversal/replacement/transforms/diagnostics | Commercial only | No automatic query rewrite security assumption; ordinary Conditions remain usable |
| Spatial/selected procedural-temporal DSL | Commercial only | No current GIS/DDL-builder requirement; Flyway raw PostgreSQL trigger DDL is independent |
| Historical dialect/JDK versions and contractual support | Edition/version limited |3.21 OSS fits PG18/Java21; review future major upgrades rather than promise indefinite old-version support |

Primary references: [3.21 commercial-only list](https://www.jooq.org/doc/3.21/manual/reference/commercial-only-features/), [Policies](https://www.jooq.org/doc/3.21/manual/sql-building/queryparts/policies/), [audit columns](https://www.jooq.org/doc/3.21/manual/code-generation/codegen-advanced/codegen-config-database/codegen-database-forced-types/codegen-database-forced-types-audit/). jOOQ builder restrictions do not remove PostgreSQL features or forbid legitimate raw SQL execution.

No commercial-source copying, reflection/license bypass or trial dependency is used. Options are explicit OSS business implementation, properly licensed editions or another library.

## 4. Maintenance Observations

- Both candidates share the explicit readable predicate between list and count. Neither OSS Conditions nor a MyBatis include prevents a developer omitting it; owning-service boundaries and negative tests remain necessary.
- OSS generated tables include restricted_evidence. Typed access does not hide it; this probe selects safe fields explicitly and never returns generated records.
- jOOQ adds codegen source set/tempPG/Flyway-to-generator/output maintenance. Reusing the same normalized/mutated Configuration for a second generation initially failed; fresh configurations solved it and28 file hashes match. This is an integration observation, not a runtime benchmark/defect claim.
- MyBatis adds three constructor ResultMaps and UUID/Instant handlers, plus the SQL fragment. Its bad SQL field is detected in actual DB execution rather than mapper compilation.
- Native jOOQ JSONB/enum types still require domain DTO mapping. MyBatis uses text JSON projection and enum-name mapping here, not every PG/custom-type case.
- Concurrent correctness comes from service transaction and database constraints/locks. Proven jOOQ differentiation is generated-schema errors caught earlier, not stronger database transactions.

## 5. Selection Outcome and Limits

**The user selected plain MyBatis as the new-domain default; see ADR-0025 and the [persistence contract](../persistence-contract.md).** The initial comparison favored jOOQ's composed SQL/schema checking; that ranking is historical. Missing paid features did not block the tested requirements, but codegen/DSL/edition upkeep is not the selected workflow.

MyBatis4.1.0 is equally correct in these cases and a viable default when stable hand-written SQL/minimal codegen/edition constraints are preferred and real DB tests guard SQL drift. No throughput or security ranking follows. If automatic global Policy is a technical goal, OSS does not meet it; evaluate paid jOOQ or a separately designed database-RLS approach rather than silently assuming it.

Before domain implementation, freeze the owning schemas/APIs/lock graph and read-write authorization/projection boundaries. The comparison remains under tools; selected MyBatis baseline wiring is now in the actual backend, while production domain mappers/tables/routes remain pending. No representative p95/p99/memory/large-plan/sustained capacity benchmark was run; no complete OIDC/signed cursor/persistent receipt/privacy retention/deletion suppression/native-transfer proof is claimed.

The original recommendation compared two capable candidates against designed conditional queries/projections and executed schema-checking evidence, rather than existing implementation or migration cost. A successful correctness probe does not quantify long-term maintenance effort or eliminate edition constraints; the accepted MyBatis decision retains explicit SQL review and real-database domain tests.

## 6. Reproduction

- [Fixture migration](../../tools/persistence-probe/src/shared/resources/db/probe/V1__representative_schema.sql)
- [jOOQ candidate](../../tools/persistence-probe/src/test/java/org/las/log/probe/JooqCandidate.java)
- [MyBatis adapter](../../tools/persistence-probe/src/test/java/org/las/log/probe/MyBatisCandidate.java) / [XML](../../tools/persistence-probe/src/test/resources/mappers/ProbeMapper.xml)
- [Shared transaction flow](../../tools/persistence-probe/src/test/java/org/las/log/probe/ProbeOperations.java) / [compilation tests](../../tools/persistence-probe/src/test/java/org/las/log/probe/GeneratedSchemaCompilationTest.java)
- [Locks](../../tools/persistence-probe/gradle.lockfile); local XML reports under `tools/persistence-probe/build/test-results/test`, generated code under `build/generated/jooq`.
- [seek](https://www.jooq.org/doc/3.21/manual/sql-building/sql-statements/select-statement/seek-clause/) / [row locks](https://www.jooq.org/doc/3.21/manual/sql-building/sql-statements/select-statement/for-update-clause/) explicitly list OSS support; [DB](https://www.jooq.org/download/support-matrix), [JDK](https://www.jooq.org/download/support-matrix-jdk) and [license](https://www.jooq.org/legal/licensing) are distinct from feature availability.
