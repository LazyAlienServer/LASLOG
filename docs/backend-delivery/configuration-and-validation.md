# D02/D04 fixed inputs and isolated validation conditions

2026-11-19. Preparation and read-only environment inspection; no service start, account operation or deployment. Raw actual path/version/hash/command results: `d02-d04-input-environment-evidence.json` (local evidence, not in this checkout).

## Actual fixed inputs

- JDK `<reviewed JDK 21 home>`; vendor release `Zulu21.32+17-CA`, Java `21.0.2+13-LTS`, x86_64 Windows. java.exe SHA256 `0a3ba19e2e344a5d58fa06d143553243b9921629c5e4c6e369b071a88890f2da`; javac/release hashes in evidence. No adjacent LASSSO build.
- Maven repository `<reviewed SDK Maven repository>`. Actual starter JAR 72530 bytes, SHA256 `7f4caa2dfff814499bc628e0654371cfadda6df4474b0b8eb0af1e09409fbe32`, matches approved pin.
- Existing repository Wrapper Gradle9.6.1 distribution SHA256 `9c0f7faeeb306cb14e4279a3e084ca6b596894089a0638e68a07c945a32c9e14`; Wrapper JAR 48462 bytes SHA256 `497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7`. `gradle.lockfile` SHA256 `76cd40245c8609dd8e9b055b666d971a7bae66f0011562b8d8f2ed705816bee6`. Actual build/settings/version-catalog hashes also recorded. Hash inspection is not `verifySsoStarterDependency` execution/alignment proof.
- Existing portable PG18.4 input `<reviewed portable PostgreSQL 18.4 executable>`, 10241536 bytes SHA256 `becadfa646f4576467452ec94c513b1414e8bfeedc36f63e94d37c55219206ff`, matches original provenance (local evidence, not in this checkout). Only a possible narrow-probe input; no copy/start here and never substitute it for Testcontainers/startup gate.

## Actual Docker condition

Read-only `docker context show`, `docker version`, `docker ps -a`, `docker volume ls` succeeded: desktop-linux, client/server29.9.3, Desktop4.99.0. Docker was already running; no Desktop/daemon/Compose start was issued. Listed containers were stopped; among them protected LASLOG/SSO/inspect containers and persistent volumes exist. They remain unowned and untouchable. Daemon reachability is not permission to reuse or prune resources.

Startup gate may use only its Testcontainers-owned disposable PostgreSQL18.4-alpine, independent logical suppression DB/roles, generated fixture credentials, temporary FS and random loopback application ports. Existing protected ports9000/54329/8088/8090/3443/54330/25565–25567 must never be fallback choices. Record actual container IDs, child PIDs, output and cleanup; no shared named volume, operator DB, real SSO/client/keys. No Compose, prune, stop-all, original-tree launch or privileged daemon changes.

## Non-secret configuration plan

| Required owner input | Existing template/source | Isolation rule |
|---|---|---|
| Business DB URL/user/password | `back-end/laslog-server/src/main/resources/application.yml` | Dedicated disposable DB for verification; no54330/54329. Password only in gate-private temporary config, never evidence. |
| Independent suppression DB URL/user/password/UUID/timeout | `config/server-deletion.yml.example`, `tools/deletion-ledger/schema.sql` | Separate DB/roles; not business Flyway, not restored together as proof of latestness. |
| Shared private storage absolute existing root and UUID | application.yml `LASLOG_WORK_STORAGE_ROOT/ID`; [recovery owner](../server-deletion-operations.md) | One writer, generated fixture directory/marker, no static/build/public default; whole-volume paired backups. |
| HTTPS public origin, reviewed issuer/client/endpoints | `config/bff.yml.example` | Production remains unset until owner supplies actual values; fixture uses existing gate settings, not real SSO. |
| Durable custody keyring/client secrets/gateway digest keys | bff/gateway examples | External secret custody only; no values generated into source or copied from operator configuration. |
| Feature opt-ins and explicit bounds | bff/gateway-login/admission/execution/access-expiry examples | Default disabled, complete enabled configuration required; no arbitrary production TTL/rates/targets. |
| Binding/port/TLS/forwarded headers | application.yml and BFF template | Test random loopback only. Production topology/TLS/key custody not invented. |

Examples are deliberately not deployable filled configuration. Missing mandatory DB inputs and partially enabled client/custody/ledger/policy settings must fail closed. Full app is one JVM/BFF in process; host-tool is independent non-Web maintenance, not a second website.

## Window/gates

One shared execution window. Freeze candidate source with Main and business owner before any compile/startup. Current permitted next narrow gate is existing `verifyApplicationStartup` only, after source inspection establishes owned isolation. Final D17 remains a separate later ordinary `build` with all existing gates/Testcontainers/actual startup and actual skip counts. Never claim narrow startup covers BFF business/security suites, all migrations/upgrades/recovery, live SSO/native or V1.
