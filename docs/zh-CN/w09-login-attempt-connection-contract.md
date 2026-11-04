# W09-B——真实登录尝试、原生结果与待确认连接

W09-B 历史范围：[W09-C](w09-minecraft-browser-confirmation-contract.md)记录当前本地 V39 身份确认扩展及 SSO／读取／重放检查。下文 pending-only 说明和计数属于 B 当期交付，不代表当前确认子集。

- 日期：2026-10-27
- 实现：真实main HTTP／MyBatis／PostgreSQL及插件main HTTP adapter，已用精确实验P native provider验证
- Schema：V38；能力目录仍`w09-a1`／47，不增人工权
- 前置：[W09-A service身份](w09-gateway-service-credentials-contract.md)
- 范围：routing attempt→native evidence→pending connection登记→read-end-expiry；玩家identity link／browser确认／offline pass-session／target admission／受支持生产provider仍后续
- [English](../w09-login-attempt-connection-contract.md)

## 1. 已实现流程与权威

native adapter加载真实`HttpLoginBackend`、既有`LoginCoordinator`／有界HTTP及W09-A Bearer身份。LASLOG从认证确定gateway，生成UUIDv7 attempt／connection ID并存确切physical handle；handle不是人工主体或Minecraft UUID。同名／同offline UUID重连为独立handle-record，不以local tracking冒充LASLOG connection。

`POST login-attempts`先提交gateway-physical-operation唯一ROUTING attempt；profile lookup在**事务外**，最终decision重核当前credential generation-revision并锁同physical。close先于create可先提交terminal handle tombstone，迟到create不重开；lookup期间end同样fence后续decision。

按已接受规则：CLIENT UUID→fresh official name profile匹配选PREMIUM，不同／明确不存在选OFFLINE，不可用绝不走name兜底。只有实际ABSENT按case-fold current legacy route→有效五分钟window→profile。unsupported／synthesized／malformed／unknown来源422。原protocol<760不能自称CLIENT UUID，764+不能自称ABSENT；只是input一致性，不证明任意translator保原字段。offline UUID按精确大小写计算。

已提供最初空的name route-window**读存储**，本段无opening／reopening／writer／admin endpoint或自动fallback政策；R02／R03／R06原待决保持。读取锁current name state，outcome／登记重核route generation-window，迟到route改动不能授权旧legacy决定；UUID_HINT不查写相反legacy状态。

## 2. 名字资料client

`OfficialNameProfiles`对显式base URI有限GET，配置示例为`https://api.minecraftservices.com/minecraft/profile/lookup/name/`。只带Minecraft name，不带gateway key；无application retry／redirect／cache。connect-header-body统一timeout、16KiB、严格UTF-8／重复JSON／尾随token；200须32hex UUID及合法匹配ASCII name。204／404为Absent，429／其他失败／错name-shape／超限／timeout为503 PROFILE_LOOKUP_UNAVAILABLE。

资料仅用于routing，不是官方session认证。PREMIUM仍必须由已认证trusted gateway原生验证器提供成功事实，并在有expected UUID时匹配。测试用loopback profile fixture；无凭据公开Notch GET确认当前URL／shape，**未验真实有效正版账号native login**。

## 3. 真实service wire

全部路径在`/api/v1/gateway/`，W09-A机器认证／current ownership／严格JSON／no-store。mutation唯一`Idempotency-Key`须等body `operationId` canonical UUID；sequence为精确JSON整数≤2^53−1，当前provider established RESULT1、CLOSED1(PENDING)或2(RESULT后)。state version十进制string。成功common `{requestId,data}`，错误不含body／credential。

| 方法／路径 | 精确请求及响应 |
| --- | --- |
| `POST login-attempts` | `{operationId,gatewayConnectionId,hello:{exactName,clientProtocol,effectiveProtocol,uuidSource,declaredUuid}}`；201 `{operationId,gatewayConnectionId,attemptId,exactName,routingMethod,selectedMode,expectedPremiumUuid,decisionReason,issuedAt,expiresAt}` |
| `POST login-attempts/{attemptId}/outcome` | 仅成功RESULT：`{operationId,identity:{nativeHandle,sequence,mode,uuid,exactName}}`；200 `{operationId,attemptId,nativeHandle,nativeSequence}` |
| `POST connections` | `{operationId,attemptId,original:<identity>,effective:{uuid,exactName,mode}}`；201／Location `{operationId,attemptId,nativeHandle,connectionId,mode,effectiveUuid,confirmationRequirement,stateVersion}` |
| `GET connections/{id}` | `X-Operation-Id` UUID；200 `{operationId,connectionId,nativeHandle,stateVersion,state,offlineSessionReady:false,expiresAt}` |
| `POST connections/{id}/end` | `{operationId,nativeHandle,reason}`；200 `{operationId,nativeHandle,connectionId,state:"ENDED"}` |
| `POST native-connections/{handle}/end` | `{operationId,reason,sequence,kind,outcome,closeCause}`可选字段显式null；200 `{operationId,nativeHandle,connectionId?,state:"ENDED"}`；无attempt／Player／reply也可调用 |

