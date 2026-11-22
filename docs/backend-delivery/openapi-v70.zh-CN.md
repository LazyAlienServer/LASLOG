# V71 浏览器 API 接入指南

[English](openapi-v70.md) · [后端交付入口](README.md) · [OpenAPI 3.1 JSON](openapi-v71.json) · [V71 全量路由索引](controller-routes-v71.json)

静态 OpenAPI 定义浏览器 JSON 及头像二进制增量；行为以当前实现和领域契约为准。`x-source` 标明实现，`x-required-properties` 表示功能启用条件，不代表授权。V62 索引和 V63–V70 制品与证据仍是历史记录。

## 前端调用范围

下表列出前端调用模块，不等于每项 API 均有已交付界面或已和 V71 联调。

| 当前 JSON 消费场景 | 工具模块（`front-end/app/utils/` 下，省略 `.ts`） |
| --- | --- |
| BFF 启动与本人安全 | `session`、`csrf`、`recent-password`、`browser-sessions`、`minecraft-identities` |
| 入站、平台权限和恢复 | `entry`、`authorization`、`administrators`、`platform-access`、`visitor-assignments`、`profile`、`notifications`、`notification-preferences`、`recovery`、`operations`、`audit-retention`（仅 JSON 状态） |
| 服务器、资格和封禁 | `servers`、`server-lifecycle`、`server-rules`、`server-deletion`、`whitelist-applications`、`whitelist-review`、`entitlement-governance`、`entitlement-support`、`extension-cooldown`、`known-principals`、`bans` |
| 项目成员与治理 | `projects`、`project-history`、`project-invitations`、`project-owners`、`project-roles`、`project-settings` |
| Minecraft 与网关 | `minecraft-confirmation`、`minecraft-connections`、`offline-identity-release`、`gateways`、`game-execution`（全部范围分支） |

`api.ts` 提供同源 JSON 与原始头像上传（响应为 JSON）；`profile.ts` 也读取会话私有 PNG。只有头像二进制增量进入 OpenAPI，登录/密码表单和审计 CSV 仍只在索引。V71 不改权限解释目录，目录不授浏览器业务权限。旧解码器或 fixture 不能代替当前合同。

## 客户端须遵循的传输规则

- 浏览器使用同源凭据和托管 Cookie `__Host-laslog_session`（Secure、HttpOnly、SameSite=Lax、Path `/`、无 Domain）。非安全方法的 JSON 请求必须**同时**带会话 Cookie 和 `GET /api/auth/csrf` 返回的掩码证明，按 `headerName` 发送（当前 `X-CSRF-TOKEN`；`_csrf` 用于表单）。服务端还要求且只允许一个精确匹配配置的 `Origin`，拒绝跨站 Fetch Metadata。通常由浏览器设置 `Origin`，不要在 JavaScript 中尝试覆盖。证明绑定登录，登录轮换前的证明不适用于之后的命令。引导接口能读取状态，不授予业务权限；匿名会话正常可返回 `200`。
- 普通业务响应外层为 `data` 加 `requestId`；强 ETag 的稳定业务 envelope 不在响应体带 `requestId`，通过 `X-Request-Id` 关联。有些检查响应（如网关详情）和三个 `/api/auth/*` 引导响应没有 envelope。遵循具体路由的结构、可空字段、响应头和状态；错误按 HTTP 状态及公开 `error.code` 处理，不解析文字消息。
- 十进制字符串版本按文本保留。按路由要求使用对应检查结果中的精确强 ETag 作为 `If-Match`；缺失／过时的 HTTP 前置条件分别为 `428`／`412`，仅校验 body 版本的冲突可为 `409`。只有显式核对相同语义操作，或已存在的 `/by-key` 查询，才复用原始 `Idempotency-Key`。服务端重新检查作用域、用途、有效期和当前权限；键冲突或超时不能改用新键重试，一次性下发的秘密不可重放。受保护游标保持原值，沿用初始筛选项和分页大小。
- 近期密码指**发起操作的同一次 LAS LOG 登录**中验证过的 SSO 密码证据，从实际验证时刻起最多 15 分钟。另一个浏览器登录的证据、普通登录声明、查询状态或旧回执均不能替代，不授予业务权限。本人游戏连接 END 不需要额外密码，平台与服管 END 需要；PREMIUM／OFFLINE 解绑、legacy 治理和网关凭据变更按各自合同二次认证。OFFLINE 解绑另要求确认存档交接影响，PREMIUM 没有该字段。
- 本人／平台 END 和身份解绑可能返回 `202`，并带 `X-Game-Execution: ENFORCEMENT_PENDING`。条件式服管 END 等操作即使在排队也返回 **200**；必须查看精确操作状态及物理证据。逻辑 `ENDED`、已排队、`APPLIED`、`NO_ACTION`、`UNCERTAIN`、`PHYSICAL_CLOSED` 不等价。期限到达或 owner 不可用不等于有固定物理关断保证。见[本人 END](../zh-CN/t03-own-minecraft-connection-end-contract.md)、[平台 END](../zh-CN/t03-platform-connection-end-contract.md)、[服管 END](../zh-CN/t03-scoped-connection-end-contract.md)和[网络来源](../zh-CN/minecraft-network-source-contract.md)。
- V70 扩展经验证的 SERVER 抑制事务：待领取操作结为不动作，已领取结为不确定，既有终态事实不变。只擦除该根的私有关联与操作／回执载荷，保留 actor/key 不可复用及最小不可变事实。不发出服管 native 动作；原有全局命令及审计生命周期不变。
- 服管读只返回 IPv4 `/24` 或 IPv6 `/48` 掩码、来源类型及其原始时间／期限（最多 90 天）。只有强制审计且要求近期密码的平台调查能返回完整地址，从原始时间起最多 30 天。不要持久化、记日志、导出或放入 URL。来源不能授权准入，不能证明身份、设备或玩家当前位置。来源上报可关闭；隔离 DIRECT 实证不等于生产转发可信。
- V71 [资料](../zh-CN/w05-profile-contract.md)本人文本、联系方式与头像共用强 ETag。访客的他人展示省略两个文本键，展示始终不含 QQ。号码只在本人资料或当前有权且发起登录内近期密码有效的显式审计查阅中返回，不入 URL、日志或浏览器存储。头像上传为原始 octet-stream，读取成功为私有 PNG。

