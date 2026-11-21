# W07-O 共享保留清理与普通日志导出

- 日期：2026-10-21
- 状态：本地实现与验收通过，其他所属保留／生产恢复仍开放
- 基线：V34后追加V35，`w07-o1`、46定义；保留V1–V34
- [English](../w07-retention-audit-export-contract.md)

当前范围更新，2026-11-18：[ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)明确将事件手动延期保留和独立事件证据保管排除出V1。下文“后置/仍开”保留W07当时决定，不再作为V1待实现门槛；既有固定期限、依赖安全清理、有界普通导出和后续已实现内容调查READ不变。

## 已选政策与范围

用户确认站内通知投递后90天、已读未读一致；旧登录／刷新历史终态后90天、安全依赖允许才删除。用户提出用日志导出替代手动延长保存，本轮交有界普通审计CSV导出，不交手动保全、无限审计读取、提前删除或受保护正文导出。原审计90天／两日历年期限继续权威。

共享清理覆盖平台中央审计、管理员到期自由理由（永久最小任免历史保留）、主机安全审计、导出证据、已投递信箱／outbox及可安全删除的终态登录／刷新。其他owner活动来源／决定／理由不被暗改为可丢审计，其保留脱敏须所属契约。独立台账／墓碑／安全屏障版本上界／当前资料角色、活动会话、未完成安全工作不参与普通按年龄删除；不加历史RT补偿或MFA门槛。

## 时间与依赖

新投递同事务记录独立的应用时钟保留起点。V34信箱无法证明历史投递时间，首次受控观察起保守保存90天，不伪造实际历史投递证据，也不把事件创建时间冒充投递时间。缺起点保留，未投递永不丢弃；本人列表／已读在worker前直接检查到期，打开／已读不续保存期。

共享批次先独占平台gate；会话历史用独立事务先独占process marker，不倒置平台→marker锁序。每lane按表1–100有界、必需删除计数，零行／SQL失败整批回滚。检查原代次／终态时间和依赖，不以Token签发时间替代。当前进程代次因内存恢复关系继续保护；旧代次ENDED登录／终态刷新分别满90天，且客户端／密码slot／撤销来源／恢复依赖均允许才删。原W02秘密／回执／backchannel清理保持自己的显式策略与执行。

刷新接受回执自身也须满90天，待定刷新保护整个family。进度表示扫描完成及保护数量，不是远端family撤销成功。通知积压`delivered`现为仍保留且逻辑有效的信箱数，不是outbox回执或终身累计。

到期中央审计不能删PENDING outbox所需父事件或EXECUTING删除审计。已DELIVERED outbox有相同信箱及已建立保留起点证明承接后可删，释放到期审计，不缩短信箱保存期；信箱90天清理同时移除匹配已投递outbox。所属规则要求防重放的最小提醒去重／来源回执保留；过期删除重放不重建已到期详细审计，仍需完成本地工作时除外。不按年龄删除root或永久墓碑。

启动先独立root重放，再按固定应用时钟截止做有界共享／安全保留对账，随后才能激活业务。被保护依赖可留，状态区分可清与被依赖保护，不假称全平台保留恢复完成。旧未知时间通知保守起算；批次时钟倒退拒绝完成。失败保持启动关闭或周期任务待重试，不回滚原已提交业务减权。

## 导出／API／页面

GET `/api/v1/admin/retention/status`仅当前普通平台管理员读聚合政策／进度积压，无身份／日志正文，无人工清理接口。

POST `/api/v1/admin/audit/export`严格`{fromAt,untilAt,action:null|string,reason,confirmed:true}`，绝对UTC范围(0,31天]、不查未来，可选精确安全action键、单行理由≤512。当前SSO／login／epoch／平台member-admin及`platform.audit.export` SYSTEM_ROLE／PLATFORM、原login最近15分钟密码、Origin／CSRF／严格JSON。最多1000条仍在保留期的普通事件，取1001整体拒、不暗截断；物理清理前也过滤逻辑过期。无actor选择／Token会话内容／完整IP／自由理由正文／业务正文／受保护关联导出。

