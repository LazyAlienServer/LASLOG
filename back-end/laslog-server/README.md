# LASLOG backend

Independent Java 21 / Spring Boot 4.1.1 / Gradle 9.6.1 application with PostgreSQL 18.4 and Flyway. See the [architecture](../../specs/engineering/v1-technical-implementation.md), [V71 HTTP API](../../specs/api/README.md) and [operator runbook](../../docs/operations/runbook.md).

## Current application distribution — T06

The ordinary `bootJar` and `bootRun` compose the existing core + `src/ssoAdapters` + `src/ssoRuntime` + fixed external SSO SDK in the **same LASLOG process**. BFF is not a second backend service and SSO remains independently owned. There is no `lasSsoBffRuntime` build switch, `-bff.jar`, `gradle-bff.lockfile` or SDK source/composite-build mode. `gradle.lockfile` owns the fixed external dependency graph.

| Task / artifact in `build/libs/` | Role |
| --- | --- |
| `bootJar` → `laslog-server-0.1.0-SNAPSHOT.jar` | Executable application, `org.las.log.LasLogApplication`; core, SDK, adapters and BFF runtime together |
| `jar` → `laslog-server-0.1.0-SNAPSHOT-core.jar` | Core library, not an executable website or alternate application distribution |
| `hostToolJar` → `laslog-server-0.1.0-SNAPSHOT-host-tool.jar` | Independent `PlatformHostApplication`, `WebApplicationType.NONE`; no SSO starter, OAuth2 dependencies or BFF classes |

The host tool keeps its separate classpath and entrypoint: no application component scan, browser BFF, session-custody startup, security workers or Flyway migrations. It uses an already migrated database and protected external host configuration; packaging it alongside the app does not start it or authorize host operations. See the [host contract](../../specs/platform/host-recovery-contract.md).

**Packaging is not configuration or deployment acceptance.** Feature opt-ins, including `laslog.bff.enabled` and onboarding/gateway policies, remain false. Disabled configuration retains the deny-by-default route boundary; an unconfigured JAR is not a usable complete website. Missing mandatory database inputs or incomplete explicitly enabled policy/custody/client/ledger settings fail closed. Supply reviewed HTTPS origin, dedicated SSO client/endpoints, durable keys and every enabled feature's external settings before using those routes. This cutover does not change authorization, session/refresh/logout/CSRF/Origin, password evidence, recovery, audit or migration behavior. Static frontend/edge, real SSO and target-host acceptance remain their owning gates.

The external SDK remains `org.las:las-sso-spring-boot-starter:0.1.0-dev.20261007.1`, SHA-256 `7f4caa2dfff814499bc628e0654371cfadda6df4474b0b8eb0af1e09409fbe32`. `verifySsoStarterDependency` compiles public SDK APIs, verifies those bytes and checks Boot 4.1.1 / Security 7.1.1 / Framework 7.0.9 / Tomcat 11.0.26 / Jackson 3.1.7 / Log4j 2.25.5 alignment on the **actual complete application distribution graph** and independent core graph, not an unused probe graph. `bootJar`/`bootRun` depend on that check. Select the reviewed extracted `sdk/maven` repository explicitly; no source build, moving sibling HEAD, implicit Maven Local or arbitrary cached JAR is a substitute. `-PlasSsoPomOnly=true` remains the supported metadata-consumption variant for the same fixed artifact.

## Local setup

Set `JAVA_HOME` to JDK 21, start Docker and supply the reviewed external SDK repository. From this directory, the local profile is useful for database/probe development only, not a configured secure website:

```powershell
docker compose up -d
.\gradlew.bat bootRun --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven> --args="--spring.profiles.active=local"
```

PostgreSQL binds only `127.0.0.1:54330`, uses `laslog` database/user and an explicitly local-only password; it has a separate named volume from SSO's Compose. The app binds `127.0.0.1:8090`. Verify `/actuator/health/readiness`; it includes the database health. The broader `/actuator/health` path is not anonymously exposed.

Non-local startup requires `LASLOG_DB_URL`, `LASLOG_DB_USER` and `LASLOG_DB_PASSWORD`. `LASLOG_BIND_ADDRESS` and `LASLOG_PORT` are explicit deployment overrides; defaults remain loopback/8090. Forwarded headers are not trusted by default. Non-local session cookies are secure, host-only and separately named. Feature configuration remains default-disabled; the local profile's insecure cookie cannot silently satisfy the enabled BFF's secure host-cookie policy. Missing settings never fall back to archived remote services. Use a protected external configuration for a configured application:

