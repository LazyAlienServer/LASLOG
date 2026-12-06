# W04-A BFF Runtime——本地已验切片与当前分发接口

<a name="v1-host-utc"></a>

**V1 时间边界。** 单实例 LASLOG 信任经 NTP 同步并由进程外监控的宿主机 UTC，见[运行手册](../../../docs/zh-CN/operations/runbook.md#排查就绪状态和时钟故障)。不设应用内时钟采样或全局时钟锁存；就绪不报告时钟健康，原数据库、存储及其他实际故障路径不变。[T07 共享时钟实现记录](../implementation/platform/v62-time-authority.md)为历史，不适用其时钟锁存和重启解锁规则。

绝对截止仍使用未修正的 UTC，并按原边界（如 `now < expiresAt`）检查；有多项期限时取最早项，受保护事务在最终提交前回调复查，不保证 JDBC 提交本身与时钟原子。HTTP 超时及现有进程内耗时预算仍用单调时间；状态先后依赖所属版本、发起顺序或不可逆状态转移，不依赖 UTC 时间戳。

错误 UTC 后退时，仍存储且没有因其他条件失效的纯时间记录可能重新满足截止；错误 UTC 前跳可提前结束定时限制或触发不可逆清理。已撤销的登录、已消费的一次性操作及已提交终态不能因此复活；[真实进程重启](../adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)仍废弃上一启动代次的本地登录和证据，保留已接受的安全作业，不重算原截止。SSO、固定 SDK 的校验、会话及期限策略不变。

已授权的主动结束、撤回及回执仍写入实际 UTC；回拨可使结束时间早于创建时间。因果先后以实体状态、归属和顺序凭证为准。不会改写审计时间，也不会放宽到期、授予或物理执行证据要求。


- 日期：2026-10-11
- 状态：runtime打包/自有chain/CSRF/退出/有限作业调度本地已验，W04未整体完成
- 依据：[W02](security-state-contract.md)、[W03](frontend-foundation-contract.md)、[D1](identity-onboarding-contract.md)、固定SDK `.20261007.1`

最新B2026-10-12：[login密码证据](password-evidence-contract.md) V9/五分钟/strict900秒/end/frontend，102＋105＋36＝243零跳过211PG、前端27单元＋17browser。下文A历史，actualclient/TLS/SSO/资格入站待完。

## 1. T06 当前分发与显式配置门槛

T06 清洁切换后，默认 `bootJar`／`bootRun` 组合现有 core、`src/ssoAdapters`、`src/ssoRuntime` 与固定外部 SSO SDK；BFF、业务 API 和安全作业属于同一 LASLOG 进程，不是另一个 BFF 服务。可执行应用为 `laslog-server-0.1.0-SNAPSHOT.jar`；普通 `jar` 为不可替代网站应用的 `laslog-server-0.1.0-SNAPSHOT-core.jar`。独立非 Web 主机工具仍为 `laslog-server-0.1.0-SNAPSHOT-host-tool.jar`，不含 SSO starter、OAuth2 库或 BFF runtime。

不再支持 `lasSsoBffRuntime` 构建属性、`-bff` classifier、`gradle-bff.lockfile` 或兄弟 SSO source-build／composite 模式；统一使用 `gradle.lockfile`。当前固定 SDK 为 `0.1.0-rc.2`，SHA-256 `8d9cdc324035abf566cb5695dac8ac80ea39452447d9fc2fa9aa12be6d0301d0`，既有依赖版本对齐不变；外部已评审仓库通过 `lasSsoArtifactRepository` 提供，`lasSsoPomOnly=true` 仅选择元数据解析方式，不选择另一运行包。下文 W04-A 的开发版 SDK 记录为历史证据。

`bootJar`／`bootRun` 均依赖 `verifySsoStarterDependency`，该任务核验公开 API 编译、固定制品字节，以及实际应用分发与独立 core 两个依赖图上经评审的 Boot／Security／Framework／Tomcat／Jackson／Log4j 版本对齐。使用已评审的外部 `sdk/maven` 制品，不使用重建的兄弟项目或变动中的 HEAD。

打包完整不等于已配置的完整网站。`laslog.bff.enabled=false` 及 onboarding／SSO query 等功能的显式 opt-in 配置保持不变：应用排除 SDK 自动配置，仅在 enabled 的自有组合中 deferred import 公开配置；关闭时不创建 SDK controller／worker，保留 foundation 拒绝边界。缺必需数据库配置，或显式启用功能却缺完整审定配置／具体持久适配时启动失败（fail closed），不回退样例秘密、假身份或放行业务。

T06 只调整构建／运行分发接口，不改变认证、会话、密码证据、重启失效或业务授权规则。下文 W04-A 当期 enabled 只开放精确协议／本会话／CSRF／探针，不从 ID Token 推导资料、成员、角色或资格；后续领域切片见各自契约。旧的双重“构建开关＋配置开关”模式仅作为历史证据保留。

主机工具入口是 `PlatformHostApplication`，使用 `WebApplicationType.NONE`，不执行应用组件扫描，也不启动安全 worker。它要求数据库已完成迁移；构建制品或启动网站应用都不会执行主机操作。

### T06 实际验收——2026-11-05

已执行验证与局限见[阶段实现记录](../implementation/web-security/history-through-v70.md)。此节保留标题供已引用的历史资料定位。


## 2. 配置与传输

外部提供全部`laslog.bff`：

| 输入 | 含义 |
| --- | --- |
| public-origin | 精确HTTPS origin，无尾斜杠/path/query/凭据，不从request推导 |
| issuer | 精确审定issuer，无测试站默认 |
| client-id/client-secret | 独立机密client，秘密不入源码/文档 |
| authorization-uri/token-uri/jwk-set-uri/end-session-uri/revocation-uri | 与issuer同origin的经登记/Discovery核验端点，不跟随任意redirect |
| scopes | 显式openid，仅已批准才profile |
| http-timeout | 100ms–30s，code/JWKS完整响应期限 |
| refresh-before-expiry | 显式0–5m |
| logout-state-ttl | 显式1s–5m |
| worker-interval/worker-batch | 1s–5m fixed-delay、每tick1–100，单线程无重叠 |
| allow-loopback-http | 默认false，仅OP fixture/开发回环HTTP，不允许公开HTTP browser origin |

W02 keys及enabled session/refresh/back-channel/revocation政策仍须外部提供，test key/期限/重试/保留不作默认。Cookie必须`__Host-laslog_session`、Secure/HttpOnly/Lax/Path=/、无Domain/root context，普通local的`laslog_local`/不Secure会拒BFF，需显式替换为安全设置。forward header默认none；callback/logout从配置固定，不依赖Host/X-Forwarded。TLS edge/直连边界/实际origin待部署验收。

Code公开SPI/Basic/PKCE/有限body/无redirect重试/128KiB/strictJSON；识别出的已收凭据在ID/语义校验前加密同进程保管，missing ID/wrong nonce/结束browser/登记失败均提交W02已知撤销，SDK成功登记后返回导航前标accepted。sink失败加密保留、有界tick重试，持久接收前崩溃仍远端不确定，不声称OP清理。初始AT扣延迟、refresh请求前锚点，Spring/Nimbus验RS256/time/iss/aud/nonce，无UserInfo/业务授予；JWKS有限128KiB无redirect，logout type/issuer/raw fields再SDK sid/replay。

<a name="3-routes-and-csrf"></a>

## 3. 路由与 CSRF

| 路由 | 行为 |
| --- | --- |
| GET /api/auth/login | SDK重定向中间授权，`returnTo` 校验为安全的站内非协议 UI 路径（不再硬编码页面白名单）；可选 `persist=true|false` 控制本次登录是否签发带剩余 `Max-Age` 的持久 `__Host-laslog_session` Cookie（默认 `false`，非法/重复值 400）；未传 `returnTo` 回退可配置的 `laslog.bff.default-return-uri`（默认 `/workspace`） |
| GET /oauth2/authorization/las-sso | SDK期限session/state/nonce/PKCE事务 |
| GET /login/oauth2/code/las-sso | 自有transport/Spring验签/W02保管/SDK登记/安全关联返回 |
| GET /api/auth/session | 无envelope本身份no-store，不表资格 |
| GET /api/auth/csrf | LASLOG `{headerName:"X-CSRF-TOKEN",parameterName:"_csrf",token:masked}`，no-store |
| POST /api/auth/logout | Origin/CSRF、本地保管与browser结束，303 跳转至 `laslog.bff.logout-success-uri`（默认 `/signed-out`） |
| POST /api/auth/logout/global | Origin/CSRF/current auth，SDK OP redirect/本地结束/新匿名state session |
| GET /logged-out?state=... | **BFF协议回调**，43字符state/同session/精确到期/串行一次消费，303 跳转至 `laslog.bff.logout-success-uri`（默认 `/signed-out`） |
| POST /internal/oidc/backchannel-logout | 精确窄CSRF/Origin例外，签名form/持久sid/replay，204 |
| SPA /signed-out | 重查session，不因URL宣称OP/browser退出成功 |

核对固定SDK后修正旧W03“logged-out为SPA”：edge须送Spring先于SPA。开发专用server middleware保留该精确root path/query，避免挂载Nitro空suffix额外`/`，静态产物不带生产proxy。

HttpSessionCsrfTokenRepository＋Spring masked handler，登录前proof不能用于登录后、另一session不能复用。浏览器不安全方法要求单一精确Origin，缺失/错误/重复/cross-site在副作用前拒绝；CSRF GET拒绝foreign/cross-site证据，不放宽CORS。前端每次退出新取proof，same-origin顶层POST form支持global OP跳转，不走fetch/CORS；global先确认，取proof失败不发送/不称成功，不自动重放。

错误采用安全LASLOG JSON：SESSION_EXPIRED401、AUTHENTICATION_STATE_UNAVAILABLE503、AUTHENTICATION_FAILED401、CSRF_INVALID/ORIGIN_INVALID403。成功auth/protocol不强套envelope，requestID/no-store/no-referrer，无原始OP error/Token/password展示；依赖失败（含JWKS不可用）独立于非法身份，其余默认拒绝。发起路径 `/oauth2/authorization/las-sso` 同样返回 `no-store`；可选配置 `laslog.bff.auth-failure-uri`（仅允许站内非协议路径）时，普通登录发起/回调的顶层浏览器导航失败以 `303` 跳转至 `<auth-failure-uri>?authError=failed|denied|unavailable&requestId=<id>`（不带原 `code`/`state`、`no-store`/`no-referrer`），非浏览器/JSON 请求、密码重认证失败或未配置该项时仍返回安全 JSON；后端日志仅记请求 ID、阶段与封闭失败类别。

T21 same-complete-facts protected-query修复不改上述公开route／shape；仍fresh capture仅在完整locked state／epoch／effects eligibility及min(original,current)期限内可承受queryId-only提交替换；不同事实或proof未知仍safe SSO_STATE_UNAVAILABLE503，不伪logout／anonymous成功，不加authretry，见[SSO所属契约](sso-security-fence-contract.md)。


## 4. 作业与验收范围

完整enabled后SecurityWorkScheduler单fixed-delay线程有限batch调用W02 worker，无重叠/命令重放/重试storm，DB lease/backoff/budget/秘密擦除仍W02。tick失败只固定warning、下interval继续持久作业，无session/refresh历史删除、死信admin工具、新schema或历史RT补偿。

**2026-10-11 历史证据，非 T06 新执行结果：**Java21/Docker：**普通89＋SDK105＋W04-A20＝214项，零失败/错误/跳过，182真实PG**；新增14PG/HTTP/MockMvc/Tomcat＋6policy/保管。当时元数据/POM、BFF opt-in build/关闭foundation通过，JAR仅旧 `-bff` 包含SDK/BFF，无test fixture。该打包模式已由§1取代；外部仅名template `config/bff.yml.example` 仍适用。

新增验证实际Code/PKCE/nonce/RS256/JWKS/callback/PG、错误nonce/重放、返回限制、browser快照隔离、会话CSRF轮换/Origin、普通global/并发state、已知worker ACK、签名sid退出、code超时无重试、关闭/缺参/基础产物拒绝、finite无重叠tick。实际随机Tomcat验ID轮换/listener/Secure/HttpOnly/Lax响应Cookie，但Java HTTP fixture手带Cookie走loopback，**不是浏览器TLS验收**。

前端lint/type/static build、**24单元＋13浏览器/HTTP**零失败/跳过；actual proxy含logged-out、静态signed-out，proof/form/失败不发/global确认已验。fixture身份不表真实SSO/后端授权。

以下为 T06 当前复现接口，不宣称已在本次文档更新中执行。标准 `build`／`check` 已包含 `verifySsoSessionAdapters`、`verifySsoBffRuntime`、`verifyHostTool`、`verifyApplicationDistribution`，这些任务也可单独运行以聚焦验证，并非标准构建之外的额外选项。分发检查针对实际应用与主机工具 JAR 的入口，核验应用包含 SDK／OAuth2／BFF、主机工具与其隔离，且不打入测试夹具或探针。具备 Java 21、Docker 及已评审外部 SDK 仓库后，在 `back-end/laslog-server/` 执行：

```powershell
.\gradlew.bat build --offline --no-daemon --console=plain -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
.\gradlew.bat check --offline --no-daemon --console=plain -PlasSsoPomOnly=true -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
.\gradlew.bat bootJar hostToolJar --offline --no-daemon --console=plain -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
```

运行应用使用 `java -jar build/libs/laslog-server-0.1.0-SNAPSHOT.jar --spring.config.additional-location=file:/absolute/path/to/reviewed-application.properties`；`bootRun` 使用相同外部配置与默认完整应用 classpath。启动 host 工具时只运行独立 `-host-tool.jar` 并提供受保护 host 配置；不启动网站、会话保管或 Flyway，也不改变已有 BFF 浏览器会话。

## 5. 下一切片与真实验收

W04-B现按[契约](password-evidence-contract.md)本地已验forced password/发起issuer-sub-sid-login事务/900秒一次证据/无普通login-refresh快捷/重启end-mismatch拒绝/显式重提，真实SSO/TLS另验，W05入站/主机恢复复用internal gate。

SSO-05 仍需独立登记、公开 HTTPS、可达的接收端，以及已部署契约、资料和查询资格。真实双浏览器、重认证、刷新、退出、JWKS、重启及到期验收见运行手册的[隔离浏览器和 SSO 设置](../../../docs/zh-CN/operations/runbook.md#隔离浏览器和-sso-设置)。本切片未修改、启动或登录真实 SSO，也未用它撤销 Token。历史／运维／资格／入站按所属批次处理，W04-A 本地证据不是 M1 完成或上线批准。
