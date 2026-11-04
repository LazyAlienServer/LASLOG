# W06-B 有界 SSO 周期查询与非活动主体对账

- 日期：2026-10-13
- 状态：V20持久queue/sharedbudget/worker/status API及本地100/1000验收已通过；部署SSO/game验收仍待
- 用户确认验收目标：100个去重活动主体 /1000个已知主体；正常可达情况下非活动状态变化24小时内发现。活动拒绝保留既定60秒要求。
- 英文：[W06-B](../w06-sso-reconciliation-contract.md)，依据D1-A/W06-A/ADR0015/固定SSO-04/W06预算门槛

## 范围与来源

单配置issuer、单LASLOG进程、持久去重`(issuer,subject)`task。来源为已存在nonterminal平台principal锚点及当前process ACTIVE浏览器custody，须未过权威idle/absolute期限。多browser/sid只算一人；未入站verifiedbrowser是active但不授businessentry/role。已知暂停主体仍需非活动lifecycle发现。无虚构Minecraft连接、unknownSSO搜索或principal seed；W09后续接registered gameactivity/物理执行。

保留V1–V19，追加V20。有界source对账以storage-backed完整source snapshot和最多1000条的一次batchupsert建task，不改identity/business，变activity优先级，无来源task停止。fresh ACCOUNT_DELETED完成终态发现，不等于domain deletion/独立抑制已执行；expiredwatermark及PRINCIPAL_NOT_FOUND不作终态清理。超100active显示capacity exceeded但现task继续；超1000source保留上次完整集合并显示超量，不由截断snapshot静默漏新主体或停止旧task。不伪造拒绝、不宣称超量时限验收成功。

## 预算与执行

启用须显式外部interval/concurrency/lane rate/lease/backoff/application latency reserve，无production时间/速率默认。active/inactive/foreground独立sliding-window quota，共享有限HTTP并发上限；foreground含browser/admin/host与显式epoch协调。cachehit/同subject flight follower不再消耗HTTPpermit。速率并发不足立即不可用，无无限排队或透明HTTPretry；上游429按有界合法Retry-After进入issuer cooldown，故障不是DENIED。

配置校验保守预算：activeinterval＋sourcetick＋ceil(100/activeworkers)*(querytimeout＋applicationreserve)＋ceil(100/activeqps)秒＋margin <=60秒；inactiveinterval＋tick＋ceil(1000/inactiveworkers)*(querytimeout＋applicationreserve)＋ceil(1000/inactiveqps)秒＋margin <=24小时。前提为SSO/DB可达和实测应用延迟，不是无条件物理game保证。超capacity/latency、backlog、outage/cooldown及blockedepoch显示未满足界限。

fixed-delay source/dispatch线程、active/inactive专用有界workerpool，无无限executorqueue、source tick不重叠。claim提交uniquelease后才HTTP，HTTP无DB/session锁；result CAS拿rowlock后查processowner/leaseidentity/精确deadline。crash/restart/reclaim/expiredworker不能ack别人claim。成功nextdue按实际querystart、不按收响应时间；失败task保留cappedretry，localadmission不足不计upstreamfailure。inactive保留slot/rate，不被active饿死；worker不touch browseridle/password期限。

queue锁序workergeneration→task，与query应用的issuer/session/platform锁图独立；HTTP和D1-A/W06-A应用时无task/worker锁。观测效果可能先于queue receipt失败提交；重试保nonrenewal/jobdedup，不回滚已commitdeny。clock uncertainty令本dispatcher不可用直到restart；task/cooldown无bearer，stopped/terminal operationalhistory retention仍归运维门槛。

每query复用D1-A epoch/version/freshness与W06-A全会话原子失效。陌生epoch保持blocked至独立核验显式恢复，worker不自动协调。outage通过既有freshness拒新protecteduse，不因outage踢已建立game；known-token/container/notification worker独立。

## 运维与验收

