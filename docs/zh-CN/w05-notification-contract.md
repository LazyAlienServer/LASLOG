# W05-D 本地站内通知投递

当前[W07-O](w07-retention-audit-export-contract.md) V35交用户确认投递+90天／已读未读一致、同事务起点／旧记录保守观察、逻辑列表已读到期及受控物理清理。未投递／必需父证据保留，已读不续；管理员`delivered`为保留有效信箱非终身／outbox回执累计。822 JVM／SDK／BFF／host及145unit+145browser通过，下文D无到期为历史；其他owner内容分页／生产恢复仍开。

[W07-M](w07-whitelist-reminders-contract.md) V33已交本人全局普通偏好／当前支持并集提醒，原子检查投递与安全历史元数据；安全生命周期投递不受影响。下文D的提醒偏好待完是历史边界；通用分页／保留／内容通知仍开。

- 日期：2026-10-12
- 状态：V13本地inbox/outbox投递、opt-in BFF scheduler/API/工作台已验；各域rich通知/retention/生产待验
- 英文：[W05-D](../w05-notification-contract.md)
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

**普通156＋SDK105＋BFF52＋host7＝320零失败/错误/跳过**，276PG和6Linuxnative。D新增8PG（原子幂等投递read/inbox-ackfailure回滚/保commitauthority/recipientprivacy/accountgate/concurrentbatch/boundedlist/restart-upgrade）、1BFFPG ownroute-CSRF、2JVM finite-nonoverlap-retry scheduler。V12→V13保PENDING、不造deliveredinbox；V1–V12不改，SDK/hash-version/host-context回归过。

前端lint/type/static、**39unit＋33browser/HTTP**通过。D新3DTO/privacy/aggregate/kindlabel和3browser GET不read/明确ack/failure非空/aggregate-mobile。identity-query/transport仍fixture，非真实SSO-TLS/productioncapacity。BFF产物/hash/POM-onlybuild通过。复现沿Java21-Docker外部reviewedrepository backend build/hostToolJar/verifyHostTool/verifySsoSessionAdapters/verifySsoBffRuntime及frontendREADME。
