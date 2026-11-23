# LASLOG 后端

独立的 Java 21／Spring Boot 4.1.1／Gradle 9.6.1 应用，使用 PostgreSQL 18.4 和 Flyway。参见[技术架构](../../specs/zh-CN/engineering/v1-technical-implementation.md)、[V71 HTTP API](../../specs/zh-CN/api/README.md)和[运维手册](../../docs/zh-CN/operations/runbook.md)。

## 当前应用发行方式（T06）

常规 `bootJar` 和 `bootRun` 将现有核心、`src/ssoAdapters`、`src/ssoRuntime` 和固定版本的外部 SSO SDK 组装在**同一 LASLOG 进程**中。BFF 不是第二个后端服务，SSO 仍独立维护。没有 `lasSsoBffRuntime` 构建开关、`-bff.jar`、`gradle-bff.lockfile`，也没有 SDK 源码或复合构建模式。固定的外部依赖图由 `gradle.lockfile` 管理。

| 任务／`build/libs/` 中的产物 | 用途 |
| --- | --- |
| `bootJar` → `laslog-server-0.1.0-SNAPSHOT.jar` | 可执行应用，入口为 `org.las.log.LasLogApplication`，包含核心、SDK、适配器和 BFF 运行时 |
| `jar` → `laslog-server-0.1.0-SNAPSHOT-core.jar` | 核心库，不是可执行网站或另一种应用发行包 |
| `hostToolJar` → `laslog-server-0.1.0-SNAPSHOT-host-tool.jar` | 独立的 `PlatformHostApplication`，使用 `WebApplicationType.NONE`；不含 SSO starter、OAuth2 依赖或 BFF 类 |

主机工具保留独立类路径和入口点，不执行应用组件扫描，不启动浏览器 BFF、会话托管或安全工作进程，也不运行 Flyway 迁移。它使用已经迁移的数据库和受保护的外部主机配置；与应用一起打包既不会启动工具，也不授权主机操作。参见[主机恢复契约](../../specs/zh-CN/platform/host-recovery-contract.md)。

**打包不等于完成配置，也不代表通过部署验收。** 显式启用项（包括 `laslog.bff.enabled` 及入驻／网关策略）默认仍为 `false`。禁用时路由仍默认拒绝访问；未配置的 JAR 并不是可用的完整网站。缺少必填数据库参数，或显式启用的策略、托管、客户端、账本配置不完整时，系统将拒绝启动。使用相关路由前，须提供经审查的 HTTPS 源、专用 SSO 客户端和端点、持久保存的密钥，以及所有已启用功能的外部配置。本次切换不改变授权、会话、刷新、退出、CSRF、`Origin`、密码凭证、恢复、审计或迁移行为。静态前端与边缘、真实 SSO 和目标主机仍须通过各自的验收。

外部 SDK 仍为 `org.las:las-sso-spring-boot-starter:0.1.0-dev.20261007.1`，SHA-256 为 `7f4caa2dfff814499bc628e0654371cfadda6df4474b0b8eb0af1e09409fbe32`。`verifySsoStarterDependency` 编译 SDK 公开 API、校验产物字节，并在**实际完整应用发行包的依赖图**和独立核心依赖图上检查 Boot 4.1.1／Security 7.1.1／Framework 7.0.9／Tomcat 11.0.26／Jackson 3.1.7／Log4j 2.25.5 的版本一致性，而非检查未被使用的探测依赖图。`bootJar`／`bootRun` 依赖该检查。须显式选择经审查且已解包的 `sdk/maven` 仓库；源码构建、同级仓库不断变化的 `HEAD`、隐式 Maven Local 或任意缓存 JAR 均不可替代。对于同一固定产物，仍支持以 `-PlasSsoPomOnly=true` 仅使用 POM 元数据。

## 本地设置

将 `JAVA_HOME` 指向 JDK 21，启动 Docker，并提供经审查的外部 SDK 仓库。下列命令在本目录执行；`local` 配置仅适用于数据库和探针开发，不是配置完毕的安全网站：

```powershell
docker compose up -d
.\gradlew.bat bootRun --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven> --args="--spring.profiles.active=local"
```

PostgreSQL 仅监听 `127.0.0.1:54330`，数据库和用户均为 `laslog`，密码明确仅供本地使用；其命名卷与 SSO 的 Compose 卷分开。应用监听 `127.0.0.1:8090`。检查 `/actuator/health/readiness`，其中包含数据库健康状态。范围更广的 `/actuator/health` 不允许匿名访问。

非本地启动须提供 `LASLOG_DB_URL`、`LASLOG_DB_USER` 和 `LASLOG_DB_PASSWORD`。`LASLOG_BIND_ADDRESS` 和 `LASLOG_PORT` 是显式部署覆盖项；默认仍监听回环地址的 8090 端口。默认不信任转发头。非本地会话 Cookie 带 `Secure`、仅限主机且使用独立名称。功能默认禁用；本地配置的不安全 Cookie 不能满足启用 BFF 后的安全主机 Cookie 策略。缺少配置时绝不回退到归档中的远程服务。对于已配置的应用，请使用受保护的外部配置：

