# LAS LOG V1 权限矩阵

V67/catalog t03-platform-a1新增已实现platform.minecraft_connection.manage，SYSTEM_ROLE/PLATFORM_ADMIN不可委派：selectedgateway有界confirmed历史inspect及exact单条global END，不bulk/admin绑定/SSO。mutation/重放须同发起login15m密码、理由/确认/version/key/currentrole，GET不加；ownerAvailable跟真实onboarding+gateway+execution。与网关credential及V63本人END分开，不授服管全VC结束，见[契约](t03-platform-connection-end-contract.md)。

V69/catalog `t03-scoped-source-a1`：V68 [`server.session.end`](t03-scoped-connection-end-contract.md) 不可委派，SCOPED_ASSIGNMENT/SERVER/SERVER_ADMIN；只对执行时仍在管理服的同一 native 到达生效，须理由、确认、当前版本、幂等键及发起 login 15 分钟内密码。未知／别处／已换代不动作，不回退全局 END。V69 [`platform.minecraft_source.investigate`](minecraft-network-source-contract.md) 不可委派，SYSTEM_ROLE/PLATFORM/PLATFORM_ADMIN；完整未到期来源只在近期密码、理由、确认及必需审计下披露。`server.session.read` 只见有关联的掩码来源。

V66[retry writer](t19-t20-legacy-retry-window-contract.md)不加human能力或密码，仅复用当前authenticated gateway exact native原RESULT；另正常current time/process/attempt/namehead证明事务才授临时选路。terminal safe END不授window/identity/physical权。unknown/CLOSED/旧/UUID_HINT/既定route不开，原事实/绝对期限不重放成新权。

V65/catalog `t17-legacy-a1`新增已实现minecraft.authentication_route.change，SYSTEM_ROLE/PLATFORM_ADMIN、不可委派/授访客。仅当前平台admin legacy CLEAR/明确SWITCH，理由/精确影响/确认/version/key/audit及mutation/重放发起login15m密码，GET不加。不给admin绑定CRUD或SSO权，绑定仍现self-only合同；ownerAvailable跟真实onboarding+gateway-login服务，锁内无external lookup，不同owner/未知官方资料拒绝，见[契约](t17-legacy-route-governance-contract.md)。

T03本人切片（2026-11-19／V63）复用BASELINE/SELF `session.self.manage`，明确结束存储归本人且已确认的一条Minecraft连接，不加近期密码。当前login/SSO/epoch/profile、Origin/CSRF、已检查version、确认、幂等、必需audit与exact operation-command mapping均保留。不得随手加近期密码，只对真正高危操作要求；不取消独立已定解绑/调查/治理门槛。不增服管写路由或历史ALLOW写权限，catalog不变，见[契约](t03-own-minecraft-connection-end-contract.md)。

T09 源码（2026-11-05／未发布本地 V50／t09-a2）在治理、继承审阅及显式干预外接通真实已认证项目创建／当前纯文本资料。用户已批准名称1–64 Unicode codepoints、可选摘要≤500、无其他字段，产品决策门槛解除。此轮先后端 API 里程碑，前端资料整合暂停／部分完成，不声称整个 T09／浏览器／部署验收；不批准未来 T10／T11 内容／存储或项目到服务器／游戏权，见 [T09 契约](t09-project-governance-contract.md)。

T01／T06集成（2026-11-05）：既有`platform.gateway.manage`仍为固定不可委派SYSTEM_ROLE／PLATFORM_ADMIN。list／detail当前权限、mutation近期密码／CSRF／If-Match／key／原因确认均不变；凭据UI已按首次秘密／终态撤销／pending消费（174复核unit＋15受影响browser／静态HTTP，最终零failure／error／skip）。默认完整分发不授新权限，feature opt-in及所属授权仍必需；host无SDK／OAuth2／BFF。无catalog／schema变更。

T07（2026-11-05／V46）不增能力或恢复／reset API。共享clock fault使安全readiness不可用、拒依赖proof当前授权，仅受控重启恢复；已知撤销／terminal／physical capture窄owner工作仍持久，不供新权。既有发起login15分钟密码／CSRF／Origin／所属授权不变，见[契约](session-e-time-authority-contract.md)／ADR0039。

T16（2026-11-05／V47）目录`t16-a1`／49：BASELINE/SELF session.self.manage本片实现current代可用local-browser inventory／精确本人END；minecraft.identity_link.self.manage此处仅本人ACTIVE link/account READ。无admin代查／visitor授予委派／SSO或game终止／unlink／时长政策。当前SSO/login/epoch/platform、原始5分钟purpose保密cursor、body管理CAS／幂等／必需audit／exact target cookie-container均所属owner检查，见[本人安全契约](session-m-own-security-contract.md)。

T02/T14（2026-11-05／V48／目录`t02-t14-a1`／50）：server.session.read已实现SCOPED_ASSIGNMENT/SERVER/SERVER_ADMIN，现platform继承或有效serverrole，真实ServerAuthority owner/explanation含archived保留历史；own读session.self.manage的storedconfirmedowner。picker只已有ACTIVEserver GRANT目的，不新全站directory权。retention/retainedALLOW SQL先filter后分页，不推T03断开或在线权威，见[契约](session-b-minecraft-connections-contract.md)。

T17／V49 OFFLINE释放保原current owner/近期密码/存档交接合同及wire/key/history；V64在同minecraft.identity_link.self.manage下独立实现已批准**PREMIUM**解绑：已检查exact link代次、一个确认、POST/重放均发起login900秒密码，detail/status/by-key GET不需密码。不接OFFLINE save ack；仅断精确附L1 owners，不按同UUID归属pending。独立operation/map/retention及旧attempt cutoff保护后来claimant。不增key/catalog或管理员冒用，legacy仍未实现。见[OFFLINE](t17-offline-identity-release-contract.md)／[PREMIUM](t17-premium-identity-release-contract.md)。

T21 same-complete-facts替换不增capability／catalog／schema；protected事务核完整stored SSO state／epoch／effects eligibility及原proof与locked-current期限。同query替换不是可复用ALLOW，完整同DENIED仍可供既有内部安全owner；human caller仍核当前SSO decision／login／platform／resource。不同state／expired watermark／缺原proof不能用旧capture授权，见[SSO事务契约](w06-sso-security-fence-contract.md)。



2026-11-03[网关端点](gateway-endpoints-contract.md)／ADR-0038，V45不增能力，仍`w09-a1`／47。网关只能发现自身VC目标，发现不能绑定业务身份。私有端点读取及绑定／解绑复用`platform.gateway.manage`；变更须原login近期密码／理由／确认／端点版本。scope由绑定派生，服务器管理员无网关绑定权。后端解析目标名，不是可复用玩家权；端点变化排既有pending执行，不造物理ACK。

2026-11-01[工作空间重组](workspace-ui-contract.md)，V44：个人／参与者／管理路由不增能力，仍`w09-a1`／47。会话／入站导航仅展示，后端所属操作检查继续生效。固定管理者用`/manage/servers`，平台区要求当前管理员状态，参与者卡片不授白名单；网关列表／执行UI只读。固定密码返回页不运输命令或建立权威，V44仅改持久化返回约束。

[W09-J](w09-configured-plugin-entry-contract.md)仅改插件接线，仍V43／47。配置mapping及`/laslog`玩家操作是请求而非授予；后端确认后自动入服仍须当前准入，未知配置／provider／来源拒绝。固定P provider复用原gateway Bearer／owner command并必须启close journal，无新增外部service或human能力。

[W09-I](w09-natural-expiry-contract.md)仍V43／47能力。自然到期是SYSTEM所属既有领域工作，不增人类execute-now或插件权限；剩余独立支持保gameplay，末来源消失排既有确切owner指令。tick／来源DB状态本身不能报告物理执行。独立调度覆盖和6／89真实在线检查保留ADR-0037失联无期限pending政策。

[W09-H](w09-native-closure-recovery-contract.md)／ADR-0037在V43保47能力。physical-close lookup核当前gateway Bearer／确切handle owner，无须已撤target scope；UNKNOWN不泄他人证据。journal重投仅恢复已观察历史关闭，不授human principal／game admission／reauth evidence。LASLOG失联保既有gameplay但拒依赖当前权威的新入服／转服；收紧仍pending，不承诺失联有限物理执行SLA。

