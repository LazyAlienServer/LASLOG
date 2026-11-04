# W09-G——全来源游戏执行状态报告

- 日期：2026-10-29。状态：本地实现与验证完成。
- 前置：[W09-F](w09-gateway-execution-command-contract.md)、[ADR-0036](adr/0036-deliver-game-reductions-through-durable-gateway-commands.md)。
- 数据库V42，V1–V41不改；能力目录仍`w09-a1`／47。
- [English](../w09-game-reduction-reporting-contract.md)。

## 报告归属

限制事实与持久指令先于物理执行同事务提交。本轮把F的精确权益报告扩展到既有ban、server lifecycle、platform access、visitor assignment和gateway governance owner。不新增人类link释放或SSO管理mutation：既有内部失效通过受保护的主体汇总呈现。普通生产插件入口及provider验收仍分开。

mutation响应保留既有`data`。`X-Game-Execution`为ENFORCEMENT_PENDING时202，APPLIED／NOT_REQUIRED时200。owner在同一当前SSO／browser／login／password／platform／resource事务内采样状态，controller不会提交后再请求一次授权。迟到物理ACK可令保守202立即过时。原密码、版本、确认、理由、审计、幂等及self-conflict规则全部保留。

| 既有mutation | 状态范围 |
| --- | --- |
| `POST /api/v1/servers/{server}/bans` | 精确创建／重放ban的command来源 |
| `POST /api/v1/servers/{server}/archive`或`/restore` | 该server保留的target指令；restore不清旧pending |
| `POST /api/v1/admin/platform-access/{principal}` | 该human全部保留指令，含级联权益结束及全局安全END |
| `POST /api/v1/admin/visitor-assignments/{assignment}/revoke`、`PUT .../{assignment}` | assignment持有人／server范围，含target及全局END；非server assignment用holder范围 |
| `PUT /api/v1/admin/gateways/{gateway}/servers`、`POST .../{gateway}/revoke` | 该gateway保留指令，含已移除scope |

F权益结束仍精确source。新object aggregate是**范围累计状态**，不是单次操作回执，可能含该授权范围此前未完成工作及其他收紧的完成指令。APPLIED表示当前此范围代表的指令均有接受回执；NOT_REQUIRED表示无代表指令。二者不授准入，没有指令时也不证明踢出。恢复授予不清原floor／pending限制。

## 明确状态读取

各GET返回200／no-store／无ETag `{requestId,data:{state,pendingCommands,appliedCommands}}`，计数十进制字符串。事务内核caller当前SSO／login／profile及所属授权，不为查看cleanup而重新查询被限制目标的SSO。scoped／exact-holder只见已授权汇总，不见connection／native ID或他人指令。

| GET | 权限及范围 |
| --- | --- |
| `/api/v1/servers/{server}/bans/{ban}/execution` | 当前`server.ban.manage`，ban确属server |
| `/api/v1/servers/{server}/bans/{ban}/execution/me` | 确切当前持有人，其他holder404 |
| `/api/v1/servers/{server}/execution` | 当前server inspect授权，含允许的archive inspect；target command汇总 |
| `/api/v1/admin/platform-access/{principal}/execution` | 当前普通platform admin、已知principal；含link／SSO／suspend／global END及级联 |
| `/api/v1/admin/visitor-assignments/{assignment}/execution` | 当前platform visitor assignment管理权 |
| `/api/v1/me/visitor-assignments/{assignment}/execution` | 确切当前assignment持有人 |
| `/api/v1/admin/gateways/{gateway}/execution` | 当前`platform.gateway.manage`、已知gateway，含REVOKED |

V42新增不可变opaque `(connection_id,principal_id)`执行归属，不复制name／IP／credential／SSO subject，无cleanup FK。旧command仅从仍保留的权威connection详情回填。新command必须捕获匹配owner，写缺失／冲突回滚缩权。归属跨90天connection详情清理保留，subject查询不会因清理虚假变干净。

V41已清connection详情的指令无法猜owner。存在任何无法归属PENDING时内部汇总识别：subject／exact-holder状态返回503 AUTHORIZATION_STATE_UNAVAILABLE，不造干净结果、不泄露无关计数。新的合法限制仍提交并保守202／pending；历史owner缺失不回滚新限制。gateway／target查询继续只见已知scope。迁移不将旧指令静默标APPLIED。

