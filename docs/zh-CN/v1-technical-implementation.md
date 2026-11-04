# LASLOG V1 完整技术实现方案

最新实现：[W07-P](w07-business-text-retention-contract.md)／ADR-0032，**V36／w07-p1／46；837 JVM／SDK／BFF／host零失败错误跳过；153unit+148browser**。固定owner文字目录／私有字段擦除上下文保事实root守卫，最终时钟展示／当前强tag与BUSINESS平台gate事务扩root后保留启动，无marker倒序；完整module-POM静态V36隔离及真实旧dump对账通过。内容调查分页／生产真实及完整W07／M2仍开，下文快照为历史。

- 日期：2026-10-08
- 状态：基于已确认设计的实现方案；普通MyBatis已按ADR-0025接受并接入基础（2026-10-09），其他技术提案、逻辑表、API及运行参数在所属门槛冻结前仍为建议。
- 英文对应：[V1 Technical Implementation](../v1-technical-implementation.md)
- 执行计划：[最终实施计划](v1-final-implementation-plan.md)
- 业务依据：[范围](v1-scope.md)、[权限矩阵](permission-matrix.md)、各领域文档及 ADR；SSO 依据：[D1](d1-identity-onboarding-contract.md)、[交接](sso-integration-handoff.md)。

## 1. 结论与交付边界

当前[W07-O](w07-retention-audit-export-contract.md)／ADR-0031交V35／`w07-o1`／46定义，90天信箱历史加安全保护、受控共享到期／旧代次marker安全lane、进度启动对账、明确普通审计CSV／近期密码／必需不可变生成证据。**822 JVM／SDK／BFF／host零失败错误跳过；145unit+145browser**，完整／module-POM／独立BFF／静态／V35隔离及真实旧业务到期恢复通过。导出是有界快照非手动延期或受限调查；其他owner保留内容／生产恢复游戏真实验收及完整W07／M2仍开，下文N及更早为历史。

当前[W07-N](w07-server-deletion-contract.md)／ADR-0030交V34／`w07-n1`／45定义：同PG服务的独立恢复台账库、最小权限受限追加、受控不可逆claim／台账I/O不持业务锁／root不可变后代清理／最小墓碑、入站必需重放及版本治理历史页面。**798 JVM／SDK／BFF／host零失败／错误／跳过；141unit+141browser**，module-POM／独立BFF／静态／V34隔离和真实旧pg_dump恢复通过。[运维](server-deletion-operations.md)保留生产最新台账／整实例／保留及当前SSO放行门槛；通用保留内容／游戏真实验收及完整W07／M2仍开，下文M及更早为历史。

当前[W07-M支持提醒／偏好](w07-whitelist-reminders-contract.md)／ADR-0029交V33／`w07-m1`／42定义：实际来源队列／单调有界轮转、当前并集30／7／1天阶段／全局普通静音／仅补最近阶段、回执SYSTEM90天审计intent信箱原子／最终当前检查、本人稳定偏好ETag／CAS与历史通知元数据页面。**778 JVM／SDK／BFF／host零失败／错误／跳过；137unit+136browser**，module／POM／独立BFF／静态／V33隔离通过。保留分页／删除抑制恢复／内容／游戏真实验收及完整W07／M2仍独立，下文L及更早为历史。

当前W07-L[成员邀请独立来源](w07-member-invitation-entitlements-contract.md)，V32／`w07-l1`／41定义。封存平台授权／当前密码版本理由确认、验证用途内规则展示及精确本人确认，组合成员／全部来源／名额／必需效果原子；来源归因、旧访客保留、封禁待审归档期限旧确认门槛及历史不复活已验。753 JVM／SDK／BFF／host零失败／错误／跳过、133unit+132browser及module／POM／静态／V32隔离通过。删除抑制保留／提醒内容／已注册游戏真实SSO主机和完整W07／M2仍独立，下文K及更早为历史。

当前[W07-K](w07-multiple-entitlements-contract.md)／ADR-0028实现V31／`w07-k1`／41定义：独立来源／当前并集回退、原子可重建时间因子及原状态版本／成员／访客／期限检查，原命令门槛与外层限制不变。735 JVM／SDK／BFF／host零失败／错误／跳过、129unit+128browser及module／POM／静态／制品检查通过。成员邀请附加来源／当前规则确认仍为下一步（签发原login近期密码已确认），不暗示游戏ACK或完整W07；下文J及更早为历史。

当前为W07-J[归档／恢复](w07-server-archive-contract.md)，V30／`w07-j1`／41定义：仅平台管理员／原login密码／理由确认／server CAS、待审原子关闭无新冷却／必需效果、独立记录及到期保留、恢复PAUSED不复活、归档治理继续。720 JVM／SDK／BFF／host零失败／错误／跳过及125unit+125browser／module-POM／静态／制品隔离通过。物理游戏ACK、永久删除／独立抑制保留、成员邀请权益／提醒／内容及真实SSO主机仍独立，完整W07／M2开放；下文I及更早边界段落为历史。

最新[W07-I](w07-visitor-qualification-contract.md)取代下文H访客owner边界：无条件真实SERVER owner／仅资格逐能力可用、V29不可变访客来源及最后支持权益／申请本地效果；当前命令与最终期限检查、升级不转换、仅MEMBER权益降级清理及手动结束前支持对账。698零失败／错误／跳过、120unit+120browser及module／POM／制品检查通过。`server.content.read`仍不可用，本地效果非物理游戏ACK。生命周期／成员邀请权益／提醒／保留／内容及已注册游戏／真实SSO主机仍为所属工作，完整W07／M2开放。

最新[W07-H](w07-ban-appeal-contract.md)新增V28独立serverban/ownappeal/currentexpiry-MOOT/24hreceipt、exactpendinginitial-renewal SYSTEM拒绝/nullhumanreviewer/causingban及权威application-approve/directgrant-extendbarrier。create无额外pwd、lift/ACCEPT原login近期pwd，selfconflict不绕／施加者可审他人，独立entitlement/history跨ban及demotion保留。`w07-h1`39定义，673零失败／错误／跳过、front116unit+116browser/immutable/lint-type-static/module-POM SDK-BFF/独立BFF制品隔离过；localstate非physicalgameALLOW/disconnectACK。完整visitorqualification/serverlifecycle-reminder-retention/registeredgame/liveSSO-host后续；保V1–V28，ordinaryprobe/BFF-onboarding默认关。

