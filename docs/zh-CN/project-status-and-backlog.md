# 当前实现状态与待办总表

- 快照：2026-11-04，本地时钟故障运行恢复及后续方案讨论之后。
- [English](../project-status-and-backlog.md) · [多 AI 并行任务书](session-delivery-plan.md)。
- 范围：活动 LASLOG 后端／前端与 LASVCPlugin。LASSSO 是独立 owner 的依赖，本文不是对其仓库的新审计或发布认证；归档应用不算当前功能实现。
- 本次盘点／分工不实现新功能、不启动实现session；之后的仓库基线验证独立记录于第5节，不部署变化、不改真人运行环境。

## 1. 如何理解“完成”

**本地已实现**：所述切片有真实代码和已有本地验证，不代表整个域可生产发布。**部分完成**：只有较窄的后端／UI／runtime 切片。**未实现**：设计或基础占位不提供该功能。**待验收**：指定真人／部署验证不能由 fixture 替代。

源码核对：main 包为 `api/authorization/config/gateway/identity/persistence/platform/server`，ssoRuntime 有 authorization／gateway／identity／platform／server controller，无活动 project／work／announcement／poll 包或对应页面。Flyway 为 V1–V45；`CapabilityCatalog.VERSION` 为 `w09-a1`／47定义，owner 可用性和实际操作检查独立。完整网站打包仍需 `lasSsoBffRuntime=true`／BFF classifier。前端 gateway utility 只有登记／inventory／binding，无 rotate／revoke；`/me/security` 是当前浏览器／密码／退出，不是完整会话列表。

历史测试总数不能相加，也不按 controller／测试数编造完成百分比。旧 W 表格保留当期进度，可能含已取代的 Join Pass／手工映射术语；以当前 ADR／契约和本快照作为起点。

用户要求整理后的基线政策：提交活动源码／测试／文档／构建输入，排除私有runtime、生成输出及本机旧实现归档。184个原受跟踪应用文件与本地保留副本一致，原源码仍在Git历史（`df6e4de`）。当前实现已提交且两工作树干净后可从已审commit建worktree；否则仍按任务书交完整dirty-source快照。SDK／native引用二进制与真人秘密另行provision，不能整包复制ignored目录。

## 2. 已实现切片及剩余边界

