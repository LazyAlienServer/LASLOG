# V1 公共 API 契约——提案

[W09-G](w09-game-reduction-reporting-contract.md)把202／X-Game-Execution扩到既有ban／archive／platform／visitor／gateway收紧，保原data。object status GET当前caller保护累计计数、no-store／无ETag。累计scope APPLIED不是operation专属receipt，旧／级联未决保pending；明确状态读取不重mutation。

W09-F已实现报告：[执行契约](w09-gateway-execution-command-contract.md)分稳定权益detail／ETag与动态执行。结束200／202 envelope data仍详情，X-Game-Execution为NOT_REQUIRED／APPLIED／ENFORCEMENT_PENDING；独立授权no-store／无ETag状态用十进制字符串计数。gateway long-poll／ACK stateless Bearer-only且async redispatch重认证，不整体包装redirect／stream。下文其他D0建议保各自范围。

- 日期：2026-10-01
- 状态：D0 评审建议；示例不代表已接受或已实现
- 实现边界：新后端已有响应/错误/请求 ID/分页参数/If-Match 工具，探针控制器仅在测试。安全游标、UUID-v7 生成、持久幂等事务仍待设计，生产业务路径仍拒绝。
- 范围：LASLOG JSON 业务/网关，不替代 SSO、OIDC 跳转、文件流及旧接口
- 英文源文档：[Common API Contract](../common-api-contract.md)

## 1. 路径与响应

新版 `/api/v1/...` 经代理保留路径；starter `/api/auth/...` 保留原契约，公共格式不能破坏跳转/回调，不复用旧 `code/msg/data`。

成功建议：

```json
{"requestId":"req-example","data":{"id":"resource-example"}}
```

错误建议：

```json
{"requestId":"req-example","error":{"code":"VERSION_CONFLICT","message":"资源已变更，请刷新后重试"}}
```

不重复 HTTP 数字码或 success 标记。客户端同时检查状态和领域数据，200 不等于允许；JSON UTF-8/application/json，204 无正文，201 在适用时附安全 Location。所有响应都有 X-Request-Id。**带强 ETag 的版本详情省略每次变化的正文 requestId，用该响应头关联**，正文仍为 `{data: ...}`；否则正文每次不同却同强标签不符合表示语义。标签还必须覆盖其他会改变表示的视图，不能仅假定数据库行版本足够。

requestId 由服务端管理，可接受经语法/长度校验的追踪提示，不承担身份或幂等。错误不返回栈、秘密、绑定者或不可见资源资料。可选 fields 数组为 `{field, code, message}`，不回显原输入值。

## 2. 身份、标识、数值和时间

- 主体有不可复用服务端 ID，唯一映射已验证 `(issuer, subject)`；用户名、QQ、指纹、Minecraft UUID 不是人类主键，登录不隐式授予成员或管理权。
- 新持久对象建议 UUID v7、标准连字符字符串；客户端按不透明 ID 使用，不当权限或存在证明。临时 ID 可有单独约束，旧 ID、官方/名字派生 UUID 不改成 UUID v7。
- JSON camelCase，枚举/稳定错误 UPPER_SNAKE_CASE；数据库命名独立。
- 可能超出 JS 精度的版本/代次用十进制字符串；网关 transferSequence/event sequence 仍是正 JSON 整数，上限 `2^53-1`，超出拒绝不舍入。预期版本精确比较。
- 时间用 RFC 3339 UTC/Z，服务端 `now >= expiresAt` 即过期，不等待定时清理；客户端不能延长。领域决定期限/保留，不默换本地时区毫秒数。
- 字段缺失/null 语义由 Schema 明确；写请求拒绝未知字段，避免错误参数或提权。显示名规范化不改变身份，离线 UUID 仍按精确大小写。

## 3. 错误目录（建议）

| HTTP | 候选错误 | 语义 |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | JSON/字段结构无效 |
| 401 | `AUTHENTICATION_REQUIRED`、`SESSION_EXPIRED` | 浏览器/服务认证缺失或无效 |
| 403 | `ACCESS_DENIED`、`ONBOARDING_REQUIRED`、`RECENT_AUTHENTICATION_REQUIRED` | 已认证但权限、入站、认证强度不足，不披露归属细节 |
| 404 | `RESOURCE_NOT_FOUND` | 不存在或按明确披露策略不可发现 |
| 409 | `VERSION_CONFLICT`、`STATE_CONFLICT`、`IDEMPOTENCY_CONFLICT`、`IDENTITY_UNAVAILABLE`、`ROUTE_CHANGED` | 权威版本/状态/独占归属冲突 |
| 410 | `CHALLENGE_EXPIRED`、`CHALLENGE_USED` | 临时凭证不可再用，且调用方可获知此信息 |
| 412 | `VERSION_CONFLICT` | HTTP If-Match 与当前表示不匹配 |
| 422 | `VALIDATION_FAILED`、`UUID_SOURCE_UNSUPPORTED` | 已解析的值不符领域约束 |
| 428 | `PRECONDITION_REQUIRED` | 缺失必须的并发前提 |
| 429 | `RATE_LIMITED` | 超限，适用时附 Retry-After |
| 503 | `SSO_STATE_UNAVAILABLE`、`AUTHORIZATION_STATE_UNAVAILABLE`、`PROFILE_LOOKUP_UNAVAILABLE` | 无法确认必要权威依赖，不授新权限 |

