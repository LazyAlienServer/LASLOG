# W09-E——正向 Native／Limbo／Paper 转服与实测提交边界

下文为E历史快照。[W09-F](w09-gateway-execution-command-contract.md)／ADR-0036现实现验证持久command、owner版本floor、物理回执及mutation pending：10／96矩阵阻止该旧ALLOW并验active终止／丢ACK。E证据保不改作修复前复现；F不宣称未送达工作或全生产／provider／重启已验。

- 日期：2026-10-28。
- 状态：真实首次正向Paper到达及本地timeout／target保护已验；**R11远端缩权到commit缺口已明确复现、仍未关闭**。
- 前置：[W09-D直接准入](w09-direct-minecraft-admission-contract.md)、[ADR-0035](adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md)。
- 无后端迁移／能力变更，仍V40／`w09-a1`／47。
- [English](../w09-positive-paper-transfer-contract.md)。

## 1. 真实路径与修复

`verifyGatewayTransferNativeFlow`启动真实HTTP／BFF／PostgreSQL、精确实验P代理／原件Limbo、生成确认页／Chromium／HTTPS edge，以及固定Paper26.2-92和已提供ViaVersion／ViaBackwards快照。合成OIDC身份／资料／权益只在隔离test源码准备，未stub业务准入。这里Paper是Limbo后的隔离**游戏到达目标**，不等于可配置Paper等待适配器或用户完整生产插件集已验。

最终正向路径同时要求：

1. native登记及实际点击链接，浏览器owner明确确认。
2. 当前来源下真实LASLOG `ALLOW`绑定connection／target／transfer。
3. owner线程对精确最终目标单次claim native permit。
4. 使用原件Limbo的**公共**`LimboPlayer.disconnect(RegisteredServer)`退出，不反射、不改参考JAR。
5. 实际`ServerPostConnectEvent`、Paper `PlayerJoinEvent`核同一精确名字offline UUID／Via观察758，以及客户端收到Paper marker／teleport ACK。

此前仅普通`createConnectionRequest(...).connect()`可触发Paper join，却未释放Limbo session handler／pipeline，客户端收不到可用Paper play并保留Limbo读超时。隔离native adapter现登记确切waiting player的公共退出hook，在授权转服时调用；其异步发起连接期间保留精确pending permit，只有实际post-connect才完成arrival。不把普通future或服务端join单独称成功。

主`LoginLimits`现在必须显式提供`transferTimeout`，与有界HTTP调用／队列／body期限分开。fixture保持HTTP1200ms／core service1500ms、decision2s、transfer10s，均为明确测试输入，不是生产默认或放宽claim时决定期限。native claim仍须决定有效。新增3项主协调器回归验独立transfer完成、已claim超时终止确切context、未claim超时撤销旧permit；最后一项在增加本地sequence／invalidation fence前实际为红。

已claim且native commit结果未知时，协调器结束该确切本地flow，不重新spawn waiting同时允许迟到backend到达。这只约束本地不确定，不是远端撤权协议。原件Limbo公共退出API使用fire-and-forget：首次后端失败时无可保留的真实旧后端，Velocity结束连接。测试如实要求明确unconfirmed终态、无虚假arrival，**不宣称自动恢复等待**；健康既有A到B策略另行保留。

最初手写transfer客户端的无效packet framing已换为此前固定的`minecraft-protocol1.66.2`／`minecraft-data3.97.0` fixture依赖。点击URL只在worker／control内存传递，不记secret body／URL到证据、trace或截图。

## 2. 已执行矩阵

| 模式 | 实际结果 |
| --- | --- |
| `positive` | 真实ALLOW → 公共Limbo退出 → 精确native permit → Paper join／转发UUID → 客户端ready／teleport ACK |
| `denied` | 无来源 → 真实DENY，无Paper join／native commit |
| `revoked-before-request` | 准入前来源减少已提交 → DENY，无Paper join |
| `backend-unavailable` | 真实ALLOW但初始后端TCP拒绝，明确unconfirmed终态，无虚假arrival，保留预期连接拒绝错误 |
| `close-allow` | 持有已提交ALLOW回复，先关闭确切物理连接，迟到响应不达Paper |
| `expired-allow` | 回复迟于HTTP／决定可用期，不启动／到达后端 |
| `superseded-allow` | 持有ALLOW后收到更新的未知目标意图，旧结果STALE、不claim／arrival |
| `revoked-after-allow` | **已知缺口**：持有已提交ALLOW，提交来源减少，证明后端原key重放已409 ADMISSION_NO_LONGER_VALID，再交付原仍及时回复，代理仍到达Paper |