native-end分开physical channel关闭（sequence-kind-outcome-closeCause全null）与真实capture的RESULT failure／CLOSED；failure保session-unconfirmed／transport／service-rate／invalid-response／crypto-protocol／local-policy。PreLogin前失败不造成功attempt；physical end不伪装auth失败或window触发，历史receipt不证明live。

当前两mode登记仅返`BIND_IDENTITY`／`AWAITING_CONFIRMATION`，尚无identity-link存储，不导旧link；不能NONE／confirm human／授offline session-pass或target ALLOW。普通plugin入口未启；隔离bootstrap实际Limbo只展示waiting-status，**不造browser链接**；`issueChallenge`／`prepareAdmission`明确未实现。

## 4. 状态、幂等与关闭竞争

attempt为ROUTING→DECIDED→ESTABLISHED→REGISTERED或任live→ENDED；pending connection只有AWAITING_CONFIRMATION→ENDED。DB保护原hello／decision／final身份、native不可变fact、不延deadline及terminal handle。owning操作在platform shared-gate／gateway锁事务核W09-A proof，再按operation-native-name顺序锁；profile HTTP不持锁。

精确create／register retry保原ID／deadline；相同key改body／physical拒409。outcome replay可在原attempt expiry或physical close后确认历史accepted fact，但不重开／登记；register close-expiry后拒。最小operation tombstone防详细记录擦除后把旧create-register key用于fresh handle。重连必须新handle／server ID。

adapter实际Netty close future立即core `close`，并**独立幂等提交native-handle end**，无需知道迟到attempt／connection ID。因此register已提交丢回复仍能按handle结束；迟到reply不挂重连。HTTPclient核operation-attempt-handle-seq-mode-UUID／精确类型，64KiB，无credential redirect／POST retry。transport丢失仍unconfirmed，local terminal-disposition receipt不冒充远端ACK。

client内存／队列有界但非durable outbox；end提交失败／proxy crash前没上报，backend有限attempt-pending期限终止registration权。expiry不证明physical socket关闭，不造CLOSED。durable capture-retry／process generation／gameplay live仍R07-R10-R11-R12后续，本pending-only实现不因lease失效踢既有gameplay。

## 5. 到期、时钟与保留

启用须显式profile timeout-validity／attempt validity／pending validity／concurrency-open bound／maintenance interval-batch，不把test值选为生产期限。`config/gateway-login.yml.example`给配置名及official URI，不给生产TTL默认。独立单线程fixed-delay lane有限expiry-retention，不阻token-query worker；read先逻辑expiry。

生产clock核wall／monotonic并在rewind-drift锁拒；DB high-water在工作前及owning锁释放后短事务提交，含domain因expiry rollback，已观察deadline不会因恢复较低时间延长。该local ledger不证明整DB backup latestness或协调时钟恢复。

详细attempt／name-profile／native observation／pending connection在registration terminal后90天由私有transaction-native context及最终计数／deadline清理。最小native-operation不复用墓碑及receipt outcome引用保留，24h receipt fingerprint经既有BUSINESS机制／owning维护不可逆擦除。超过90天迟到fact可回terminal disposition但不能重插过期private evidence。不存raw IP／credential／官方session URL-hash-key／人工身份。

## 6. 验证及剩余验收

backend owning20真实HTTP-PG＋2clock，含V37→V38保留无seed／机器归属轮换／UUID与legacy优先／不可用无效profile／并发精确操作／close先create-lookup／close后outcome历史重放／final身份改写／legacy generation改变／最终SQL期限／end必需计数rollback／90天purge-key不复用／clock rewind。独立native测试启动实际P proxy／原件Limbo／main core-HTTPadapter，对同真实backend-PG跑10边界模式并逐physical核DB。

最终验收**615普通＋105 SDK adapters＋155 BFF＋7 host＋1独立native集成＝883**，零失败／错误／skip。native集成内部**10模式／105 runtime断言**另加owning PG逐handle检查，不把105另计JUnit。插件单独**74**（原67＋7HTTPadapter）零失败错误跳过；P进程内fixture另重跑15模式／210断言，不冒充真实backend计数。B未改前端，A154unit／5相关browser仍既有证据。