采用 **LASLOG模块化单体、ADR-0026 Nuxt/Vue/TS静态SPA、独立LASVCPlugin**。SSO独立，Spring BFF/业务授权/网关/jobs归LASLOG；初期单实例/PostgreSQL/有界附件无旧迁移。W03前端和W04本地CSRF/OIDC/password已验，actualclient/origin/HTTPS待验。业务后端不假设Windows/Linux，host infra adapter不同。

完整 V1 包括身份/会话、邀请入站、资料、平台治理、服务器/白名单/封禁、Minecraft 绑定与准入、项目、作品、公告、投票、站内通知、审计、保留删除和恢复。首条 SSO→入站→游戏链路是中间里程碑，不能替代全部领域验收。

### 1.1 已确认且不得改变的规则

1. 人类身份为验证后的 `(issuer, sub)`；登录名和 Minecraft UUID 均不能替代它。SSO 拥有密码、认证、账号生命周期；LASLOG 拥有业务关系和权限。
2. 登录不自动建立平台资料、访客/成员、管理员、邀请兑换或游戏绑定。普通首次入站走邀请；首管理员仅走已确认的主机 bootstrap。
3. V1 不要求 MFA。既有高风险门槛用近期 SSO 密码证据，十五分钟、仅限发起浏览器/本地登录会话；成功后用户明确再提交命令。
4. 初期后端重启结束旧本地浏览器登录、Token 关联、未完成回调和近期证据；持久撤销/replay/审计/账号观测不能随之丢失。
5. LASLOG 权限收缩先于成功返回生效；授权增加最多一分钟可见。SSO 拒绝最多一分钟传播执行，独立生命周期事件后置。
6. 依赖故障拒绝新的保护访问/转服，不因依赖故障本身踢掉已建立游戏连接；已确认拒绝和明确断开指令仍须执行。
7. 正版与离线身份独立；原始 UUID 优先只负责路由，不证明身份。离线 UUID 按精确名字计算；名字路由用 `Locale.ROOT` 小写。
8. 一个公开 Velocity 入口；配置 Paper 等待服用 Paper，无配置用 Limbo。每条新离线连接需当前绑定者网页确认；同连接换服保留离线会话，但每个目标都重新准入。
9. 解绑或永久账号删除释放离线身份，保留其后端 UUID 存档；以后绑定者可接收该角色数据，不继承前账号权限/白名单/封禁。不自动清理、迁移或合并存档。
10. 完整 V1 不包含邮箱/SMTP 服务、你画我猜、2–10 GB 大文件分发、项目到游戏服关联。站内通知必须实现，未支持的邮件通道记 `CHANNEL_UNAVAILABLE`。

### 1.2 真实实现起点

W02 custody/refresh/back-channel/known-token、W03前端、W04 opt-in runtime/password、W05-A–B入站恢复已实现。普通产物无SDK，显式-bff包包含reviewed runtime/adapters。session/refresh历史retention/运维和真实registration/SSO-TLS仍后续；下文W02-only数字历史非最新。

| 项目 | 当前事实 | 本方案后续工作 |
| --- | --- | --- |
| 新后端 | Java21/Boot4.1.1/Gradle9.6.1/MyBatis/JDBC/Flyway/PG18.4、V1–V24 | 追加所属domain/migration |
| 持久化 | ADR-0025普通starter 4.1.0、显式缓存/类型配置；6项真实PG fixture测试 | 领域schema/mapper、授权投影及负载验收 |
| 安全路由 | 仅 liveness/readiness 公共；非探针仍拒绝 | 按领域完成度逐个接入，不一次性放行 `/api/**` |
| 公共API | JSON/errors/requestID/page/ETag/businessUUIDv7、邀请专用idempotency | 通用signedcursor/operationreceipt/domain契约 |
| SSO开发输入 | `.20261007.1`固定hash/module-POM/versiongraph，只在显式BFF | dedicated LASLOG登记/live |
| D1-A | 七字段service-access、V1–V3、持久epoch屏障；MyBatis接入前历史后端47项通过 | 会话/生命周期/主机恢复/活动与非活动调度接线 |
| W02–W07-D | V4–V24 security/platform/邀请/query/catalog/server配置/application/scope审核/独立memberexpiry-cleanup | directgrant/纠错ending/renewal-ban/visitor/game-lifecycle-history、RT后置 |
| 前端 | Nuxt session/platform/邀请/catalog/server管理/rules/application/scope审核/own权益history，84unit+84browser/HTTP | 余domain pages/真实external |
| 插件 | Java/Kotlin 25、Velocity 4.1.0；17 项 HTTP/事件测试 | boolean listener 仍活动；JSON 客户端尚未接真实登记/鉴权 |

SSO 的 735 项交付测试属于另一工程证据，不计为 LASLOG 验收。上述数字是当前快照，后续以实际报告更新。

## 2. 系统拓扑与工程结构

```mermaid
flowchart LR
    U[浏览器] --> P[公开 TLS 反向代理]
    P --> F[新 Vue / TypeScript 页面]
    P --> B[LASLOG BFF / 业务 API]
    U --> S[独立 LAS SSO]
    B -->|OIDC / service-access| S
    S -->|签名 Back-channel Logout| B
    B --> D[(独立 LASLOG PostgreSQL)]
    B --> A[受控附件存储]
    B --> L[独立删除抑制台账 / 受保护主机日志]
    M[Minecraft 客户端] --> V[Velocity + LASVCPlugin]
    V -->|专用服务鉴权 / 真实连接 ID| B
    V --> W[配置的 Paper 等待服或虚拟 Limbo]
    V --> G[受代理保护的游戏后端]
```

- 后端`back-end/laslog-server`、当前Nuxt`front-end/`，backup仅参考。
- 同源保留`/api/v1`、`/api/auth`、`/oauth2`、`/login/oauth2`。精确`/logged-out`归BFF state校验，`/signed-out`SPA；back-channel精确处理器/验签，网络限制不能替代。
- 开发后端 `127.0.0.1:8090`，LASLOG DB `54330/laslog`；前端 `3000` 仍是待冻结公共源。SSO `9000/54329` 与参考 BFF `8088` 独立，不能复用样例 client。
- 生产推荐 TLS 代理→loopback 后端、独立 DB/附件/日志卷；最终主机、域名、容量和代理可信来源在 D6 冻结。游戏后端禁止玩家直连，使用所选栈支持的安全 forwarding。

### 2.1 后端模块

推荐保持单 Gradle 应用、按领域分包；各模块内部用 `api/application/domain/infrastructure`，避免为简单模块制造空层。模块不直接操作其他模块的表，通过应用服务协调同一数据库事务。