[W09-G](w09-game-reduction-reporting-contract.md)在V42保47能力。执行检查复用ban管理／确切holder、server inspect、platform-access admin、visitor管理／确切holder、gateway管理；当前caller保护汇总，不给raw connection或可复用grant。subject汇总覆盖内部link／SSO失效，不增unlink／SSO mutation权。来源操作202／pending及18／184 native active关闭已验；revoked gateway旧key仍401，未决执行仍pending。

[W09-F](w09-gateway-execution-command-contract.md)／ADR-0036不增能力／目录（`w09-a1`／47，V41）。poll／read／ACK核当前gateway及确切connection／native归属，清理无需已撤目标scope。人类execution status复用当前权益管理或确切持有人权，不授准入。权益结束202／pending与applied回执分开，不改detail ETag。10／96 native验已送达owner迟到ALLOW／active关闭边界，未送达／全生产覆盖仍pending。

[W09-E](w09-positive-paper-transfer-contract.md)补真实Paper到达，不增能力。本地owner／target／permit不能执行尚未送达owner的远端缩权；8／73矩阵明确复现R11并标production-commit-not-ready。插件83通过，仍V40／目录47；按ADR-0006报告游戏缩权执行前仍须持久屏障／物理ACK。

[W09-D](w09-direct-minecraft-admission-contract.md)／ADR-0035：gateway所属确认连接直接申请当前目标准入，无Join Pass签发能力。V40增有序决定／防重用key，目录仍47。ALLOW／重放核当前SSO／绑定／分支／scope／server／ban／support，确认不等server资格。普通658／选定BFF93／插件80／browser-native6／68通过，正向物理commit／撤权另有门槛。

W09-C 集成（2026-10-28）：[真实确认闭环](w09-minecraft-browser-confirmation-contract.md)用实际 native／Limbo／静态页面／BFF／PG 验机器挑战投递、当前浏览器 owner 确认及后续机器读取。首次交付／重试替换、错误 owner、到期／关闭／重连和同标签页新链接不授予或转移权限。目录仍 `w09-a1`／47，确认不授 offline session／pass 或目标准入。6场景／64条具名检查、插件78及前端157unit／5项 browser通过；SSO 测试身份明确为合成 fixture。

W09-C 本地确认加固：[契约](w09-minecraft-browser-confirmation-contract.md)，V39，目录仍 `w09-a1`／47。可信 native PREMIUM 结果仅在当前 SSO／平台／分支检查下确认既有有效绑定主体，不授目标服访问。OFFLINE 每条新连接仍须当前 owner 确认，缺 legacy 路由须浏览器 owner 确认；已确认读取及登记重放继续检查当前 SSO／绑定／路由。完整普通636及选定 BFF93通过，下文 B 的 pending-only 范围为历史。

W09-B（2026-10-27）：[真实attempt-connection持久](w09-login-attempt-connection-contract.md)，V38／仍`w09-a1`／47。已认证gateway仅建自己attempt-nativefact-pendingconnection及结束确切handle-record，replay-commit前重核current机器身份；native成功不等人工绑定／server资格，登记仍BIND_IDENTITY／AWAITING_CONFIRMATION，无pass-session-admission ALLOW。883 backend-native＋plugin74及10realbackend-native模式通过，不增人工能力／route-write政策／token权限。

当前W09-A（2026-10-27）：[网关服务凭据](w09-gateway-service-credentials-contract.md)／[ADR-0033](adr/0033-use-laslog-managed-single-gateway-credentials.md)，**V37／`w09-a1`／47定义**。`platform.gateway.manage`为不可委派SYSTEM_ROLE／PLATFORM_ADMIN管理，list-detail核当前权限，签发轮换撤销scope mutation另需原登录近期密码／reason-confirm／version-idempotency。每gateway独立随机单凭据，替换立即停旧，service owning transaction重核current scope-generation，browser cookie不授service身份。860 JVM-SDK-BFF-host零skip及前端154unit／5受影响browser通过；只交付service身份管理，不等玩家登录绑定准入／生产接管，下文W08-W07为历史批次。

| 已实现能力 | 来源／作用域 | 可授访客／委派 | 执行条件 |
| --- | --- | --- | --- |
| `platform.gateway.manage` | SYSTEM_ROLE／PLATFORM_ADMIN／PLATFORM | 否／否 | 当前平台管理员；mutation原登录近期密码、理由确认、版本与幂等；service身份不能治理自己 |

[W08-O §20](w08-gateway-evidence.md)只消费server权威identity-session-target，local phase／permit不是人工service能力／远端grant，game输入不能供browser确认。不改token目录权，仍V36／`w07-p1`／46，真实service-native-waiting接线有门槛。

[W08-P §21](w08-gateway-evidence.md)以进程内backend port验隔离actual-native／Limbo接线（15／210、TCP0）。fixture state-read-ID及terminal local receipt不授人工service能力／真实归属／target grant；认证service-browser及正向native commit仍待验，V36／`w07-p1`／46不变。

[W08-N §19](w08-gateway-evidence.md)recent观察／generation选择不是人工service权限或游戏许可，recent／expiry都不证明物理live／close，fixture producer替换无权挤占／踢既有player。不增能力目录，仍V36／`w07-p1`／46，产品service门槛保留。

[W08-M §18](w08-gateway-evidence.md)journal恢复只观察／提交原历史fixture操作；锁／fingerprint／forced frame／旧receipt／尾修复不授service／人工权、不证明live／绑定／游戏准入。显式fixture resubmit／repair不是管理员能力，目录仍V36／`w07-p1`／46。

[W08-L §17](w08-gateway-evidence.md)的collector receipt／历史／fixture当前鉴权不授人工业务能力；观察stream ID不是LASLOG登记connection，历史commit／GET不复活native或授window／绑定／目标。生产service scope／鉴权仍R10，目录V36／`w07-p1`／46不变。

[W08-K §16](w08-gateway-evidence.md)只提供local声明回执／登记顺序；plugin ID不是人工／service主体，匹配receipt不是持久／远端接受、浏览器绑定或目标准入。不增能力或identity token权限，仍V36／`w07-p1`／46，R02／R03显式保留。

[W08-J §15](w08-gateway-evidence.md)修复已测native拒绝后PreLogin泄漏，不交付身份绑定／service登记／consumer ACK或游戏权。PENDING／OBSERVER_UNAVAILABLE关闭不开重试窗口；不改权限目录，仍V36／`w07-p1`／46，R02／R03分开。

[W08-I §14](w08-gateway-evidence.md)实证observer异常后future仍可正常、native track拒绝后仍可PreLogin；两者都不是consumer成功ACK／native准入，更不授人工／service／绑定／窗口／游戏权。不增能力或改目录，仍V36／`w07-p1`／46，R02／R03分开。

[W08-H §13](w08-gateway-evidence.md)只接受实验封装还原／输入兼容，外部anchor摘要／精确制品／公开签名／不兼容拒绝均不授人工／service／绑定／窗口／游戏权。不增权限，仍V36／`w07-p1`／46；R02／R03／提供者／真实service门槛分开。

[W08-G §12](w08-gateway-evidence.md)在完整Java源码构建中增实验native响应／secure-profile校验，结构合法、构建可复现、合成session成功或local完成均不授LASLOG人工／service／绑定／窗口／游戏能力。不增权限、不启生产提供者，仍V36／`w07-p1`／46。

[W08-F §11](w08-gateway-evidence.md)强制实验native登记完整性及local delivery-health拒绝，本地handler完成／native登记成功不授人工／service／绑定／窗口／游戏权。正对照仍独立目标拒绝、TCP0；timeout／overflow明确未确认／丢失，不是授权。目录仍V36／`w07-p1`／46。

[W08-E §10](w08-gateway-evidence.md)仅在已改代理实验观测native handle／结果。opaque handle、合成`SESSION_VERIFIED`、offline-established snapshot或close均不授人工／service／绑定／窗口／目标能力。受支持交付及身份完整性强制仍缺，目录仍V36／`w07-p1`／46。

