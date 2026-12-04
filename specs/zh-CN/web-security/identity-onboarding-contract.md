# D1 身份、会话与入站接入——工作契约

- 日期：2026-10-02
- 状态：实现契约草案；本文不启用实际登录/入站
- 依据：[架构](../engineering/v1-technical-implementation.md)、[公共 API](../api/common-api-contract.md)、[入站](../platform/platform-onboarding.md)、[身份](../minecraft-gateway/identity-and-minecraft-access.md)

## 1. 三道独立检查

1. OIDC 依赖方验证 issuer／subject／audience／签名／时间／state／nonce／PKCE；用户名是可变的显示输入，不用于标识主体。
2. SSO 权威账号准入 ALLOWED/DENIED，ID Token 或 AT 不替代一分钟观测。
3. LASLOG 邀请建立资料/成员或访客，再按资源策略判操作。

回调可建立尚无平台资料者的受限会话/安全元数据，不自动建访客/成员、授角色、兑换邀请或绑定 Minecraft。通用 SSO 指南的自动本地用户不采用为自动入站。未入站者只能走登录、自己的入站状态、退出和有效邀请兑换，不获普通业务权。

## 2. 当前代码事实

LAS SSO 由独立所有者维护；LASLOG 使用后端指南指定的固定 SDK。验收真实接入时独立核对已部署 SSO、客户端注册与服务准入。

- starter 路径为 `/api/auth/login`、`/api/auth/session`、`/api/auth/logout`、`/api/auth/logout/global`，回调 `/login/oauth2/code/{registrationId}`，back-channel `/internal/oidc/backchannel-logout`。
- 固定开发输入 `0.1.0-dev.20261007.1` 已提供公开 `LasSsoSecurityConfigurer.configure`、可信授权参数定制及会话生命周期接点；授权客户端、back-channel 会话、退出 replay、撤销任务、错误处理接口已通过 LASLOG 隔离编译探针。运行时组合和 LASLOG 适配仍待做，不复制隐藏 Filter。
- 公开 `LasSsoClientErrorHandler` 支持应用错误接入；默认 problem+json 与 LASLOG 普通 JSON 不同，接线前明确策略，不改写已提交响应。接口本身不提供跨存储事务，也不自动关闭本地退出到持久撤销提交的崩溃窗口。
- SSO 当前 `acr=urn:las:loa:1`、`amr=[pwd]`，按 ADR-0023 符合 V1 单因素选择；这些 claim 本身不证明最近输入了密码。SSO 侧真实 PostgreSQL 集成测试已验证 `prompt=login`/`max_age`、绑定请求/会话的密码页面，以及授权时固定的签名 `auth_time` 和刷新不推进时间。LASLOG 证据消费及端到端验证仍待完成。
- 服务准入接口 `GET /internal/v1/principals/{subject}/service-access` 使用独立第一方 client-secret Basic，精确七字段为 issuer/subject/decision/reason/stateEpoch/stateVersion/changedAt，返回 no-store；不是用户 AT 或公共包装。全局 epoch 缺失返回 503；未知主体也有 epoch、DENIED/PRINCIPAL_NOT_FOUND/版本 0/时间 null。
- 账号/凭据/删除变化提升版本；用户已确认独立生命周期状态事件之后补充。初始 LASLOG 接入先使用第一方机密查询和单调版本；这不证明已有可靠状态流或 security epoch 通知。退出 outbox 只是会话撤销机制，不是完整状态事件流。

## 3. BFF 安全路径（建议）

[W04-A](bff-runtime-contract.md) BFF/Nuxt CSRF/Origin/error/return/logout/失败已收code保管，214/182PG零跳过。logged-out BFF state/signed-out SPA，普通仍探针，client/HTTPS/SSO/W04-B密码/资格/入站待完，无角色授予。

