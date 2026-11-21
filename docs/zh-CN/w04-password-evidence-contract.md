# W04-B 发起会话近期密码证据——本地验收

T07（2026-11-05）取代本消费者旧独立clock guard／重启假设：统一authority、保阈值、readiness故障、原proof期限／最终commit屏障、仅受控重启恢复；保已知安全work／高水位。见[共享时间契约](session-e-time-authority-contract.md)／[ADR0039](adr/0039-share-time-faults-and-recover-only-by-restart.md)。不含T08自动恢复／权限或session时长变更。


- 日期：2026-10-12
- 状态：本地持久化/公开SDK/协议/前端切片已验，实际独立SSO/TLS待验
- 依据：[W04-A](w04-bff-runtime-contract.md)、[D1](d1-identity-onboarding-contract.md)、ADR-0023/24、固定SDK `.20261007.1`

## 1. 单浏览器登录、单当前事务

POST `/api/auth/reauthenticate`要求当前BFF身份、精确Origin和新鲜masked CSRF，只接受固定local returnTo `/`/`/workspace`/`/servers`（后者由[W07-A](w07-server-management-contract.md)/V21追加），不收密码/subject/账号选择/命令body、不自动续命令。创建绑定稳定loginId/process generation的五分钟事务，替换本登录旧事务/证据，303中间授权。

SDK公开configurer授权customizer加入本地事务ID与**prompt=login/max_age=0**。SDK/Spring仍拥有新state/nonce/PKCE、期限/一次处理，不复制或访问package-private filter/attribute。DB只存state digest，服务端捕获原HttpSession/Authentication。另一HttpSession复制slot、旧/替代/过期/飞行callback、已结束login、认证状态下非预期普通callback在交换前拒绝。

一个HttpSession一个当前请求，ID轮换保留稳定login，重启结束旧generation登录/未完OAuth/证据。初期单实例，不代表分布式或跨重启保登录。

## 2. 验证后消费证据

既有有界Code/公开Spring provider验RS256/signature/iss/aud/time/nonce/PKCE；公开OAuth2LoginAuthenticationFilter转换器取得**已验证**user，精确比较发起issuer/sub/sid。原始签名claim须integer非负auth_time、string sub/sid、acr urn:las:loa:1、string数组amr含pwd，拒缺失/字符串/小数/未来/旧/factor。factor本身非近期证据，必须关联forced-password事务及精确时间。

auth_time不得早于事务发起秒（NumericDate秒精度）、不得未来，仅**auth_time <= now < auth_time+900秒**，事务同时未到精确五分钟。marker/sid/login锁后、持久工作后复查，无JWT skew/iat/响应延迟/idle/refresh延期。UTC/monotonic取更晚者判到期，wall后退或>1s偏离锁存证据拒绝直到重启；未来时间按wall零容差。

Spring成功ID/CSRF轮换及SDK reindex后，原子CONSUMED并保存auth_time/精确期限，并发/重放不能两次成功。converter保留原Authentication，公开client repository包装保留原加密client，新重认证Token走W04-A结果保管/已知撤销，不替换或给browser。证据成功不等OP ACK，但收到凭据仍持久重试。

wrong nonce/非法证据无新窗口，发起login仍可用时保留其原身份Token；已驗不同subject/sid结束发起login/旧证据，不切账户。HTTP间logout/sid信号不得复活证据/login，新已收凭据排队。DB/time不授予；结束删除回滚留下行也受拒绝latch保护。

## 3. V9 与锁边界

新Flyway V9 `laslog.local_password_reauthentication`每login一个slot：loginId/generation、random transactionId、PREPARED/BOUND/CONSUMED/FAILED、allowlist return、created/expires精确300秒/state digest、仅CONSUMED有authTime/evidenceExpiry精确900秒。

无password/raw state/nonce/PKCE/IDToken/client secret/command/业务权限，expected identity取权威login。MyBatis随`SessionTokenCustody.withActiveLogin` **marker→sid guard→login→password slot**，login锁串行、重启到期退出共用屏障，远端HTTP无DB锁。HttpSession短monitor，token交换无session锁。refresh不写证据。

