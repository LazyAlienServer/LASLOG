# V1 公共 API 指南

[English](../../api/common-api-contract.md) · [V71 浏览器指南](../../../docs/zh-CN/integration/browser-api.md) · [OpenAPI 3.1](../../api/openapi-v71.json) · [完整路由索引](../../api/controller-routes-v71.json)

浏览器接口声明的传输结构见 OpenAPI，其他传输见路由索引。实际行为、当前权限及运行门槛以实现和所属领域契约为准；索引列出接口不等于授予权限或保证部署可用。

## 路径、响应和错误

- 同源代理保留 `/api/v1/...`。普通业务 JSON 成功响应为 `{requestId, data}`；带强 ETag 的版本化包装为 `{data}`，保持表示字节稳定。网关详情及 `/api/auth/*` 引导响应等不包装。按各接口声明检查实际状态码、响应头、媒体类型及正文；`204` 无正文。
- 使用服务端生成的 `X-Request-Id` 关联追踪；调用方提供的值不是权威 ID。JSON 错误工具返回 `{requestId, error: {code, message}}`，可含 `error.fields: [{field, code, message}]`。按 HTTP 状态及公开 `error.code` 分支，不解析提示文案。不得回显秘密输入或披露不可访问资源；所属接口可明确用 `404` 隐藏不可访问的对象。
- 协议跳转／回调、浏览器认证表单、私有 PNG、附件流及审计 CSV 不自动包装为 JSON。见[浏览器传输例外](../../../docs/zh-CN/integration/browser-api.md)及[网关 API](../../../docs/zh-CN/integration/gateway-api.md)。机器接口使用当前独立 Bearer 凭据，不用浏览器 cookie 或 CSRF 证明；指令长轮询为有界 HTTP，不是 SSE，异步重新分派按 [W09-F](../minecraft-gateway/gateway-execution-command-contract.md)重新认证。正常策略拒绝可返回 `200` 和 `decision: DENY`；认证、输入及依赖故障不是正常策略判定。

## 浏览器权限与二次认证

使用同源凭据。浏览器非安全 JSON 方法须同时发送当前 BFF cookie 及 `GET /api/auth/csrf` 返回的掩码证明，采用响应的 `headerName`，并通过已配置的 Origin 和 fetch metadata 检查；登录轮换之前的证明不能用于之后的命令。表单及协议例外由 [BFF 契约](../web-security/bff-runtime-contract.md)定义。要求[近期密码](../web-security/password-evidence-contract.md)时，须同一发起 LAS LOG 登录中的 SSO 密码证据，自认证时起最多 15 分钟，不是 MFA，也不能使用另一登录的证据。本人连接 END 不加密码；平台及作用域 END、旧式路由治理变更及身份释放使用各自声明的二次认证。

资源所属服务检查当前主体、动作、权威作用域及限制；cookie、标识、版本、游标或回执均非业务授权。作用域见[权限矩阵](../platform/permission-matrix.md)，披露与审计见所属契约。诊断只用允许的最小引用，不在日志、URL 或浏览器存储中写入凭据或受保护的内容。

## 值、分页与并发

- ID 按不透明值处理，不能证明身份、资源存在或访问权。十进制字符串版本及计数保持为文本；网关契约声明的 JSON 整数序号为不超过 `2^53-1` 的正整数。按接口使用 UTC 时间并区分缺失和 null。所属领域独立于清理任务执行截止，客户端时钟不能延长。
- 当接口声明采用分页工具时，格式为 `{items, nextCursor}`。受保护游标是不透明值，须原样发送并保留原过滤条件和页大小。每页重查当前权限，游标不保证快照一致。页大小、游标期限、排序及过滤由所属接口决定；`PageParameters` 仅是参数边界，既非全局默认值，也不实现受保护游标。
- 接口声明强 `If-Match` 时，发送对应检查接口返回的精确标签。共享工具只匹配强标签，拒绝通配，语法错误用 `400 INVALID_REQUEST`。缺失和不匹配的 HTTP 前提分别是 `428 PRECONDITION_REQUIRED` 和 `412 VERSION_CONFLICT`；若仅用正文版本，陈旧版本可返回 `409 VERSION_CONFLICT`（如[旧式 CLEAR／SWITCH](../minecraft-gateway/legacy-route-governance-contract.md)）。只有版本能标识完整选定表示时才适用 `"v<number>"` 标签工具。并非所有带版本的接口都用 ETag；[资料契约](../platform/profile-contract.md)给本人的编辑使用共享强标签。

## 幂等与秘密单次交付

只按所属命令或查询声明发送 `Idempotency-Key`。保留原键用于明确对账同一命令或已声明的 `/by-key` 查询；重新检查作用域、用途、有效期及当前权限，不设通用重放窗口。键不匹配或到期并不授权换键重试；不要在 CSRF 或二次认证失败后自动重放变更。原回执不能延长截止或恢复资格、已换代绑定及已收紧的准入。

单次签发不重送秘密。[浏览器确认](../minecraft-gateway/minecraft-browser-confirmation-contract.md)重放仅返回元数据，替换走独立操作。[直接准入](../minecraft-gateway/direct-minecraft-admission-contract.md)无 Join Pass，须重查当前权限、顺序及期限；重放不续期旧 ALLOW。

## 游戏缩权与执行状态

- [W09-F](../minecraft-gateway/gateway-execution-command-contract.md)结束权益时 `data` 仍为原详情；[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md)把同样报告扩展到声明的封禁、归档、平台访问、访客及网关变更，不替换原数据。此类接口的 `202` 搭配 `X-Game-Execution: ENFORCEMENT_PENDING` 表示待执行，`200` 可为 `APPLIED` 或 `NOT_REQUIRED`。稳定详情及其 ETag 与变化的执行状态分开。
- W09-F 精确来源及 W09-G 作用域累计状态 GET 均复查**当前调用方**，返回 `200`、`Cache-Control: no-store`、无 ETag，指令计数为十进制字符串。累计 `APPLIED` 涵盖该作用域纳入的指令，不是特定变更的回执；旧的或级联未决事项可保持待执行。不可用／未知证据不算执行完毕。有精确操作查询时按授权读取；明确状态读取不重做变更。
- HTTP `200` 不通用地表示完成。[本人 END](../minecraft-gateway/own-minecraft-connection-end-contract.md)、[平台 END](../minecraft-gateway/platform-connection-end-contract.md)及身份释放可返回 `202` 待执行；[条件式服务器 END](../minecraft-gateway/scoped-connection-end-contract.md)即使待执行也返回 `200` 操作结果，不是无条件全局 END。逻辑 `ENDED`、排队／待执行、`APPLIED`、`NO_ACTION`、`UNCERTAIN`、未知和 `PHYSICAL_CLOSED` 不能互换。物理关闭只能由所属物理证据确立；失联、归属方不可用或截止已过既非证明，也不是固定时限承诺。