[W08-D §9](w08-gateway-evidence.md)只增诊断原因差分，不增能力或窗口权限。fixture status、crypto拒绝、重复HTTP及unknown关闭均不授身份／绑定／目标权；建议native hook不是已签service凭据或已接受提供者。仍V36／`w07-p1`／46。

[W08-C §8](w08-gateway-evidence.md)仅记录本地引用identity关联。已关联attempt／profile／Player不授身份证明、SSO／人工权限、LASLOG签发连接、重试窗口权或目标准入。未知／到期关联不得按相同名字UUID猜；仍V36／`w07-p1`／46，提供者／service门槛仍开。

[W08-B2](w08-gateway-evidence.md)为离线合成身份及独立固定拒绝夹具；modern forwarding、Paper JoinGame、原DeluxeHub ConnectOther均不授LASLOG权限。拒目标留等待仅限定执行链证据，非service凭据／生产准入。仍V36／`w07-p1`／46。

[W08-B1](w08-gateway-evidence.md)不加权限／目录revision。Limbo进入提示释放、协议login-success和Rememberme上次服偏好均非业务认证或准入；恢复的初始目标仍须未来协调器等待分类及当前逐目标准入。仍V36／`w07-p1`／46，合成夹具不授人工权限。

[W08-A网关观测](w08-gateway-evidence.md)不新增能力、服务权限或游戏ALLOW。合成HTTP／profile证据、等待／进度观测及本地attemptId均非身份证明、LASLOG签发connectionId或准入。目录仍V36／`w07-p1`／46；网关scope及提供者接入仍服从D3门槛。

当前[W07-P](w07-business-text-retention-contract.md)／[ADR-0032](adr/0032-retain-ended-business-text-for-two-years.md)：**V36／w07-p1／46定义**，不新增人工能力。原本人／作用域／平台读取明确缺省合资格到期文字，仍保决定来源actor；当前表示tag绑定适用命令但不改授权业务revision。仅固定系统lane可清文字，无人工提前删保全、无导出扩权。837 JVM／SDK／BFF／host零失败错误跳过及153unit+148browser通过，下文O及更早为历史；内容真实生产及完整W07门槛仍开。

当前[W07-O](w07-retention-audit-export-contract.md)／[ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)：V35／**`w07-o1`／46定义**，既有规范键`platform.audit.export`接SYSTEM_ROLE／PLATFORM_ADMIN。当前普通平台管理员／成员未暂停、精确SSO-login-epoch／原login15分钟密码、理由确认／UTC区间筛选，仅导保留期普通元数据CSV：31天／1000条／4MiB，无自由理由凭据正文／通用调查读取。文件前必需不可变两年生成证据；聚合保留状态不授人工清理／提前删／手动保全。822 JVM／SDK／BFF／host零失败错误跳过及145unit+145browser通过，下文N及更早为历史，其他owner保留完整恢复游戏仍开。

当前[W07-N](w07-server-deletion-contract.md)／[ADR-0030](adr/0030-separate-server-suppression-database-from-business-restores.md)：V34／**`w07-n1`／45定义**，增加`server.deletion.request/cancel/hold` SYSTEM_ROLE／SERVER_PLATFORM_ADMIN。仅当前平台管理员治理归档root／请求精确版本／理由确认；REQUEST／UNHOLD原login近期密码，CANCEL／HOLD无额外密码。hold保原30天截止，执行无人工execute能力，独立追加清理重放墓碑不授权限。入站须验证独立库配置／重放，默认探针及未配置领域不暴露删除owner。798 JVM／SDK／BFF／host零失败／错误／跳过及141unit+141browser通过，下文M及更早为历史，全平台保留／生产恢复／游戏仍独立。

当前[W07-M](w07-whitelist-reminders-contract.md)／[ADR-0029](adr/0029-remind-current-whitelist-support-union.md)：V33／**`w07-m1`／42定义**，新增`notification.self.preferences.update` BASELINE／SELF。已入站未暂停非终态本人经当前SSO／login／epoch／平台门槛，只能检查并明确修改全局普通白名单提醒，精确偏好If-Match／确认／必需90天最小审计，无额外密码或管理员代改。`notification.self.read`覆盖本人偏好读取和安全历史提醒元数据。内部并集截止阶段投递不授人类或游戏权，安全生命周期不受开关影响。778 JVM／SDK／BFF／host零失败／错误／跳过及137unit+136browser通过；下文L及更早为历史。

当前[W07-L](w07-member-invitation-entitlements-contract.md)：V32／**`w07-l1`／41定义**。`platform.invitation.manage`仍仅当前普通平台管理员，附加成员邀请签发另须原login近期密码／理由确认／检查server版本，不可范围委派。验证邀请的入站／target／当前账号确认仅允许用途限定的附加可用服当前规则展示，检查不授一般服务器／内容权限。原子兑换即使已有访客来源也新增独立MEMBER_INVITATION来源，封存签发者与本人确认归因分开；待审／封禁／归档／到期／旧确认仍阻止，已是成员不消耗、已完成回执不重新升级授予。753 JVM／SDK／BFF／host及133unit+132browser通过，游戏／真实环境及完整W07仍开，下文K及更早为历史。

当前[W07-K](w07-multiple-entitlements-contract.md)／[ADR-0028](adr/0028-preserve-independent-whitelist-entitlement-sources.md)：V31／**`w07-k1`／41定义**。既有授予／读取／审核／续期键治理独立来源及当前支持并集。直接授予可明确新增来源、不覆盖旧来源，仍不能绕待审／当前资格／封禁／版本／理由确认；初始申请仍须无有效支持，续期选择精确来源ID版本。移除／放弃只结束该来源和绑定续期，剩余支持可继续。派生时间投影原子／可重建、非权限令牌，原期限及当前成员／访客支持须检查，封禁归档SSO平台限制另行覆盖。本人汇总为私有BASELINE关系读取，已知他人汇总须实际本服管理权。735 JVM／SDK／BFF／host及129unit+128browser通过；邀请附加授予与物理游戏执行仍后续。下文J及更早证据为历史。

当前为[W07-J](w07-server-archive-contract.md)：V30／**`w07-j1`／41定义**，接入规范键`server.lifecycle.archive/restore` SYSTEM_ROLE／SERVER_PLATFORM_ADMIN。仅当前平台管理员凭原login近期密码／理由确认／server If-Match变更；归档中范围管理员保配置／生命周期历史只读与封禁／解封／申诉治理，绝无生命周期权。归档关闭全部待审初始续期CLOSED／SERVER_ARCHIVED、不新增冷却；恢复仍PAUSED／不复活。资格／白名单／配置建立不能绕归档，独立记录／期限保留。已验720 JVM／SDK／BFF／host及125unit+125browser；物理游戏ACK／永久删除抑制及完整W07／M2仍开放。下文I及更早证据为历史。

[W07-I](w07-visitor-qualification-contract.md) 取代下文访客 owner 待接边界：V29／`w07-i1`，仍39定义。只有平台管理员独立授权／封存邀请可授 `server.access.qualify`；真实 SERVER 存储只支持此键，`server.content.read` 仍不可用。申请／续期解释来源可为 MEMBERSHIP 或 VISITOR_ASSIGNMENT，绝非可复用 ALLOW。命令固定 MEMBER／VISITOR 来源，检查独立支持／封禁／规则／版本及期限。最后支持结束权益并关闭待审访客申请、不新增冷却；升级保来源依赖，降级结束 MEMBER 记录并关闭待审工作，保独立访客授权和封禁；手动结束先对账，不虚构手动成功／冷却。本地698 JVM／SDK／BFF／host及120unit+120browser通过；物理游戏执行、内容及完整 W07／M2仍为所属门槛。H及更早总数为历史。