| 路径类别 | 门槛 | 处理 |
| --- | --- | --- |
| 活性／就绪 | 最小公共探针 | 不暴露业务状态；就绪检查包含数据库 |
| OIDC 登录/回调/已退出 | 协议处理 | 精确登记、跳转、state/nonce/PKCE、受控返回地址 |
| `/api/auth/session` | 匿名可安全读取自身快照 | no-store、无 OAuth Token；已认证不等于已入站 |
| `/api/auth/logout*` | 适用时要求当前浏览器会话 | POST／CSRF；普通退出只结束当前 BFF 浏览器会话，全局退出遵循已验证的 SSO 退出语义 |
| `/internal/oidc/backchannel-logout` | 经验证的签名 Logout Token | 窄 CSRF 例外；校验签名、issuer、audience、typ、events、时间、重放及身份，不是匿名可信授予 |
| 邀请/自己的 entry-state | 受限已认证身份 | 新鲜 SSO，明确兑换，不获其他业务权 |
| 业务 | 准入/入站/资源权限 | 写操作 CSRF、资源授权；既有二次认证动作要求近期 SSO 密码，不要求 V1 MFA |
| 网关 | 服务认证 | D3 范围，不能由人类 Cookie 授权 |

使用独立 V1 客户端，不复用 8088 样例。公开源、代理后的回调和退出地址须精确配置，保留路径且 hostname 一致；只允许白名单中的本地返回路径，不以浏览器指纹或请求携带的 subject 作为安全身份。

## 4. 本地会话所有权与重启——初期行为已确定

按 [ADR-0024](../adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)，初期单实例 LASLOG 不跨业务进程重启保留浏览器登录。旧本地登录/Token 会话关联、未完成 OAuth/重认证事务和近期密码证据全部不可用；浏览器重新顶层 SSO 登录，SSO 主会话有效可免普通密码，但不自动转移旧高风险证据。旧 Cookie/回调必须拒绝；若持久存状态，接受流量前也须失效上一启动代次。

运行期间，Token、刷新协调、退出及二次认证证据仍按**一个 BFF 会话**隔离，而非仅按用户名/sub。成功回调及 Session ID 轮换时登记已验证 issuer/sid/subject 索引，销毁/撤销时清理；登录/Token 删除一致。单实例锁不自动支持后续多实例共享状态。

持久安全作业仍需完成。W02-A按[安全状态契约](security-state-contract.md)实现V4受限`local_login_sessions`、加密初始`session_authorized_clients`、`token_revocation_jobs`与启动代次标记；initialsave/end/startup/ID轮换、密码学及rollback+latch恢复已有fixture证据（新增18项，历史后端71项零跳过）。默认关闭内部保管，不是runtime认证；该切片完成时refresh intent/CAS待实现，下文W02-B已提供。`logout_replay`、worker执行/保留、SDK/HttpSession生命周期和重认证存储仍待完成；LASLOG不访问SSO表。

W02-B随后新增V5–V6已提交刷新意图、版本CAS、返回Token单独加密撤销作业和HMAC回执（新增17项，**当前后端88项零跳过**）。本地保存失败时阻断旧授权，已收到的结果可在同进程恢复；结果能够持久接收前发生进程崩溃的窗口仍待解决。`logout_replay`、远端worker/重试/保留、SDK/HttpSession生命周期及密码证据仍待完成，两切片均不启用OIDC，也不访问SSO表。

用户回传的`.20261009.2`核对确认：当前在`/oauth2/revoke`撤销已消费前驱A不会使后继B失效。用户于2026-10-11接受本地拒绝、已知Token持久重试及远端不确定结果记录，允许丢失后继保留至既有到期或其他受支持撤销；历史RT补偿为后续优化，不作为运行时刷新前置。HTTP 200可结束已知Token协议请求，但不证明后继family清理，不以故意RT重用清理；见[ADR-0024](../adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)。本决定不升级已固定SDK。

