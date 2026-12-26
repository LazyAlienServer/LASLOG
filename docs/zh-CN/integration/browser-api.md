# 将浏览器客户端接入 LASLOG

适用于本站网页，不是给外部网站申请登录的 OIDC 接口。用匹配的网页和后端，在[已配置登录的 HTTPS 站点](../operations/independent-browser-sessions.md)同源调用。先看下面的请求顺序；完整字段及可校验的示例在 [OpenAPI](../../../specs/api/openapi.json)，按路径或 `operationId` 查找。安装和升级按[对应发行版](../../README.md)操作。

## 接入浏览器

### 1. 判断登录状态

`GET /api/auth/session` 即便返回 200 也可能尚未登录：

```json GET /api/auth/session 200 anonymous
{"authenticated":false,"user":null}
```

此时让浏览器导航至 `/api/auth/login?returnTo=%2Fworkspace`。回到本站后重新读会话：

```json GET /api/auth/session 200 signedIn
{"authenticated":true,"user":{"sub":"019b2465-1600-7000-8000-000000000001","username":"river","businessPermissions":{}}}
```

登录不代表已入站。不要从用户名、空权限对象或 SSO 身份推导本站权限。Cookie 由浏览器携带，网页不保管 OAuth 令牌或客户端密钥。

### 2. 发送受保护的 JSON 请求

下面的函数只检查邀请，不兑换。`token` 由用户提供，勿放入 URL、日志或持久存储。先在当前会话取证明；登录轮换、证明获取失败或请求被拒时，不自动重发。

```js
async function inspectInvitation(token) {
  const proof = await fetch('/api/auth/csrf', { cache: 'no-store' })
  if (!proof.ok) throw new Error(`CSRF: ${proof.status}`)
  const csrf = await proof.json()
  return fetch('/api/v1/invitations/inspect', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
    body: JSON.stringify({ token }),
  })
}
```

`fetch` 默认携带同源 Cookie，`Origin` 由浏览器发送。`headerName` 当前为 `X-CSRF-TOKEN`，表单使用 `parameterName`（`_csrf`）。以下写请求也要这份保护，示例只列新增要求。

### 3. 检查、兑换和查回执

1. 检查上例的状态和响应。成功时展示 `data.kind`、有效状态、服务器及规则，记下 `data.invitationId`。不同意就停在这里。
2. 用户明确确认后才 `POST /api/v1/invitations/redeem`。无附加服务器时发送 `{token, confirmed: true}`；有附加项时按检查结果逐个提供 `serverConsents`，包括 `serverId`、`rulesId`、`rulesVersion`、`serverRevision`。正文不传 `qq`，包括 `null`。
3. 需要初始化时，先读 `GET /api/v1/me/profile`，按[入站指引](../getting-started/join-laslog.md)补齐资料，带该资料的 `If-Match` 提交 `PUT /api/v1/me/profile/initialization`。用邀请 ID 而非秘密查询 `GET /api/v1/me/invitation-redemptions/{id}`。`data.state` 表示附加权益：`NONE` 无附加项，`PENDING` 尚未生效，`APPLIED` 已应用，`CLOSED` 已关闭。查询不会再次兑换，也不证明当前能进服。

### 4. 修改资料且不覆盖别人刚保存的内容

读取 `GET /api/v1/me/profile`，保留响应头 **ETag 原值**。假设收到 `ETag: "v3"`，用户确认编辑后发送：

```http
PUT /api/v1/me/profile HTTP/1.1
Content-Type: application/json
If-Match: "v3"
X-CSRF-TOKEN: <本次证明>

{"displayName":"River","bio":"Building the west bridge.","confirmed":true}
```

成功后使用新的 `data` 和 ETag。`412 VERSION_CONFLICT` 表示检查后资料已变化：保留草稿，重读、比较并请用户重新确认。`428` 表示漏了条件。不能自己拼标签、用 `*` 或把响应体版本当标签。

