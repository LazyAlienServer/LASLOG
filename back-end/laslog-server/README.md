# LASLOG 后端

独立的 Java 21／Spring Boot 4.1.1／Gradle 9.6.1 应用，使用 PostgreSQL 18.4 和 Flyway。参见[技术架构](../../specs/zh-CN/engineering/v1-technical-implementation.md)、[V71 HTTP API](../../specs/zh-CN/api/README.md)和[运维手册](../../docs/zh-CN/operations/runbook.md)。

## 当前应用发行方式（T06）

常规 `bootJar` 和 `bootRun` 将现有核心、`src/ssoAdapters`、`src/ssoRuntime` 和固定版本的外部 SSO SDK 组装在**同一 LASLOG 进程**中。BFF 不是第二个后端服务，SSO 仍独立维护。没有 `lasSsoBffRuntime` 构建开关、`-bff.jar`、`gradle-bff.lockfile`，也没有 SDK 源码或复合构建模式。固定的外部依赖图由 `gradle.lockfile` 管理。

| 任务／`build/libs/` 中的产物 | 用途 |
| --- | --- |
| `bootJar` → `laslog-server-0.1.0-c2.4.jar` | 完整应用，入口 `org.las.log.LasLogApplication`，含 SDK、适配器及 BFF |
| `jar` → `laslog-server-0.1.0-c2.4-core.jar` | 核心库，不是可执行网站 |
| `hostToolJar` → `laslog-server-0.1.0-c2.4-host-tool.jar` | 独立的非 Web 主机工具，不含 SSO starter、OAuth2 或 BFF |

主机工具保留独立类路径和入口点，不执行应用组件扫描，不启动浏览器 BFF、会话托管或安全工作进程，也不运行 Flyway 迁移。它使用已经迁移的数据库和受保护的外部主机配置；与应用一起打包既不会启动工具，也不授权主机操作。参见[主机恢复契约](../../specs/zh-CN/platform/host-recovery-contract.md)。

**打包不等于完成配置，也不代表通过部署验收。** 显式启用项（包括 `laslog.bff.enabled` 及入驻／网关策略）默认仍为 `false`。禁用时路由仍默认拒绝访问；未配置的 JAR 并不是可用的完整网站。缺少必填数据库参数，或显式启用的策略、托管、客户端、账本配置不完整时，系统将拒绝启动。使用相关路由前，须提供经审查的 HTTPS 源、专用 SSO 客户端和端点、持久保存的密钥，以及所有已启用功能的外部配置。本次切换不改变授权、会话、刷新、退出、CSRF、`Origin`、密码凭证、恢复、审计或迁移行为。静态前端与边缘、真实 SSO 和目标主机仍须通过各自的验收。

外部 SDK 为 `org.las:las-sso-spring-boot-starter:0.1.0-c2.3`。Gradle 的 `verifySsoStarterDependency` 编译 SDK 公开 API、检查实际发行依赖图及固定 JAR 的 SHA-256；不能以 Maven Local、浮动源码或同名 JAR 替代。仅 POM 解析可用 `-PlasSsoPomOnly=true`。

[后端 CI](../../.github/workflows/backend.yml) 有两种取得同一 SDK 的方式：

