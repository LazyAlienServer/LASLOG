# 开发 LASLOG

[系统架构](../../../specs/zh-CN/engineering/v1-technical-implementation.md) · [后端构建](../../../back-end/laslog-server/README.md) · [前端构建](../../../front-end/README.md) · [HTTP API](../../../specs/zh-CN/api/README.md)

## 从哪里改起？

| 改动 | 生产代码 | 最近的验证入口 |
| --- | --- | --- |
| 项目、服务器、平台或网关的业务规则 | 后端 `src/main/java/org/las/log/` 下的所属领域；SQL 映射在 `src/main/resources/mybatis/` 或 Mapper 中 | `src/test` → `test` |
| 登录状态与固定 SSO SDK 之间的适配 | `src/ssoAdapters` | `src/ssoAdapterTest` → `verifySsoSessionAdapters` |
| 浏览器 API、登录回调和 Spring 安全链 | `src/ssoRuntime` 下对应的领域包；这里不只放登录代码 | `src/ssoRuntimeTest` → `verifySsoBffRuntime` |
| 主机初始化或恢复命令 | `src/hostTool` | `src/hostToolTest` → `verifyHostTool` |
| 启动参数、依赖和打包 | 后端 `build.gradle.kts`、`gradle/` 和配置模板 | `verifyApplicationDistribution` 检查包内容；`src/distributionTest` → `verifyApplicationStartup` 启动实际应用 |
| 页面交互或响应解析 | `front-end/app/pages`、`components`、`utils` | `tests/unit` → Vitest；`tests/browser` → Playwright |

### 为什么后端测试放在 `src` 下？

`src` 是源码根，不是生产包。`src/main` 和 `src/test` 是 Gradle 的常规约定。其他目录由[构建脚本](../../../back-end/laslog-server/build.gradle.kts)分别编译，避免测试夹具、登录依赖或维护工具进入错误的产物。目录名不表示独立进程，也不一定是独立 Gradle 模块。

- **应用：**`main` 不依赖 SSO Starter。`ssoAdapters` 依赖核心和固定 SDK；`ssoRuntime` 组合三者。浏览器端传来的主体或权限不能代替业务服务的授权判断。
- **主机工具：**只依赖核心及其运行库。不引入 BFF、Starter、OAuth2 或自动迁移。工具和网站有不同的入口。
- **共享测试代码：**`testSupport/java` 放业务数据准备，`testSupport/browser/java` 从已验证身份开始建立测试登录，`testSupport/tls/java` 为协议和发行测试提供回环证书。各验收任务只编译需要的部分，不进入运行包。`ssoSdkProbe` 验证固定 SDK 的公开接口，不能替代登录行为测试。
- **可选验收：**`humanBrowserTest` 验证真实业务 HTTP 和静态页面；`gatewayBrowserTest`、`gatewayNativeTest` 还需要指定的提供者与环境。它们不属于普通 `check`。当前官方 Velocity 组合见[隔离联调](../../../back-end/laslog-server/README.md#官方-velocity-隔离联调)。

例如，修改项目成员资格时，应先找 `main` 下的 `project`，而不是修改 BFF 的登录过滤器。新增浏览器路由还要同步安全链和 [API 清单](../../../specs/zh-CN/api/README.md)。清单记录控制器的源文件及行号；移动或重新排版控制器后也要核对。

- Mapper 和跨域接口共用的记录或枚举放在所属领域，不引用具体 Service 的嵌套类型。移动查询投影时，同步修改 MyBatis XML 的 `resultMap`，保留构造参数的顺序和类型。
- 普通浏览器接口在原有校验位置调用 `BrowserSessionAccess.actor(request, authentication)`，从已通过 SDK 准入的当前请求取得 `EntryActor`。这一步不授予业务权限；服务仍须在事务中核验登录、平台状态和领域权限。密码回调预检、定向会话撤销、机器请求以及文件流接管后的异常处理沿用各自路径。

## 格式与命名

以仓库根目录的 [EditorConfig](../../../.editorconfig) 为基础：UTF-8、空格缩进、通常使用 LF。Java 和 Gradle Kotlin 脚本缩进 4 个空格，Vue、TypeScript 和样式缩进 2 个空格。以 120 字符为换行参考，不为凑行宽改动协议字符串。

- Java 按业务领域分包。类名描述职责，例如 `ProjectRoleService`、`ProjectRoleMapper`。一个方法只描述一个操作；把长 SQL 写成可读的多行文本或放在领域已有的 XML 中。不要为了复用查询而移除锁内或提交前的复核。
- Vue 页面遵从 Nuxt 文件路由，组件用 `PascalCase.vue`，使用 `<script setup lang="ts">`。表单和交互分行，样式限定作用域或复用已有样式。传输、解析和状态转换留在 TypeScript 中，不把接口返回值直接当作业务权限。
- Java 常规测试命名为 `*Test`，需要真实数据库、应用上下文或 HTTP 交互的测试通常命名为 `*IntegrationTest`；前端用 `<行为>.spec.ts`。按场景分组，方法名说明条件和可观察的结果。测试名称要区分明确拒绝、回包丢失和成功，不能只断言“没有抛错”。

Java 使用与 LAS SSO 一致的 Spotless 和 Google Java Format（AOSP）。现有源码按文件整理，格式检查与默认 `check` 分开。以下 PowerShell 命令从 `back-end/laslog-server` 运行。`laslogFormatFiles` 接收逗号分隔的源码路径，不是正则表达式。**省略该参数会选中所有 Java 源码**，不要对整个仓库批量排版。

```powershell
$source = 'src/main/java/org/las/log/project/ProjectRoleService.java'
.\gradlew.bat spotlessJavaApply "-PlaslogFormatFiles=$source"
.\gradlew.bat spotlessJavaCheck "-PlaslogFormatFiles=$source"
```

前端从 `front-end` 运行 `yarn eslint --fix <文件>`，样式用 `yarn stylelint --fix <文件>`。`yarn lint` 依次执行 ESLint、Stylelint 和类型检查。格式调整与行为修改分开审阅。

## 选择回归测试

准备好 [Java 21、Docker 和已核验的 SDK 仓库](../../../back-end/laslog-server/README.md#获取固定-sdk)。从后端目录运行，例如：

```powershell
.\gradlew.bat test --tests '*ProjectRoleIntegrationTest'
.\gradlew.bat verifySsoBffRuntime --tests '*BffPolicyTest' --tests '*IndependentBffRuntimeIntegrationTest' "-PlasSsoArtifactRepository=$env:LASLOG_SDK_REPOSITORY"
```

第二条命令中的 `LASLOG_SDK_REPOSITORY` 是你在当前终端设置的 Maven 目录，不是应用配置。查看 `build/test-results/<任务名>/`，确认目标用例实际执行。Docker 不可用时部分数据库用例会跳过；跳过不等于验证通过。不要连接开发者正在使用的数据库。

前端在安装锁定依赖后运行 `yarn test tests/unit/session.spec.ts`。浏览器回归先执行 `yarn build` 和 `yarn playwright install chromium`，再执行 `yarn test:browser --config tests/playwright.static.config.ts --workers=2`。拦截 API 的浏览器测试只证明页面如何处理响应，不能证明后端已授权或玩家已到服。端口和真实联调的区别见[前端说明](../../../front-end/README.md)。