```powershell
.\gradlew.bat bootRun --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven> --args="--spring.config.additional-location=file:<protected-application-config>"
.\gradlew.bat bootJar --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
java -jar build/libs/laslog-server-0.1.0-SNAPSHOT.jar --spring.config.additional-location=file:<protected-application-config>
```


See [isolated browser/SSO setup](../../docs/operations/runbook.md#isolated-browser-and-sso-setup) before enabling real-SSO integration. Keep the external configuration, keys and data outside build output; do not run `clean` over an existing local environment stored there.

## Verification

```powershell
.\gradlew.bat build --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
# check runs the same verification gates without requesting the build lifecycle:
.\gradlew.bat check --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
# Same fixed SDK, POM-only metadata variant:
.\gradlew.bat build --no-daemon --console=plain -PlasSsoPomOnly=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
# Independent host artifact, no BFF build switch:
.\gradlew.bat hostToolJar --no-daemon --console=plain
```

Standard `build`/`check` include `verifySsoSessionAdapters`, `verifySsoBffRuntime`, `verifyHostTool`, `verifyApplicationDistribution` and `verifyApplicationStartup`. The startup gate requires Docker (not disabledWithoutDocker): it runs the actual executable and no-build-flag bootRun with disposable PostgreSQL/independent suppression and external fixture configuration, verifies anonymous identity/protected denial and missing-input failure, then stops its child processes. It does not prove browser/static/Origin/live SSO/native acceptance. Artifact verification checks entrypoints, SDK/OAuth2/BFF inclusion versus host isolation and test/probe exclusion. Environment-dependent native/browser suites remain explicit, not implied by these gates.

The database test starts its own PostgreSQL Testcontainer rather than using Compose. It is disabledWithoutDocker: inspect skipped counts and rerun with Docker before claiming startup/migration verified. Do not use H2 or a shared development database as a substitute. The MVC slice verifies fail-closed security without Docker.

Dependencies are locked. Regenerate deliberately with `.\gradlew.bat dependencies --write-locks` and inspect diffs. Repository declarations belong in `settings.gradle.kts`; versions are in `gradle/libs.versions.toml`. Flyway owns versioned SQL; there is no automatic ORM schema update.

### Plain MyBatis persistence baseline — 2026-10-09

[ADR-0025](../../specs/adr/0025-use-plain-mybatis-for-domain-persistence.md) selects ordinary MyBatis, not MyBatis-Plus or jOOQ. Existing focused JDBC, explicit native PostgreSQL types, and one Spring-owned transaction remain supported. Use the [persistence contract](../../specs/engineering/persistence-contract.md) for mapper/cache and authorization rules.

### Native integration verification

The explicit native suites require the reviewed plugin checkout and fixed provider inputs, generated static frontend, pinned observer/Via/Paper inputs for gameplay, JDK 25 for the native process, compatible Node/Chromium, and isolated Docker resources. They are not part of standard `build` or `check`. From this directory, with JDK 21:

```powershell
.\gradlew.bat verifyGatewayTransferNativeFlow --offline --no-daemon --console=plain -PlaslogNativePluginRoot=<reviewed-plugin-checkout> -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<node-executable> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

`-PlaslogTransferNativeMode=positive` runs only the positive diagnostic. Check actual client arrival separately from Paper's join event; exercise the held-ALLOW guard with the full suite. See [direct admission](../../specs/minecraft-gateway/direct-minecraft-admission-contract.md) and [execution commands](../../specs/minecraft-gateway/gateway-execution-command-contract.md). This fixture does not certify a production provider, Paper waiting, real accounts or production forwarding.

## Private data

Use an existing absolute private `LASLOG_WORK_STORAGE_ROOT` and matching `LASLOG_WORK_STORAGE_ID`; neither source trees, static outputs nor build directories are storage defaults. Keep one writer. See the [work contract](../../specs/collaboration/work-management.md) and [all-owner recovery procedure](../../docs/operations/recovery.md). V71 [avatars and private QQ contact](../../specs/platform/profile-contract.md) live in PostgreSQL separately from that shared blob inventory.
