# ADR-0022: Build V1 as an Independent Modular Backend

- Date: 2026-10-01
- Status: Accepted new-build/archive and fresh-data direction; foundation implemented, remaining D0 contracts pending
- Details: [architecture](../engineering/v1-technical-implementation.md)

## Context

Legacy LASLOG has two independent Boot 3.5.11/Java 17 Maven apps with local credentials and mixed persistence. At the initial D0 review, the Java 21/Boot 4.1.0 starter had no publication; it now supports a verified local Maven publication and opt-in LASLOG dependency probe, not hosted production provisioning. Gateway/domain rules cannot be assumed implemented by the old code.

## Decision and implementation boundary

The user selected new implementation/backup archive/no old business migration. Backend is independent Gradle/Java21/Boot4.1.1/PG18/Flyway with explicit persistence boundaries, fixed `.20261007.1` alignment. Future BFF/domain/gateway remain one modular app. ADR-0026 now selects the new Nuxt static frontend, verified locally under W03; archive reference only, real authentication pending.

Use explicit local composite substitution for the starter and reproducible artifact publication for CI/releases. Supply V1-preserving proxy routes instead of inheriting the existing `/api` strip rule. No MongoDB/Redis infrastructure is required by the initial candidate baseline. Bounded attachments use a governed storage interface whose production realization is designed separately.

## Alternatives and consequences

- Refactoring the existing user app would require adapting framework/security versions and separating local credentials/legacy data while preserving live behavior. A clean app makes this boundary explicit, at the cost of a migration/cutover project.
- Independent services increase cross-service consistency/operations before a first slice; one application retains transactional domain/audit/outbox boundaries without claiming distributed gateway enforcement is solved.
- V1 starts fresh; no legacy business-data migration is planned. Archiving source authorizes neither deletion of game saves nor import of old credentials/permissions into SSO/LASLOG.
- Local source/artifact starter delivery now works; immutable hosted release delivery and application-owned security/persistence integration remain open. Matching the framework does not make its default filter chain sufficient.

## Acceptance

The new-build/data directions are confirmed, common wire helpers and local starter delivery have verification evidence. Cursor/idempotency persistence, production artifact provisioning and D1 integration remain open; this ADR does not approve all proposed parameters or production release. See the project README and D1 working contract.