```powershell
.\gradlew.bat bootRun --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven> --args="--spring.config.additional-location=file:<protected-application-config>"
.\gradlew.bat bootJar --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
java -jar build/libs/laslog-server-0.1.0-SNAPSHOT.jar --spring.config.additional-location=file:<protected-application-config>
```


启用真实 SSO 集成之前，参见[隔离浏览器和 SSO 设置](../../docs/zh-CN/operations/runbook.md#隔离浏览器和-sso-设置)。外部配置、密钥和数据应放在构建输出目录之外；如果既有本地环境存放在那里，不要对其运行 `clean`。

## 验证

```powershell
.\gradlew.bat build --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
# check 执行相同的验证关卡，但不触发构建生命周期：
.\gradlew.bat check --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
# 同一固定 SDK，仅使用 POM 元数据：
.\gradlew.bat build --no-daemon --console=plain -PlasSsoPomOnly=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
# 独立主机工具产物，无需 BFF 构建开关：
.\gradlew.bat hostToolJar --no-daemon --console=plain
```

标准 `build`／`check` 包含 `verifySsoSessionAdapters`、`verifySsoBffRuntime`、`verifyHostTool`、`verifyApplicationDistribution` 和 `verifyApplicationStartup`。启动验收必须使用 Docker（不使用 `disabledWithoutDocker`）：它以一次性 PostgreSQL、独立删除抑制和外部夹具配置运行实际可执行应用及无构建开关的 `bootRun`，验证匿名身份、受保护资源拒绝访问和缺少输入时失败，然后停止子进程。它不证明浏览器、静态部署、`Origin`、真实 SSO 或原生流程通过验收。产物检查覆盖入口点、应用中 SDK／OAuth2／BFF 的收录与主机工具的隔离，并确认测试和探针不被打包。依赖具体环境的原生和浏览器测试套件仍须显式执行，不能由这些验收推定通过。

数据库测试启动自己的 PostgreSQL Testcontainer，不使用 Compose。该测试使用 `disabledWithoutDocker`：在声称启动或迁移已经验证前，应查看跳过数量并在有 Docker 的环境中重跑。不得用 H2 或共享开发数据库替代。MVC 切片测试无需 Docker，可验证失败时默认拒绝的安全行为。

依赖已锁定。确需更新时，用 `.\gradlew.bat dependencies --write-locks` 重新生成锁文件并检查差异。仓库声明置于 `settings.gradle.kts`，版本置于 `gradle/libs.versions.toml`。版本化 SQL 由 Flyway 管理，ORM 不会自动更新架构。

<a name="plain-mybatis-persistence-baseline--2026-10-09"></a>

### 原生 MyBatis 持久化基线（2026-10-09）

[ADR-0025](../../specs/zh-CN/adr/0025-use-plain-mybatis-for-domain-persistence.md) 选择原生 MyBatis，不采用 MyBatis-Plus 或 jOOQ。既有的专项 JDBC、显式 PostgreSQL 原生类型，以及由 Spring 管理的单一事务仍然受支持。映射器、缓存和授权规则见[持久化契约](../../specs/zh-CN/engineering/persistence-contract.md)。

<a name="native-integration-verification"></a>

### 原生集成验证

显式运行的原生测试套件需要经审查的插件检出及固定的提供方输入、已生成的静态前端、游戏流程所需的固定 observer／Via／Paper 输入、原生进程所需的 JDK 25、兼容的 Node／Chromium，以及隔离的 Docker 资源。它们不属于标准 `build` 或 `check`。使用 JDK 21，在本目录中执行：

```powershell
.\gradlew.bat verifyGatewayTransferNativeFlow --offline --no-daemon --console=plain -PlaslogNativePluginRoot=<reviewed-plugin-checkout> -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<node-executable> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

`-PlaslogTransferNativeMode=positive` 仅运行成功路径诊断。应将客户端实际到达与 Paper 的加入事件分开核查；用完整测试套件验证暂缓下发 `ALLOW` 的保护机制。参见[直接准入契约](../../specs/zh-CN/minecraft-gateway/direct-minecraft-admission-contract.md)和[执行命令契约](../../specs/zh-CN/minecraft-gateway/gateway-execution-command-contract.md)。此夹具不为生产提供方、Paper 等待行为、真实账号或生产转发背书。

## 私有数据

为 `LASLOG_WORK_STORAGE_ROOT` 指定已有、私有的绝对路径，并配置匹配的 `LASLOG_WORK_STORAGE_ID`。源码树、静态输出和构建目录都不是默认存储位置。仅保留一个写入方。参见[作品管理契约](../../specs/zh-CN/collaboration/work-management.md)和[全所有者恢复规程](../../docs/zh-CN/operations/recovery.md)。V71 的[头像与私有 QQ 联系方式](../../specs/zh-CN/platform/profile-contract.md)保存在 PostgreSQL 中，不属于该共享二进制对象清单。
