# LASLOG V1 最终实施计划

2026-11-04协调：先读[当前实现状态／待办总表](project-status-and-backlog.md)，再读[并行任务书](session-delivery-plan.md)：第一波A–E、后续业务／运维提示及既有W12–W18硬依赖，含可复制任务、源码／构建隔离与共享集成归属。本文保留原实施依赖基线，下方旧快照不等当前进度；本次盘点不宣称新实现／测试完成。

W09-B当前本地批次：[真实attempt-native证据-pending连接backend及插件HTTP映射](w09-login-attempt-connection-contract.md)，V38／`w09-a1`／47；883 backend-native JUnit及plugin74通过，native-realbackend10模式105runtime断言／TCP0。已交观察close／迟到／登记丢reply清理、server ID-current机器归属及显式expiry-clock-retention，不授人工绑定或target ALLOW。下一真实browser-link-passsession-admission、正向transfer-Paper-provider／生产验收，旧快照仍历史。

当前网关批次[W09-A](w09-gateway-service-credentials-contract.md)／ADR-0033：**V37／`w09-a1`／47；860 JVM-SDK-BFF-host零skip**。真实service身份／单凭据签发／立即轮换撤销、平台近期密码管理／current target scope／事务fence本地交付，前端154unit／5受影响browser／lint-types-static及独立制品隔离通过。属于W09 service前置，不等完整游戏登录绑定准入；下一attempt-outcome-connection持久及插件映射，Paper-browser-pass／正向commit／生产验收仍待完。旧快照保日期。

最新本地验收：[W07-P](w07-business-text-retention-contract.md)／ADR-0032，**V36／w07-p1／46；837 JVM／SDK／BFF／host零失败错误跳过；153unit+148browser**。已确认结束文字两年／精确待办跨服邀请保护、不可逆仅文字守卫／当前表示及独立BUSINESS对账，完整module-POM静态V36制品通过；内容调查分页／生产恢复／真实已注册游戏SSO主机及完整W07／M2仍为所属门槛，下文快照为历史。

- 日期：2026-10-08
- 状态：完整 V1 的可执行实施基线；业务采用现有已确认设计，新技术提案及未决产品项按下述门槛冻结，本文不自动批准部署或未决路由政策。
- 英文对应：[Final Implementation Plan](../v1-final-implementation-plan.md)
- 技术方案：[完整技术实现方案](v1-technical-implementation.md)
- 设计门槛与问题编号：[D0–D6 / R01–R16](v1-design-delivery-plan.md)
- 外部依赖：[SSO 交接](sso-integration-handoff.md)

## 1. 实施目标与当前起点

当前本地验收为[W07-O共享保留／普通日志导出](w07-retention-audit-export-contract.md)，V35／`w07-o1`／46定义：**822 JVM／SDK／BFF／host零失败错误跳过；145unit+145browser**。用户90天信箱终态历史加安全保护、固定共享审计理由清理、独立marker安全lane、root后启动对账，真实旧业务恢复到期及详细审计不复活通过。按用户CSV替代手动保全，仅保留普通元数据／近期密码理由确认／31天1000条4MiB必需证据。完整／module-POM／独立BFF／静态／V35隔离通过。下一其他业务正文来源理由保留、内容／受限调查分页／生产恢复已注册游戏真实SSO主机；完整W07／M2仍开，下文N及更早为历史。

当前本地验收为[W07-N服务器删除抑制](w07-server-deletion-contract.md)，V34／`w07-n1`／45定义：**798 JVM／SDK／BFF／host零失败／错误／跳过及141unit+141browser**。复用PG独立库、原截止hold／密码拆分、受控claim／独立追加／后代真实擦除／最小墓碑及入站必需启动重放已交；含旧取消的真实早期pg_dump恢复不复活root，保其他profile／来源。完整／module-POM／独立BFF／静态／V34检查通过。下一通用按年龄保留／未来内容删除根／生产最新台账整实例恢复／已注册游戏真实SSO-TLS主机，完整W07／M2仍开；下文M及更早为历史。

当前本地验收为[W07-M支持提醒／偏好](w07-whitelist-reminders-contract.md)：V33／`w07-m1`／42定义，**778 JVM／SDK／BFF／host零失败／错误／跳过及137unit+136browser**。用户确认汇总30／7／1天／全局普通静音／只补最近阶段、实际来源公平扫描、原子检查投递及本人版本工作台设置已交。完整／module-POM／独立BFF／静态／V33隔离通过。下一永久删除及独立抑制恢复／保留、内容、已注册游戏／真实SSO-TLS／目标主机；完整W07／M2仍开，下文L及更早为历史。