| 包/模块 | 责任 | 主要协作 |
| --- | --- | --- |
| `api` / `common` | 错误、请求 ID、时间、ID、游标、版本、幂等 | 所有模块 |
| `identity` | OIDC、会话、授权客户端、密码证据、SSO 观测/生命周期 | `authorization`、`onboarding`、`gateway` |
| `authorization` | 权限目录、角色并集、关系/限制、版本屏障、解释 | 各资源所属模块 |
| `onboarding` / `platform` | 资料、邀请、访客/成员、管理员、平台暂停、初始化恢复 | SSO 只验证身份 |
| `server` | 服务器、规则、管理员、申请、权益、冷却、封禁申诉 | `gateway`、通知/审计 |
| `minecraft` / `gateway` | 身份链接、路由/重试、连接/challenge/pass、准入、执行指令 | 插件和服务器授权 |
| `project` | 成员邀请、owner 共识、角色委派、可见性、暂停/归档 | 作品/公告/投票 |
| `work` | 个人/项目作品、不可变修订、署名同意、独立删除 | `content`、附件、项目 |
| `announcement` | 三类 scope 公告、修订、置顶、确认、撤回 | audience 与保留 |
| `poll` | 冻结投票契约、选票、结果、保护关联和到期匿名化 | 资格与调查审计 |
| `content` / `attachment` | restricted Markdown、媒体校验、私有存储/引用 | 三类内容域 |
| `notification` / `audit` | 站内投递、不可人工编辑审计、受限调查 | owning transaction/outbox |
| `operations` | 作业租约、保留、删除根、维护、备份恢复工具 | OS 信任边界 |

采用 Spring MVC/Security、普通 MyBatis、显式事务、PostgreSQL 锁/约束与 JUnit/MockMvc/Testcontainers，JdbcClient 保留基础用途。ADR-0026 选择 Nuxt 静态 SPA，当前 session 插件只保留展示状态，Pinia 按具体需要引入。固定兼容依赖/lock，不复制归档认证/proxy；初期不引入 Redis、Kafka、微服务或通用工作流引擎。

用户于2026-10-09选择普通MyBatis，见[ADR-0025](adr/0025-use-plain-mybatis-for-domain-persistence.md)。starter4.1.0/core3.5.19/Spring4.1.0已接入实际runtime并由Catalog/锁固定，按[持久化契约](persistence-contract.md)管理显式SQL/ResultMap/UUID与UTC时间处理器/scope投影/同Spring事务。已有D1-A JdbcClient保留，Plus/jOOQ不在生产依赖；早期研究排序仅为历史证据，不再是当前默认。

完整V1已经需要组合可见性谓词、复用数据库类型转换和多种audience投影。MyBatis提供已选Mapper/SQL工作流，不要求schema codegen；Java类型不等于XML SQL编译检查，AI不保证SQL/权限不会错，仍须显式授权、真实PG测试和执行计划审查。

[隔离对照](research/persistence-candidate-validation-2026-10-09.md)33项零跳过；初次后端MyBatis接线6项真实PG配置/映射/RETURNING/回滚/锁读/版本测试产生生产Mapper加入前的历史53项构建。随后W02-A新增V4保管及18项，达到历史71项；W02-B新增V5–V6刷新存储及17项。当前后端88项零跳过、SDK验证通过；业务controller和真实OIDC/游戏验收仍待完成。

## 3. 公共数据、接口与事务基线

### 3.1 数据和迁移

- 独立`laslog`，已用V1–V20不改、追加next migration，下文逻辑表不预占序号。
- 安全ID保留randomUUID，business实体已用UUIDv7；issuer+subject唯一，deletedID不复用。
- 版本用 `bigint`、JSON 十进制字符串；UTC `timestamptz`，数据库微秒精度。截止时 `now >= expiresAt` 无效，作业迟到不能续命。
- 重要状态用检查约束；“唯一活动项”使用 partial unique index；不可变终态/修订通过受限写入口及数据库约束/触发器按需落实。
- 统一锁顺序：操作/幂等 reservation→平台/主体授权锚点→按类型/ID 排序的资源/关系→连接/临时凭据→审计/outbox。跨域流程在迁移前画锁图；实际嵌套如 issuer 屏障须统一纳入锁图，不能一概按本段机械排序。
- 不在数据库事务内等待 SSO、网关 HTTP 或文件上传。先采集有限新鲜证据，再在事务中校验其代次/期限；数据库锁等待后仍须校验新鲜度。

### 3.2 JSON 与接口合约

沿用已实现公共工具，按 [common API](common-api-contract.md) 冻结领域 OpenAPI/JSON Schema：`/api/v1`、camelCase、明确 null、拒绝未知写字段、UTF-8、服务器 request-id。版本化 strong ETag 的详情正文不含变动 requestId；OIDC、starter 协议响应和文件流不自动包装。

分页推荐 keyset，默认 20/最大 100，游标签名绑定过滤/排序/位置/格式代次与到期；每页重新授权、无未授权 count。游标不是 Token。相关上限和到期要在公共合约定案。

幂等记录建议 `operation_receipts(actorType, actorId, operation, keyDigest, requestDigest, state, lease, resultRef, retainUntil)`。同 key 不同语义拒绝，相同并发只提交一次；先重新鉴权再读回执。推荐普通命令 24 小时 replay 窗口，必须冻结为参数；领域唯一性长期有效。原始 Token/challenge/pass/确认 URL 不存通用响应回放；单次秘密只首次交付，丢失后显式更换。高风险动作不透明自动重试。

### 3.3 持久作业与审计

- owning transaction 同时提交业务事实、审计及 outbox；站内通知失败不回滚成功业务。
- `outbox_events`、领域 job、撤销队列用 `FOR UPDATE SKIP LOCKED` 领取、短租约、尝试次数、下次运行时间；领取提交后执行外部操作，结果按 lease/version CAS 写回。至少一次投递，接收端按 event/operation ID 幂等，不宣称网络 exactly-once。
- 权限拒绝/失败在回滚后以独立审计事务记录安全 reason；成功审计与业务同事务。不得用普通 debug log 替代审计。
- 运维配置冻结并发/重试/最大积压/死信告警；安全作业过期与证据保留分开。无可靠投递证据不能记录 `DELIVERED`。

## 4. 身份、会话、密码证据与平台入站

### 4.1 D1-B 本地会话及 Token 保护