[W07-H](w07-ban-appeal-contract.md)为当前本地已验**`w07-h1`/39定义**，server.ban.manage/ban_appeal.review实际scope／继承SERVER_ADMIN，本人ban_appeal.submit BASELINE/SERVER_SELF。禁止selfcreate/lift/review，platform继承不绕；create须reason-confirm/serverversion/key无额外pwd，lift/ACCEPT原login近期pwd/exactban-appealversion/currentScope。reject/withdraw同ban7d、statement2000/firstterminal，ban独立保权益跨member变化。create SYSTEM拒exactpendinginitial-renewal，currentban阻submit/approve/directgrant/extend，cooldownwaiver不绕。673后端SDK-BFF-host与116unit+116browser通过，candidate只source，完整visitor/lifecycle-game仍所属，下文G及更早历史。

[W07-G](w07-renewal-contract.md)为当前本地已验**`w07-g1`/36定义**，新增`server.whitelist.renew` MEMBERSHIP/SERVER_APPLICATION。本人submit须有效定期MEMBER源／精确30d窗口／currentrules-OPEN/noPending或同服cooldown/serverversion-originalrevision，无额外pwd。scope／继承review同时绑定原权益currentrevision与appversion：到期前同IDextend，自然到期后新建审批记录，不改原source/history。remove/surrender同tx关pendingrenewal无新cooldown，demotion关所有。645后端SDK-BFF-host及108unit+108browser过；candidate只source，ban/visitor/lifecycle-game仍所属，下文F及更早release历史。

[W07-F](w07-extension-cooldown-contract.md)是当前本地已验**`w07-f1`/35定义**，加入`server.whitelist_entitlement.extend`（实际scope／继承SERVER_ADMIN，无额外pwd）及`server.whitelist_cooldown.end`（仅SYSTEM_ROLE/SERVER_PLATFORM_ADMIN、原login近期pwd）。extend只对当前有效定期MEMBER记录设置更晚expiry或明确无限期，无terminal复活或source改写；cooldownend须serverversion／exact已检查来源digest／reason-confirm，仅豁免这些sourceID，不免未来cooldown或ban。620后端/SDK/BFF/host及100unit+100browser通过，renewal申请/visitor-ban/game仍所属；下文E及更早release总数为历史。

[W07-E](w07-entitlement-governance-contract.md)历史交付**`w07-e1`/33定义**。grant/remove用实际fixedserver scope或platform继承；`server.whitelist.surrender`为本人BASELINE/SERVER_SELF，非代其他holder治理。directMEMBERgrant须reason-confirm/serverIfMatch/key/currenteligibleTarget、无pending/effective权益，无额外pwd；adminremove须原login近期pwd/reason-confirm/entitlementIfMatch，保APPROVED/source并加7d重新申请cooldown。own surrender须warning-confirm/精确version，无新cooldown或额外pwd、不抹旧cooldown。candidate仍只source；F上文已交extension/exactcooldown结束，renewal/visitor-ban/game仍所属。

[W07-D](w07-whitelist-review-contract.md)历史交付**`w07-d1`/30定义**，actualfixedscope/平台继承接`server.whitelist_application.review`，currentactor-target/note-confirm/appIfMatch/finaldeadline。普通review无额外pwd，reject/selfapprove须reason，firstterminal不改写；approve原子建独立MEMBER权益、无限期或UTCexpiry。own结果历史仅本人、effective权益阻initialsubmit、reject7d；无条件server-entitlements cleanup结束demotion成员权益，直接expiry＋SYSTEM对账。D未交separatereviewerrole/visitor资格/directgrant-ban/gameALLOW；E上文已交directgrant/ending治理。

[W07-C](w07-whitelist-application-contract.md)历史交付**`w07-c1`/29定义**，新增`server.application_intake.manage`、`server.whitelist.apply`、`server.relationship.self.read`、`server.whitelist.withdraw`。apply为member source候选，实际submit须OPEN/currentrules本人ack/noSUBMITTED/no24hwithdrawcooldown；后续D/E加effective权益阻挡及reject/remove7d冷却。statement≤2000码点。ownread/withdraw逐记录检查归属，无admin替人撤回。intakeactualscope/继承admin/reason-confirm-ETag、无额外pwd；demotion无新cooldown原子closepending。C未授review/entitlement/ban/visitor/game，B/A同为历史release。

[W07-B](w07-rules-acceptance-contract.md)历史release为`w07-b1`/25定义，新增`server.rules.self.accept` BASELINE/SERVER_PARTICIPANT，只在currentmember或独立合资格visitor受众内本人明确ack，非adminrole/delegatedgrant或替人同意。B本地先交member预览接受，SERVERvisitorowner须完整qualification/entitlementhook后接。规则纯文案，新版仅后续application/renewal/invitationentitlement确认，发布本身不影响已有白名单。bodyID-version/IfMatch/confirm/account-login/participant受众须全查，普通本人ack无recentpwd。

[W07-A](w07-server-management-contract.md)历史交付**`w07-a1`/24定义**，真实接入`server.create`、`server.administrator.manage`、`server.profile.update`、`server.rules.manage`、`server.resources.manage`。当前合资格platformadmin继承日常管理，A给effective member Server Administrator exactserver三普通配置key、不能任同级；后续C–E增加intake/review/entitlement治理。create/rolechange须原login近期pwd，普通配置编辑不额外要求；version-confirm/currentSSO-login/suspension-expiry/audit仍检查。登记`servers`后demotion原子结束已交role。配置本身非visitorqualification/content/whitelist/gameauthority；下文W06-C为此前release边界。

## 判定模型

[W06-C](w06-authorization-catalog-contract.md)提供发布受控`w06-c1`目录及currentauthority解释。19定义含实际self/platform来源、7VISITOR path与2未接入member定义；invite/profile/notification/visitor管理source检查及visitor key验证共用。解释仅source类别/验证revision/recheckdeadline，CANDIDATE是path候选authority非完整operation或可复用ALLOW。own解释BASELINE，known-other解释currentordinaryadmin/platform.authorization.explain，最小90d accessaudit，无private text-session-password。actualresource/member-owner-role-admin policy仍所属，inheritance/permission规则不变。

- [W06-B](w06-sso-reconciliation-contract.md)提供当前browser/knownprincipal来源的内部去重query执行，不授humanauthority。current普通admin仅可读aggregate对账status，visitor/member/recovery-only无运维view，不泄露subject/credential。rate/lease/observation/task完成非profile/role/resource/gamegrant。用户定100active/1000known与24小时inactive发现为本地验收目标；liveSSO/game执行及永久domain删除仍独立。

[W06-A](w06-sso-security-fence-contract.md)将可信SSO DENIED/epoch变化应用于精确subject/issuer全部本地安全状态，含token/password/recovery，阻止恢复后旧initialcallback复活。可逆限制保business关系，恢复资格只可由新verifiedlogin使用。query故障/conflict不伪造拒绝，无newrole/key/grant；metadata/worker完成非gameALLOW或物理disconnectACK。活动/非活动调度、永久domain删除及game执行仍独立门槛。

[W05-H](w05-scoped-invitation-contract.md)扩展`platform.invitation.manage`：普通admin明确确认、原login近期密码签发不可变7key访客快照。明确接受原子应用trusted source assignment，不冒充访客持有`platform.visitor_access.manage`，无newrole/key/member/admin。历史回放不续grant、link终止不撤已commit授权。owner scope/deadline及必需audit/outbox检查覆盖最终工作。actualowner仍absent，scoped签发不可用，metadata非resource/gameALLOW。

[W05-G](w05-visitor-assignment-contract.md)逐人`platform.visitor_access.manage`仅固定7key/exactownerscope，ordinaryadmin-pwd/reason-confirm-revision；contentadmission独立/poll.vote另read，time-owner-authority收缩先于后续use，SYSTEM expiry无人类subject。actualdomain仍absent、catalog不可用/mutationblocked非任意UUID。fullresourceenforcement待，record非member-admin-whitelist-game。

[资料](w05-profile-contract.md)：`profile.self.read/update` 仍是当前已入站访客和成员的本人基线。本人的展示文本、头像和联系方式写入共享强 ETag，不代改他人、不更改权限。已知主体展示另有受众：合资格成员可读显示名、纯文本简介、头像，访客看他人仅可读头像有无及字节。匿名、未入站、暂停、终态、旧登录均无资料读权。QQ 不进入展示或普通成员元数据；仅本人或具有当前 `platform.membership.manage` 且在发起登录内有近期密码的管理员可通过专门接口查阅，必须确认、给理由并提交审计。

