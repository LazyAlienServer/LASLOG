# SSO 周期查询与非活跃主体对账

- 日期：2026-10-13
- 状态：V20持久queue/sharedbudget/worker/status API及本地100/1000验收已通过；部署SSO/game验收仍待
- 用户确认验收目标：100个去重活动主体 /1000个已知主体；正常可达情况下非活动状态变化24小时内发现。活动拒绝保留既定60秒要求。
- 依据：D1-A/W06-A/ADR0015/固定SSO-04/W06预算门槛

## 范围与来源

单配置issuer、单LASLOG进程、持久去重`(issuer,subject)`task。来源为已存在nonterminal平台principal锚点及当前process ACTIVE浏览器custody，须未过权威idle/absolute期限。多browser/sid只算一人；未入站verifiedbrowser是active但不授businessentry/role。已知暂停主体仍需非活动lifecycle发现。无虚构Minecraft连接、unknownSSO搜索或principal seed；W09后续接registered gameactivity/物理执行。

保留V1–V19，追加V20。有界source对账以storage-backed完整source snapshot和最多1000条的一次batchupsert建task，不改identity/business，变activity优先级，无来源task停止。fresh ACCOUNT_DELETED完成终态发现，不等于domain deletion/独立抑制已执行；expiredwatermark及PRINCIPAL_NOT_FOUND不作终态清理。超100active显示capacity exceeded但现task继续；超1000source保留上次完整集合并显示超量，不由截断snapshot静默漏新主体或停止旧task。不伪造拒绝、不宣称超量时限验收成功。

## 预算与执行

启用须显式外部interval/concurrency/lane rate/lease/backoff/application latency reserve，无production时间/速率默认。active/inactive/foreground独立sliding-window quota，共享有限HTTP并发上限；foreground含browser/admin/host与显式epoch协调。cachehit/同subject flight follower不再消耗HTTPpermit。速率并发不足立即不可用，无无限排队或透明HTTPretry；上游429按有界合法Retry-After进入issuer cooldown，故障不是DENIED。

配置校验保守预算：activeinterval＋sourcetick＋ceil(100/activeworkers)*(querytimeout＋applicationreserve)＋ceil(100/activeqps)秒＋margin <=60秒；inactiveinterval＋tick＋ceil(1000/inactiveworkers)*(querytimeout＋applicationreserve)＋ceil(1000/inactiveqps)秒＋margin <=24小时。前提为SSO/DB可达和实测应用延迟，不是无条件物理game保证。超capacity/latency、backlog、outage/cooldown及blockedepoch显示未满足界限。

fixed-delay source/dispatch线程、active/inactive专用有界workerpool，无无限executorqueue、source tick不重叠。claim提交uniquelease后才HTTP，HTTP无DB/session锁；result CAS拿rowlock后查processowner/leaseidentity/精确deadline。crash/restart/reclaim/expiredworker不能ack别人claim。成功nextdue按实际querystart、不按收响应时间；失败task保留cappedretry，localadmission不足不计upstreamfailure。inactive保留slot/rate，不被active饿死；worker不touch browseridle/password期限。

queue锁序workergeneration→task，与query应用的issuer/session/platform锁图独立；HTTP和D1-A/W06-A应用时无task/worker锁。观测效果可能先于queue receipt失败提交；重试保nonrenewal/jobdedup，不回滚已commitdeny。持久 lease、next due 和 cooldown 使用宿主机 UTC，原进程内耗时预算独立；无全局时钟锁存。task/cooldown无bearer，stopped/terminal operationalhistory retention仍归运维门槛。

每query复用D1-A epoch/version/freshness与W06-A全会话原子失效。陌生epoch保持blocked至独立核验显式恢复，worker不自动协调。outage通过既有freshness拒新protecteduse，不因outage踢已建立game；known-token/container/notification worker独立。

## 运维与验收

GET `/api/v1/admin/sso-reconciliation/status`须currentSSO/login/epoch及platformgate下usable普通admin。精确十进制string计数`active,inactive,dueActive,dueInactive,leased,terminal,stopped,overdueActive,overdueInactive,unavailable,budgetDeferred`，可空`lastDiscoveredAt`与boolean `capacityExceeded,epochBlocked,rateLimited,discoveryUnavailable`。无subjectlist/credential/可复用ALLOW，GET不运行对账，也不报告宿主机 UTC 健康。缺失/过期source对账及故障不变为成功空结果；只有启reconciliation才注册/放行route。attempt/fixed outcome是operationalmetadata非权限。production enable仍需支持的SSO吞吐/dedicatedregistration及可达domain-game执行，本地fixture负载不代表SSO吞吐承诺。

`laslog.sso.reconciliation.enabled` 默认为 `false`，启用时须配置获准的浏览器登录、平台入站以及完整的对账策略。资格查询的 `laslog.sso.access.issuer` 须匹配登录发行方；[SSO 外部配置样例](../../../back-end/laslog-server/config/bff.yml.example)用同一 `LASLOG_SSO_ISSUER` 设置两者。测试输入：15秒active/20小时staggeredinactive/1秒source tick，12active+1inactive+3foregroundslot，qps8/1/3，2秒querytimeout、1秒applicationreserve、4秒margin、10秒lease、1秒→30秒backoff；保守预算active60秒、inactive21小时6分45秒。这些是已审定fixture运行输入，非runtime硬默认或已验deploymentconfig；actualsource/app latency及依赖不可达仍需测量/运维处理。

验realPG dedup/activity变化/source隔离/expiry/拿锁后leaseCAS-reclaim-restart/epochblocked/rollback-retry/inactive发现与全会话失效；HTTP429/bodytimeout/sharedquota；100active/1000known有界负载fairness；worker隔离/nonoverlap及V19升级。完整lifecycle-retention/liveSSO-TLS/game时限仍所属gate。

## 已执行证据——2026-10-13

已执行验证与局限见[阶段实现记录](../implementation/web-security/history-through-v70.md)。此节保留标题供已引用的历史资料定位。

## 人员资料与独立会话边界

- [ADR-0039](../adr/0039-laslog-people-directory-handles-and-local-profile-disclosure.md)确认社区人员查询、头像、业务摘要与特殊治理成员 QQ 查阅不再逐目标实时查询 SSO `service-access`。生产开放前仍须验证对账实际可用，覆盖非活跃、待初始化及已暂停主体，发现可信 `ACCOUNT_DELETED`，驱动资料、`@handle`、双尺寸头像与 QQ 的幂等擦除。
- 非活跃来源在去重及分页前排除资料终态抑制对象，避免持续占用 `maxKnown = 1000`；不替换其他域的终态判断或活跃来源谓词。
- 在线 Minecraft 连接维持独立的 60 秒对账边界。普通独立登录与状态撤销见 [独立浏览器会话契约](independent-browser-session-contract.md)；治理和当前 SSO 资格仍走各自契约。