W02-C已基于固定公开SDK暂存initial-client repository及HttpSession生命周期包装，实际Bean选择/save-success/轮换/销毁/退出及初始保管原子性/故障恢复通过22项SDK/PG；普通build89项，合计111项零跳过。暂存类/starter排除于基础runtime，当前公开client save在V5–V6 refresh适配接线前拒绝刷新替换；持久index/replay/sink/worker及真实登录/回调仍待完成，见[W02 §10](security-state-contract.md#10-w02-c暂存授权客户端与httpsession适配2026-10-11)。

W02-D已将暂存公开refresh Bean接到V5–V6，使用公开Spring grant/response SPI及有限HTTP；22项HTTP/PG验证实际Bean/filter、稳定login flight/ID轮换、提交intent后发送、迟到/stale/重启结果、不确定及存储恢复。独立SDK44＋普通89＝133项零跳过（107 PG）；AT/已知RT期限不因延迟/轮换延长，返回ID claim不更新密码证据。代码仍不在生产runtime，下一持久back-channel index/replay、sink/worker及真实OIDC，见[W02 §11](security-state-contract.md#11-w02-d暂存公开sdk-http刷新2026-10-11)。

W02-E已提供V7作用域sid guard/持久会话索引及digest绑定replay租约/回执、暂存公开SDK替换；已验证sid信号同事务end/接受已知作业，物理容器或DB/回执失败不记成功，迟到initial接受/use/refresh受屏障。固定第一方SDK要求sid，subject不表示全局退出。25 PG使独立69＋普通89＝158项零跳过（132 PG），除了decoder fixture还有实际本地RS256路径。须显式lease/replay/sid保留配置，自动删除、远端sink/worker及真实OIDC/浏览器待完，见[W02 §12](security-state-contract.md#12-w02-e持久back-channel-sid屏障与replay2026-10-11)。

W02-F提供V8已知Token执行及暂存公开sink/worker/维护，原client身份、context-HMAC去重、有界HTTP前提交lease、重试/终态协议结果及秘密/回执清理；36 HTTP/PG使独立105＋普通89＝194项零跳过（168PG）。ACKNOWLEDGED是RFC7009响应完成、不证明未知family清理，UNCERTAIN刷新事实保留。调度/runtime打包/真实浏览器SSO、session/refresh历史政策及运维死信工具仍有后续；用户测试issuer只读Discovery后已记SSO-05，尚未批准client/runtime登记，见[W02 §13](security-state-contract.md#13-w02-f已知token撤销执行与有界维护2026-10-11)。

Back-channel 撤销正确的当前本地会话，执行失败不能记成功回执；相同已验证 Token 重放幂等，同标识冲突内容拒绝。重放/回执保留与恢复需独立于登录丢失设计，可靠撤销任务不能因重启消失。后续跨重启保留登录才要求完整持久会话/Token/索引适配与另行验收。

AT、浏览器绝对期限、账号观测是三套时钟，重启不延长。普通退出先失效本地再持久重试撤销，不隐式踢所有游戏；全局/安全退出须有验证的 SSO 信号及 D3 执行契约。依赖暂不可用不踢已有游戏。

## 5. 一分钟账号准入观测

[W06-C](../platform/authorization-catalog-contract.md)现将release capability/source定义用于实际platform检查与own/ordinaryadmin known-target解释，exactSSO-login-platform-profile-resource proof同tx。本地470零skip、401PG+6Linux/front55+54。只path CANDIDATE非可复用ALLOW/完整command；resource只VISITOR、planned/absent不可用，完整domain member-owner-role-service policy/cache/liveidentity-game仍所属。旧shared评估未完为历史边界。

[W06-B](sso-reconciliation-contract.md)现交历史切片下文未提供的V20本地周期执行：dedup当前browser/knownprincipal task、active-inactive-foreground quota、lease/restart/retry/持久429cooldown。用户定首100active/1000known及24小时inactive发现；当前449零skip、384PG+6Linux，localHTTP/PG首次active round16,720ms。query应用仍精确W06-A fence，taskstatus非authority或完成deletion。registeredgame来源/物理60秒与liveSSO吞吐仍待，共享评估/full lifecycle/host恢复独立。

[W06-A](sso-security-fence-contract.md)扩展历史D1-A原语：V18原子subject/issuer login-client-password-recovery失效、V19新鲜度/版本上界分离、server-owned authorization发起checkpoint。可信fresh deny结束所有匹配browsercustody；epoch阻断协调不复活旧login或pendinginitialcallback。过期响应保排序证据、不应用新安全效果；新签名callback可在custody锁外查询恢复资格，原始checkpoint仍拒旧flow。独立finite物理containercleanup不延迟token撤销。当前421项零skip、364PG+6Linux；liveSSO-TLS、活动/非活动预算、host协调恢复、完整deletion/suppression和game执行仍待。下文切片时点会话失效未实现的表述为历史。

当前 V1 依据[SSO 安全屏障](sso-security-fence-contract.md#持久原子效果与锁序)的查询发起顺序与独立新鲜度判断。同版本的顺序不依赖查询起始 UTC。下文 D1-A 的旧时差保护为历史。

### D1-A 已实现消费端边界（2026-10-08）

LASLOG 查询/观测原语已在 `identity.access` 实现，`laslog.sso-access` 默认关闭。V3 在 V2 基础上增加 epoch 空间、持久 issuer 屏障/随机本地代次、退役 epoch 及最小永久删除证据，没有 OIDC/资料/成员/角色/网关表或放行。后端 47 项通过、零失败/错误/跳过：8 项 HTTP、25 项真实 PostgreSQL D1-A、2 项基础数据库及 12 项 MVC/安全/版本测试，包含真实 V2→V3 升级、事务回滚和 HTTP→PostgreSQL 恢复。独立真实客户端 SSO-04/恢复验收仍待完成。

查询端严格验证 issuer/subject/字段/类型/reason，以有限完整响应期限和 16 KiB 上限处理，不随重定向传凭据，HTTP 仅限 loopback。观测从查询开始起算 60 秒；微秒统一时间、行锁版本及持久冲突标记防止低版本/矛盾响应延长权限，永久删除之后不能变 ALLOW。同主体合并限本进程，墙钟/单调时钟偏离超过一秒失效本地证据；重启保留版本上界并重新查询。ACCOUNT_DELETED/PRINCIPAL_NOT_FOUND 返回记录尚不执行业务清理、会话失效或游戏断开。

版本只在 `(issuer, subject, stateEpoch)` 内比较，epoch 字符串和 changedAt 不用于判断恢复先后。每次 HTTP 前捕获持久本地代次；未退役的陌生 epoch 阻断整个 issuer 并轮换本地代次，使旧资格及请求不可用，普通刷新不能解锁。内部 `reconcileEpoch(subject, expectedLocalGeneration, expectedEpoch)` 要求屏障后的本地代次、独立核验的恢复 epoch，以及新发起且新鲜的认证查询。同事务退役旧 epoch、轮换代次、清除 issuer 全部旧观测并应用首条新结果，恢复版本可以降低。屏障前/退役响应不能覆盖或重新阻断已协调代次；并发协调只有一个赢家，错误/不匹配/过期保持屏障关闭。

拿到数据库屏障锁后及事务返回前再次检查新鲜度，锁等待不能让过期结果触发代次切换；与已确认永久删除矛盾的协调结果在切换前拒绝。真实 PostgreSQL 锁等待/回滚测试覆盖这两项边界。

V3 清除无代次 V2 缓存，但按 issuer/subject 保存 ACCOUNT_DELETED 最小上界，后续切换不删除；PRINCIPAL_NOT_FOUND 不创建它。这不是带删除时间/审计的领域墓碑，也不是独立于灾备恢复的抑制台账。恢复原语没有 HTTP/主机入口，不按任意响应自动调用；D1-B/C 须在恢复保护访问前失效本地会话、授权客户端、未完成回调和近期密码证据。运维工具、密钥/JWKS/SSO 恢复、LASLOG 恢复抑制及真实接入仍待完成；SSO 恢复不换 epoch 属不支持且不可检测情况。

下述传播/生命周期要求仍需活动/非活动调度及保护操作接线；消费端测试不验收真实身份或空闲游戏一分钟上界。

响应匹配配置 issuer 和验证 subject，未知决定/原因/版本 fail closed；版本 0 仅用于明确 PRINCIPAL_NOT_FOUND 拒绝。changedAt 不刷新缓存期限。

新鲜度从权威查询**开始**起最多一分钟，不从迟到响应完成起算。保留进程内单调耗时和存储 UTC 截止，任一实际期限已过不得沿用。同主体请求合并，低版本不覆盖高版本，同版本矛盾属于集成错误，迟到允许不覆盖已观测新拒绝。

观测缺失或过期时，为当前受保护请求同步刷新；网络、凭据或响应格式故障返回 `503 SSO_STATE_UNAVAILABLE`，既不放行，也不伪装成已验证拒绝。有效拒绝应用后阻止本地受保护操作，并按所属领域规则使受影响的浏览器／游戏安全会话失效。

仅网页请求刷新不能覆盖空闲 Minecraft。由于可靠状态事件延期，初始游戏接入须为有活动连接的主体定义并验证周期权威查询，限制调度/查询延迟，以满足不变的一分钟拒绝要求。后续事件可减少轮询；不能宣称已有查询端点或 BFF freshness 单独满足要求。生命周期处理完成前，还须定义已知无活动主体的查询对账，避免永久删除只能等下次登录才发现；频率、分批、故障补偿与数据库清理验收仍待完成。

## 6. 入站数据与事务（建议）

A–[H](../platform/scoped-invitation-contract.md)V10–V17 basic-member/host-admin-access/inbox/ownprofile/individualscope/sealed邀请快照-原子兑换本地396零skip、340PG+6Linux/front52+50，callback-authpinserviceepoch。actualownerabsent不可用，下方非全域已交事务；成员附服务器规则/issuer恢复/periodiclifecycle-game/真实SSO-TLS待。

逻辑记录：不可变的 `(issuer,subject)` 主体锚点；仅通过显式入站／初始化创建的资料；独立于角色的平台成员关系；含受保护 Token 摘要、配置版本、到期、容量／目标和终态的邀请；按主体及链接唯一的兑换；独立到期的访客授权；以及在所属事务内记录的审计和 outbox。

兑换顺序：

1. 认证浏览器，验证 CSRF 和当前 SSO／LASLOG 限制；检查指定邀请及其目标，不披露其他账号。
2. 按一致顺序锁定邀请／容量及主体锚点，再检查到期、目标、终态与现有关系；同一主体不能二次消耗同一链接。
3. 创建缺失资料及所需关系，或追加允许的访客授权。成员邀请须显式接受；已是成员不消耗成员邀请。
4. 如附带服务器权益，须有当前规则接受记录且满足经评审的 D2 前置条件；不得另授服务器权限绕过设计。
5. 同事务提交容量／兑换记录、关系／授权、审计与通知作业；失败不占位，重复请求返回安全的原结果且不延长访问。

API 候选：本人 `/api/v1/entry-state`、邀请检查／兑换、管理员签发／撤销。精确载荷、单次秘密交付、定向字段、模式及键尚未冻结；共享链接不能任意授予角色。登录前的 GET、回调或 Minecraft challenge 均不能取代邀请。

## 7. 密码重新认证与初始化——因素选择已确定

用户明确 V1 不需要 MFA，[ADR-0023](../adr/0023-use-password-reauthentication-without-mfa-in-v1.md) 替换原第二因素要求。初始化、恢复及既有高风险二次认证采用近期 SSO 密码，仍要求当前业务权限、适用的明确确认/理由/审计；主机确认和受限恢复权不变。

已确认的产品规则：近期密码认证可在 **15 分钟**内跨高风险操作复用，但同一主体的不同浏览器或独立登录会话不共享窗口。会话 A 的证据不能满足会话 B 的操作；只按 issuer/subject 缓存近期认证状态不满足隔离要求。

D1 仍需实现同一 issuer/subject/当前会话的证据核验、精确到期、失效、回跳关联与重放控制。SSO 内部 15 分钟门槛不自动提供业务证据；Token 签发/刷新、BFF 会话建立、amr=[pwd]、既有 SSO Cookie 或确认弹窗都不能单独证明或重新起算窗口。

### 7.1 已验证的 SSO 前置能力

当前 SSO 工作区代码及 Docker 数据库测试确认：

- 先验证授权请求，再显示密码页。`prompt=login` 或 `max_age=0` 强制密码验证，正数按实际密码时间判断；非法/重复年龄拒绝。`prompt=none` 在证据不足时返回 `login_required`，不打开交互页。
- 密码只在 SSO `/oauth2/reauthenticate` 输入当前账号密码，要求 CSRF、同源和共享用户/IP 限流。错误密码不更新证据，成功轮换 HTTP Session ID 并保留稳定 SSO `sid`。
- 五分钟 challenge 关联当前浏览器、subject/sid 和原授权参数（含 state/nonce/PKCE）；每个 SSO 浏览器只有一个待验证事务，不同请求替换旧事务。Spring Session JDBC 保存关联，PostgreSQL V14 原子完成/消费；已验 JDBC 重载与竞争副本消费，不宣称已部署多实例或真实浏览器验收。
- 初始 Authorization 固定密码时间，签名 ID Token `auth_time` 返回该快照；刷新不推进，同浏览器或其他会话后续密码认证不升级旧 family。缺失/未来证据不能满足 max_age，无证据的旧授权不补造时间。

原前置报告 126 项服务端测试属于历史证据。固定 `.20261007.1` 交付记录服务端 505＋starter 193＋参考 BFF 37＝735 项，零失败/错误/跳过并强制 PostgreSQL；本 Session 只读核对，未重跑 SSO。这验证 SSO 前置，不代表 LASLOG OIDC 已运行；当前来源及消费端证据见交接/后端 README。

### 7.2 LASLOG 依赖方流程——W04-B本地已验

[B](password-evidence-contract.md) V9/login-generation/publicSDK-forced-pwd/Spring转换/原client/900秒-clock-end-restart/显式重提，243零跳过211PG、前端27单元＋17browser。local替代旧待实现，actualSSO/TLS/command/W05host资格授权待完，无grant。

为**发起操作的本地 BFF 会话**建立独立服务端重认证事务，包含新 state/nonce/PKCE、预期 issuer/subject/sid 和受控站内返回地址；请求 `prompt=login` 加 `max_age=0`。只接受该会话经核验、单次关联的回调，账号/会话不匹配拒绝。共享 SSO Cookie、普通登录/刷新不能静默给另一个独立 LASLOG 会话建立二次认证窗口。

W04-B仅发起login保存已验auth_time，强制auth_time≤now<auth_time+900秒，无iat/refresh/延迟/skew延期。真实PG已驗end/sid/startup同事务清除、mismatch/旧callback拒绝、clock latch与一次消费。实际edge/SSO/所属command仍待完。

密码仅SSO，LASLOG/host/gateway无password/可复用委托，B前端返回显式重提/重查权限资源。W05仍host确认一次认领、无默认/名单/手改role/shared admin/fixture；local freshness存在，真验/W05待完，无MFA。

## 8. 实施及验收

部署输入及核验边界见[运行手册](../../../docs/zh-CN/operations/runbook.md)。

1. D0 已验证 starter 交付；经独立 SSO Session 请求公开安全链/持久扩展（SSO-01/02/06），核验回传契约后由 LASLOG 实现适配。本 Session 不编辑 SSO 库，不复制隐藏实现；扩展测试保留样例行为。
2. 等待 SSO 交付期间，先实现 LASLOG 服务准入查询/观测/单调版本模块，用本地 HTTP 测试服务和真实 PostgreSQL 验迟到、重启、竞争、拒绝/不可用。它可先于 OIDC 接线实现，但测试响应不认证真实主体，也不关闭真实 SSO 契约验收。
3. 规定并实现 LASLOG 自有隔离/安全作业，SSO-01/02/06 回传后接公开适配；明确公共源/代理路由和 SSO-05 登记，用 SSO-03 证据及 SSO-04 验收启保护的 opt-in OIDC。验 state/nonce/PKCE、主体、Cookie/保路径、安全返回、隔离、退出、重启登录失效/旧回调拒绝。未配置保留探针边界。
4. 实现验证 ADR-0023 的密码重新认证/初始化契约，定入站字段/数据，再实现邀请/关系；真实 DB 验最终容量、重复、到期、错目标、回滚，不要求 MFA 扩展。
5. 对应身份/准入/邀请/权限同工作后才启保护操作，游戏在 D3。

依赖 JAR 可解析或模拟登录通过不算 D1 完成。无 MFA、十五分钟会话隔离复用及重启结束本地登录已确定；本地密码证据、Token/会话所有权、重启失效与可靠安全作业适配、资格查询/生命周期/撤销、入站 Schema、活动主体传播仍待完成。独立事件与可选重启保持登录后置。