| 区域 | 实际已交付 | 状态／剩余边界 | 主要证据／下一 owner |
| --- | --- | --- | --- |
| 工程基础 | Java21／Boot4.1.1／PG／Flyway／普通 MyBatis，API／错误／requestId／ETag／版本辅助，旧应用归档 | 本地已实现；完整签名 cursor／通用发现／OpenAPI 覆盖仍按消费者补 | common-api／persistence 契约；L／D |
| SSO 浏览器接入 | confidential BFF Code／PKCE／身份校验、自有安全 Cookie、CSRF／精确 Origin、安全回跳、退出入口 | 本地已实现；用户报告登录并用于初始化，完整双浏览器／密码／退出／back-channel 真人矩阵仍独立 | W04；I／R |
| 会话／安全保管 | 会话独占加密 client、refresh intent／CAS、不确定结果、sid／replay 屏障、已知 token 撤销任务、进程代次 | 依已接受已知 token 基线本地实现；本人全部会话管理 UI／API 和部分运维工具仍缺 | W02／W04；M／N |
| 近期密码 | 签名 auth_time、发起浏览器／login 关联、15分钟、有限单次事务、refresh 不延长 | 本地已实现；完整真人边界仍待验，时钟机制需 E | w04-password-evidence；E／I |
| SSO 账号状态 | 七字段查询、epoch／version 排序、denial fence、当前检查、有界活跃／非活跃对账、登记游戏连接活动源 | 本地已实现；真实 SSO 容量／游戏物理时限／restore 全验收未完 | W06；R／N |
| 平台入站／治理 | 成员／基础／作用域访客邀请、原子兑换、成员／管理员／暂停／降级、最后可用管理员保护 | 本地已实现；未来域须注册完整生命周期影响 | W05；F／H／J／K |
| 初始化／恢复 | 独立 non-Web host tool、host issue／浏览器 bind／确切 host confirm／activate、Windows／Linux 审计边界 | 本地已实现；用户完成首位管理员，生产目标主机恢复／保留演练仍待做 | w05-host-recovery；N／I |
| 本人资料 | 自有 displayName／bio、版本化明确编辑、安全展示 | 本地已实现；不等通用公开资料或 SSO 账号编辑 | w05-profile |
| 通知／审计 | 站内 inbox／outbox、已读、偏好、支持并集30／7／1天提醒、必需业务审计、有界元数据 CSV | 当前消费者本地已实现；通用调查／历史发现及新域事件仍缺 | W05／W07；L／F–K |
| 授权 | 当前平台／服务器路径、visitor owner、47项 release 目录、本人／管理员解释 | 已实现当前消费者；项目／内容／会话能力及资源 owner 随真实域接入 | CapabilityCatalog／权限矩阵；I／各域 |
| 受管服务器 | 配置／规则／链接／入口、固定服管、当前规则确认 | 本地前后端已实现；真人场景归 I | W07-A／B |
| 白名单申请 | 初始／续期提交／审核／撤回、不可变结果、规则同意、冷却／提前结束 | 本地已实现；不等实际游戏资格 | W07-C／D／F／G |
| 白名单支持 | 独立审批／直接／成员邀请来源、授予／结束／放弃／延长、派生并集、访客资格／到期 | 本地已实现；结束单来源不一定结束并集，真实 owner 执行另报 | W07-E／I／K／L／M及W09 |
| 封禁／申诉 | scoped ban、本人申诉、当前拒绝、自冲突、解除／接受密码门槛、到期／历史 | 本地已实现；真人 moderator／holder 游戏场景待验 | w07-ban-appeal；I |
| 服务器生命周期／删除 | 归档／恢复、30天删除／hold／cancel、独立抑制 DB、root purge／启动 replay | 本地已实现；全实例／最新 ledger／生产恢复未完 | W07-J／N；N |
| 保留清理 | 当前域90天／两年、依赖 pin、不可逆文字擦除、最小不可变证据 | 当前域已实现；未来正文／blob／选票保留未实现 | W07-O／P；F–K／N |
| 网关服务身份 | 独立唯一活动凭据、当前机器身份、create／rotate／revoke／版本／审计 API | 后端已实现；登记 UI 有，轮换／撤销 UI 缺 | W09-A／GatewayManagementController；A |
| 端点发现／绑定 | 稳定 gateway＋精确VC名字 inventory／CAS、明确业务绑定、派生 scope、版本准入 | 前后端／插件已实现；不自动建业务服，不手填目标 UUID 映射 | V45／ADR0038／endpoint 契约 |
| Minecraft 身份流程 | 真实 attempt／native fact／server connection ID、官方 profile 路由、分支浏览器绑定／确认 | 已实现验证路径；本人账号／绑定概览、unlink、legacy 管理流程未齐 | W09-B／C／ADR0034；M／C |
| 准入／执行 | 直接逐目标准入、转服排序／不可重用、owner floor、持久撤权 command、pending／status／物理回执 | 本地已实现；人类连接管理及受支持发布验收未齐 | W09-D／F／G；B／C／R |
| 插件入口 | 正常配置／启动／关闭、非阻塞协调、LASLOG HTTP、inventory、当前目标检查 | 固定 native-P／Limbo／758 已实现，标准／现代组合未支持 | W09-J／endpoint；C／P |
| 关闭／失联／到期 | 已观察 close 本地 journal／恢复、独立 closure ledger、最后来源自然到期；失联保已有／拒新 | 本地已验；未捕获 close 仍 unknown／pending，不证明断电／全恢复 | W09-H／I／ADR0037；N／R |
| 网站布局 | Nuxt 静态 SPA、个人／参与／管理空间、真实业务 panel、移动／键盘／错误／pending | 已交消费者本地实现；内容演示不能替代缺失域 | workspace-ui；A／B／F–M |
| 持续本地环境 | 真实 SSO registration、已初始化管理员、凭据接入代理、两 Paper、自动发现及合成 waiting／link／end 冒烟 | 已准备并完成运行恢复；真人确认／白名单／可用 gameplay 仍待验 | local-vc-management-test；I |