[W02-A–F](w02-security-state-contract.md)已实现stablelogin/generation/custody/refresh-CAS/late-result/durableback-channel/replay/known-token-worker，[W04](w04-bff-runtime-contract.md)组合opt-in runtime/scheduler。historyretention/operations/实际SSO-browser仍后续，已接受远端lostresult/历史RT后置不变。

推荐易失 `HttpSession/SecurityContext` + 持久、启动代次失效的安全索引/Token 记录：浏览器登录不跨重启恢复，但进程崩溃不能丢掉撤销恢复材料。

| 逻辑记录 | 核心字段/约束 |
| --- | --- |
| `local_login_sessions` | 随机 loginId、processGeneration、issuer/sub/sid、状态、绝对/空闲截止；HTTP Session ID 轮换不改变 loginId |
| `authorized_clients` | 唯一 `(loginId, registrationId)`、加密 AT/RT/必要 ID Token、Token 时间、版本、撤销状态；不按 sub 共享 |
| `reauth_transactions` | 或当前 HttpSession 中的等价记录：单次 state/nonce/PKCE、预期 loginId/issuer/sub/sid、返回路径、到期；重启不可恢复 |
| `recent_password_evidence` | 当前 loginId 内 auth_time、验证事务、期限/时钟证据；可易失存储，禁止主体级共享 |
| `logout_replay` | 唯一 issuer/jti、digest、租约、执行结果、retainUntil；失败留 digest，释放执行 reservation |
| `token_revocation_jobs` | 加密 token、registration 引用、tokenHint、去重摘要、状态/租约/重试；不存明文 client secret |

应用生成稳定 loginId，在公开 success/lifecycle 接点登记和清理。SDK `LasSsoAuthorizedClientRepository`、session store、replay/process、revocation sink 和 error handler 用 LASLOG 适配器替换，接线只一次。Token 用 AEAD 加密（推荐 AES-GCM、独立 nonce、keyId），AAD 绑定 loginId/registration/token 类型；主密钥外部配置/主机 secret，不在普通数据库或源码保存。

**关闭退出到提交崩溃窗口的推荐做法：**授权客户端移除适配器在同一 PostgreSQL 事务内将本地安全索引标为不可用、把该会话 Token 复制到加密撤销 job，再移除活动关联。SDK 后续 sink 提交同 Token 按 digest 幂等。数据库失败时 HttpSession 仍立即失效，数据库原 Token 记录保留并标记/在启动对账时重新处理；数据库恢复前任何读取都拒绝，绝不恢复已退出登录。会话到期/销毁、back-channel 和启动作废复用同一撤销原语。此组合须通过公开 SDK 的实际调用次序/ID 轮换测试，不靠复制隐藏代码。

数据库故障期间的本地退出还须设置本进程不可撤回的失效标记，恢复连接后先处理这些 loginId 及孤儿 Token 再允许对应存储读取；进程崩溃则由下一启动代次统一作废。不能仅等待未来一次重启才修复，也不能因一次写失败重新把内存中的旧会话当有效。

V5–V6已实现同loginId/registration的内部单飞刷新意图、当前代次/版本CAS及退出后迟到结果加密排队；本地持久化失败时，同进程恢复保留已收到的结果。已接受崩溃基线为结束本地登录、已知Token持久重试及远端family清理不确定记录，允许丢失后继遗留至既有到期/其他受支持撤销；核验SDK接点与本地故障处理。历史RT补偿后置，不作为runtime门槛，也不声称repository CAS提供该更强保证。

Back-channel 先由 SDK 验签/issuer/aud/events/时间，再用 `process` reservation 执行幂等撤销。持久目标会话失效和必要撤销任务已提交接收后才记 SUCCESS；这不等于 SSO 远端撤销已完成。崩溃重试根据持久失效状态再执行，禁止 accept-only 回执。保留窗口至少覆盖 SDK 可接受 Token 年龄/时钟容差及交付重试契约，具体数值在 D1-B 冻结。POST 精确协议路径为窄 CSRF 例外，普通浏览器写操作保留 CSRF/Origin 检查。

### 4.2 D1-C 登录与十五分钟门槛

1. 登记真正 LASLOG confidential client、精确 public origin/callback/logout/back-channel 和受控站内返回地址；不借用 8088 样例。
2. 顶层 Code+PKCE，经 SDK/标准 Spring 验 issuer、signature、audience、nonce/state、时间与请求关联；`LasUserPrincipal.getName/getUsername` 是 UUID，显示登录名用 `loginUsername()`。
3. 回调只建立受限身份会话，可查询自己 entry-state、退出、兑换邀请；无 profile 不自动入站。
4. high-risk 发起专用、当前 loginId 绑定的 reauth 事务，可信 customizer 设置 `prompt=login,max_age=0`；用户密码只在 SSO 页面输入。
5. 验一次性 callback、同 issuer/sub/sid/loginId、签名 `auth_time`，要求 `auth_time <= now < auth_time+900s`；普通回调、refresh、amr 或 Cookie 不填证据。
6. 返回操作页面，用户明确再提交。重查当前权限、目标版本、理由/确认和证据，既不保存待执行的高风险命令自动重放，也不共享其他会话窗口。

启动已失效旧generation/custody/password，W04 browser/unfinishedcallback拒绝oldlogin，W05 pin serviceepoch保护callback/request。issuer-wide恢复失效及active-inactive schedule仍W06，query原语不完成它们。

运行期发现陌生 epoch 时立即使旧代次本地资格、登录/授权客户端关联、未完成认证回调和近期密码证据不可用，不能只等运维完成协调后再清理；屏障完成也不会恢复这些旧安全状态。网页需要新登录，游戏连接执行仍遵守已确认的安全撤销/故障政策。

### 4.3 主体、邀请和平台治理

推荐表组：`principals`（唯一 issuer/sub、终态标记）、`profiles`、`platform_memberships`、`visitor_access_assignments`、`platform_admin_assignments`、`platform_restrictions`、`onboarding_invitations`、`invitation_capabilities`、`invitation_redemptions`、`platform_initialization`。