## 仅保留在全量索引中的操作

参见 [V71 索引](controller-routes-v71.json) 的方法、路径、`channel` 和 `transport`。头像上传/PNG 读取是明确建模的非 JSON 增量；以下类别仍不进入 OpenAPI，不伪装成未知 JSON 响应：

| 数量 | 边界 | 协议资料 |
| ---: | --- | --- |
| 7 | 浏览器登录／登出／重新认证跳转或表单：`GET /api/auth/login`、`GET /oauth2/authorization/las-sso`、`GET /login/oauth2/code/las-sso`、`GET /logged-out`、`POST /api/auth/logout`、`POST /api/auth/logout/global`、`POST /api/auth/reauthenticate` | [BFF/OIDC 与 CSRF](../zh-CN/w04-bff-runtime-contract.md)、[近期密码证据](../zh-CN/w04-password-evidence-contract.md) |
| 13 | 附件二进制操作：公告、投票、作品三类各自的普通与平台干预 `POST .../files`（6 项），三类普通 `GET`／`HEAD .../files/{file}/content`（6 项），`POST /api/v1/platform/announcements/{id}/investigations/files/{file}/content`（1 项） | [公告](../zh-CN/announcement-management.md)、[投票](../zh-CN/poll-management.md)、[作品](../zh-CN/work-management.md)、[文件传输](existing-api-consumer-guide.md#streamfile-and-receipt-exceptions)。上传用原始 `application/octet-stream`，不是 multipart 或 base64 JSON；元数据读和纯 JSON 命令仍在规范内。 |
| 1 | `POST /api/v1/admin/audit/export` 成功时返回 CSV（错误可以是 JSON） | [保留与审计导出](../zh-CN/w07-retention-audit-export-contract.md) |
| 20 | `/api/v1/gateway/**` 的机器操作，含 attempt 来源上报、命令领取／回执、native closure、有限时 HTTP 长轮询（不是 SSE） | [网关 API](../zh-CN/minecraft-gateway-api.md)、[执行协议](../zh-CN/w09-gateway-execution-command-contract.md)、[服管 END](../zh-CN/t03-scoped-connection-end-contract.md)、[来源上报](../zh-CN/minecraft-network-source-contract.md)。须用当前专用服务 Bearer，不使用浏览器 Cookie 或 CSRF。 |
| 3 | 内部签名 OIDC back-channel 登出，以及 liveness／readiness 探针 | [BFF/OIDC 与 CSRF](../zh-CN/w04-bff-runtime-contract.md)、[运维手册](operations-runbook.zh-CN.md) |

## 本地校验与生成 TypeScript 声明

从隔离集成树根目录运行，需要 Node 22.12+ 和 Python：

```sh
npm --prefix tools/api-contract ci --ignore-scripts --no-audit --no-fund
npm --prefix tools/api-contract run check
npm --prefix tools/api-contract run types -- /path/to/new/laslog-v71.d.ts
```

声明输出必须是新的 `.d.ts` 路径，不覆盖已有文件。`check` 检查索引与当前源的对应关系、OpenAPI 3.1 合法性、浏览器 JSON 路由的精确正向覆盖及 TypeScript 声明生成。[文档 CI](../../.github/workflows/api-contract.yml)对相关变更运行同一检查。不发布生成的声明、Swagger UI、嵌入式服务器配置或公开 OpenAPI／Swagger 端点。类型检查不配置浏览器传输，不校验任意运行时响应，也不授予权限或证明生产部署可用。