## 3. 明确未完成的工作

| 待办 | 状态 | 需要的具体产出 | 任务 |
| --- | --- | --- | --- |
| 网关轮换／撤销网站 | 后端已有 | 当前详情／版本、首次新秘密、明确确认／重试、终态撤销／pending UI | A |
| 人类 Minecraft 连接 | 只有机器 API | 本人／scope 鉴权有界 list／detail／disconnect，精确物理执行状态 | B |
| keepalive／provider／client | 已知失败／窄支持 | cold／handoff 可红诊断及修复；单独给受支持 native／来源／client 矩阵 | C1／C2 |
| 首次正版失败的离线重试窗口 | 有窗口读取／浏览器成功清理，不等完整failure-to-window writer | 先冻R02／R03失败／重触发，再权威建5分钟窗口并验跨网关／迟到事件 | Q1／Q2 |
| 默认完整应用制品 | 阶段性 opt-in | 正常完整后端制品／命令、host／probe／test 隔离、外部固定 SDK | D |
| 时间异常机制 | 当前1秒进程锁存，仅运行重启恢复 | 统一 time health／失效／恢复契约及首阶段实现，自动恢复另阶段 | E1／E2 |
| 项目治理／可见性 | 仅设计 | 成员／邀请、负责人／共识、角色／委派、可见性／干预／生命周期及页面 | F |
| 受限正文／附件 | 仅设计 | Markdown 白名单、私有 file staging／校验／引用／下载／孤儿恢复，真实消费者契约 | G配合H |
| 作品 | 仅设计 | 个人／项目所有权、发布／修订、署名同意、访客门槛、7天／root 删除 | H |
| 公告 | 仅设计 | 平台／服／项目受众／修订、pin／优先级／ack、撤回／历史／保留／页面 | J |
| 投票 | 仅设计 | 冻结契约、当前资格／选票、隐私／结果／quorum／关闭／取消／归档／保留／页面 | K |
| 已知主体发现／分页 | 明确ID／最近有界视图 | 本地 LASLOG 授权主体选择、真实签名 cursor 消费者、过滤计数／错误 | L1 |
| 受限调查／历史 | 导出不等调查 | 当前权限／密码／理由／审计／字段披露、有界且感知保留的访问 | L2 |
| 本人浏览器会话／MC身份 | 当前浏览器／密码／challenge | 本人LASLOG会话／结束、自有绑定／账号状态展示，unlink独立政策门槛 | M1／M2 |
| 恢复／运维 | 当前域／进程测试 | 完整域 DB／blob／suppression restore／latestness、health／告警／runbook／配置／容量／发布证据 | N |
| Paper waiting／AUTO | 仅Limbo路径 | 受限等待 adapter、选择／错误行为、全目标／不绕过／client 测试 | P |
| 活跃游戏SSO时效／全链路 | query／command分别实现 | 真实登记连接下查询到native效果／容量／失联／恢复有界证明 | R及I |
| 真人验收／发布 | 部分本地交互 | 人工矩阵、实际受支持组合、TLS／key／backup／RPO-RTO及明确发布决定 | I／N |

本人浏览器会话与 Minecraft 人类连接是设计中 `session.self.manage` 的不同切片；当前 `/me/security` 或未来仅 B 的 MC panel 均不完成两者。需求里的 gateway API 名称本身不授人类管理权限。main GatewayLoginService／GatewayLoginMapper消费已有retry window，MinecraftBindingMapper建已确认name route并清window；所查main实现未见自动failure-to-window writer，记录native失败不等该功能完成。

## 4. 时间异常：已确认方向与未实现政策

用户确认两阶段方向：先统一故障状态／安全就绪、精确失效和受控人工恢复，暂保检测阈值；之后才考虑有界可信向前校时的自动恢复。恢复不能延长／复活旧密码证据、challenge、准入或在途旧证明。