- principal anchor 可保存必要安全身份，但 profile/平台关系只在明确兑换或 bootstrap 建立；资料中 LASLOG 可编辑字段与 SSO 身份显示字段分开，具体长度在 D1-D 定。
- invitation secret 高熵随机、仅 digest/HMAC 入库；默认 7 天、最多 30 天，finite capacity、目标仅已知 issuer/sub。首兑换后配置不可变，`(invitationId, principalId)` 唯一。
- 兑换锁邀请/主体，检查账号、平台暂停、目标、期限/容量及服务器规则接受；profile、关系、全部 grants、名额、审计/outbox 同提交。已有成员打开成员邀请不占名额；重复不续期；撤销 link 不删除已生成 assignment。
- 访客 catalog 固定白名单。成员降为访客必须同事务结束禁止保留的 admin/project/owner/成员权益，唯一 owner 项目归档、白名单结束/申请 CLOSED、游戏指令持久化；保留独立访客 grants 和 bans，不删除共享历史。
- 最后可用平台管理员不能被普通治理移除/降级；SSO 独立删除不受 LASLOG veto，失去所有可用管理员走受限恢复。

### 4.4 bootstrap / Recovery Administrator

主机工具限定 root/Administrator/独立 `laslog-recovery` 成员。生成十分钟单次 claim；浏览器完成近期 SSO 密码验证，主机操作者确认显示的永久身份，不拿用户密码/Cookie/Token。

W05-B已实现hostclaim/operation/immutableaudit：DBprepare→protectednative追加读回→DBreceipt→browser明确activation。WindowsEventLog/Linuxkernel append-only文件为同一产物runtime adapter，无async enqueue代双证据；重试operationID关联，目标host/真实SSO另验。

首次 bootstrap 限从未初始化且零管理员，同事务建必要平台关系/首管理员并永久关闭 bootstrap。后续恢复最多一小时、仅管理员状态查看/暂停不可用管理员/创建一个正式管理员/关闭模式/本次审计；成功建立正式管理员立即终结，不继承全平台业务权限。

## 5. 授权模型与账号生命周期执行

### 5.1 决策输入与实现

`AuthorizationService.evaluate(actor, action, resourceRef, context)` 由 owning service 读取真实 scope，返回 audience-safe decision/reason、可解释的候选来源、相关 revision 和最早到期。规则：有效 grant 并集 + 独立强制限制，无 role 优先级/负权限。

permission catalog 在发布中固定并分类 BASELINE/MEMBERSHIP/SYSTEM_ROLE/SCOPED/VISITOR/SERVICE、可委派/owner-only。未知/retired key 无权。项目 role_definition 保存 capability 集，assignment 引用 role 而非复制权限。平台管理员继承业务 authority，但不绕过账号拒绝、平台暂停、生命周期、游戏 ban、访客双门或投票隐私；项目代执行为 intervention。

### 5.2 推荐权限版本屏障

- `authorization_revisions` 按 principal/platform/server/project/link 等影响范围存持久 revision。mutation 事务更新事实、revision、审计及 outbox。
- 初期单实例采用范围版本 gate + 只读投影缓存：受保护决策在 gate 下读当前版本，缓存仅在所有依赖版本匹配且未到期时可用；敏感不可逆操作在事务内重查权威。
- 收缩路径持有范围写 gate，事务提交后发布新 revision/逐出缓存，再返回成功；提交后发布失败则进入该能力维护/失效重建，不能返回“已完整执行”。进程启动加载新 generation/版本后才接流量。只用 cache TTL 或异步 outbox 不满足即时收缩。
- 每个跨域操作使用固定 gate/锁顺序。版本缓存不等于跨实例一致性；多实例必须另做共享失效/屏障设计，不沿用 JVM 假设。

### 5.3 SSO 与业务过期调度

复用 D1-A 一分钟 query-start TTL 和 epoch barrier，增加 `active_principal_refresh`/非活动对账 checkpoint/生命周期 work。观测有效拒绝时，同事务产生本地 session/evidence 失效、域关系限制或终态清理、网关执行任务；永久删除只能由 ACCOUNT_DELETED，not-found/故障不能触发清理。

已确认永久删除：principal 终态、资料删除、关系/roles/links/whitelist/bans 移除，个人作品删除根，共享内容仅最小“已删除用户”署名；唯一 owner 项目归档，唯一 server admin 留平台接管。可逆冻结/注销 pending 保留关系但失效安全会话，取消不复活旧会话。

**活动查询预算必须先测算再定参数：**`I(调度周期)+Q(最坏排队)+H(查询)+E(应用及网关执行)<=60s`，留抖动余量；把有浏览器/空闲游戏连接的主体去重，有限并发、均匀调度、退避不延长允许证据。SSO 小负载观察约 60 queries/s 不是容量承诺。账号拒绝已确认后的断开指令必须持久重试并跟踪完成；SSO/网关不可达期间的物理一分钟上界无法凭 TTL 保证，D4 故障验收要明确可达性条件/未完成执行和告警，不能用踢所有已有连接掩盖既定故障政策。非活动扫描批量/周期、恢复优先队列与删除发现目标在 D1-A 后续预算定案。

上述物理限制不是放宽一分钟要求的新决策。若目标部署在既定故障政策下不能满足已确认上界，R09/R11 必须保持未关闭，先确认可达执行/运维措施或经用户明确修订契约；不能以“待重试”宣称该上界已经验收。

## 6. 服务器、白名单、封禁与会话管理

推荐表组：`managed_servers`、不可变 `server_rule_revisions`/`rule_acceptances`、`server_admin_assignments`、`whitelist_applications`、`whitelist_entitlements`、`server_cooldowns`、`server_bans`、`ban_appeals`、`server_resources`。

| 流程 | 事务/约束实现 |
| --- | --- |
| 申请 | 每 principal/server 至多一个 SUBMITTED（含初始/renewal 合约明确），无 UUID 必填；有效 rules 才可 OPEN，statement 固定文本 |
| 审核 | 锁 application+资格/entitlement，首次终态赢；APPROVED 与新权益同事务，拒绝必有 reason；self review 显式标识 |
| 直接授予 | 有待审申请则必须审核，不伪造 application；访客独立 qualify gate 不由 server admin 扩张 |
| 续期 | 到期前 30 天开放窗口；有效记录 extend，到期后批准创建新权益；结束记录绝不复活 |
| 结束 | 自愿、管理员、到期、成员降级、访客支持结束分别记原因；当前授权立即收缩并产生断开执行 |
| 冷却 | withdraw 24h，reject/admin removal 7d，其他规则按设计；精确 deadline，平台提前结束需审计 |
| Ban | 独立限制保留权益，到期照常；待审 initial/renewal 自动拒绝并建立冷却；禁止 server admin 自 ban 管理 |
| Appeal | ban 至多一个 SUBMITTED，接受与 unban 同事务；独立 unban/到期使待审 MOOT；撤回/拒绝 7d |
| Archive | platform-only，PAUSED、申请 CLOSED、断开；历史保留；restore 不自动 OPEN |
| Delete | archive 后 recent password+reason 请求，30d，可 cancel/hold，系统执行删除根/最小 tombstone |