### 5. 查服务器和分页

`GET /api/v1/overview/management?sections=TOTALS,PENDING` 返回当前管理作用域和两个聚合区块，不遍历分页。省略 `sections` 时取全部六类（另有 `OPERATIONS`、`STORAGE`、`GOVERNANCE`、`ACTIONS`）；参数键或区块名重复返回 `400`。固定服务器管理员不会收到其他作用域的数据：仅有受管服务器总数、本作用域待审数和可用导航，平台专属区块为 `RESTRICTED` 并带 `data: null`。当前登录及作用域不满足时请求失败，而不是返回空列表。所有写入仍经原有精确资源接口处理。

`GET /api/v1/servers/available` 返回参与者可见的 `data.items`（含 `serverId`、`name`、`revision`）和 `qualificationOwnerAvailable`。管理列表是 `GET /api/v1/servers`。这两个列表都不接受分页参数。

有管理权限时，服务器连接列表才使用下面的分页方式：

```http
GET /api/v1/servers/{server}/connections?limit=1 HTTP/1.1
```

将 `{server}` 换成实际 UUID。若 `data.nextCursor` 非空，下一页仍用同一登录、同一服务器及 `limit=1`，追加 `&cursor=` 和经 URL 编码的原游标；为 `null` 时结束。切换筛选、身份或页大小要从第一页重新查。版本号作为字符串保留。

服务器空间用 `GET /api/v1/servers/{id}/presentation` 读取参与者可见的展示资料和生效连接地址；此响应没有强 ETag，不能用于后续写入。管理端通过 `GET /api/v1/servers/{id}` 检查强版本，再用 `PUT /api/v1/servers/{id}/presentation` 提交明确确认、原始地址覆盖（`null` 继承）和有序展示字段；按原有授权、Origin 和 CSRF 规则处理。公告及投票的 `view=SERVER_OVERVIEW` 只和 `scopeKind=SERVER`、`scopeId` 一起使用。

跨服管理概览使用 `GET /api/v1/manage/servers`；申请、申诉、封禁、当前权益和当前固定服务器管理员分别追加 `/applications`、`/appeals`、`/bans`、`/entitlements` 和 `/administrators`。后一项仅平台管理员可读，其余按当前平台或固定服务器任命范围查询。传 `serverId` 与 `principalId` 时按确切本地 UUID 取交集（概览只有 `serverId`），不使用 SSO 主体替代。受支持的筛选条件见 OpenAPI；默认每页 20 条，续页必须保持登录、筛选和页长。各路由不缓存，不返回申请说明、治理理由或完整历史。

界面可以链接到 `/manage/whitelist?principalId=…`、`/manage/server-moderation?tab=bans&principalId=…`（申诉用 `tab=appeals`）或 `/manage/server-entitlements?principalId=…`，并可附加 `serverId`。不要把关键词、游标、理由或私密详情加到页面地址。清单不是版本凭据；打开精确目标后使用原详情和命令，有近期密码要求的命令仍照常核验。

### 6. 提交白名单申请

1. `GET /api/v1/servers/{id}/preview` 读取规则和服务器 ETag。查 `GET /api/v1/servers/{id}/rule-acceptance`；未接受当前规则时，展示原文，经确认后向同一路径 POST `rulesId`、`rulesVersion` 和 `confirmed: true`，并带服务器 `If-Match`。
2. `GET /api/v1/servers/{server}/applications/me` 检查受理状态、已有申请和冷却期限。确认仍是检查过的服务器与规则后，提交 `POST /api/v1/servers/{server}/applications`，携带服务器 `If-Match` 及为这次申请新生成的 `Idempotency-Key`，正文示例：

```json POST /api/v1/servers/{server}/applications request
{"statement":"I would like to build the west bridge.","rulesId":"019b2465-1600-7000-8000-000000000005","rulesVersion":"2","confirmed":true}
```