finish与结束/已知jobs/client删除同事务删除slot，普通global退出/destruction/idle绝对到期/sid/启动generation删除pending与accepted可用性；到期使用时生效，不靠cleanup。最多每login一slot，session-history保留后续。V1–V8不改，真实V8升级为空表，不给旧login捏造证据。

## 4. 接口/前端/未来command

| 路由 | 行为 |
| --- | --- |
| POST auth/reauthenticate | auth/Origin/CSRF/safe return、prepare→303 |
| GET auth/recent-password | 当前auth login、no-store无envelope `{recent,authTime,expiresAt}`，false为null |
| 原授权/callback | 同固定登记、新SDK协议事务、本地forced-password关联 |

默认完整应用已包含这些 BFF 端点的实现，但仍只在显式 `laslog.bff.enabled=true` 且完整审定配置／持久适配可用时提供；开关默认 false，关闭保留拒绝边界，显式启用缺参则启动失败。无需 BFF 构建属性或另一个 BFF 进程，见[当前分发接口](w04-bff-runtime-contract.md#1-t06-当前分发与显式配置门槛)。状态只是本browser assurance，非资格/成员/admin。internal requireRecent拒缺失/到期/不可用；高风险命令仍须在执行前重查权限/资源。此历史切片本身不开放领域command/bootstrap/recovery/lifecycle政策。

Nuxt工作台checking/not-recent/recent/unavailable，每次begin取新CSRF顶层同源POST，密码只SSO，返回重查、提示用户显式重提操作。客户端到期不延server权限，无密码页/token证据持久化/fixture授予/自动执行/MFA门槛。故障为不可用非recent。

## 5. 已执行证据——2026-10-12

本节保留 2026-10-12 当期执行及旧打包证据；“普通／仅 -bff／独立 plain build”不是 T06 当前接口。现在标准 `build`／`check` 包含 SDK、BFF、host 与分发验证，默认 `bootJar` 已含同进程 BFF；当前复现沿[W04/T06 命令](w04-bff-runtime-contract.md#4-作业与验收范围)，前端沿现有 README。未因本次文档更新重跑这些检查。

**普通102＋SDK105＋BFF36＝243项，零失败/错误/跳过，211真实PG**。W04-B新增13PG保管＋16协议/PG/Tomcat，历史W04-A214。元数据/POM/opt-in build均通过、SDK hash不变；JAR验V9/owned persistence在普通、协议重认证/starter仅-bff，无fixture。

保管测试two-browser/stable isolation、精确900秒/五分钟锁等、digest无secret、ID轮换旧digest、替代/失败、并发消费、missing/future/old/mismatch、end/sid/startup删除、constraint rollback/time latch、end失败latch修复、refresh/idle不延、V8→V9。runtime实际local RS256/JWKS/HTTP与公开SDK/Spring：普通login负例/forced prompt/maxAge/PKCE、原client/login保留、另一browser、missing/string/future/factor、sub/sid/nonce、替代重放并发过期、logout/back-channel竞争、Origin/CSRF/return、实际Tomcat ID/Cookie轮换。Java fixture手带Secure Cookie走loopback，非browserHTTPS/真实SSO password页。

前端lint/type/static build、**27单元＋17浏览器/HTTP**零失败跳过，strict DTO/newCSRF POST/failure不发/显式重提无auto-command，小屏大文本/减动态/键盘密码panel已验；fixture非认证授权。沿A命令/外部repo/front README，BFF元数据及POM-only bootJar/runtime实际通过，同固定Security BOM修compile锁，无版本/lock升级。SDK/runtime独立plain build，无SSO构建启动管理/带凭据站点调用。

## 6. 真验与下一步

SSO-05仍需批准HTTPS origin/client/scopes/query/可达back-channel/部署contract；真实双browser密码重输/错误密码/旧未来mismatch/refresh/JWKS/重启到期/edge验收仍W04门槛，fixture不闭M1。

下一本地W05入站/邀请/bootstrap/recovery与当前service-access/authority接入，复用assurance gate；lifecycle/epoch/周期传播W06。不能从identity/assurance fixture授成员admin，主机确认/审计/last-admin仍必需。历史RT后置，无MFA。
