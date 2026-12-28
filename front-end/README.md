# LAS LOG 网页端：工作区界面

## 快速开始

使用 **Node 24.15.0**（见 `.node-version`），或使用其他符合 `package.json` 中 `engines` 要求的版本；Node 22.19.0 版本过低。通过 Corepack 使用 `packageManager` 固定的 Yarn 4.12.0；如果系统没有 Corepack，可按[前端 CI](../.github/workflows/frontend.yml)安装 `npm install --global corepack@0.34.0 --no-audit --no-fund`。确保 Yarn 及其子进程都使用选定的 Node；如果启动器绑定了较旧的安装，临时调整 `PATH` 也可能无效。

在 `front-end/` 中执行：

```powershell
corepack yarn install --immutable
corepack yarn dev
```

打开 `http://127.0.0.1:3000` 预览页面。开发服务默认把后端请求代理到 `http://127.0.0.1:8090`；没启动后端时，依赖 API 的操作不会成功。仅改页面交互时，可用下方的 Playwright 夹具，无需启动数据库或 SSO；要验证真实登录，请走[隔离联调](../docs/zh-CN/development/README.md#联调真实登录游戏与夹具)。`bootRun` 和 `yarn dev` 同时运行也不代表登录已配置。

前端是 Nuxt 4／Vue 3／TypeScript 静态单页应用（`ssr: false`）。Spring 充当机密客户端 BFF，启用时只使用[独立浏览器登录](../specs/zh-CN/web-security/independent-browser-session-contract.md)。网页不配置会话模式、不刷新 OAuth 令牌，也不保存令牌、密码或客户端密钥。

[工程结构与测试选择](../docs/zh-CN/development/README.md) · [工作区界面契约](../specs/zh-CN/web-security/workspace-ui-contract.md) · [浏览器 API v1](../docs/zh-CN/integration/browser-api.md) · [部署运行手册](../docs/zh-CN/operations/runbook.md)

## 运行与验证

验证命令从 `front-end/` 运行。在另一个终端运行，或先停止开发服务；只改局部时先选对应测试，不必重复跑整套浏览器验证。默认 Playwright 配置会调用 `yarn`；若尚未安装其 Corepack 命令入口，先运行 `corepack enable`。

```powershell
corepack yarn lint
corepack yarn test
corepack yarn build
corepack yarn playwright install chromium
$env:LASLOG_STATIC_TEST_PORT = '18092'
corepack yarn test:browser --config tests/playwright.static.config.ts --workers=2
```

`LASLOG_DEV_BFF_TARGET` 接受 HTTPS 源或本机回环 HTTP 源，不允许凭据、路径或查询字符串。它仅配置开发上游，不是公开 OIDC 源。构建将静态产物输出到 `.output/public`；部署环境没有 Nuxt BFF 或代理。运行静态浏览器用例前先构建，确认对应端口未被占用。不要提交本机的 `PLAYWRIGHT_CHROMIUM_EXECUTABLE` 路径。

| 要验证什么 | 入口与依赖 |
| --- | --- |
| 生成站点的浏览器回归 | 上述静态配置自动发现浏览器用例，只排除依赖开发代理或上游夹具的 `@dev-fixture` 用例。仅启动静态服务器，未拦截的业务请求不会转发给真实后端。 |
| Nuxt 代理和上游夹具 | CI 另跑 `yarn test:browser --grep @dev-fixture`，用默认配置和隔离端口 13000、18090、18091。 |
| 只测 Minecraft 确认 | `yarn test:browser --config playwright.minecraft.config.ts --workers=1` 使用 18091，不能和默认配置并行。 |
| 验证真实业务 HTTP、数据库和网关 | 走后端[官方 Velocity 隔离联调](../back-end/laslog-server/README.md#官方-velocity-隔离联调)，仍使用夹具身份。旧 `verifyGatewayBrowserNativeFlow` 依赖历史定制提供者，只用于[历史复现](../back-end/laslog-server/README.md#native-integration-verification)。 |

## 路由与浏览器状态

- `/`：公开概览和当前会话。
- `/login`：检查会话；明确为匿名后，由用户发起顶层登录导航。页面默认勾选「在此浏览器保持登录」，勾选时发送 `persist=true`，不延长服务端的绝对期限。
- `/workspace`：本人的摘要和任务链接；匿名用户转到登录页，检查失败时阻止继续并显示重试入口。身份不等同于成员资格或权限。
- `/me/profile`、`/me/access`、`/me/security`：个人资料、本人访问权限说明，以及会话、密码和退出操作。
- `/people`：已完成初始化的正式成员可搜索社区成员和访客。`/profiles/<UUID>` 和 `/profiles/@<handle>` 打开同一类受保护的详情；页面参数 `principalId` 可以是本地主体 UUID 或当前 `@handle`。访客不能通过详情链接直接读取他人资料或头像。
- `/onboarding`、`/notifications`、`/setup`：接受邀请、查看本人收件箱及偏好，以及经主机确认的设置和恢复。
- `/projects`、`/me/projects`、`/manage/projects`：浏览与创建项目、处理本人邀请、管理有权限的项目。
- `/activity`：查看 Minecraft 在线人数、本人观测时长和有权查看的排行。
- `/servers`、`/servers/<UUID>`：参与者可见的服务器列表，以及所选服务器的规则和本人访问流程。
- `/manage/servers`：权限范围内的配置、审核、资格及冷却期、封禁及申诉、生命周期及删除板块。
- `/admin/*`：平台治理、审计、运维、网关注册和端点绑定；实际可用的控件由当前权限决定。
- `/server-rules`：面向参与者提供规则、本人初次申请及续期申请、资格、封禁和申诉；提交及撤回均须显式操作，结果不可变。记录本身从不授予游戏准入 `ALLOW`。
- `/signed-out`：重新向服务端核查；仅到达该 URL 不证明已退出。
- `/logged-out`：BFF 全局退出的状态回调；在 SPA 回退之前路由到 Spring。
- `/minecraft-confirm`：将质询读入页面内存，从浏览器历史中清除片段，并要求在当前浏览器会话中核对后显式确认。

固定版本 SDK 解包后的 `{authenticated,user}` 中，`sub` 是 UUID，`username` 可变；丢弃 `businessPermissions`。HTTP 401／403／503、HTML 响应、身份数据畸形或网络故障均不得伪装成匿名状态或触发登录。合并并发检查；重置后丢弃过期响应。导航到受保护页面、返回浏览器或页面重新可见时重新检查。

JSON 请求只发往同源，禁止缓存和重定向，超时为八秒。客户端在运行时校验响应；身份快照与业务响应使用不同的格式。LASLOG 提供 `GET /api/auth/csrf`，返回绑定会话的 `X-CSRF-TOKEN`／`_csrf` 掩码凭证。退出前重新获取凭证并用顶层 POST 表单提交。全局退出需要确认；获取失败时不发送命令。不要持久保存凭证或自动重试写入。

## 代理与静态部署

Nitro 的 `devProxy` 会去掉挂载前缀。`config/proxy.ts` 在上游基址中恢复 `/api/`、`/oauth2/authorization/`、`/login/oauth2/` 和 `/internal/oidc/`。开发代理保留 `Host`，不额外信任转发头。真实登录用后端的 `laslog.sso.public-origin` 显式设置公开 HTTPS 来源；不要用前端的 `LASLOG_DEV_BFF_TARGET` 代替。登录期限和撤销同步也由[后端](../docs/zh-CN/operations/independent-browser-sessions.md)配置。部署时使用[对应发行说明](../docs/README.md)及同一发行包的网页和后端，不混用源码构建或旧版制品。

静态部署在 SPA 回退之前，将 BFF 路径前缀和精确路径 `/logged-out` 交给 Spring；`/signed-out` 仍由 SPA 处理。仅开发环境使用的中间件保留精确的根级回调路径，因为挂载式 Nitro 代理会额外加上尾部斜杠。API 或协议失败绝不能回退到 `200.html`。在边缘核查 HTTPS、安全的仅主机 Cookie、回调、退出和后通道可达性；本机 HTTP 界面或传输不构成浏览器认证验收。

普通页面及边缘采用 `strict-origin-when-cross-origin`，以保留同源顶层表单的 `Origin`。`/minecraft-confirm` 使用 `no-referrer` 并清除片段中的凭据。无扩展名的动态路由可回退至 SPA；缺失的静态资源仍返回 404。登录和密码流程的返回地址只允许符合前后端规则的站内页面，不带查询字符串或片段，也不继续执行原命令。

## 入站、资料与权限

- [检查和兑换邀请](../specs/zh-CN/platform/entry-invitation-contract.md)不提交 `qq`，包括 `null`。`entry-state` 分别返回关系与初始化状态。待初始化时去 `/me/profile` 补齐缺项；`PENDING` 表示附带权益尚未生效，读取本人回执不会激活权益。
- [本人资料](../specs/zh-CN/platform/profile-contract.md)首次设置 `handle`、补齐 QQ 用 `PUT /api/v1/me/profile/initialization`。已设置的 handle、文字、已有联系方式和头像分开编辑，共用同一强 ETag。版本冲突时保留本地草稿，重新读取后重新确认；不自动重放。
- 已初始化的合资格正式成员能在正常、已初始化正式成员的详情看到 QQ。目录、业务摘要和访客详情不返回 QQ。管理员特殊查阅是另一项操作，须具备对应权限、发起登录内近期密码、理由和确认，并记录审计。不要把资料、QQ、凭据或质询写入浏览器持久存储或日志。
- 项目命令和表单草稿归发起操作的组件所有。切换服务器分区不丢弃配置草稿；明确重读服务器详情时重新装载保存值。对失效请求丢弃迟到结果，结果未知时先查询原回执，只有用户明确确认后才能按约定原样重试。见[开发指南](../docs/zh-CN/development/README.md)。

在 Windows 上，静态生成可能出现来自上游 Nitro 的文件 URL 缓存驱动警告；应检查实际生成的页面，不能把警告本身视为成功或失败的依据。不得改用 Nitro 运行时来替代已审查的静态边缘配置。