当前本地验收为[W07-L附加成员邀请](w07-member-invitation-entitlements-contract.md)：V32／`w07-l1`／41定义，753 JVM／SDK／BFF／host零失败／错误／跳过及133unit+132browser。不可变精确server配置须原login近期密码／当前版本／理由确认，拟成员规则展示仅验证邀请用途内，成员／确认／全部独立授予／名额／必需效果原子。旧访客来源保留，历史／已成员重复不再授予升级。完整／module-POM／独立BFF／静态检查通过。下一永久删除／独立抑制保留、提醒偏好内容、已注册游戏／真实SSO-TLS主机，完整W07／M2仍开；下文K及更早为历史。

最新为[W07-K独立权益来源](w07-multiple-entitlements-contract.md)，V31／`w07-k1`／41定义，735 JVM／SDK／BFF／host零失败／错误／跳过及129unit+128browser。用户选择并集／回退而非覆盖；原子时间因子为派生数据，原来源和当前限制仍执行。直接授予新增来源、续期／结束精确记录，复数选择与汇总页面通过。下一成员邀请附加独立MEMBER授予／当前规则确认（签发原login近期密码已确认），再删除抑制保留／提醒内容／游戏／真实验收。下文J及更早为历史，完整W07／M2仍开。

当前本地验收为[W07-J归档／恢复](w07-server-archive-contract.md)：V30／`w07-j1`／41定义，720 JVM／SDK／BFF／host零失败／错误／跳过，125unit+125browser。两方向均仅平台管理员／原login近期密码／理由确认／版本；归档关闭待审初始续期无新冷却，保独立期限记录，恢复仍PAUSED／不复活。归档中封禁解封申诉治理继续。完整／module-POM／独立BFF／静态检查通过，浏览器记录开发服务器观察后最终外参单worker通过。下一所属：永久删除／独立抑制保留、成员邀请权益、提醒内容，再已注册游戏／真实SSO-TLS主机；完整W07／M2仍开。下文I及更早段落为历史。

最新本地验收为[W07-I](w07-visitor-qualification-contract.md)：V29／`w07-i1`／39定义，698 JVM／SDK／BFF／host零失败／错误／跳过及120unit+120browser。真实SERVER owner只开放资格，已交当前初始／续期／审核／直接授予／延长与最后支持到期／撤销hook。用户确认升级保访客来源依赖，最后支持关闭待审访客工作、不新增冷却，不复活旧记录；手动结束先对账并返回真实结果。内容与物理游戏执行独立。下一所属：服务器生命周期、成员邀请附加权益、提醒／保留／内容受众，再已注册游戏／真实SSO-TLS主机；完整W07／M2仍开，下文H为历史。

当前本地验收为[W07-H服务器封禁／本人申诉](w07-ban-appeal-contract.md)：普通443+SDK105+BFF118+host7＝673项零失败／错误／跳过，front116unit+116browser/HTTP。V28/39key新增独立ban/ownappeal/expiry-MOOT/24hreceipt、exactpendinginitial-renewal原子SYSTEM拒绝和current提交／批准／grant-extend限制；create无额外pwd、lift/ACCEPT原login近期pwd，selfconflict不绕，保独立entitlement与跨member历史。record非physicalgameadmission/disconnectACK。下一完整visitorqualification/contentownerhook/serverlifecycle-reminder-game-retention，完整W07/M2及liveSSO-host仍开，旧总数历史。

最终交付一个能实际运营的完整 LASLOG V1：SSO 登录与本地会话、近期密码认证、邀请入站/成员访客/资料、平台治理与主机恢复、服务器/申请/续期/权益/封禁申诉、正版与离线绑定/等待/逐目标游戏准入、项目治理/权限/可见性、作品/附件、公告、投票、站内通知、审计、永久删除/独立抑制/灾备恢复及配套页面。

已经完成的局部能力直接复用：新独立Java21/Boot4.1.1/PostgreSQL工程、已选普通MyBatis基础、公共API工具、V1–V3七字段stateEpoch观测/屏障及V4–V8 W02-A–F保管/会话/refresh/back-channel/已知Token执行、固定`.20261007.1`暂存公开SDK适配。当前证据**普通89＋独立SDK/PG105＝194项零失败/错误/跳过**（168 PG），独立测试须执行`verifySsoSessionAdapters`，暂存类/starter不在基础runtime。插件仍历史17项HTTP/事件证据；runtime调度/打包、真实联调及部分保留/运维待完，D0/D1/W02整体尚未live-complete。

