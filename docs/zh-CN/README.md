# LAS LOG V1 需求与领域设计（中文版）

**当前后端源码契约——V71：**参见[交付入口](../backend-delivery/README.md)、[浏览器 API 指南](../backend-delivery/openapi-v70.zh-CN.md)、[OpenAPI 规范](../backend-delivery/openapi-v71.json)与[全量路由索引](../backend-delivery/controller-routes-v71.json)。本次增量见[资料契约](w05-profile-contract.md)；旧证据保持历史范围。

## T10/T11合同变更记录——2026-11-08

[作品合同](work-management.md)/[English](../work-management.md)原位替换作品不可变修订/两年正文历史/10件20MB，为当前正文/统一opaque库存（50000000 SI bytes含UNUSED）。[权限](permission-matrix.md)/[持久化](persistence-contract.md)/[操作恢复](server-deletion-operations.md)同步catalog t10-t11-a1、ordinary六/admin三+六、creator-read/MINE、ledger3、停writer COMPLETE/FULL/独立最新ledger恢复。公告投票不变。前端现有选定11单测/typecheck通过，后端实际验收待执行；作品UI/renderer后置未交。下方旧里程碑保原日期证据。

真实验收检查点：V51/V52/ledger3源码已写，生产/BFF/临时runner编译与固定SDK校验已通过，但无运行Docker入口，baseline无法启固定PG/Nginx。HTTP/PG/FS/恢复仍external BLOCKED_INPUT/NOT RUN，不声称生产可用，见[状态](project-status-and-backlog.md)。

**T09后端API里程碑——2026-11-05：**[当前工程契约](t09-project-governance-contract.md)／[English](../t09-project-governance-contract.md)，未发布V50／catalog `t09-a2`。用户已批准必填name1–64 Unicode码点、可选纯文本summary≤500；真实创建／读取／修改API、当前成员／创建限制检查、资料委派及独立显式平台干预已实现，无无名默认值／回填或未来正文owner。聚焦PG18、history新增2（含继承18共20）、并发2及真实socket HTTP2通过，创建走production POST且不seed项目。旧standard1166／browser证据属于`t09-a1`历史。新profile UI在独立树中暂停且部分完成，未overlay、未验收；依用户优先级延期整体T09 UI验收，不再是未答产品字段门槛。契约分别记录API、fixture身份、UI、真人与生产证据。

**T17本人OFFLINE释放——2026-11-05：**[当前契约](t17-offline-identity-release-contract.md)／[English](../t17-offline-identity-release-contract.md)，V49／catalog`t02-t14-a1`／50。已实现exact-own详情、发起login近期密码、存档交接双确认、管理revision／幂等、同事务release／audit／notification、exact-operation执行／物理状态。真PG／HTTP／static UI及正常plugin固定P／Limbo758已验physical close、无关client保留及独立Paper后续转服、新challenge／新claim代次、旧release／callback不伤新owner。不清档／迁移／转移role白名单或授admin冒查；整体T17仍因PREMIUM／legacy政策partial，真人SSO／发布及supported provider／T04／T21仍另列。

