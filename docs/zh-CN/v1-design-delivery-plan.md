# LAS LOG V1 设计与交付计划

2026-11-04当前分工：[实现状态／待办总表](project-status-and-backlog.md)区分实际本地交付、部分UI、缺失域和真人／发布门槛。[并行任务书](session-delivery-plan.md)扩为第一波A–E（含时间可靠性）、后续F–R子任务提示、共享文件／迁移／端口归属及启动门槛。未启动实现session；已确认时间恢复方向尚未实现，自动政策仍过门槛。运行恢复证据见[本地验收指南](local-vc-management-test.md#安全时钟事件2026-11-04)。

2026-11-03[网关端点发现／绑定](gateway-endpoints-contract.md)，V45／ADR0038：正常插件自动对账VC目标，平台绑定派生业务scope及逐name／version准入，无本地UUID映射。空网关登记／绑定UI已交。当前完整后端686／选定EntryBff107／插件109／前端166unit＋171browser通过；七个正常入口native／Limbo／Paper场景含held／active端点解绑。生产provider／现代协议／真实账号及恢复边界仍归既有契约。

W09-J2026-10-30：[正常插件配置入口](w09-configured-plugin-entry-contract.md)，仍V43／47。main入口读严格显式配置并持有client／worker／journal／启动回退／关闭，P adapter独立制品并校实际加载hash，旧listener不注册。插件105／配置5／64及当前到期6／89＋转服18／184＋恢复4／38全零失败／错误／跳过。下一受支持provider分发／现代UUID来源及版本／真实SSO-client验收／active SSO freshness／恢复；正常入口不再fixture-only，仍无生产激活或provider-ready宣称。

W09-I2026-10-30：[调度在线到期](w09-natural-expiry-contract.md)，仍V43／47。独立owner interval／batch及真实native6／89验证权益／访客自然最后来源关闭、重叠、短暂失联pending／恢复和batch1积压。共享转服18／184新重跑，两个隔离JUnit零失败／错误／跳过。保留681普通／108选定BFF的build检查为UP-TO-DATE，不算新执行。fixture4s期限曾在10s预算冷转服中到期，现原始12s／15s期限要求先建立gameplay。持续连通39–202ms本地观测不等生产SLA；下一完整active SSO freshness／provider-真实账号／恢复／prodbootstrap边界保留。

2026-10-29依赖澄清：用户要求Velocity插件不增加独立外部依赖，仍仅LASLOG HTTP＋自身本地关闭日志。独立在线后端gateway checkpoint存储只是未选择／未实现建议，不新增为已接受发布依赖。恢复最新性仍属开放的隔离备份／WAL核对与恢复演练边界；本澄清未交自动识别整库回退。可继续ADR-0037下独立的online／natural-expiry工作，不为插件增加service／database连接。

W09-H2026-10-29：[已观察关闭持久／失联](w09-native-closure-recovery-contract.md)，V43／47本地已验。普通678／选定BFF104／插件100／四nativeJUnit零失败／错误／跳过，新增4／38含3次proxy强杀／captured-unsent／已提交丢回复／未捕获pending／outage；当前18／184transfer+6／68确认+B10／105通过。ADR-0037用户选择失联保既有gameplay、拒新入服／转服、无有限失联物理撤权deadline。下一restore latestness／provider支持capture／完整online-naturalexpiry调度／真实账号／prodbootstrap，重启或businessEND不造close。

W09-G2026-10-29：[全来源状态及active物理矩阵](w09-game-reduction-reporting-contract.md)，V42／47本地完成。普通675／选定BFF104／前端163unit+40受影响browser／三个native任务零失败／错误／跳过；18／184转服含ban／archive／demote／suspend／scope／link／visitor／SSO active关闭。owner归属跨retention，人类累计状态与operation receipt分开，保留gateway scope不再假缩权。下一持久proxy capture／crash／重启、restore latestness、active freshness／expiry时限及provider／真实账号，不启生产。

W09-F2026-10-29：[持久执行](w09-gateway-execution-command-contract.md)／ADR-0036，V41／47本地验证。后端672／选定BFF95／插件91／前端160unit+16受影响browser和三个native任务零失败／错误／跳过；转服10／96阻止迟到旧ALLOW、物理关闭affected active、恢复丢ACK。权益remove／surrender202／pending／status且稳定ETag，重授不清owner floor。下一全来源mutation报告／物理覆盖、proxy crash持久／latestness、active freshness／expiry及provider／真实账号／恢复门槛；未送达仍pending，不标生产ready。下文E保历史缺口证据。

W09-E（2026-10-28）：[正向native／Limbo／Paper执行](w09-positive-paper-transfer-contract.md)已验真实ALLOW→客户端可用Paper到达、转发身份／owner permit、本地timeout fence及失败／supersede／close／expiry。插件83；transfer8／73＋confirmation6／68＋B10／105各独立JUnit零失败／错误／跳过。R11**未关闭**：真实持有ALLOW／source减少／原重放409／迟到交付→Paper复现远端commit缺口，aggregate明确productionReadyfalse。下一持久revision-floor／执行命令或reservation、mutation pending／ACK及物理终态，不能用TTL／query替代。仍V40／47，无生产入口／provider发布。

W09-D（2026-10-28）：[当前逐目标直接准入](w09-direct-minecraft-admission-contract.md)／ADR-0035按用户确认取消独立Join Pass。确认连接即离线会话；main HTTP／PG V40／当前策略／有序幂等／期限／root保留及插件直接client／协调器已实现。普通658含22准入、选定BFF93、插件80、两个真实native JUnit任务均零失败／错误／跳过。browser-native6／68含真实无白名单DENY，B10／105重跑。下一正向native／Paper到达及R11物理commit／缩权，再liveness／provider／恢复／真实账号，无生产激活；此前C／B下一pass说明已替代。

W09-C 集成补充（2026-10-28）：[§4真实浏览器／native闭环](w09-minecraft-browser-confirmation-contract.md#4-真实-native--浏览器--确认状态闭环2026-10-28)通过6场景／64条具名 runtime 检查及实际 browser／PostgreSQL 核验；插件78、前端157unit／5项生成页面 browser、lint／types／static通过。W09-B native10／105已用当前制品重跑。同标签页新 fragment／迟到 inspect 缺陷有两项红→绿回归。仍 V39／目录47。下一 offline session／pass、当前目标准入与正向转服；真实 SSO／正版账号、Paper／provider及生产入口仍后续。下文后端636／BFF93为既有本地验证，不另算本次计数。

W09-C 本地加固（2026-10-27）：[身份确认边界](w09-minecraft-browser-confirmation-contract.md)，V39／`w09-a1`／47。已验当前 SSO 保护的已绑定 PREMIUM 确认、已确认读取／登记重放及最终 SQL 到期回滚；OFFLINE 和缺 legacy 路由仍须明确 owner 确认。完整普通636＋选定 EntryBff93零失败／错误／跳过（专项43已含636）。下一完整插件／浏览器投递、offline session／pass及逐目标服准入；重试窗口／provider／生产验收分开。下文历史 B 不代表当前确认子集。

W09-B（2026-10-27）：[真实login attempt-native证据-pending连接](w09-login-attempt-connection-contract.md)，**V38／`w09-a1`／47**。实际HTTP-MyBatis-PG server ID／routing-evidence／登记-read-end及插件main HTTPadapter已实现，physical-handle墓碑处理close先create／commit登记丢reply，不adopt重连；显式maintenance-clock-nonreuse／90d详细保留已验。615normal＋105SDK＋155BFF＋7host＋1native＝883零skip，plugin74单列；native-realbackend10模式105runtime断言及旧P15／210重跑。下一identity-link／browser challenge-confirmation／pass-session／current admission，再正向commit-Paper-provider；R02-R03-R06写route／生产期限恢复仍分开。下文A-W08为当期证据。

W09-A（2026-10-27）：[真实网关服务凭据](w09-gateway-service-credentials-contract.md)／[ADR-0033](adr/0033-use-laslog-managed-single-gateway-credentials.md)，**V37／`w09-a1`／47**。用户选择每gateway独立随机单key／更换立即停旧，已具真实管理-service HTTP chain、PG scope-receipt／current-generation fence／必需audit／root-purge及retention集成。860 JVM-SDK-BFF-host零skip，前端154unit／5受影响browser及lint-types-static通过。R10 credential机制及本地scope边界已交付，真实TLS／分发恢复及未来game-record归属仍须验。下一为attempt-outcome-connection持久及插件真实`LoginBackend`映射，browser-pass-admission／Paper／正向commit及未决route政策仍有门槛。下文W08-W07保当期范围。

W08-P（2026-10-26）：[§21](w08-gateway-evidence.md)通过隔离native adapter及正式登记后的原件Limbo运行未改[main core](minecraft-login-coordinator-contract.md)。15真实代理模式／210断言通过：物理close先fence held service，迟到旧登记不挂重连，确认后target拒绝保waiting／TCP0。backend仍明确进程内port。下一为真实认证backend／browser／pass-session／durable-end映射、Paper／完整waiting与正向native commit-provider验收；R02／R03／R06／R07／R10／R11／R12及W09门槛仍在。O41新增／完整67 core测试为既有证据，不新增P计数。

W08-N（2026-10-25）：[§19](w08-gateway-evidence.md)在未改K上独立于L不可变history验recent observation／producer CAS，10模式／63断言涵盖replay不续、seq／expiry／inactive／close／collector restart、真实proxy kill、新producer及in-flight旧请求fence／当前鉴权。owner-loop证据表明失去远端观察不等于物理断线。单selected producer／过期不可逆／1500ms lease仅实验，非多proxy接管／踢人政策。下一是consumer前capture／loss归属及R07／R10／R11／R12 service-association-live审查，不启W09或决定R02／R03。

W08-M（2026-10-25）：[§18](w08-gateway-evidence.md)在未改K／L补scratch强制落盘client journal／独立历史恢复，11模式／103断言、五次真实强杀、writer独占、I/O前原operation、默认只读／显式原操作重交、已知close恢复、损坏改绑检查通过，不恢复native权。consumer上游缺事实仍不能恢复，未交付断电latestness／生产保护retention／aggregate恢复预算。下一为native capture／live归属及R07／R10／R11／R12真实service-attempt-connection持久契约审查，W09／R02／R03门槛分开。

W08-L（2026-10-25）：[§17](w08-gateway-evidence.md)交付fixture-only HTTP native事实桥与scratch持久collector，复用K，10模式／96断言通过。实测commit丢响应／restart、精确冲突并发重放、当前认证归属、有序terminal事实及只读对账。[投递建议](minecraft-native-fact-delivery-proposal.md)记ID／ACK归属分层及丢close／记录不等于live、内存client恢复缺口。下一为持久提交恢复、真实attempt／connection映射和R10／R07／R11／R12 service-live-commit／persistence契约；SQLite／fixture token／namespace不是生产选择，R02／R03／提供者／W09门槛保留。

W08-K（2026-10-25）：[§16](w08-gateway-evidence.md)实现已测实验必需local consumer：单配置plugin owner／封存登记／精确receipt键／有界调用-future-broadcast／native commit前本连接确认。最终共用LoginEvent返回边界修复初始Auth-only等待被Limbo绕过的真实回归。记录18模式＋overflow、普通39、原Limbo两顺序14／30、上游225通过／四Linux skip，hung不假报drain。下一工作是native→LASLOG归属adapter契约：真实service／connection身份、幂等事实提交、不确定HTTP／crash恢复及当前准入。K不交付远端／持久／业务ACK，不授权W09／R02／R03／提供者启用。

W08-J（2026-10-25）：[§15](w08-gateway-evidence.md)以boolean track结果及packet handler立即return，修复PreLogin前native admission。严格H对照在无queue混杂下失败；J容量／failure latch的online／offline控制通过，已有128／复用保留。独立完整Java源编225通过／四Linux-only跳过，普通39、Limbo两顺序14／30、生命周期11／11／12／15通过。J proxy／delta另有本地review，H v3冻结不变。下一工作是显式必需consumer成功失败／ACK归属；吞listener异常／迟到副作用仍只是观测未修。提供者／平台service／R02／R03／W09门槛仍开。

W08-I（2026-10-25）：[§14](w08-gateway-evidence.md)在H精确制品补实际observer异常／迟到副作用／128追踪控制，11／11／12／15边界检查通过，TCP0／drained。两未修缺口已有实证：Velocity吞listener／continuation错误而native future正常，track拒绝仍发PreLogin。timeout不取消副作用，但迟到完成不清latch；隔离后容量／复用无queue失败。下一技术工作为显式必需consumer成功失败与early native admission abort，须窄审契约；future完成不是业务ACK。提供者／安全平台／service及R02／R03仍开，不启W09／domain。

W08-H（2026-10-24）：[§13](w08-gateway-evidence.md)交付实验v3审查包／独立clean还原，含全部12 native修改新增，proxy／observer与G精确同摘要，492输入／七结果锁／三API契约匹配。独立runtime39组及13不兼容输入检查通过；匹配G的`--write-locks`模式解决两resource真实失配，不放宽制品校验。仅补审查／还原封装，不代表受支持上游SPI／发行许可或完整W08接受。后续仍须有效账号／安全生命周期／平台提供者兼容；R02／R03及真实service须显式决定，不启W09。

W08-G（2026-10-24）：[§12](w08-gateway-evidence.md)完整固定snapshot16 API／native-Java／proxy源编，两个全量task rebuild本地hash一致。上游225通过／4 Linux-only skip／零失败，bare39组、secure-profile／真实timeout8、原Limbo两顺序14／30、fault各10通过。wrong-name／null200真实red后，G有实际实验验证行为变更。共享库／有效签名账号／全部service兼容／恢复／受支持SPI及R02／R03／提供者仍开，不启domain／W09权限schema运行。

W08-F：[§11](w08-gateway-evidence.md)七源码overlay新增有界本地event future完成／早期连接关服及Login后native登记身份完整性。普通／慢bare32组、原Limbo两顺序各14客户端／30检查、timeout／overflow各10检查通过，真实后端TCP0。loss明确且拒新track／登记，不撤销或重放in-flight副作用。完整源码、导出／crash恢复、secure-profile／invalid200／多版本、受支持ABI／提供者及R02／R03仍开，不启W09或领域／权限变更。

W08-E：[§10](w08-gateway-evidence.md)以固定SHA六源码文件构建snapshot16 overlay，非完整源码／release构建或受支持提供者。裸31组、原Limbo／Rememberme两顺序各11客户端／27检查通过；native handle／原证据跨profile替换，本地同输入重编摘要相同。关服缺close交付，下一技术工作仍须有界队列／drain／loss恢复、完整源码构建及身份完整性强制。native SPI与R02／R03接受分开，不启W09／API／schema／权限。

W08-D（2026-10-23）：[§9](w08-gateway-evidence.md)新增八项早期结果差分，固定裸16／22各29检查；429／503／传输／body／crypto／请求中关闭仍public unknown，hold200／204在关闭后完成且未复活。[接管§5.1](minecraft-authentication-takeover.md)比较提供者并建议窄native不可变handle／结果／关闭契约。下一技术原型优先native事实暴露，不是已选／已部署hook或提供者。R02的unknown关闭与仅204规则、R03重开仍须产品选择；D不启W09，不改V36／w07-p1／46。

W08-C（2026-10-23）：[§8](w08-gateway-evidence.md)固定版本下有条件public profile引用→确切Player桥梁已验：裸16／22各21检查、原LimboAPI／Rememberme默认／pre-Limbo顺序各11客户端／22检查、普通26 JVM通过及此前未改六ref测试。同名同UUID attempt保持不同，到期及首次关联前未知clone均不猜。受支持不可变handle／Player前精确结果／提供者完整矩阵仍开，不启W09。B3另记录Paper心跳交接机制，非生产修复。

W08-B2：[§7](w08-gateway-evidence.md)原登录栈／Paper26.2-92，三直连JoinGame位置可选UUID及三连续1.18.2 snapshot16／modernPaper／DeluxeHub目标拒绝保等待，每报告十一检查、禁止TCP零。既有27 JVM／offline通过；冷启动keepalive观测及原证据关联／精确结果／全矩阵／提供者产品选择仍开，不启W09。

W08-B1（2026-10-22）：[证据§5](w08-gateway-evidence.md)固定实际LimboAPI013034d／Rememberme摘要及截图代理snapshot16／Paper26.2-92。普通21＋原二进制六测试零跳过，同17裸代理案例在16／22各过，三Limbo1.18.2场景／十检查通过；小隔离组合进入提示释放后Login拒绝，重发profile换delegate已实证。完整等待限制／Paper／其他协议／提供者关联／真客户端及产品选择仍开，W09未启。

W08-A（2026-10-21）：[隔离网关证据](w08-gateway-evidence.md)固定Velocity4.1.0 build22，21插件JUnit零跳过及17合成实机场景通过。public close不能区分早期204／500／abort／reset；观测到期可早于迟到完成，Login Player不保原Inbound对象identity。证据供R02／R13／R14，不关闭产品选择；完整W08／部署库存／两等待／真实客户端／碰撞最终目标仍开，不启用W09。

最新本地D2（2026-10-21）：[W07-P](w07-business-text-retention-contract.md)／ADR-0032，**V36／w07-p1／46；837 JVM／SDK／BFF／host零失败错误跳过；153unit+148browser**。结束待办+两年业务文字／不可变事实／当前强表示／恢复文字对账已交，完整module-POM静态V36隔离已验；内容调查分页／生产恢复／真实已注册游戏SSO主机及完整W07／M2仍开，下文release为历史。

- 日期：2026-10-01
- 最近评审：2026-10-08，固定 SSO 开发输入及限定 epoch 的 D1-A 消费端验证
- 状态：SSO/D1 合并任务安排已接受；其他阶段建议及未决产品选择仍待评审
- 入口：[需求索引](README.md)
- 英文源文档：[Design and Delivery Plan](../v1-design-delivery-plan.md)
- 完整工程方案：[V1 技术实现方案](v1-technical-implementation.md)
- 实施批次/里程碑：[最终实施计划](v1-final-implementation-plan.md)，W01–W18 / M1–M5；本文保留 D0–D6 门槛和原 R01–R16 问题。

## 目的与当前位置

当前本地D2为[W07-O共享保留／普通日志导出](w07-retention-audit-export-contract.md)（2026-10-21），V35／`w07-o1`／46定义：**561+105+149+7＝822零失败错误跳过；145unit+145browser**。已确认投递通知／终态90天加依赖、有界共享安全清理／root后启动；导出替代手动保全，仅保留期普通元数据CSV／近期密码必需证据。真实旧业务恢复到期／时钟倒退／不复活旧审计，完整module-POM／静态／V35隔离通过。其他owner正文保留／内容调查分页／生产恢复游戏真实SSO主机及完整W07／M2仍为门槛，下文N及更早为历史。

当前本地D2为[W07-N服务器删除独立抑制](w07-server-deletion-contract.md)（2026-10-21），V34／`w07-n1`／45定义：**542+105+144+7＝798零失败／错误／跳过；141unit+141browser**。用户确认同PG服务独立库、原截止hold／保护操作密码拆分；真实不可逆claim／独立append／root purge／墓碑和入站必需启动重放／私有版本历史页面已验。真实旧业务pg_dump恢复保其他范围而不复活已删root，完整／module-POM／静态／V34通过。通用保留／生产台账新鲜度整实例恢复／内容已注册游戏真实SSO主机及完整W07／M2仍为门槛，下文M及更早为历史。

当前本地D2为[W07-M白名单提醒／偏好](w07-whitelist-reminders-contract.md)（2026-10-20），V33／`w07-m1`／42定义：**528+105+138+7＝778零失败／错误／跳过；137unit+136browser**。已确认并集30／7／1天／全局普通静音／仅补最近阶段通过当前检查原子本地投递、公平有限扫描、本人版本设置交付；安全生命周期不可静音。完整／module-POM／独立BFF／静态／V33隔离通过。删除独立抑制保留／内容／已注册游戏真实SSO-TLS主机及完整W07／M2仍为所属门槛，下文L及更早为历史。

当前本地D2为[W07-L成员邀请来源](w07-member-invitation-entitlements-contract.md)（2026-10-20），V32／`w07-l1`，753 JVM／SDK／BFF／host零失败／错误／跳过及133unit+132browser。封存平台授权、近期签发密码／当前版本／业务限制下，明确规则确认／成员／全部独立授予原子；拟成员披露仅验证用途内、不授内容或游戏权。邀请附加本地已交付，删除抑制保留／提醒内容／已注册游戏／真实SSO主机及完整W07／M2仍为门槛；下文K及更早为历史。

当前本地D2为W07-K（2026-10-20）：[独立权益来源／支持](w07-multiple-entitlements-contract.md)，V31／`w07-k1`，735 JVM／SDK／BFF／host零失败／错误／跳过，129unit+128browser。已接受多来源／派生投影取代单ACTIVE持久化，保来源局部治理与当前限制。成员邀请附加随后基于此接入，签发密码已确认，K不暗示已交邀请授予或物理游戏执行。完整W07／M2仍开，下文J及更早证据为历史。

当前D2进展为[W07-J归档／恢复](w07-server-archive-contract.md)（2026-10-20）：V30／`w07-j1`，720 JVM／SDK／BFF／host零失败／错误／跳过及125unit+125browser。平台独占生命周期／密码、待审原子关闭无冷却、暂停且不复活的恢复、归档封禁申诉治理本地交付。删除抑制保留／成员邀请权益／提醒／内容／已注册游戏／真实SSO主机及完整W07／M2仍为门槛。下文I证据为历史，不暗示物理游戏ACK。

W07-I本地D2进展（2026-10-18）：[服务器访客资格](w07-visitor-qualification-contract.md)，V29／`w07-i1`，698 JVM／SDK／BFF／host零失败／错误／跳过及120unit+120browser。真实SERVER owner仅资格、事务内最后支持／申请／权益hook及手动结束前对账已实现；内容受众、生命周期／邀请附加权益／提醒／保留、已注册游戏／真实SSO-TLS主机和完整W07／M2仍为门槛。资格不等于内容访问或物理游戏准入ACK。

V1 领域规则已基本成型，API、数据库、页面和运维契约尚未完成。本计划将每个剩余问题放入具体任务及完成条件，不借此决定数据库、改变权限、批准网关提议或宣称接口已实现。

插件构建及 17 项 HTTP/事件测试是实现证据，不代表 SSO、绑定、路由和部署设计完成。技术原型可以提前收集证据，但不能未经明确决定和文档同步就变成产品规则。

## 对应上一版实施计划的位置

| 上一版实施阶段 | 其相关实现之前要完成的设计 |
| --- | --- |
| 1. V1 后端基础与 SSO 入站 | D0 工程/公共契约，然后 D1 SSO/入站 |
| 2. 服务器、白名单与封禁 | D2 服务器领域及授权执行契约 |
| 3. 网关和网页 API | D3 分流、绑定、服务鉴权、持久化和转服契约 |
| 4. 插件接管与等待环境 | D3 技术原型/实施路线决定，D4 集成验收 |
| 5. 管理页、生命周期与部署 | 页面随 D1–D3 设计，D4 验收首条链路，D6 完成上线准备 |
| 后续项目、作品、公告、投票 | D5 逐域设计及实现，仍是完整 V1 必做内容 |

“之后再集成验证”不意味着“到部署时才决定规则”。相关组件先有契约，再写实现；后续阶段验证实现是否符合契约。

## 设计阶段、产物与完成条件

| 阶段 | 要解决的设计 | 交付物及门槛 |
| --- | --- | --- |
| **D0——工程与公共契约** | 新旧工程边界、框架/starter 兼容、数据库/迁移工具、开发拓扑、标识、响应、错误、分页、并发、幂等 | 工程 ADR、公共 API/持久化约定、隔离环境规格。Java/Boot/PostgreSQL 基础及隔离源码/本地 starter 解析已实现；公共/游标/幂等仍未完。D1 由 SSO-06 标识实际运行时输入；托管不可变发布归 D6，不是开发验收门槛。 |
| **D1——SSO、平台入站与管理员** | 回调/cookie/会话、主体、认证的账号查询/主动刷新/对账（独立状态事件延期）、新鲜度/故障、近期 SSO 密码证据（无 V1 MFA）、邀请/成员/访客、初始化/恢复 | SSO/BFF 契约、入站 API/数据、密码新鲜度→操作映射、页面验收。敏感操作有可实现重新认证，入站不隐式授角色，重启/生命周期/故障结果明确；之后实现登录/入站。 |
| **D2——服务器及授权执行** | 服务器/Velocity 映射、申请/资格/封禁/申诉、访客支持、授权输入、事务竞争、即时收紧/缓存失效、通知/审计 | 服务器/白名单 API/数据、版本/失效时序、管理页场景。授予/撤销/到期/竞争结果明确，范围由权威数据推导，成功返回后新请求不用旧权限。首条链路可直接授予，但申请/续期/申诉仍须交付。 |
| **D3——Minecraft 分流、绑定及转服** | 路由/重试、分支写入、服务凭据、连接/挑战/通行证状态及期限、活动状态/事件/断开、决定到转服撤销竞争、单一认证提供者和两等待适配器 | 定稿[网关规则](minecraft-gateway-contract.md)、[字段 API](minecraft-gateway-api.md)、状态机/数据、相关 ADR、页面/游戏验收矩阵。关闭相关 R 项，重试及实施路线有固定版本证据后，才接真实登记/绑定/准入并实现分流和等待环境。 |
| **D4——首条集成验收** | 串联网页/游戏、失败/过期/冲突/拒绝状态、邀请与绑定区分、插件组合和等待限制 | SSO→入站→绑定/确认→准入→换服流程及 E2E。使用真实登记 ID，覆盖正版/离线、1.18.2、两等待后端、A→B 拒绝、fallback、重连、生命周期；只代表第一条链路，不是整个 V1。 |
| **D5——其余 V1 业务** | 项目/可见性、作品、公告、投票、通知，逐域 API、数据、并发、权限、审计/保留和 UI | 每域基于业务需求/权限矩阵形成开发契约，评审后实现；已有业务文档不算功能完成，最终 V1 包含全部纳入领域。 |
| **D6——部署与发布** | 正式拓扑/配置、支持版本、监控/值班、备份/RPO/RTO/保留、删除抑制/恢复、凭据、迁移、维护、回退 | 已演练手册、版本/配置组合、恢复/切换证据、发布清单；恢复不复活已删权限/内容，所有交付批次有端到端证据后才安排生产切换，构建成功不自动上线。 |

首条链路依赖 D0 → D1 → D2 → D3 → D4；D3 源码/协议原型可提前做，但不提前决定产品规则。D5 各域在公共依赖和本域契约完成后可独立推进；D6 依赖完整交付范围，不只是 D4。

## 每个关键问题在哪里解决

| 编号/问题 | 阶段与职责 | 关闭证据 |
| --- | --- | --- |
| **R01——清理还是直接切换、申请与不同绑定者冲突** | D3，LASLOG 治理，采用 D2 管理权限 | 操作集合、操作后状态、申请、大小写影响、争议/审计/通知明确；同步 ADR-0020、身份规则、权限矩阵及最终接口，旧 `/changes` 草案不替代选择。 |
| **R02——无 UUID 窗口开启信号** | D3 先原型后产品决定，网关观测/LASLOG 判断 | 固定版本验证 1.18.2 无效凭据、客户端中止、网络、官方故障、关服、迟到成功，规定允许的结果并如实保留歧义；Player 创建前不能只用 DisconnectEvent。 |
| **R03——再开次数、频率及恢复** | D3，LASLOG 临时状态和网关执行 | 重复触发、重启/故障、多网关顺序明确；保留已定的 5 分钟和名字共享副作用，重复事件不续期。 |
| **R04——解绑、删除、改名后路由生命周期** | D3，路由与身份生命周期分离 | 剩余绑定/大小写变体/迟到事件的保留释放规则；不能通过清理重新定义可逆 SSO 限制或已接受的永久删除/存档交接。 |
| **R05——管理操作中的旧连接和待用凭证** | D3，LASLOG 代次/网关执行 | 确定延续或重连、失效范围，区分两分支；明确旧挑战/通行证/转服回复的竞争测试。 |
| **R06——UUID 状态隔离与已绑定者确认** | D3，网关证据和绑定事务 | 接受/调整 ADR-0021 写入建议及已有绑定后来无 UUID 时确认；验证相反路由不挡 UUID_HINT 绑定/准入。 |
| **R07——超时、租约、缓存和秘密交付限制** | D3，采用 D0 时间/字段规范 | 通行证/准入 TTL、尝试超时、总等待、挑战/通行证替换、心跳、新鲜度、官方缓存/传输上限；已定的挑战/窗口 5 分钟分开，示例 5 秒不是要求。 |
| **R08——密码重新认证与恢复** | D1，产品因素选择已关闭，接入待完成 | ADR-0023 确认 V1 无 MFA，保留既有门槛的近期 SSO 密码。定义同主体/会话新鲜度证据和期限，对齐初始化/恢复/高风险并测试；不要求第二因素，Token 刷新/弹窗不是证据。 |
| **R09——SSO 新鲜度、查询、退出、对账** | D1 定契约，D4/D6 验实现；独立状态事件后续补 | 初始仅查询接入：版本排序、过期/重启、活动主体主动刷新、无活动主体删除对账及会话效果；保留一分钟观察/拒绝要求，不被通用 BFF freshness 代替。独立生命周期事件延期，不是当前完成依赖。 |
| **R10——网关凭据和范围** | D3，采用 D0 存储及 D2 服务器关系 | ADR-0033／W09-A已实现LASLOG签单凭据／平台管理／PG current-generation与target-scope，本地HTTP-PG已验；生产TLS／分发／restore latestness及未来game attempt-connection逐记录归属仍待验，注入header不等部署验收。 |
| **R11——权限收紧与转服提交竞争** | D2 策略/版本基础，D3 提交协议 | 明确变更→失效/确认、待应用允许、到期和转服提交时序，用竞争/失败用例证明成功后新请求不用旧权；短 TTL 或收到 outbox 事件不足以证明。 |
| **R12——数据库、表、迁移、并发** | D0 工具选型，D1/D2/D3 分域数据 | 唯一约束、锁/事务、幂等、秘密摘要、代次/版本、迁移边界，真实数据库验证绑定/消费/删除竞争；逻辑表名不是建表实现。 |
| **R13——复用/fork LimboAuth 或独立插件、等待接点** | D3 以原型证据决定路线 | 比较真实改动、移除密码/会话旁路/UUID 改写、早期结果、许可/版本；两适配器分别验进入/释放，WAIT 不自动创建世界或准入。 |
| **R14——同名/大小写/UUID 冲突和插件顺序** | D3 原型，D4 集成 | 仲裁不让未认证连接挤掉已认证者、最终目标修改权、后端兼容；身份独立不保证同名并发槽位。 |
| **R15——页面与逐域验收** | D1–D3 随契约，D4 首条 E2E，D5 其他域 | 实现页面前明确确认、到期/重试/冲突/拒绝、受众、审计、通知；不自动沿用旧页为新契约。 |
| **R16——部署、运维、切换** | D0 调查约束，D6 执行与证据 | 版本/配置、监控、备份恢复、删除抑制、回退明确且演练，不默认导入旧密码或 UUID 权威。 |

## 如何关闭一个事项

1. 在所属契约/ADR 记录问题、选项和证据；产品取舍明确确认，运行结论有可复现原型。
2. 同步中英文领域文档、相关 ADR 和权限矩阵，消除冲突待定表述，并更新 API/数据/页面验收。
3. 有可评审产物及验收场景才算设计完成；设计、实现、测试、部署分别记录。
4. 不用示例 TTL、假设凭据或伪造后端 ID 绕过未决依赖。

## 当前下一步

**Session 职责（2026-10-02）：**本 Session 只修改 LASLOG 和 LASVCPlugin。SSO 服务端/starter/参考 BFF 由另一 Session 交付，经用户核验的 [SSO 交接](sso-integration-handoff.md) 传递；以需求编号、回传版本和测试证据验收跨 Session 接入。

[SSO 架构/后续计划](sso-architecture-and-roadmap.md)可视化已确认边界与下一步两条工作流；任务状态/依赖仍由下方统一表记录，架构图不代表部署完成。

**D1-A 七字段 epoch 消费端及 V3 持久恢复屏障已通过 47 项后端测试，零失败/错误/跳过。**固定 `0.1.0-dev.20261007.1` SDK 哈希/公开接口/依赖对齐在 Gradle 元数据及 POM-only 消费下均通过。陌生 epoch 阻断 issuer；新鲜显式查询核验预期本地代次及独立确认的新 epoch 后可协调，旧/退役响应拒绝。默认关闭，无业务路由；真实 SSO/客户端/主机恢复、会话/证据失效、活动/非活动轮询及保护/游戏执行待完。下一独立工作为 D1-B 本地会话/持久安全作业适配及查询预算；初期不要求独立事件、跨重启保登录、多实例或托管仓库。

### 统一 D1 排期——重合检查已接受

本文负责排期，[交接第 3.1 节](sso-integration-handoff.md)记录重合结论，第 3 节保留外部详细契约。SSO-01/02/03 共享一套受支持登录/回调/生命周期集成，不因多处提到就重复建立实现任务。

最终实施计划将本文安排落实为 W02 安全作业、W03 登记/前端、W04 OIDC/密码、W05 入站/恢复及 W06 生命周期/授权接入，不另建重复待办；同时补齐完整 D2–D6 批次和验收标准。

| 工作项 | 负责方与顺序 | 依赖 | 完成证据／当前状态 |
| --- | --- | --- | --- |
| SSO-04 查询契约 | SSO Session，支持的开发契约已回传 | 固定 .20261007.1 来源及 SSO 自有问题/epoch/恢复记录 | 七字段鉴权/reason/可空、同 epoch 版本、恢复/终态及小规模负载已交付；真实 LASLOG/客户端和容量另验 |
| D1-A 查询/观测 | LASLOG，已实现及本地验证 | SSO-04 支持契约；真实验收需独立客户端 | 严格HTTP/V3和W06-A安全屏障加[W06-B V20](w06-sso-reconciliation-contract.md)持久100/1000/24h调度/sharedquery预算本地449零skip、384PG+6Linux；HTTP/PG首次active round16.7秒。liveSSO容量/registeredgame执行、完整deletion/host协调恢复待 |
| SSO-01/02 共享扩展 | SSO Session，公开契约已交付 | 固定 SDK；生命周期/提交可靠性缺口经交接处理 | 公开组合/定制/生命周期/错误及会话 Token/replay/撤销 SPI 已编译验证；LASLOG 适配和退出到持久提交崩溃窗口待完 |
| SSO-03 密码契约 | SSO Session，已交付固定前置 | 同一服务端输入及 SSO-01 customizer | prompt/max_age/固定 auth_time/V14 已支持，不重建密码页；LASLOG 十五分钟发起会话消费待完 |
| D1-B 存储/安全作业 | LASLOG，与D1-A并行规格，回传API后接适配 | SSO-01/02/06供SDK接口 | W02-A/B V4–V6加密保管、刷新意图/CAS、结束/启动/故障恢复已验（新增18＋17项，当前后端88项零跳过）；SDK/HttpSession适配、replay/worker/保留及浏览器接入待完。丢失结果远端遗留已接受，历史RT补偿后置；[契约](w02-security-state-contract.md) |
| W02-C–F暂存SDK安全作业 | LASLOG，D1-B已验子切片 | 同一固定SDK，无runtime登记/路由 | 普通89＋独立SDK/PG105＝194项零跳过，V7后V8公开sink/已知Token worker/lease/重试/秘密/维护通过。下一W03 origin/client/前端，再W04 runtime调度/chain/浏览器，历史/运维政策按所属门槛；[W02 §10–13](w02-security-state-contract.md#13-w02-f已知token撤销执行与有界维护2026-10-11) |
| W03本地前端 | LASLOG ADR-0026 Nuxt静态SPA | Spring BFF/固定session DTO | immutable/lint/type/build22单元＋9浏览器/HTTP，actual proxy/静态深链接，无权限授予；[W03](w03-frontend-foundation-contract.md) |
| W04-A自有runtime | LASLOG显式-bff/默认关 | 固定制品/W02持久适配/完整外参 | runtime20＋194＝214/182PG，前端24+13；chain/CSRF/logout/有限作业/失败已收到codeToken保管，下一W04-B900秒/实际SSO/client；[W04](w04-bff-runtime-contract.md) |
| W04-B密码证据 | LASLOG本地已验 | 固定SDK/Code/A/V9 | 新13PG＋16协议:243/211PG、前端27+17，五分钟/login-sid/strict900秒/refresh负例/end/原client额外撤销，真SSO/TLS待完；[契约](w04-password-evidence-contract.md) |
| SSO-05登记 | LASLOG审定origin/routes，SSO核验后登记 | 用户后置origin/callback/logout/可达HTTPS back-channel | 独立client/URI/scopes/audience/secret名/query待完，3000不表批准 |
| SSO-06 可消费输入 | SSO 已回传，LASLOG 开发输入已固定验证 | 固定 a442b0b 源码、.20261007.1 包/SDK，不使用移动 HEAD | JAR/ZIP 哈希一致，元数据/POM 公开接口编译与对齐锁通过；库不在运行时，托管生产发布归 D6 |
| D1-C OIDC/近期密码 | LASLOG，外部交付一致且 D1-A/B 接入后 | SSO-01/02/03/05/06，保护使用需 SSO-04，相关原问题关闭证据 | 一条链、身份/入站分开、Token/刷新/退出隔离、安全返回、签名关联回调、十五分钟、重启/旧 Cookie/回调拒绝及浏览器 E2E；待实现 |
| W05-A 基础入站邀请 | LASLOG本地已验 | W04/D1-A精确query/login-domain事务 |271/237PG前端30+22，显式basic/member/容量重复目标/admin授权/epoch/audit-outbox，无seed权限；[契约](w05-entry-invitation-contract.md) |
| D1-D初始化治理 | LASLOG W05-B后续 | W04 evidence/hostaudit/所属domain | B–[H](w05-scoped-invitation-contract.md)host/admin/inbox/access/text/individualscope/原子邀请快照本地396零skip、340PG+6Linux/front52+50，actualowner-domain-game/成员服务器规则/SSO-targethost/retention待 |
| W06-C共享能力路径解释 | LASLOG本地切片已验 | W05 currentfact/W06-A exactidentity/actualvisitorowner | release19定义/sharedactualplatformsource、own-admin安全currentpath解释，无ALLOW/cache/roleseed；470零skip、401PG+6Linux/front55+54。actualdomain完整source评估/operation及live-game仍待；[契约](w06-authorization-catalog-contract.md) |
| W07-A受管服务器配置 | LASLOG本地切片已验 | W05 currentmember-cleanup/W06 exactidentity-catalog | V21 ACTIVE/PAUSED/profile/immutable规则/HTTPS/fixedscope-role/expiry/demotion原子清理，24key actualserverdomain与`/servers`页。497零skip、428PG+6Linux/front64+64；[契约](w07-server-management-contract.md)。完整白名单/规则接受/content/lifecycle/game归W07后续 |
| W07-B成员预览／本人规则接受 | LASLOG本地切片已验 | W07-A actualimmutable规则/W05 member/W06 exactlogin | V22 currentruleownership/本人immutableack/ETag/无admin替人同意，25key目录与participant页。519零skip、450PG+6Linux/front70+70；[契约](w07-rules-acceptance-contract.md)。确认member＋合资格visitor受众；visitorowner/qualification/application-entitlement/game/lifecycle按完整ownerhook后续 |
| W07-C成员初始申请／入口 | LASLOG本地切片已验 | W07-A/B actualserver-rules/currentmember/cleanup | V23 statement2000/currentownruleack/onepending/receipt/withdraw24h/terminalhistory/OPEN-PAUSED/memberdemotionclose。543零skip、474PG+6Linux/front77+77；[契约](w07-whitelist-application-contract.md)。下一reviewer/entitlement/renewal-ban/visitor/lifecycle-game，提交非admission |
| W07-D成员审核／独立权益 | LASLOG本地切片已验 | W07-A–C source-rules/application/cleanup | V24 firstterminal immutable review/独立MEMBERsource/无限期或UTCexpiry/selfreason/reject7d/ownhistory/SYSTEMexpiry/重叠demotion原子。567零skip、497PG+6Linux/front84+84；[契约](w07-whitelist-review-contract.md)。directgrant/纠错ending/renewal-ban/visitor/lifecycle-game后续 |
| 查询对账与游戏执行 | LASLOG W06-B本地调度，D2后D3接registeredgame来源执行 | SSO-04支持的live吞吐/版本/终态，D2权威/D3连接 | 用户定100active/1000known/24h inactive；本地持久browser/knownprincipal queue/rate/cooldown/lease/discovery已验。物理idlegame60秒/live容量仍须registeredconnection及可达执行，不依赖stateevent |
| W07-E成员直接授予／移除／本人放弃 | LASLOG本地切片已验 | W07-A–D actualscope/member来源/expiry-cleanup与W04密码 | V25 immutablegrantattribution/24hreceipt/noPending或effective重复，exactremove/原loginpwd/7d冷却、ownsurrender无额外cooldown-pwd。594零失败／错误／跳过、front92+92；[契约](w07-entitlement-governance-contract.md)。renewal-extend/cooldownoverride/ban/visitor/lifecycle-game-retention后续，完整W07/M2仍开 |
| W07-F成员延长／精确冷却治理 | LASLOG本地切片已验 | W07-A–E actualscope/member来源/expiry-cleanup/W04密码 | V26 strictlater/indefinite延长无额外pwd/immutablehistory，platformonly exactsourcewaiver/原loginpwd/digest-version/不改终态。620零失败／错误／跳过、front100+100；[契约](w07-extension-cooldown-contract.md)。renewal申请生命周期/30d窗口/ban/visitor/lifecycle-game-retention仍待，完整W07/M2仍开 |
| W07-G成员续期生命周期 | LASLOG本地切片已验 | W07-A–F ownrule/member/source/expiry-cleanup/currentScope | V27 exact30d/sourceRevision/currentrule提交、sharedreceipt-cooldown/withdraw/scope审核，到期前同IDextend/到期后新IDreplacement/immutableoutcome，manualend原子close/demotion。645零失败／错误／跳过、front108+108；[契约](w07-renewal-contract.md)。ban-appeal/visitor/lifecycle-reminder-game-retention仍待，完整W07/M2开 |
| W07-H服务器封禁／本人申诉 | LASLOG本地切片已验 | W07-A–G actualscope/source/applicationcleanup/W04密码 | V28独立ban-appeal/receipt/expiry-MOOT，create无额外pwd、lift-ACCEPT原loginpwd/selfconflict不绕，SYSTEMexactpending拒绝及currentapp-grant-extendbarrier。673零失败／错误／跳过、front116+116；[契约](w07-ban-appeal-contract.md)。完整visitor/lifecycle-reminder-retention/registeredgame/liveSSO仍待，完整W07/M2开 |

原问题编号及状态由 SSO Session 最新记录负责；早期全部未关闭的修复顺序仅为历史。开发包回传 735 项强制 PostgreSQL 证据，本 Session 未重跑，也不能用总数关闭 LASLOG 验收或剩余退出/提交可靠性缺口；真实保护接入仍需相关契约/缺陷闭合证据。

2026-10-02：公共工具 12 项含真实 DB/安全、源码/本地制品和 starter 原 20 项已有通过记录。ADR-0023 无 MFA、ADR-0024 重启结束本地登录已定。游标/幂等与 D1 实际登录/入站仍未完；运行时输入按 SSO-06 核验，托管交付归 D6 发布工作。

固定开发交付已标识 SSO 密码前置：prompt/max_age、浏览器/请求 challenge、签名固定 auth_time、刷新不推进；505/193/37 是 SSO 证据，LASLOG 47 项只验自己的消费端。LASLOG 须实现本地关联十五分钟、会话级 Token、ADR-0024 重启登录失效及持久作业；初始化/入站未实现，跨重启保留登录后置。2026-10-02 问题汇总是历史，当前依 SSO 自有记录及交接。

D0 新建/归档/无迁移已确认，Java/Boot/PostgreSQL 基础已有公共字段测试及显式源码/本地制品交付；游标/幂等持久和生产制品仍待处理，D1 业务安全未实现。[工程](d0-engineering-baseline.md)/[环境](d0-development-environment.md)/D1 区分现状和未决策略。

D1-A本地查询/观测与W02-A/B内部会话/Token保管及刷新意图/CAS已实现。按已接受丢失结果基线继续D1-B replay/worker、公开SDK/HttpSession/refresh适配及活动/非活动查询预算，使用固定SSO-01/02/06回传输入，历史RT补偿后置。各切片需要时完成公共契约；独立D3握手原型可提前收集R02/R13/R14，不自动确定提供者或生产降级，D2–D6保留所属门槛。
