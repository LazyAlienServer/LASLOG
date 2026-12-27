# 浏览器登录和后端路由

[部署手册](../../../docs/zh-CN/operations/runbook.md) · [独立浏览器会话](independent-browser-session-contract.md) · [登录状态与令牌清理](security-state-contract.md) · [密码验证](password-evidence-contract.md)

浏览器只访问站点的同一 HTTPS 来源。LASLOG 后端作为机密客户端（BFF）完成 OIDC 登录，网页不接收 OAuth 访问令牌或刷新令牌。登录成功只确认身份，不创建成员关系，也不授予业务权限。

## 1. 分发与启用

`bootJar` 和 `bootRun` 将业务核心、SDK 适配器和浏览器 API 组合在一个进程中。使用[固定的外部 SDK](../../../back-end/laslog-server/README.md#获取固定-sdk)，不从相邻源码构建。`-core.jar` 不是网站；独立的 `-host-tool.jar` 不含 BFF、Starter 或 OAuth2，不启动会话作业，也不执行数据库迁移。

`laslog.sso.enabled` 默认为 `false`。关闭时不注册 SDK 的浏览器入口，未开放的路径默认拒绝。启用时使用独立浏览器会话，自动启动会话撤销同步。LASLOG 在内部使用 SDK 的 `independent` 模式；运维不填写 SDK 会话模式，填写 `legacy` 拒绝启动。平台入站、网关和活动统计分别启用。

撤销同步以 `laslog.sso.issuer` 和 `laslog.sso.client-id` 自动匹配已登记的发行方和受众。在 `laslog.sso.revocation-sync` 下提供专用的 `client-id`、`client-secret` 及已核验的 `security-epoch`，不另设 `enabled`、`issuer` 或 `recipient`。缺少或错配必需的注册、安全或撤销同步配置时拒绝启动。旧 Cookie 不转换；期限、签名覆盖和恢复条件见[独立浏览器会话部署与恢复](../../../docs/zh-CN/operations/independent-browser-sessions.md)。

## 2. 配置与传输

从[外部配置模板](../../../back-end/laslog-server/config/bff.yml.example)核对以下 `laslog.sso` 属性。不要把客户端密钥、令牌密钥或部署环境文件提交到仓库。

| 属性 | 要求 |
| --- | --- |
| `public-origin` | 精确 HTTPS 来源，无路径、尾斜杠、查询、片段或用户信息。不能从 `Host` 或转发头推导。 |
| `issuer`、`client-id`、`client-secret` | 经批准的发行方和专用机密客户端。回调与退出地址用配置的公开来源生成。 |
| `authorization-uri`、`token-uri`、`jwk-set-uri`、`end-session-uri`、`revocation-uri` | 使用经登记或发现文档核实的端点，与发行方同源。服务器端请求不跟随任意跳转。 |
| `scopes` | 必须包含 `openid`，另可申请获批的 `profile`。 |
| `http-timeout` | 100 毫秒至 30 秒，包含授权码兑换。 |
| `logout-state-ttl`、`worker-interval`、`worker-batch` | 前两项各 1 秒至 5 分钟；每轮处理 1 至 100 项。 |
| `session.idle-timeout`、`session.absolute-timeout` | 分别为空闲和绝对期限。省略时为 2 小时／24 小时；模板为 `P14D`／`P30D`，启用前须核实发行方的签名保留承诺。 |

Cookie 必须为 `__Host-laslog_session`，带 `Secure`、`HttpOnly`、`SameSite=Lax` 和 `Path=/`，不设 `Domain`。应用使用根上下文。普通本地开发 Cookie 不满足这些条件。

授权码通过 PKCE 和机密客户端认证兑换。令牌与 JWKS 响应各限 128 KiB，不自动重试授权码。验证签名、算法、发行方、受众、时间和 nonce；不调用 UserInfo 推导权限。保留安全状态、签名后通道退出及已知 OAuth 结果的撤销设置。LASLOG 不使用持续访问／刷新令牌，也不提供刷新配置。外部模板不需要旧会话和刷新配置。BFF 只连接 HTTPS 身份提供方，旧的 `allow-loopback-http` 不能开启 HTTP 登录。后通道退出只需要启用并设置 `replay-retention`（至少 3 分钟），不再配置 `lease` 或 `sid-retention`。远端令牌撤销作业的 `laslog.sso.revocation.lease` 仍然需要。

<a name="3-routes-and-csrf"></a>

## 3. 路由与 CSRF

| 请求 | 处理结果 |
| --- | --- |
| `GET /api/auth/login` | 发起登录。`returnTo` 只接受安全站内页面，未指定时用 `default-return-uri`（默认 `/workspace`）。`persist=true` 仅选择持久 Cookie；默认关闭，非法或重复值返回 400。 |
| `GET /oauth2/authorization/las-sso` | 发起有期限的授权事务，绑定 state、nonce 和 PKCE。 |
| `GET /login/oauth2/code/las-sso` | 验证回调并关联本地登录，或完成由同一登录发起的密码验证。 |
| `GET /api/auth/session` | 返回本次身份快照 `{authenticated,user}`，不套业务响应结构，不表示成员资格。 |
| `GET /api/auth/csrf` | 返回 `headerName`、`parameterName` 和掩码 `token`。请求头使用 `X-CSRF-TOKEN`，表单使用 `_csrf`。 |
| `POST /api/auth/reauthenticate`、`GET /api/auth/recent-password` | 分别发起和查看[本次登录的密码验证](password-evidence-contract.md)。 |
| `POST /api/auth/logout` | 结束本地登录，303 跳转至 `logout-success-uri`（默认 `/signed-out`）。 |
| `POST /api/auth/logout/global` | 需要当前身份。结束本地登录并转往 SSO，使用新的匿名会话保存退出事务。 |
| `GET /logged-out?state=…` | 由 BFF 校验同一会话、43 字符 state 和期限，仅消费一次，随后 303 跳转到退出结果页。 |
| `POST /internal/oidc/backchannel-logout` | 仅此签名退出通知使用专门的浏览器 CSRF／Origin 例外。验证签名、`sid` 和重放记录，成功返回 204。 |

边缘代理必须先将协议路径交给 Spring。**`/logged-out` 是后端回调，`/signed-out` 才是网页。** 网页重新检查会话，不能根据地址宣称退出成功。

浏览器修改请求需要唯一且精确匹配的 `Origin` 和当前会话的 CSRF 证明。登录前或其他会话的证明不可复用；获取证明时也拒绝跨站来源。退出采用顶层表单，不通过跨域请求跟随 SSO 跳转。获取失败时不提交，不自动重放。

已认证的会话快照和成功的入站状态响应带有 `X-Laslog-Login-Context`：这是当前登录的不透明比对标记，不是浏览器登录管理引用或凭据；同一登录内完成近期密码验证不会更换标记。退出界面仅在页面内存保留该标记，获取 CSRF 时以同名请求头发送一次。只有标记唯一且与已准入登录精确相符，证明响应才附带服务端自己的标记；缺失、不匹配或重复不改变普通证明响应。匿名和被拒绝的请求不披露标记。标记不替代顶层退出 POST 的 Origin 或掩码证明，也不能作为认证或授权依据。

### 错误处理

认证响应禁止缓存。会话结束与认证失败返回 401，来源或 CSRF 错误返回 403，依赖暂时不可用返回 503。资格查询失败不能伪装为退出、匿名或成功，详见[账号状态核验](sso-security-fence-contract.md)。

配置安全站内 `auth-failure-uri` 后，普通登录发起或回调的顶层导航失败可用 303 返回页面，只携带 `authError=failed|denied|unavailable` 和 `requestId`。不复制 code、state 或原始服务错误。未配置、非浏览器请求、JSON 请求和密码重认证失败仍返回安全 JSON。日志不记录凭据。

<a name="v1-host-utc"></a>

## 时间和后台作业

单实例信任由 NTP 同步、进程外监控的宿主机 UTC。就绪探针不判断时钟健康，校时不锁住应用也不触发重启。[排查时钟故障](../../../docs/zh-CN/operations/runbook.md#排查就绪状态和时钟故障)。

截止条件为 `now < expiresAt`，取所有适用截止中最早的一项。受保护事务在提交前复核，不能保证 JDBC 提交和时钟原子同步。HTTP 超时使用单调耗时；版本和因果次序不依赖 UTC 时间戳。回拨可能让仍存在的纯时间条件再次满足，前跳可能提前触发清理；两者都不能撤销已经提交的终止或一次性消费。记录实际时间，不改写审计。

后台撤销按固定延迟分批执行，不重叠、不重放业务命令。故障时保留已接受的作业，按租约和退避规则处理。[真实进程重启](../adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)结束旧登录与密码证据，不重算原截止。历史测试范围见[验证记录](../implementation/web-security/history-through-v70.md)。
