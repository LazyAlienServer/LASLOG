# 白名单管理

当前[W07-P](w07-business-text-retention-contract.md)／[ADR-0032](adr/0032-retain-ended-business-text-for-two-years.md)，V36／w07-p1／46，实现申请审核／精确权益归因／封禁申诉结束待办解决+两日历年政策及成员邀请跨服保护。仅不可逆文字清理，数字revision／决定规则来源actor／冷却封禁事实保留；逻辑过期和当前ETag mask先于worker，页面区分已清与原未填。837 JVM／SDK／BFF／host零跳过、153unit+148browser／完整module-POM静态V36隔离通过，下文快照为历史；游戏内容调查生产真实及完整W07仍独立。

当前[W07-N](w07-server-deletion-contract.md)：V34／`w07-n1`／45定义，归档后30天删除申请／取消／hold／解除、用户确认原截止与密码拆分、现有PG服务的独立恢复台账库、受控执行／root真实擦除墓碑／启动重放及明确治理历史页面。798 JVM／SDK／BFF／host零失败／错误／跳过及141unit+141browser通过，含真实旧业务备份重放、保其他来源profile。通用保留／生产整实例恢复／内容游戏真实验收仍开，下文M及更早为历史。

当前[W07-M提醒／偏好](w07-whitelist-reminders-contract.md)／[ADR-0029](adr/0029-remind-current-whitelist-support-union.md)：V33／`w07-m1`／42定义；778 JVM／SDK／BFF／host零失败／错误／跳过及137unit+136browser通过。当前并集30／7／1天、本人全局普通静音、只补最近阶段，回执审计outbox信箱原子／最终期限重查已交付。下文更早本地边界为历史；完整W07／M2、删除抑制保留／内容／游戏／真实验收仍开。

[W07-L](w07-member-invitation-entitlements-contract.md)新增独立MEMBER_INVITATION来源，无虚构申请／直接授予人；封存原签发者／理由／邀请与接受者精确当前规则分别不可变留证。用户确认签发须原login近期密码，普通接收逐服明确确认，成员／全部授予／名额／审计通知原子提交。已有来源及访客支持依赖保留，封禁／待审／归档／到期／旧规则不能绕，历史兑换不延长复活。一般规则预览仍限成员／合资格访客；邀请用途限定的规则展示仅已验证附加范围，不授内容读取。V32本地753项零跳过及133unit+132browser通过，游戏ACK仍独立。

W07-K／[ADR-0028](adr/0028-preserve-independent-whitelist-entitlement-sources.md)（2026-10-20）取代历史单来源持久化：同主体／服务器可有多条独立权益，当前支持取合资格来源并集，不覆盖合并记录。直接授予明确新增来源，仍不能绕待审申请。结束一条及其绑定续期不影响其他来源，长期结束后可保留有效短期来源。存在有效支持时仍禁止本人初始申请；续期绑定精确来源，封禁／归档／账号限制独立。[契约](w07-multiple-entitlements-contract.md)实现派生时间因子与当前期限检查，正向汇总不是游戏ALLOW。

## 本地实现边界——2026-10-16

最新[W07-H](w07-ban-appeal-contract.md)（2026-10-17）交独立serverban/ownappeal/currentexpiry及exactapplicationbarrier；create无额外pwd，manual lift/ACCEPT原login近期pwd。禁selfban-lift-review，施加者可审他人。create同tx SYSTEM拒pendinginitial-renewal/banref，保独立权益并阻initial-renewal/approve/directgrant-extend。appeal2000/onepending/firstterminal/reject-withdraw同ban7d，expiry/lift→MOOT无新cooldown。673后端SDK-BFF-host与116unit+116browser零skip过；physicalgame/fullvisitor/serverlifecycle-reminder-retention/liveSSO仍所属，下文此前切片历史。

