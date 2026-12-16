# 将浏览器客户端接入 LASLOG

[后端运行手册](../operations/runbook.md) · [独立浏览器会话的部署与恢复](../operations/independent-browser-sessions.md)

**适用人员：** Nuxt SPA 或经批准的第一方客户端维护者。**开始前：** 使用同一构建的网页和后端，并在获准的隔离 HTTPS 来源上配置 BFF。当前 [RC2 本地候选](../../releases/0.1.0-rc.2.md)由后端的 `laslog.sso.enabled` 启用登录与会话撤销同步，`laslog.sso.public-origin` 指定浏览器入口；前端不配置 SSO 机器凭据或会话期限。已发布的 RC1 使用[自己的配置与安装说明](../../releases/0.1.0-rc.1.md)。前端调用模块、源码路由或匿名请求成功，均不代表页面已经交付，也不代表已登录用户有权操作。

## 接入浏览器

1. 使用同源凭据。保留浏览器导航和表单 POST 的声明路径，OIDC 回调不能交给 SPA 兜底。BFF 只提供 [独立浏览器会话](../../../specs/zh-CN/web-security/independent-browser-session-contract.md)；仅限当前主机的安全 Cookie 不是服务 Bearer。客户端不得读取、保存或刷新 OAuth 凭据。
2. 读取 `GET /api/auth/session`。匿名也可返回 200，须看响应体。每次不安全浏览器 JSON 请求同时携带当前 Cookie 和 `GET /api/auth/csrf` 返回的掩码证明，按其 `headerName`（当前 `X-CSRF-TOKEN`）传递；`_csrf` 用于表单。确切 Origin 由浏览器发送，不能伪造；登录轮换后丢弃旧证明。
3. 按确切方法读取响应：常规业务 JSON 成功为 `{requestId,data}`；强 ETag 响应包装省略响应体中的 `requestId`；部分响应（网关详情、三个身份引导响应）无包装。用 `X-Request-Id` 关联。联系信息、完整来源地址、会话凭据、验证链接片段及秘密不可进入日志、URL 或客户端存储。
4. 对带版本写操作，先查看确切资源。原样传递不透明游标、原筛选与同页大小、十进制字符串版本；如要求强 ETag，则发送确切标签。缺前置条件为 428，陈旧标签 412，单纯请求体版本冲突可能为 409。近期密码是同一次发起的 LASLOG 登录内真实 SSO 密码证明，距认证时刻最多 15 分钟，不授业务权限。本人连接结束无额外密码要求，平台／服管断开、关系解绑和网关凭据操作按各自门槛。
5. 确认并只提交一次。结果未知时，只能按所属操作查询有权读取的确切结果，或依据声明，用原幂等键调用 `/by-key`。CSRF、鉴权、版本、密码失败后不自动重放。新键不是重试；一次性秘密不会重放。游戏处置见[连接状态指南](../gateway/manage-game-connections.md)：HTTP 200 也可能仍待执行。
6. `POST /api/v1/invitations/redeem` 只接收 `token`、`confirmed` 和适用的 `serverConsents`，拒绝 `qq`（含 `null`）。`403 PROFILE_INITIALIZATION_REQUIRED` 表示去本人资料补齐缺项，不是注销。提交 `PUT /api/v1/me/profile/initialization` 后，用 `GET /api/v1/me/invitation-redemptions/{id}` 查实际结果；`PENDING` 不是已授予，读回执不触发重试。见[入站邀请](../../../specs/zh-CN/platform/entry-invitation-contract.md)。
7. [Minecraft 活动接口](../../../specs/zh-CN/minecraft-gateway/activity-contract.md)要求当前入站及资料初始化。访客没有全服统计或榜单。部分覆盖、无观测与未配置分别展示；不要把 401、403、404 或 503 映射为零人或零时长。榜单姓名可空；不从内部 ID 拼姓名，不用游标跨登录或筛选重读。

**成功：** 已配置的同源入口返回预期结构，调用者只能查看当前有权访问的对象。**失败时：** 按 HTTP 状态与公开 `error.code` 分支；区分 401 登录、403 权限或来源／证明、412 重读对象、503 依赖。不要解析错误文案、绕过 404 披露边界或放宽权限以通过测试。

## 目录、详情和选人

`GET /api/v1/people` 按 `@handle` 或昵称搜索。`GET /api/v1/profiles/{selector}` 接受本地 UUID 或当前 `@handle`，社区头像路径只接受 UUID。两类读取均限合资格且已初始化的正式成员。只有单人详情可以返回正常、已初始化成员的 QQ；不要从列表推断它是否存在。

治理查询使用 `GET /api/v1/admin/people`。业务选人使用该操作自己的候选接口，分页沿用原搜索条件。选中后按接口提交 `principalId`，不再按可变名称解析。访客仅通过已有读权的业务取得摘要，以及同一资源下经授权的缩略图。见[人员领域契约](../../../specs/zh-CN/platform/people-directory-and-handle-contract.md)。

## 处理非 JSON 操作

| 类别 | 接入方式 |
| --- | --- |
| 七条身份路由（登录、OAuth 跳转／回调、登出后、本站／全局退出、近期密码） | 按声明使用浏览器导航或表单，不按普通 JSON fetch 处理。 |
| 十三条附件路由 | 上传原始 `application/octet-stream`，不走 multipart/base64 JSON；仅有权客户端可下载。见[作品](../collaboration/publish-works.md)、[公告](../collaboration/publish-announcements.md)、[投票](../collaboration/run-polls.md)。只在路由索引中。 |
| 私有资料 PNG | 本人和社区头像／缩略图，以及作品和具名投票的作用域缩略图，均在 OpenAPI 标记二进制传输；上传用原始字节及本人资料强 ETag。见[个人资料任务](../account/profile-and-notifications.md)。 |
| 审计 CSV | 使用明确授权的导出操作，错误可为 JSON。不要缓存或当调查导出。 |
| 机器 API 与内部入口 | 网关机器路由使用独立凭据；执行命令为 HTTP 长轮询，活动上报为独立 HTTP 心跳，不使用 SSE 或 WebSocket。签名登出和两个健康探针属于内部／探针传输。见[网关接入](gateway-api.md)和[运行手册](../operations/runbook.md)。 |

## 校验与生成 TypeScript 声明

在隔离检出的仓库根运行，要求 Node 22.12+、npm 10+ 与 Python：

~~~sh
npm --prefix tools/api-contract ci --ignore-scripts --no-audit --no-fund
npm --prefix tools/api-contract run check
npm --prefix tools/api-contract run types -- /path/to/new/laslog-v71.d.ts
~~~

最终目标文件须尚不存在。检查覆盖源码路由索引、OpenAPI 3.1 有效性、应覆盖操作和类型生成，不验证运行时数据、授权或部署。[API 工作流](../../../.github/workflows/api-contract.yml)在相关源码与契约变化时运行；仓库不附生成声明或 Swagger UI。

## 相关契约

- [HTTP 契约](../../../specs/zh-CN/api/README.md)、[OpenAPI](../../../specs/api/openapi-v71.json)、[完整路由索引](../../../specs/api/controller-routes-v71.json)
- [通用 API 约定](../../../specs/zh-CN/api/common-api-contract.md)
- [BFF 路由与 CSRF](../../../specs/zh-CN/web-security/bff-runtime-contract.md#3-路由与-csrf)、[近期密码](../../../specs/zh-CN/web-security/password-evidence-contract.md)、[资料隐私](../../../specs/zh-CN/platform/profile-contract.md)、[审计](../../../specs/zh-CN/platform/retention-audit-export-contract.md)