临近权益到期在窗口、7 天、1 天提醒；结束/续期取消过时 job。每次资格查询直接判断期限，不依赖 cron 更新状态。scope、规则版本、self conflict、访客和账号 gate 必须在最终事务重查。

## 7. Minecraft 和 LASVCPlugin 实现

### 7.1 真实接入顺序

PreLogin 异步登记 attempt→LASLOG 选择 UUID_HINT/LEGACY_NAME 与 mode→Velocity 官方握手→记录 original/final profile 和模式→登记真实 LASLOG connectionId→等候绑定/确认或正版直接准入→每次 selected target 请求 admission→本地序列化执行→arrival/failure/heartbeat/disconnect 对账。

`gatewayConnectionId` 是插件真实物理连接的局部相关 ID，不能当 LASLOG-issued connectionId。所有请求由服务身份解析 gateway、允许 target scope 和连接归属；正文不提供可信 human principal。

### 7.2 数据与鉴权

按已交attempts／connections／name route-window／links／challenges及准入operation／decision组织；ADR-0035取消独立offline-session／pass凭证表。gateway凭据／scope遵从W09-A，disconnect／invalidation command及物理receipt仍建议。

- `(mode, uuid)` active link 全局唯一，link 每次重新建立新 ID/revision；challenge 5 分钟一次性，明确展示 OFFLINE 与精确名字，不预占 owner。
- 绑定事务验证 live connection、credential、主体入站/账号、官方或重算离线证据，固定 branch；绑定成功不受无白名单回滚，游戏资格另判。
- 原始 UUID provenance 无法确认时拒绝该兼容模式，不把 synthesized 值当 CLIENT 或原始 ABSENT。
- ADR-0035直接使用网页确认连接申请首次／后续目标准入，不签发消费pass；同物理连接不再网页确认，每个目标重核当前权威。
- 推荐 gateway 专用高熵 opaque secret，经 HTTPS `Authorization`，带非秘密 keyId，服务端只存 HMAC/digest/状态/scope/到期；constant-time 校验，旧新 key 有明确轮换 overlap 和主动撤销。key 的 scope 是一个或明确登记的目标集合；是否需要 gateway-wide routing 能力须同步 matrix/draft 后冻结，不把 serverId 请求字段当授权。mTLS 可在 D6 按拓扑加固，不作为凭空替代现有契约。
- endpoint／字段按W09-A–D所属契约，服务鉴权／安全整数／幂等／期限明示；取消pass再交付，OpenAPI与插件DTO应同步版本。

**推荐指令投递：**插件向 LASLOG 发起有界 long-poll，按该 gateway 的连续 command cursor 获取持久 invalidation/disconnect/state-recheck 指令，再独立 POST 执行回执；具体路径与超时在 W09 冻结。返回顺序和 ACK 都绑定 commandId、gateway 启动代次、connectionId 及最低 authorization revision。浏览器确认的通知只能提示重查，不能携带可复用 ALLOW。重复指令本地幂等、断线重连用已确认 cursor 和 connection snapshot 对账，迟到 receipt 不能改变新连接；long-poll 中断保留队列并拒绝新的未知准入，不直接踢现有连接。heartbeat/liveness lease 可标记“状态未知/待对账”，不能凭 server lease 过期伪造 DISCONNECTED。事件/指令积压的最大容量和不可丢弃安全指令策略在 D3 预算中定案。

### 7.3 路由及等待

UUID_HINT 必须经官方 profile 比较选 mode，再成功官方认证或 exact-name offline UUID；不能由相反名字路由阻断。推荐 branch-isolated writes：UUID_HINT 不写 name route/window，LEGACY_NAME 首次 browser-confirmed owner 事务建立 route；这仍是 R06 待确认写策略。

LEGACY_NAME lowercased nameKey 共用 5 分钟重试窗口；original name 保留用于 UUID。profile present/absent/error 分开，失败不当 absent。早期认证失败可能在 Player 创建前，不能只靠 DisconnectEvent。D3 spike 核验失效结果、client abort、官方故障、shutdown、迟到成功，诚实记录 INCOMPLETE_UNKNOWN；R02/R03 决定可开启信号及重开预算。

推荐 LASVCPlugin 为唯一 routing/admission coordinator，官方认证交给 Velocity；是否需固定版本 early-outcome adapter 在 spike 后选择，不默认 fork LimboAuth。Paper 与 Limbo 实现统一 WaitingEnvironment 接口；配置 Paper 不可达是错误，无配置才用 Limbo；等待不具有游戏权。隔离环境检查 LimboAuth/Rememberme/其他目标重写器，再确定保留插件组合；不热卸载生产认证插件。

### 7.4 转服/撤销竞态：推荐实施协议

短 ALLOW TTL、二次 HTTP 查询或事后 arrival 本身都不能闭合授权收缩与真实 transfer 的竞态。推荐以下有回执版本屏障，须 D3 实机验证后冻结：

1. connection 的 transferSequence 串行；admission/可选 commit reservation 关联 transfer/target/link/revision/deadline，响应只在本地最新序列且实际 selected target 一致时应用。
2. LASLOG 收缩先持久增加 revision、阻断新 admission，生成带 commandId/revision floor 的 affected connection/gateway barrier。
3. 插件在同一连接串行执行器应用 barrier：取消未消费旧决策、拒绝旧 revision、阻止 pending transfer continuation；若 native transfer 已开始，等待它达终态并执行必要断开，不能提早确认已取消。
4. 只有插件已安装后续拒绝屏障，且需终止的连接已经物理终止，才回 ACK。LASLOG 区分事实已变更、屏障已安装、连接已结束，不把 outbox 入队/HTTP receipt 当 ENFORCED。
5. 用户 mutation 在允许范围内等待执行；未完成则返回明确 `202` operationId/`ENFORCEMENT_PENDING`，不返回“已完整成功”。页面持续呈现待执行，后端保持撤销有效并重试，不把失败当回滚旧授权。
6. 网关长期不可达不能伪造 ACK；保留待执行/告警，使用已批准运维隔离处置。租约过期本身不自动踢现有玩家。需要物理即时承诺的情形，须证明连接终止路径可达；此项 R11 是 release gate。

A→B 被拒绝/依赖失败保留仍健康且独立授权的 A；仅明确撤销 A/安全拒绝才终止它。任何命令/portal/plugin redirect/fallback/初始选择都走同一 selected-target gate，晚于检查的未整合 target rewrite 是不支持组合。