最后一项通过的是**缺口复现断言**，不是撤权执行成功。aggregate明确`supportedProductionCommitReady:false`及`remoteRevocationEnforcedBeforeNativeCommit:false`。后端事务可串行拒绝新请求／旧重放，但没有gateway执行屏障就不能收回已发字节；短TTL或再发一次未受屏障保护的HTTP查询都不能单独解决。

## 3. 验证与证据

- 插件**83项**零失败／错误／跳过：原80＋3项协调器。普通main／bundled不含native adapter／Limbo／bootstrap／fixture，与compiled一致（仅明确归一Gson relocation）。
- 转服任务：**1项隔离JUnit、8模式／73条具名runtime检查**，另含browser／Paper／client及最终PG逐handle／decision／support核验，JUnit零失败／错误／跳过。Paper干净退出、无keepalive不匹配／非预期错误；native healthy／drained／无fact丢失／无虚假end ACK。不可达后端的预期错误如实保留。
- 当前制品回归：确认native **6／68**、B native **10／105**，各1项独立JUnit零失败／错误／跳过。P进程内`confirm-denied`另重跑18条，不是完整15模式。
- E未改后端main领域或前端产品代码，D的普通658／选定BFF93及C的前端157unit／5browser为既有证据，不算E新跑。

最终transfer：`LASVCPlugin/build/w09-login/paper-transfer-2829b085-276e-4057-9ee1-c3d9c974e5ff/evidence.json`。
捕获：`back-end/laslog-server/build/gateway-evidence/w09-e-paper-transfer-1793199927941534500/evidence.json`。
插件捕获：`LASVCPlugin/build/login-core-evidence/physical-paper-final-1793199578803669400/evidence.json`；plain SHA `a61b324af66ebf1f01384eaf380b6633c790e41c9fc1ea0f3b52b64e2e7beebc`，bundled SHA `9b6a2919225ea493e6a795ad94f60f2a5a8c14a182e58f34eb56bdf7ccc179b5`。
回归：`browser-native-06c908f3-ee35-41c7-ab3b-28f59b53dac0`、`real-native-88598d56-b553-41d0-b696-106ccaee865d`、`native-login-p-run-7fe490ac-5e04-4da7-a5e3-07d4e37c28e4`。

保留red含小客户端framing（`paper-transfer-96dd5f85...`／`50982326...`／`44b28242...`）、真实Limbo未释放／客户端read timeout（`1dae684a...`／`7c742615...`）、初始backend失败不能恢复等待（`0d77511d...`）。最终没有把client ready／UUID／permit断言放宽成只有服务端join。原JVM／native／kapt／Paper版本警告为观察。

先构建当前插件、生成前端和准备固定Paper observer／Via，再从后端Java21／Docker复现：

```powershell
.\gradlew.bat verifyGatewayTransferNativeFlow verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

`-PlaslogTransferNativeMode=positive`仅窄诊断，不是完整8模式；显式任务每次执行、无Docker失败。所有自有进程结束，保留已有工作／进程。不激活普通生产入口／provider批准／真实SSO正版账号／广泛转换器客户端插件兼容。

## 4. 下一R11实现契约——仍为建议

ADR-0006仍要求不能仅数据库变化就报告游戏缩权已执行。下一所属工作须与缩权持久记录受影响gateway／connection／target的revision-floor命令或reservation，在确切native owner安装fence、拒未使用旧permit，等待在途转服最终状态／必需物理终止后才ACK。不可达gateway保`ENFORCEMENT_PENDING`，不造ACK。物理commit阶段和mutation响应须同一审定协议；仅arrival报告、poll间隔或HTTP TTL不足。本轮E定位失败边界并修本地timeout／adapter接线，不暗中把command传输／恢复政策升为生产已接受行为。