W04→W05A–[H访客邀请快照](w05-scoped-invitation-contract.md)本地396零失败/错误/跳过、340PG+6Linux/front52+50。V17sealed快照原子兑换为独立ownerchecked assignment，重复不续endedgrant。actualownerabsent不可用目录/fakeUUID拒，ownerdoublegate-expiry仅testPGresource。实际domain-game/成员邀请服务器规则/lifecycle-retention/SSO-targethost待，默认拒绝无M1/fixture。

## 2. 唯一工作分解及执行图

[W06-A](w06-sso-security-fence-contract.md)现验V18–V19观测到登录失效、新鲜度/版本上界分离及发起checkpoint：普通238+SDK105+BFF71+host7＝421零skip、364PG+6Linux。可信subjectdeny/issuerepoch结束相关custody-password-boundrecovery，恢复后旧callback不复活；独立containercleanup不延迟token执行。过期响应排序保留，不应用新安全效果。活动/非活动预算调度、共享授权评估、完整deletion/suppression、host恢复与game执行仍后续。前端52+50仍为此前W05-H证据。

[W06-B](w06-sso-reconciliation-contract.md)现交V20持久调度/shared有界rate-concurrency与query-only inactive发现，用户定100active/1000known/24小时目标；449零skip、384PG+6Linux，实际HTTP/PGfixture首次active round16,720ms。必须外部budgetvalidated输入；liveSSO吞吐/registeredgame来源执行/共享授权评估/full lifecycle/host恢复仍所属。B替代旧切片local调度待完，不代表部署验收。

[W06-C](w06-authorization-catalog-contract.md)现交共享release定义/currentplatform source检查与own/admin path解释：本地470零skip、401PG+6Linux/front55+54。19定义保2planned membership及absentresource不可用；CANDIDATE只currentpath，不代完整command；target-version-pwd-confirm-audit仍owningoperation。V1–V20未改，无newrole/cache/migration。actualserver/resource adapter及完整member-owner-scopedrole-service evaluator/cache/lifecycle/liveSSO-TLS-game仍后续，不关闭整体W06/M1。

本计划将已有 D1-A/B/C/D 和 R 编号落实为 W 批次，不重新创建第二份 SSO 缺陷或同功能任务。D0–D6 仍解释设计门槛，本文解释实施产出/顺序/完成证据。

```mermaid
flowchart TD
    W01[W01 按需公共合约/最小共享设施] --> W02[W02 D1-B 会话/持久安全作业]
    W03[W03 前端基础/真实client登记] --> W04[W04 D1-C OIDC/近期密码]
    W02 --> W04
    W04 --> W05[W05 D1-D 邀请/平台/主机恢复]
    W05 --> W06[W06 授权屏障/SSO周期执行]
    W06 --> W07[W07 D2 服务器完整业务]
    W08[W08 D3 路由/早期握手/提供者spike] --> W09[W09 D3真实网关/绑定/准入协议]
    W07 --> W09
    W09 --> W10[W10 插件/Paper/Limbo接线]
    W10 --> W11[W11 D4 首条真实网页/游戏验收]
    W06 --> W12[W12 D5项目治理/可见性]
    W12 --> W14[W14 作品/署名/修订]
    W13[W13 restricted内容/附件存储] --> W14
    W12 --> W15[W15 公告/置顶/确认]
    W13 --> W15
    W07 --> W15
    W12 --> W16[W16 投票/隐私/结果]
    W13 --> W16
    W07 --> W16
    W06 --> W17[W17 全域生命周期/抑制/恢复]
    W14 --> W17
    W15 --> W17
    W16 --> W17
    W11 --> W18[W18 D6 完整V1发布验收]
    W17 --> W18
```

图表示硬依赖。W01 的相关公共设施在第一次使用前完成，不先搭建全套无消费者框架。通知/审计/保留从 W02/W05 开始随各域交付，W17 是全域闭合和恢复验证，不把这些义务留到末尾才补。

W05 先交付平台关系所需的最小权限目录、平台级授权/版本屏障及责任清理事务；W06 将其扩展为通用多 scope 评估和全域调度，不要求 W05 在没有授权的情况下先开放治理。项目/服务器尚未存在时清理参与者为空，W07/W12 增加领域时必须在该批注册完整降级/删除影响处理并验原子性，不能宣称 W05 已处理未实现的领域。独立抑制台账最小写入/重放在第一个永久删除根前交付，W17 才做全域恢复演练。