- 若已配置 `LASLOG_SSO_SDK_URL`，必须通过无凭据的 HTTPS 地址下载已审 `las-sso-sdk-0.1.0-c2.3.zip`，下载或摘要不符直接失败，不改走其他来源。
- 未配置时，独立 Windows 任务从固定 [SSO 提交](https://github.com/LazyAlienServer/LASSO/commit/956a92db336975abee483f97327aefb5086eb389) 仅发布 Starter。原始 POM 和 JAR 资源含 Windows 换行，生产任务复用该次编译环境。Linux 消费任务只接收 Maven 版本目录，按原始顺序和固定时间恢复 ZIP；不依赖相邻源码、运行中的 SSO 或预热缓存。该任务不创建正式发行。

从仓库根用 `python tools/ci/prepare_sso_sdk.py <ZIP> <新仓库目录>`，或 `python tools/ci/prepare_sso_sdk.py --from-publication <包含JAR、POM、module及其校验文件的版本目录> <新仓库目录>`。两者都必须通过同一完整 ZIP 和嵌套 JAR 的 SHA-256 校验，再将新仓库目录传给 `-PlasSsoArtifactRepository`。若重建结果不同，应复核源提交和构建输入，而不是用本次计算的摘要覆盖固定值。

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
java -jar build/libs/laslog-server-0.1.0-c2.4.jar --spring.config.additional-location=file:<protected-application-config>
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

### 官方 Velocity 隔离联调

从隔离 LASVCPlugin 检出按 `docs/zh-CN/verification/laslog-integration.md` 构建 `stockProviderJar` 和 `paperObserverJar`、安装锁定的协议客户端并准备固定 Paper／Velocity／Via／LimboAPI 输入。在本仓隔离检出生成静态前端并安装兼容 Chromium；使用 JDK 21、Docker、已审 SDK 与 JDK 25 代理：

```powershell
.\gradlew.bat verifyGatewayStockFlow --offline --no-daemon --console=plain -PlaslogStockPluginRoot=<stock-plugin-checkout> -PlaslogStockJavaHome=<jdk25> -PlaslogBrowserNode=<node-executable> -PlaslogStockPluginSha256=<stock-all-sha256> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

任务使用一次性 PostgreSQL 和回环服务，验证真实 Chromium 明确确认、同一游戏连接进 A、未授权时拒 B 且 A 仍可交互、授权后转 B、退出后记录精确物理关闭。结果位于 `build/gateway-stock-*/stock-flow-result.json`。测试身份及白名单由夹具提供；不启动真实 SSO、不验证正版会话或生产环境，也不会替换旧运维目录。

<a name="native-integration-verification"></a>

### 原生集成验证

历史原生测试不属于标准 `build` 或 `check`。需各自已审的插件检出与固定制品、已生成的静态前端、固定 observer／Via／Paper 输入、JDK 25、兼容 Node／Chromium 及隔离的 Docker 资源。重现补丁 Velocity 的原生选服候选时，`<native-cutover-checkout>` 指向保留的 LASVCPlugin `9ec1b5d8716f2c4108304cdca16d3bb913cebe99` 检出，不使用当前官方 Velocity 插件检出。该检出必须已按当时的插件说明生成固定代理和 `LASVCPlugin-1.0-SNAPSHOT-native-cutover-all.jar`；用 JDK 21 从本目录运行：

```powershell
.\gradlew.bat verifyGatewayConfiguredEntry --offline --no-daemon --console=plain -PlaslogNativePluginRoot=<native-cutover-checkout> -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<node-executable> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

默认请求插件 `tools/w09-login/run_real_transfer.py --matrix configured --mode all` 的七场景；`-PlaslogConfiguredEntryMode=positive` 仅做外部等候后原生选服的诊断。完整采集另需候选插件 JUnit 报告、同一构建的制品及清单；从 LASLOG 根调用 `python tools/gateway/verify_configured_entry.py --plugin-root <native-cutover-checkout>`。到达需要实际客户端和原生证据，不能只看 Paper JOIN；健康的原连接、迟到 ALLOW 和物理执行另有明确条件。

这是验证入口，不是通过记录：一次确切候选的正向场景观察到当前 ALLOW 和服务端到达报告后，Paper 因 unmatched keepalive 断开，客户端未到可用状态。不要将该记录当成 `verifyGatewayConfiguredEntry` 成功，或将旧制品的结果转用于后续候选。

历史重现需分开传 `-PlaslogNativePluginRoot`，不得将所有测试指向候选：`verifyGatewayTransferNativeFlow`／`verifyGatewayNaturalExpiry` 用保留的 `6d575d8b45564e294627aeefefb7bab493aafab0` 插件基线及对应固定产物（原模式 `-PlaslogTransferNativeMode=positive` 仅是历史正向诊断）；`verifyGatewayClosureRecovery` 使用其已审的固定 P／Limbo 恢复夹具；`verifyOfflineReleaseNativeFlow` 使用 T17 已审的 `plugin-offline-native` 检出及输入。候选 runner 仅接受 `configured`，不接受旧 `expiry`／`offline` 或 18 场景 transfer 矩阵；缺固定输入显式报告，不跳过或补造结果。参见[直接准入](../../specs/zh-CN/minecraft-gateway/direct-minecraft-admission-contract.md)和[执行命令](../../specs/zh-CN/minecraft-gateway/gateway-execution-command-contract.md)。固定候选或历史夹具的 758 结果不证明现代客户端、真实账号、生产转发或 keepalive 修复。

历史证据采集器从 LASLOG 根运行，必须用 `--plugin-root` 指定对应阶段已审的插件检出，不会查找相邻仓库。`verify_natural_expiry.py` 使用上述 `6d575d8` 检出；`verify_endpoint_discovery.py` 使用端点发现阶段的旧 P／Limbo 检出及 `auto-positive`／`-native-p-all.jar` 证据，不使用 `9ec1b5d` 候选。`verify_browser_native_confirmation.py`、`verify_paper_transfer.py`、`verify_execution_commands.py`、`verify_game_reduction_sources.py`、`verify_native_closure_recovery.py` 还需 `--native-evidence` 指向对应阶段的报告；各阶段仅使用与报告匹配的源码、JUnit 记录及制品，不用后来的构建替换。

## 私有数据

为 `LASLOG_WORK_STORAGE_ROOT` 指定已有、私有的绝对路径，并配置匹配的 `LASLOG_WORK_STORAGE_ID`。源码树、静态输出和构建目录都不是默认存储位置。仅保留一个写入方。参见[作品管理契约](../../specs/zh-CN/collaboration/work-management.md)和[全所有者恢复规程](../../docs/zh-CN/operations/recovery.md)。V71 的[头像与私有 QQ 联系方式](../../specs/zh-CN/platform/profile-contract.md)保存在 PostgreSQL 中，不属于该共享二进制对象清单。
