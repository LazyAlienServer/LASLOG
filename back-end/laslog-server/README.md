# LASLOG 后端

## 快速开始

从源码改后端需要 JDK 21、项目自带的 Gradle Wrapper、Docker Compose v2 和[固定 SSO SDK](#获取固定-sdk)。准备好 SDK 后，从本目录按[本地设置](#本地设置)启动 PostgreSQL 和应用。`bootRun` 只启动后端；回环就绪端点不是网页或登录验收。只想安装站点，请从[对应版本的安装说明](../../docs/README.md)开始；发行应用已内置 Starter。

后端使用 Java 21／Spring Boot 4.1.1／Gradle 9.6.1、PostgreSQL 18.4 和 Flyway。[代码目录、格式和测试选择](../../docs/zh-CN/development/README.md) · [技术架构](../../specs/zh-CN/engineering/v1-technical-implementation.md) · [HTTP API v1](../../specs/zh-CN/api/README.md) · [运维手册](../../docs/zh-CN/operations/runbook.md)

## 应用与主机工具

`laslog-application` 与 `laslog-host-tool` 分别依赖 `laslog-core`，两者不互相依赖。常规 `bootJar` 和 `bootRun` 将核心、应用的 `src/main`、`src/browser` 和固定版本的外部 SSO SDK 组装在**同一 LASLOG 进程**中。BFF 不是第二个后端服务，SSO 仍独立维护。没有 `lasSsoBffRuntime` 构建开关、`-bff.jar`、`gradle-bff.lockfile`，也没有 SDK 源码或复合构建模式。`integration-tests` 只承载跨模块验收，既不生成部署包，也不被生产代码引用。根工程统一编排构建，四个子项目各自锁定依赖。

| 任务／`build/libs/` 中的产物 | 用途 |
| --- | --- |
| `bootJar` → `laslog-server-0.1.0-rc.3.jar` | 完整应用，入口 `org.las.log.LasLogApplication`，含 SDK、适配器及 BFF |
| `jar` → `laslog-server-0.1.0-rc.3-core.jar` | 核心库，不是可执行网站 |
| `hostToolJar` → `laslog-server-0.1.0-rc.3-host-tool.jar` | 独立的非 Web 主机工具，不含 MVC、Servlet 容器、SSO Starter、OAuth2 或 BFF |

主机工具保留独立类路径和入口点，不执行应用组件扫描，不启动浏览器 BFF、会话托管或安全工作进程，也不运行 Flyway 迁移。它使用已经迁移的数据库和受保护的外部主机配置；与应用一起打包既不会启动工具，也不授权主机操作。参见[主机恢复契约](../../specs/zh-CN/platform/host-recovery-contract.md)。

构建不自动开放登录、社区或网关。按[独立会话接入](../../docs/zh-CN/operations/independent-browser-sessions.md)核对撤销同步和回调，按[配置参考](../../docs/zh-CN/operations/configuration.md)选择开关。

## 获取固定 SDK

先从 [LAS SSO `0.1.0-rc.3` 预发布](https://github.com/LazyAlienServer/LASSO/releases/tag/v0.1.0-rc.3) 下载 `las-sso-sdk-0.1.0-rc.3.zip`。外部 SDK 坐标为 `org.las:las-sso-spring-boot-starter:0.1.0-rc.3`。LAS SSO 独立维护，其 `main` 源码不等于这个已发布制品。Gradle 的 `verifySsoStarterDependency` 编译 SDK 公开 API、检查实际发行依赖图及固定 JAR 的 SHA-256；不能以 Maven Local、浮动源码或同名 JAR 替代。仅 POM 解析可用 `-PlasSsoPomOnly=true`。

[后端 CI](../../.github/workflows/backend.yml) 直接下载[已发布的 SDK ZIP](https://github.com/LazyAlienServer/LASSO/releases/download/v0.1.0-rc.3/las-sso-sdk-0.1.0-rc.3.zip)。`LASLOG_SSO_SDK_URL` 只用于指定同一制品的无凭据 HTTPS 镜像。下载失败、ZIP 或内嵌 JAR 的 SHA-256 不符均停止，不检出或重建 SSO 源码。

本地从仓库根运行 `python tools/ci/prepare_sso_sdk.py <下载的ZIP> <新仓库目录>`（Python 3.11+）。将核验成功后生成的 Maven 目录绝对路径设置到当前 PowerShell 的 `$env:LASLOG_SDK_REPOSITORY`，下文用它传入 `-PlasSsoArtifactRepository`。离线构建还需要 Gradle 自身与其他锁定依赖的缓存。不能用重新计算的摘要替换审核值。

## 本地设置

将 `JAVA_HOME` 指向 JDK 21，启动 Docker。从 `back-end/laslog-server` 执行：

```powershell
docker compose up -d --wait
.\gradlew.bat bootRun --no-daemon --console=plain "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY" --args="--spring.profiles.active=local"
```

PostgreSQL 仅监听 `127.0.0.1:54330`，数据库和用户均为 `laslog`，密码明确仅供本地使用；其命名卷与 SSO 的 Compose 卷分开。应用监听 `127.0.0.1:8090`。在另一终端执行 `Invoke-RestMethod http://127.0.0.1:8090/actuator/health/readiness`，就绪时返回 `status: UP`，检查包含数据库；不就绪先核对应用日志、端口和迁移。范围更广的 `/actuator/health` 不允许匿名访问。`local` 只供数据库和探针开发，不启动网页、SSO 或游戏代理，也不能作为可登录站点。

结束本地开发时，在应用终端按 `Ctrl+C`，需要停止本地数据库时从同目录运行 `docker compose stop`，保留命名卷。

非本地启动须提供 `LASLOG_DB_URL`、`LASLOG_DB_USER` 和 `LASLOG_DB_PASSWORD`。`LASLOG_BIND_ADDRESS` 和 `LASLOG_PORT` 是显式部署覆盖项；默认仍监听回环地址的 8090 端口。默认不信任转发头。非本地会话 Cookie 带 `Secure`、仅限主机且使用独立名称。功能默认禁用；本地配置的不安全 Cookie 不能满足启用 BFF 后的安全主机 Cookie 策略。缺少配置时绝不回退到归档中的远程服务。对于已配置的应用，替换 `<protected-application-config>` 为受保护的外部配置路径；选择直接运行或构建后运行：

```powershell
.\gradlew.bat bootRun --no-daemon --console=plain "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY" --args='--spring.config.additional-location="file:<protected-application-config>"'
# 或构建应用 JAR 后直接运行：
.\gradlew.bat bootJar --no-daemon --console=plain "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY"
java -jar build/libs/laslog-server-0.1.0-rc.3.jar "--spring.config.additional-location=file:<protected-application-config>"
```

启用真实 SSO 集成之前，参见[隔离浏览器和 SSO 设置](../../docs/zh-CN/operations/runbook.md#隔离浏览器和-sso-设置)。外部配置、密钥和数据应放在构建输出目录之外；如果既有本地环境存放在那里，不要对其运行 `clean`。

## 验证

从 `back-end/laslog-server` 运行，按需要选择下面的任务，无需依次运行全部命令。日常改动先选[定向回归](../../docs/zh-CN/development/README.md#选择回归测试)；标准构建用于检查完整发行输出。

```powershell
.\gradlew.bat build --no-daemon --console=plain "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY"
# check 执行相同的验证关卡，不执行完整构建生命周期：
.\gradlew.bat check --no-daemon --console=plain "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY"
# 同一固定 SDK，仅使用 POM 元数据：
.\gradlew.bat build --no-daemon --console=plain -PlasSsoPomOnly=true "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY"
# 独立主机工具产物，无需 BFF 构建开关：
.\gradlew.bat hostToolJar --no-daemon --console=plain
```

标准 `build`／`check` 包含 `verifySsoSessionAdapters`、`verifySsoBffRuntime`、`verifyHostTool`、`verifyApplicationDistribution` 和 `verifyApplicationStartup`。启动验收必须使用 Docker（不使用 `disabledWithoutDocker`）：它以一次性 PostgreSQL、独立删除抑制和外部夹具配置运行实际可执行应用及无构建开关的 `bootRun`，验证匿名身份、受保护资源拒绝访问和缺少输入时失败，然后停止子进程。它不证明浏览器、静态部署、`Origin`、真实 SSO 或原生流程通过验收。产物检查覆盖入口点、应用中 SDK／OAuth2／BFF 的收录与主机工具的隔离，并确认测试和探针不被打包。依赖具体环境的原生和浏览器测试套件仍须显式执行，不能由这些验收推定通过。

数据库测试启动自己的 PostgreSQL Testcontainer，不使用 Compose。该测试使用 `disabledWithoutDocker`：在声称启动或迁移已经验证前，应查看跳过数量并在有 Docker 的环境中重跑。不得用 H2 或共享开发数据库替代。MVC 切片测试无需 Docker，可验证失败时默认拒绝的安全行为。改动登录配置或浏览器会话时，从[开发指南](../../docs/zh-CN/development/README.md#选择回归测试)运行定向回归，另按[开放前验证](../../docs/zh-CN/operations/independent-browser-sessions.md#4-开放前验证)验证已登记的隔离环境。旧 HTTP OP 的匿名探测不能替代独立登录验收。

依赖已锁定。确需更新时，使用已核验的 SDK 仓库，运行 `.\gradlew.bat :laslog-core:dependencies :laslog-application:dependencies :laslog-host-tool:dependencies :integration-tests:dependencies --write-locks "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY"` 重新生成并核对四份锁文件。仓库声明置于 `settings.gradle.kts`，版本置于 `gradle/libs.versions.toml`。版本化 SQL 由 Flyway 管理，ORM 不会自动更新架构。

<a name="plain-mybatis-persistence-baseline--2026-10-09"></a>

### MyBatis 持久化

[ADR-0025](../../specs/zh-CN/adr/0025-use-plain-mybatis-for-domain-persistence.md) 选择原生 MyBatis，不采用 MyBatis-Plus 或 jOOQ。既有的专项 JDBC、显式 PostgreSQL 原生类型，以及由 Spring 管理的单一事务仍然受支持。映射器、缓存和授权规则见[持久化契约](../../specs/zh-CN/engineering/persistence-contract.md)。

### 官方 Velocity 隔离联调

从隔离的 LASVCPlugin `1.1.0-rc.2` 检出，按该版[配套联调说明](https://github.com/LazyAlienServer/LASVCPlugin/blob/v1.1.0-rc.2/docs/zh-CN/verification/laslog-integration.md)构建并检查 `verifyStockProviderJar` 和 `paperObserverJar`、安装锁定的协议客户端并准备固定 Paper／Velocity／Via／LimboAPI 输入及所需环境变量。在隔离的 LASLOG 检出生成静态前端并安装兼容 Chromium。从 `back-end/laslog-server` 在 Windows 上运行，使用 JDK 21、Docker、PATH 中的 `python`、已审 SDK 与 JDK 25 代理；`--offline` 要求 Gradle 依赖已缓存：

```powershell
.\gradlew.bat verifyGatewayStockFlow --offline --no-daemon --console=plain -PlaslogStockPluginRoot=<stock-plugin-checkout> -PlaslogStockJavaHome=<jdk25> -PlaslogBrowserNode=<node-executable> -PlaslogStockPluginSha256=<stock-all-sha256> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

任务使用一次性 PostgreSQL 和回环服务，验证真实 Chromium 明确确认、同一游戏连接进 A、未授权时拒 B 且 A 仍可交互、授权后转 B、退出后记录精确物理关闭。结果位于 `build/gateway-stock-*/stock-flow-result.json`。测试身份及白名单由夹具提供；不启动真实 SSO、不验证正版会话或生产环境，也不会替换旧运维目录。

<a name="native-integration-verification"></a>

复现旧版定制代理时，请使用[历史原生验收说明](../../specs/zh-CN/implementation/minecraft-gateway/history-through-v70.md#旧版原生验收)。旧代理不能替代当前官方 Velocity 的配套构建。

## 私有数据

为 `LASLOG_WORK_STORAGE_ROOT` 指定已有、私有的绝对路径，并配置匹配的 `LASLOG_WORK_STORAGE_ID`。源码树、静态输出和构建目录都不是默认存储位置。仅保留一个写入方。参见[作品管理契约](../../specs/zh-CN/collaboration/work-management.md)和[全所有者恢复规程](../../docs/zh-CN/operations/recovery.md)。[头像与私有 QQ 联系方式](../../specs/zh-CN/platform/profile-contract.md)保存在 PostgreSQL 中，不属于该共享二进制对象清单。