**T06 当前构建／运行接口：**默认 `bootJar`／`bootRun` 已组合现有 core、SSO adapters、BFF runtime 和固定外部 SDK；BFF／业务／作业属于同一 LASLOG 进程。可执行应用 `laslog-server-0.1.0-SNAPSHOT.jar`、库 `-core.jar` 与独立非 Web `-host-tool.jar` 分离；host 不带 SSO starter／OAuth2／BFF。不再使用 `lasSsoBffRuntime`、`-bff` classifier、`gradle-bff.lockfile` 或兄弟 SSO source-build。标准 `build`／`check` 包含 adapters、BFF、host 和 `verifyApplicationDistribution`；[当前命令及配置门槛](w04-bff-runtime-contract.md#1-t06-当前分发与显式配置门槛)／[隔离环境](d0-development-environment.md)／[本地真实 SSO 启动](local-real-sso-validation.md#启动与核验)。功能开关仍默认 false；缺必需数据库配置或显式启用策略缺参时 fail closed，未经配置的制品不是可用完整网站。本条不声称新执行构建／测试；下方及各契约带日期的“普通／独立 BFF”包内容、旧命令及计数仅为当期历史证据，已由当前分发接口取代，不改写过去执行。

**当前起点——2026-11-04：**先读[已完成／部分完成／缺失与待办总表](project-status-and-backlog.md)／[English](../project-status-and-backlog.md)，再读[多AI任务书](session-delivery-plan.md)／[English](../session-delivery-plan.md)。第一波A–E为网关UI、人类连接、provider兼容、分发、时间可靠性，后续提示覆盖项目／内容／文件／发现／本人会话／waiting／时效／恢复，含文件归属、契约／迁移门槛及启动登记。仅文档规划，未启动实现session。[时钟事件及运行恢复](local-vc-management-test.md#安全时钟事件2026-11-04)恢复worker，不等机制改造。下方带日期快照保当期范围。

2026-11-04：[持续本地VC管理环境](local-vc-management-test.md)／[English](../local-vc-management-test.md)。LASLOG V45、用户启动的真人SSO、已凭据接入的固定P代理及两台回环Paper均运行。实际自动端点发现及1.18.2 Limbo／challenge／end冒烟通过；业务端点绑定及真人管理验收仍待操作，配对指南列已交UI、手测顺序及缺口。

2026-11-03：[网关端点发现与业务绑定](gateway-endpoints-contract.md)／[English](../gateway-endpoints-contract.md)，V45／ADR-0038。正常LASVCPlugin读VC清单、不再手填UUID映射；网关页面可登记空网关及明确绑定端点。七个真实native／Limbo／Paper场景及当前PG／BFF／浏览器回归验证本地变化；下方release快照保当期范围。

2026-11-01工作空间重组：[个人、参与者与管理空间](workspace-ui-contract.md)／[English](../workspace-ui-contract.md)。官网v2风格、固定回跳／V44和精确Origin表单修复已本地交付；166单测／167浏览器及683普通后端测试通过。网关页面只读；真人密码重新认证与主机／游戏验收独立待完。

2026-10-31本地真实SSO接入：[当前拓扑及初始化](local-real-sso-validation.md)／[English](../local-real-sso-validation.md)。本地HTTPS3443／BFF8090使用独立FIRST_PARTY客户端及真实SSO9000，匿名浏览器跳转／PKCE／SecureCookie及service client认证已验。Minecraft proxy启动前仍须用户登录、host确认首位管理员、server／gateway签发，不seed业务权限。

当前W09-J2026-10-30：[插件配置入口](w09-configured-plugin-entry-contract.md)／[English](../w09-configured-plugin-entry-contract.md)，仍V43／47。实际lasvcplugin接显式配置／启动／清理，固定P provider独立打包，旧listener保留但不活动。插件105及新运行配置5／64、到期6／89、转服18／184、恢复4／38均零失败／错误／跳过。仅启已验证758／Limbo／native-P组合，标准provider／现代来源／真实账号／恢复／生产验收仍开放。

当前W09-I2026-10-30：[调度在线自然到期](w09-natural-expiry-contract.md)／[English](../w09-natural-expiry-contract.md)，仍V43／47。真实browser／BFF／PG／native／Limbo／Paper六模式／89检查及共享18／184转服回归通过，各一个JUnit零失败／错误／跳过。独立权益／访客scheduler覆盖复用既有worker；最后来源到期关闭确切gameplay，重叠保留支持，失联仍pending直到恢复。持续连通实测39–202ms不等生产SLA。保留681普通／108选定BFF报告及UP-TO-DATE build与新native运行分开；provider／恢复／真实账号／生产门槛保留。

当前W09-H：[已观察关闭持久恢复](w09-native-closure-recovery-contract.md)／[English](../w09-native-closure-recovery-contract.md)，V43／47。main插件forced无secret捕获／恢复、独立physical-close ledger／query及business-END分离；普通678／选定BFF104／插件100／四native任务零失败／错误／跳过。新增4／38矩阵含3次真实proxy强杀及失联继续在线，当前transfer18／184、确认6／68、B10／105通过。用户ADR-0037：失联拒新入服／转服、保既有gameplay、不承诺pending失联物理执行时限；未捕获close仍pending，restore latestness／断电／provider／完整online调度分开。

当前W09-G：[全来源执行报告](w09-game-reduction-reporting-contract.md)／[English](../w09-game-reduction-reporting-contract.md)，V42／目录47。ban／archive／platform／visitor／gateway mutation分开报告pending，受保护累计汇总含级联／link／SSO；opaque owner跨详情清理防假clean，scope更新保未移除mapping。普通675／选定BFF104、前端163unit+40受影响browser、三个native任务零失败／错误／跳过；转服18／184实际关闭新增八active来源。proxy crash／恢复／latestness／active freshness／provider仍后续，productionReadyfalse。

当前执行2026-10-29：[W09-F持久指令](w09-gateway-execution-command-contract.md)／[English](../w09-gateway-execution-command-contract.md)，ADR-0036，V41／能力47。同事务command→有界long poll→确切owner floor→物理回执阻止E旧ALLOW、关闭affected active、重投丢ACK。权益结束202／pending及独立授权查询不改详情ETag。后端672／选定BFF95／插件91／三个native任务／前端160unit+16受影响browser零失败／错误／跳过；转服10／96、确认6／68、B10／105。owner执行前仍pending，provider／重启／latestness／全来源报告／active freshness门槛保留；下文旧快照按日期理解。

最新native执行证据（2026-10-28）：[W09-E正向Paper转服](w09-positive-paper-transfer-contract.md)／[English](../w09-positive-paper-transfer-contract.md)已验真实ALLOW→公共Limbo退出→native目标permit→Paper join／转发UUID→客户端ready／teleport ACK。插件83及三个隔离native任务通过，transfer8／73、confirmation6／68、B10／105。**一模式复现未关R11竞态：ALLOW后来源减少已提交，原及时旧回复仍可到Paper**，不是生产撤权验收。下一持久执行屏障／物理ACK；仍V40／目录47，旧计数保当期范围。

当前交付（2026-10-28）：[W09-D直接准入](w09-direct-minecraft-admission-contract.md)／[English](../w09-direct-minecraft-admission-contract.md)、[ADR-0035](adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md)，V40／`w09-a1`／47。用户接受取消独立Join Pass，确认连接直接申请当前逐目标决定。完整普通658（含新增22 HTTP／PG）、选定BFF93、插件80及两个隔离真实native任务均零失败／错误／跳过。browser-native6／68已含确认后真实target DENY，B native10／105重跑。不宣称正向物理转服／provider／生产已验。下一实际正向到达和R11 commit／撤权协调，下文C及更早保当期范围。

当前确认交付（2026-10-28）：[W09-C](w09-minecraft-browser-confirmation-contract.md)／[English](../w09-minecraft-browser-confirmation-contract.md)，V39／`w09-a1`／47。真实 native／Limbo → 可点击挑战 → 生成浏览器页面 → 真实 BFF／PostgreSQL → 确认状态读取已通过6场景／64条具名 runtime 检查及 browser／DB 断言。插件78、前端157unit／5项生成页面 browser 通过，含真实同标签页替换链接缺陷回归。此前普通后端636／选定 BFF93为既有证据。下一 offline session／pass、逐目标服准入与正向转服；真实 SSO／provider／Paper及生产验收分开。下文 W09-B 及更早计数为当期证据。

当前真实登录后端：[W09-B attempt／native结果／pending连接](w09-login-attempt-connection-contract.md)／[English](../w09-login-attempt-connection-contract.md)，**V38／`w09-a1`／47**。actual main HTTP-MyBatis-PG及插件main HTTPadapter已打通native身份→server登记→close-expiry，含close先create及commit丢回复清理。883 backend-SDK-BFF-host-native JUnit零skip，另native10模式／105 runtime断言加DB核验、plugin74测试通过。下一真实identity binding-browser确认／offline session-pass／admission，再验正向transfer-Paper-provider；下文A-W08为历史，不启生产。

当前真实网关后端批次：[W09-A服务凭据](w09-gateway-service-credentials-contract.md)／[English](../w09-gateway-service-credentials-contract.md)，**V37／`w09-a1`／47定义**。已实现用户选择的独立单key／立即替换、平台密码版本审计管理、server scope及独立stateless HTTP认证；860 JVM-SDK-BFF-host零skip、前端154unit／5受影响browser通过。下一为真实login-attempt／outcome／connection持久及插件backend adapter，再接玩家确认pass-admission；不表示生产部署或完整W09游戏流程已完。

新需求流程接线：[W08-P §21](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#21-w08-p--real-native-event-and-limbo-wiring-of-the-new-coordinator)把未改[主协调器](minecraft-login-coordinator-contract.md)接到真实native事件／物理close及登记后原件Limbo；15模式／210断言通过且gameplay TCP0。backend明确进程内fixture，下一为真实认证backend／browser／Paper及正向target commit。[O §20](w08-gateway-evidence.md)保41新增／完整67 core测试；未启普通生产入口。

最新网关证据：[W08-N §19](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#19-w08-n--recent-observation-leases-and-producer-generation-fencing)：10模式／63断言分开owner-loop recent观察与fact历史，验producer代次fence。历史replay不续deadline，过期／retired／collector boot丢失不重开，远端失证据后真实本地channel仍可active。generation CAS／in-flight fence是fixture机制，不是生产lease或接管／踢人政策；native capture／service／connection门槛仍开。

最新网关证据：[W08-M §18](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#18-w08-m--client-journal-forced-proxy-crash-and-historical-recovery)：client journal＋独立恢复JVM通过11模式／103断言，含五次强杀proxy；原prepared key／bytes保留，默认只读、显式历史重交不恢复native权，只恢复已真实capture／prepare的CLOSED。属于scratch进程终止顺序，不是生产outbox／断电latestness或真实service，缺native capture／live仍明确待完。

最新网关证据：[W08-L §17](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#17-w08-l--http-fact-bridge-commit-ambiguity-and-read-only-reconciliation)：未改K回调桥接loopback collector，10模式／96断言涵盖commit丢响应、collector进程重启、精确并发replay、鉴权顺序及只读诊断。[adapter建议](minecraft-native-fact-delivery-proposal.md)区分collector stream与LASLOG connection，明确丢close／client持久outbox缺口。fixture凭据／SQLite／路由不是生产决定或已实现gateway API，W09／R02／R03仍开。

最新网关证据：[W08-K §16](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#16-w08-k--required-local-consumer-receipts-and-shared-login-barrier)：显式必需local consumer回执及异步共用Login屏障覆盖native与原Limbo登记。记录18模式＋queue overflow、裸39、原Limbo两顺序14／30及上游225通过／四Linux-only跳过。保留并在共用边界修复Auth-only屏障的真实Limbo回归，hung调用如实未drain。local声明不等于远端／持久／业务接受，主插件仍待真实LASLOG service／绑定准入接线。

最新网关证据：[W08-J §15](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#15-w08-j--stop-rejected-native-tracking-before-prelogin)：独立完整源编J以两个native Java改动，在PreLogin前终止被拒追踪；严格H red在J容量／unhealthy下online＋offline变green，保已有128等待及复用。记录bare39、原Limbo两顺序14／30、生命周期11／11／12／15及上游225通过／四Linux-only跳过。必需consumer异常ACK仍开，H冻结包未扩大或替换。

最新网关证据：[W08-I §14](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#14-w08-i--observer-exceptions-late-effects-and-native-registry-capacity)：精确H proxy＋独立夹具通过四模式11／11／12／15边界检查，但暴露未修缺口：listener异常记log后native future完成计数／登记仍可正常，容量拒绝连接仍可发PreLogin。明确释放的迟到副作用不清timeout latch；已有128等待保持、释放槽可复用。边界检查通过不是提供者修复或W09接受。

最新网关证据：[W08-H §13](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#13-w08-h--review-bundle-clean-reconstruction-and-incompatible-input-refusal)：冻结v3 patch／独立工具还原全部12修改新增路径，proxy／observer与G精确同摘要；492依赖／七结果锁匹配，39运行组及13不兼容输入检查通过。保留lock-mode／重复资源失配记录；hash审查不是签名或受支持提供者／R02／R03／W09接受，G剩余门槛仍开。

最新网关证据：[W08-G §12](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#12-w08-g--complete-java-source-build-and-strict-response-experiments)：G以完整固定上游Java源码构建替代overlay，两次强制重编本地制品／依赖摘要一致。上游225通过、4 Linux-only native跳过、零失败错误；严格实验HTTP200校验保wrong-name／null真实red，再过普通／慢bare39组、secure-profile／timeout8、原Limbo两顺序14／30、fault各10。共享库未重编，可变snapshot内容记hash但lock不冻结；不接受生产／提供者／R02／R03／W09。

最新网关证据：[W08-F §11](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#11-w08-f--bounded-local-delivery-and-native-registration-integrity)：独立已改snapshot16生命周期overlay解决E本地shutdown真实red，限制本地事件完成并在native登记拒最终身份矛盾。普通／100ms慢bare各32组（52／52、关服close1），原Limbo两顺序各14客户端／30检查、TCP0；timeout／overflow各10明确loss检查。非持久／远端交付、完整源码或受支持提供者，不接受R02／R03，JVM26＋此前ref6不变。

最新网关证据：[W08-E §10](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#10-w08-e--experimental-native-observation-source-overlay)：已修改snapshot16 native源码overlay可行性，裸31检查，原LimboAPI／Rememberme两种顺序各11客户端／27检查。连接自有handle及不可变native结果／关闭snapshot跨profile替换，同输入本地重编摘要一致。非官方代理运行或受支持提供者，关服close交付缺失，生产交付／恢复／身份guard仍开。R02／R03及W09未定；下文A–D保原未改官方参考范围。

最新网关证据：[W08-D §9](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#9-w08-d--early-outcome-differential-and-provider-comparison)：固定裸16／22各29检查，新增八项服务／crypto／请求中关闭均public `INCOMPLETE_UNKNOWN`；native重复HTTP不等于新登录attempt。[接管§5.1](minecraft-authentication-takeover.md)比较public API／内部adapter／native hook／LimboAuth fork，提出最小不可变handle／结果／关闭契约。未实现或接受hook／提供者／window规则；R02／R03／R13及W09仍开。JVM证据仍普通26＋未改ref六的此前报告。

最新网关证据：[W08-C §8](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md#8-w08-c--conditional-public-profile-to-player-identity-bridge)：有条件public profile对象→确切Player关联、同名同UUID并发、未知clone不猜及到期不复活。裸16／22各21检查；原LimboAPI／Rememberme默认／pre-Limbo顺序各11客户端／22检查。普通26 JVM零失败错误跳过，未改原JAR六测试保此前通过证据。尚无受支持不可变handle或精确早期认证终态，不启提供者／W09。B3另记录Paper心跳交接注入机制及无hold复现，不宣称生产修复。

最新网关证据：[W08-B2§7](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md)：原登录插件锁摘要、官方Paper26.2-92启动，三直连JoinGame位置UUID及三连续snapshot16→modernPaper→原DeluxeHub ConnectOther→拒目标留等待各十一检查通过，禁止TCP零。完整offline／既有27 JVM通过；早期一次冷启动keepalive未解，非真实LASLOG准入或完整W08／提供者验收。下文B1／A在此范围为历史。

最新网关证据：[W08-B1§5](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md)，实际LimboAPI013034d、Rememberme1.1已锁摘要。普通21＋原JAR六测试零跳过，同17裸代理案例在截图版本官方snapshot16／稳定22各过；三1.18.2 Limbo场景／十检查通过进入提示释放后Login拒绝无后端、profile改delegate。截图Paper26.2-92已识别未实测；完整W08／Paper限制／关联／真客户端／提供者产品门槛仍开。

当前网关证据：[W08-A](w08-gateway-evidence.md)／[English](../w08-gateway-evidence.md)，固定摘要Velocity4.1.0 build22上 **21插件JUnit零失败／错误／跳过＋17项隔离合成实机通过**。已复现public早期结果歧义及Inbound→Player关联接缝；完整W08仍需精确支持库存、Paper／Limbo、真实客户端、碰撞／target控制及产品决定，不据此启用W09后端或提供者。

当前本地交付 **W07-P**：[业务文字保留](w07-business-text-retention-contract.md)／[ADR-0032](adr/0032-retain-ended-business-text-for-two-years.md)，**V36／w07-p1／46定义；837 JVM／SDK／BFF／host零失败错误跳过，153unit+148browser**。精确来源待办两年证据／跨服邀请保护、不可逆仅文字清理／当前强表示与启动对账已验；完整module-POM／独立BFF／静态／V36隔离通过。下文旧release快照为历史；内容调查分页／生产恢复／真实游戏SSO主机及完整W07／M2仍开。

当前 **W07-O（2026-10-21）**：[共享保留清理／普通日志导出](w07-retention-audit-export-contract.md)／[ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)，V35／`w07-o1`／46定义。用户确认已投递通知／终态历史90天加安全依赖保护；有界中央审计理由信箱／旧代次历史清理和启动对账。按用户建议近期密码CSV元数据导出代替手动保全，31天／1000条／4MiB／必需证据，无自由理由秘密正文。**561+105+149+7＝822零失败错误跳过；145unit+145browser**，immutable／lint-types-static／module-POM／独立BFF／V35隔离通过，真实旧业务恢复清过期及不复活老删除审计通过。其他owner保留／调查分页／生产恢复内容游戏真实验收及完整W07／M2仍开，下文N及更早为历史。

当前 **W07-N（2026-10-21）**：[服务器永久删除／独立抑制](w07-server-deletion-contract.md)／[ADR-0030](adr/0030-separate-server-suppression-database-from-business-restores.md)／[操作恢复规程](server-deletion-operations.md)，V34／`w07-n1`／45定义。复用PG服务但独立台账库及备份恢复，hold保原截止，仅申请／解除hold须近期密码；受控claim／append／purge／墓碑、业务入站必需启动重放、明确治理历史页面已交。**542+105+144+7＝798零失败／错误／跳过；141unit+141browser**，immutable／lint-types-static／module-POM／独立BFF／V34隔离通过；真实旧业务pg_dump恢复不复活后来已删root，其他范围及profile保留。通用保留／最新生产台账整实例恢复／内容游戏真实验收及完整W07／M2仍开，下文M及更早为历史。

当前 **W07-M（2026-10-20）**：[白名单支持提醒／本人偏好](w07-whitelist-reminders-contract.md)／[ADR-0029](adr/0029-remind-current-whitelist-support-union.md)，V33／`w07-m1`／42定义。当前并集30／7／1天、全局普通静音、只补最近阶段，回执SYSTEM审计intent信箱原子／最终期限、有界公平扫描及本人版本设置／历史提示已交。**528+105+138+7＝778零失败／错误／跳过；137unit+136browser**，immutable／lint-type-static／module-POM／独立BFF／V33隔离通过。安全生命周期不可静音；删除独立抑制保留／内容／已注册游戏真实SSO-TLS主机及完整W07／M2仍开。下文L及更早为历史。

当前 **W07-L（2026-10-20）**：[成员邀请附加独立服务器权益](w07-member-invitation-entitlements-contract.md)，V32／`w07-l1`／41定义。平台独占签发／原login近期密码／理由确认／server当前版本，封存1–10服与绝对可选期限；验证邀请用途内当前规则展示、逐服明确确认，成员／接受／全部独立来源／名额／必需效果原子。封禁待审归档期限旧确认零行失败整体拒绝，不转换旧来源／不历史复活，已成员不消耗。**509+105+132+7＝753零失败／错误／跳过；133unit+132browser**，immutable／lint-type-static／module-POM／独立BFF／V32隔离通过。删除抑制保留／提醒内容／游戏真实验收及完整W07仍开；下文K及更早快照为历史。

当前 **W07-K（2026-10-20）**：[多来源独立权益／支持汇总](w07-multiple-entitlements-contract.md)／[ADR-0028](adr/0028-preserve-independent-whitelist-entitlement-sources.md)，V31／`w07-k1`／41定义。明确新增来源、局部续期结束与回退、原子可重建时间投影及当前来源／资格／期限检查；复数有效ID和续期候选、私有汇总API／页面。**495+105+128+7＝735零失败／错误／跳过；129unit+128browser**，immutable／lint-type-static／module-POM／独立BFF／V31隔离通过。成员邀请附加为下一所属流程，签发原login近期密码已确认；物理游戏及完整W07／M2仍开。下文J及更早为历史。

当前 **W07-J（2026-10-20）**：[服务器归档／恢复](w07-server-archive-contract.md)，V30／`w07-j1`／41定义。两方向仅平台管理员、均须原login近期密码／理由确认／server版本；归档强制PAUSED并关闭待审初始续期无新冷却，保独立记录／到期；恢复仍PAUSED、不复活。归档中封禁申诉治理继续。**483+105+125+7＝720零失败／错误／跳过；125unit+125browser**，immutable／lint-type-static／module-POM／独立BFF／V30隔离通过。浏览器记录开发服务器失败后最终单worker通过，无产品／重试／清存储绕行。永久删除抑制／成员邀请附加权益／提醒保留／内容／游戏／真实SSO主机及完整W07／M2仍开放。下文I及更早快照为历史。

当前 **W07-I（2026-10-18）**：[服务器访客资格](w07-visitor-qualification-contract.md)，V29／`w07-i1`／39定义。真实SERVER owner仅支持资格，内容仍不可用；升级保访客来源，最后支持结束权益并关闭待审初始／续期、不新增冷却；手动结束先对账并返回真实结果。当前命令／到期／降级／必需效果及页面已验：**465+105+121+7＝698零失败／错误／跳过，120unit+120browser**；immutable／lint-type-static／module-POM／独立BFF／制品隔离通过。生命周期／邀请附加权益／提醒／内容／游戏／真实SSO主机及完整W07／M2仍开放。下文H及更早证据为历史。

A2026-10-12：[基础入站邀请](w05-entry-invitation-contract.md)V10/explicitvisitor-member/currentSSO-loginEpoch/admin-only/keyedsecret/atomic audit-outbox122+105+44=271零跳过237PG、前端30单元＋22browser。Host首admin-bootstrap恢复/full治理-scoped-notifydelivery待完，无seedfixturegrant。

B2026-10-12：[证据](w04-password-evidence-contract.md)V9/login/forced-pwd/strict900秒/end-restart/refresh负例243零跳过211PG，前端27单元＋17browser。原client/额外撤销，无auto-command/role/MFA；trueclient/SSO/TLS/W05entry-host待完。

历史A2026-10-11：[BFF](w04-bff-runtime-contract.md)214/182PG、前端24+13，上文B local900秒已验，actualclient-origin/live待完，无业务授予。

W03（2026-10-11）：[ADR-0026](adr/0026-use-nuxt-static-spa-with-spring-bff.md)选择全新Nuxt静态SPA；immutable/lint/type/build及22单元＋9浏览器/HTTP通过，actual proxy/静态深链接已验；origin/client及W04 CSRF/OIDC待完，见[W03契约](w03-frontend-foundation-contract.md)。

本目录是 `docs/` 英文需求与领域设计文档的中文对应版本，按文件一一对应整理。英文文档是当前源文档；修改需求时应同时更新两种语言，若内容不一致，以最近确认的领域决策和英文源文档为准。

## 文档导航

**完整技术方案与实施入口：**[LASLOG V1 完整技术实现方案](v1-technical-implementation.md) · [最终实施计划](v1-final-implementation-plan.md)。覆盖所有V1领域、逻辑数据/事务、前端/网关/恢复以及W01–W18、M1–M5交付；未决技术选择仍明确为建议，已接受决策（含下文ADR-0025）指导实施。

**选型依据：**[技术栈官方来源横向调研](research/technology-stack-selection-2026-10-08.md) · [后端/持久层专项](research/backend-persistence-stack-comparison-2026-10-08.md)。比较优缺点、兼容范围、保留理由和改选条件，未宣称性能基准或依赖迁移。

**已确定数据访问：**[ADR-0025：普通MyBatis](adr/0025-use-plain-mybatis-for-domain-persistence.md) · [持久化规范](persistence-contract.md)。基础/W02-A/B历史构建依次53→71→88；W02-C–F 当期为**普通89＋独立SDK/PG105＝194项零跳过**（见下文），当时普通 `build` 不含独立 SDK 任务；当前 T06 标准 `build`／`check` 已包含这些验证。D1-A JDBC保留，Plus/jOOQ未采用；[需求优先研究](research/requirements-first-stack-selection-2026-10-08.md)保留历史对比。

**实际候选验证：**[2026-10-09 OSS/MyBatis验证](research/persistence-candidate-validation-2026-10-09.md)。隔离PG/codegen对照33项零跳过，其自身不启用生产mapper/领域权限，商业Policy/audit/高级列便利明确排除；后续实际后端保管另在下文记录。

- [V1 范围](v1-scope.md)
- [平台准入与邀请](platform-onboarding.md)
- [权限矩阵](permission-matrix.md)
- [身份与 Minecraft 访问](identity-and-minecraft-access.md)
- [白名单管理](whitelist-management.md)
- [项目管理](project-management.md)
- [项目可见性](project-visibility.md)
- [作品管理](work-management.md)
- [公告管理](announcement-management.md)
- [投票管理](poll-management.md)
- [运维与数据生命周期](operations-and-data-lifecycle.md)
- [ADR 中文索引](adr/README.md)

## 共享术语与决策

- 根目录 [`CONTEXT.md`](../../CONTEXT.md) 是领域术语表；本目录不复制另一份术语表，以免产生两个不一致的权威来源。
- 根目录 [`docs/adr/`](../adr/) 保存完整 ADR 原文；[ADR 中文索引](adr/README.md) 提供中文摘要和对应链接。

## 版本说明

当前 [ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md) 将客户端声明 UUID 与官方资料比较作为第一层分流，不当作身份证明。只有无该字段的连接才使用 [ADR-0020](adr/0020-use-one-authentication-route-per-name.md) 的名字路由和 5 分钟窗口，兼容原版 1.18.2；相反兼容路由不能阻止 UUID 分支认证或后续绑定/准入。建议 UUID 分支不改写兼容状态。不保证同名同时在线；管理员清理或直接切换、失败检测、缓存执行和运行验证仍待设计。

## 技术契约草案

- **W07-H（2026-10-17）：**[服务器封禁与本人申诉](w07-ban-appeal-contract.md)/[英文](../w07-ban-appeal-contract.md)，V28独立ban-appeal/receipt/ownership，create无额外pwd、lift-ACCEPT原login近期pwd、selfconflict不绕；statement2000/同ban7d/expiry-MOOT、exactpendinginitial-renewal原子SYSTEM拒绝及currentapp-grant-extendbarrier。`w07-h1`39定义，**443+105+118+7＝673零失败／错误／跳过，front116unit+116browser**，immutable/lint-type-static/module-POM SDK-BFF/独立BFF制品隔离过。完整visitorqualification/serverlifecycle-reminder-game-retention/liveSSO-host仍待，localACK非physicalgameACK或完整W07/M2关闭。

- **W07-G（2026-10-16）：**[成员续期申请](w07-renewal-contract.md)/[英文](../w07-renewal-contract.md)，V27 exact30d/currentrules-member-sourceversion/onepending/receipt/withdraw-rejectcooldown、scope审核绑定原权益currentrevision，到期前同IDextend／自然到期后新IDreplacement及immutableoutcome。用户确认remove/surrender原子关pending无新cooldown，demotion覆盖全部。`w07-g1`36定义，**420+105+113+7＝645零失败／错误／跳过，front108unit+108browser**，immutable/lint-type-static/module-POM SDK-BFF/独立BFF制品隔离过。ban-appeal/visitor/serverlifecycle/reminder-game-retention/liveSSO-host仍所属，无gameALLOW或完整W07/M2关闭。

- **W07-F（2026-10-16）：**[成员权益直接延长／精确冷却治理](w07-extension-cooldown-contract.md)/[英文](../w07-extension-cooldown-contract.md)，V26有效定期MEMBER可无额外pwd延至更晚UTC或无限期，immutable extension history；仅平台管理员可用原login近期pwd结束exactsource cooldown。`w07-f1`35定义，**399+105+109+7＝620零失败／错误／跳过，front100unit+100browser**，immutable/lint-type-static/module-POM SDK-BFF/独立BFF制品隔离过。renewal申请生命周期/30d窗口/ban/visitor/lifecycle-game-retention/liveSSO-host仍所属，无gameALLOW或完整W07/M2关闭。

- **W07-E（2026-10-15）：**[成员直接授予／移除／本人放弃](w07-entitlement-governance-contract.md)/[英文](../w07-entitlement-governance-contract.md)，V25独立DIRECT_GRANT/actualgrantor-reason-selfgrant、不造申请；exact权益ADMINISTRATIVE_REMOVAL/7d冷却/原login近期pwd、own VOLUNTARY_SURRENDER无额外pwd或新cooldown。immutablehistory/24hreceipt/currenttarget/expiry-demotion/requiredeffects/finaldeadline同tx。`w07-e1`33定义，**377+105+105+7＝594零失败／错误／跳过，front92unit+92browser**，immutable/lint-type-static/module-POM SDK-BFF/独立BFF制品隔离过。renewal-extend/cooldownoverride/ban/visitor/lifecycle-game-retention/liveSSO-host仍所属，无gameALLOW或完整W07/M2关闭。

- **W07-D（2026-10-15）：**[scope成员审核／独立权益](w07-whitelist-review-contract.md)/[英文](../w07-whitelist-review-contract.md)，V24 firstterminalAPPROVE-REJECT/immutable source-review、默认无限期／UTCexpiry、自审reason/reject7d/exacttargetapprove/ownhistory/directexpiry/boundedSYSTEM/all-domain membercleanup及同服role+entitlement重叠清理。`w07-d1`30定义，无reviewerrole/gameALLOW；**354+105+101+7＝567零失败/错误/跳过、497PG+6Linux/front84+84**，module/POM SDK-BFF/隔离制品过。directgrant/纠错ending/renewal-ban/visitor/lifecycle-game-retention后续。

- **W07-C（2026-10-14）：**[成员初始申请／入口／撤回](w07-whitelist-application-contract.md)/[英文](../w07-whitelist-application-contract.md)，用户定statement2000码点，V23本人acceptedrules/application/receiptownership、onepending/terminalwithdraw-close/24hcooldown、actualadmin明确OPEN/PAUSED及memberdemotion完整applicationcleanup。`w07-c1`29定义，提交非entitlement/game。**335+105+96+7＝543零失败/错误/跳过、474PG+6Linux/front77+77**，module/POM SDK-BFF/隔离制品过；reviewer/entitlement/renewal-ban/visitor/game-lifecycle仍后续，不关闭M2。

- **W07-B（2026-10-14）：**[参与者规则／本人接受](w07-rules-acceptance-contract.md)/[英文](../w07-rules-acceptance-contract.md)，用户定member＋合资格visitor受众，新文案仅后续申请／续期／邀请附加权益确认；本地member预览／本人immutable精确版本ack、V22 ownership/strongETag/currentconsent/requiredaudit-intent、`w07-b1`25定义与`/server-rules`页。**316+105+91+7＝519零失败/错误/跳过、450PG+6Linux/front70+70**，module/POM/BFF-host隔离过。发布文案不影响既有白名单，visitorowner/完整白名单-game-lifecycle继续所属，无fakequalification。

- **W07-A（2026-10-14）：**[受管服务器配置与作用域管理员](w07-server-management-contract.md)/[英文](../w07-server-management-contract.md)，V21 ACTIVE/PAUSED配置、profile/immutable规则/HTTPS、固定不可委派role/currentexpiry/多服demotion原子cleanup、`w07-a1`24key真实domain解释。create/role须原login近期pwd，普通编辑currentScope/strongETag/confirm、无额外pwd。**298+105+87+7＝497零失败/错误/跳过、428PG+6Linux/front64+64**，module/POM SDK-BFF/隔离制品过；`/servers`静态页/固定密码返回/明确无retry已验。配置非完整W07/M2、visitor资格/白名单/game权限或外部验收。

- **W06-C（2026-10-14）：**[共享目录与解释](w06-authorization-catalog-contract.md)/[英文](../w06-authorization-catalog-contract.md)，发布`w06-c1`19定义/shared actualplatform source/7visitor路径谓词、own/ordinaryadmin known-target解释、安全拒绝privacy/currentrevision/recheckdeadline。**276+105+82+7＝470零失败/错误/跳过、401PG+6Linux/front55+54**。CANDIDATE保owningcommand检查非ALLOW；planned/absentdomain不可用，无migration/roleseed/cache。完整domain member-owner-role-service评估及operation接入/lifecycle/liveSSO-TLS-game仍所属。

- **W06-B（2026-10-13）：**[有界SSO对账](w06-sso-reconciliation-contract.md)/[英文](../w06-sso-reconciliation-contract.md)，用户定100active/1000known与24小时inactive发现；V20 dedupqueue/leaseCAS-restart/batchsource/三保留querylane/持久429cooldown/普通admin安全aggregate。**260+105+77+7＝449零失败/错误/跳过、384PG+6Linux**。实际localHTTP/PG100/1000首次active刷新16,720ms，inactive round/fairness/deny-outage/expiry/upgrade过，POM/BFF打包过。默认关、须完整显式预算；共享授权评估/liveSSO-TLS/registeredgame/完整lifecycle仍待。front52+50仍此前H证据。

- **W06-A（2026-10-13）：**[SSO到本地登录安全屏障](w06-sso-security-fence-contract.md)/[英文](../w06-sso-security-fence-contract.md)，V18可信DENIED/epoch失效subject/issuer全部login-token-password-recovery；V19保留过期排序证据、不应用安全效果。server-owned OAuth发起checkpoint及独立finite容器清理防旧会话复活。**238+105+71+7＝421零失败/错误/跳过、364PG+6Linux**。签名callback拒绝恢复/tokenexchange竞态、最终SQL后freshness回滚、job/audit回滚及V17升级过，POM SDK-BFF/opt-in打包过。前端52+50仍为此前H证据；活动/非活动预算调度、完整domain deletion/suppression、host恢复及真实SSO-game执行待。

- **W05-H（2026-10-13）：**[访客邀请快照](w05-scoped-invitation-contract.md)/[英文](../w05-scoped-invitation-contract.md)，V17 sealed1–10精确owner capability/绝对期限、admin近期密码/明确签发、sourcegrant-capacity-audit-outbox全成功或回滚、历史不续期回执。**221+105+63+7＝396零失败/错误/跳过、340PG+6Linux/前端52+50**。最终通知零行/跨deadline回滚及admin自兑换已验，module/POM SDK-BFF/独立BFF打包过。actualowner、成员附服务器规则、domain-game enforcement/lifecycle-retention/真实SSO-targethost待。

- **历史 W05-G（2026-10-13）：**[scope授权基础](w05-visitor-assignment-contract.md)/[英文](../w05-visitor-assignment-contract.md)，V16固定7key/individualscope-expiry-revoke-history/adminpwdrevision/ownerdoublegate/finiteexpiry-SYSTEMaudit。**204+105+61+7＝377零skip323PG+6Linux/front49+46最终过**；H已交邀请快照，actualownerabsent不可用目录/fakeUUID拒绝，真实domainenforcement-external待。

- **W05-F（2026-10-13）：**[本人资料](w05-profile-contract.md)/[英文](../w05-profile-contract.md)，用户定可选displayName64/plainbio500码点，V15/currentowner/SSO-login-platform/strongETag-IfMatch/CAS/audit无text。**186+105+58+7＝356零skip306PG+6Linux/front46+42**；scopedvisitor/publicprofile-avatar-contact/futurelifecycle/真实external待，[ADR0027](adr/0027-own-profile-fields-are-laslog-owned.md)。

- **W05-E（2026-10-13）：**[平台访问/责任清理](w05-access-governance-contract.md)/[英文](../w05-access-governance-contract.md)，V14暂停恢复降级/revision-impact/pwd-lastusable/requiredparticipant-postcondition/audit-outbox。**171+105+55+7＝338零skip，291PG+6Linux/front42+37**；future domain-game/profile-scoped/真实external待。

- **W05-D（2026-10-12）：**[站内通知](w05-notification-contract.md)/[英文](../w05-notification-contract.md)，V13 dedup inbox-outbox原子投递/独立finite scheduler/本人recent100-explicitread/adminaggregatebacklog。**156+105+52+7＝320零跳过，276PG+6Linux，前端39+33**；DELIVERED非read，各域rich通知/retention/paging/productioncapacity及余W05治理待。

- **W05-C（2026-10-12）：**[普通管理员任免](w05-administrator-governance-contract.md)/[英文](../w05-administrator-governance-contract.md)，V12 member-only/currentSSO-pwd/revision-lastusable/permanentminimal/两年reason-outbox。**148+105+49+7＝309零跳过，267PG+6Linux，前端36+30**；suspension/demotion/profile/scopedgrant/notifydelivery/真实external待。

- **W05-B（2026-10-12）：**[主机初始化/受限恢复](w05-host-recovery-contract.md) / [英文](../w05-host-recovery-contract.md)新增V11十分钟claim/双证据后明确激活/永久bootstrap closure/一小时恢复。历史289/255PG，跨平台后续新增2adapter选择+6Linux原生case。同一产物runtime选Windows/Linux、Linux append-only/group/concurrency已验；Windows/目标host retention/真实SSO待验。前端33+26，普通治理/scopedgrant/通知仍后续。

- **W02-A内部保管（2026-10-09）：**[安全状态契约](w02-security-state-contract.md)。V4/MyBatis稳定login/代次、加密初始client、结束/撤销意图/移除原子性、重启及故障latch恢复已验；新增18项（14真实PG），后端**71项零失败/错误/跳过**、SDK探针通过。默认关闭，无OIDC/业务路由，SDK/refresh/replay/worker/浏览器门槛仍待完。

- **W02-B内部刷新存储（2026-10-09）：**V5–V6已提交刷新意图、CAS、加密迟到结果作业与HMAC回执新增17项；当前后端**88项零失败/错误/跳过**（63项真实PG）。SDK/HttpSession适配、replay及远端worker仍待完；用户于2026-10-11接受受期限约束的丢失结果远端遗留并后置历史RT补偿，不作为接入/发布门槛，见[W02契约](w02-security-state-contract.md#7-w02-b内部刷新存储2026-10-09)。

- **W02-C暂存SDK会话适配（2026-10-11）：**initial-client/HttpSession所有权、实际SDK Bean替换及成功/轮换/销毁/退出/故障恢复通过**22项独立SDK/真实PG测试**。普通后端`build`为**89项**，合计已执行**111项零失败/错误/跳过**（85 PG）；暂存适配/starter不在Boot JAR。运行时refresh、持久replay/index/sink/worker及真实浏览器仍待完，见[W02 §10](w02-security-state-contract.md#10-w02-c暂存授权客户端与httpsession适配2026-10-11)。

- **W02-D暂存SDK HTTP刷新（2026-10-11）：**稳定login flight合并、HTTP前提交V5 intent、V6 CAS/迟到结果排队及不确定/故障恢复通过**22项新增HTTP/PG**。独立SDK范围44项，普通89，合计**133项零失败/错误/跳过**（107 PG），元数据/POM模式通过。runtime打包、持久back-channel index/replay及撤销sink/worker仍待完；历史RT补偿仍后置，见[W02 §11](w02-security-state-contract.md#11-w02-d暂存公开sdk-http刷新2026-10-11)。

- **W02-E持久back-channel index/replay（2026-10-11）：**V7作用域sid屏障/原子end及已知作业、digest执行租约/回执通过**25新增真实PG**；普通89＋独立69＝**158项零失败/错误/跳过**（132 PG），两SDK模式通过，含本地RS256/篡改fixture。guard/replay自动清理、撤销sink/worker及runtime/浏览器仍待完，见[W02 §12](w02-security-state-contract.md#12-w02-e持久back-channel-sid屏障与replay2026-10-11)。

- **W02-F已知Token撤销执行（2026-10-11）：**V8原client绑定、公开持久sink/来源合并、keyed-HMAC去重、有界HTTP/租约/重试/终态、秘密擦除/维护通过**36新增HTTP/PG**；普通89＋独立105＝**194项零失败/错误/跳过**（168 PG），两SDK模式通过。runtime调度/打包、session/refresh历史保留及真实浏览器仍待完，见[W02 §13](w02-security-state-contract.md#13-w02-f已知token撤销执行与有界维护2026-10-11)。用户测试SSO `https://lasso.ruomeng.tech` Discovery已只读检查，下一W03独立client/origin/back-channel准备。

- **D1-A 实现（2026-10-08）：**七字段 SSO 消费端及 V3 持久 epoch/代次屏障已验，后端 47 项零跳过；固定 .20261007.1 SDK 哈希/公开接口/依赖检查在元数据及 POM-only 消费下通过。无 OIDC/入站/业务路由，真实 SSO/客户端/主机恢复、会话/证据失效及活动/非活动执行待完；见 D1 第 5 节与后端 README。

- [SSO 跨 Session 交接](sso-integration-handoff.md)：SSO-01～06 已重合检查并纳入统一 D1 排期，记录职责及交付/验收证据。本 Session 只修改 LASLOG/VCPlugin，SSO/starter 全部由另一 Session 负责。
- [SSO 架构与后续交付](sso-architecture-and-roadmap.md)：Mermaid 系统图、职责/协议链路、最新 D1-A 边界，以及修复/接入两条工作流；汇总交接/主计划，不另建重复任务。

- **认证因素：**[ADR-0023](adr/0023-use-password-reauthentication-without-mfa-in-v1.md) 已确认 V1 不要求 MFA；高风险二次认证、初始化/恢复采用近期 SSO 密码，保留主机确认/权限/审计。D1 需核验新鲜度接入，不补第二因素。

- [D1 身份/会话/入站](d1-identity-onboarding-contract.md)：三道检查、会话级 Token/持久安全作业、ADR-0024 重启结束本地登录、一分钟观测、邀请及密码证据；仍为草案，未实现实际登录/邀请。
- [SSO 历史状态/问题汇总](research/sso-status-and-plan-2026-10-02.md)：2026-10-02 原问题快照及 126/20 证据；当前状态已由固定开发回传/交接更新，不能用原全未关闭表作为今天的问题状态。

- **D0：**新建/归档/新数据已确认、基础可运行，响应/错误/请求 ID/分页参数/版本工具有测试；持久游标/幂等仍待实现。starter 源码及本地制品交付已验证，未进入运行时或托管发布。[ADR-0022](adr/0022-build-laslog-v1-as-an-independent-modular-backend.md)/[工程](d0-engineering-baseline.md) 保留门槛，D0/D1 不全算完成；旧实现只在 backup 参考。

- [V1 设计与交付计划](v1-design-delivery-plan.md)：R01–R16 逐项对应阶段、交付物和实现前完成条件，并映射上一版实施计划。先 D0 工程/公共契约与 D1 SSO/入站，D2 服务器授权，D3 网关决策与原型；D4 首条集成，D5 其他业务，D6 上线准备。页面随各域设计，不统一推迟到开发后；本计划不代替未决产品取舍。

- [Minecraft 网关 API 字段契约](minecraft-gateway-api.md)：请求/响应、身份依据、网页确认、离线通行证、逐目标准入、有序事件。字段和示例可供评审，不代表已实现接口或平台公共规范已冻结。

- [Minecraft 认证接管方案](minecraft-authentication-takeover.md)：建议由 LASVCPlugin 单一接管，支持配置 Paper/Limbo 等待后端，明确现有插件、事件边界、早期握手观测和分阶段切换。独立插件路线仍需验证，不代表已替换生产认证。

- [Minecraft 网关技术契约](minecraft-gateway-contract.md)：记录模型、并发绑定、网关/浏览器 API、管理员切换、Paper 等待及转服。尚未冻结或实现；已确认的 5 分钟重试窗口与建议中的官方资料缓存时长分别标注。

V1 先交付 SSO 身份、平台访客/成员、Minecraft 访问、白名单、项目协作、作品、公告、投票以及必要的审计和生命周期治理。邮箱服务、你画我猜、2–10GB 大文件和项目-服务器关联不在 V1。
