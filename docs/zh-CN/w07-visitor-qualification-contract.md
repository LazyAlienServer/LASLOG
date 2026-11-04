# W07-I 服务器访客资格

- 日期：2026-10-18（政策于2026-10-17确认）
- 状态：本地实现与验收通过；完整 W07／M2仍开放
- 基线：V29／`w07-i1`／39定义。V1–V28保持不可变。
- [English](../w07-visitor-qualification-contract.md)

## 已冻结政策

只有平台管理员通过独立授权或封存的范围邀请，才能为真实托管服务器建立 `server.access.qualify`。服务器管理员批准申请或直接授予白名单权益前，必须检查这项独立资格。资格不授予服务器内容读取或 Minecraft 准入。SERVER owner 按能力报告可用性：接入资格；`server.content.read` 在自身受众与执行完成前仍不可用（ADR-0018）。

初始申请与新直接授予固定 MEMBER 或 VISITOR 资格来源。访客来源申请／权益在升级成员后仍保留原来源，不因升级而转换。原访客权益的续期与延长仍须当前访客支持，即使持有人现为成员。独立授权跨成员变化保留。降级以 MEMBERSHIP_REMOVAL 结束 MEMBER 权益，并关闭待审申请、不新增冷却；不把旧成员记录转换为访客记录。封禁仍独立且必须检查。

重叠有效支持取并集。最后支持到期／撤销时，访客来源权益以 VISITOR_ACCESS_ENDED 结束，待审访客初始／续期申请以同一原因关闭，不新增冷却。用户于 2026-10-17 明确确认了这项关闭规则，以及升级后保留访客来源的规则。新支持不复活旧权益或申请。新增支持前须先对到期旧支持及其必需本地效果进行对账。时间判定在截止时直接拒绝，不依赖 worker 调度。

## 事务与交付边界

复用当前 SSO／登录／epoch 屏障、platform gate、权威服务器存储及最终 SQL 后期限复查。必需历史、审计、通知意图与授权／申请／权益效果同事务提交；失败或必需写入零行使整体回滚。HTTP 关闭时 owner 仍安装。领域锁内不进行远程 I/O。

响应与 worker 只证明本地数据库效果。本切片不存在已注册网关、游戏消费者、物理断开或执行 ACK。实际游戏接入及经评审的 W07／W09 执行回执协议仍是发布后续工作；本地成功不能展示为物理游戏 ACK。

## 持久化／API／页面

V29登记 SERVER 存储，允许不可变 VISITOR_SELF 申请与 VISITOR 权益来源，加入 VISITOR_ACCESS_ENDED 终态／历史原因，并验证续期／批准来源归属，不改写既有成员记录。HTTP关闭时 SERVER owner 仍安装。资格授予／变更／撤销／到期与封存范围邀请兑换复用既有平台管理员／密码／理由／确认／版本契约；白名单命令不能签发授权。

现有参与者预览／接受、初始／续期／审核／直接授予／延长接口检查独立资格与最终期限。本人历史读取与基线自助仍逐记录检查归属。管理目标增加时间敏感展示字段 `visitorQualified:boolean`；稳定权益详情增加不可变 `eligibility:MEMBER|VISITOR`。不接受客户端资格声明。申请来源为 MEMBER_SELF 或 VISITOR_SELF。共享解释可对 SERVER_APPLICATION 返回 VISITOR_ASSIGNMENT，保留所属命令检查。内容可用性仍为false。

对存储为有效的访客记录执行手动撤回／移除／放弃前，所属命令在原事务中先对账到期支持。支持已结束时提交并返回真实 CLOSED／VISITOR_ACCESS_ENDED（或自身自然 EXPIRED），不创建手动结束记录、不新增撤回／移除冷却；版本／权限／密码检查仍适用。支持若在后续手动操作 SQL 中跨过期限，最终检查回滚手动操作。页面显示真实对账终态，不虚称所请求的手动动作成功。

`/servers`支持明确检查后的合资格访客目标，并显示权益原资格来源。`/server-rules`显示访客来源关闭申请、不可变权益来源及升级不转换／仍依赖支持的说明。保留转义文本／原生控件／精确版本／确认／本人当前规则接受，无重试／存储／认证返回自动执行。明确区别本地 ACTIVE 存储、当前资格及物理游戏执行。

## 执行证据——2026-10-17–18

- **普通465＋SDK适配105＋BFF121＋host7＝698项**，零失败／错误／跳过。I在H673之上增加21真实PG领域、1逐能力registry、3 BFF／PG用例；所属套件166、entry BFF64通过。V28→V29逐字保留既有MEMBER直接授予记录且无访客授权seed。历史迁移专项测试固定其原目标版本，避免后续资源登记改变旧“无owner”断言。
- 真实SERVER拒假UUID／内容键；重叠／最后支持、初始批准／直接授予、无worker截止拒绝、新授予前清理／不复活、升级保来源／续期／到期replacement、仅MEMBER降级清理、独立授权／封禁保留与当前ban门槛通过。worker前撤回／移除／放弃返回真实支持结束／关闭、不新增冷却。必需失败／零行通知回滚支持、权益及待审续期；最终SQL期间资格到期回滚批准／授予／延长。并发审核可能先推进平台版本：旧版撤销被拒，明确重查再提交后结束依赖权益；没有引入业务自动重试。
- 固定`.20261007.1` module metadata下完整 `build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`通过；SDK／BFF POM-only及独立opt-in POM-only BFF `bootJar`通过。ZIP确认普通／host／BFF均含V29及无条件owner，SDK／controller仅BFF，无测试类。没有SSO修改／构建／启动或生产权限／迁移变更。
- Node24.19.0／Yarn4.12.0 immutable安装、ESLint／Stylelint／typecheck、静态生成及**120unit＋120browser／HTTP**通过。新增4unit／4browser覆盖访客目标DTO／无客户端权限声明、不可变来源／终态一致、明确授予、升级依赖说明、关闭历史／无虚构冷却、真实对账结果而非虚假手动成功，以及375px／大字／reduced-motion；既有键盘／横屏／静态深链接通过。浏览器使用外部安装Chromium／`--workers=2`，没有持久化本机默认路径或重试／超时修改。
- 已知container-pool关闭连接warning与上游Windows Nitro file-URL warning仅为执行观察，最终报告无失败／跳过。下一步：服务器生命周期／提醒／保留、内容受众执行、已注册游戏协议及真实SSO／TLS／目标主机验收。本地效果不关闭物理准入／断开ACK或完整W07／M2。
