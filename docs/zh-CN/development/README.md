# 开发 LASLOG

## 快速开始：先选开发路径

以下是源码开发。只想安装已发布的站点，请从[对应版本的安装说明](../../../docs/README.md)开始。

| 你要做什么 | 从哪里启动 | 如何知道已经可用 |
| --- | --- | --- |
| **前端**：改页面、表单或响应解析 | 在 `front-end` 按[前端快速开始](../../../front-end/README.md#快速开始)锁定安装，启动 `corepack yarn dev` | `http://127.0.0.1:3000` 可打开页面；涉及业务响应时用对应 Playwright 夹具。能打开页面不代表能登录。 |
| **后端**：改业务、SQL 或 HTTP 接口 | 在仓库根准备[固定 SSO SDK](../../../back-end/laslog-server/README.md#获取固定-sdk)，在 `back-end/laslog-server` 按[本地设置](../../../back-end/laslog-server/README.md#本地设置)启动 PostgreSQL 和应用 | `http://127.0.0.1:8090/actuator/health/readiness` 检查进程就绪及数据库；业务正反例用[定向回归](#选择回归测试)。`bootRun` 不启动网页、SSO 或代理，`local` 不是可登录的站点。 |
| **联调**：验证登录、业务 HTTP 或实际到服 | 先明确要验证[真实登录、游戏连接还是夹具](#联调真实登录游戏与夹具)，再准备对应的隔离环境 | 分别核对会话与拒绝路径、业务效果、实际到服或关闭；不能用一个就绪结果替代。 |

[系统架构](../../../specs/zh-CN/engineering/v1-technical-implementation.md) · [HTTP API v1](../../../specs/zh-CN/api/README.md) · [版本与任务](../../../ROADMAP.md) · [贡献规范](../../../CONTRIBUTING.md)

## 从哪里改起？

| 改动 | 生产代码 | 最近的验证入口 |
| --- | --- | --- |
| 项目、服务器、平台或网关的业务规则 | 后端 `laslog-core/src/main/java/org/las/log/` 下的所属领域；SQL 映射在 `laslog-core/src/main/resources/mybatis/` 或 Mapper 中 | `laslog-core/src/unitTest` → `unitTest`；`integration-tests/src/test` → `:test` |
| 登录状态与固定 SSO SDK 之间的适配 | `laslog-application/src/browser/java/org/las/log/identity/session/sdk` | `laslog-application/src/ssoAdapterTest` → `verifySsoSessionAdapters` |
| 浏览器 API、登录回调和 Spring 安全链 | `laslog-application/src/browser` 下对应的领域包；机器 API 在应用的 `src/main` | `laslog-application/src/ssoRuntimeTest` → `verifySsoBffRuntime` |
| 主机初始化或恢复命令 | `laslog-host-tool/src/main` | `laslog-host-tool/src/hostToolTest` → `verifyHostTool` |
| 启动参数、依赖和打包 | 后端 `build.gradle.kts`、`gradle/` 和配置模板 | `verifyApplicationDistribution` 检查包内容；`integration-tests/src/distributionTest` → `verifyApplicationStartup` 启动实际应用 |
| 页面交互或响应解析 | `front-end/app/pages`、`components`、`utils` | `tests/unit` → Vitest；`tests/browser` → Playwright |

### 为什么后端测试放在 `src` 下？

`src` 是源码根，不是生产包。`src/main` 和 `src/test` 是 Gradle 的常规约定。其他目录由[构建脚本](../../../back-end/laslog-server/build.gradle.kts)分别编译，避免测试夹具、登录依赖或维护工具进入错误的产物。目录名不表示独立进程，也不一定是独立 Gradle 模块。

- **应用：**`laslog-core` 不依赖 Web 或 SSO Starter。`laslog-application` 分别编译基础入口、SDK 适配器和浏览器链。统计查询和端点管理在核心，不改变机器上报和浏览器查询各自的启用条件。浏览器端传来的主体或权限不能代替业务服务的授权判断。
- **主机工具：**只依赖核心及其运行库。不引入 BFF、Starter、OAuth2 或自动迁移。工具和网站有不同的入口。
- **共享夹具：**`laslog-core/src/testFixtures` 提供人员、会话、对账数据和回环 TLS 证书。`laslog-application/src/browserSupport` 提供从已验证回调开始的浏览器身份及测试配置。它们只编译一次，不进入运行包。`ssoSdkProbe` 只验证固定 SDK 的公开接口。
- **跨模块验收：**`integration-tests/src` 存放基础集成、发行启动、浏览器及网关测试。根工程只编排任务，不再存放源码。三个生产模块都不能依赖 `integration-tests`。
- **可选验收：**`humanBrowserTest`、`gatewayBrowserTest`、`gatewayNativeTest` 是源码集，不是启动命令。执行入口及所需环境见[联调说明](#联调真实登录游戏与夹具)，不属于普通 `check`。

### 修改一个功能：以项目成员资格为例

1. 用 [CONTEXT](../../../CONTEXT.md) 和[权限矩阵](../../../specs/zh-CN/platform/permission-matrix.md)确认谁能操作、必须拒绝什么。先改 `laslog-core/src/main/java/org/las/log/project/` 的领域规则，不用 BFF 登录过滤器代替授权。
2. 若影响浏览器请求或响应，顺着 `laslog-application/src/browser` 中的控制器和安全链定位入口，再查 `front-end/app` 的请求解析与状态。新增或改变路由时同步核对 [OpenAPI](../../../specs/api/openapi.json)、[控制器路由清单](../../../specs/api/controller-routes.json)及浏览器消费；清单保留源码归属，不绑定行号。只排版不必改清单。
3. 从下方示例运行 `ProjectRoleIntegrationTest`；保留允许和拒绝场景，拒绝时还要验证没有提交副作用。页面有变化再选相应用例，确认提示、迟到响应和未知结果没有触发意外写入。

- Mapper 和跨域接口共用的记录或枚举放在所属领域，不引用具体 Service 的嵌套类型。移动查询投影时，同步修改 MyBatis XML 的 `resultMap`，保留构造参数的顺序和类型。
- 普通浏览器接口在原有校验位置调用 `BrowserSessionAccess.actor(request, authentication)`，从已通过 SDK 准入的当前请求取得 `EntryActor`。这一步不授予业务权限；服务仍须在事务中核验登录、平台状态和领域权限。密码回调预检、定向会话撤销、机器请求以及文件流接管后的异常处理沿用各自路径。

## 模块依赖

箭头从使用方指向依赖方。应用和主机工具是不同的入口，测试代码不随运行包发布。[运行拓扑](../../../specs/zh-CN/engineering/v1-technical-implementation.md)另列浏览器、身份服务和游戏网关。

```mermaid
flowchart TD
    App[laslog-application] --> Core[laslog-core]
    App --> SDK[LAS SSO Starter]
    Host[laslog-host-tool] --> Core
    Integration[integration-tests] --> App
    Integration -.-> Fixtures[core testFixtures]
    Integration -.-> Support[application browserSupport]
```

- **查业务权限**：从 `laslog-core` 的资源所属服务开始。以白名单为例，`WhitelistAccess` 负责登录和资料保护，`WhitelistReviewService` 在事务中检查当前申请、资格及截止。列表曾经可见不是写入许可。
- **查邀请回执**：`EntryController` 校验 HTTP 输入，`PlatformEntryService` 处理兑换与回执，`DeferredInvitationActivation` 在另一次受保护操作中尝试激活。见[邀请时序](../../../specs/zh-CN/platform/entry-invitation-contract.md#兑换与激活)。
- **查页面状态**：在 [Nuxt 组合函数](../../../front-end/app/composables/)中，`usePanelRequest` 处理请求失效，`useProjectCommand` 管理原命令与回执。区分重新读取、确认后原样重试和发起新命令；权限仍由后端判定。

## 格式与命名

以仓库根目录的 [EditorConfig](../../../.editorconfig) 为基础：UTF-8、空格缩进、通常使用 LF。Java 和 Gradle Kotlin 脚本缩进 4 个空格，Vue、TypeScript 和样式缩进 2 个空格。以 120 字符为换行参考，不为凑行宽改动协议字符串。

- Java 按业务领域分包。类名描述职责，例如 `ProjectRoleService`、`ProjectRoleMapper`。一个方法只描述一个操作；把长 SQL 写成可读的多行文本或放在领域已有的 XML 中。不要为了复用查询而移除锁内或提交前的复核。
- Vue 页面遵从 Nuxt 文件路由，组件用 `PascalCase.vue`，使用 `<script setup lang="ts">`。表单和交互分行，样式限定作用域或复用已有样式。传输、解析和状态转换留在 TypeScript 中，不把接口返回值直接当作业务权限。
- Java 常规测试命名为 `*Test`，需要真实数据库、应用上下文或 HTTP 交互的测试通常命名为 `*IntegrationTest`；前端用 `<行为>.spec.ts`。按场景分组，方法名说明条件和可观察的结果。测试名称要区分明确拒绝、回包丢失和成功，不能只断言“没有抛错”。

Java 使用与 LAS SSO 一致的 Spotless 和 Google Java Format（AOSP）。现有源码按文件整理，格式检查与默认 `check` 分开。以下 PowerShell 命令从 `back-end/laslog-server` 运行。`laslogFormatFiles` 接收逗号分隔的源码路径，不是正则表达式。**省略该参数会选中所有 Java 源码**，不要对整个仓库批量排版。

```powershell
$source = 'laslog-core/src/main/java/org/las/log/project/ProjectRoleService.java'
.\gradlew.bat spotlessJavaApply "-PlaslogFormatFiles=$source"
.\gradlew.bat spotlessJavaCheck "-PlaslogFormatFiles=$source"
```

前端从 `front-end` 运行 `yarn eslint --fix <文件>`，样式用 `yarn stylelint --fix <文件>`。`yarn lint` 依次执行 ESLint、Stylelint 和类型检查。格式调整与行为修改分开审阅。

## 调试与联调

- **后端断点：**在 `back-end/laslog-server` 启动本地 PostgreSQL 后，给[本地 `bootRun`](../../../back-end/laslog-server/README.md#本地设置)加 `--debug-jvm`，用 IDE 附加到 `localhost:5005` 后再检查就绪；只在本地调试，不通过边缘暴露调试端口。数据库异常先查回环端口、数据源、Flyway 和日志，不用清库绕过迁移。
- **页面与请求：**在浏览器开发者工具查看实际 URL、状态码、响应类型和请求 ID，先区分开发代理、会话和业务拒绝。API 返回 HTML 先查代理或 SPA 回退；401、403、503 不能当作匿名、授权或空列表。复查原回执后再决定是否重试。不要在日志或截图记录凭据、QQ 或游戏质询。

### 联调：真实登录、游戏与夹具

| 范围 | 执行入口和结论 |
| --- | --- |
| 只验证页面如何处理 API 响应 | [前端 Playwright](../../../front-end/README.md#运行与验证)使用夹具或 API 拦截；不证明后端授权或真实登录。 |
| 真实业务 HTTP、静态页面与数据库 | 按下方命令运行 `COMMUNITY`：实际 BFF、固定 SDK、隔离 PostgreSQL、生成的 Nuxt 站点和 Chromium；使用夹具登录，不验证真实 SSO。 |
| 真实 SSO 登录 | 按[隔离浏览器和 SSO 设置](../../../docs/zh-CN/operations/runbook.md#隔离浏览器和-sso-设置)及[开放前验证](../../../docs/zh-CN/operations/independent-browser-sessions.md#4-开放前验证)，用独立登记的 HTTPS 站点、隔离数据及测试账号，核对登录回调、退出、撤销和受保护请求的拒绝。不要用本机 HTTP 或夹具代替。 |
| 实际游戏连接 | 按[官方 Velocity 隔离联调](../../../back-end/laslog-server/README.md#官方-velocity-隔离联调)验证浏览器确认、准入及拒绝、转服和物理关闭；用的仍是夹具身份，不证明真实 SSO、正版会话或其他客户端兼容。早期定制代理只用于[历史复现](../../../back-end/laslog-server/README.md#native-integration-verification)。 |

先用已核验的 Node 生成 `front-end/.output/public` 并安装 Chromium。准备 Docker，确认回环端口 `127.0.0.1:18214` 空闲。从 `back-end/laslog-server` 运行，替换为已核验的 Node 和[固定 SDK Maven 仓库](../../../back-end/laslog-server/README.md#获取固定-sdk)的绝对路径：

```powershell
.\gradlew.bat :integration-tests:verifyHumanBrowserFlow -PlaslogHumanBrowserMode=COMMUNITY "-PlaslogBrowserNode=<已核验的 Node>" "-PlasSsoArtifactRepository=<固定 SDK Maven 仓库>"
```

`COMMUNITY` 是默认模式，CI 仍显式指定。明确指定 `T01` 等历史模式时，必须提供对应的历史工作脚本；缺失时报错，不会改跑 `COMMUNITY`。浏览器使用夹具身份走实际 BFF 和数据库，并非真实 SSO 登录，也不等同于拦截 API 的静态测试。

不用生产库、真实用户凭据或现有游戏世界做开发和测试。

## 选择回归测试

| 要证明什么 | 对应检查 | 不能替代 |
| --- | --- | --- |
| 排版符合约定、Java 或 TypeScript 能编译 | Spotless、Gradle 编译、`yarn typecheck` | 测试实际执行 |
| 输入与状态转换正确 | `:laslog-core:unitTest`、Vitest | 真实 SQL、事务回滚和并发 |
| PostgreSQL 上的权限、时限和原子提交 | `:test` 中的集成用例 | HTTP 状态、Cookie 和页面交互 |
| BFF 的请求契约、登录与拒绝路径 | `verifySsoBffRuntime` | 真实 OP 登记、生产 TLS |
| 页面在成功、响应迟到或结果未知时的操作 | Playwright，注明开发服务器或生成站点、是否拦截 API | 后端已授权或游戏已执行 |

复用准备数据时，让具体测试类继承不含 `@Test` 的夹具，例如 `ProjectReadFixture`。不要继承已有用例的测试类。对回滚同时检查拒绝原因和未提交的业务效果；到期用例在读取证据后推进时钟，不依赖某个 Mapper 的名字。

准备好 [Java 21、Docker 和已核验的 SDK 仓库](../../../back-end/laslog-server/README.md#获取固定-sdk)。从后端目录运行。`:laslog-core:unitTest` 只运行无外部服务的核心单测，`:test` 同时运行这些单测和基础集成测试。应用、主机的专项验收和发行启动测试由 `check` 汇总；浏览器与游戏端到端任务必须单独指定。例如：

```powershell
.\gradlew.bat :test --tests '*ProjectRoleIntegrationTest'
.\gradlew.bat verifySsoBffRuntime --tests '*BffPolicyTest' --tests '*IndependentBffRuntimeIntegrationTest' "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY"
```

命令中的 `LASLOG_SDK_REPOSITORY` 是你在当前终端设置的 Maven 目录，不是应用配置。查看 `build/test-results/<任务名>/`，确认目标用例实际执行。Docker 不可用时部分数据库用例会跳过；跳过不等于验证通过。不要连接开发者正在使用的数据库。

前端在安装锁定依赖后运行 `yarn test tests/unit/session.spec.ts`。浏览器回归先执行 `yarn build` 和 `yarn playwright install chromium`，再执行 `yarn test:browser --config tests/playwright.static.config.ts --workers=2`。拦截 API 的浏览器测试只证明页面如何处理响应，不能证明后端已授权或玩家已到服。端口和真实联调的区别见[前端说明](../../../front-end/README.md)。

从 `front-end` 运行 `yarn test:browser tests/browser/people.spec.ts tests/browser/profile.spec.ts tests/browser/servers.spec.ts --workers=2` 可定向检查目录与项目角色、头像确认及服务器配置草稿。默认开发服务器配置与[静态配置](../../../front-end/tests/playwright.static.config.ts)选择的用例不同。生成站点验证不能靠只看 `yarn build` 是否成功。

## 持续检查

PR 与 `develop`、`release/**` 的推送按改动路径触发[后端](../../../.github/workflows/backend.yml)、[前端](../../../.github/workflows/frontend.yml)或[契约](../../../.github/workflows/api-contract.yml)检查。普通分支推送不会自动组装候选或发版；候选与发版见[下文](#构建候选与发布)。

前端构建链的 `@vercel/nft` 引入 `@mapbox/node-pre-gyp` 和 `tar` 7.x。后者仍有高危告警，8.x 已取消上游所用的回调和 Node 流接口，不能强制替换。构建须使用隔离环境和固定输入，不处理外来归档。发布站点只取实际通过浏览器测试的 `.output/public/`，不分发 `node_modules` 或运行 Nitro 服务。正式放行前须复审该工具链。

- **后端：**CI 要求可用 Docker。标准构建在一次 Gradle 调用中检查变更的 Java 文件、执行标准检查，并编译隔离浏览器和原生测试源码。格式基线为 PR 目标提交与 HEAD 的共同祖先；非 `develop` 的分支或标签运行与 `origin/develop` 比较；`develop` 推送用推送前提交，手动运行或首次推送用父提交。无法找到共同祖先时构建前报错。可用 `.\gradlew.bat spotlessJavaCheck "-PlaslogFormatBase=<基准提交>"` 复查。`check` 包含 `verifyModuleBoundaries`，检查生产依赖；`verifyApplicationDistribution` 另查实际打包内容。
- **社区联调：**涉及前端、BFF、项目、投票或浏览器验证夹具的 PR，在生成站点的静态检查后执行 `COMMUNITY`。候选构建在同一次后端 Gradle 调用中执行此检查，并复用将要打包的同一份静态站点。缺少报告、测试未执行、失败或跳过，均阻止候选继续。
- **文档：**从仓库根运行 `python -B tools/ci/verify_guides.py`，对应[文档工作流](../../../.github/workflows/docs.yml)。只改指南时选这个检查；改变 API 契约时另运行下列契约检查。
- **测试报告：**从仓库根运行 `python tools/ci/verify_backend_reports.py back-end/laslog-server/build/test-results`，要求同一次标准构建的五组报告覆盖相应源码目录下的 `*Test.java`，保留关键数据库用例检查。包名与目录对应，公共夹具不要命名为 `*Test`。过滤用例后不要混用旧报告，也不要把两轮重叠的测试数相加。
- **前端：**CI 只生成一次站点。Vitest 和静态 Chromium 报告不得为空、失败或跳过；不允许 `.only`。静态浏览器组覆盖入站、人员、资料、服务器及原有的会话、项目、游戏确认和活动流程。
- **跨端契约：**先在 `front-end/` 用 `yarn install --immutable --mode=skip-build` 安装前端依赖，再从仓库根运行 `npm --prefix tools/api-contract ci --ignore-scripts` 和 `npm --prefix tools/api-contract run check`。除路由及 OpenAPI 外，检查[浏览器消费类型](../../../tools/api-contract/browser.ts)能否接收入站、兑换、本人资料、初始化、社区与治理目录、他人资料响应，以及兑换必填字段与服务器同意项是否兼容。类型在临时目录生成；检查会解析 `markdown-it` 等前端依赖，但不需要构建 Nuxt。类型检查不验证实际 JSON、权限、字段间约束或所有页面，仍需解码测试与真实 HTTP 联调。

## 构建候选与发布

1. 验证本地输出时，从[后端](../../../back-end/laslog-server/README.md#验证)构建 JAR，从[前端](../../../front-end/README.md#运行与验证)生成 `.output/public/` 并跑对应浏览器回归。不要混用不同批次或用本地输出替换已测试制品。
2. 仅需候选时，在 GitHub Actions 打开 [LASLOG candidate and release](../../../.github/workflows/candidate.yml)，点 **Run workflow**，选择 `develop` 或 `release/**`。作业复用同一次检查验证的 JAR 和静态站点，不重建网页；生成 ZIP、镜像归档、镜像 ID、`release.json` 和 `SHA256SUMS`。扫描同一运行镜像，高危或严重发现、扫描失败均阻断后续；到该运行的 Artifacts 查看扫描报告及成功时的候选制品。手动运行不创建 Release。
3. 发版获授权后由维护者推送与源码版本完全一致的 `v<版本>` 标签。工作流校验标签和提交并重新走上述关卡；RC 成功后自动发布为 GitHub 预发布，正式版还需 `production-release` 的独立批准。不覆盖已有 Release 或附件；发布失败且留有草稿时先检查该草稿，不直接重跑。发布不部署，使用前仍须按[发行说明](../../../docs/README.md)校验同批制品并验收目标环境。

候选工作流在镜像扫描和上传前核验已测试的核心 JAR、可执行 JAR、发行 ZIP 和保存的运行镜像；ZIP 的 `schemaVersion` 必须是整数 `105`。镜像重新导入后，从未启动的容器提取合并文件系统内的可执行 JAR，与发行 ZIP 中的字节比较。可在仓库根执行 `python -B tools/ci/verify_project_upgrade_inventory.py <核心JAR> --application <可执行JAR>`；加 `--distribution-zip` 和 `--runtime-tar` 可核验实际归档。只使用本地 JAR 时是归档探针。V94 固定权限复核和 V103 署名预检分别阻断对应阶段；报告本身不是批准，也不能证明目标库已升级、恢复或可开放服务。