最新[W07-G](w07-renewal-contract.md)交付精确到期前30d窗口内本人member续期submit-withdraw-review，复用currentrule/OPEN/onepending/cooldown/receipt/history。到期前批准同IDextend保原grant/source/application，自然到期后新建记录；review同时绑定originalcurrentrevision与appversion，自审须reason。用户确认remove/surrender同tx关pendingrenewal无新cooldown、自然expiry保待审；批准默认无限期或更晚UTC。645后端SDK-BFF-host及108unit+108browser零失败／错误／跳过通过，localcommit非gameACK。ban-appeal/visitor/serverlifecycle/reminder-retention/liveSSO-game仍所属，下文F/E边界历史。

最新[W07-F](w07-extension-cooldown-contract.md)交付当前有效定期MEMBER权益无额外pwd直接延至更晚UTC或无限期，保source/application归因与immutableextensionhistory；仅平台管理员可用原login近期pwd/reason-confirm/serverversion/sourceDigest提前结束exactcooldown来源，不免未来事件。620后端/SDK/BFF/host及100unit+100browser零skip通过；cooldown状态随时间敏感/no-store/无ETag，mutation绑定version和digest。renewal申请生命周期/30d窗口/ban/visitor/serverlifecycle-game-retention/liveSSO仍所属，下文此前切片边界为历史。

最新[W07-E](w07-entitlement-governance-contract.md)新增MEMBER directgrant/不可变实际grantor-reason-selfgrant，无虚构application；knowncurrenttarget/noPending/noEffective/serverversion/key必须。adminremove须原login近期pwd、reason-confirm/精确权益version，加7d冷却且保APPROVED历史；ownwarning-confirm/version surrender无新cooldown或额外pwd、不抹旧cooldown。expiry/demotion覆盖两source。594后端SDK-BFF-host及92unit+92browser零skip通过；localfact非physicalgameACK。E覆盖下文D的directgrant/ending待完边界，renewal-extend/cooldownoverride/ban/visitor/lifecycle-game-retention仍所属。

最新[W07-D](w07-whitelist-review-contract.md)已交exactscope memberAPPROVE/REJECT、不可变outcome-reviewer-note、独立审批来源MEMBER权益（默认无限期／明确expiry）、reject7d及own独立history。selfapprove须reason/自审audit，普通review无额外pwd；expiry/demotion结束权益不改APPROVED，requiredeffects同tx。仅localstate非physicalgameACK；directgrant/纠错ending/renewal-ban/visitor/game-lifecycle后续，旧C无review为历史。

最新[W07-C](w07-whitelist-application-contract.md)已交member-only本人currentruleack后initialsubmit、用户定statement≤2000码点、ownrecenthistory/detail、明确withdraw24h冷却及actualadmin OPEN/PAUSED。memberdemotion无rejectioncooldown原子closepending；提交非approve/entitlement，reviewer/renewal/权益-ban/visitor/game-lifecycle后续。B交currentmemberrule、A交配置，下文旧“无applicationendpoint”为此前切片边界。

[W07-A](w07-server-management-contract.md)仅交真实受管服务器配置、不可变规则、普通HTTPS链接及不可委派serveradmin scope/expiry/demotioncleanup。服务器初始ACTIVE/PAUSED，create/rolechange须原login近期密码，普通配置编辑不额外要求。管理页不提交批准申请、不替玩家接受规则或创建白名单权益。下文lifecycle/资格/申请续期/封禁/game仍为完整所属契约，非已实现路由。

## 责任边界

- 白名单申请由一个 LAS LOG 授权主体，为自己申请一台 Minecraft 服务器。
- 申请绑定账号，不绑定 UUID；正版/离线 UUID 绑定都不是申请前置条件。实际入服时必须具备对应身份绑定及认证，离线玩家还须由当前绑定者对每次新网关连接进行网页确认。
- “申请已批准”和“当前白名单资格”是两个独立事实；批准会创建资格，移除资格不会改写原申请结果。
- 每次后续申请都是新的历史记录，不重新打开旧申请。