3. `data.applicationId` 是申请编号，不是获批凭证。重新读取本人申请，按编号找 `items[].state`；`SUBMITTED` 是待审。规则已变则重新展示和确认。已有资格延期走[续期](../servers/player-access.md)，不重复提交首次申请。

### 7. 建立项目并邀请成员

具备资格的正式成员用 `POST /api/v1/projects`，带新的 `Idempotency-Key` 和以下正文。成功回执里的 `data.projectId` 是后续路径中的 `{project}`。

```json POST /api/v1/projects request
{"name":"West Bridge","summary":null,"projectType":"ENGINEERING","businessStatus":"PREPARING","confirmed":true}
```

旧客户端仍可同时省略 `projectType` 和 `businessStatus`；结果明确为未分类。项目列表可按这两项筛选，也可用 `UNCLASSIFIED` 查未分类。`q` 只匹配获准项目的名称及可读简介，`lifecycle` 支持 `ACTIVE`、`ARCHIVED`；更改任何筛选后应从第一页读取。项目列表仍只返回项目和受保护的 `nextCursor`，不返回总数。单项详情返回项目类型、业务状态和管理版本 ETag；状态操作还使用当前负责人集合版本。负责人应先读取 `/classification` 的管理员任期影响，再提交同一路径的一次性确认。已分类项目的负责人或有效管理员可显式 `POST /business-status`；完成可带备注，完成后仅能重开为进行中。受到版本或影响冲突时重新检查，不新造操作键重试未知结果。详见[项目类型与业务状态](../../../specs/zh-CN/collaboration/project-management.md#项目类型与业务状态v6)。

有成员管理权限时，先查 `GET /api/v1/projects/{project}/member-targets` 选定本站 `principalId`，再读 `GET /api/v1/projects/{project}/governance` 的 `ETag`、`data.managementVersion` 和 `data.ownerSetVersion`。确认后 `POST /api/v1/projects/{project}/member-invitations`，用该 ETag 作 `If-Match`，为邀请另建一个 `Idempotency-Key`：

```json POST /api/v1/projects/{project}/member-invitations request
{"expectedManagementVersion":"1","expectedOwnerSetVersion":"1","principalId":"019b2465-1600-7000-8000-000000000009","confirmed":true}
```

`INVITATION_ISSUED` 只表示邀请已发出，`INTENT_RECORDED` 也不代表通知已送达。要确认入组，查询当前成员。详见[项目管理](../collaboration/manage-projects.md)。

## 判断错误和未知结果

普通成功响应为 `{requestId,data}`；使用强 ETag 的版本化响应不在正文放 `requestId`。会话等引导接口、部分详情不包装。按每个操作声明处理，用 `X-Request-Id` 关联排查，不记录 Cookie、确认链接、邀请或个人联系方式。

| 遇到什么 | 如何处理 |
| --- | --- |
| 401 / 403 | 检查登录、来源、CSRF 和操作权限。`PROFILE_INITIALIZATION_REQUIRED` 去补资料，不是注销。要求[近期密码](../../../specs/zh-CN/web-security/password-evidence-contract.md)时，仅接受同一次发起登录内、认证起 15 分钟内的 SSO 密码证据。 |
| 404 / 409 | 不猜测隐藏对象是否存在。按 `error.code` 区分状态、正文版本或幂等冲突，不解析 `message`。 |
| 超时 / 503 | 先查确切对象、回执或声明的 `/by-key`。仅在接口允许且仍在重放窗口内才用原键和原输入核对同一操作。新键是新操作；一次性秘密不会重新交付。 |
| 200 / 202 | 仍须读取业务结果。游戏命令可能尚待执行，见[连接管理](../gateway/manage-game-connections.md)。[活动统计](../../../specs/zh-CN/minecraft-gateway/activity-contract.md)中无观测、部分覆盖、未配置或读取失败都不等于零人。 |

## 目录、详情和选人

[头像核验](../operations/recovery.md#人员资料与邀请权益)完成前，社区目录、他人资料与部分头像可能返回 `503 AUTHORIZATION_STATE_UNAVAILABLE`。稍后重试读取，不要把服务未就绪解释为“没有成员”。

已初始化且合资格的正式成员可用 `GET /api/v1/people` 按 `@handle` 或昵称搜索，`GET /api/v1/profiles/{selector}` 以本站 UUID 或当前 `@handle` 查看详情。只有获准的单人详情才可能返回 QQ。社区头像路径用 UUID。治理查询走 `/api/v1/admin/people`，业务选人用各自候选接口。访客只在已获准的资源内读取摘要与缩略图。见[人员规范](../../../specs/zh-CN/platform/people-directory-and-handle-contract.md)。

社区目录可用 `page=1&limit=20&sort=HANDLE_ASC` 查编号页，配合 `relationship` 与 `q`。响应为 `{data:{items,total}}`；`total` 是筛选后、分页前当前可见的人数，超出末页仍返回该总数和空列表。`limit` 为 1–100、默认 20；可改用 `NAME_ASC` 按昵称排序。不得同时送入 `cursor`；省略 `page` 时仍使用原受保护游标，不可传 `sort`。治理和业务选人保持游标接口。

目录和资料可附带 `activity`；编号页只为获准的正式成员行附带活动。详情才可附带 `minecraftAccounts`，不接受任意人时长请求，也不返回游戏 UUID 或分服活动。本人通过 `GET /api/v1/me/minecraft-identities` 获取当前绑定及 `linkRef`，明确操作时 `PUT /api/v1/me/minecraft-identities/default` 写入该引用。前台路由提交空请求 `POST /api/v1/me/foreground-visit`：不发网址、页面内容、Referrer 或时间，两种写入均取得当前 CSRF，不自动重试，成功返回 `204`。详见 [Minecraft 活动契约](../../../specs/zh-CN/minecraft-gateway/activity-contract.md#本人展示偏好与社区资料)。

## 精确人员管理详情

`GET /api/v1/admin/people/{selector}` 只接受本地 LAS LOG 主体 UUID 或 `me`。返回 `person` 和本地 `platformAppointment` 布尔值，任命记录不等于可用权限。`/thumbnail` 也要求相同目标授权；`/games`、`/connections`、`/projects`、`/works` 分页读取所属领域的净化记录，不返回总计。带上原 `limit` 和 `cursor` 延续同一目标同一分区的窗口；任何未授权、不匹配或失效的请求都不能用旧内容填兜。

服务器权益、申请、封禁、申诉与任命复用各自现有管理查询的 `principalId`，准确冷却仅在选择服务器后由其原接口检查。审核或处置打开原业务页面。在线审计复用 `/api/v1/admin/audit/events` 的 `targetKind=MEMBER`、`targetId` 及 UTC 时间范围；`actorId` 不是目标筛选，结果不能代替各领域的完整历史。权限诊断复用原管理员解释接口；浏览器不使用结果授权真实操作。

## 高风险操作影响

影响读取使用同源会话、不接受查询参数（既有平台访问接口的 `action` 除外），返回 `Cache-Control: no-store`，不是操作回执或执行许可。

| 操作 | 只读路径 |
| ---- | ---- |
| 暂停、恢复平台访问或降级 | `/api/v1/admin/platform-access/{principal}/impact?action=…`（既有版本、职责摘要与 digest） |
| 新建封禁 | `/api/v1/servers/{server}/bans/targets/{principal}/impact` |
| 移除指定白名单权益 | `/api/v1/servers/{server}/entitlements/{entitlement}/removal-impact` |
| 撤销指定访客授权 | `/api/v1/admin/visitor-assignments/{id}/revoke-impact` |
| 负责人归档／发起删除 | `/api/v1/projects/{project}/archive-impact`；`/api/v1/projects/{project}/deletion-impact` |
| 独立平台项目干预 | `/api/v1/platform/projects/{project}/interventions/archive-impact`；同前缀的 `deletion-impact` |
| 服务器归档／发起删除 | `/api/v1/servers/{server}/archive-impact`；同前缀的 `deletion-impact` |

新接口返回对应动作、精确 `scopeId` / `targetId`、所属领域版本、`recheckAt` 和按 `CHANGE`、`PRESERVED`、`UNKNOWN` 分类的影响。未知不填零。会话、目标、输入、版本或影响变化后，浏览器取消原确认；超过 `recheckAt` 须重查。用户明确提交时先再次读取，若观察到变化只展示新结果，不自动写入。预检到提交之间仍可能有并发变化；最终执行遵循原命令的锁、版本、权限、期限、确认、CSRF、密码与幂等约束，不将影响读取当成事务承诺。领域回执、网关执行与物理断开是独立证据。

## 平台邀请与访客授权历史

`GET /api/v1/admin/invitations` 按签发人、类型、状态、签发时间筛选。`GET /api/v1/admin/invitations/{id}/redemptions` 分开返回人员兑换和附带权益的激活结果。两者都不返回原始邀请码、摘要或 SSO 主体。已发放是历史结果，不是当前权限。撤销邀请仍走原接口，不撤回已生效资格。

`GET /api/v1/admin/visitor-assignments` 支持精确人员和资源、能力、状态及期限筛选。`otherActiveSources` 仅指同一主体、能力及资源的其他有效访客记录；真实资源资格须由所属域判断。三个列表均沿用当前管理员核验、受保护游标与 `no-store`。续页不更改过滤或页大小；发生冲突或读失败时重新明确查询，不重发业务命令。

## 处理非 JSON 操作

- 登录、回调、近期密码和退出按 [BFF 协议](../../../specs/zh-CN/web-security/bff-runtime-contract.md#3-routes-and-csrf)使用导航或表单。代理先交给后端，不能由 SPA 兜底。
- [作品](../collaboration/publish-works.md)、[公告](../collaboration/publish-announcements.md)、[投票](../collaboration/run-polls.md)的附件用原始 `application/octet-stream`，不是 multipart 或 base64 JSON。审计 CSV 只走授权导出；错误可能为 JSON。
- 私有头像和缩略图读取返回 PNG。上传静态 JPEG 或 PNG 原始字节时用 `application/octet-stream`，带本人资料 ETag、准确字节数 `size` 和 `confirmed=true`。见[个人资料](../account/profile-and-notifications.md)。[网关](gateway-api.md)不使用浏览器凭据。

## 校验与生成 TypeScript 声明

使用 Python 3.12、npm 和 `front-end/.node-version` 固定的 Node。先在 `front-end/` 用 `yarn install --immutable --mode=skip-build` 安装依赖；浏览器类型检查会解析 `markdown-it` 等依赖，但不需要构建 Nuxt。再从检出目录根运行以下命令，生成文件的输出路径必须尚不存在。

```sh
npm --prefix tools/api-contract ci --ignore-scripts --no-audit --no-fund
npm --prefix tools/api-contract run check
npm --prefix tools/api-contract run types -- laslog.d.ts
```

变更生产路由或移动控制器时，先运行 `python tools/api-contract/routes.py --write`，再同步 [OpenAPI](../../../specs/api/openapi.json) 并执行检查。只改变行号无需重写。[CI](../../../.github/workflows/api-contract.yml) 校验路由覆盖、归属、OpenAPI、请求与响应示例、类型生成和前端消费，不验证运行时授权。生成的声明不随仓库提交。

## 相关契约

[接口分类](../../../specs/zh-CN/api/README.md) · [完整路由索引](../../../specs/api/controller-routes.json) · [响应与并发](../../../specs/zh-CN/api/common-api-contract.md) · [资料隐私](../../../specs/zh-CN/platform/profile-contract.md) · [审计](../../../specs/zh-CN/platform/retention-audit-export-contract.md)