## 3. 实施批次与完成条件

| 批次 / 原阶段 | 核心产出与范围 | 依赖 | 完成证据 / 当前状态 |
| --- | --- | --- | --- |
| W01 / D0 | 冻结新 API 基线、UUIDv7、签名游标、operation receipts、领域时间/错误；审计/outbox/job 最小基础；锁图/版本规范 | 已有基础；以首消费者需求为界 | 真 DB 并发幂等/过期/游标授权、OpenAPI/严格 JSON/秘密不回放；helpers 已有，其余待完 |
| W02 / D1-B | loginId/process generation、加密session-owned Token、session索引、SDK适配、持久revocation/replay、refresh竞争及崩溃边界 | 固定SSO-01/02/06，必要公开接口缺口经交接 | **W02-A–F存储/暂存适配已验：**普通89＋独立105＝194项零跳过，V8公开sink/已知Token worker/秘密＋回执＋replay＋guard有界维护已验。runtime调度/打包/浏览器、session/refresh历史保留与运维重放待完，历史RT补偿后置；[契约](w02-security-state-contract.md) |
| W03 / D1-C 准备 | ADR-0026 Nuxt静态SPA，页面/会话中间件/typed传输/CSRF证明要求/actual保路径proxy已验，client/public URI/secret待完 | SSO-05负责方登记，用户后置origin | immutable/lint/type/build22单元＋9浏览器/HTTP，CSRF获取/runtime/真实callback待完，无8088复用 |
| W04 / D1-C | A BFF/CSRF/logout/jobs＋B V9/login900秒本地已验 | W02/W03/固定SDK、actualclient-origin后置 | 243/211PG前端27+17，原client/noauto-command；真SSO/双browser/TLS/JWKS/restart待完 |
| W05 / D1-D | A基础invite/B V11host/C V12admin/D V13inbox/E V14access/F V15text/G V16individualscope-owner-expiry/H V17sealed快照-原子兑换 | W01/W04/query |396零skip、340PG+6Linux/front52+50，actualowner-domain-game/成员服务器规则/SSO-targethost/retention待；[A](w05-entry-invitation-contract.md)、[B](w05-host-recovery-contract.md)、[C](w05-administrator-governance-contract.md)、[D](w05-notification-contract.md)、[E](w05-access-governance-contract.md)、[F](w05-profile-contract.md)、[G](w05-visitor-assignment-contract.md)、[H](w05-scoped-invitation-contract.md) |
| W06 / D1-A后续+D2 | 权限catalog/evaluate/explain、scope revision gates/cache、SSO active/inactive预算/调度、session/epoch/lifecycle联动 | W02/W05；活动规模及SSO预算 | A/B/[C目录路径解释](w06-authorization-catalog-contract.md)本地470零skip、401PG+6Linux/front55+54。sharedplatform source/visitorpathproof/currentrevision-privacy-remainingchecks过。完整domain member-owner-role-service评估/cache/liveSSO容量/registeredgame/full lifecycle/host恢复待 |
| W07 / D2 | managed server/rules/admin/resources、完整initial/renewal/directgrant/entitlement/cooldown、ban/appeal、archive/delete、提醒页面 | W05/W06/W01；早期通知审计与删除根基础 | A–[H封禁／本人申诉](w07-ban-appeal-contract.md)已验673零失败／错误／跳过、front116+116；initial-renewal/directgrant-end-extend/cooldown/ban-appeal/immutablehistory/currentbarrier-cleanup通过。完整visitor/serverlifecycle-game/reminder-retention待，不关闭M2 |
| W08 / D3证据 | 固定Velocity/插件库存/earlyfailure/UUID provenance、both waiting hook、same-name/UUID和target rewrite；关闭R01–R07/R13/R14中的相关选择 | 隔离环境；不要求上线完整后端 | [A／B1／B2](w08-gateway-evidence.md)：27 JVM零跳过、17裸代理／三Limbo案例；原登录插件＋Paper26.2-92三直连JoinGame位置UUID、三连续1.18.2经snapshot16→modernPaper→DeluxeHub ConnectOther→本地拒绝留等待各十一检查通过，禁止TCP零。早期冷启动keepalive未解，完整限制／clientVia／协议碰撞／关联提供者产品门槛仍开，W09未启 |
| W09 / D3后端 | 独立服务credential/scope、attempt/registered connection、routing/window/link/challenge/confirmation/offline pass/session、ordered events、admission/commit+invalidation/ACK | W06/W07/W08；R10/R11协议冻结 | PG binding/consumption/relink/retry/target/序列/秘密/转服收缩竞争，真实connectionId；待实现 |
| W10 / D3插件 | 单一coordinator、非阻塞事件、original/final evidence、service APIs、Paper/Limbo waiting、每目标准入/本地屏障/terminal ACK、可靠events | W09+W08支持路线 | 隔离真实proxy/backend，全部initial/command/portal/plugin/fallback、A→B拒绝留A、迟到/断线、无auth bypass；旧listener/JSONclient局部已验 |
| W11 / D4 | 首条SSO→invite→link→offline confirmation→gameplay/transfer全栈与故障恢复验收 | W04–W10 | 真实browser/1.18.2/UUID-bearing/Paper/Limbo及ban/unlink/epoch/deny/ACK证据，所有该路径release问题关闭；待完成 |
| W12 / D5项目 | project create/invite/member/owner consensus/role+delegation/visibility/visitor gate/intervention/archive/suspension/delete与页面 | W05/W06+相关共享设施 | 多owner集合版本/权限负例/成员失效/访客双门/30d根删除/实际页面；待实现 |
| W13 / D5内容基础 | restrictedMarkdown、私有附件staging/校验/reference/download/清理、编辑/上传组件 | W01/W06；最先内容域消费者 | allowlist/10files/20MB/50MB、禁止类型/越权/中断/DB-file一致性/孤儿恢复；待实现 |
| W14 / D5作品 | personal/project work、draft/publish/unpublish/archive/revision、attribution同意、7d删除和历史权限 | W12/W13 | immutable revisions/owner-author区别/30d署名/账号删除/文件引用/retention、完整页面；待实现 |
| W15 / D5公告 | platform/server/project publication/revision/priority/pins/expiry/ack/withdrawal、通知与历史隐私 | W07/W12/W13 | 第四pin竞态、当前revision ack、expiry边界、撤回/旧内容权限/2y清理、完整页面；待实现 |
| W16 / D5投票 | frozen contract、eligibility/currentballot/replace/withdraw、privacy/result/closure/quorum/decision/cancel/archive/retention | W07/W12/W13 | 截止与票竞争、失资格历史保留、named/protected所有隐私负例、exact结果、去关联恢复、完整页面；待实现 |
| W17 / D6基础闭合 | 各域root/retention/job全集、独立suppression ledger、DB+blob一致备份/隔离恢复、SSO epoch与local invalidation、调查/export运维页 | 早期设施持续已交付，W07/W12/W14–W16全集 | 真历史备份不能复活root/过期关联/附件，取消hold/executor/race/crash及双日志可追溯；待完成 |
| W18 / D6最终 | 全V1需求追踪/E2E、性能及故障容量、配置密钥TLS/monitoring/值班runbook、版本兼容矩阵、构建发布/maintenance/生产切换 | W11/W17+全部included领域 | 完整V1验收报告、恢复演练、支持版本集和显式发布决策；未执行 |