机制尚未实现。源码仍有 GatewayLoginClock、PasswordEvidenceCustody、SsoReconciliationService 各自启动原点1秒锁存，SSO observation 另有请求计时检查。18:02–18:03有序重启只恢复当前运行。自动阈值／可信依据／本地时间代次范围／提交屏障／恢复权限需 E 明确契约与 ADR 审阅；不以改 LASSSO 或擦持久 high-watermark 代替。

## 5. 本快照保留的验证证据

| 证据 | 证明什么 | 不证明什么 |
| --- | --- | --- |
| 2026-11-03端点交付：686普通后端／107选定EntryBff／109插件／166前端unit／171browser，记录零failure／error／skip | 当期本地切片及相关回归 | 本次新跑全套、所有SDK／BFF／host组合或完整V1 |
| 正常native7场景／104命名检查、1JUnit；capture `paper-transfer-4eb80620-aa67-4446-abb9-cc50d146096b` | 固定P／Limbo／Paper行为含held／active端点解绑 | 多104个JUnit、标准／现代支持、真人身份 |
| 更早transfer18／184、closure4／38、expiry6／89、confirmation6／68 | 各自当期fixture场景 | 每个当前构建的可相加新覆盖、全实例恢复 |
| 本地真人环境 | 真实管理员／gateway建立、发现、合成758等待／challenge／end | 真人确认／白名单审核／真实玩家可用到达 |
| 2026-11-04时钟运行恢复 | graceful restart、保V45／admin／配置、匿名入口及SSO／gateway worker恢复 | 机制改造、原已登录请求红绿、未来时间稳定 |

保留真实 cold Paper／Via unmatched keepalive 和 PaperVersionFetcher 外网超时失败，后续绿跑不代表修好。历史 `supportedProductionCommitReady=false` 仍保留，不宣称生产发布。

2026-11-04活动源码基线整理验证：新跑普通后端686、SDK adapter105、完整BFF175、独立host-tool12均零failure／error／skip；插件109＋引用制品6、前端166unit／171browser通过，lint／style／typecheck通过。普通后端build完成；插件build／native-provider打包及固定输入校验通过，未变编译／打包输出为UP-TO-DATE。后端组合命令在最后host阶段达到10分钟工具时限，确认无残留worker后独立host重跑通过；保留Hikari／Testcontainers关闭告警，不隐藏。整理仓库未新跑前端生产静态构建／native游戏矩阵／真人验收。runtime／key／world／私有归档均保留，基线提交不引入时间机制或业务行为变更。

## 6. 待决事项与明确排除

实现门槛：“记住我”时长／关浏览器行为、可选跨重启保登录、unlink风险／密码／撤权语义、legacy route reset／改模式／申请／冲突流程、R02／R03精确early failure／unknown／重触发、provider接口、自动时钟恢复政策、restore latestness机制、生产拓扑／容量／RPO-RTO。各域字段／搜索／API细节也须首个owner冻结。

已接受边界保留：V1无MFA门槛；发起login内近期密码15分钟；重启结束旧本地登录；无Join Pass；端点明确业务绑定；失联保已建立gameplay；插件不加独立外部服务／DB依赖。历史丢refresh后继family补偿已后置，不是发布阻塞。

不在V1：超有界附件的2–10GB／大文件分发、邮箱服务、你画我猜、项目与受管游戏服整合、旧业务数据迁移；归档凭据／权限不作新默认。

## 7. 推荐分配

按[任务书](session-delivery-plan.md)：完整源码隔离后先 **A／B／C／D／E＋I协调**。若只有4个实现名额，优先E／A／D并启动C；B先冻API，中央接入跟随E时间接口。C1／C2同provider owner或串行，E1／E2独立过门槛。

之后共享契约齐备可独立开F和L1，G／H围绕首个文件消费者协作；J／K等项目／内容接口稳定。M／P／Q／R／N都有独立门槛；N可提前准备恢复／runbook，最终restore／release等完整域。不能把所有角色塞进同一build树，本文也不自动授权启动实现。
