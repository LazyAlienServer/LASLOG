# W07-J 托管服务器归档与恢复

[W09-G](w09-game-reduction-reporting-contract.md)补archive／restore202 pending及server inspect授权累计execution GET，含保留target command及restore不解决的旧收紧。archive实际active Paper终止通过；lifecycle历史／详情tag独立，原近期密码／不复活规则不变。

[W07-P](w07-business-text-retention-contract.md)仅按既有retain_until清生命周期自由理由，历史保动作actor版本时间关闭数量渠道、reason可NULL并明确reasonExpired。归档恢复原密码请求版本门槛保留，恢复服务器不复活已清文字；下文这些已交字段物理清理待完为历史。

- 日期：2026-10-20
- 状态：本地实现与验收通过；完整W07／M2及物理游戏执行仍开放
- 基线：V30／`w07-j1`／41定义；保留V1–V29。
- [English](../w07-server-archive-contract.md)

## 政策

[W07-N](w07-server-deletion-contract.md) V34实现J此前待完的服务器删除／抑制；普通RESTORE须先明确取消WAITING／HELD请求，EXECUTING不可恢复取消。归档本身仍不启动倒计时。J原验收计数与下一工作待完表述保留为历史；通用保留／游戏／生产恢复仍独立。

仅当前平台管理员可归档／恢复。用户确认两者均需发起浏览器／登录最近15分钟SSO密码证据，并确认归档期间继续按既有精确范围／自身冲突／密码要求处理封禁、解封和申诉。归档始终阻止游戏准入；归档中接受申诉也不能入服。

ACTIVE→ARCHIVED强制入口PAUSED，并同事务关闭全部SUBMITTED成员／访客初始／续期为CLOSED／SERVER_ARCHIVED，无新增冷却、无虚构拒绝。保留权益、规则、授权、封禁、申诉与历史，独立到期和缩权继续。ARCHIVED→ACTIVE保持入口PAUSED，不复活终态记录，之后须检查当前规则／运行状态并明确OPEN。归档不开始删除倒计时。永久删除／抑制、提醒／保留及物理游戏执行仍为独立所属工作。

归档期间普通配置／角色变更、规则接受、新资格／权益建立、延长／续期及申请审核不可用。范围管理员保留服务器配置／历史只读及既有封禁申诉治理。本人关系／历史／申诉仍私有。不新增内容或网关权限。

## 持久化、API与事务

目录接入既有规范键server.lifecycle.archive／restore，SYSTEM_ROLE／SERVER_PLATFORM_ADMIN；CANDIDATE仅来源。POST `/api/v1/servers/{s}/archive` 或 `/restore` 只接受`{reason,confirmed}`、精确server If-Match；GET `/lifecycle-history`仅向当前平台／本服管理员返回最近100条不可变变更。结果`{serverId,state,intake,revision,changed,closedApplications,emailStatus}`只计本次关闭；已授权同状态／当前版本no-op不变更。旧请求412，不重放相反的后续生命周期动作。理由必填规范单行≤512，不接受客户端actor／state／password声明。

锁外当前SSO→观测／登录／epoch／密码屏障→排他platform gate→server→排序pending申请→状态／版本／历史／审计／必需通知意图。必需写入失败或零行整体回滚。最终SQL后复查身份／密码／权限期限。明确本地上限：单命令1000份待审关闭／1000个不同通知接收者（读取1001并拒绝部分提交）；扩容分页为后续运维工作。历史理由保留两年、append-only，有界历史读取不等于保留清理执行。通知操作人／当前服务器管理员、存储有效权益／封禁持有人及因归档关闭申请的人；提交后独立投递。CHANNEL_UNAVAILABLE绝非已发送或排队邮件。

响应只证明本地数据库效果。不存在已注册游戏连接或物理断开ACK；启用实际归档执行仍需经评审游戏协议。前端明确检查状态／版本／理由／确认、发起会话密码，失败后重查，无重试／返回重放／存储。下文执行证据覆盖PG并发／回滚／期限／升级、真实BFF／DTO／隐私及移动／键盘／终态展示验证。

## 执行证据——2026-10-20

- **普通483＋SDK适配105＋BFF125＋host7＝720项**，最终报告零失败／错误／跳过。J在I698上新增18真实PG领域及4 BFF／PG用例；服务器所属套件184、entry BFF68通过。V29→V30逐字保留既有ACTIVE配置，无生命周期事件／申请／删除请求seed。
- 成员／访客初始和续期关闭、不可变来源／权益／规则／封禁保留、无新增冷却、归档中独立到期、恢复PAUSED／不复活、两方向原login密码、精确版本／同态no-op／旧相反命令拒绝、真实scope封禁／申诉／解封与自身冲突、接收者去重／理由隐私、append-only历史、必需审计／申请／零行生命周期通知回滚、最终SQL的SSO／密码到期及归档-提交／并发归档串行通过。普通授予／延长／续期／规则接受／配置及新访客资格不能使用归档范围。
- 固定`.20261007.1` module metadata下完整`build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`各项通过；SDK／BFF POM-only及独立opt-in POM-only BFF `bootJar`通过。ZIP确认普通／host／BFF均含V30／生命周期service／无条件server owner，SDK／controller仍仅BFF，无测试类。没有SSO修改／构建／启动、生产迁移或生产权限变更。
- Node24.19.0／Yarn4.12.0 immutable安装、ESLint／Stylelint／typecheck／静态生成及**125unit＋125browser／HTTP**通过。新增5unit／5browser覆盖严格result／history／closure DTO、body／proof／version／无客户端actor密码声明、明确归档恢复、入口仍暂停、持续治理界面、范围管理员只读生命周期历史、转义理由、密码／冲突重查不自动返回执行、私有归档关闭无虚构冷却及375px／大字／reduced-motion／键盘／横屏。最终完整浏览器运行使用外部Chromium及`--workers=1`；没有持久化本机路径、重试、超时或workers默认变更。
- Docker最初未启动：16项聚焦跳过不计，启动Docker Desktop后最终真实PG全部执行、零跳过。首轮浏览器有一处旧39→41目录标题断言，已按实际release修正。后续开发服务器运行发生动态模块加载／空白页面进入失败，以及与Nuxt reload标记行为一致的一条sessionStorage记录；受影响8项单独通过，最终单worker完整125通过。没有产品绕行、清存储或放宽断言；保留为本地开发服务器观察，不宣称生产问题已修复。既有container-pool关闭warning及上游Windows Nitro file-URL warning不改变最终测试报告。

下一所属：带独立抑制／保留协议的服务器永久删除、成员邀请附加权益、提醒、内容受众及已注册游戏／真实SSO-TLS目标主机验收。归档恢复不单独关闭完整W07／M2。