### 3.1 每批固定交付顺序

1. **契约冻结：**领域接口/字段/状态图/权限/披露/锁顺序/时间/幂等/审计/通知/保留及页面行为；新政策同步英文/中文/ADR/matrix。
2. **数据与应用：**追加 Flyway、repositories/领域policy/显式transaction、owning-service授权，不能先留allow-all接口。
3. **接口与可靠作业：**controller/SDK adapter/outbox/expiry/执行回执/恢复路径，明确pending和不可用。
4. **页面：**状态加载、明确确认、版本冲突、deadline、拒绝/故障/执行待确认、无自动高风险重试。
5. **验收：**纯逻辑/MockMvc/真实DB/必要外部及页面场景，报告executed/failed/skipped和证据范围。
6. **回写：**实施状态、API/schema说明、用户/运维配置、英文/中文文档和下一批未决依赖。完成前不把fixture当live功能。

## 4. 里程碑与推进方式

| 里程碑 | 完成范围 | 用户可用结果 | 不计入的后续工作 |
| --- | --- | --- | --- |
| M0 当前 | 已有foundation/D1-A/W02-A/B内部存储/固定SDK消费 | 可构建基础、账号观测与内部加密安全状态 | 登录、业务、游戏尚未可用 |
| M1 身份/入站平台 | W01相关、W02–W06 | 真实登录/十五分钟、邀请/资料/访客成员、平台admin/recovery、通知/audit最小链路 | 游戏/完整内容未完成 |
| M2 服务器完整业务 | W07 | 规则/申请续期/直接授予/封禁申诉/历史及server治理页面 | 新网关尚未可用 |
| M3 首条网页/游戏链路 | W08–W11 | 支持客户端/两等待后端、绑定/每offline连接确认/逐目标准入/撤销 | 项目/作品/公告/投票仍必须交付 |
| M4 完整业务 | W12–W16+相应生命周期 | 所有V1内容与治理页面/API/权限、隐私、通知 | 全面灾备/发布演练尚未关闭 |
| M5 完整 V1 可发布 | W17/W18全部门槛 | 全域可运营、可恢复、可观测、可追溯发布包 | 只有显式发布后才记部署完成 |