## 申请生命周期

2026-10-14用户确认规则政策：规则是编辑的纯文案，不可执行游戏行为或自动检测违规。预览限currentmember与独立合资格visitor；新文案发布本身不移除暂停已有白名单，后续申请／续期／成员邀请附加权益须明确确认当前版本，历史接受／申请保原精确版本。[W07-B](w07-rules-acceptance-contract.md)已交成员预览与本人immutableack，visitor待完整qualificationhook；不创建申请／权益。

申请从 `SUBMITTED` 开始，只能有一次终态转换：

- `APPROVED`：审核通过，并创建独立白名单资格。
- `REJECTED`：审核拒绝。
- `WITHDRAWN`：申请人审核前主动撤回。
- `CLOSED`：服务器进入不能继续审核的生命周期状态；不是拒绝，不产生拒绝冷却。

终态记录不可编辑。每台活动服务器有 `OPEN`/`PAUSED` 两种申请入口状态；暂停只阻止新申请，不删除或暂停现有资格，也不结束已提交申请。服务器管理员或平台管理员可带理由切换入口。V1 没有草稿、补充材料、审核中、自动过期或重开状态。

## 申请表与不变量

- 固定表单只收必填纯文本申请说明和对当前服务器规则的明确接受。
- 系统记录不可变主体、服务器、时间、已接受的规则版本、来源和安全审计上下文；可保存提交时显示名快照，但快照不承担身份或权限。
- 不收 UUID、QQ、邮箱、真实身份或附件；已提交内容不能编辑，错误申请需撤回后等待冷却再重新提交。
- 服务器必须有当前有效规则版本才能开放申请。
- 同一主体同一服务器最多一个 `SUBMITTED` 申请；已有有效资格不能重复申请；申请人只能撤回自己的申请。

## 审核

- 目标服务器管理员或平台管理员可审核；V1 没有独立的审核员角色。平台管理员是兜底，不取代服务器日常管理。
- 批准可写审核备注；拒绝必须写理由。申请人可查看结果、审核人、时间和公开的理由/备注。
- 并发审核以最先提交的终态为准，后续请求返回“已处理”且不能覆盖。
- 错误批准通过结束生成的资格纠正；错误拒绝只能在冷却结束后重新申请。
- 服务器管理员允许直接授予自己的资格；自审/自授予必须明确标记并记录理由、通知和完整审计。

## 资格有效期与直接授予

用户确认W07-E密码政策（2026-10-15）：directgrant无额外密码要求；行政移除须发起browser/login最近15min SSO密码证据；本人surrender无额外pwd。currentauthority/资格/version/confirm/reason-audit仍按具体操作必须检查。

- 白名单资格默认无限期，也可在授予时设置到期时间。
- 到期自动失效并断开受影响连接；自动到期和管理员移除在审计中区分。
- 服务器管理员或平台管理员可不经申请直接授予资格；需选择目标主体、理由和可选到期时间，来源记为 `DIRECT_GRANT`。
- 若目标已有 `SUBMITTED` 申请，必须审核该申请，不能用直接授予绕过。
- 给平台访客直接授予必须先有独立有效的 `server.access.qualify`；服务器管理员不能通过白名单操作本身扩大访客范围。

## 资格终止

以下结果都立即失效资格、断开目标服务器连接并保留申请/资格历史：

- `VOLUNTARY_SURRENDER`：持有人主动交回
- `ADMINISTRATIVE_REMOVAL`：管理员带理由移除
- `EXPIRATION`：到期自动结束
- `MEMBERSHIP_REMOVAL`：平台成员降为访客，成员资格结束
- `VISITOR_ACCESS_ENDED`：访客支持该资格的最后一个 `server.access.qualify` 到期或被移除