不替代领域原因码。正常完成游戏策略判断的 DENY 用 200/decision=DENY；调用方鉴权、坏 JSON、后端故障不能伪装策略允许或正常评估。身份是否绑定等私密信息不得通过状态/结构泄露。各接口明确不可见时的 404 策略，列表总数/过滤也不能覆盖无权资源。

## 4. 分页与过滤

变化集合建议 keyset/cursor，limit 默认 20、最大 100，越界返回 422 不默截。data=`{items,nextCursor}`，末页 nextCursor=null；无明确授权需求不强制总数。

服务端确定稳定排序加 ID 兜底。游标包含上一位置并绑定查询/过滤/排序上下文，需防篡改，不承担权限。每页重新评估范围/成员/资源状态，不恢复旧授权，也不承诺快照一致。各域定义过滤、null 排序及期间变化语义。

## 5. 乐观并发

版本资源详情返回强 ETag 和 version，相关写请求要求 If-Match；缺失必须前提用 428，不匹配用 412 VERSION_CONFLICT，遵循 [RFC 9110](https://www.rfc-editor.org/rfc/rfc9110.html#section-13.1.1)。治理不接受通配绕过。接口也可改用正文 expectedVersion（如网关管理草案），此时旧版本用 409 VERSION_CONFLICT；同接口不能有两套互相冲突的版本来源。

工具接受合法标签列表，仅强标签匹配成功；通配不足以编辑，格式错误用 INVALID_REQUEST。现有 `v<number>` 仅适用于该版本唯一确定稳定表示的场景；关联数据/受众/格式独立变化时，使用领域表示版本或正文 expectedVersion。条件响应前仍检查权限，标签不授权。

权限/版本/生命周期检查、修改、版本增加、审计/outbox 在所属存储事务原子提交。预期版本不是认证；多负责人同意、选票替换、首次绑定仍有本域事务约束，ETag 不自动解决。

## 6. 幂等与秘密单次交付

建议创建及不可重复/状态转换命令必须带 Idempotency-Key，记录按主体/服务、操作、键隔离。规范化指纹包含目标、版本前提和语义字段；含临时秘密用受保护摘要/HMAC，普通指纹/日志不存明文。

一般重放窗口建议24小时，由所属接口／保留覆盖，不延长五分钟挑战／窗口、显式准入期限或状态唯一性。ADR-0035取消Join Pass。同键不同语义409 IDEMPOTENCY_CONFLICT，并发相同请求串行一次提交；W09-D的transfer顺序／到期／当前权威规则优先于通用重放建议。

重放前鉴权及确认当前披露范围，不恢复过期权限、断开连接、旧绑定、已删内容或已撤销允许。不可逆动作即使响应丢失仍是已执行；原回执或当前状态拒绝按域规定。CSRF/二次认证错误后不自动重放高风险命令。

挑战消费与必需业务／审计／投递同事务提交。绑定重放不增第二归属，直接准入重放不续期／恢复已减少权威；过期／过时ALLOW返回ADMISSION_NO_LONGER_VALID。

W09-C挑战单次交secret，重放只metadata，明确替换单列；通用存储不保存确认URL／密码／OAuth Token。W09-D准入无pass secret，通用24小时建议不延长挑战／准入权威。

## 7. 授权与审计

资源所有服务推导主体、动作、范围和当前限制；ID、版本、游标、幂等都不是业务权威。普通资料/绑定写请求不能选 issuer/subject、管理员角色、可信模式或已验证游戏 UUID。

浏览器写操作有会话/CSRF，服务鉴权独立且不带人类管理权。ADR-0023 取消 V1 MFA，既有二次认证采用近期 SSO 密码证据；D1 完成新鲜度接入，403 原因码本身不提供认证。

审计/投递是业务事实而非 debug。只记录请求 ID、稳定原因、操作和允许的最小引用，不写秘密/禁止正文；领域保留/可见性仍有约束，通知失败不能回滚权限收紧。

## 8. 接受前验证

确认 Nuxt、网关客户端、starter 例外的字段/错误/版本兼容。D0 接受后做 Schema/序列化测试：未知字段、坏类型、整数精度、时间、分页授权、版本/幂等、秘密脱敏；数据库验证并发事务。撤销/转服竞争仍在 D2/D3，不凭字段规范宣称已实现授权。