| Real native模式 | 边界及owning DB结果 |
| --- | --- |
| `normal` | actual RESULT→真实outcome ACK→业务登记→native登记→wire JoinGame／Limbo状态，close结束真实connection |
| `close-before-attempt` | relay在应用前hold request，physical end先提交，迟到create拒，无attempt-connection |
| `close-routing` | attempt-decision已提交但reply held，physical先end，无登记 |
| `close-outcome` | RESULT已提交ACK held，独立close fence，无connection |
| `close-registration` | 业务connection已提交reply held，不知返ID也能按physical handle清理 |
| `tamper` | 对抗listener实际改final Player UUID，无业务native登记 |
| `reconnect` | 旧登记held-ended，新同名同offline UUID以新handle-connection到waiting，迟到旧reply不adopt |
| `profile-unavailable` | 真实name client收503 fixture，无native成功fact或connection |
| `lost-outcome-reply` | backend outcome真实提交后relay丢HTTP reply，native结束、旧attempt terminal无connection |
| `lost-registration-reply` | connection真实提交丢reply，插件始终不知ID，独立physical-handle end仍结束DB connection |

全部own process退出／gameplay TCP0／无proxy errors／native健康drained无不明fact loss／无假native-end ACK。relay仅改投递时序，转发真实认证应用请求，只记safe method-path-status，不记credential-body。最终real native：`LASVCPlugin/build/w09-login/real-native-7c9a942a-d97a-49ce-8743-574a4441bb73/evidence.json`；backend source-XML-artifact-native capture：`back-end/laslog-server/build/gateway-evidence/w09-b-1793093435955377700/evidence.json`；plugin capture：`LASVCPlugin/build/login-core-evidence/real-http-backend-1793091050533235400/evidence.json`。P fixture回归`native-login-p-run-5bdb5e1e-a216-4dcc-909f-ee622d603545`。

最后排除工具显式加入W09 bootstrap namespace后复核也通过：`LASVCPlugin/build/login-core-evidence/final-real-http-backend-1793094160284101500/evidence.json`，同74结果及artifact hash，不新增测试执行。Python编译／限定源码空白冲突检查／冻结H17 payload核验通过，原upstream baseline clean。最终own-runtime进程检查无native-realbackend测试残留，保既有工作及无关进程。

| 制品 | SHA-256 |
| --- | --- |
| 普通LASLOG Boot |`0ced708e5fa8098a602a71e41e7301620e75dd32bbe85a355d6e36759e0b5c19`|
| Host tool |`dcb9ee21d59def65ac0b33f189dea67873ecbf3cfd2c4338347488adce36e2b3`|
| 独立BFF |`8fd2c7bcb9a8a11b3c38ab89b8e0da84a4a39cc63addb05415459cfc2b018e30`|
| Plugin plain |`d01637b28802cf612cd147a0488f249828b0082918309fdd8f4348a7cce2b952`|
| Plugin bundled |`85bcca66346e4c9c4947b76199703a25b815ceca876c4509aeb3047eeb0f27c1`|

三LASLOG JAR含45相同current gateway core class／V38，仅BFF含人工controller-SDK，无native fixture-test bootstrap。插件55 login core-HTTP类，plain核compiled bytes，bundled53类相同、2个HTTP-Gson类按精确配置namespace／constant-pool及instruction-PC／ldc宽度规范化比较，真实bundled bytes也在native闭环执行。不通用豁免stale hash；普通plugin metadata-entry不改、不夹native-Limbo-bootstrap。

保留失败：首轮HTTP-PG因attempt显式INSERT少一个NULL列而11／12红，现24列完整映射；P protocol764因scheduler取消竞争重复记gate callback，fixture加atomic once-claim，不放宽exact-one；RESULT1精确校验后旧非法seq应400而非409，另测合法shape改UUID同key仍409。初packaging错误要求Gson relocation byte完全相同，现显式instruction-signature比较处理Shadow constantpool／ldc改写并有真实runtime验证。既有Hikari-Testcontainer收尾／kapt warning保观察，不过滤／不称生产修复。

`LASVCPlugin/`先Java25 build当前client，可重跑P；在`LASLOG/back-end/laslog-server/`具Java21／Docker／已审SDK repo及外部Java25 provider路径后：

```powershell
.\gradlew.bat build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
.\gradlew.bat bootJar --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
python ../../tools/gateway/verify_service_credentials.py --login
```

这是synthetic game client／明确loopback profile-credential fixture，不是有效正版账号／SSO-browser consent或生产验收。P仍精确snapshot16实验ABI；正向gameplay、Paper、translator、碰撞撤销／durable恢复、route-write-opening及真实绑定仍门槛；目录仍47，V1–V37及SSO输入保留。不启普通新入口／生产credential-config-deploy／SSO build-startup。
