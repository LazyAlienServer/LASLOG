# W04-B 发起会话近期密码证据——本地验收

本契约采用 [V1 宿主机 UTC 边界](bff-runtime-contract.md#v1-host-utc)；[T07 时钟锁存](../implementation/platform/v62-time-authority.md)属于历史。撤销、一次性回调消费及真实进程重启失效规则不变。


- 日期：2026-10-12
- 状态：本地持久化/公开SDK/协议/前端切片已验，实际独立SSO/TLS待验
- 依据：[W04-A](bff-runtime-contract.md)、[D1](identity-onboarding-contract.md)、ADR-0023/24、固定SDK `.20261007.1`

## 1. 单浏览器登录、单当前事务

POST `/api/auth/reauthenticate` 要求当前 BFF 身份、精确配置的 Origin 和新取的 HttpSession 掩码 CSRF 证明，`returnTo` 校验为规范站内非协议 UI 路径（≤256 字符，禁止外站、查询/片段、`/api`、`/oauth2`、`/login`、`/logged-out`、`/internal`、`/actuator`、`/minecraft-confirm`，由 V77 同步放宽 DB 约束；未传时回退 `laslog.bff.default-return-uri`）。不接收密码、subject、账号选择或命令正文，也不自动续执行命令。服务端创建绑定稳定 loginId 和进程代次的五分钟事务，替换该登录的旧事务与证据，并以 303 跳转到 `/oauth2/authorization/las-sso`。

SDK 公开配置器的授权定制器加入本地事务 ID 及 **`prompt=login,max_age=0`**。SDK／Spring 保留自己的请求存储库、新 state／nonce／PKCE、到期和单次消费逻辑；LASLOG 不复制或访问包私有过滤器或属性。LASLOG 在持久槽位内增加 state 绑定，只持久化其摘要；服务端捕获原 HttpSession 和 `OAuth2AuthenticationToken`。另一 HttpSession 复制槽位、旧／已替换／到期／正在处理的回调、已结束的登录，或已认证状态下非预期的普通回调，均在凭据交换前拒绝。

一个HttpSession一个当前请求，ID轮换保留稳定login，重启结束旧generation登录/未完OAuth/证据。初期单实例，不代表分布式或跨重启保登录。

## 2. 验证后消费证据

既有有界Code/公开Spring provider验RS256/signature/iss/aud/time/nonce/PKCE；公开OAuth2LoginAuthenticationFilter转换器取得**已验证**user，精确比较发起issuer/sub/sid。原始签名claim须integer非负auth_time、string sub/sid、acr urn:las:loa:1、string数组amr含pwd，拒缺失/字符串/小数/未来/旧/factor。factor本身非近期证据，必须关联forced-password事务及精确时间。

auth_time 不得早于事务发起秒（NumericDate 秒精度），不得在未来；仅 **auth_time <= now < auth_time+900 秒**，同时事务须未到精确五分钟。取得 marker／sid／login 锁后和持久工作后复查；`now` 直接取宿主机 UTC，无 JWT skew、iat、响应延迟、idle 或 refresh 延期。若仅因截止不再满足、证明行仍存在且登录仍有效，UTC 回拨可能让窗口再次满足；这不重开已消费的重认证事务、不恢复已撤销证明，也不改变存储的原截止。

Spring成功ID/CSRF轮换及SDK reindex后，原子CONSUMED并保存auth_time/精确期限，并发/重放不能两次成功。converter保留原Authentication，公开client repository包装保留原加密client，新重认证Token走W04-A结果保管/已知撤销，不替换或给browser。证据成功不等OP ACK，但收到凭据仍持久重试。

wrong nonce/非法证据无新窗口，发起login仍可用时保留其原身份Token；已驗不同subject/sid结束发起login/旧证据，不切账户。HTTP间logout/sid信号不得复活证据/login，新已收凭据排队。DB/time不授予；结束删除回滚留下行也受拒绝latch保护。

## 3. V9 与锁边界

新Flyway V9 `laslog.local_password_reauthentication`每login一个slot：loginId/generation、random transactionId、PREPARED/BOUND/CONSUMED/FAILED、allowlist return、created/expires精确300秒/state digest、仅CONSUMED有authTime/evidenceExpiry精确900秒。

无password/raw state/nonce/PKCE/IDToken/client secret/command/业务权限，expected identity取权威login。MyBatis随`SessionTokenCustody.withActiveLogin` **marker→sid guard→login→password slot**，login锁串行、重启到期退出共用屏障，远端HTTP无DB锁。HttpSession短monitor，token交换无session锁。refresh不写证据。

finish与结束/已知jobs/client删除同事务删除slot，普通global退出/destruction/idle绝对到期/sid/启动generation删除pending与accepted可用性；到期使用时生效，不靠cleanup。最多每login一slot，session-history保留后续。V1–V8不改，真实V8升级为空表，不给旧login捏造证据。

## 4. 接口/前端/未来command

| 路由 | 行为 |
| --- | --- |
| POST `/api/auth/reauthenticate` | 当前认证、Origin、CSRF 和返回地址白名单；准备事务后以 303 跳转到中间授权端点 |
| GET `/api/auth/recent-password` | 仅限当前已认证的本人登录；no-store、不套响应包装，返回 `{recent,authTime,expiresAt}`；`recent` 为 `false` 时两项时间均为 `null` |
| 原授权/callback | 同固定登记、新SDK协议事务、本地forced-password关联 |

默认完整应用已包含这些 BFF 端点，但仅在显式 `laslog.bff.enabled=true` 且审定配置和持久适配完整时提供；开关默认 `false`，关闭保留拒绝边界，显式启用缺参则启动失败。无需 BFF 构建属性或另一个 BFF 进程，见[当前分发接口](bff-runtime-contract.md#1-t06-当前分发与显式配置门槛)。状态只代表本浏览器的密码证据，不代表 SSO 资格、成员身份或管理员权限。内部 `requireRecent` 拒绝缺失、到期或不可用的证据；各高风险命令必须在执行前重新核验近期密码证据、当前授权及资源状态。W04-B 本身不开放领域命令、管理员初始化／恢复或生命周期策略。

Nuxt工作台checking/not-recent/recent/unavailable，每次begin取新CSRF顶层同源POST，密码只SSO，返回重查、提示用户显式重提操作。客户端到期不延server权限，无密码页/token证据持久化/fixture授予/自动执行/MFA门槛。故障为不可用非recent。

## 5. 已执行证据——2026-10-12

W04-B 本地验收共 243 项后端／SDK／BFF 测试（102＋105＋36），零跳过，其中 211 项使用真实 PostgreSQL；前端为 27 项单元测试和 17 项浏览器测试。测试覆盖发起登录内的密码证据隔离、精确到期及退出／重启失效，不代表真实独立 SSO／TLS 或业务授权验收。另见 [W04-A 的阶段摘要](bff-runtime-contract.md)及[阶段实现记录](../implementation/web-security/history-through-v70.md)。此节保留标题供已引用的历史资料定位。

## 6. 真验与下一步

SSO-05仍需批准HTTPS origin/client/scopes/query/可达back-channel/部署contract；真实双browser密码重输/错误密码/旧未来mismatch/refresh/JWKS/重启到期/edge验收仍W04门槛，fixture不闭M1。

下一本地W05入站/邀请/bootstrap/recovery与当前service-access/authority接入，复用assurance gate；lifecycle/epoch/周期传播W06。不能从identity/assurance fixture授成员admin，主机确认/审计/last-admin仍必需。历史RT后置，无MFA。
