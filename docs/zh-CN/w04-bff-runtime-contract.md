# W04-A 显式启用 BFF Runtime——本地已验切片

- 日期：2026-10-11
- 状态：runtime打包/自有chain/CSRF/退出/有限作业调度本地已验，W04未整体完成
- 依据：[W02](w02-security-state-contract.md)、[W03](w03-frontend-foundation-contract.md)、[D1](d1-identity-onboarding-contract.md)、固定SDK `.20261007.1`

最新B2026-10-12：[login密码证据](w04-password-evidence-contract.md) V9/五分钟/strict900秒/end/frontend，102＋105＋36＝243零跳过211PG、前端27单元＋17browser。下文A历史，actualclient/TLS/SSO/资格入站待完。

## 1. 双重显式门槛

普通后端仍只探针，无SDK/适配/BFF类。`-PlasSsoBffRuntime=true`编译src/ssoAdapters与src/ssoRuntime、打包hash核验固定starter，产物`laslog-server-0.1.0-SNAPSHOT-bff.jar`，独立Gradle生成`gradle-bff.lockfile`，普通用gradle.lockfile。runtime不接受兄弟源码/composite。

BFF产物仍默认`laslog.bff.enabled=false`，应用排除SDK自动配置，仅在enabled自有组合中deferred import公开配置。关闭时无SDK controller/worker、单foundation拒绝chain；基础产物误开启或runtime缺审定配置/具体持久适配均启动失败，build开关不开放认证。

enabled只开放精确协议/本会话/CSRF/探针，业务/网关即使认证仍拒绝，无资料/成员/角色/近期密码/资格授予；service-access/入站/epoch执行仍后续，不由IDToken推导。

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

## 3. 路由与 CSRF

| 路由 | 行为 |
| --- | --- |
| GET /api/auth/login | SDK重定向中间授权，return只`/`/`/workspace` |
| GET /oauth2/authorization/las-sso | SDK期限session/state/nonce/PKCE事务 |
| GET /login/oauth2/code/las-sso | 自有transport/Spring验签/W02保管/SDK登记/安全关联返回 |
| GET /api/auth/session | 无envelope本身份no-store，不表资格 |
| GET /api/auth/csrf | LASLOG `{headerName:"X-CSRF-TOKEN",parameterName:"_csrf",token:masked}`，no-store |
| POST /api/auth/logout | Origin/CSRF、本地保管与browser结束，303 /signed-out |
| POST /api/auth/logout/global | Origin/CSRF/current auth，SDK OP redirect/本地结束/新匿名state session |
| GET /logged-out?state=... | **BFF协议回调**，43字符state/同session/精确到期/串行一次消费，303 /signed-out |
| POST /internal/oidc/backchannel-logout | 精确窄CSRF/Origin例外，签名form/持久sid/replay，204 |
| SPA /signed-out | 重查session，不因URL宣称OP/browser退出成功 |

核对固定SDK后修正旧W03“logged-out为SPA”：edge须送Spring先于SPA。开发专用server middleware保留该精确root path/query，避免挂载Nitro空suffix额外`/`，静态产物不带生产proxy。

HttpSessionCsrfTokenRepository＋Spring masked handler，登录前proof不能用于登录后、另一session不能复用。浏览器不安全方法要求单一精确Origin，缺失/错误/重复/cross-site在副作用前拒绝；CSRF GET拒绝foreign/cross-site证据，不放宽CORS。前端每次退出新取proof，same-origin顶层POST form支持global OP跳转，不走fetch/CORS；global先确认，取proof失败不发送/不称成功，不自动重放。

错误采用安全LASLOG JSON：SESSION_EXPIRED401、AUTHENTICATION_STATE_UNAVAILABLE503、AUTHENTICATION_FAILED401、CSRF_INVALID/ORIGIN_INVALID403。成功auth/protocol不强套envelope，requestID/no-store/no-referrer，无原始OP error/Token/password展示；依赖失败独立于非法身份，其余默认拒绝。

## 4. 作业与验收范围

完整enabled后SecurityWorkScheduler单fixed-delay线程有限batch调用W02 worker，无重叠/命令重放/重试storm，DB lease/backoff/budget/秘密擦除仍W02。tick失败只固定warning、下interval继续持久作业，无session/refresh历史删除、死信admin工具、新schema或历史RT补偿。

Java21/Docker：**普通89＋SDK105＋W04-A20＝214项，零失败/错误/跳过，182真实PG**；新增14PG/HTTP/MockMvc/Tomcat＋6policy/保管。元数据/POM、BFF opt-in build/关闭foundation通过，JAR仅-bff含SDK/BFF，无test fixture。外部仅名template `config/bff.yml.example`。

新增验证实际Code/PKCE/nonce/RS256/JWKS/callback/PG、错误nonce/重放、返回限制、browser快照隔离、会话CSRF轮换/Origin、普通global/并发state、已知worker ACK、签名sid退出、code超时无重试、关闭/缺参/基础产物拒绝、finite无重叠tick。实际随机Tomcat验ID轮换/listener/Secure/HttpOnly/Lax响应Cookie，但Java HTTP fixture手带Cookie走loopback，**不是浏览器TLS验收**。

前端lint/type/static build、**24单元＋13浏览器/HTTP**零失败/跳过；actual proxy含logged-out、静态signed-out，proof/form/失败不发/global确认已验。fixture身份不表真实SSO/后端授权。

```powershell
.\gradlew.bat build verifySsoSessionAdapters verifySsoBffRuntime --offline --no-daemon --console=plain -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
.\gradlew.bat verifySsoSessionAdapters verifySsoBffRuntime --offline --no-daemon --console=plain -PlasSsoPomOnly=true -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
.\gradlew.bat build verifySsoBffRuntime --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=file:///absolute/path/to/sdk/maven
```

## 5. 下一切片与真实验收

W04-B现按[契约](w04-password-evidence-contract.md)本地已验forced password/发起issuer-sub-sid-login事务/900秒一次证据/无普通login-refresh快捷/重启end-mismatch拒绝/显式重提，真实SSO/TLS另验，W05入站/主机恢复复用internal gate。

SSO-05仍需独立登记/public HTTPS/可达receiver/部署contract/profile/query及真实双browser/reauth/refresh/logout/JWKS/重启/到期；未修改/启动/登录真实SSO或撤真实Token。历史/运维/资格/入站按所属批次，W04-A本地证据不是M1或上线批准。
