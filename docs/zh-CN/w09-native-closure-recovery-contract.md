# W09-H——已观察 native 关闭的持久恢复

- 日期：2026-10-29。本地实现／验证完成，不表示生产provider／restore latestness发布验收。
- 前置：[W09-F](w09-gateway-execution-command-contract.md)、[W09-G](w09-game-reduction-reporting-contract.md)。
- V43，V1–V42不改，能力目录仍`w09-a1`／47。
- 失联策略：[ADR-0037](adr/0037-preserve-established-gameplay-during-laslog-outages.md)，用户2026-10-29接受。
- [English](../w09-native-closure-recovery-contract.md)。

2026-10-30补充：[W09-I](w09-natural-expiry-contract.md)复用同一物理证据契约验证调度在线权益／访客到期、重叠、失联及有界积压。其6／89及当前18／184转服运行与下文H当期证据分开，本地延迟不等生产SLA。

### 依赖澄清——2026-10-29

用户要求Velocity插件不增加独立外部依赖。插件继续仅使用LASLOG HTTP API及自身本地关闭日志，不直连LASLOG数据库、删除抑制台账或建议中的checkpoint存储。本地journal是插件管理的文件，不是另一个数据库／服务。

曾讨论独立在线gateway恢复checkpoint，但尚未选择或实现，不新增为已接受的插件或发布依赖。整库恢复最新性仍需恢复业务快照之外的证据，例如独立保留且已验证的备份／WAL连续性。当前仍以既有隔离及运维核对为文档边界，不宣称自动识别整库回退或已完成恢复验收。后端checkpoint选项可另行评审，不改变插件HTTP集成。

## 1. 持久内容与未知边界

插件main `NativeClosureJournal`／`DurableNativeClosureLifecycle`在发送LASLOG前持久化**已经观察到的确切物理关闭信号**。独立确切channel closeFuture为主要来源，真实native CLOSED事件也可派生同一最小物理信号。不因进程重启、本地缺context、business record结束或command收件而记录关闭。

record仅原operation UUID、native handle及捕获时间；header绑定gateway UUID和配置的规范backend URI，不含Bearer、name、IP、Minecraft UUID、human ID或授权能力。pending期间按handle去重。CLOSED fact派生信号使用独立确定性operation UUID，避免随后详细native fact与信号payload冲突。

完整CLOSED outcome／cause仍是既有尽力提交，本journal持久拥有的只是独立真实最小物理信号。它不是通用login／admission／challenge outbox，不重放ALLOW、不恢复旧native consumer、不续期限、不接管新连接。command ACK缓存仍内存，但后端可通过独立接受的物理证据恢复pending物理执行，无须假ACK。FENCED回执随进程丢失且无已捕获close时仍可pending，不抹去此不确定性。

## 2. 本地存储与有界恢复

journal要求显式预置local目录，不启普通生产bootstrap。单独文件锁保证单writer，有界whole snapshot；独立单线程有界disk executor捕获，不在native owner或普通service queue。write／force完成后才开始独立HTTP；network executor另有界，覆盖调用及响应期限，不让网络阻塞disk capture。

snapshot含format version、owner binding、有界record及SHA256损坏校验。写temporary并force后必须atomic replace，无非原子fallback。启动时完整校验权威snapshot再发HTTP／新native登记。仅权威snapshot有效后才丢弃孤立temp；初始只有temp、权威文件损坏／截断、gateway／URI错配、竞争writer或不支持atomic move均拒绝启动。不自动prefix repair、retarget、换凭据或猜空状态。

容量／byte／disk失败锁定local health，拒新native login／registration／target dispatch；不因capture／network故障批量断开已建立无关gameplay。native owner上的health检查不获取disk-held monitor。disk worker卡住时保file lock直到进程退出，不谎报clean shutdown。仅排队尚未force捕获的事实仍可能随崩溃丢失，此为恢复证据外边界。

部署构造器显式提供全部bounds：record上限、bytes、恢复horizon、tick、request timeout、batch。类型约束record1–100000、bytes1KiB–16MiB、horizon(0,90days]、正interval／timeout、batch≤capacity。隔离fixture用64条／64KiB／12h／100ms／1200ms／8，仅测试输入不是生产默认。未确认记录超horizon或capture时间在未来时仍留磁盘并锁定新工作，不静默删除／标接受。匹配成功回执或独立physical-closure GET确认后，才能通过另一次forced atomic snapshot删本地pending。

目录由部署预置受保护ownership／permissions及稳定local storage；实现检查最终目录／snapshot／lock symlink并NOFOLLOW open，不证明全部parent ACL、network FS、hardlink／恶意同用户篡改、断电目录durability、合法前缀回退、backup latestness或整host恢复。本轮证明process-crash持久，不是加密签名取证台账。

## 3. 后端物理证据与重投

V43新增不可变最小`gateway_physical_closures(gateway_id,native_handle,accepted_at)`，无root／private-detail FK。只回填仍保留真实CLOSED fact；旧`end_reason=NATIVE_CHANNEL_CLOSED`**不提升为证据**，因为H之前business-end也能带该字符串。V1–V42不改，迁移不虚构丢失native fact。

