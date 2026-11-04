# W09-I——在线游戏支持来源的调度自然到期

- 日期：2026-10-30。本地scheduler／native验证，仍V43及`w09-a1`／47能力。
- 前置：[W09-F执行](w09-gateway-execution-command-contract.md)、[W09-G全来源报告](w09-game-reduction-reporting-contract.md)、[W09-H物理证据](w09-native-closure-recovery-contract.md)。
- 治理决定：[ADR-0036](adr/0036-deliver-game-reductions-through-durable-gateway-commands.md)、[ADR-0037](adr/0037-preserve-established-gameplay-during-laslog-outages.md)。
- [English](../w09-natural-expiry-contract.md)。

## 1. 运行时调度与权限边界

既有opt-in BFF／onboarding权益和访客worker支持独立调度覆盖：

| 配置 | 接受范围 |
| --- | --- |
| `laslog.access-expiry.entitlement.interval` | 100ms至5m |
| `laslog.access-expiry.entitlement.batch` | 1至100 |
| `laslog.access-expiry.visitor.interval` | 100ms至5m |
| `laslog.access-expiry.visitor.batch` | 1至100 |

`AccessExpiryScheduling`校验所属owner覆盖；省略时保留该worker的BFF interval／截顶batch回退。见`back-end/laslog-server/config/access-expiry.yml.example`。复用既有有限单线程／不重叠scheduler和领域事务服务，不增加插件依赖、外部checkpoint连接、新expiry daemon或人类执行能力。

`WhitelistEntitlementLifecycle.expireBatch`和`VisitorAssignmentService.reconcileExpiredBatch`在既有authority锁内结束到期来源。必要source／history／audit／effect／command写入仍原子提交。当前原始期限已在准入时排除到期支持；worker将来源终态落地，并为此前已准入的连接排入持久执行。等待tick不会延期或复活到期来源。

仍有效的独立来源保留gameplay。最后权益或访客资格支持消失时排入确切owner限制；DB提交与物理执行继续分开。仅已接受的物理关闭／执行证据能结清pending指令。超batch的剩余到期行由后续tick排空。

## 2. 真实在线／native矩阵

`verifyGatewayNaturalExpiry`显式启动真实PostgreSQL／main BFF／HTTPS edge／生成Nuxt／Chromium，以及固定实验P proxy／原始Limbo／Paper26.2-92／提供的Via栈／固定1.18.2 client。身份登录和来源创建是test-source fixture，不是真实SSO／正版账号验收。插件使用真实认证LASLOG HTTP client和确切native owner。

fixture为每个owner使用100ms interval、batch1。来源创建时保存不可变墙钟期限12s，重叠场景为12s／15s。每个场景须在首期限前完成真实转发身份Paper join、client-ready／teleport ACK及native CONNECTED，随后等待普通scheduler；不以manual revoke、新准入、推进时钟或改写`expires_at`触发此次到期。

| 场景 | 必须观察 | 最后期限后实测关闭 |
| --- | --- | --- |
| `entitlement-expiry` | 最后有限MEMBER来源自然EXPIRED；确切物理关闭和ACK | 188ms |
| `entitlement-overlap` | 首来源EXPIRED但无command且继续gameplay；末来源消失后关闭 | 61ms |
| `visitor-expiry` | 最后资格EXPIRED；依赖权益VISITOR_ACCESS_ENDED；物理关闭 | 202ms |
| `visitor-overlap` | 剩余资格保留ACTIVE权益／gameplay；最后消失后关闭 | 86ms |
| `expiry-outage` | proxy流量不可用时后端到期仍PENDING、既有gameplay继续；恢复后执行 | 160ms，含本次短暂受控失联 |
| `expiry-batch` | 六个同时到期来源跨batch1 tick排空；不延期／重开／二次准入 | 39ms |

六场景／89条具名runtime检查加Java PostgreSQL断言通过，一个隔离JUnit零失败／错误／跳过。最终每条连接均有已接受物理证据、依赖来源终态、零pending执行。五个持续连通场景为最后期限后39–202ms关闭。这是本地观测，不是生产时限／吞吐SLA；任意积压、锁／DB／网络延迟或provider停顿可增加延迟。ADR-0037下失联**没有有限物理执行deadline**，短暂失联测量不改变政策。

## 3. 保留失败与夹具修正

初始4s／7s fixture期限可在冷Paper到达期间耗尽，而既有native转服预算为10s。新窄化red `paper-transfer-3bc8e242-05e6-4d3f-8162-dfd191dcc5f8`复现`Missing transfer condition: Paper ready and committed native result`：来源期限12:52:09.336360Z、物理关闭12:52:09.470679Z，随后TRANSFER_COMMIT_UNCONFIRMED。本轮没有keepalive mismatch；实际测到的是在途收紧而不是已建立在线连接到期。

仅将夹具来源的原始寿命改为12s／15s，并让首来源／失联等待依据这些原期限计算。native／service timeout、provider制品、不可变历史和物理断言保留。窄化场景先通过，随后完整六模式通过。更早`paper-transfer-9119dda5-be7e-47e8-906d-4fd49b52ec40`还记录了unmatched keepalive；此修正不宣称修复独立Paper handoff兼容性观察。最终自然到期及转服运行均要求Paper无keepalive mismatch。

## 4. 验证与证据

- 新运行自然到期6模式／89检查、一个JUnit；新运行共享转服回归18模式／184检查、一个JUnit；均零失败／错误／跳过。
- 保留普通681测试，含最后来源才执行、必要command失败回滚、跨tick积压三个自然到期PG回归。保留选定BFF／scheduler108＝104 EntryBff＋2覆盖策略＋2 scheduler。本轮`build`及相同选定runtime测试命令验为UP-TO-DATE，不报告成新执行681／108。
- 本轮main插件product class／制品未改；H的100 JVM测试为既有证据。未改前端product代码。此前confirmation／native-login／crash-recovery结果仍按原日期保留。
- 自然到期报告：`LASVCPlugin/build/w09-login/paper-transfer-5f07d18c-c316-417a-9f10-f4b8e071ba17/evidence.json`。
- 转服回归：`LASVCPlugin/build/w09-login/paper-transfer-fdbae2b4-d614-4151-a5a1-43d92806b2fe/evidence.json`。
- source／XML／artifact／secret检查捕获：`back-end/laslog-server/build/gateway-evidence/w09-i-natural-expiry-1793365909320462900/evidence.json`，由`tools/gateway/verify_natural_expiry.py`生成。
- 既有Testcontainers／Hikari shutdown警告仍记录；最终JUnit通过。固定P SHA23f613db...及原始Limbo013034d未改。

在后端Java21／Docker及已准备当前插件／生成前端／Paper输入、外部Java25／Node／已评审SDK条件下：

```powershell
.\gradlew.bat verifyGatewayNaturalExpiry verifyGatewayTransferNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
# 两任务成功后，从LASLOG/运行：
python tools/gateway/verify_natural_expiry.py
```

`-PlaslogNaturalExpiryMode=entitlement-expiry`选窄化复现，最终验收用全部六模式。本地结果完成已测试的调度在线到期边界；生产bootstrap／provider支持、更广真实账号／client兼容性、完整active SSO freshness、独立验证restore latestness继续分开。`supportedProductionCommitReady`仍false。