gateway scope替换现只删实际移除mapping、加新mapping。原clear后重插会对仍保留scope触发缩权；PG回归禁止删保留mapping，并验其他mapping可成功移除。gateway credential revoke仍立即停旧key，不为poll／ACK加例外；被撤gateway无法领取时指令明确pending。BFF回归验证旧key401、人类状态pending且无假ACK。

## 前端行为

共享执行面板显示unknown／pending／applied／无指令及确切object引用，说明累计scope语义，明确GET且不重交原POST／PUT。ban创建、archive、platform access、visitor变更在原form／version检查清空后保留执行反馈。工作台管理者可读已知principal／gateway执行；holder可读本人ban／visitor范围。无效引用、不可用／失权、迟到结果不会变执行成功。原稳定detail decoder／ETag独立。

## 实际验证

- 后端完整ordinary build **675测试**，含38 admission-execution PG、20 gateway credential；选定EntryBff **104测试**，含八来源变体和revoked gateway pending。全部零失败／错误／跳过。V41→V42升级保未知归属pending不猜owner，保留归属跨private detail清理仍可查询。
- 前端lint／typecheck／static、**163 unit＋40受影响browser**通过。含form清空后pending ban／archive／demotion／visitor级联、明确只读状态、不重mutation、unknown、已知gateway检查、mobile／keyboard／大字／reduced-motion。
- 真实transfer-native矩阵 **18模式／184具名runtime检查**，另实际browser／Paper／client和最终PG断言，一个JUnit零失败／错误／跳过。新增八种active来源如下；fixture mutation建立真实DB限制，不等真实SSO／provider或human governance。BFF HTTP另验实际human mutation响应／授权。
- 当前独立回归：确认 **6／68**、native login **10／105**，各一个隔离JUnit零失败／错误／跳过。插件main制品未改，F的91 JVM／packaging capture为此前证据，不冒充G新跑插件测试。

| 新增真实模式 | 真实Paper／client到达后的必需结果 |
| --- | --- |
| `ban-active` | ACTIVE ban排target fence，确切物理关闭及回执 |
| `archive-active` | ACTIVE→ARCHIVED排target fence，实际关闭 |
| `demote-active` | member支持丢失排target fence，实际关闭 |
| `suspend-active` | profile暂停结束confirmed权威，全局END实际关闭 |
| `scope-active` | 实际gateway target mapping删除，关闭affected active |
| `link-active` | 当前link RELEASED排全局END，实际关闭 |
| `visitor-active` | 最后server qualification支持结束，target fence实际关闭 |
| `sso-active` | trusted fixture SSO query变DENIED，走真实restriction trigger，全局END实际关闭 |

F原十模式仍通过，含旧ALLOW阻止、active物理撤权及丢ACK重投。没有用DB END／入队／通知／HTTP收件替代物理关闭。

Native：`LASVCPlugin/build/w09-login/paper-transfer-3b84c334-4b1f-42f5-b49d-b3df2b58267a/evidence.json`。
Capture：`back-end/laslog-server/build/gateway-evidence/w09-g-sources-1793258046658662900/evidence.json`。
回归：`browser-native-582ca52b-d265-412e-ac80-ed1086ed8d78`、`real-native-e9ad1d84-c2ef-4b78-b65f-f027201b5777`。
未改bundled core SHA：`4dc497d2834c370bac8b5ec30dc18d29f738ae8c0c59065c32616831cc172922`。

保留初始red：fixture缺reset；生成client名字超Minecraft16字符；unit fixture复用已消费Response；generic mapper test注入歧义；矩阵末尾旧whole-human support断言被后续刻意重授破坏。修正保原协议／名字／期限，按command精确ended source断言。最终完整矩阵／build通过，未调高产品timeout；既有Nitro／Testcontainer shutdown警告保留。

## 后续边界

本轮已完成交付来源状态及实测active终止。proxy capture持久／崩溃／重启恢复、restore latestness、active gameplay freshness及自然expiry调度时限、完整provider／client／plugin组合、真实正版／SSO账号及生产激活仍开放。link释放仍内部source，不新增人类unlink流程。owner执行／ACK前仍pending，active可继续。aggregate `supportedProductionCommitReady`仍false。