推荐先把 W02 做成一个可独立验收的开发批次；随后 W03/W04，而不是立即把 starter 加入 runtime 并放开全部路由。前端与所属领域同行；D3 spike 可在等待 client 输入期间独立进行。W12–W16可在M1/公共授权稳定后并行开发，但其server-scope依赖需W07，不因此提前声明M4。

单开发者推荐次序：**W01 中 W02 所需部分→W02→W03→W04→W05→W06→W07→W08→W09→W10→W11→W12→W13→W14→W15→W16→W17→W18**。后续 W01 能力在各批首次需要前补齐，不先做没有消费者的全部公共框架。有多名实际开发者时可拆成backend/domain、frontend、gateway/runtime三条工作流，仍以同批冻结契约共享，不因并行省略集成验收。

### 4.1 工期管理

用户按 [ADR-0025](adr/0025-use-plain-mybatis-for-domain-persistence.md) 选择普通 MyBatis。历史构建由基础 53 项推进至 W02-A 71 项、W02-B 88 项；下文最新 W02-C–F 为 194 项。新持久化遵循[持久化契约](persistence-contract.md)，D1-A JdbcClient 保留。[ADR-0026](adr/0026-use-nuxt-static-spa-with-spring-bff.md) 现已选择 Nuxt 静态 SPA，[W03 本地基础](w03-frontend-foundation-contract.md)已验，实际登记仍待完成。

候选对照仍为tools中的[33项零跳过](research/persistence-candidate-validation-2026-10-09.md)；普通MyBatis基础已进入实际后端，但领域schema/mapper/SQL计划/scope负例/可靠安全作业/真实验收仍属对应W批次。不重新建立选型待办，也不因本基础接入宣称W01/W02全部完成。

排期以批次交付和gate驱动；当前未提供实际人数/投入/固定截止日期，因此不把日历日期写成承诺。先执行 W02 和 W08 这两个高不确定性样本，记录实际工作量，再为剩余批次估算。

预算应分别包含：领域契约/迁移和事务、页面/权限负例、真实SSO/游戏联调、故障与恢复修复；不能只按controller数量算完成。每批最好形成可回归的小变更集，每个里程碑冻结支持版本；新SDK输入/协议破坏性变更触发关联批次重新验证，不把另一工程全部测试算作本工程工期节省。

## 5. 实施前必须关闭的输入

