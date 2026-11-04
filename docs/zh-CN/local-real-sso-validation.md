# 本地真实SSO验证环境

2026-11-04 当前诊断：[本地安全时钟事件](local-vc-management-test.md#安全时钟事件2026-11-04)。服务及匿名 SSO 入口仍可达，但 OS 墙钟跳变与后台持续拒绝同刻发生，采样确认网关时钟守卫异常；用户那次已登录请求尚未精确归因，本次诊断未重启／恢复。下方旧 JWKS／Origin 失败不能替代当前证据。

- 更新：2026-11-01。真实本地SSO接入及工作空间传输检查；真人密码／游戏验收独立。
- [English](../local-real-sso-validation.md)。插件实现：[W09-J](w09-configured-plugin-entry-contract.md)。

## 工作空间更新——2026-11-01

[工作空间UI](workspace-ui-contract.md)已构建，本地BFF／HTTPS edge使用保留的私有配置重启。Flyway校验V1–V43并应用V44，仅扩展固定密码返回页面。当前观察BFF PID59936／8090、edge PID58780／3443；操作进程前须重查。重启使旧浏览器登录失效。本会话未修改、构建或重启SSO。

已记录Origin缺陷现已在前端／edge源码修复并本地加载：普通页面strict-origin-when-cross-origin，Minecraft确认保no-referrer并清fragment。`node tools/gateway/check-local-workspace.mjs`用真实Chromium／HTTPS3443且不拦截API，顶层reauthenticate401、普通logout303、global logout401均核正确Origin；字面null Origin仍403。动态SPA路由、缺资产404、确认页no-referrer及客户端返回普通策略均过。匿名401符合预期，不等密码认证完成。

前端166单测／167浏览器／lint-types-static及普通后端683测试通过。BFF runtime32及entry BFF104分别通过，零失败／error／跳过；V43升级保留已有BOUND密码事务。用户在历史JWKS诊断后已报告真实登录成功；下方旧失败是有日期证据，不是本轮重新证明当前仍失败。新真人密码重新输入、已认证global logout／back-channel、host确认首位管理员与Minecraft验收仍须所属操作员完成。

## 当前拓扑

2026-11-04管理测试更新：保留配置的本地BFF／HTTPS edge已重启（观察PID44108／34636，操作前重查），真实Flyway V44→V45成功、readinessUP、匿名HTTPS session200。保已初始化平台及1位本地合资格管理员，未seed业务服／网关。独立持续Paper A／B及等待凭据的P代理在`LASVCPlugin/runs/management-test/`已准备，见[管理手测指南](local-vc-management-test.md)。SSO9000未监听，用户选择由原所属方式启动，本会话不启动／修改／构建SSO。凭据安装须真人管理员首次签发，再本地终端隐藏输入。

| 组件 | 地址／状态 |
| --- | --- |
| 已有SSO，由另一会话管理 | `http://127.0.0.1:9000` |
| LASLOG浏览器HTTPS入口 | `https://127.0.0.1:3443` |
| LASLOG BFF，回环upstream | `http://127.0.0.1:8090` |
| LASLOG PostgreSQL | `127.0.0.1:54330/laslog` |
| 同一本地PostgreSQL上的独立抑制数据库 | `laslog_suppression_local` |
| 可选Nuxt开发服务器 | `http://127.0.0.1:3000`，不是OIDC浏览器入口 |

登录时始终使用HTTPS入口，在测试浏览器接受／信任其本地自签证书。不在一个flow中混用localhost／127.0.0.1、HTTP3000／HTTPS3443；SSO继续用其规范HTTP127.0.0.1:9000 origin。

`tools/gateway/local-https-edge.mjs`托管已生成前端并原样转发API／OIDC路径到回环BFF，覆盖forwarding metadata，不记录协议URL／body。后端通过显式外部本地配置信任此回环edge，不是生产代理默认。

## 专用客户端与私有输入

SSO管理员已登记独立FIRST_PARTY客户端`laslog-local-integration`：

- Callback：`https://127.0.0.1:3443/login/oauth2/code/las-sso`。
- Post-logout：`https://127.0.0.1:3443/logged-out`。
- Back-channel：`http://127.0.0.1:8090/internal/oidc/backchannel-logout`。
- Audience：`urn:las:resource:laslog`；scope：`openid profile`；Code／PKCE S256／refresh／client_secret_basic。

用户为本地环境提供了client secret，仅保存于已忽略且限制访问的`back-end/laslog-server/build/local-sso/sso-client.properties`，不复制进文档或前端。`local-keys.json`、TLS及生成的后端／host配置同目录保存，须与本地数据库一起保留。prepare不轮换已有key、不覆盖已有application配置；需要该本地目录时勿运行`gradle clean`。

`tools/gateway/prepare-local-sso.py`提供显式本地准备动作：

```powershell
# LASLOG/，Java21，已有build/父目录
python tools/gateway/prepare-local-sso.py --java-home <jdk21>
# 填好专用client文件后：
python tools/gateway/prepare-local-sso.py --check-client
python tools/gateway/prepare-local-sso.py --enable-business
```

`--check-client`对随机不存在主体调用认证service-access，要求真实SSO返回DENIED／PRINCIPAL_NOT_FOUND，仅输出client ID／status不输出凭据。`--enable-business`首次预配独立本地抑制DB／受限ledger role，核留存ledger identity，写显式BFF／onboarding／query／gateway／scheduler bounds；不创建LASLOG profile／admin／server／gateway凭据，不改变SSO。本地bounds不等生产政策／SLA默认。

## 启动与核验

opt-in BFF JAR使用固定已评审SDK构建，不重建相邻SSO：

```powershell
# LASLOG/back-end/laslog-server/，Java21
.\gradlew.bat bootJar --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
java -jar build/libs/laslog-server-0.1.0-SNAPSHOT-bff.jar --spring.config.additional-location=file:./build/local-sso/application.properties
# 另一个终端，LASLOG/：
node tools/gateway/local-https-edge.mjs back-end/laslog-server/build/local-sso/edge.json
node tools/gateway/check-local-sso.mjs
```

初次启动发现：PostgreSQL默认`"$user",public`搜索路径在初次迁移建出`laslog` schema后解析到该schema，而43条迁移历史在`public.flyway_schema_history`；BFF因此寻找错误位置。外部本地配置现明确`spring.flyway.default-schema=public`，重启校验43条通过，未baseline／drop／重放或修改业务表。

已执行：

- 真实SSO专用client的FIRST_PARTY service-access认证HTTP200。
- 2026-10-31原BFF及独立抑制startup在V43成功；上方2026-11-01工作空间更新现为V44。
- 真实Chromium看到匿名LASLOG会话，点击生成页面登录链接到达实际本地SSO登录页。
- 已核client ID／精确callback／Code／PKCE S256／state-nonce／Secure-HttpOnly-Lax-Path=/ host cookie，agent未输入人类密码。
- 无profile／admin／gateway凭据seed，platform gate未初始化。

这些不证明真人code exchange、SSO注销通知、密码step-up或物理入服。用户须在HTTPS入口用本人SSO凭据登录。

### 历史回调失败原因——2026-10-31，该次仅诊断未修复

用户新发起真人登录返回401／AUTHENTICATION_FAILED。在既有BFF进程临时采集exception-only JFR，得到`RestClientException: Signing keys unavailable` → `JwtException` → `OAuth2AuthenticationException: [invalid_id_token]`。复现后已停止采集，未重启应用、改变认证行为或编辑SSO。

实际`GET http://127.0.0.1:9000/oauth2/jwks`返回200，响应头为`Content-Type: application/json;charset=ISO-8859-1`，412字节ASCII JSON正文可解析为一把public JWK。LASLOG `BoundedJwksClient.exchange`第35–37行明确拒绝非UTF-8声明，因此在验签前拒绝公钥。这是已证明的阻塞点，不是前端错误、密码错误或缺LASLOG成员关系。

隔离诊断使用当前实际LASLOG client，重放**完全相同公钥字节**，只改变Content-Type：

| 公钥响应头 | 实际LASLOG client |
| --- | --- |
| 原始`application/json;charset=ISO-8859-1` | 拒绝：Signing keys unavailable |
| `application/json;charset=UTF-8` | 接受 |
| `application/json` | 接受 |

后端目录下使用已有私有诊断文件复现：

```powershell
.\gradlew.bat diagnoseLocalJwks -I build/local-sso/diagnostic.init.gradle --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

probe全部对照通过，仅输出公共响应metadata。临时诊断保留于已忽略／受限`build/local-sso/`，JFR可能有异常metadata，不是公开制品。真实SSO响应头和LASLOG运行行为未改。SSO负责确认／修正其JSON编码及响应头；LASLOG负责另行评审的兼容性／错误分类调整。目前未实施修复，后续协议阶段仍须真人登录验收。采集中另见一次`authorization_request_not_found`；已消费callback重复访问与上述新登录失败原因分开。

## 业务初始化与Minecraft后续

### Windows主机确认前置——2026-11-02

用户有效的BOUND领取通过主机授权、配置、数据库访问和精确subject输入，但在`WindowsHostSecurity.append()`失败，主机确认未完成。本机只读核对：`HKLM:\SYSTEM\CurrentControlSet\Services\EventLog\LASLOG-Recovery`及同名source均不存在；`wevtutil gl LASLOG-Recovery`和`EventLogConfiguration`均报找不到通道。原因是尚未预配OS审计，不是领取过期或数据库连接失败。须操作员在提升权限的Windows PowerShell5.1中建立专用source／log、保留／归档策略及受限SYSTEM／Administrators ACL，再在原领取期限内重试。本会话未创建日志、提升自身权限或完成Windows写入读回／管理员激活正向验收。

### 历史近期密码Origin错误——2026-10-31当时仅诊断；本次修复见上

用户报告登录成功后，顶层近期密码表单返回403／ORIGIN_INVALID。实际Chromium对现有HTTPS入口复现：document `no-referrer`策略下，同源POST `/api/auth/reauthenticate`发送`Origin: null`，同时`Sec-Fetch-Site: same-origin`。本地edge响应头和生成前端meta均提供该策略；`BrowserBoundaryFilter`按精确public origin正确拒绝不匹配Origin。

同一live页面仅在隔离浏览器将meta referrer policy改为`strict-origin-when-cross-origin`，相同表单即发送`Origin: https://127.0.0.1:3443`并通过Origin gate；匿名诊断随后返回401／AUTHENTICATION_REQUIRED，符合预期。未带认证身份／密码，不写SSO，不绕过运行政策。probe为`build/local-sso/diagnose-origin.mjs`，用已准备Node／Playwright执行。初次route interception对照影响navigation metadata，已弃用；最终正常加载原页面，仅改meta策略。

这是LASLOG document策略与form传输集成缺陷，不是SSO密码错误，也不证明用户混用hostname。其他顶层POST如logout也可能受影响。后续修复须协调页面／edge策略与浏览器POST行为，同时保留精确Origin／CSRF校验及secret确认链接保护，不能全局接受`Origin: null`。本轮未改应用／前端／edge文件或运行服务。

真实登录后按[主机确认bootstrap](w05-host-recovery-contract.md)建立首位管理员，SSO admin身份不授LASLOG权。Windows要求已授权elevated操作员及预配受保护retain／archive `LASLOG-Recovery` Event Log；当前agent token未提升且该log不存在，不以直接SQL授admin或认证fixture代替。

已准备`build/local-sso/host-tool.properties`，与BFF key及真实service-access client匹配。host tool须在可识别交互控制台使用该外部配置；浏览器近期密码重新认证、claim绑定、host确认、浏览器明确激活仍必需。原生OS审计预配是运维动作，不由app启动自动执行。

bootstrap后管理员才能创建／登记游戏服、签发限定scope的gateway凭据、配置插件mapping及启动固定P／Limbo代理。当前不宣称Minecraft代理已运行，不伪造gateway凭据或游戏权限；玩家先使用已验证1.18.2组合，更多provider兼容另验。
