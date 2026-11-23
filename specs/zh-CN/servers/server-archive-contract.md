# W07-J 托管服务器归档与恢复

[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md)补archive／restore202 pending及server inspect授权累计execution GET，含保留target command及restore不解决的旧收紧。archive实际active Paper终止通过；lifecycle历史／详情tag独立，原近期密码／不复活规则不变。

[W07-P](../platform/business-text-retention-contract.md)仅按既有retain_until清生命周期自由理由，历史保动作actor版本时间关闭数量渠道、reason可NULL并明确reasonExpired。归档恢复原密码请求版本门槛保留，恢复服务器不复活已清文字；下文这些已交字段物理清理待完为历史。

- 日期：2026-10-20
- 状态：本地实现与验收通过；完整W07／M2及物理游戏执行仍开放
- 基线：V30／`w07-j1`／41定义；保留V1–V29。
- [English](../../servers/server-archive-contract.md)

## 政策

[W07-N](server-deletion-contract.md) V34实现J此前待完的服务器删除／抑制；普通RESTORE须先明确取消WAITING／HELD请求，EXECUTING不可恢复取消。归档本身仍不启动倒计时。J原验收计数与下一工作待完表述保留为历史；通用保留／游戏／生产恢复仍独立。

仅当前平台管理员可归档／恢复。用户确认两者均需发起浏览器／登录最近15分钟SSO密码证据，并确认归档期间继续按既有精确范围／自身冲突／密码要求处理封禁、解封和申诉。归档始终阻止游戏准入；归档中接受申诉也不能入服。

ACTIVE→ARCHIVED强制入口PAUSED，并同事务关闭全部SUBMITTED成员／访客初始／续期为CLOSED／SERVER_ARCHIVED，无新增冷却、无虚构拒绝。保留权益、规则、授权、封禁、申诉与历史，独立到期和缩权继续。ARCHIVED→ACTIVE保持入口PAUSED，不复活终态记录，之后须检查当前规则／运行状态并明确OPEN。归档不开始删除倒计时。永久删除／抑制、提醒／保留及物理游戏执行仍为独立所属工作。

归档期间普通配置／角色变更、规则接受、新资格／权益建立、延长／续期及申请审核不可用。范围管理员保留服务器配置／历史只读及既有封禁申诉治理。本人关系／历史／申诉仍私有。不新增内容或网关权限。

## 持久化、API与事务

目录接入既有规范键server.lifecycle.archive／restore，SYSTEM_ROLE／SERVER_PLATFORM_ADMIN；CANDIDATE仅来源。POST `/api/v1/servers/{s}/archive` 或 `/restore` 只接受`{reason,confirmed}`、精确server If-Match；GET `/lifecycle-history`仅向当前平台／本服管理员返回最近100条不可变变更。结果`{serverId,state,intake,revision,changed,closedApplications,emailStatus}`只计本次关闭；已授权同状态／当前版本no-op不变更。旧请求412，不重放相反的后续生命周期动作。理由必填规范单行≤512，不接受客户端actor／state／password声明。

锁外当前SSO→观测／登录／epoch／密码屏障→排他platform gate→server→排序pending申请→状态／版本／历史／审计／必需通知意图。必需写入失败或零行整体回滚。最终SQL后复查身份／密码／权限期限。明确本地上限：单命令1000份待审关闭／1000个不同通知接收者（读取1001并拒绝部分提交）；扩容分页为后续运维工作。历史理由保留两年、append-only，有界历史读取不等于保留清理执行。通知操作人／当前服务器管理员、存储有效权益／封禁持有人及因归档关闭申请的人；提交后独立投递。CHANNEL_UNAVAILABLE绝非已发送或排队邮件。

响应只证明本地数据库效果。不存在已注册游戏连接或物理断开ACK；启用实际归档执行仍需经评审游戏协议。前端明确检查状态／版本／理由／确认、发起会话密码，失败后重查，无重试／返回重放／存储。下文执行证据覆盖PG并发／回滚／期限／升级、真实BFF／DTO／隐私及移动／键盘／终态展示验证。

## 执行证据——2026-10-20

已执行验证与局限见[阶段实现记录](../implementation/servers/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