主动交回、成员移除和访客访问结束不是惩罚或封禁。结束一条权益来源不影响同服其他有效来源；仅全部支持消失或另有覆盖性限制时才阻止并结束受影响连接，不能因结束单条而断开仍有其他支持的人。访客外层授权也可重叠，结束一个不影响其他有效支持；最后一个结束后不复活旧访客来源，必须重新申请或授予。申请冷却不取消其他既有来源。

## 访客与平台关系

- 平台成员可在入口 `OPEN` 且满足冷却/封禁条件时申请初次或续期。
- 平台访客只有拥有该服务器有效 `server.access.qualify` 时才可申请或保留资格。
- 用户确认 W07-I（2026-10-17）：最后支持结束时，待审访客来源初始／续期申请也以 `CLOSED`／`VISITOR_ACCESS_ENDED` 关闭，不新增冷却。访客申请／权益升级成员后保留原来源，旧访客权益续期／延长仍依赖访客支持；升级不转换旧记录。旧权益结束后可通过新的成员申请／授予建立 MEMBER 记录。[W07-I](w07-visitor-qualification-contract.md) 负责本地资格实现；内容读取与物理游戏执行仍独立。
- 成员降为访客时，成员资格白名单全部以 `MEMBERSHIP_REMOVAL` 结束，连接断开，待处理申请改为 `CLOSED` 且不产生冷却。之后只能以访客资格重新申请，不能恢复旧成员资格。
- 服务器封禁跨成员降级继续有效，并阻止访客申请和访问。

## 冷却、续期和历史

用户确认W07-F澄清（2026-10-16）：直接延长无额外pwd，可将当前有效定期权益延至更晚UTC或明确无限期；须reason-confirm/exact权益version/currenttarget资格，已无限期／已到期／终态不延长复活。原grant/application归因不变，单独保前后期限历史。提前结束cooldown仅平台管理员，须原login近期pwd/reason-confirm/serverversion/exact已检查来源digest，只豁免这些sourceID，不覆盖后续同time事件。[W07-F](w07-extension-cooldown-contract.md)实现基础，renewal申请提交审核仍下一所属。

- `WITHDRAWN` 后 24 小时可重新申请；`REJECTED` 后 7 天；主动交回或自然到期后立即；`ADMINISTRATIVE_REMOVAL` 后 7 天。
- 有效封禁无论冷却是否结束都阻止申请；平台管理员可带理由提前结束冷却。
- 到期前 30 天进入续期窗口；每个资格最多一个待审核续期申请。
- 续期批准前不自动延长；到期则正常失效。到期后批准创建新资格，不复活旧记录。
- 管理员可带理由直接延长有效资格；主动交回、移除或到期的资格永不重新激活。

用户确认W07-G（2026-10-16）：行政移除或本人主动放弃原权益时，同tx将该权益待审续期改CLOSED/ENTITLEMENT_ENDED，不新增拒绝冷却、保原行政移除冷却；自然到期保已提交续期待审。批准默认无限期；到期前指定新期限必须晚于原currentexpiry，到期后replacement指定期限须未来。原权益currentversion与source/outcome证据见[续期契约](w07-renewal-contract.md)。

## 服务器封禁与申诉

用户确认W07-H（2026-10-17）：create无额外pwd，手动解封及接受申诉使用当前browser/login最近15min SSO密码证据；申诉必填多行纯文本≤2000Unicode码点、提交不改/无附件。reject/withdraw无额外pwd，同ban7d。ban亦阻directgrant/extend及pendingapprove；safeaudit/required站内intent与state同tx，后续投递失败不回滚已提交减权。邮件CHANNEL_UNAVAILABLE非发送排队；localACK非physicalgame断开／admissionACK。