CSV有界缓冲UTF-8附件／no-store／nosniff、固定`laslog-audit.csv`／4MiB上限和公式转义。仅`eventId,occurredAt,actorKind,actorIssuer,actorSsoSubject,action,targetId,outcome`，不套JSON。不可变两年证据记actor／理由／区间过滤／行数摘要；必需证据及最终所选行保留／SSO／密码／权限检查提交后才返回。`X-Export-Id`仅关联非凭据，SUCCEEDED仅授权生成非浏览器接收；不续原日志，下载快照属操作员文件非应用隐藏归档。

工作台明确查聚合、独立确认导出，无自动导出／重试／存储／SSO返回续执行。原生标签／转义反馈／键盘／移动大字／reduced-motion。按用户转向手动保全明确后置；完整分页／其他owner保留／受限调查导出／生产备份整实例恢复／完整W07-M2游戏真实SSO仍开。

## 已执行验收——2026-10-21

下列构建命令、普通／独立 opt-in BFF 包内容及计数为本节日期的历史执行，不是 T06 当前分发或新验收。旧模式已由[默认完整应用与当前复现接口](w04-bff-runtime-contract.md#1-t06-当前分发与显式配置门槛)取代；原配置／会话／授权门槛不变，历史结果不改写。

- **561普通+105 SDK+149 BFF+7 host＝822项**，零失败／错误／跳过；相比N798新增19普通（18项retention套件含1项CSV投影，另1项服务器审计不复活）、3真实BFF／PG及2调度JVM。服务器领域244／entry BFF85；完整build／host／SDK／BFF、固定已审`.20261007.1` hash／module metadata、POM-only SDK／BFF及独立POM-only opt-in BFF bootJar通过。ZIP确认三制品含V35／保留导出核心，仅BFF含SDK／controller-runtime-scheduler，无测试类。V1–V34未改，无SSO修改构建启动／生产操作。
- 真实PostgreSQL18.4覆盖精确90天逻辑列表已读过期／已读不续、待投递延迟及父审计保护、旧起点保守、outbox脱离不缩短信箱、普通不可变删除拒绝、管理员理由到期保永久最小变更、必需删除回滚进度上下文、当前代次／活动／待定来源／刷新回执依赖、先子后父有界及真实marker等待后承接来源。
- CSV覆盖只导保留期元数据／无自由理由凭据正文、管理员密码确认／31天1000条、不可变必需证据零行回滚、最终SQL所选行与密码过期／公式转义；非管理员有有效密码仍拒。BFF覆盖真实文件头正文非JSON、聚合隐私、CSRF-Origin严格类型／未知秘密旗标／UTC和worker前逻辑过期。
- 真实旧业务pg_dump恢复先再现已知到期信箱审计终态历史，再两次幂等对账删除且保profile；真实SQL锁等待时钟倒退则回滚。独立server-root重放不复活过期详细删除审计，墓碑保留。不宣称全平台／最新生产备份恢复验收。
- Node24.19.0／Yarn4.12.0 immutable／ESLint／Stylelint／typecheck／静态及 **145unit+145browser／HTTP**通过；新增4unit／4browser覆盖无损聚合隐私一致、UTC筛选理由上限、新proof有界流CSV／无HTML伪文件／密码失败、真实下载、范围编辑撤确认／无刷新重放、375px大字／reduced-motion键盘横屏。外部Chromium／单worker，无重试超时默认存储绕行。
- 夹具修正为先给非管理员真实密码再断言角色拒绝，修正一处CSS规则空行；容器关闭连接／executor及Windows Nitro file-URL warning仍为观察，最终全绿。[ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)记录政策；手动保全／其他owner保留／受限调查分页／生产恢复游戏真实验收仍开。
