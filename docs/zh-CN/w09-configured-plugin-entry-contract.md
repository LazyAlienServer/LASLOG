# W09-J——LASVCPlugin配置入口与固定provider制品

2026-11-03补充：[ADR-0038／端点发现](gateway-endpoints-contract.md)替代下方手工`target.*`映射。正常配置新增显式`endpoint-interval`并读实际VC目标，管理员在LASLOG绑定业务服。原provider／hash／protocol／journal边界不变；扩展矩阵增加在线／held端点解绑，下方W09-J计数为当期历史。

- 日期：2026-10-30。正常插件入口已在固定实验P／Limbo组合本地接线验证。
- 后端仍V43、能力`w09-a1`／47，不改业务API或SSO实现。
- [English](../w09-configured-plugin-entry-contract.md)。前置[F](w09-gateway-execution-command-contract.md)、[H](w09-native-closure-recovery-contract.md)、[I](w09-natural-expiry-contract.md)。

## 1. 入口与制品

实际`lasvcplugin`入口现读取显式`plugins/lasvcplugin/gateway.properties`并构建`GatewayRuntime`：真实认证登录／准入HTTP client、有界service executor、确认读取、独立执行轮询及必须启用的已观察关闭持久恢复。不再注册旧boolean listener或使用`PlayerAuthURL`。此前listener保留为`gateway/LegacyTransferListener.kt`及原回归测试，启动不选择它。

provider原生接口隔离在`GatewayNativeProvider`／`GatewayPlatform`后。普通plain／`-all.jar`有入口／配置／runtime但无native provider，缺匹配provider时拒新登录／转服。独立构建`LASVCPlugin-1.0-SNAPSHOT-native-p-all.jar`含P provider、既有确切channel adapter及ServiceLoader声明。已测试组合只安装这一个插件JAR，不同时安装两个带入口的制品；不打包Velocity／Limbo本体或fixture bootstrap。

P adapter在登记前校验实际加载proxy和Limbo JAR SHA256：

- Proxy：`23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`。
- 原始Limbo：`1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18`／git013034d。

这是固定已评审实验provider的可配置制品，不等标准／上游支持的Velocity兼容或provider发布批准。P仍有实验`w08*` API名称，要求启用native observation／lifecycle、required consumer owner为`lasvcplugin`。未增reflection或修改reference JAR。

## 2. 配置与交互

`LASVCPlugin/config/gateway.properties.example`列全部输入，不给生产时间／容量默认值，须逐项替换占位。UTF-8文件最大64KiB、regular／非symlink；重复／未知key、错误boolean／duration／target及缺项均拒启动。无热重载／自动换key／自动生成配置。

- `backend-uri`须HTTPS且路径精确`/api/v1/gateway/`；仅显式`allow-loopback-http=true`及支持的loopback hostname接受HTTP。
- `confirmation-origin`为第一方HTTPS origin。挑战URL仅内存chat展示，不进配置／runtime日志或存储。
- `credential-environment`指定含LASLOG签发gateway Bearer的环境变量名，配置不存secret。journal绑定凭据gateway UUID及backend URI，不存secret、不允许另供owner override。
- `target.<Velocity-key>`将实际已登记target映射到不同LASLOG server UUID；`initial-target`必须已映射。目标缺失或无效拒启动。
- `auto-enter=true`在权威确认后请求初始目标；`false`保显式选择。两条路径均取真实新target决定，无缓存ALLOW／fallback／浏览器boolean授权。
- 登录／service／native transfer／等待界限、service线程／队列、确认interval、执行wait／interval／deadline／batch及全部journal bounds须显式。service timeout覆盖HTTP timeout；execution timeout大于long-poll wait。P跟踪容量1–128，不超过固定native registry；journal records至少覆盖跟踪容量。
- `journal-directory`须已在受保护本地存储上预建；相对路径以配置目录解析。owner／parent ACL／storage由H边界下运维配置；启动不自动创建、修复或重置缺失／损坏日志。

当前provider**仅支持已验证1.18.2／protocol758 Limbo路径**。其余协议来源拒绝，不伪造ABSENT UUID输入。现代原始login UUID／client translator来源及更多版本须先有支持的native契约。此次不宣称Paper／AUTO waiting provider。

等待区及游戏中的玩家操作：

```text
/laslog enter <Velocity-target-key>
/laslog link retry
/laslog link replace
```

retry显式复用原challenge operation；replace按既有core契约显式用新key。命令不授管理权或secret重放。Limbo在正式native登记后显示可点击确认链接；命令、初始选服、其他插件转服均受actual-target拦截／owner permit控制。