[W05-E](w05-access-governance-contract.md)成员移除`platform.membership.manage`及暂停恢复`platform.access_suspension.manage`，普通usableadmin/原loginpwd/reason-confirm/revision-impact。暂停保stored关系拒protecteduse，恢复只restriction，降级保profile撤admin+registeredcleanup同tx，lastusable保护/missing-changed残留拒绝。visitorgrant/futuregame所属，无newkey/directpromotion。

[W05-D](w05-notification-contract.md)现`notification.self.read`限已存在nonterminal/未暂停visitor-member/currentSSO-login-epoch，本人list-read/GET不ack/unknown-other404、unentered-recoveryidentity不授inbox。ordinaryadmin aggregatebacklog属原platformadministration非别人inbox/content。localdedup独立于先前businessfacts，无newkey/email/content权限。

[W05-C](w05-administrator-governance-contract.md)本地`platform.administrator.manage`：当前usable普通admin/原login近期pwd/knownmember/reason-confirm-expectedrevision/事务lastusable。permanentminimal+两年reason/outbox同fact即时commit；recovery/identity/display不授任命，suspension/demotion/scopedgrant/notifydelivery待。

[W05-A](w05-entry-invitation-contract.md)显式入站/基础邀请，`platform.invitation.manage`逐操作要求当前member/未暂停/active admin。明确兑换仅visitor/member，无admin/scopedgrant；减权先exclusivegate，完整cleanup后续。

[W05-B](w05-host-recovery-contract.md)原login/password绑定bootstrap/recovery、runtime Windows/Linux adapter。OSreceipt+LASLOG先于明确activation，恢复无继承权限/不能邀请；只ownaudit/adminstate与host确认后建立自身/暂停不可用/关闭。唯一建立结束/max1h、无newkey/Tokengrant。Linux native已验，Windows/targethost/SSO/普通治理待完。

[W04-B](w04-password-evidence-contract.md)仅发起login密码新鲜度，900秒不授identity切换/资格入站/角色能力，所属command与当前authority/resource重查，前端/callback自动执行不替代，不增permission/grant/MFA。

[W04-A](w04-bff-runtime-contract.md)只显式启认证/本会话/CSRF/退出协议，不由identity/proof授资格/邀请/成员角色/动作/近期密码，业务网关仍拒绝。sid退出/global OP state不代表全部游戏结束，W04-B/W05/W06负责余门槛，权限键/授予不变。

[W03 Nuxt](w03-frontend-foundation-contract.md)只导航/会话展示，中间件/已登录快照/SDK `businessPermissions`不授成员/角色/动作权限，舍弃该map。CSRF/OIDC/入站/领域门槛仍归W04后续，权限键/授予不变。

D0 [工程](d0-engineering-baseline.md)与[公共 API](common-api-contract.md)提案不新增权限或授予来源。会话、游标、ID、预期版本、幂等记录都不是业务权威；认证/二次认证接入仍由 D1 决定。

新后端非探针默认拒绝，不建立管理员/成员或服务准入。健康响应仅表运行准备，不是业务资格；归档角色/白名单不导入为新权限。

D1-A 在 opt-in 开关后保存限定 epoch 的 SSO 观测。陌生 epoch 持久阻断整个 issuer，直到携带预期本地代次及恢复 epoch 的新鲜显式协调查询；退役/屏障前响应不能恢复权限。有效 ALLOWED 只满足另行认证主体的账号状态前提，不提供入站/角色或目标操作权限；最小永久删除证据跨代次切换保留。W06-A现原子失效本地login/client/password/boundrecovery并阻止旧callback；完整领域清理、host协调恢复和game执行仍待。两者均不新增业务权限。

按 [ADR-0023](adr/0023-use-password-reauthentication-without-mfa-in-v1.md)，V1 不要求 MFA。所有既有二次认证均指近期 SSO 密码认证，加当前业务权限；不提供默认首管理员。OIDC 受限会话不能绕过入站/初始化。D1 仍要验证新鲜度，不新增第二因素。

已确认近期密码认证可复用 15 分钟，仅限发起操作的浏览器/独立登录会话。SSO 已验证的签名 auth_time 流程只是接入前置能力，不自动授予 LASLOG 权限；本地会话关联、精确到期和撤销仍由 D1 实现验证。Token 刷新不重新起算。

ADR-0024 规定初期业务进程重启结束本地浏览器登录和近期证据；新的普通 SSO 登录不授业务角色或新二次认证窗口。当前权限与新关联密码流程分别检查，本决定不改变权限键/授权。

[W02-A/B内部保管](w02-security-state-contract.md)保存受限会话元数据、加密client、已提交刷新意图/CAS、结果回执和待执行撤销意图并拒绝旧启动代次。存储handle/fixture既不验证OIDC身份，也不授权`session.self.manage`；启用不授路由/资料/角色/近期密码证据，SDK/HTTP/远端执行验收仍待完成，权限键/授予不变。

W02-C暂存initial-client/HttpSession适配已用公开SDK/PG fixture验证所有权/结束，不验证真实认证或`session.self.manage`；类排除于基础runtime，不增加路由/能力/授予，refresh、持久back-channel/作业执行及真实验收仍按各自门槛完成。

W02-D暂存refresh增加实际有限HTTP/PG证据，验证会话级intent/CAS、拒绝/迟到Token处理；不授路由/角色/入站，不从刷新claim推导业务权限或密码证据，仍排除于基础runtime。持久back-channel/worker及真实验收待完，权限键/授予不变。

W02-E持久保存已验证`(issuer,registrationId,sid)`本地失效屏障和digest投递租约/回执；sid退出不扩大为主体/账户全局或Minecraft结束，replay成功不授账号资格/入站/业务权限，也不证明OP撤销。SDK controller/PG/本地签名fixture为暂存验收，不是公共生产路由；权限键/授予不变，worker/清理及真实集成仍待完。

W02-F已知Token task绑定原issuer/client/registration、按hint/HMAC去重，旧缺client身份不套用另一client凭据。ACKNOWLEDGED为RFC7009响应回执，不是资格/业务权限或未知family清理；维护不恢复登录/授予，不删除未完成安全作业，runtime调度/浏览器/运维验收仍待完。用户测试SSO Discovery只表协议可用，不授认证人类/client权限，能力目录不变。