GET `/api/v1/admin/sso-reconciliation/status`须currentSSO/login/epoch及platformgate下usable普通admin。精确十进制string计数`active,inactive,dueActive,dueInactive,leased,terminal,stopped,overdueActive,overdueInactive,unavailable,budgetDeferred`，可空`lastDiscoveredAt`与boolean `capacityExceeded,epochBlocked,rateLimited,clockUnavailable,discoveryUnavailable`。无subjectlist/credential/可复用ALLOW，GET不运行对账。缺失/过期source对账及故障不变为成功空结果；只有启reconciliation才注册/放行route。attempt/fixed outcome是operationalmetadata非权限。production enable仍需支持的SSO吞吐/dedicatedregistration及可达domain-game执行，本地fixture负载不代表SSO吞吐承诺。

启用用`laslog.sso-reconciliation.enabled`（默认false），须approved BFF/onboarding/同queryissuer及完整显式policy。外部setting见`back-end/laslog-server/config/bff.yml.example`。测试输入：15秒active/20小时staggeredinactive/1秒source tick，12active+1inactive+3foregroundslot，qps8/1/3，2秒querytimeout、1秒applicationreserve、4秒margin、10秒lease、1秒→30秒backoff；保守预算active60秒、inactive21小时6分45秒。这些是已审定fixture运行输入，非runtime硬默认或已验deploymentconfig；actualsource/app latency及依赖不可达仍需测量/运维处理。

验realPG dedup/activity变化/source隔离/expiry/拿锁后leaseCAS-reclaim-restart/epochblocked/rollback-retry/inactive发现与全会话失效；HTTP429/bodytimeout/sharedquota；100active/1000known有界负载fairness；worker隔离/nonoverlap及V19升级。完整lifecycle-retention/liveSSO-TLS/game时限仍所属gate。

## 已执行证据——2026-10-13

**普通260＋SDK105＋BFF77＋host7＝449项，零失败/错误/跳过，其中384项PostgreSQL、6项Linux原生。** B在A421基础新增16PG、5budget-rate JVM、1actualHTTP429及4 BFF HTTP/PG＋2dispatcher-defaultoff JVM。完整普通/host/SDK/BFF、POM-only SDK/BFF及独立opt-in BFF打包过，固定SDK/hash/version/lock不变。V19→V20保原principal/observation，不seedtask/worker/permission。早期BFFfixture启动被既有backchannel/browser lifetime一致性检查拒绝；已对齐fixture retention并完整通过。

realPG验browserdedup、精确issuer/当前generation/deadline来源、inactive→active即时优先、absentsource停止、无login发现ACCOUNT_DELETED/不假full deletion、confirmed全browserdeny vs outage、concurrentuniqueclaim、lease精确到期/reclaim/restart、rowlock后expiry、cappedretry/localquota、observation-receipt回滚、capacityoverflow、clockfault/overdue、持久429、querystart nextdue、epochblocked/noautoreconcile及真实upgrade。受控时钟100/1000 round在active存在时验证全部900inactive满足24小时目标。

真实专用dispatcher＋loopbackHTTP＋PostgreSQL，100active/1000known首次active刷新在完整元数据run用时**16,720ms**，inactive保留进展；POM-only同60秒断言也过。早期source逐行1000写用时51,132ms，替换有界一次batch后该本地run为16,720ms。仅localfixture证据，非统计deploymentbenchmark/真实SSO吞吐承诺/物理game验收；deny到localcustody另独立验证。前端52unit/50browser/lint-static仍此前W05-H证据，不称新前端feature/test。

复现Java21/Docker `build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`、POM-only SDK/BFF及独立opt-in `bootJar`，仓库为已审定外部SDK输入。未改SSO source/runtime、生产DB/credential/role、host provisioning或game topology。下一W06为共享授权评估/explanation；registeredgame来源执行、全域lifecycle-retention/liveSSO-TLS仍所属gate。
