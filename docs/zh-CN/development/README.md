# 开发 LASLOG

[系统架构](../../../specs/zh-CN/engineering/v1-technical-implementation.md) · [后端构建](../../../back-end/laslog-server/README.md) · [前端构建](../../../front-end/README.md) · [HTTP API](../../../specs/zh-CN/api/README.md)

## 开工与交接

先读[当前版本目标](../../../ROADMAP.md)和本次任务的验收条件。开发者与 AI 使用同一条任务记录，不另建一份平行待办。

1. 记录基线提交、允许改动的模块、用户可以观察到的结果、必须拒绝的情形和明确不做的事项。出现新的业务取舍时先确认，不借重构变更授权。
2. 按下表找到最小范围。术语查 [CONTEXT](../../../CONTEXT.md)，规则查相应领域契约，历史试验只用来解释旧行为。改变业务规则时同步中英文契约、相关决策和权限矩阵。
3. 只运行覆盖改动及直接调用方的检查，说明跳过和未验证的边界。复用已有证据前核对提交、制品 SHA-256、配置和测试输入；仅名称相同不够。不要用生产库、用户凭据或现有游戏世界做测试。
4. 在原任务补一条交接：`实际改动｜验证及证据｜剩余风险或下一步`。验收满足即停止；新需求另开任务。发布说明只记用户能感知的变化，合并、发版和部署分别授权。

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
- **可选验收：**`humanBrowserTest` 验证真实业务 HTTP 和静态页面；`gatewayBrowserTest`、`gatewayNativeTest` 还需要指定的提供者与环境。它们不属于普通 `check`。当前官方 Velocity 组合见[隔离联调](../../../back-end/laslog-server/README.md#官方-velocity-隔离联调)。

例如，修改项目成员资格时，应先找 `laslog-core/src/main` 下的 `project`，而不是修改 BFF 的登录过滤器。新增浏览器路由还要同步安全链和 [API 清单](../../../specs/zh-CN/api/README.md)。清单记录控制器的源文件及行号；移动或重新排版控制器后也要核对。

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

前端构建链的 `@vercel/nft` 引入 `@mapbox/node-pre-gyp` 和 `tar` 7.x。后者仍有高危告警，8.x 已取消上游所用的回调和 Node 流接口，不能强制替换。构建须使用隔离环境和固定输入，不处理外来归档。发布站点只取实际通过浏览器测试的 `.output/public/`，不分发 `node_modules` 或运行 Nitro 服务。正式放行前须复审该工具链。

推送 `release/**` 分支时，[候选工作流](../../../.github/workflows/candidate.yml)调用同一套后端、前端和契约检查，全部通过后用本次验证的 JAR 和静态文件组装 ZIP，另附 SHA-256。浏览器测试后不重新构建网页。CI 仅生成候选制品，不自动创建标签、Release 或部署。

- **后端：**CI 在一次 Gradle 调用中检查变更的 Java 文件并构建。PR 取与目标提交的共同祖先；其他开发分支每次都取与 `develop` 的共同祖先，覆盖分支上的全部改动，不依赖历史独立的默认分支。`develop` 推送以推送前的提交为比较点，手动运行或首次推送时取父提交。无法确定共同祖先时，CI 在构建前明确报错。可用 `.\gradlew.bat spotlessJavaCheck "-PlaslogFormatBase=<基准提交>"` 复查。`check` 包含 `verifyModuleBoundaries`，检查生产编译与运行依赖；`verifyApplicationDistribution` 另查实际打包内容。
- **测试报告：**从仓库根运行 `python tools/ci/verify_backend_reports.py back-end/laslog-server/build/test-results`，要求同一次标准构建的五组报告覆盖相应源码目录下的 `*Test.java`，保留关键数据库用例检查。包名与目录对应，公共夹具不要命名为 `*Test`。过滤用例后不要混用旧报告，也不要把两轮重叠的测试数相加。
- **前端：**CI 只生成一次站点。Vitest 和静态 Chromium 报告不得为空、失败或跳过；不允许 `.only`。静态浏览器组覆盖入站、人员、资料、服务器及原有的会话、项目、游戏确认和活动流程。
- **跨端契约：**从仓库根运行 `npm --prefix tools/api-contract ci --ignore-scripts` 和 `npm --prefix tools/api-contract run check`。除路由及 OpenAPI 外，检查[浏览器消费类型](../../../tools/api-contract/browser.ts)能否接收入站、兑换、本人资料、初始化、社区与治理目录、他人资料响应，以及兑换必填字段与服务器同意项是否兼容。类型在临时目录生成，不要求安装 Nuxt 依赖。类型检查不验证实际 JSON、权限、字段间约束或所有页面，仍需解码测试与真实 HTTP 联调。