`GET /api/v1/gateway/native-connections/{handle}/closure`当前gateway Bearer／所属短事务、无target scope要求，200／no-store `{requestId,data:{nativeHandle,state,acceptedAt}}`。PHYSICAL_CLOSED带原acceptedAt，否则UNKNOWN／null。其他gateway对该opaque handle只见UNKNOWN，不见别人的接受事实。DB ENDED或本地context缺失不会返回PHYSICAL_CLOSED。

独立native-end的signal-only NATIVE_CHANNEL_CLOSED或经校验真实CLOSED，先记物理证据再结束business／native row；必需写后存在检查防跳过。ledger INSERT对账确切pending command，即使之前security／business end已terminal连接。普通connection `/end`带同reason会规范为CONNECTION_END_REPORTED，不供物理证据；native RESULT失败也不能靠该reason冒充physical signal。

恢复先GET确切已接受物理事实，存在才删本地pending；这能修复POST已接受但回复丢失，即使原24h operation receipt过期。UNKNOWN不是未commit证明，但重交沿用原不可变operation／key和确切最小payload，原请求并发接受仍幂等。当前401／403／network／unavailable保持未确认，不加新authority或自动替换key。若原receipt已过期且无独立接受证据，原operation可能继续conflict／pending到horizon，绝不新造operation绕过。

physical ledger跨90d connection／observation详情清理，只证明exact opaque handle历史关闭已接受，不证明当前liveness、game资格、account identity或restore latestness。旧V43前已完成command不重写；新接受不再信旧reason-only row。

## 4. 用户选择的失联策略

ADR-0037在LASLOG不可用时保既有gameplay。新入服／新转服仍需当前授权且失败拒绝，不造outage-derived ban／DENIED。pending收紧可持续到通信恢复才物理执行，已送达有效command仍按要求fence／关闭。此策略明确接受**失联期间没有有限物理撤权时限**。

真实outage模式阻断proxy→LASLOG，但此前Paper玩家保持可用；独立fixture control提交真实限制，验pending／无物理ACK、新native login拒绝；恢复通信后观察实际关闭／证据接受。既有core回归另验B不可用保A。本轮不宣称长时load／自然expiry调度bounds或全部provider组合。

## 5. 实际验证

- 插件完整build **100测试**零失败／错误／跳过：旧91+8 journal-recovery+1严格closure HTTP。含reopen／原operation、错endpoint／gateway、exclusive writer、损坏／截断、容量锁、expiry／future保留、独立network／capture lane、丢回复GET对账。普通plain／bundled无隔离native／Limbo／bootstrap，编译class／Gson relocation比较通过。
- 后端完整ordinary **678**、选定EntryBff **104**，零失败／错误／跳过。新增三HTTP／PG验business END与物理分开、END后对账／receipt到期／91d private purge／cross-owner，以及实际V42→V43不回填legacy reason-only。
- `verifyGatewayClosureRecovery`一个隔离JUnit，**4模式／38具名runtime检查**、三次实际强杀proxy，真实browser／BFF／PG／native／Limbo／Paper／client。captured-unsent、committed-lost-reply、uncaptured-close、outage-active。同名replacement不同handle，保持active／未确认直到自身browser consent，旧replay绝不结束新连接。未捕获close重启后仍pending，强杀不标graceful drain。
- 当前制品回归：transfer **18／184**、确认 **6／68**、native login **10／105**，各一个隔离JUnit零失败／错误／跳过。固定实验P SHA23f613db...及原Limbo013034d未改，无ref patch／新反射。前端product未改，G163unit／40browser是此前证据，不是H新跑。

初次真实crash保留实际red：business end带NATIVE_CHANNEL_CLOSED能在独立capture前错误结算physical execution。H分离endpoint并移除reason-only evidence trigger／backfill；red `closure-recovery-897c0d11-6c4f-403f-927f-fb35d08a1f71`，最终要求replay前pending。既有kapt／Testcontainer shutdown警告保留，未放宽timeout／policy。

最终recovery：`LASVCPlugin/build/w09-login/closure-recovery-34a8e630-bde1-41b7-b917-0f9f5f2f8b1d/evidence.json`。
Capture：`back-end/laslog-server/build/gateway-evidence/w09-h-closure-1793275243246453800/evidence.json`。
插件capture：`LASVCPlugin/build/login-core-evidence/durable-native-closure-final-1793274449854254800/evidence.json`。
plain SHA `38f94ce02618f49fc4627990571cb144ef888d8dbeaf4064ec862c2a87fea422`；bundled SHA `b53ea35237b36d2697bc11be53402922fb703f848b577475e89b9fcdc29a3be2`。
回归：`paper-transfer-121993bd-afc7-41ff-90a3-5970175ce1b6`、`browser-native-b0de6377-4c60-4692-853e-c3885c292396`、`real-native-1a49873f-19af-4799-801c-3db368316c05`。

后端Java21／Docker，准备当前插件／生成前端／固定provider后：

```powershell
.\gradlew.bat verifyGatewayClosureRecovery verifyGatewayTransferNativeFlow verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

隔离bootstrap `las.w09.durableClosures`只建可丢弃fixture目录，生产目录／constructor bounds须未来reviewed bootstrap显式提供。不启普通入口、不build／start真实SSO、不部署／commit。后续restore latestness、provider支持capture-before-loss／完整physical coverage、ADR-0037下active online／natural expiry调度、真实账号／client组合与生产激活。aggregate supportedProductionCommitReady仍false。