用户于2026-10-11接受受期限约束的远端遗留并后置历史RT补偿；本地拒绝仍必需，前驱撤销HTTP 200不能恢复登录或证明未知后继family清理。family删除与client/sid范围back-channel失效各有范围，两者均不授业务权限或自动授权账户全局/游戏结束。该优化不改变权限键/授予，也不作为接入门槛；见[SSO-02 §3.2](sso-integration-handoff.md#32-sso-02验收细化刷新结果丢失)。

独立 SSO service-access 事件延期，初始接入使用第一方认证的带版本资格查询；Back-channel Logout 不提供账号资格或业务权限。仅查询的阶段安排不放宽一分钟观察/拒绝要求或永久删除规则；D1/D3 须验证查询补偿、主动刷新及无活动主体对账。

每次受保护操作都根据“授权主体、动作、权威目标资源、权威作用域、当前限制”重新判定。角色、成员关系、负责人关系或访客分配只提供候选权限，不能绕过 SSO/平台状态、暂停、封禁、生命周期、到期或删除等待期。默认拒绝；作用域必须由资源所属服务从权威数据推导，不能信任客户端传入。

权限键只代表一个稳定业务能力，不代表某个资源实例。

## 权限来源

- `BASELINE`：所有可使用 LAS LOG 的已准入主体都有的自助能力，不能逐项授予/撤销；完全阻止使用应使用平台访问暂停。
- `MEMBERSHIP`：由有效平台成员关系产生，不是可分配角色。
- `SYSTEM_ROLE`：发布受控的系统角色。V1 只有平台管理员和按服务器固定的服务器管理员。
- `SCOPED_ASSIGNMENT`：限定在一台服务器或一个项目的角色分配。
- `VISITOR_ASSIGNMENT`：明确允许授予访客、带资源作用域和可选到期时间的分配。
- `SERVICE_ASSIGNMENT`：给指定非人类服务主体的集成权限。

## 平台与自助

| 权限键 | 来源 | 访客 | 成员 | 平台管理员 | 边界 |
| --- | --- | ---: | ---: | ---: | --- |
| `profile.self.read/update` | BASELINE | 是 | 是 | 是 | 只读/改自己的 LAS LOG 资料 |
| `notification.self.read` | BASELINE | 是 | 是 | 是 | 查看、确认自己的通知 |
| `notification.self.preferences.update` | BASELINE | 是 | 是 | 是 | 仅修改本人全局普通白名单提醒；精确版本／确认／审计，无额外密码，不静音安全生命周期、不代改他人。 |
| `session.self.manage` | BASELINE | 是 | 是 | 是 | 管理自己的 LAS LOG 会话和 Minecraft 连接，不管理 SSO 会话 |
| `authorization.self.explain` | BASELINE | 是 | 是 | 是 | 解释自己的有效判定，不泄露受限证据 |
| `platform.content.read` | MEMBERSHIP | 否 | 是 | 是 | 普通已发布平台/服务器成员受众内容；永不授予访客 |
| `project.create` | MEMBERSHIP | 否 | 是 | 是 | 需有效成员且未被禁止创建项目 |
| `platform.invitation.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 创建、查看、撤销访客链接和成员邀请 |
| `platform.visitor_access.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 建立、延长、缩短、移除访客分配 |
| `platform.membership.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 成员准入/移除（升级仍由本人接受邀请）；可明确查阅当前合资格成员 QQ，须发起登录内近期密码、理由、确认及审计。 |
| `platform.access_suspension.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 带理由、通知、审计地暂停/恢复平台访问 |
| `platform.administrator.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 管理平台管理员且至少保留一名可用管理员 |
| `platform.audit.read/export` | SYSTEM_ROLE | 否 | 否 | 是 | 查看/导出平台审计；导出需二次认证 |
| `platform.authorization.explain` | SYSTEM_ROLE | 否 | 否 | 是 | 解释他人的 LAS LOG 判定，不冒用其会话 |

V1 不设置独立的邀请管理员、成员管理员或审计管理员。平台管理员继承服务器和项目业务权限，但日常介入仍须遵守理由、通知、二次认证和审计要求。Recovery Administrator 是短期主机授权，不属于本矩阵，也不能继承平台业务权力。

## 服务器生命周期（仅平台管理员）

全局权限草案 `minecraft.authentication_route.change` 来源为 `SYSTEM_ROLE`，仅平台管理员管理已有的无 UUID 兼容路由，需理由、影响说明和审计；不是对 UUID 分支的模式限制（ADR-0021）。用户只可申请，范围管理员和网关不持有人类治理权限，不转移绑定、权限或存档。清理还是直接切换、最终权限键、申请及冲突处理仍在讨论，此草案键不替代最终决定。

| 权限键 | 作用 |
| --- | --- |
| `server.create` | 创建受管服务器及初始配置 |
| `server.lifecycle.archive/restore` | 均须原login近期密码／理由确认／server版本；归档关闭待审无新冷却，恢复仍PAUSED／不复活 |
| `server.deletion.request/cancel/hold` | 仅平台管理员：归档后等待绝对30天；REQUEST／UNHOLD近期密码，CANCEL／HOLD无额外密码；全需理由确认和双版本，hold保原截止，EXECUTING不可取消，无人工执行绕过。 |
| `server.administrator.manage` | 任命、到期或撤销指定服务器的固定服务器管理员 |
| `platform.gateway.manage` | W09-A已实现gateway级凭据轮换／server范围管理，取代早期建议名`server.credential.rotate`，不另发布逐server credential key |

删除等待期结束由受控保留流程执行，不设置人工“立即执行删除”权限。

## 服务器管理员（每台服务器固定作用域）

服务器管理员可管理本服务器的普通资料、规则、资源、申请入口、白名单申请/授予/延长/移除、服务器封禁/申诉、连接、公告和投票。W07-K直接授予可新增独立来源，延长／移除仅精确一条；移除后的7d新申请冷却不取消其他有效来源，主体级禁入使用封禁。成员及合资格访客来源保持独立：

`server.profile.update`、`server.rules.manage`、`server.resources.manage`、`server.application_intake.manage`、`server.whitelist_application.review`、`server.whitelist_entitlement.grant/extend/remove`、`server.ban.manage`、`server.ban_appeal.review`、`server.session.read/end`、`server.audit.read`、`server.announcement.manage`、`server.poll.manage`。

他们不能创建/归档/删除服务器、任命管理员、轮换网关凭据或管理项目。可自审/自授予自己的白名单，但必须标记自审并审计；不能对自己施加/解除封禁或审核自己的封禁申诉，需另一名服务器管理员或平台管理员。服务器归档后普通配置、角色及白名单建立／延长停止，但封禁／解封／申诉治理与本人申诉按原限制继续，解封不覆盖归档；独立自动到期及历史读取继续，恢复不会自动开放申请入口。

W07-E本地MEMBER直接授予须reason-confirm/currenteligibleTarget/serverIfMatch/key且无pending或effective权益，无额外pwd。行政移除须原login近期pwd／理由确认／精确权益version，加7d重新申请cooldown并保原审批／来源历史与必需通知审计；F接入下述extend，visitor仍待完整owner。

W07-F直接延长`server.whitelist_entitlement.extend`沿用actualscope／平台继承，须有效定期MEMBER权益、更晚expiry或明确无限期、reason-confirm/entitlementIfMatch/currenttarget/audit-intent，无额外pwd。独立`server.whitelist_cooldown.end`仅SYSTEM_ROLE/SERVER_PLATFORM_ADMIN，**不在服务器管理员固定role内**：原login近期pwd/reason-confirm/serverIfMatch/exactsourceDigest，仅免已查sourceID、不授白名单或ban绕过。

## 服务器参与者自助

| 权限键 | 成员 | 访客 | 备注 |
| --- | ---: | ---: | --- |
| `minecraft.identity_link.self.manage` | 是 | 是 | 按对应模式的挑战规则查看、完成/解除自己的正版或离线 UUID 绑定；不能覆盖未释放的他人绑定 |
| `server.relationship.self.read` | 是 | 是 | 查看自己的申请、资格、冷却、封禁、申诉及公开结果 |
| `server.rules.self.accept` | 是 | 需独立有效`server.access.qualify` | 本人明确接受当前不可变规则，不授qualification/白名单/game；参与者展示同受众 |
| `server.whitelist.apply` | 是 | 需 `server.access.qualify` | 还需入口开放、本人接受当前规则、无封禁/冷却或已有有效权益 |
| `server.whitelist.renew` | 是 | 需 `server.access.qualify` | 明确本人精确来源ID版本／原资格／有效定期／30d窗口／本人currentruleack／OPEN／无待审或冷却／server版本／说明确认，无额外pwd |
| `server.whitelist.withdraw` | 本人SUBMITTED | 本人SUBMITTED | 明确本人撤回＋checkedapplicationversion，同服24h重新申请冷却，无管理员替人撤回 |
| `server.whitelist.surrender` | 是 | 是 | 本人精确来源版本／warning-confirm，无额外pwd或新cooldown；其他来源及旧cooldown／ban／visitorassignment仍独立 |
| `server.ban_appeal.submit` | 是 | 是 | 本人有效ban/version/statement≤2000/confirm-key/onepending，同ban reject-withdraw7d，无额外pwd或虚构member/visitor资格 |

访客白名单资格只有在至少一个匹配的 `server.access.qualify` 有效时才有效；服务器管理员只能处理已合资格的白名单业务，不能扩大访客外层范围。

## Minecraft 网关服务权限

ADR-0035 移除此前规划但未进入已实现47键目录的 `server.offline_join_pass.issue`。浏览器owner确认及目标准入资格继续要求，不新增独立签票权限或接口；`minecraft.access.evaluate`从已存确认连接推导身份／owner，不接受请求自报人类／UUID。

每台网关是仅限自己服务器的 `SERVICE_ASSIGNMENT`：

`minecraft.binding_challenge.create`（创建身份绑定或离线连接确认挑战；模式和身份来自网关，创建挑战不占用或覆盖绑定）、`minecraft.access.evaluate`（请求服务器+UUID+连接的权威判定）、`minecraft.connection.report`（报告连接生命周期和最小来源信号）、`minecraft.disconnect.execute`（执行属于自己的断开指令）。服务凭据不与人类账号共享。

## 项目成员与治理

| 权限键 | 负责人 | 项目管理员 | 普通成员/角色 | 平台管理员 |
| --- | --- | --- | --- | --- |
| `project.member.manage` | 是 | 仅被委派时 | 否 | 介入 |
| `project.member_invitation.respond` | 否 | 否 | 受邀者本人 | 否 |
| `project.membership.leave` | 是（先退出负责人） | 是 | 是 | 否，仅本人退出 |
| `project.profile.update` | 是 | 仅被委派时 | 否 | 介入 |
| `project.role_assignment.manage` | 是 | 仅被委派时 | 否 | 介入 |
| `project.role_definition.manage` | 是 | 否 | 否 | 介入 |
| `project.administrator.manage` | 是 | 否 | 否 | 介入 |
| `project.owner.manage` | 所有负责人一致同意 | 否 | 否 | 仅强制介入 |
| `project.visibility.manage` | 是 | 否 | 否 | 介入 |
| `project.visitor_admission.manage` | 是 | 否 | 否 | 介入 |
| `project.lifecycle.archive/restore` | 是 | 否 | 否 | 介入 |
| `project.deletion.request/cancel` | 是 | 否 | 否 | 代表负责人介入 |
| `project.deletion.hold`、`project.suspension.manage` | 否 | 否 | 否 | 是 |
| `project.audit.read` | 是 | 无通用审计；仅所管理资源历史 | 否 | 有界继承审阅 |

项目负责人自动拥有项目内全部权限；管理员角色只能从发布时允许委派的能力中选择。普通角色可被标记为管理员可分配，但项目管理员不能给自己加角色、任命同级、创建新管理员层级、转移负责人或越出项目作用域。所有角色分配可选到期，负责人不会自动到期。V1 无项目-服务器关联权限。

普通成员准入仍须邀请并由当前有效平台成员接受，不能由管理者直接添加；受邀者失败不消耗或转让邀请，邀请原始有效期七天。唯一直接建立成员关系的窄例外是下述以特定唯一负责人丧失原因归档的零负责人恢复。普通成员退出结束依赖角色/管理员分配；负责人先走仅结束负责人关系的独立 owner-exit，再显式退出成员关系。普通成员移除不能悄悄改变负责人。

### T09 已实现源码路径与审阅边界

上表资料／创建政策现有真实已批准源码路径，未来内容所属仍不可用；当前 t09-a2 项目治理定义为：

| 精确权限键 | 来源／PROJECT 路径 | 可委派 |
|---|---|---|
| `project.member.manage`、`project.role_assignment.manage`、`project.profile.update` | `SCOPED_ASSIGNMENT`／`PROJECT_ADMIN` | 是，仅配置后的有效管理员，不授普通角色 |
| `project.member_invitation.respond`、`project.membership.leave` | `BASELINE`／`PROJECT_SELF` | 否，仅本人精确目标/关系 |
| `project.role_definition.manage`、`project.administrator.manage`、`project.owner.manage`、`project.visibility.manage`、`project.visitor_admission.manage`、`project.lifecycle.archive`、`project.lifecycle.restore`、`project.deletion.request`、`project.deletion.cancel` | `SCOPED_ASSIGNMENT`／`PROJECT_OWNER` | 否 |
| `project.deletion.hold`、`project.suspension.manage` | `SYSTEM_ROLE`／`PROJECT_PLATFORM_ADMIN` | 否 |
| `project.audit.read` | `SCOPED_ASSIGNMENT`／`PROJECT_READ`；合法平台审阅继承 `SYSTEM_ROLE` | 否 |

六来源仍 BASELINE、MEMBERSHIP、SYSTEM_ROLE、SCOPED_ASSIGNMENT、VISITOR_ASSIGNMENT、SERVICE_ASSIGNMENT，保有限精确派发，不重构 enum／来源。project.content.read 保 VISITOR_ASSIGNMENT／VISITOR＋准入／生命周期。原 project.create 现 implemented=true、MEMBERSHIP／PLATFORM scope／PROJECT_CREATE path、不可委派，核有效平台成员／无有效创建限制；新增 project.profile.update implemented=true、SCOPED_ASSIGNMENT／PROJECT／PROJECT_ADMIN，仅管理员配置可委派。普通资料写另核可变／版本／If-Match／key；平台只审阅须显式 PUT /platform/projects/{p}/interventions/profile 加 context／reason，不冒充负责人，无额外近期密码。profileUpdate 来源独立 mutable；PROFILE 精确 history 须 resourceId=projectId／当前资料权限，member.manage／role_assignment.manage 不替代，不保旧／新资料文本。未来内容键不可授，解释非复用 permit。

当前合资格平台管理员可无干预理由、近期密码地读取治理、成员/负责人名册、管理者邀请详情、角色定义/配置/分配、负责人提案/响应和合法业务审计/历史。读取仍核当前 SSO/登录/平台、精确项目/资源及保留期限，只披露业务 DTO，不授普通负责人/委派写权限，也不披露受保护选票、Minecraft 来源或平台安全材料。

实际平台写类别走显式干预接口：成员邀请/移除、角色/管理员治理、强制负责人移除/窄恢复、可见性/准入、归档/恢复，以及代表负责人的删除请求/取消。每次要求适用 context/理由、已检查版本/确认、必需审计及负责人通知意图；目标准入/状态限制继续有效。普通退出和邀请响应仍限本人，平台不能冒充。每次负责人新增批准、强制移除、恢复任命和删除发起使用发起登录 900 秒近期密码证据，不给普通治理或读取增加统一密码门槛。

普通新增负责人要求候选人是已有合资格项目成员，在项目锁及 `ownerSetVersion` 下获所有当前负责人一致同意；提案无人工到期，集合变化使旧待决同意失效。主动退出/强制移除拒绝移走最后一人。只有 `SOLE_OWNER_DELETED` 或 `SOLE_OWNER_DEMOTED` 归档且零负责人时可显式原子创建新成员记录及 `PLATFORM_INTERVENTION_REPLACEMENT` 负责人，不复活记录、不自动恢复/解除暂停/重置删除/授其他角色。

项目根删除仍按原两年期限保留必需最小不可变业务审计、可见性尝试和负责人同意证据，读取逻辑到期、由既有 BUSINESS 通道清理。已删除项目审计/历史及最小墓碑仅当前平台审阅可见，不是前负责人 ACL。本源码映射不声称最终测试、浏览器、部署或整个 T09 验收通过。


## 作品能力

已批准T10/T11 catalog `t10-t11-a1`干净切换，实现/证据另见[状态](project-status-and-backlog.md)及[作品合同](work-management.md)。六个Source保持不变，精确闭合定义不按prefix推权。

| 精确键 | 来源/作用域/路径 | 委派 |
|---|---|---|
| work.create | MEMBERSHIP/PLATFORM/WORK_CREATE | 否，当前Member创建本人PERSONAL |
| work.edit/publish/archive/visibility.manage/visitor_admission.manage/attribution.manage/draft.delete/deletion.request/deletion.cancel | BASELINE/WORK/WORK_OWNER | 否，个人owner；SYSTEM_ROLE只能显式干预候选 |
| work.attribution.respond/withdraw | BASELINE/WORK/WORK_SELF | 否，精确本人请求/关系，不授一般read/manage |
| work.deletion.hold | SYSTEM_ROLE/WORK/WORK_PLATFORM_ADMIN | 否 |
| project.work.create/edit/publish/archive/attribution.manage/draft.delete六个精确键 | SCOPED_ASSIGNMENT/PROJECT/PROJECT_WORK | 是，ORDINARY、assignable；管理员配置亦允许 |
| project.work.deletion.request/cancel | SCOPED_ASSIGNMENT/PROJECT/PROJECT_OWNER | 否，OWNER_RESERVED |
| work.read | 既有VISITOR_ASSIGNMENT/WORK/VISITOR | 个人作品双门槛，不增第八访客键 |

ordinary只允许六个work业务键；admin配置原member.manage/role_assignment.manage/profile.update三键加六个。未知/治理不能混入ordinary。platform.content.read仍未实现为整个内容域能力，不能以作品Member受众读取冒充全域安装。

WORK解释绑定精确WORK resourceId；project.work.*绑定PROJECT resourceId=projectId，child执行另查work.projectId；PLATFORM创建无resourceId。WORK_SELF仅BASELINE；WORK_OWNER及project work owner/business路径可显式SYSTEM_ROLE干预候选，不授普通admin写旁路。所有写保CURRENT_STATE_ON_EXECUTION/OPERATION_VALIDATION/CONFIRMATION_VERSION_AUDIT，删除request另OPERATION_SPECIFIC_PASSWORD。

manager-read仅edit/publish/archive/attribution.manage/draft.delete五键当前支持并集，不含create。PROJECT DRAFT精确creator仍有同项目create支持仅授read（含unpublish），不增mutable/edit/publish或UNUSED/summary/MANAGEMENT/audit/无关pending；失成员/角色/expiry及父read/暂停/删除屏障照常。署名不授read/manage。

READABLE当前可读；MANAGEABLE当前manager/owner/platform管理授权含冻结摘要，不代表每项可写；MINE为当前可读且personal owner=caller或project immutable creator=caller，加入/拥有/管理项目或署名不纳入他人作品。退出后本人创建的published仅在仍有正常受众read时留MINE；筛选只收窄，cursor绑定relationship。有用途文件随当前work read，UNUSED/summary需manager-read。读取不授权写。

## 公告能力

- `platform.announcement.manage`：平台管理员管理平台公告。
- `server.announcement.manage`：该服务器服务器管理员或平台管理员管理服务器公告。
- `project.announcement.manage`：项目负责人，或被配置委派的项目管理员管理项目公告；普通角色不能获得。
- 成员通过 `platform.content.read` 读取普通平台/服务器公告；访客必须同时有 `announcement.read`（单条公告）或 `project.content.read`（项目公告）和对应公告/项目的访客受众准入。

公告管理不授予服务器资格、投票或其他作用域权限；失去管理角色立即失权，创建者没有永久覆盖权。草稿、撤回版本和历史修订需相应审计/安全调查权限才能查看。

## 投票能力

- `platform.poll.manage`：平台管理员。
- `server.poll.manage`：目标服务器服务器管理员或平台管理员。
- `project.poll.manage`：项目负责人，或配置委派的项目管理员。
- 成员投票资格分别来自平台成员、服务器有效资格或项目成员；管理员身份本身不产生投票资格。
- 访客读取需要 `poll.read` + 投票访客准入；访客投票还需 `poll.vote` 且仍满足投票契约，`poll.vote` 不包含读取权。
- 管理员遵守与普通参与者相同的结果显示时间，不能预览隐藏结果；受保护选票详情只能通过平台安全调查、二次认证、理由和不可变审计访问。
- 决策投票通过只记录治理结论，不自动授予角色、白名单、封禁、归档、删除或结束会话。

## 访客能力目录与双重门槛

| 权限键 | 作用域 | 内容/资格侧门槛 |
| --- | --- | --- |
| `server.content.read` | 一台服务器 | 该条公告/投票受众包含访客 |
| `project.content.read` | 一个项目 | 负责人打开项目访客准入；公告/投票还需自身受众包含访客 |
| `work.read` | 一件个人作品 | 作品所有者打开访客准入 |
| `announcement.read` | 一条公告 | 公告管理者把访客加入受众 |
| `poll.read` | 一项投票 | 已发布投票的冻结受众包含访客 |
| `poll.vote` | 一项投票 | 冻结投票契约允许访客投票，且另有读取权 |
| `server.access.qualify` | 一台服务器 | 这是访问资格门槛，不是内容准入 |

`platform.content.read` 永远不在访客链接/分配中。访客读取每次都同时检查“匹配有效分配”和“内容所有者/管理者开启准入”；任一缺失、到期、缩短、移除或关闭都立即拒绝。`poll.vote` 不包含 `poll.read`，`server.content.read` 不包含 `server.access.qualify`，资格也不包含白名单。

## 审计、删除与恢复

- `audit.self.read`：只能看已向自己披露且脱敏的记录。
- `server.audit.read`：服务器管理员限本服务器；平台管理员可跨服务器。
- `project.audit.read`：项目负责人和平台管理员；项目管理员无通用审计，只看自己管理资源历史和操作回执。
- `platform.audit.read/export`：仅平台管理员；导出需二次认证并审计查询、理由、范围和结果。
- `platform.security_investigation.read`：平台管理员临时读取明确授权的完整 IP、他人受保护选票关联或受限撤回内容。
- `server/project/work.deletion.hold`：平台管理员对相应删除根设置/解除理由化 hold。
- Recovery Administrator 只能执行受限主机恢复动作，不能读取普通业务或导出审计。

### 内容受限调查实现边界——2026-11-17

`platform.security_investigation.read`每次核当前有效平台Member/Administrator，不是普通内容管理或`platform.audit.read/export`。真实owner仅读取指定公告仍保留修订，或指定受保护投票principal的有界签名分页选票。每次须具体理由、明确确认、本次发起login内15分钟密码证据。正常无/过期密码证据返回`403 RECENT_AUTHENTICATION_REQUIRED`；custody/DB/session不可获取仍按原认证不可用契约处理。旧调查成功、回执或文件descriptor不产生未来披露权。

历史附件使用独立JSON POST携带精确revision/理由/确认，再核同一当前权限及revision/file引用后私有流式响应；不以普通下载旁路历史权限。成功和拒绝尝试均须精确证据private不可变访问审计及配套平台审计，必需审计写失败绝不披露。过期逻辑在worker清理前已拒绝。

有效CLOSED受保护投票关闭后两个UTC日历年，系统原子将最终selection迁入新随机UUID记录，不保actor、原接受时间/UUIDv7顺序或旧→新map，并毁全部可重连回执/key/fingerprint/投票audit/通知链。近期调查event不提前删：原event ID、调查actor、时间、outcome保到自身原两年期限；只在精确内部hard-cutoff context清poll/subject/自由reason及中央target/before/after关联。这是受管关联到期，不是管理员改审计；安全事件不得延长该最终关联硬期限。

UTC日历年按各自锚点计算；闰日附近，较早vote审计/回执可能比final关联硬期限稍晚到期。此时不提前删原事件：只在精确受管hard-cutoff清poll/target/关系/自由reason；原actor最小receipt返回`pollId:null`且无选择/披露权，key fingerprint销毁。原actor/time/outcome及原期限保留，到自身期限才正常清，不延长protected关联，也不允许回执重建选择。

**V1范围决定，2026-11-18：**任何角色均不获得事件确认/保留WRITE、手动延期或独立证据保管权限。`platform.security_investigation.read`只在既有保留和删除边界内受审计读取，不续期限、不暗留业务副本。既有server/project/work删除hold独立保留，不暂停按年龄保留到期或protected去关联。这是明确排除出V1，不是尚未实现的发布门槛；见[ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)。


## 跨域强制规则

审计对人类管理员只追加不可改；任何主体不得冒用用户会话。平台管理员继承不绕过 SSO 拒绝、主体永久删除、平台暂停、服务器封禁、访客双门槛、投票隐私或删除等待期。权限减少必须在成功响应前生效；依赖服务故障不产生新权限，缓存过期且无法确认时受保护操作 fail closed；已建立 Minecraft 连接遵循其独立可用性规则。每个服务主体独立、限作用域、可撤销，不得获得人类管理员角色。