## 8. 项目治理与可见性

表组：`projects`、memberships、targeted membership invitations、owners、owner-change proposals/approvals、role definitions/capabilities/assignments、project restrictions、visitor admission；owner 集合版本独立。

- 创建要求 active platform member，无创建限制，creator 首 owner、不冗余 admin；项目邀请 7 天仅接受后建立 membership，不自动授 role。
- owner 加入提案绑定 ownerSetVersion、候选人和全部 current owner 同意；owner 集变化使旧提案失效/重新发起，防旧批准完成新集合。
- 普通 admin 仅可委派的权限及标记 admin-assignable role，不能给自己/同级/owner 授权；owner-only 操作不进普通 roles。
- platform intervention 单独 context/reason/recent-password（适用动作）、owners notification/audit；平台继承只读不要求 intervention。
- MEMBER_VISIBLE/PROJECT_PRIVATE 与 visitor double gate 分开，visibility/admission reduction 即时屏障；archive read-only、platform suspension 独立 override，不批量重写 descendants。
- 删除 30d、cancel/hold；删除根级移除作品/公告/投票/附件/roles/grants，独立 user 不删；唯一 owner 丧失时归档等待治理。

## 9. 作品、公告、投票与附件

### 9.1 共用内容存储

restricted Markdown 用 AST allowlist，拒绝 raw HTML/script/iframe/embed，渲染安全 URL 协议并转义；只关闭前端 HTML 选项或单纯 regex 过滤不足。链接不由服务端抓取/生成预览。

`attachments`/`attachment_refs`/upload staging：文件在应用控制的随机 storage key 下；扩展名/MIME/媒体解析或 UTF-8 文本验证一致；JPEG/PNG/WebP/GIF/PDF/text/Markdown，10 文件/修订（作品 cover 计入）、每个 20 MB、合计 50 MB。文件名不作 path；SVG/HTML/archives/executable/audio/video/macros 拒绝。

流式写隔离 staging、校验并持久化后才可在内容事务引用 READY blob；DB/file system 无跨存储原子提交，采用 staging→ready→referenced 状态、幂等 finalize/孤儿清理。下载从 owning resource 当前 audience/lifecycle 授权，私有流、nosniff/安全 disposition，ID 不是公共访问 token。不公开附件目录，不生成长期公共下载 URL。

### 9.2 作品

`works`（PERSONAL/PROJECT 单一 owner scope、lifecycle/visibility/everPublished）、draft、immutable revisions、attribution requests/active relations、revision attachment refs、deletion requests。

首次 publish 和后续 published content/attachment/attribution 变化原子创建修订。普通 reader 只能 current；unpublish立即隐藏，archive detail仍按当前 audience 可读。个人无协作者 role；项目按当前 capability。署名请求 30d，同 work/principal/type 至多一个 pending，accept 才显示，不授 read/manage；永久账号删除仅最小署名替换。

never-published draft可直接删除；ever-published作品独立删除7d，pending冻结/隐藏，cancel恢复原状态不造revision，hold独立。项目/主体根删除 descendants不追加等待。superseded revisions 2年，文件仅在无其他有效引用时删除。

### 9.3 公告

`announcements`、immutable revisions、pins（scope锁/最多3个）、acknowledgements（principal+revision unique）、history/withdrawal records。

三 scope管理权限，manual publish，priority NORMAL/IMPORTANT/URGENT；ever-published scope不迁移。archive可恢复，WITHDRAWN终态仅公开解释。只有 IMPORTANT/URGENT可要求当前revision确认，revision改变重新确认；通知/page-open不作ack。

past expiry即有效archive，job materialize不续期；取消pin。同scope置顶计数/重排锁串行，防第四条。manager不因管理权读取 superseded/withdrawn body；受审计/调查权限另查。已发布公告无独立删除，parent根删除；历史/撤回内容2年后只留安全最小说明。

### 9.4 投票

`polls`/frozen contracts/options、current ballots、ballot versions/selections、单独 protected voter association、closure results、retention jobs。保护关联与结果表拆分，删除关联能保留去标识 selections/aggregate，普通 DTO/查询不 join 其他人 association。

- OPEN一次冻结 question/options/scope/audience/eligibility/selection/privacy/results/outcome/quorum，无定时publish或typo修改例外；deadline过即有效closed，不能延长已过去期限、不能reopen。
- 提交/replace/withdraw锁 poll及 `(poll,principal)` current slot，检查当前资格/期限，全部 selections原子替换，计数只current。closure同锁固化结果，禁止并发迟到写。
- read 与vote独立；已接受票不因后续失资格撤销。protected自己的当前记录可看，他人需step-up调查；named他人关联仅有效closed后对audience展示，LIVE/AFTER_VOTE只aggregate。
- SURVEY与DECISION分开。DECISION固定approve/reject+optional abstain，single choice，quorum先判；默认approve>reject，higher ratio用整数交叉乘法与冻结比较语义；无approve/reject票则failed。结果不自动执行业务操作。
- superseded/withdrawn票版本closure/cancel后90d；protected最终人票关联有效closed后2年不可逆移除；cancel票2年后删除（事件hold例外）。审计/通知不得把protected selections复制到普通日志破坏保留。

## 10. 通知、审计、删除与恢复

### 10.1 通知和受限证据

in-app `notifications`/recipient delivery唯一事件接收人、状态/seen/期限/偏好；事务outbox分批生成，重试不重复。读取当前通知不能泄露已经失去内容权限的标题/body，深链接仍重新授权。security/lifecycle不可mute，普通提醒可mute。邮件未提供支持契约就记 CHANNEL_UNAVAILABLE，不补发旧消息。

审计按actor/resource/scope/outcome/reason/before-after refs存结构化，成功审计同事务。ordinary denial 90d，management及领域指定 evidence 2年；完整IP最多30d、minimized network/access 90d、安全事件必要证据2年。全文/Token/确认URL/秘密从日志、trace、幂等body剔除。普通server/project audit脱敏，export与restricted investigation分开、近期密码/理由/不可变访问证据，禁止impersonation。

### 10.2 独立删除抑制台账

当前 V3 minimal deleted high-watermark只是本地安全证据，不能承担跨历史备份的全部抑制。推荐受保护、追加式独立台账（独立存储/备份周期，rootType/id/deletedAt/scopeVersion/auditRef/executionId、完整性校验），由内部主机流程写，不给业务管理员编辑权限。

