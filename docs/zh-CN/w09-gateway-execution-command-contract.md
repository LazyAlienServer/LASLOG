# W09-F——持久网关执行指令

当前后续：[W09-G全来源报告](w09-game-reduction-reporting-contract.md)，V42，在F快照上补受保护累计subject／server／visitor／ban／gateway状态及18／184 active-source native验证。G普通675／选定BFF104／前端163unit／40受影响browser通过；下文F保当期证据。全来源本地报告／active终止已交，proxy crash／latestness／freshness／provider仍后续。

- 决定：[ADR-0036](adr/0036-deliver-game-reductions-through-durable-gateway-commands.md)。
- 状态：2026-10-29本地实现／验证完成；生产provider／重启／latestness验收仍分开。
- 前置：[W09-E](w09-positive-paper-transfer-contract.md)、[W09-D](w09-direct-minecraft-admission-contract.md)。
- [English](../w09-gateway-execution-command-contract.md)。

## 归属与协议

首轮来源：最后有效权益／访客支持结束、成员支持丢失、当前server ban、server归档、gateway target scope移除、身份释放，以及确认连接安全结束（含既有SSO／profile／epoch失效）。其他重叠支持仍允许目标时不伪造最后支持断开；原领域有界expiry worker在存储状态转换时发布，不新增全平台scheduler／liveness保证。

V41存每连接单调execution head及最小不可变指令，仅全局连接结束target可为null。准入结果／回执带十进制字符串`executionVersion`，新ALLOW／重放／native claim均守当前floor。目标和人类身份来自已存所属记录，不来自poll／ACK输入。能力目录仍`w09-a1`／47，V1–V40不改。

相同来源仅在同一事务内去重，不永久吞掉：恢复／重授后再次scope／archive／member缩权产生新高floor。排队在调用方既有platform gate内锁确切native owner，不升级shared platform锁。head／command／ACK必需写缺失回滚所属事务。root purge在删准入详情前捕获ALLOW引用；opaque command／source／floor墓碑无root FK，跨清理保留。接受物理CLOSED observation／signal时同事务对账pending，先于90天私有观察详情清理。单纯数据库／安全／expiry ENDED不触发物理对账。

`GET /api/v1/gateway/execution-commands?waitMillis=<有界>&limit=<有界>`用当前gateway Bearer proof，200／no-store `{requestId,data:{commands:[{commandId,connectionId,nativeHandle,targetServerId,executionVersion,action,reasonCode,createdAt}]}}`，action为FENCE_TARGET／END_CONNECTION。按持久序列排序，ACK前保持PENDING。等待不持有数据库事务／连接，每次短读重核当前proof。启用须显式配置wait／check interval／并发／batch，不设生产默认。

`POST /api/v1/gateway/execution-commands/{id}/ack`精确字段`{connectionId,nativeHandle,executionVersion,outcome,activeTargetServerId,activeExecutionVersion,oldTransfersSettled}`，校验引用／类型／floor。FENCED要求旧工作已处理且无低于floor的active目标，全局END须PHYSICAL_CLOSED，物理回执另须后端已接受确切native关闭证据。原ACK幂等不改完成结果，错gateway／connection／native／version不接受；清理不要求已撤目标仍有scope。

`GET /api/v1/gateway/execution-commands/{id}`仅向当前所属gateway返回no-store `{requestId,data:{commandId,state,outcome,executionVersion}}`。冲突的已完成ACK返回409；独立对账NATIVE_CLOSED可确认原物理回执已完成但不改结果。stateless chain不持久security context，ASYNC redispatch重新认证原Bearer，不整体放行async。

内容文件读取与 JSON 限制过滤器只在初始 REQUEST 运行，内容处理仍为同步。其 Servlet 注册必须兼容异步，避免无关的网关长轮询无法进入 ASYNC；重新派发时仍必须重验网关 Bearer 凭据。

网关独立有界single-flight poll／ACK worker，网络不在native owner。无secret已执行回执缓存到ACK成功，并在后续有界tick幂等重交；这是ACK协议重投，不是transport／admission／challenge自动POST重试。本地确切context未知不证明关闭；后端可用已接受native CLOSED对账，否则重启／丢失继续pending。

## Native执行与领域报告

确切owner先安装target／global floor再回复，低版本迟到ALLOW／permit不能生效。已claim旧native转服或低版本affected active目标须关闭确切channel并等实际close future。对话框、任务入队、DB过期或native-end HTTP尝试本身不算物理ACK；独立已知且不受影响的其他目标可继续。

权益remove／surrender用202／X-Game-Execution和明确状态检查区分关系已提交与游戏执行pending；稳定detail body／ETag不随ACK改变。gateway断开／不可达保pending，不重新授已减少权威或伪造ENFORCED；来源恢复只支持新准入版本，不移除已装floor。