- 封禁是独立限制，不删除资格；阻止进入、立即断开连接和新申请/续期。
- 封禁默认无限期，可设置到期；创建、到期和提前解除都通知并审计。
- 封禁期间资格仍按自身到期；解除后仅在独立资格仍有效时恢复。
- 封禁主体可为该封禁提交一个 `SUBMITTED` 申诉，终态为 `ACCEPTED`、`REJECTED`、`WITHDRAWN` 或因封禁先结束而 `MOOT`。
- 服务器管理员或平台管理员可审核；施加封禁的管理员可以审核（否则单管理员服务器会被锁死），但管理员本人不能审核针对自己的封禁。
- 接受申诉立即结束封禁，但只有独立白名单资格仍有效时才恢复访问；拒绝/撤回后 7 天才能再申诉。
- 申诉不改写原封禁，所有记录独立保留。
- 封禁生效时，同主体同服务器的待处理申请自动 `REJECTED`，理由引用封禁；解除封禁不重开申请。

## 服务器归档与永久删除

用户确认W07-J（2026-10-20）：归档与恢复均须发起browser／login最近15分钟SSO密码、当前平台管理员／理由确认／精确服务器版本。归档中仍按既有scope／自身冲突／密码规则处理封禁、解封和本人／审核者申诉；解封不覆盖归档。普通配置／资格／白名单新建及延长续期不可用。[W07-J](w07-server-archive-contract.md)本地实现V30关闭／历史／页面；物理游戏断开及永久删除／抑制仍为独立门槛。

- 只有平台管理员可归档/恢复服务器。归档停止新访问授予、强制入口 `PAUSED`、关闭所有待处理申请为 `CLOSED` 并结束受管连接，但保留资格、封禁和历史；资格到期继续计算。
- 恢复不会自动开放申请入口，需服务器管理员重新确认规则和运行状态后打开。
- 永久删除必须先归档，由平台管理员二次认证后发起，等待 30 天；任一平台管理员可取消，平台管理员可设置 hold，不能绕过等待期。
- 用户确认W07-N：仅REQUEST／UNHOLD需原login最近15分钟SSO密码，CANCEL／HOLD不额外要求；全部须当前平台权限／理由确认／精确服务器和请求版本。hold阻执行、不改变原截止，超期解除可能立即系统执行。待删须先明确取消再RESTORE，EXECUTING不能被取消／hold／恢复重开。
- 执行删除服务器申请、资格、封禁/申诉、规则、配置、凭据、服务器内容及依赖数据；不删除 SSO 账号、LAS LOG 资料或全局 UUID 绑定。
- 只保留不可复用服务器标识、删除时间、审计引用等最小墓碑，并将服务器作为删除根写入独立删除抑制台账。

## 可见性与通知

- 用户只能看自己的申请、资格、冷却、封禁、申诉和公开理由。
- 服务器管理员可看本服务器全部相关业务记录；平台管理员可跨服务器查看。授权审核人可看必要的账号展示和当前正版 UUID 链接，但不能看凭据、SSO 会话或其他服务器记录。
- 网络来源证据按审计策略脱敏；白名单权限不等于无限 IP 访问。所有申请、理由、资格、封禁和申诉都不公开。
- 申请/续期、审核结果、直接授予、延长、交回、移除、到期、封禁/解封、申诉结果、入口状态和服务器生命周期都发送应用内通知并审计。
- 提前提醒按主体／服务器当前支持并集截止前绝对30／7／1天，不逐来源续期窗口；更长期／无限期来源抑制短来源提示，原来源终止通知保留。结束／续期使未投递旧提示失效，已投递保原截止阶段并明确历史。
- 本人全局普通白名单提醒默认开启，跨服生效、无额外密码或管理员代改；安全／封禁／来源终止／生命周期不可静音。停机／开启仅补当前最近已跨阶段，已到期不补提前提醒；精确主体／服务器／截止／阶段跨重启静音周期去重，不改变精确来源续期条件。
- V1 没有 SSO 已验证邮箱，因此高风险事件只保证应用内通知；不自建邮箱，不把不可用邮件排队等待未来突然发送。通知失败不回滚业务变更，暂时失败重试，持续失败上报平台管理员。

## 待实现契约

API、持久化、参数上限、缓存失效、通知事件和验收测试仍需在实现设计阶段定义。