| 输入/问题 | 负责方 | 最晚门槛 | 处理方式 |
| --- | --- | --- | --- |
| W02 Token/replay/revocation/refresh适配接口 | LASLOG评估公开SPI；余下必要缺口交SSO方 | W04 runtime前 | 固定SDK适配测试、本地拒绝、已知Token持久重试；用户在[SSO-02 §3.2](sso-integration-handoff.md#32-sso-02验收细化刷新结果丢失)接受丢失结果远端遗留，历史RT补偿后置，不要求当前交付 |
| 实际LASLOG client/publicorigin/callback/back-channel | LASLOG定拓扑、SSO方登记 | W03/W04 | 记录精确URI/scopes/audience/query资格/secret配置名，无secret正文 |
| activity count/SSO预算/inactive对账目标 | LASLOG与SSO query预算核对 | W06/W09 | 用户定100active/1000known/24h inactive；W06-B显式预算/localHTTP-PG时限/rate429-fault-backlog已验。独立liveSSO支持吞吐及registeredgame执行仍须验证物理60秒 |
| R01 route reset/switch/request/owner conflict | 产品确认，LASLOG记录 | W08→W09路由 | 影响case variants但不影响UUID_HINT或转移links/saves |
| R02/R03 earlyfailure/reopening | runtime spike+产品确认 | W08→W09重试 | exact/unknown/error不同，duplicate不续期 |
| R04–R06 route生命周期/存活连接/branch写 | 产品确认+事务方案 | W08→W09绑定 | 旧链接/新generation与branch隔离，不能默许设计提案 |
| R07 TTL/lease/cache/rate/replacement | 开发测量及合约核验 | W09临时state前 | 已定5min保持；其余给明确参数范围/理由和expiry测试 |
| R10 service scopes/跨后端登记 | LASLOG及插件 | W09鉴权前 | 统一gateway身份、每target授权、connection所有权；与matrix一致 |
| R11 revocation/native transfer ACK | LASLOG+插件runtime | W09协议/W10–W11证明 | 无terminal ACK不称执行成功，pending明确，失败不恢复旧authority |
| R13/R14 provider/earlyhook/插件碰撞 | runtime spike | W08→W10 | 固定build与库存，bothwaiting、no unverified displacement、actual final target |
| D6 domain/TLS/JDK/DB/blob/ledger/backup RPO-RTO/on-call | 运维/用户 | W17/W18 | 隔离演练、量化目标和支持配置，部署另行明确授权 |

未决输入阻断对应实现，并不阻断无关页面/纯领域开发。首次需要新政策时集中确认，保留原R编号，避免边编码边默认接受示例参数。

## 6. 跨领域验收矩阵

| 设计要求 | 实现批次 | 必须留下的证据 |
| --- | --- | --- |
| 不可变身份/无自动入站 | W04/W05 | 真实Code身份、未入站session无业务、invite显式兑换 |
| 无MFA/十五分钟同会话 | W04/W05 | 两browser不可复用、900s边界、refresh不续期、旧callback失败、用户再次提交 |
| 重启结束浏览器登录但安全作业保留 | W02/W04 | oldCookie/callback失效、持久replay/job恢复、已退出不重新登录 |
| 七字段epoch/旧响应屏障 | 已有D1-A+W06/W17 | 固定契约、低版本new epoch、old请求/retired拒绝、local证据清理、真实协调恢复 |
| 权限增加/收缩不对称 | W06+各领域 | <=1min grant，success后的新请求拒旧权，期限不靠job，sensitive权威重查 |
| SSO拒绝一分钟与故障政策 | W06/W10/W11 | idlegame调度/实际execute、confirmeddeny持久指令、不可达pending和告警，不因纯依赖故障踢A |
| 访客双门/成员降级 | W05/W07/W12–W16 | 所有四组合/read-vote分开、atomic责任cleanup、grant不复活旧whitelist |
| 白名单独立权益/ban/appeal | W07/W11 | 应用UUID非必填、terminal race、renewafterexpiry新记录、ban不删权益、selfconflict |
| 正版离线/UUID-first/精确名字 | W08–W11 | 真officialauth、forgedhint失败、Steve/steve独立UUID与共享route、1.18.2compatibility |
| 每新offline连接owner确认 | W09–W11 | firstclaim唯一、wrongowner不披露、newconnection旧credential不可复用、同连接换服仍targetcheck |
| 所有转服与撤销竞态 | W09–W11 | selectedtarget重写/portal/fallback、concurrent sequence、native transfer barrier/physicalACK |
| 项目委派/owner共识/intervention | W12 | 无owner-onlygrant、不能自role、ownerSetrace、继承read不等于代执行 |
| 作品/修订/署名/附件 | W13/W14 | immutable历史、read/manage/attribution分开、filelimits、owner/root删除 |
| 公告/确认/withdrawal | W15 | pin上限竞态、revisionack、expire不续命、management不能看restricted旧body |
| 投票资格/隐私/结果 | W16 | currentballot原子、deadlineclosure、hiddenaggregate/named/protected负例、quorum和精确比例 |
| 通知/审计/保留 | 每批+W17 | 业务提交不依赖notify、email unavailable、秘密不log、30d/90d/2y和incidenthold |
| 独立删除抑制/恢复 | W17/W18 | 真实历史DB+blob、独立root、过期关联不复活、SSOcurrent/epoch/newkeys、恢复耗时缺陷 |

## 7. 每个里程碑的统一 Definition of Done

- 文档与API/schema/页面所描述一致，新增/修改领域规则中英/ADR/matrix同步，已实现状态与待实现项分开。
- 无未授权scope越界、角色升级、owner/visitor/protectedballot例外泄漏；backend判定而非前端按钮。
- migrations从clean DB和上一可用状态升级通过，实际PG竞争/失败/rollback/restart验收，报告skipped。
- 截止、expiry、generation、secret replay、幂等、通知/audit/retention及恢复有对应场景；无凭空TTL允许访问。
- UI覆盖deadline/deny/conflict/dependency/pending，涉及SSO或game必须真实外部集成，fixture只作局部证明。
- 给出运行配置与锁定输入、测试命令/报告、故障/恢复行为和未完成外部执行；不在源码提交workstation路径/secret。
- 正常build或tests通过不自动启动生产/提交Git/切换proxy；实际部署状态由显式执行与验收更新。

## 8. 最终发布顺序与完成判据

1. 全部included领域追踪到已通过的页面/API/数据/权限/事务/通知/审计/保留验收；M3不能替代M4/M5。
2. 固定backend/frontend/SSO输入/plugin/Velocity/Paper/Limbo/保留插件的兼容集合和checksum；对不兼容API/schema/permission变更设置partialmaintenance。
3. 在隔离环境演练DB迁移、DB+blob恢复、独立删除抑制、SSOepoch/签名key联动、本地session作废、作业积压/网关重连和权限传播。
4. 配置真实域名TLS/secretkey/独立备份/monitoring/alerts/责任人，记录capacity、querybudget、RPO/RTO以及无法保证的不可达执行情形。
5. 明确发布决策后，计划maintenance→执行迁移/启LASLOG→proxy单提供者restart→验证forwarding/realadmission→开对应业务流量。
6. 不可逆迁移/已经使用的新UUID或save语义后，失败保持maintenance并修复向前；不要仅换回旧JAR宣称业务/存档已安全回滚。
7. 留下完整版本、迁移、E2E/恢复报告、部署时间与结果，才标记完整V1已交付/部署。

## 9. 下一批：W02 的具体清单

W04-A现取代下文runtime打包/调度待完表述，仅显式本地切片；编号W02为历史边界，最新214/W04-B见W04契约，登记/真实/历史/运维待完。

W02-A–F存储/暂存适配按[安全状态契约](w02-security-state-contract.md)已验：普通89＋独立SDK105＝194项零跳过，初始/生命周期、HTTP refresh、V7 back-channel及V8已知Token sink/worker/维护通过本地验收。下一W03前端/origin/client准备，再W04 runtime打包/调度/证据/真实浏览器；余下历史保留/运维契约在首次依赖使用前补齐，历史RT补偿仍后置。

1. **W02-C暂存initial-client已完：**固定SDK自定义Bean、初始会话/client原子接受、元数据、ID轮换、idle/absolute到期、销毁/退出及旧binding/故障恢复通过22 PG；保留代码供后续runtime打包，不重复切片。
2. **W02-D暂存refresh已完：**公开Bean/filter用有限HTTP/Spring响应SPI接V5–V6，稳定login单飞、intent提交后发送、CAS/迟到结果及不确定/故障/重启恢复通过22 HTTP/PG；runtime OIDC/返回ID Token处理及最终错误策略仍归W04。
3. **W02-E暂存持久back-channel状态已完：**V7作用域sid屏障/index、原子end/已知作业、digest冲突绑定、独立提交replay租约/回执、重试/旧owner/锁等待/重启/物理容器失败通过25 PG，含SDK controller本地RS256验证。最终callback TTL/屏障期限、部署路由/JWKS/浏览器及自动清理仍按所属后续完成。
4. **W02-F暂存已知Token sink/worker已完：**V8原client/来源绑定、HMAC去重、lease/HTTP/重试/终态/秘密/回执及有界replay/guard清理通过36 HTTP/PG。显式tick已验，不是runtime调度/监控；未提供管理死信重执行或session/refresh历史purge，对应政策在依赖发布/运维门槛前完成。保留已知Token200与UNCERTAIN-family区别，不改V1–V8。
5. 执行有意义的固定SDK/MockMvc/真实PG验收：隔离、刷新/退出竞争、replay失败/重试、lease崩溃恢复、重启作业续跑及秘密不泄露；浏览器/OIDC验收归W04。
6. **W03 本地基础已验：**用户选定 Nuxt 静态 SPA，immutable 安装、lint、typecheck、静态 build 及 **22 单元＋9 浏览器/HTTP 项**通过，包含实际 proxy 和生成静态深链接。用户后置联调地址，独立 SSO-05 client 的 origin/callback/logout、可达 HTTPS back-channel、部署版本、scopes/query 资格和外部 secret 配置仍待完成。Discovery 不证明登记，工作站 loopback 不是远端 receiver。W04 接 CSRF 获取/轮换、error/安全返回、runtime chain/logout、十五分钟证据、有界 worker 调度和真实浏览器；W05 入站/恢复、W06 授权，历史 RT 补偿仍后置。