执行流程：锁root重查cancel/hold/deadline→持久进入EXECUTING、永久停止公开读写→将root记录持久追加独立台账并校验→幂等清理rows/files、保留minimal tombstone/audit→确认删除完成。台账写失败保留hidden pending执行，不声称永久删除已完成；恢复先重放已写root，不因DB snapshot较旧撤销独立台账。never-published draft按领域无需抑制root。审计与文件清理可分批作业但 root suppression从开始防暴露。

### 10.3 恢复/发布运行

隔离恢复 DB+附件+必要配置/密钥→检查一致性→重放独立删除根→materialize overdue domain/retention→SSO current-state/epoch/key核验→废旧本地登录/证据→重建投影→验证readiness及代表场景→才开受影响流量。SSO恢复由SSO方执行epoch旋转/签名key步骤，LASLOG不直接修改它。

备份拓扑、频率、RPO/RTO、加密/密钥保管、保留周期需D6定案；DB与blob备份必须有可追溯一致点。推荐Actuator+Micrometer指标、Prometheus/Grafana、结构化受限日志，指标不带高基数subject/name/token。观察SSO查询age/timeout/blocked epoch、outbox/revocation/replay、gateway命令lag/ACK、expired决策、DB/文件容量、retention/restore状态。

发布交付后端/前端/插件兼容版本集、API/permission/schema变更记录、迁移次序、partial maintenance范围与不可逆边界。认证提供者切换走计划proxy restart，旧JAR恢复不能保证已使用UUID语义/存档安全回滚；必要时保持maintenance向前修复。

## 11. 前端页面与接口分组

每域页面与API/数据库同一切片交付，不能所有后端完成后才补交互。浏览器只持session Cookie，无OAuthToken/localStorage密码；Pinia state不是授权。推荐 typed client由审定OpenAPI生成或验证，同源CSRF fetch、no-store session/security views、CSP/referrer-policy。challenge/invitation URL推荐fragment一次取出并replace history，再POST inspect；具体SSO往返秘密保管在D1/D3冻结，避免第三方资源/analytics。

| 页面组 | 核心页面与API族（新路径为提案） |
| --- | --- |
| 身份/入站 | login/logged-out、restricted entry-state、invite inspect/redeem、switch-account、近期密码回跳；`/api/auth` + `/api/v1/entry-state`/`invitations` |
| 自服务 | profile、notification、权限解释、browser/game sessions、Minecraft links/unlink；`/api/v1/me/**`、`minecraft/**` |
| 平台治理 | invitations/visitor grants/membership/admin/suspension、审计/调查、host claim确认页面；`/api/v1/admin/platform/**` |
| 服务器 | 列表/详情/规则、申请/续期/自己权益ban/appeal、review/directgrant/ban/admin/resources/lifecycle；`servers/**`及scope管理API |
| 游戏确认 | mode/exact name/purpose/owner conflict、expiry/disconnect/replacement、无entitlement引导，不用GET确认 |
| 项目 | list/profile/members/invites/owners-consensus/roles/visibility/admission/archive/suspension/deletion/intervention；`projects/**` |
| 内容 | personal/project works、Markdown/attachments/revisions/attribution、三scopeannouncement/poll、ack/ballot/results/privacy |
| 运维视图 | 允许范围的jobs/maintenance/delivery failure/audit；主机工具不变成通用remote恢复API |

所有写操作有pending/成功/版本冲突/不可用/失资格/过期/待执行等明确状态。列表过滤和数量在服务端授权，按钮隐藏仅UX。401普通重新登录、403近期证据跳SSO后明确再提交；409/412刷新并确认，不自动重放。高风险impact页列出真实受影响资源与游戏连接，成功消息区分“事实已撤销”“网关执行待确认”。

## 12. 必须冻结的决策与验证标准

| 待冻结项 | 推荐方向 | 冻结时点 |
| --- | --- | --- |
| 新前端/公共源 | Nuxt4/Vue3/TS静态SPA，同源保路径，实际版本/URI固定 | D1-C/前端基础前 |
| SSO session/replay/revocation/refresh失败 | 上述持久保护+restart失效；公开接口不够则交接新版本 | D1-B runtime前 |
| 非活动扫描/活动SSO预算 | 去重主体、有限并发、以60s公式验容量和故障语义 | D1后续/D3前 |
| 公共ID/cursor/idempotency | UUIDv7、签名context cursor、24h普通回放建议；endpoint override | 首个使用领域前 |
| gateway credential/scope | dedicated opaque secret、digest、owned connection+target mapping | D3基础前 |
| R01–R06兼容路由 | 确定reset/explicit change/request/冲突/存活连接/branch写/生命周期；不能自动选 | D3路由实现前 |
| R02/R03失败重试 | spike后定exact/unknown触发及重开限制；不靠DisconnectEvent猜原因 | D3兼容重试前 |
| R07时限/替换/lease/cache | 保留已定5minchallenge/window；其他由负载/实机测量冻结，禁把示例5s当决策 | D3各临时状态前 |
| R11转服/撤销 | revision floor+本地串行屏障+真实终态ACK+pending operation | D3接线前，D4实机闭合 |
| R13/R14提供者/冲突 | dedicated plugin推荐、early hook最小化、both waiting、单decision owner | D3 spike后 |
| D6拓扑/备份/RPO/RTO | 单实例受保护DB/blob/独立抑制日志，实恢复演练后定指标 | D6上线前 |

### 12.1 分层验收

1. 单元测试验证纯policy/state/time/value，不用镜像实现的测试代替需求。
2. MockMvc验证owning scope、CSRF/错误/披露/DTO、协议例外；fixture身份不算真实OIDC。
3. PostgreSQL Testcontainers验证唯一/锁/并发最终位/回执/崩溃恢复/升级/expiry，跳过DB不能算持久验收。
4. 真实SSO/两个独立浏览器验证Code/PKCE/logout/refresh/re-auth/session isolation/restart/epoch；SSO用固定交付由其负责方启动。
5. 隔离Velocity/Paper/Limbo及真实协议客户端验证1.18.2、UUID-hint、earlyfailure、profilerewrite、全部transfer/fallback、unlink/relink、账号deny一分钟及物理执行ACK。
6. 全域Playwright/页面+API验权限正反例、deadline、冲突、非自动授权和隐私；独立恢复演练验删除根/过期内容/附件/epoch/密钥和运维操作。

最终完成：设计矩阵每个included行为有真实实现、领域数据/事务、页面、权限负例、故障/恢复、审计/保留及可追溯验收；不是JAR可解析、测试总数或mock ALLOW达到某个数字。
