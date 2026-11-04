# LASLOG Persistence Candidate Probe

Isolated, non-production comparison of jOOQ **OSS 3.21.7** and MyBatis starter **4.1.0** on Java21/Spring Boot4.1.1/Framework7.0.9/PostgreSQL18.4. This separate build uses no LASLOG application sources, production migrations, controllers, credentials or sibling SSO build. The representative schema is a disposable fixture, not a frozen domain schema.

The user subsequently selected plain MyBatis under [ADR-0025](../../docs/adr/0025-use-plain-mybatis-for-domain-persistence.md). Its baseline wiring and six PostgreSQL fixture tests are now in the actual backend. This comparison remains historical selection evidence; new domain work follows the [persistence contract](../../docs/persistence-contract.md).

## Run

From this directory with JDK21/Docker:

```powershell
& "../../back-end/laslog-server/gradlew.bat" build --no-daemon --console=plain
```

After dependency resolution, the verified command is:

```powershell
& "../../back-end/laslog-server/gradlew.bat" build --offline --no-daemon --console=plain
```

The existing LASLOG wrapper is only the Gradle launcher; it runs this directory's settings/build/locks. Missing Docker fails code generation/tests rather than skipping database acceptance. Workstation proxy/cache/JDK locations are external inputs.

## What It Proves

- Flyway migrates a disposable PostgreSQL container for jOOQ codegen; tests migrate a separate container from the same SQL. Two codegen executions produce identical hashes for 28 files with this input.
- Only `org.jooq:jooq/jooq-meta/jooq-codegen:3.21.7` are permitted by `verifyOssDependencies`; commercial/trial groups fail verification.
- Both auto-configured libraries use the same Spring transaction manager/DataSource, fixtures and Candidate interface.
- Explicit visibility predicates for members/visitors/admins, overlapping grants, exact deadlines, stable keyset pagination and authorized counts.
- Literal bound filter values and one query per tested list/projection, excluding a restricted column.
- UUID/native enum/JSONB/nullable microsecond UTC timestamp/large revision mapping.
- Real repeated lock queries after a JDBC write, final-place and active-owner races, conditional versions, SKIP LOCKED claims, audit/outbox rollback and mixed JDBC rollback.
- Deadline recheck after confirmed PostgreSQL lock waiting.
- Generated jOOQ schema rejects missing columns and wrong value types at javac; MyBatis's deliberate bad SQL compiles as a mapper but fails at database execution.

On **2026-10-09**, build passed **33 tests**, zero failures/errors/skips: 30 database/configuration cases plus 3 generated-schema compilation cases. Generated output and reports are under ignored `build/`.

## Edition Boundaries

No commercial Policy, audit/computed/hidden/redacted/readonly column automation, procedural DDL builder or paid query transformations are used. `JooqCandidate.readable` and the MyBatis `readable` fragment explicitly implement fixture access conditions. Typed fields do not prevent an omitted authorization predicate, and the generated record still contains restricted columns. Only selected DTO fields may leave repositories.

The fixture does not implement complete policy, OIDC, secure gateway registration, signed cursors, persistent idempotency receipts, retention, independent deletion suppression or physical transfer enforcement. The outbox check proves local transaction/claim behavior, not reliable external execution. There is no performance ranking, production capacity test, complete query plan study or live SSO/game acceptance.

Full bilingual result: [English](../../docs/research/persistence-candidate-validation-2026-10-09.md) / [中文](../../docs/zh-CN/research/persistence-candidate-validation-2026-10-09.md).
