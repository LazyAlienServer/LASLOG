# W05-D 本地站内通知投递

## 投递诊断与自动重试（V89，开发线）

发布方使用 [NotificationPublisher 或 PlatformJournal](../engineering/backend-boundaries.md#新业务如何发通知) 在原业务事务中写入意图。不能用无业务证据的消息代替授权；写入为零不是成功回执。

GET /api/v1/admin/notifications/diagnostics 与原 status 都要求当次合格登录、平台门禁、有效平台管理员及就绪资料。仅返回观察时间、当前进程最近一次工作结果或 null、按来源与失败分类分组的在途统计。无收件人、事件或业务对象标识、原始 kind、理由、正文、SQL 或异常信息。不代办、不重发。原 status 字段、本人信箱可见性及已读规则不变。

- 仍以 (event_id,recipient_id) 为唯一确认键。每轮最多 100，按创建时间、事件和收件人锁定到期 PENDING，跳过已锁行。先留住意图行锁再设保存点；批量写入遇到相同事件只允许同类型、同创建时间的修复，不覆盖通知 ID、原读取时间和既有保留起点。确认失败、连接、超时、未知数据库错误整轮回滚，按原固定延迟等待下一轮，绝不对这些错误二分重放。
- 仅非法类型、事件时间在未来、信箱事实冲突和信箱写入明确的检查约束或长度错误可按原窗口二分。只有单条仍失败才记分类与失败次数，保留 PENDING 及依赖审计，首轮不推迟；第二次起从 30 秒指数退避，上限一小时。成功确认清除重试字段，不因失败提前启动 90 天保留。白名单即时提醒保留在原资格复核事务中，不进入异步分批流程。
- V89 在原表追加四个字段与形状约束；不改已有状态，无历史失败推断。先停写并备份，在独立升级库验证。回撤前停止新工作线程；已有延迟行时不能直接把旧工作线程指回新库（不识别退避字段）。优先向前修复或按原恢复规程回到配对备份，不反向删除列，不用 RC4 工具验收 V89。

项目任务截止提醒使用独立的有界调度，不占用普通发件箱的投递线程。提醒批次失败时独立回滚，下一轮按当时仍适用的阶段重新检查，不阻止普通投递。

## 当前收件箱契约

`GET /api/v1/me/notifications` 保留原数组格式，`page` 从 1 起，`limit` 为 1–100（缺省 100），可传 `unread=true`、`category=PLATFORM|SERVER|PROJECT|CONTENT`。按收件人、保留期和筛选条件过滤后，以事件时间和通知 ID 降序分页；`X-Has-More` 指示下一页。列表是实时视图，条件变化回到首页。

`GET /api/v1/me/notifications/unread-count` 返回本人可见未读总数的十进制字符串。`POST /api/v1/me/notifications/read-all` 要求同源、CSRF 和 `{"confirmed":true}`；一次更新语句开始时，收件人仍在保留期内、已投递且未读的消息全部标为已读（204）。不按事件时间截断，不改首次已读时间，不替代业务确认。之后才到达的历史消息仍未读。两者复用 `notification.self.read`，不能指定其他人。

- `topic=PROJECT|WORK|SERVER|COMMUNITY|SYSTEM` 为本人消息的五类；`read=ALL|UNREAD|READ` 为历史已读筛选。两者在保留及收件人过滤后、分页前应用。旧 `unread` 和 `category` 仍可用；`unread=true&read=READ` 为无效条件。
- 列表仅批量补充可行动类型的当前状态。每个本页出现的所属业务至多一次限范围查询；普通事项点击后才读取 `GET /api/v1/me/notifications/{id}/context`，只能指定自己的留存通知，不得指定事件或其他主体。当前状态、截止点、可选显示名以及经授权的类型化入口不携带审计理由、撤回正文、他人投票或密钥。过时公告证据不会链接到新修订的确认。无权与缺失统一为不可查看；不能确认时不显示假终态。白名单审核只打开 `/manage/whitelist` 的精确申请，业务页面再次确认服务器范围和申请权限。
- 打开业务通知时，所属业务按通知种类确认相应来源，再按当次权限决定是否返回受保护的名称和跳转入口；不能从通知文字、动态类别或同类业务事件推定来源。事项已消失、来源无法确认或读取权已失去时，通用通知仍可在本人信箱保留，但不披露受保护名称或跳转入口，也不因此改变已读状态。
- `X-Inbox-Login` 可选，是当前浏览器已公开给本人的会话引用，既不是凭据也不替代 CSRF；不匹配 412，不修改新登录下的消息。不传沿用原行为。未读总数通过同名响应头注明浏览器登录。普通站内跳转不等待读取确认；只有同一登录的确认成功才通知标签页刷新未读数。打开列表、修饰键打开新标签、业务操作分别独立。

## 项目动态与点赞通知（V97）

业务所有者在提交时复核当前合资格收件人并写入既有发件箱。已提交的通用消息照旧有界投递／重试；不因后续撤权丢弃、重绑、更改已读或开启新的保留期。正文、受保护名称和跳转目标不写入通用消息。点赞按目标、实际创作者及 UTC 小时在发布侧合并。收件人主动检查点赞汇总时才由资源所有者复核当前权限；无权或已不可用时不给原内容，检查本身不改变消息状态。没有新增投递状态或通知偏好。见[动态与点赞合同](../collaboration/project-activity.md)。

## 初始投递切片（历史）

当前[W07-O](retention-audit-export-contract.md) V35交用户确认投递+90天／已读未读一致、同事务起点／旧记录保守观察、逻辑列表已读到期及受控物理清理。未投递／必需父证据保留，已读不续；管理员`delivered`为保留有效信箱非终身／outbox回执累计。822 JVM／SDK／BFF／host及145unit+145browser通过，下文D无到期为历史；其他owner内容分页／生产恢复仍开。

[W07-M](../servers/whitelist-reminders-contract.md) V33已交本人全局普通偏好／当前支持并集提醒，原子检查投递与安全历史元数据；安全生命周期投递不受影响。下文D的提醒偏好待完是历史边界；通用分页／保留／内容通知仍开。

- 日期：2026-10-12
- 状态：V13本地inbox/outbox投递、opt-in BFF scheduler/API/工作台已验；各域rich通知/retention/生产待验
- 依据：运维/权限矩阵/W05-A–C所属事件

## 范围

V13为已commit平台outbox（邀请兑换/hostbootstrap-recovery/adminchanges）建inbox。本地PG投递、无email/networkprovider。fixedkind导出generictext，row/API不copy auditreason/token/actor-targetidentity/受保护content；eventID仅correlation非授权。list/open不已读、不执行事件业务。

worker独立事务bounded pending `FOR UPDATE SKIP LOCKED`→unique(event,recipient) inbox→校验相同existing repair→outbox DELIVERED同commit。crash/DBfailure批次回PENDING。DELIVERED是inbox持久可见，非浏览器已看/read/externaldelivery；重试不撤销commit业务/减权。unknownkind generichint非rawreason。inbox无FK到expiringauditbody，audit清理不删仍需notificationfacts。

onboarding/BFF独立1thread/fixed-delay/finite scheduler不阻revocation，复用外部BFF workerinterval/batch cap100，无overlap。DBfailure safewarning+pendingstatus，下tick重试，无无限即时loop/auto修role-secret/blanketpermit。backlog-alertthreshold/retention/deadletter仍ops。历史kind material-free，本切片无autoexpiry，release前遵所属retention。

## API与权限

- GET `/api/v1/me/notifications`：本人最新100，`{requestId,data:[{id,eventId,kind,createdAt,readAt}]}`。明确boundedrecent非完整paging，无total/cursor承诺。
- POST `/api/v1/me/notifications/{id}/read`：`{confirmed:true}`、no-store204，只owner，unknown/other均404无owner泄露；repeat保原readAt。
- GET `/api/v1/admin/notifications/status`：普通active admin aggregate `{pending,delivered,oldestPendingAt}`，counts decimalstrings、无recipient/payload。stalledbacklog向管理可见，无别人inbox权限。

currentSSO/issuer/login/epoch→sharedplatformgate→已存在nonterminal/未暂停profile。visitor/member都`notification.self.read`；unentered403、不syntheticprofile。recovery无generalinbox/adminstatus。POST exactOrigin/CSRF/strictJSON、GET不read；DENIED结束当前browser，outage503非假deny。本人确认无需pwdstepup。

## 页面与后续

工作台明确query本人最新安全kind/time/unread，逐item明确read。loading/failure非空/read，写不auto-retry，成功后checked刷新。ordinaryadmin另查aggregatebacklog；end/unmount/failure清display/rejectlate。无eventdeep-link冒用/自动command。

仅W05平台最小delivery/view；各域contentaudience/reminder/preference/fullcursor/governedretention/alert/productioncapacity另完。无generalexternal/email/完整V1通知验收。

## 已执行证据——2026-10-12

已执行验证与局限见[阶段实现记录](../implementation/platform/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