既有结束响应`data`仍是稳定权益详情。`X-Game-Execution`为ENFORCEMENT_PENDING（202）、APPLIED（200）或NOT_REQUIRED（200）；状态在所属已授权mutation事务采样，迟到ACK可令保守202立即过时。`GET /api/v1/servers/{server}/entitlements/{id}/execution`要求当前管理权，`.../execution/me`要求确切当前持有人；均当前BFF／SSO／login／profile保护，no-store／无ETag `{requestId,data:{state,pendingCommands,appliedCommands}}`，计数为十进制字符串。NOT_REQUIRED只表示该来源结束未产生指令，不是踢出证明或通用游戏资格。前端单独pending／unknown／applied面板，仅明确检查时GET，不自动重交remove／surrender。

## 验证——2026-10-29

- 后端完整普通build **672测试**，含36 admission／execution HTTP-PG；选定EntryBff **95**，含remove／surrender202→ACK／status及稳定body／ETag。全部零失败／错误／跳过。真实PostgreSQL18.4迁移及V40→V41升级，不seed假command／ACK；来源并集、ban／archive／scope／member／visitor／link／SSO／suspend／root、并发结束、必需写回滚、保留、当前poll凭据覆盖。
- 插件完整build **91测试**，83旧+6 owner／poller+2严格execution HTTP，零失败／错误／跳过。持有旧ALLOW／未claim permit、已claim被supersede转服、active实际close future、无关健康目标、确切owner、重授不清floor、缓存丢ACK重交均覆盖。普通／bundled制品排除隔离adapter／bootstrap／Limbo；比较当前编译字节，仅明确规范化Gson relocation差异。
- 真实转服矩阵 **10模式／96具名runtime检查**，另Chromium／BFF／PG／Paper／client断言，一个隔离JUnit。旧7正负模式加迟到旧ALLOW阻止、active物理关闭、已提交丢ACK回复重投。精确P SHA `23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`、原Limbo013034d及固定Paper／Via未改。确认6／68及native login10／105分别独立一个JUnit回归，全部零失败／错误／跳过。
- 前端lint／typecheck／static生成、**160 unit**及**16受影响browser**通过；pending／applied／unknown、明确读不重mutation、键盘375px／横屏／reduced-motion／大字覆盖。既有Nitro／kapt／Testcontainer shutdown警告保留。一条组合测试命令在ordinary完成后超过harness期限；后续独立完整选定BFF及三native任务通过，未改产品timeout。

Native证据：`LASVCPlugin/build/w09-login/paper-transfer-e44971c3-bddb-42ca-842b-663ab693b1dd/evidence.json`。
后端capture：`back-end/laslog-server/build/gateway-evidence/w09-f-execution-1793247147216901300/evidence.json`。
插件capture：`LASVCPlugin/build/login-core-evidence/durable-execution-final-1793247075783670400/evidence.json`。
plain SHA `a7b4c25352f3592e0028b9e1ffd107b5457a900537190ac56c423e467a92719f`；bundled SHA `4dc497d2834c370bac8b5ec30dc18d29f738ae8c0c59065c32616831cc172922`。
回归：`browser-native-b2d78fc6-4b5c-4236-964c-d83a7eb4ee7b`、`real-native-5bef9932-de57-4aa2-89b5-3b7552c781ba`。

准备当前插件／生成前端／固定native制品，显式Java21／Docker复现：

```powershell
$env:LASLOG_W09_BROWSER_WORKER='<isolated-LASLOG>/tools/gateway/browser-native-worker.mjs'
.\gradlew.bat verifySsoBffRuntime --tests "org.las.log.platform.entry.EntryBffIntegrationTest" verifyGatewayTransferNativeFlow verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativePluginRoot=<isolated-plugin-worktree> -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

transfer须显式提供reviewed proxy／manifest及逐文件manifest的Paper cache输入，见[OFFLINE释放契约](t17-offline-identity-release-contract.md)的Native部分；不选相邻runtime、不复制旧run整树。

`config/gateway-execution.yml.example`显式占位／默认关闭。插件long poll独立HTTP transport／deadline及有界lane；fixture只用`las.w09.execution`，不启普通入口。W09-E capture保留历史缺口复现，F capture验已送达owner的此执行边界。回执不承诺尚未送达收紧已执行：送达前仍pending，active可持续到确切owner安装／执行指令。

全来源UI／物理ACK集成、真实SSO／provider／client组合、持久proxy capture／重启／latestness、active-game freshness／expiry调度与恢复仍属发布边界。实测R11迟到ALLOW／active终止仅在owner执行／ACK后关闭，不等于全生产R11已关闭。aggregate `supportedProductionCommitReady`仍false。不启普通生产入口，不重引Join Pass或identity token业务权限。