## 3. 生命周期与失败

缺失／无效配置、凭据、provider、目标mapping或journal拒启动并拒新登录／转服，不回退旧API。运行后仍按ADR-0037失联保既有gameplay、拒依赖当前权威的新工作；本地存储故障拒新工作，不合成限制。

启动后阶段失败会释放已构建transport／worker／provider waiting及journal ownership。关闭先停确认／execution poller、结束当前core连接，**等待确切物理close callback后再取native-end提交快照**，然后在native owner外drain capture、关闭journal／provider／transport／service。重复runtime shutdown共享同一完成状态。未捕获close仍unknown，business end成功不等物理证据。required native consumer按proxy生命周期sealed，故不支持hot reload。

正常日志仅固定操作kind、opaque handle及固定非secret状态白名单，不带name／click URL／凭据／response body／配置value。启动失败用固定诊断，不输出可能携带输入的异常payload。

## 4. 已执行验证

- 插件完整build：105测试零失败／错误／跳过。新增五测覆盖重复／未知／无效配置、真实认证execution HTTP、provider失败清理／journal lock复用、幂等关闭、缺凭据及正常入口无旧API回退的拒绝。
- `verifyGatewayConfiguredEntry`：真实BFF／PG／browser／native／Limbo／Paper一个JUnit，5模式／64检查，零失败／错误／跳过。实际正常plugin metadata／配置／命令，不使用W09 fixture bootstrap flags。手动正向、自动正向、无资格拒绝／无Paper、在线限制→物理关闭／ACK、backend不可达→不假到达；每个恰好一次准入。SSO登录／来源创建仍为后端test-only fixture。
- 当前制品新回归：自然到期6／89、转服18／184、关闭恢复4／38含三次真实proxy强杀；各一个JUnit零失败／错误／跳过。旧confirmation／native-login未在本轮重跑。后端普通681／选定BFF108保此前证据，本轮无main后端变更。
- 一个test double误让Player.currentServer返回null而非Optional，在listener前NPE，已修double。一次expiry六业务场景全通过，但PaperVersionFetcher外网SocketTimeoutException使严格最终检查失败；保留`paper-transfer-4cebef33-74b9-40e2-abb2-0c47e47863f0`，未禁用／忽略错误或加timeout，干净重跑通过。不宣称修复keepalive。
- 既有kapt／deprecation／Hikari shutdown警告仍记录。build／packaging校验正常metadata、provider隔离／无proxy-Limbo本体／无fixture bootstrap、源码hash及报告无secret。

证据：

- 配置入口：`LASVCPlugin/build/w09-login/paper-transfer-146e266e-bcb2-4273-9955-4848e46c1586/evidence.json`。
- 自然到期：`paper-transfer-534eac37-0f6c-450c-98d4-ab4592694fd3`；转服：`paper-transfer-ceb5ff72-cfab-44ea-98b7-a17df6f4e1ab`；恢复：`closure-recovery-907e13c9-eac8-4c8e-87fc-79b55928f512`，均在同一插件build目录。
- 后端capture：`back-end/laslog-server/build/gateway-evidence/w09-j-configured-entry-1793372172642716000/evidence.json`，工具`tools/gateway/verify_configured_entry.py`。
- 插件core capture：`LASVCPlugin/build/login-core-evidence/configured-entry-1793372085032119600/evidence.json`。
- Plain SHA：`0c1d476215c0c5e3369df683e07dbb08cf10e666645eb6263d138e04029e6968`；all：`74d0aeca10b435d8b2ba7dbc1245e77fb6b203534d7ec67744db1b985d386d99`；native-P-all：`396c2a07622d7ed78592884c4b5e6d64992c4aabe185b1534e750d3afa817601`。

```powershell
# LASVCPlugin/，JDK25，已准备固定P／原始Limbo
.\gradlew.bat build nativeProviderPJar --offline --no-daemon --console=plain -PlasNativeProxyJar=<reviewed-P-proxy.jar>
# LASLOG/back-end/laslog-server/，JDK21／Docker／已生成前端及Paper输入
.\gradlew.bat verifyGatewayConfiguredEntry verifyGatewayNaturalExpiry verifyGatewayTransferNativeFlow verifyGatewayClosureRecovery --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

正常入口／配置本地已交付，未进行生产激活。受支持native分发、现代协议来源、真实SSO／正版账号／client组合、完整active SSO freshness及restore latestness仍分开。`supportedProductionCommitReady`仍false；无SSO编辑／构建／启动、部署或commit。
