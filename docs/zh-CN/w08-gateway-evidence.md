# W08 网关观测证据

- 日期：2026-10-21
- 状态：**W08-A–P隔离实机／核心证据已记录；完整W08及受支持provider／真实service验收仍未完成。**
- 依据：[交付门槛](v1-design-delivery-plan.md)、[网关草案](minecraft-gateway-contract.md)、[接管建议](minecraft-authentication-takeover.md)、[ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md)。
- 实现：[`LASVCPlugin/tools/w08-probe`](../../../LASVCPlugin/tools/w08-probe/README.md)，独立 `src/w08Probe` source set。普通监听仍是异步旧布尔客户端；本次不提供 LASLOG 网关表、接口、服务凭据或人工能力。
- 英文源文档：[W08 Gateway observation evidence](../w08-gateway-evidence.md)。

最新扩展（2026-10-26）：**W08-P（§21）**通过隔离provider把未改main协调器接上真实native事件／物理关闭及正式登记后的原件Limbo。15模式／210断言通过，含延迟receipt、迟到登记／同名重连清理、确认后目标拒绝保waiting；gameplay TCP0。service为明确进程内fixture，真实backend／browser／Paper及正向native target commit仍待完。**W08-O（§20）**拥有主源码核心及41新增／完整67测试；P不启普通生产入口。

最新扩展：**W08-F（§11）**另建实验snapshot16生命周期／登记overlay。普通及100ms慢observer裸代理各32组，52／52本地事件完成且pending关服close交付；原LimboAPI／Rememberme默认／pre顺序各14客户端／30检查，TCP0。timeout／overflow故障各10检查。native在Login监听结束后拒最终UUID／精确名矛盾。只是有界本地处理，非持久／远端回执或生产验收；完整源码构建、secure-profile／invalid-response、崩溃恢复及R02／R03／提供者仍开。

最新扩展：**W08-E（§10）**已实现显式实验snapshot16 native源码overlay。裸代理31检查通过；原LimboAPI／Rememberme默认与pre-Limbo顺序各11客户端／27检查。连接自有handle在profile替换及Limbo delegate变化后仍贯穿native结果／关闭snapshot；同输入本地重编译产物摘要一致。这是可行性证据，非官方Velocity运行或受支持hook：关服异步close交付有缺失，生产有界交付／恢复及身份完整性强制检查未实现。R02／R03及提供者／W09仍待定。

最新扩展（2026-10-23）：**W08-D（§9）**补八项早期结果差分。固定裸snapshot16／稳定22开启correlation后各29检查通过。HTTP429／503、无HTTP响应、HTTP200包体截断、错误verify／secret及HTTP200／204等待中客户端关闭，在Player前均public `INCOMPLETE_UNKNOWN`。夹具时间线证明关闭早于响应释放，停服前无profile／Login复活。[接管§5.1](minecraft-authentication-takeover.md)已比较提供者及提出窄hook要求；本证据未接受提供者、实现hook或重试谓词。

最新扩展（2026-10-23）：**W08-C（§8）**验证有界 public `GameProfile` 对象 identity→确切 `Player` 桥梁，覆盖真实LimboAPI重发profile、并发同名同UUID双连接、属性替换、首次关联前克隆失败及到期不复活。裸snapshot16／稳定22各21检查通过；snapshot16＋原LimboAPI／Rememberme在默认与显式pre-Limbo顺序下各11客户端／22检查通过。属于有条件运行证据，不是受支持的不可变连接handle，也没有解决Player前精确认证结果；完整W08仍开。

最新扩展：§7 **W08-B3**在直连Paper及Velocity build16链路中，将配置阶段keepalive回复延迟到JoinGame后，均复现Paper challenge不匹配；三客户端透明代理对照通过，另一次单客户端无注入延迟tap也自然复现。实际Paper字节码显示listener交接不复制待回复challenge队列。这证明注入时序下的机制，但早期冷连接故障的精确序列仍未证实。W08-B2插件初始化、JoinGame和目标拒绝证据仍有效；完整W08及提供者／路由决定仍未完成。下文旧“Paper未启／缺JAR”为各批历史。

最新扩展（2026-10-22）：§5 **W08-B1**已识别用户LimboAPI／Rememberme二进制、记录真实截图代理／Paper版本，原Rememberme JAR六测试通过，官方snapshot16复验17裸代理场景，三项合成1.18.2组合／十项检查通过Limbo进入提示释放及Login拒绝。普通21测试仍绿，完整W08仍开。§1稳定22及§4更早当前上游比较保留为独立历史证据。

## 1. 可复现基线

| 项目 | 实际参考环境 |
| --- | --- |
| 代理 | 上游稳定 **Velocity4.1.0 build22**，不是用户生产部署文件 |
| 修订 | `a078053e26eff94b106afcaf594f9fde2897c592` |
| 代理 SHA-256 | `bff15036c6a43f0db66600ee405407aa71e95fbf05d692e35e8ab364c7c9083d` |
| 工具链 | OpenJDK25／Gradle9.6.1／原 Kotlin2.4.20、Shadow9.4.3 |
| 已加载 ID | 仅 `velocity`、`las-w08-probe`；无 LimboAPI、LimboAuth、Rememberme、Via 或其他保留插件 |
| 网络 | 全新 loopback 代理及 loopback hasJoined fixture，动态端口；关闭 bStats |
| 后端 | 未进入任何后端：构造的每个 Player 都在 LoginEvent 被拒绝；未使用目标指向 loopback端口1 |
| 制品隔离 | 两个普通 JAR descriptor 仍为 `lasvcplugin`，均无 `/w08/` 类；探针单独为 `-w08-probe.jar` |

从 `LASVCPlugin/` 运行，先用 `JAVA_HOME` 选 Java25：

```powershell
.\gradlew.bat build w08ProbeJar --no-daemon --console=plain
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME"
```

首次下载并校验固定代理。每次使用全新且已忽略的 `build/w08-probe/run-<UUID>/`，不使用原 `run/`。`evidence.json` 包含代理修订摘要、探针／driver／runner摘要、库存、场景结果和结构化观测；`proxy-output.log` 保留失败诊断。成功失败均结束自己的进程和 HTTP fixture。观测不含账号凭据、session-server查询hash、加密材料、IP或profile properties，名字UUID均为合成值。

最终本地证据：`LASVCPlugin/build/w08-probe/run-42b81d0b-7adb-46c1-996a-f174b63fee77/evidence.json`（已忽略的生成输出），已评审输入摘要：

| 输入 | SHA-256 |
| --- | --- |
| 探针 JAR | `0e344a77060f6f8edd7613867254835fac29896185020f8bca04f0c4a42e7cf8` |
| `WireClient.java` | `d34700672a5736de21e6b467510bc819fa984875c4e39a3a0fb8e7dbd4b96625` |
| `run.py` | `8f1ab5ddbd491f6ce40c94bd0fac80133f953d2faa34b792f0df07dcdb05573e` |

验证：**21 JUnit（原17＋4项有界观测测试），零失败／错误／跳过；17项隔离实机场景通过。** 此为插件独立结果，不与 W07-P 的837后端／SDK／BFF／host证据混算；未启动 LASLOG 或 SSO。首次离线构建缺 Kotlin build-tools缓存，正常解析成功后最终离线构建通过。早期fixture两处修正：默认 forced-host引用不存在的服，以及 Windows Java stdout与UTF-8解码不一致；没有修改产品重试／超时／默认策略。上游 terminal／Guice Unsafe／无forwarding警告保留为观测。

注入HTTP500还会按预期产生Velocity自己的错误日志，其中含loopback地址；逐attempt证据仅使用结构化W08观测，不解析上游console错误。

## 2. 场景及边界

| 场景 | 实机结果 | 含义 |
| --- | --- | --- |
| 协议758／1.18.2 login start | `PreLoginEvent.uniqueId == null` | 原生旧包无UUID，本环境无转换器 |
| 协议760／1.19.2可选省略及显式UUID | 省略为null，携带则精确可见 | 按真实字段，不按后端版本判断 |
| 协议764／1.20.2携带UUID | 加密前看到精确UUID | public pre-login可取得不可信hint |
| 协议764缺失／截断UUID | 在PreLoginEvent之前关闭 | 必填畸形不能降级成LEGACY_NAME |
| 收加密请求后退出、TCP reset | `INCOMPLETE_UNKNOWN`，无profile／Login／Player DisconnectEvent | public活动观测不能命名为凭据错误 |
| 3秒观测到期时握手仍活动 | `EXPIRED_STILL_ACTIVE` | tracker清理既非认证失败，也不终止连接 |
| `W08OffCase`／`W08Offcase`精确名 | 不同的标准 `OfflinePlayer:<exactName>` UUID | 小写route key不能代替离线身份；未测同时在线槽位 |
| 合成profile改写 | `getOriginalProfile`保原UUID，final及Login Player呈改写UUID | 仅查最终profile会丢原证据；非真实保留插件兼容测试 |
| fixture hasJoined204／500 | 均为`INCOMPLETE_UNKNOWN`，无Player DisconnectEvent | fixture知道HTTP原因，public插件观测不知道 |
| 声明UUID＋fixture204 | 无profile／Login | hint不绕过所选online握手，非真实盗用账号测试 |
| fixture200 | online-mode profile及Login出现 | 验Velocity加密HTTP链路，**不证明真实官方认证** |
| 观测到期后延迟fixture200 | profile／Login仍出现，但无attemptId，无第二次终态 | 不能把tracker到期当最终失败，也不能复活已退役跟踪 |
| 未完成尝试期间代理退出 | `PROXY_SHUTDOWN` | 明确非认证结果，不授重试窗口 |

17项计数为4个协议字段、2个畸形、reset、活动到期、3个profile／UUID、5个HTTPfixture及shutdown。wire driver不运行原版启动器或`join`，无账号token，200／204／500均为注入响应。合成名字选择强制online/offline，关闭secure-profile enforcement、forwarding为NONE、容量128及观测3秒均为测试控制，不决定R07生产参数。

### public关联接缝

参考实机中，PreLoginEvent与GameProfileRequestEvent通过精确对象identity关联。**LoginEvent的Player是另一个对象**，public API无原InboundConnection accessor；每个完成profile路径均记录`sameTrackedInboundObject=false`。这证明仅identity交接失败，不证明不存在其他受支持public方案。

不可用名字／UUID／IP猜配：这些可由声明方控制或不唯一，正是R14碰撞场景。登记前，W08-B必须验证受支持关联hook或极窄固定版本adapter，涵盖重连／碰撞／迟到／不支持版本拒绝。此处未加反射或internal adapter。

### 早期结果接缝

固定[InitialLoginSessionHandler](https://github.com/PaperMC/Velocity/blob/a078053e26eff94b106afcaf594f9fde2897c592/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java)在Player创建前内部区分204和其他HTTP／传输失败。此次实机证明，仅close／progress观察不暴露该区别；不把本地化断开文字或全局console日志解析当权威逐attempt证据。

R02仍需技术／产品决定：`INCOMPLETE_UNKNOWN`能否开启已确认的共享名字5分钟窗口，或必须取得精确内部结果。单纯观测到期不充分：延迟200仍完成。本次不开任何窗口，不把建议中的分支写隔离／已绑定owner确认提升为已接受。

## 3. 剩余输入及验收

| 门槛 | 下一步证据／输入 |
| --- | --- |
| 精确部署／支持库存 | §5已交真实LimboAPI／Rememberme descriptor＋hash、截图代理／Paper版本；仍需实际代理／Paper二进制比对、其他保留JAR及forwarding／转换／profile／session配置 |
| R13提供者和等待 | §5已验小范围1.18.2 Limbo进入提示释放；完整限制／协议／Paper、精确结果关联、提供者许可改动面和选择仍开 |
| R14仲裁和转向 | 真实已验证／未验证同名大小写UUID重连竞争，不让声明方挤走现有玩家；保留插件及检查后target改写，initial／command／portal／plugin／fallback全路径 |
| R02／R03重试 | 真实1.18.2退出／无效会话／网络／outage／迟到成功；明确合资格结果、再开／限速／重启／多网关顺序及duplicate不续期 |
| R01／R04／R05／R06 | 用户确认reset／change／request／owner冲突、route生命周期、现存LEGACY_NAME连接、分支写隔离及已绑定owner确认 |
| R07 | pass／decision／attempt／waiting／活动／替换／缓存期限，3秒observer及草案例TTL均非默认 |

完整W08 **未完成**，不启用W09。继续取得精确支持制品及关联／精确结果／提供者证据，再用证据评审产品选择。W07内容／调查／恢复／真实SSO主机及完整M2门槛仍独立跟踪。权限目录仍为V36／`w07-p1`／46，本次无迁移或权限seed。

## 4. 用户提供的插件文件名与固定源码核对——2026-10-22

用户本次插件目录截图提供以下文件名。这些是可见版本标签，尚非已验descriptor、SHA-256或新的加载观测；网关契约中此前console库存仍是另一份证据。本图没有代理build或Paper版本。

| 组件 | 精确可见文件名 | 可见版本 |
| --- | --- | --- |
| LimboAPI | `limboapi-1.1.27-SNAPSHOT.jar` | `1.1.27-SNAPSHOT` |
| LimboAuth | `limboauth-1.1.14.jar` | `1.1.14` |
| LuckPerms | `LuckPerms-Velocity-5.5.65.jar` | `5.5.65` |
| MiniMOTD | `minimotd-velocity-2.2.4.jar` | `2.2.4` |
| Plan | `Plan-5.6-build-2965.jar` | `5.6-build-2965` |
| Rememberme | `Rememberme-1.1.jar` | `1.1` |
| VeloChatX | `VeloChatX-2.0.8.jar` | `2.0.8` |

### LimboAuth 1.1.14：可定位上游参考

`git ls-remote --tags https://github.com/Elytrium/LimboAuth.git`将`1.1.14`定位到 **`b93122d1c5be82de79aaac259d4e4991897ea24a`**，[release页面](https://github.com/Elytrium/LimboAuth/releases/tag/1.1.14)相符；部署JAR仍待比对。此修订：

- [构建属性](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/gradle.properties)使用LimboAPI `1.1.18`、Velocity `3.3.0-SNAPSHOT`，构建目标Java17。这是编译输入，既不直接证明部署与4.1.0不兼容，也不证明兼容。
- [AuthListener](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/src/main/java/net/elytrium/limboauth/listener/AuthListener.java)的pre-login为默认`@Subscribe`，并非显式LATE；按名字／premium状态选模式，非strict回退使用私有delegate getter及Netty close listener，`SAVE_UUID`／`FORCE_OFFLINE_UUID`／prefix可改profile UUID／名字。close仍不提供精确官方失败原因。
- [LimboAuth](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/src/main/java/net/elytrium/limboauth/LimboAuth.java)包含本地凭据命令、名字＋IP＋精确大小写会话缓存复用、online／Floodgate旁路。`WAIT`仅return，真正等待需另建／spawn Limbo环境及后来推进login queue。这是源码可提供的行为，不代表用户部署配置已启用。
- 源码header及[许可](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/LICENSE)为AGPLv3-or-later。fork比较须计凭据／session／路由／profile改动面；仅拿close listener不能解决W08-A精确结果或Player关联缺口。

### LimboAPI 1.1.27-SNAPSHOT：版本名不能锁修订

核对上游tag有稳定`1.1.26`，未见`1.1.27` release tag；观测`master`和`dev-build`为 **`bfef5799f21d73a80155035c3430f6654aa6b9f8`**。只读checkout位于忽略目录`LASVCPlugin/build/w08-limboapi-reference/`，未build、加载或加项目依赖。**仅是固定上游比较，不能认定为截图JAR源码。**

- 其[build文件](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/build.gradle.kts)声明`1.1.27-SNAPSHOT`／Java25，[依赖目录](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/gradle/libs.versions.toml)目标Velocity `4.1.2-SNAPSHOT`。不能用当前同名下载代替用户制品，也不能悄改4.1.0基线。上游模板会为snapshot版本元数据附短Git修订，优先检查真实descriptor／启动版本及hash。
- [EventManagerHook](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/plugin/src/main/java/net/elytrium/limboapi/injection/event/EventManagerHook.java)拦profile派发、分pre-Limbo handlers；[LoginListener](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginListener.java)通过Velocity内部实现构造Player；[LoginTasksQueue](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginTasksQueue.java)后来用initial delegate重发profile，再进LoginEvent。必须在真实支持组合重新测W08-A裸Velocity的对象identity及事件顺序，不能直接移植结论。
- public等待候选为`LoginLimboRegisterEvent.addOnJoinCallback`、`Limbo.spawnPlayer`、`LimboFactory.passLoginLimbo`及`LimboPlayer.disconnect(...)`。register event有Player但无原inbound／attemptId，不能单独证明关联；queue推进或release也不是LASLOG准入。
- `api/`[许可](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/api/LICENSE)为MIT；插件实现header为AGPLv3-or-later，混合Velocity来源文件另有声明。public API使用与实现源码复用在提供者比较中分别记录。

### 下一份有效输入

该早期请求中两份JAR及截图版本标签已由§5补齐；另外五份精确JAR／hash及相关配置仍是最终保留组合验收输入。§4源码评审本身未新增实机结果或接受提供者／产品规则。

## 5. W08-B1 实际制品、修正基线及 Limbo 探针——2026-10-22

### 制品身份

用户在`LASVCPlugin/ref/`提供两份只读输入；`inspect_artifacts.py`不执行JAR，读ZIP descriptor／manifest并算SHA-256，输出`LASVCPlugin/build/w08-ref-inventory.json`。

| 文件 | 内嵌身份 | 字节 | SHA-256 |
| --- | --- | --- | --- |
| `limboapi-1.1.27-SNAPSHOT.jar` | `limboapi`／`1.1.27-SNAPSHOT (git-013034d)`／`net.elytrium.limboapi.LimboAPI` |2998317| `1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18` |
| `Rememberme-1.1.jar` | `rememberme`／`1.1`／`com.rakku212.rememberme.Rememberme` |4147| `4def920b110405a1ae96a8ea6f9fc81da786194967c3a488c4f8484a47787e57` |

LimboAPI内嵌修订解析为 **`013034de70f41f611f388e9c73e1a677e41b7870`**，[build](https://github.com/Elytrium/LimboAPI/blob/013034de70f41f611f388e9c73e1a677e41b7870/build.gradle.kts)目标Java21，[目录](https://github.com/Elytrium/LimboAPI/blob/013034de70f41f611f388e9c73e1a677e41b7870/gradle/libs.versions.toml)为Velocity3.5.0-SNAPSHOT。此为适用参考，取代§4当前master比较，非可复现构建来源证明。`javap`确认实际二进制delegate／反射／profile事件／queue接点。源码checkout仍在原记录HEAD，旧修订用`git show`，未加运行依赖或重建。

用户新截图报告：

| 组件 | 用户证据 | 独立核对上游参考 |
| --- | --- | --- |
| 代理 | 文件 **`velocity-4.1.0-SNAPSHOT-16.jar`**，修正将稳定22视为部署的早期假设 | [官方snapshot16元数据](https://fill.papermc.io/v3/projects/velocity/versions/4.1.0-SNAPSHOT/builds/16)：修订`00759e52790e85e148efc08adb7e7dd29e6c5110`，SHA-256 `aebade8be3b15d7c3c61514a50ce857cbf78ee87bd32e8d16d2352c6ca3e472f` |
| Paper | `/version`：**`26.2-92-main@0a99345`**、`2026-08-02T20:33:44Z`、API `26.2.build.92-stable` | [官方build92元数据](https://fill.papermc.io/v3/projects/paper/versions/26.2/builds/92)：修订`0a993450f129c4942c2a9ed45ba047412b4667cf`、`paper-26.2-92.jar`、SHA-256 `059d00bbce0fa1707739618b3276f5c80b9655dc0f964306fa799a9c7cb01cc2` |

用户仅提供两插件JAR。下文代理为下载并验摘要的**匹配截图文件名的官方制品**，非对用户代理JAR的hash比对；Paper未下载／启动。用户后来确认Paper26.2-92就是登录／等待服，业务服多版本通过Via互通，已确认拓扑及剩余位置／版本证据见§6。截图无关玩家／IP／白名单拒绝行不当身份或网关证据，不在此复刻。

### Rememberme 已识别功能

小JAR仅main class／BuildConstants／descriptor，class61／Java17。完整`javap -p -c -v`显示两个默认顺序监听：

- Disconnect有current server时，异步把服名写自己的`<player UUID>.txt`。
- `PlayerChooseInitialServerEvent`异步读UUID文件；缺失／空／字面`lobby`／未注册目标／读IOException保原选择，已注册目标则覆盖。所测路径continuation均一次resume。

未在已阅二进制找到凭据／session认证或profile／UUID修改路径。它是 **记住上次服务器的偏好／转向插件**，不再是功能未知的自动登录候选。descriptor无作者／源码／许可URL，不从包名推断源码复用或来源。

`verifyW08RefArtifacts`独立source set／URLClassLoader执行**原hash固定JAR**，临时文件及Player／Proxy／scheduler／event夹具。**六项零失败／错误／跳过**，涵盖真实disconnect写读、UUID隔离、缺省空lobby未知目标、真实IOException、恰一次continuation。保存的游戏服会覆盖预选等待服；未来协调器须把偏好作为candidate，不能豁免等待／准入。这不是E2E旁路演示，也未改生产配置。

### 实机及复现

从`LASVCPlugin/`、Java25：

```powershell
.\gradlew.bat build w08ProbeJar w08LimboProbeJar verifyW08RefArtifacts --offline --no-daemon --console=plain
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME"
```

- **普通21＋独立制品6＝27 JVM**，零失败错误跳过；检查普通制品不含两探针namespace、LimboAPI或Rememberme。可选`w08LimboProbeJar`仅编译依赖固定摘要API、不打包它，无main runtime依赖。
- **官方snapshot16、稳定22各通过同17项裸代理合成场景**；是同17案例的两个基线，不算34个不同业务行为。snapshot16：`build/w08-probe/run-d0009142-137a-4ca0-889b-b1094c6f1eb2/evidence.json`；稳定22：`run-22733ea4-36bb-4256-9bf6-1f3cddf7d545/evidence.json`。
- **三组合场景／十检查全过**，零代理错误／正常退出：`build/w08-probe/ref-combination-231935ed-9334-428b-ba76-e3059265b5ae/evidence.json`。加载仅velocity／两可丢弃探针／limboapi／rememberme，无LimboAuth及其他保留插件；临时Limbo只prepare1.18.2、关更新／bStats，不读生产文件，无forwarding及真实后端。

| 组合场景 | 实机结果 |
| --- | --- |
| 合成online收加密请求后退出 | 仍`INCOMPLETE_UNKNOWN`，未用真实session服务 |
| 合成offline收到早期login-success即退出 | 确认LimboAPI可在后续LoginEvent之前发协议登录成功；该主动关闭路径不声称到达LoginEvent |
| 合成offline1.18.2进入虚拟世界、收到提示、发送`w08-release` | `LIMBO_REGISTER → LIMBO_ENTER → LIMBO_RELEASE → LIMBO_EXIT → 重发profile → LOGIN拒绝`及清理；无ServerPreConnect／后端尝试 |

首次Profile为`LoginInboundConnection`且保attemptId；重发为 **`InitialInboundConnection`**，丢失identity关联，后续Player又不同。实际组合证实更强W08-A交接缺口；脚本按合成场景名字验结果不作为生产关联方式。原profile观测须区分阶段；清理又调用`LIMBO_EXIT`，callback次数不能当业务完成回执。

最早组合driver以为首响应只会加密／拒绝，不识Limbo早期login-success；第二次又用旧64KiB字段边界读合法chunk帧而reset，该报告未接受。独立有界2MiB frame reader、保64KiB单独登录字段后最终干净通过；未patch插件、增超时、加重试、改生产设置或宣称兼容性修复。

当前observer JAR SHA-256：`35813209234af84aedb1e96e157ba25222c77542f944fd04ae3479b5f4983ed8`；Limbo探针：`59461df1f8126012c27bbccae6e6542ed11fb84b8e7d39a4b8c72a4f2687e8d7`。runner／driver及原制品摘要均在报告；§1旧摘要仅标当时A运行，不代表新探针。

### B1后剩余门槛

小范围 **Limbo进入／提示／释放机制已验**，并非完整适配器或提供者选型。仍需原证据→Player可靠关联、精确早期结果policy／hook、新旧客户端矩阵／真官方session、完整虚拟／Paper等待限制及forwarding、网页确认／逐目标准入与撤销、同名挤占／fallback／迟到转向、保留插件／配置库存及R01–R07／R13／R14决定。下一部署输入为另外五JAR、脱敏LimboAPI／LimboAuth／Velocity相关配置及下文已确认拓扑的精确Via位置／版本。LASLOG仍V36／`w07-p1`／46，W09未启用。

## 6. 已确认登录服／业务服拓扑——2026-10-22

用户确认 **Paper26.2-92是登录／等待服**，**业务服有多个版本，通过Via互通**。后续截图及说明已将所示ViaFabric／旧ViaBackwards定位到业务服，Paper登录服另有新版Via插件，见下表；玩家客户端也可能自行安装Via。精确二进制、各服覆盖范围及实际协议路径仍待核对。

```text
客户端（可选自装Via，版本／设置可能不同）
  → Velocity4.1.0-SNAPSHOT build16
      ├─ Paper26.2-92 登录／受限等待服
      │    ViaVersion5.11.1-SNAPSHOT＋ViaBackwards5.11.1-SNAPSHOT
      │    DeluxeHub3.8.2
      └─ 业务服 A／B／…（多个版本）
           截图Fabric业务服：ViaFabric0.4.14+77-main＋ViaBackwards5.0.3
代理端Via仍未新确认，不推定所有业务服装相同模组。
```

此前无Via的代理console截图仅为当时进程的历史证据；现在用户明确确认后端及可选客户端转换，不代表新确认代理端安装。不同业务服的转换组件版本可不同。

Paper／兼容实测前，需锁定**登录服实际snapshot JAR**的内嵌版本／摘要，补forwarding、Velocity内部server名及代表性最老／最新业务版本。玩家可选客户端转换设置单独记录，不把mod变成必需；旧YAML中的`lobby`仍只是示例。对应验收：

| 路径 | 所需证据 |
| --- | --- |
| 最老支持客户端（含1.18.2）→ Paper26.2-92等待 | 验真实旧客户端到新后端转换链、等待限制／链接展示／可信身份转发；仅有名为Via的插件不证明支持 |
| 携带UUID客户端 → 等待 | 原login-start UUID／协议证据与转换合成字段及后续profile分开记录 |
| 等待 → 不同版本业务A／B | 实际最终目标准入＋逐目标协议兼容，协议可通不等于授权 |
| A→B拒绝、转换失败或fallback | 沿既有已建立会话规则拒新目标，不任意fallback到业务服或复用旧准入 |
| Rememberme恢复目标 | 上次服仅偏好candidate，不因版本或恢复目标跳过必需等待及逐目标准入 |
| 可选客户端Via与原生无mod客户端 | 分记Velocity实际收到的协议／UUID、客户端原生版本及已知转换设置；玩家自报版本设置不作可信身份／来源证明，不把来源不明的合成字段默认为原声明 |
| DeluxeHub菜单／命令／插件消息目标请求（若配置） | 先查真实配置／实现，再验该路径经过同一协调器及最终目标准入；大厅菜单、LuckPerms节点、后端插件消息均非游戏许可 |

这是部署输入澄清，不是新增产品规则、实测或提供者决定。B1仍27 JVM、每基线同17裸代理案例及三组合场景／十检查；Paper／Via验收仍待完成。

### 补充Via文件名证据

前图显示 **`ViaBackwards-5.0.3.jar`**、**`ViaFabric-0.4.14+77-main.jar`**。用户现确认它们位于**业务服mods**，并说明部分玩家也自行安装Via；玩家版本／设置未提供，不把图中版本推广到每个客户端或业务服。`LASVCPlugin/ref/`目前无这两文件，仍是文件名标签、非内嵌版本／摘要／加载证据。

- [精确ViaFabric发布元数据](https://api.modrinth.com/v2/project/viafabric/version/0.4.14%2B77-main)，version ID `H5kLGJTQ`，列 **Fabric** loader、客户端／服务端用途、2024-07-23发布、包含1.18.2至1.21的游戏版本及内嵌ViaVersion依赖。[上游文档](https://github.com/ViaVersion/ViaFabric/blob/707d51cdccfd774488f8a7206e90afee4b7a5c7c/README.md)确认其为Fabric客户端／服务端实现，不是Paper／Velocity插件；当前上游兼容表不能作为这份旧制品的能力证据。
- [精确ViaBackwards5.0.3元数据](https://api.modrinth.com/v2/project/viabackwards/version/5.0.3)，version ID `Kn9W09hI`，2024-08-07发布，列游戏版本到1.21.1，支持Fabric／Paper／Velocity等loader并依赖ViaVersion。tag5.0.3定位`4c56605ca0355eb5f36215a14349b2545d2b2bed`，[README](https://github.com/ViaVersion/ViaBackwards/blob/4c56605ca0355eb5f36215a14349b2545d2b2bed/README.md)亦说明可与ViaFabric同放mods目录。

这两个旧业务服版本的发布元数据均**未列26.2**，但这不代表登录服转换栈：用户在下表提供了另一组更新snapshot插件。不把ViaFabric装进Paper／Velocity、不悄换当前新版或凭目录推定旧到新兼容结果。客户端转换可早于Velocity观测login字段，后端转换属于另一段链路。本次未对Via文件新增二进制或运行验收。

### 用户提供的Paper登录服插件清单

| 位置 | 精确可见文件名 | 证据范围 |
| --- | --- | --- |
| Paper26.2-92登录服`plugins` | `DeluxeHub-3.8.2.jar` | 用户截图；具体启用功能、菜单／命令／插件消息行为及等待限制尚未查配置 |
| 同一登录服 | `ViaBackwards-5.11.1-SNAPSHOT.jar` | 仅文件名版本；仍需锁定snapshot／内嵌版本／摘要及实际加载 |
| 同一登录服 | `ViaVersion-5.11.1-SNAPSHOT.jar` | 仅文件名版本；仍需锁定snapshot／内嵌版本／摘要及实际加载 |

所示业务服及登录服组件的**安装位置问题现已澄清**，不代表协议兼容已验。可选客户端Via路径须与无mod原生客户端一起验；客户端转换不补官方认证、不建立Minecraft绑定，也不授权目标。

三份登录JAR后来已提供并由§7实测，上表截图级库存为历史。真实部署DeluxeHub配置及脱敏forwarding／服务器映射仍待查。下文合成命令用于执行实际PROXY动作，不声称等同用户生产菜单。

## 7. W08-B2 Paper／Via初始化、实际JoinGame及DeluxeHub目标拒绝

### 固定输入及执行边界

只读`LASVCPlugin/ref/`现有三份真实登录插件：

| 文件 | 字节 | SHA-256／实现版本 |
| --- | --- | --- |
| `DeluxeHub-3.8.2.jar` |2000228| `8a217a8f4d9ad01b86d5d77a1fa939d51ab7b6213ece7e96b689c95008b013ba`；Bukkit main `net.zithium.deluxehub.DeluxeHubPlugin`，3.8.2 |
| `ViaVersion-5.11.1-SNAPSHOT.jar` |6332080| `c40e43397d83de8a715e5763556cad7377b9efd94a1b2ea8ffce0fb46de4e15a`；字节码实现`git-ViaVersion-5.11.1-SNAPSHOT:c124b30` |
| `ViaBackwards-5.11.1-SNAPSHOT.jar` |1378833| `ad45b4cca1c246a489a9c38fe7cb39f9718af17149b3bfd0468051d9a2404951`；实现`git-ViaBackwards-5.11.1-SNAPSHOT:8fb4660` |

Paper为§5官方摘要固定26.2-92，现已下载启动，非与用户生产服务JAR比对。独立观察插件使用Paper API26.2.build.92-stable，SHA-256 `31103ce20aec0e375e13c3b461ecd15e8fe0ce6b975986efc71064642453b241`，核仓库checksum后本地固定。Java25；协议客户端 **minecraft-protocol1.66.2／minecraft-data3.97.0**，完整树由`tools/w08-probe/paper-client/package-lock.json`锁定，`npm ci --ignore-scripts`安装到忽略的build目录。

每次新建loopback临时目录／世界及合成名字，只复制不改ref二进制，不启改已有代理／服务器／存档／SSO／LASLOG。临时配置关更新检查和metrics；全部离线合成身份，非官方认证、网页确认或权益证据。既有普通21＋独立Rememberme六仍 **27 JVM零失败错误跳过**；完整offline构建及四种可选探针制品通过。snapshot16的17裸代理案例再次通过，检查普通JAR不含四探针namespace或第三方参考类。

### 直连Paper：三个客户端／十一检查通过

`run_paper_ref.py`加载原DeluxeHub／ViaVersion／ViaBackwards，使用DeluxeHub内嵌默认配置，仅关更新。ViaVersion报告服务端 **26.2 (776)**，ViaBackwards注册协议、DeluxeHub正常启用。客户端直连临时Paper，未启代理转发：

| 案例 | 必需且已观测完成条件 |
| --- | --- |
|1.18.2／758| login-start无UUID，收到真实JoinGame及位置包、发teleport确认、服务端记录加入 |
|1.19.2／760、可选UUID省略| driver显式清`login_start.playerUUID`，同样完成JoinGame／位置／服务端加入 |
|1.19.2／760、可选UUID携带| driver显式给合成`12345678-1234-4234-8234-123456789abc`，完成条件通过，服务端仍使用精确名离线UUID |

三者最终均为`UUID.nameUUIDFromBytes("OfflinePlayer:" + exactName)`，非随意声明UUID。driver记录自己发送字段，不作为生产来源证明。注意该库旧协议`playerJoin`事件发生在login-success，早于名为`login`的实际JoinGame包；只据`playerJoin`或名字标签判断UUID状态的早期B2报告已被取代。接受条件要求登录成功、实际JoinGame和位置全部出现，非等待时间或事件名称。

接受报告：**`build/w08-probe/paper-reference-dd1385e9-f230-44de-a312-1f93c75114d9/evidence.json`**，三客户端／十一检查、正常停服且零记录错误行。

### Velocity→Paper→DeluxeHub请求拒绝：三连续客户端／十一检查通过

`run_paper_gateway.py`启动官方Velocity4.1.0-SNAPSHOT build16＋独立`w08-paper-gateway-probe`，Paper26.2-92＋三原插件及独立public API观察插件。**Modern forwarding**每run新秘密，不写证据报告。夹具仅允许内部`w08-waiting`，其余目标全部固定拒绝；不调用LASLOG，也未接主监听旧布尔／JSON逻辑。

合成DeluxeHub命令`/w08target`配置`[PROXY] w08-forbidden`。实际`ProxyAction`字节码确认在`BungeeCord`发UTF字段`ConnectOther`、玩家名、目标；命令执行原JAR动作，非复制发包逻辑。固定[build16 BungeeCordMessageResponder](https://github.com/PaperMC/Velocity/blob/00759e52790e85e148efc08adb7e7dd29e6c5110/proxy/src/main/java/com/velocitypowered/proxy/connection/backend/BungeeCordMessageResponder.java)将其解析为普通连接请求。

三个连续原生1.18.2客户端均：

1. Velocity观测758／无声明UUID，只连接`w08-waiting`。
2. Paper观察到相同转发UUID、Via客户端758／服务端776；服务端加入后客户端收`W08_PAPER_READY`。
3. 客户端执行配置的DeluxeHub原动作；`ServerPreConnectEvent`实际目标为`w08-forbidden`、previous为`w08-waiting`，夹具拒绝并发安全marker。
4. 独立status命令确认当前仍`w08-waiting`，不只是socket仍开；无禁止目标arrival，注册为该目标的真实TCP listener统计**零连接尝试**。

最终接受报告：**`build/w08-probe/paper-gateway-bf6562ff-41b6-4138-b2e8-f6fb9720f8cb/evidence.json`**，三连续客户端／十一检查，双进程正常停、该run零错误行／keepalive不匹配。UUID断言绑定三处client／proxy／Paper观测及独立计算的离线UUID，真实TCP listener统计禁止连接零；取代此前未显式绑定三处UUID值的`paper-gateway-0bb308b8...`报告。仅验一个配置命令→PROXY路径，不代表GUI点击、所有plugin-message sender、全部转服或生产准入撤销。

### 失败及中间观测保留

- 初版启动断言期待不存在的日志文本，后改为真实初始化消息；该中断run停服时Via更新检查未结束，产生`IllegalPluginAccessException`，临时夹具现关更新，不宣称修上游。
- Node开始没找到忽略目录依赖，显式`NODE_PATH`及锁定安装修正；早期DeluxeHub部分配置改变启用模块数，最终直连／代理使用内嵌默认配置，仅保明确测试改动。
- **W08-B3阶段交接差分（机制已复现；原自然故障尚未完全归因）：** 临时protocol758 tap置于客户端端点与Paper之间，仅记录协议阶段、keepalive ID和时间，不记录包体。固定Paper26.2-92／Via版本且移除DeluxeHub时，直连透明对照通过（`paper-reference-266b472e-17cd-4780-aa4e-4221f8ba4caf`）；将首个配置阶段keepalive回复暂存到JoinGame转发之后，可确定复现相同ID的“without matching challenge”断开（`paper-reference-6a0d36ec-678c-4600-b994-ef7ed228d8a4`）。Velocity4.1.0-SNAPSHOT-16链路三客户端透明对照通过（`paper-gateway-0674b4f2-75a9-4c03-be37-cdf2262481d7`），暂存回复可确定复现同一Paper不匹配（`paper-gateway-823d5011-7112-4a47-a7f1-b4e34ecc9ef5`）；一次单客户端、无配置暂存的透明代理run也复现了不匹配（`paper-gateway-1639249d-c848-480d-9191-efcf94bef97a`）。该run中tap记录ID `229356576`双向往返约早于JoinGame转发149ms，随后Paper将同一ID报告为无匹配。tap使用两个独立relay线程，会改变调度；记录事件顺序不等于Paper listener实际处理时间。这些是隔离loopback观测，不是生产复现。
- 已检查实际运行Paper JAR字节码。`ServerCommonPacketListenerImpl.createCookie()`调用`KeepAlive.copyForListenerHandoff()`；它将`lastKeepAliveTx`和两个ping统计器复制到新建的`KeepAlive`，但不复制`pendingKeepAlives`。`handleKeepAlive()`匹配队列头或后续排队的challenge；新队列中不存在的ID会被拒绝。这给出了回复跨阶段延迟时的具体Paper listener交接机制。注入relay暂存回复期间会暂停proxy→Paper方向，因此确定性故障注入确认了该时序边界。无hold复现与同一竞态相符，但relay双线程改变调度，无法确定Paper实际分发每个包的时刻。首次冷连接报告没有保留足够包级证据，不能断言它遵循了完全相同的序列；**其精确原因仍未证实**。未改Paper／Via／Velocity、未加重试或放宽超时、未丢弃keepalive，未改生产环境。
- 初版收到拒绝后立即发`/w08status`，默认命令限制下2/3查询未执行；合成driver现将两独立命令隔150ms，不改Velocity50ms限制、不加重试，最终三次均执行。keepalive ID为有界合成诊断证据，非凭据或业务回执。

### 复现及下一门槛

```powershell
python tools/w08-probe/prepare_paper_client.py
python tools/w08-probe/prepare_paper_api.py
.\gradlew.bat build w08ProbeJar w08LimboProbeJar w08PaperProbeJar w08PaperGatewayProbeJar verifyW08RefArtifacts --offline --no-daemon --console=plain
python tools/w08-probe/run_paper_ref.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run_paper_gateway.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run_paper_ref.py --java-home "$env:JAVA_HOME" --observe-backend --keepalive-only
python tools/w08-probe/run_paper_ref.py --java-home "$env:JAVA_HOME" --observe-backend --hold-first-config-response --keepalive-only --expect-keepalive-mismatch
python tools/w08-probe/run_paper_gateway.py --java-home "$env:JAVA_HOME" --observe-backend --keepalive-only --client-count 1
python tools/w08-probe/run_paper_gateway.py --java-home "$env:JAVA_HOME" --observe-backend --hold-first-config-response --keepalive-only --client-count 1 --handoff-delay-ms 250 --expect-keepalive-mismatch
```

下一步将原冷连接证据关联到精确attempt／profile／Player结果；查真实DeluxeHub等待／菜单／forwarding配置，覆盖可选客户端Via、新版原生协议、完整等待限制、两适配器释放、碰撞fallback／迟到转向及实际业务版本。不要求玩家mod；R01–R07／R13／R14产品提供者决定及R10／R11真实service／准入协议仍挡W09。**完整W08未完成，B2/B3不等于生产就绪或授权。**

## 8. W08-C——有条件的public profile→Player对象identity桥梁

### 问题、实现及固定源码

旧 `InboundConnection == Player` 断言仍为false。C调查能否通过public API观测到的**同一个Java `GameProfile`对象**，将已记录attempt关联到确切Player；不按名字、IP／端口、UUID值、客户端属性、cookie或profile标记关联，不在profile字段中塞ID。`ProfileIdentityLinks`仅在`src/w08Probe`；可选Limbo探针调用它的public观察方法，编译classpath引用probe输出但不打包进去。普通两个JAR均不包含这些类。

源码仍固定A／B1相同修订：

- Velocity snapshot16的[`AuthSessionHandler`](https://github.com/PaperMC/Velocity/blob/00759e52790e85e148efc08adb7e7dd29e6c5110/proxy/src/main/java/com/velocitypowered/proxy/connection/client/AuthSessionHandler.java)将`profileEvent.getGameProfile()`传给新Player；[`ConnectedPlayer`](https://github.com/PaperMC/Velocity/blob/00759e52790e85e148efc08adb7e7dd29e6c5110/proxy/src/main/java/com/velocitypowered/proxy/connection/client/ConnectedPlayer.java)的public `getGameProfile()`返回存储引用，但public `setGameProfileProperties()`会创建替代profile。`GameProfile`不可变，字段相同不等于引用相同。public `InboundConnection`没有attempt标识、附件map或Player交接token。
- 实际LimboAPI013034d的[`LoginListener`](https://github.com/Elytrium/LimboAPI/blob/013034de70f41f611f388e9c73e1a677e41b7870/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginListener.java)从profile创建Player，再发public `LoginLimboRegisterEvent`；[`LoginTasksQueue`](https://github.com/Elytrium/LimboAPI/blob/013034de70f41f611f388e9c73e1a677e41b7870/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginTasksQueue.java)以该Player当前profile及`InitialInboundConnection`重发Profile，再用**同一Player**发Permissions／Login。本探针仅订阅public事件，不新增反射、内部channel访问或上游patch。

临时tracker最多128活动attempt、每attempt八个profile别名、一个确切Player，沿用最初三秒**观察**截止。Identity map按引用，不按`equals`、名字或UUID。同一个profile事件中观察到的original→result可明确建别名；未知替换不能靠字段反推。共享profile冲突或别名超限会失效跟踪。关闭／停服／到期移除引用，迟到profile／Player事件不能重建到期attempt。这些是夹具边界，不是建议的连接／等待／重试TTL或认证决定。

### 已执行案例

| 案例 | 结果及边界 |
| --- | --- |
| 裸离线／精确名字大小写变体／合成UUID改写 | profile引用将已知inbound attempt串到Permissions／Login；旧inbound对象比较仍false |
| 加密HTTP200夹具与迟到夹具 | 普通夹具成功可关联；延迟3.4秒成功到Profile／Login时不复活attempt。fixture204／500／abort／reset仍public `INCOMPLETE_UNKNOWN` |
| 已观察事件内clone profile | 明确original→result引用别名可关联最终Player，不按UUID／名字兜底 |
| 裸代理在最后观察者后clone | Permissions／Login保持`UNLINKED`；低priority不等于事件完成回调 |
| Limbo进入／提示／释放 | 原Profile、`LoginLimboRegisterEvent`、重发Profile（`InitialInboundConnection`）、Permissions和拒绝Login记录同一attempt |
| 确切Player已关联**后**替换属性 | Login仍按Player identity关联，`sameProfileObject == false` |
| 首次Player关联**前**克隆属性 | `LIMBO_REGISTER`、Permissions、Login均`UNLINKED`，名字UUID虽相同仍不猜。这是必需反例，不是漏断言 |
| 两条同时`W08OffTwin`连接，同离线UUID | 两者均在任一最终拒绝前到达held Login阶段；各保不同attempt及确切Player关联。全部Login拒绝，不验证已登记同名共存、挤占仲裁或后端兼容 |
| 等待中客户端关闭 | 确认真实Limbo进入，无后续Login；客户端半关闭并读完EOF，避免发送中诱发reset错误 |
| 等待释放延迟3.4秒 | 客户端持续读包答心跳；observer活动时到期，迟到Profile／Login不恢复关联，无自动重试或续期 |
| 显式`pre-limbo-profile-request-plugins: ['las-w08-probe']` | base profile handlers移到Limbo前，独立post观察者记录重发profile。实际顺序不同于普通Velocity priority假设，所以观察接点是需实测的配置依赖，非通用契约 |

接受报告均在`LASVCPlugin/build/w08-probe/`：

| 运行 | 报告目录 | 结果 |
| --- | --- | --- |
| 裸snapshot16 | `run-693cdbaf-4fc0-4585-9ae0-3c1dfa6301ff` |21检查（原17＋四项关联断言） |
| 裸稳定22 | `run-f03df7e5-d656-4fd8-87c1-f88e3b50b253` |同21检查 |
| Limbo／Rememberme默认profile顺序 | `ref-combination-74e4ca29-eafc-4e26-a9d7-be8665d33ebf` |11客户端／22检查、正常停、零proxy错误、无后端尝试 |
| 显式pre-Limbo profile顺序 | `ref-combination-6ce6b88b-3d61-42ab-bcfb-d1ba391096be` |同11／22条件 |

报告记录实际代理、原ref、探针JAR、driver和runner摘要。不使用生产配置、运行中服务器、已有存档、SSO或LASLOG进程。裸代理官方验证仍为合成HTTP夹具，Limbo运行使用离线合成身份。

早期C运行`ref-combination-c85ab237...`／`ref-combination-af1be625...`保留失败证据：最初driver停读3.4秒造成心跳积压、最终拒绝后仍写包；现延迟由临时等待handler异步安排，客户端持续服务协议。关闭用例起初在服务端发送时导致reset错误，现半关闭并在既有有界socket超时内读到EOF。初版断言还误认为Player已关联后clone应擦除关联，以及显式pre-Limbo提取后base回调还会看到两次Profile。修正后的反例在Player首次关联**前**替换profile；不宣称上游兼容修复、压制结果、提高产品超时或加重试。

### 验证及后续门槛

完整Java25 offline构建及四探针JAR任务通过。普通测试现**26**（原21＋五个identity／到期／冲突／别名上界测试），零失败错误跳过。未改的六个原Rememberme测试保留此前通过报告（此次`verifyW08RefArtifacts`为up-to-date），可用JVM证据合计32。两套裸代理实机还检查普通／Shadow JAR不含探针／ref类；Python编译通过。

```powershell
.\gradlew.bat build w08ProbeJar w08LimboProbeJar w08PaperProbeJar w08PaperGatewayProbeJar verifyW08RefArtifacts --offline --no-daemon --console=plain
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --correlation
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --pre-limbo-profile
```

**C缩小关联接缝，不等于提供者契约完成。** 仍须受支持的不可变attempt→Player handle，或审过且锁版本的适配器，明确监听顺序、profile替换和生命周期归属。public API仍没有Player前HTTP204／500／加密／传输精确终态；`UNLINKED`、inactive和观察到期都不能授权重试窗口。profile identity不能保证其他插件改字段后的正版UUID完整性，不能替代网页确认、LASLOG签发connection或逐目标准入。R02／R13／R14及全部署／版本／等待矩阵仍开，C不选提供者、不启W09。

## 9. W08-D——早期结果差分及提供者比较

### 范围与复现

`run.py --early-outcomes`扩展已有固定摘要裸代理夹具。接受run同时开`--correlation`：原17检查＋C四项关联组＋八项新差分＝**每版29检查**。代理／JAR、三秒观察期、代理十秒read timeout、无凭据合成客户端及普通插件行为未变；只改临时`WireClient.java`和Python runner。未增加内部adapter、反射、JVM agent、源码复制、patched proxy或生产session-service替代。

HTTP夹具提供已知原因作为对照；**这些是测试外部真值，不是生产网关插件已经能收到的事件**。合成名字仅选择夹具场景，不是关联方法。报告保留sequence／时间／status／请求数及public attempt结果，不记完整hasJoined URL、`serverId` hash、shared secret、verify token、key或profile properties。上游raw日志刻意保500／429／503／传输错误和loopback地址，不是认证结果API。

| 官方固定参考 | 接受报告，均在`LASVCPlugin/build/w08-probe/` | 结果 |
| --- | --- | --- |
| Velocity4.1.0-SNAPSHOT build16，源码`00759e52790e85e148efc08adb7e7dd29e6c5110`，SHA-256 `aebade8be3b15d7c3c61514a50ce857cbf78ee87bd32e8d16d2352c6ca3e472f` | `run-6ec5246b-6e0f-4485-990b-175bd3a669fc/evidence.json` |29检查、正常停、普通JAR不含probe／ref |
| Velocity4.1.0稳定22，源码`a078053e26eff94b106afcaf594f9fde2897c592`，SHA-256 `bff15036c6a43f0db66600ee405407aa71e95fbf05d692e35e8ab364c7c9083d` | `run-357a8e1f-0ad4-4827-8c4a-4b60eb09a3d4/evidence.json` |同29条件 |

更早D运行`run-fad99ed8...`／`run-0e10fa09...`同样过29，但未显式记录sequence事实／请求数汇总；`run-437bc0bc...`／`run-72daf390...`补事实后也过29。以上最终报告还显式断言每新增案例恰一个public attempt及一个END。HTTP200／204等均合成，非真实账号或live Mojang验证。本轮裸代理不复验Limbo／Paper、客户端mod、安全资料签名各版本或生产插件组合；C／B证据保持各自范围。未为runner新加JVM单测；最新普通JVM实际执行仍26项零失败错误跳过，六个未改Rememberme保此前通过。两run已执行Python语法及javac编译／运行。

```powershell
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --correlation --early-outcomes
```

### 八项新增案例

八项均只有一个public `PRE_LOGIN` attempt，`END`为 **`INCOMPLETE_UNKNOWN`**，没有Profile或Player `DisconnectEvent`，不被推断为无效账号或可开重试窗口的信号。

| 合成原因 | driver／夹具证据 | 插件实际看到 |
| --- | --- | --- |
| HTTP429 | 完整服务响应，客户端收到加密拒绝 | 未完成inbound转inactive，原因未知 |
| HTTP503 | 相同传输完成，不同status | 同样public unknown |
| 读到请求后socket关闭，无HTTP响应 | HTTP client报header EOF；**一个**public登录attempt内有**两次**fixture请求 | 同样unknown；请求数不是attempt数 |
| HTTP200头声明100字节，只发6字节后关闭 | HTTP client报截断body EOF，一次请求，加密拒绝 | 属传输／body失败，不是profile验证成功；public unknown |
| 正确RSA加密了错误verify token | proxy在启用加密／session HTTP前关闭，driver收到EOF前不主动关闭 | 零fixture请求，无profile／Player，public unknown |
| verify正确但shared-secret字段截为一字节 | session HTTP前关闭；E后来定位为包长decoder拒绝，非RSA handler异常 | 零fixture请求，无profile／Player，public unknown |
| HTTP200被hold时客户端关闭 | runner等请求已进入，令客户端半关闭并读EOF，等public关闭观测后才释放200 | 关闭先赢；停服前未观察到profile／Login复活 |
| 同序列，hold HTTP204 | 独立gate控制的204对照 | 同样public unknown；迟到204不把此前关闭追认为已验证认证拒绝 |

两个等待响应时间线明确断言`REQUEST_ENTERED < PUBLIC_CLOSED_BEFORE_RESPONSE < RESPONSE`。例如snapshot16的hold200为sequence11／12／13，hold204为14／15／16。`RESPONSE`仅表示夹具提供该响应，不证明已关闭客户端或callback接受；最终断言两attempt停服前都无Profile／Login。全部临时child／proxy／HTTP fixture均清理，不使用已有目录／世界／服务。

无响应endpoint在两版都被访问两次。没有加应用重试，是native Java HTTP栈重复GET。未来hook须区分协议请求细节与一个native认证attempt，去重终态通知，不能每个HTTP交换开新窗口；未改重试配置或工作站JVM参数。

### 固定源码解释及待定政策

两个固定[`InitialLoginSessionHandler`](https://github.com/PaperMC/Velocity/blob/00759e52790e85e148efc08adb7e7dd29e6c5110/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java)均在创建Player前做crypto和`hasJoined`；callback先查`mcConnection.isClosed()`，再处理throwable／200／204，其他status走unavailable。声明长度body截断走传输异常，不是有效200 profile。verify／密文错误更早退出。`MinecraftConnection.exceptionCaught`会抑制部分frontline细节并关channel；close及内部known-disconnect都不能证明session拒绝。

已查实际snapshot16 JAR的public connection／player事件列表及`javap`签名：`InboundConnection`只有activity／protocol／address，`LoginPhaseConnection`新增login-plugin-message consumer，Login／Disconnect均要Player。在被查API中没有早期HTTP／crypto-result事件或不可变attempt→Player交接。login-plugin-message callback、客户端踢出文字、`LoginEvent.getServerIdHash()`或解析日志都不能补齐可信终态，也不拿hash材料当关联键。此结论只针对固定二进制，不外推所有未来Velocity版本。

固定LimboAuth1.1.14 [`AuthListener`](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/src/main/java/net/elytrium/limboauth/listener/AuthListener.java)将username放进`pendingLogins`，channel关闭时删除，online Limbo注册成功时先删除。这只看到**未完成关闭**，分不出204、429、传输失败或本地退出。它的`PreAuthorizationEvent`已携带Player及本地账号记录，不是native Player前session结果hook；fork它不改观察边界仍有相同歧义。

仍有两类不同决定：

1. **技术：** 获得受支持native hook、维护窄且锁版本的集成，或在修改后的产品规则中只用public unknown。建议下一技术调查为[接管§5.1](minecraft-authentication-takeover.md)的窄native观测／交接hook；本节不选定或部署实现路线。
2. **产品R02／R03：** 未建route的LEGACY_NAME首次正版attempt未完成且原因未知，是否可开已确认五分钟共享名窗口，以及去重／重开限制。即使有精确native hook，也不能推断客户端发加密响应前本地退出的真实原因，不能区分主动退出与凭据丢失。HTTP204只是找不到matching joined session，不是已验证密码错误。只接受204可能漏掉普通离线启动器本地关闭；接受unknown关闭则刻意包含普通退出／网络故障，须明确批准。既有PREMIUM route及UUID_HINT失败仍不适用，不能把outage／error／expiry暗改成该信号。

接管§5.1现有提供者比较、建议handle／outcome／生命周期契约和竞争验收。**W08-D完成限定差分，不关闭R02／R03／R13、提供者验收、完整W08或W09。** 未改schema、route、window、challenge、service凭据、权限或正式监听行为。

## 10. W08-E——实验native观测源码overlay

### 问题与制品来源

E验证：不把crypto、session HTTP、route政策或准入移进插件，能否以连接自有handle＋不可变native结果snapshot补D／C两个接缝。用户同意继续技术原型，不等于批准重试谓词或生产提供者。本轮构建运行的是**已修改实验代理**，不同于A–D未改官方参考；此前“没有hook／patch”是当批事实，不能用来描述E。

[`prepare_native_hook.py`](../../../LASVCPlugin/tools/w08-probe/prepare_native_hook.py)下载snapshot16修订`00759e52790e85e148efc08adb7e7dd29e6c5110`的**六个SHA固定源码**：`InboundConnection`、`MinecraftConnection`、`InitialInboundConnection`、`LoginInboundConnection`、`ConnectedPlayer`、`InitialLoginSessionHandler`。加三个明确标识本地native模板，对固定原可执行JAR编译，仅将生成类及实验元数据叠加到独立 **`build/w08-probe/native-hook-snapshot16/velocity-W08-E-THROWAWAY.jar`**。不是Velocity完整源码／release构建，也不是上游支持API。未改`src/main`、Gradle source set／runtime依赖、官方reference或用户`ref/`原JAR。

生成器保原验证器和控制流，只插观测；下载原源码及修改副本在忽略的`upstream/`／`sources/`保声明，生成`source-overlay.patch`，`manifest.json`记全部输入／模板／输出摘要和生成类。六个重编上游文件含inner类共九replacement class，加三个native类＝12个overlay class entry。可执行JAR缺的源码注解另锁SHA（`checker-qual3.53.0`、JetBrains `annotations26.0.2-1`），仅编译不打包。JAR manifest title／version、`META-INF/W08-E-THROWAWAY.json`及startup warning明确实验身份；保留的上游version资源不等于官方身份声明。

| 制品 | SHA-256 |
| --- | --- |
| 原官方snapshot16，重核未变 | `aebade8be3b15d7c3c61514a50ce857cbf78ee87bd32e8d16d2352c6ca3e472f` |
| 最终实验proxy overlay | `3a46732799cf367d95dc8d3e8ec088d8ab40fbd73d8e5e307cfaab2b351821bf` |
| 独立`w08-native-observer.jar` | `7cacbd93b7f5bf25e4fca798cf997e97ae61d418fbf4486ccc7b74fc3cb0ad0e` |
| 接受run所用生成器 | `21f00e634cd88d05736420e8206fa735cee09ce085fb6ad473362c54df857f53` |

`--verify-rebuild`两次重编，在本机Java25／Python下确认proxy／observer摘要完全相同。改／新增ZIP entry元数据固定，仅重置该原型自己的生成class目录；archive比较确认无意外原entry改动，并查普通／Shadow插件JAR不含native实验。这是同输入本地可复现，不是跨toolchain或release可复现。runner启动前复制overlay进新run目录。未commit、改branch或提交上游。

### Native事实与关联结果

`MinecraftConnection`持有不可变`W08NativeSnapshot`：新随机进程内handle、native sequence、outcome、原UUID／精确名／mode及closed。`RESULT`与`CLOSED`为独立事实。实验`InboundConnection.w08NativeSnapshot()`默认对未知实现返回null，三个native wrapper／Player override。不按名字IP／端口／UUID值／profile引用／token／cookie映射，合成名字只标断言。

native observer是独立带guard插件；既有base探针仍每次Login拒绝、无后端。原public C tracker继续三秒到期，unknown／unlinked仍如实；物理连接仍活动时native handle可能继续存在，这**不等于**复活过期business attempt或网页凭证，未来登记契约仍须按自己的生命周期消费。

| 案例 | 实验native结果 | 保留边界 |
| --- | --- | --- |
| 合成session HTTP204 | `SESSION_JOIN_NOT_CONFIRMED`再独立close | 未确认joined session，不是密码判断，旧public tracker仍unknown |
| HTTP429与500／503 | `SESSION_SERVICE_RATE_LIMITED`与`SESSION_SERVICE_UNAVAILABLE` | 依赖status不授window权 |
| native HTTP重复无响应GET／声明body截断 | 每连接一个`SESSION_TRANSPORT_ERROR`和close | 多HTTP交换不变成多认证结果 |
| 错误加密verify token | `CLIENT_PROTOCOL_OR_CRYPTO_REJECTED`再close | 零session HTTP |
| D的`W08BadSecret` **1字节**secret字段 | 无认证结果，pending snapshot以`PROTOCOL_OR_TRANSPORT_ERROR`关闭 | 固定1.18.2 decoder在认证handler**前**查最小包长，不能叫已观察RSA异常 |
| 新128字节完整长度、RSA内容无效 | `CLIENT_PROTOCOL_OR_CRYPTO_REJECTED`、零HTTP再close | 独立用例真正进RSA处理 |
| hold200／204期间关闭 | 仅pending→closed，无接受的迟到结果／Profile／Login | close不被迟到响应覆盖 |
| 夹具200成功／迟到成功 | 原`SESSION_VERIFIED`保过可变profile事件 | 合成session非真实官方验证，public三秒observer过期后native证据仍可存在 |
| 离线UUID改写／最后观察者后clone／Player属性clone | 原离线证据及handle保留，最终profile可不同 | 仅**观测**完整性，还未强制执行；夹具本来就拒Login |
| 实际Limbo原／重发Profile、首次登记前未知clone、延迟释放 | PRE／PROFILE／PERMISSIONS／LOGIN同native handle，public引用关联可已失效 | 本次窄accessor实验无需修改LimboAPI／Rememberme源码或JAR |
| 同名同离线UUID连接重叠 | 最终Login仍不同native handle | 全拒绝，不验已登记Player挤占／共存 |

裸代理除shutdown外，对明确预期结果要求一个result和一个已交付close、native sequence1→2；unknown／pending关闭不得造结果。异步事件可能日志乱序，按native sequence排序。Limbo报告断言11唯一handle、选定替换／延迟用例连续性、双连接不同handle、预期result数及每client一个已交close。

### 接受报告与命令

报告均在忽略的`LASVCPlugin/build/w08-probe/`，记录上表**同一份**最终实验proxy／observer摘要、原reference及runner／probe／driver输入：

| 运行 | 报告 | 结果 |
| --- | --- | --- |
| 裸native原型，D差分＋完整长度RSA＋native断言 | `run-ee1de357-eb17-44a7-b3fd-87f26be1b2b6/evidence.json` |31检查组、正常停、普通插件不含native／probe |
| 原LimboAPI／Rememberme默认顺序 | `ref-combination-657d91c6-924c-49ce-be4d-c8b8525eda33/evidence.json` |11客户端／27检查、零proxy错误、无后端 |
| 同原件显式pre-Limbo顺序 | `ref-combination-f9e7f0ab-0c5b-49c7-9aad-fbcdc1c4cbe4/evidence.json` |同11／27条件 |

```powershell
python tools/w08-probe/prepare_native_hook.py --java-home "$env:JAVA_HOME" --verify-rebuild
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --pre-limbo-profile
```

裸命令一条完成prepare／compile／run。原型仅Java25／Python，无TUI／数据库，以JSON snapshot暴露真实native路径状态。未新增镜像模型JVM单测；既有普通26及原Rememberme六保先前范围。native原型执行javac／runtime及Python编译，不据此推断正式产品验收。关闭native flag后，最终未改官方snapshot16对照（`run-a0ea3fcd-c67e-4985-9beb-3eb2a01fb6f4/evidence.json`）再次过D全部29检查，含普通制品隔离。

### 失败观测与明确未完成边界

- 首次overlay编译因可执行JAR无源码nullness／JetBrains注解失败；两个锁摘要compile-only补齐，不造stub或改runtime依赖。
- 首次native运行`run-26006cbe...`在RSA结果断言失败；源码及实际字节码确认1字节secret在native认证前就被长度拒。旧反例仍pending／unknown，另加完整长度invalid RSA触达预期crypto分支。后一个harness run误在shutdown后加此用例，connection refused；已移到shutdown前，旧日志保失败／中间证据。
- 一次首次native Limbo命令超过terminal300秒、无捕获报告；之后进程核对未留该实验Java／Python。后续原有有界命令正常完成，不能称兼容根因已解或改timeout修复；javac子进程现明确90秒／60秒上界。早期成功`run-ec00d05a...`、`ref-combination-cdd9150b...`、`ref-combination-4586091e...`早于最终metadata／pin，不作最终摘要验收。
- **关服交付仍未解决。** `fireAndForget`不保证晚native-close drain，接受bare报告明确`shutdownDelivery.closedEvents = 0`、pending `SHUTDOWN_SNAPSHOT`及`guaranteedDrainImplemented = false`。不把它计作已交native close或造认证结果；受支持hook仍须shutdown归属／drain／loss契约。
- 连接内状态无需全局无限native handle map，临时observer最多保128 inbound。但不是生产有界event交付：未实现backpressure、丢失恢复、崩溃replay、受支持ABI或完整close分类，也没证明所有状态修改都event-loop串行；unknown／read-timeout／shutdown组合仍须继续。
- 是**六源码文件对已有可执行JAR的class overlay**，不是完整上游源码构建、通用二进制兼容证明或发行物。原声明和生成diff保留，提供者／许可／release仍独立决定。仅snapshot16；stable22、Paper-path native、真实账号服务、secure-profile、invalid-service200／schema及生产保留插件组合未验。
- snapshot在既有native解码／key检查后的成功分支观测，不新增完整响应验证器或修原控制流。最终UUID／名字／mode矛盾强制拒绝、observer失败政策、真实LASLOG登记／准入都缺；合成Login本来全拒绝，不等于该身份完整性guard已实现。

**E证明一个固定实验组合的native handle／结果可行性。** 下一技术工作是完整源码构建hook、有界结果／close交付、明确shutdown／loss、分支／secure-profile覆盖及不一致身份强制检查，然后才考虑受支持adapter。R02／R03仍须产品决定：native handle也无法知道客户端提交加密响应前取消的真实原因。未改route／window／challenge／schema／service凭据／权限，不启W09或生产提供者。

## 11. W08-F——有界本地交付与native登记身份完整性

### 真实失败接点与实现范围

新增`--require-native-shutdown-delivery`先在E运行，确实失败 **`Pending shutdown native close was not delivered`**，保留`build/w08-probe/run-6b1439de-2fe3-47bb-bdf9-4f3c9b6c73d7/failure.json`。这是实际proxy／shutdown路径，不是模型测试。固定`VelocityServer.shutdown()`等待已登记Player，但E的pending Player前连接不在登记列表，`fireAndForget`也无shutdown归属／drain承诺。

F保持E可单独选择，新增`--native-lifecycle`及[`native-hook/lifecycle/`](../../../LASVCPlugin/tools/w08-probe/native-hook/lifecycle/README.md)模板，并加一个固定上游文件：同snapshot16的`VelocityServer.java`，源码SHA-256 `c83f307578985b07ae70f3af5b27d265bf8d352b0b473c35c863490e33e7a3fb`。生成器将**七上游源码／14生成class entry**叠到`build/w08-probe/native-lifecycle-snapshot16/velocity-W08-F-THROWAWAY.jar`，保声明／diff／manifest／W08-F元数据。仍是部分**class overlay**，不是完整源码构建或上游SPI。

重编`VelocityServer`要匹配可执行JAR已有bStats relocation（source import `org.bstats.MetricsBase`→`com.velocitypowered.proxy.bstats.MetricsBase`），再加第三个compile-only `spotbugs-annotations4.9.8`，SHA-256 `6f69d6fe9c55a54dcb30e87d8fa2d5f52246af50d7a3445246d9539ef221be1c`。metrics分支行为不变，不打包注解，不加普通Gradle依赖／source set，原proxy／正式插件及ref均未改。

| 最终F制品 | SHA-256 |
| --- | --- |
| 实验proxy | `5fab0a7c954c412036599faeae2c964d971e00178a39f69eed3f51bef0fefb61` |
| 独立F observer | `9fd2846bf74b8632e6c1002247625e55b5c7d6cd2942990921ac3cc0eb21c8c8` |
| 最终报告生成器 | `2578befb7e9be47839afd9463c923f8a5e74ff1179a4fe4b21310e94f66a2d7c` |
| 原snapshot16重核未变 | `aebade8be3b15d7c3c61514a50ce857cbf78ee87bd32e8d16d2352c6ca3e472f` |

本地同输入两次重编proxy／observer摘要相同。新增逻辑只在tools／build，生成器及base runner检查普通JAR排除。未使用产品DB／API／service凭据／route-window writer／人工能力／SSO或生产进程。

### 交付、故障锁存与关服

实验owner为一worker、一in-flight、默认64队列（夹具范围1–256）、最多128被跟踪登录连接、正常1000ms本地handler完成期限（夹具100–2000ms）及**共用三秒shutdown预算**。这些是原型控制，不是接受的生产默认／容量证据。native在所属event loop写不可变结果／close，不等consumer；独立worker用Velocity `EventManager.fire`等待future，连接event loop不等待consumer完成。

普通`ProxyShutdownEvent`前，F停止新track／登记，向所属event loop安排真实channel关闭，等`channelInactive`记录close，再于同一预算内等worker排空。close保原认证结果、增sequence及`PROXY_SHUTDOWN`，非伪造认证失败。受控正常关服时，E漏掉的早期连接现有**一次已交native close**。等待consumer期间，旧A／C public tracker可能先看真实inactive而记`INCOMPLETE_UNKNOWN`，不再等到自己的`PROXY_SHUTDOWN`标签；两个层面分开，native仍严格要求shutdown close，不能改称session失败。

队列溢出或local future失败／超时使该进程owner不可逆unhealthy。未发出的队列事实计`dropped`，已dispatch in-flight计`failed`／未确认：它可能已部分执行、也可能后来继续，timeout**不撤销、不取消、不证明未交付**任意observer代码。不自动重放或repair远端回执。锁存后拒新native track、不能登记；健康／accepting检查与登记提交用同monitor，测试入口故障锁存与新登记不交叉。已登记会话不因observer故障主动全部踢出。

本轮shutdown不变量含pending0时`produced = delivered + failed + dropped`、peak queue／tracked有界、真实close完成、remainingTracked0。`drained == true`只代表本地worker／队列结束，**不是**全成功：故障报告healthy false、有失败丢弃、pending0。healthy场景`delivered`也只证明配置local handler完成future，不是落库、浏览器回执、目标准入或远端接受。

### 所有Login handler之后的登记guard

F将检查置于native **`VelocityServer.registerConnection`**，在awaited Login返回后，不依赖最后监听priority。普通native及本次原LimboAPI队列均调用该点。在所属event loop，要求连接活动、native结果为`SESSION_VERIFIED`或`OFFLINE_ESTABLISHED`、交付层accepting且healthy，并将原native **UUID、保留大小写的精确名字、online mode**与实际Player比较。登记拒绝不改原认证结果。

对抗observer在最低Profile priority改离线UUID／精确名或夹具online UUID，最低Login handler再**刻意覆盖base无条件拒绝**。因此通过证明native guard真的工作，而非夹具本来全拒。每个改写只得一个`REGISTRATION_GUARD`的`IDENTITY_MISMATCH`，不进目标选择。字段／属性相同clone为正对照：native登记成功，独立target fixture拒绝，真实loopback listener计**后端TCP零**；纯换对象不算身份变更。裸运行验离线UUID／名及online UUID；原Limbo验离线UUID／名／相同字段正对照。mode谓词已写，但本轮未执行对抗mode改写。

Limbo早期login-success／虚拟等待可能先于最终native登记。这里只证明**登记／真实后端前拒绝**，不证明任何虚拟等待展示前都拒。guard不实现真实LASLOG准入、路由预期premium UUID匹配、全部登记后修改屏障、账号绑定或碰撞仲裁；false返回目前仍复用上游duplicate-login文字，受支持适配需审定integrity／unavailable消息。

### 最终同制品运行证据

报告均在忽略的`LASVCPlugin/build/w08-probe/`，记上表相同最终F proxy／observer摘要。各报告独立计数，不加成一条E2E总验收。

| 场景 | 报告目录 | 结果 |
| --- | --- | --- |
| 普通裸consumer／shutdown／身份反例 | `run-043609cd-c07c-4ad0-8c04-daa54a6c0b71` |32组，52产生／52完成，queue peak2／64，关服close1，无失败丢弃待办track，TCP0 |
| 每事件100ms后完成 | `run-587ac33b-7e4e-4e35-9b84-33bcfb0bd423` |32组，52／52，peak6／64，close1，同无丢失／TCP0 |
| 原LimboAPI／Rememberme默认 | `ref-combination-1f989c9c-bcad-4cfb-810b-c2f8e4c41a67` |14客户端／30检查，local27／27，只有正对照到目标拒绝、TCP0，正常停／零proxy错误 |
| 同原件pre-Limbo顺序 | `ref-combination-6ac0d2d0-bec1-4199-87ec-e3a2af6eab71` |同14／30及27／27 |
| 永不完成observer，200ms期限 | `native-failure-f8eb2237-430c-475a-9cb8-08821fa89bc5` |10检查，产生3＝完成0＋failed1＋drop2，拒track1，unhealthy／drained／pending-track0 |
| stalled observer，容量2，2000ms期限 | `native-failure-56d1bc95-6ed0-4637-92c4-3ea2d66a1fee` |10检查，产生12＝完成0＋failed1＋drop11，overflow1／peak2／拒track8，unhealthy／drained／pending-track0 |

故障用例先等真实observer-stalled／failure信号，再启动故障后正向登记client，不只靠timer推断。overflow用多个不同socket填满队列，同时一个callback仍stall；不加native HTTP应用重试、事件replay、服务超时放宽或正式监听改动。

```powershell
python tools/w08-probe/prepare_native_hook.py --java-home "$env:JAVA_HOME" --lifecycle --verify-rebuild
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --require-native-shutdown-delivery
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --require-native-shutdown-delivery --observer-mode slow
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --pre-limbo-profile
python tools/w08-probe/run_native_failure.py --java-home "$env:JAVA_HOME" --mode timeout
python tools/w08-probe/run_native_failure.py --java-home "$env:JAVA_HOME" --mode overflow
```

### 中间发现及剩余门槛

保留E真实red关服报告。新增server源码起初缺SpotBugs注解及打包bStats名字，固定compile-only和一个relocation import补齐，不改metrics行为。首个Limbo F（`ref-combination-6e10a432...`）身份／交付已过，旧“任何target attempt都不许”断言失败，因为相同身份正对照现刻意到目标拒绝；修正后明确恰一个正对照且真实TCP0，没有删身份拒绝断言。慢bare中间`run-b0b64dc2.../failure.json`发现public shutdown观察先后变化，native关服close仍独立严格检查。更早绿色F先于最终健康锁／登记串行，不代最终同制品矩阵。

F在受测边界内解决了**本地**关服交付回归，并真实强制最终登记身份拒绝；仍不是生产提供者。完整上游源码构建、稳定ABI／多版本／Paper路径、完整secure-profile／invalid-service200、physical read-timeout／observer抛异常、registry耗尽压力、崩溃重启恢复、导出事件幂等、真实service凭据／准入仍开。已经dispatch且永久stall的observer不被preempt；F约束自身worker／queue／track、锁存未来登记，不约束整个plugin executor或外部副作用。fatal JVM退出／进程丢失时shutdown callback尚未验；三秒和latch均原型选择，非接受产品默认。

登记guard检查当前healthy／accepting和native证据，不等待本连接结果事件完成，登记时事实仍可能排队。未来业务登记／准入契约须自行建立所需的证据确认屏障；本实验不产生可脱离连接或远端复用的allow。

正式插件及26普通＋此前未改六ref JVM证据不受影响，F以javac、Python语法和真实隔离代理／协议夹具验。最终无native flag的官方snapshot16对照（`run-a1f8d855-1b8d-4da0-9e5c-1bc047aab9c8/evidence.json`）再次通过D全部29检查及普通制品隔离。**不据此接受生产／完整源码／提供者或R02／R03重试政策，不改W09 API／schema／route／window／challenge／权限／SSO。** 后续仍须审定完整源码native hook及更广安全／生命周期兼容，政策选择独立处理。

## 12. W08-G——完整Java源码构建与严格响应实验

### 构建范围及来源

G以完整上游API、native **Java**模块、proxy、build logic及deprecated-Configurate包装走原Gradle9.6.1／Shadow任务图，固定commit `00759e52790e85e148efc08adb7e7dd29e6c5110`、Git tree `9a88b11fe7fbaa9811ce2c49760b50839b6dba9b`。不是E／F对官方可执行JAR重编少数class再覆盖。`native/src/main/resources`的12共享库资源只复制并记录摘要，**未重编**；Windows运行／测试使用Java fallback。非官方build16重现或已接受release／提供者。

干净detached基线为`LASVCPlugin/build/w08-probe/velocity-source-snapshot16/`。先以未改源码执行`:velocity-proxy:shadowJar`，API／native／proxy编译成功，本地基线SHA-256 `39489fa24de24449f694287011fb062a27378231e94c13c96e4b6d7bd3e15019`，不同于下载官方reference；基线源码仍clean。独立`velocity-native-source-snapshot16/`加F hook／交付／登记及G验证改动，保上游声明和源码上下文，不进入普通插件source set。不改SSO／生产proxy／旧存档／官方或用户原JAR，未commit／push／提交上游。

[`prepare_native_source.py`](../../../LASVCPlugin/tools/w08-probe/prepare_native_source.py)核baseline commit／clean，拒无关实验输入，按Git LF形式校七原文件摘要，同时记原检出字节摘要。Windows某些checkout为CRLF，首个原字节pin正确拦住，后改为明确canonical-LF核对并**同时保两摘要**，非默许内容冲突。完整构建使用上游未relocate的bStats import，原Shadow完成relocation，不沿用F二进制编译补丁。

独立[`native-source-build.init.gradle`](../../../LASVCPlugin/tools/w08-probe/native-source-build.init.gradle)增加dependency locking、可复现archive元数据、W08-G manifest、解析制品摘要及测试JVM原型guard，不改仓库或依赖版本。`native-source-snapshot16/`保proxy／observer、时间戳build log／manifest、`source.patch`、锁文件／新增源码／共享库摘要、`w08-resolved-inputs.json`、测试汇总及`rebuild-evidence.json`。patch记tracked改动，四新增native源码另保hash及原文件。非完整供应链归档或通用发行包。

| 接受源码构建输入／输出 | 标识 |
| --- | --- |
| 实验源码proxy | `b2aede8bc7655eb8e9f4b9220897df22771ff203d27d0ca2f1b8d5864fa91d6f` |
| 独立observer | `19e52d3b1a23239176bf29c3cd1f2308f971d734b36d2f70ed1d21b55bd72801` |
| 解析输入清单 | SHA-256 `3cdc88365eaeab90f65c290df752c513317ace145e7a9d07092bcacc062ea1a5`；492配置／制品entry，127唯一制品 |
| 全量rerun两日志 | `build-1792850116763066300.log`、`build-1792850185304233000.log`，每次26 actionable task执行，所请求Java compile／archive／test均重跑 |
| 本地重建结论 | `native-source-snapshot16/rebuild-evidence.json`：proxy／observer／依赖输入hash一致 |
| 上游changing依赖 | `com.velocitypowered:velocity-brigadier:1.0.0-SNAPSHOT`，本轮JAR SHA-256 `2d6646ed46d8052fc9f0d504309a0294d08a7c75d534fd84f11db0850cefdcb2` |

初次解析后第二次完整rerun离线成功。lock固定版本／配置，**不冻结可变snapshot内容**；内容摘要只说明本次实际输入，非同commit新online机器必取同字节承诺。492项目配置entry未完整归档Gradle plugin／工具供应链；本机同输入不等于跨JDK／平台／官方release可复现。原Shadow Kotlin metadata重复警告、changing module、javac deprecated／unchecked、Java native-access／test-agent警告保记录；请求的shadowJar／tests不代表format／Checkstyle／release任务通过。

### 真实red与验证改动

先以完整源码构建F等效、未启strict版本，保两个真实失败：

- `run-632e40c9-e24b-443b-84e0-100306a54956/failure.json`：HTTP200 JSON `null`让合成client等到既有socket timeout，无及时安全拒绝。
- `run-ed048d00-0eed-4091-aa56-cfa49b0aae6d/failure.json`：完整HTTP200带**另一个名字**，同native handle进入`SESSION_VERIFIED`／Profile。加强断言按handle不按请求名字标事件，改名无法躲断言。base仍拒Login，不能据此宣称生产游戏绕过。

因此G `--strict-validation`确实改变实验native验证，不只是log。接受200前要求object、32hex**string** UUID、1–16 ASCII Minecraft **string**名字与请求忽略大小写相同、properties array。每property的name／value为string，存在signature也须string；不拒未知extra字段。错误结构／JSON／UUID／名字／properties记`SESSION_RESPONSE_INVALID`，发既有safe service-unavailable disconnect并return，不到AuthSessionHandler／native成功／Profile／Player。HTTP200 key-holder拒绝分支也增加return，不在disconnect后继续初始化；missing／expired／bad secure-profile前置校验记native拒绝事实，再保原disconnect，不造正常PreLogin。

身份政策边界：仅关联官方session名字响应与请求时忽略大小写，返回的精确拼写仍保原不可变证据及最终profile。`W08RespCase`正对照返回`w08respcase`，合成native成功且保该拼写。离线精确名UUID和route归一不变；本实验验证契约不是新接受LASLOG业务／路由政策或完整官方response／签名规范。

### 源码制品运行矩阵

以下均用上表同proxy／observer，各报告独立，不相加成E2E总验收；路径在`LASVCPlugin/build/w08-probe/`：

| 场景 | 报告目录 | 结果 |
| --- | --- | --- |
| 裸D／F生命周期／身份＋六错误200＋canonical-case正对照 | `run-29e2bd1b-fbd0-4a93-b988-25114d81bfb7` |39组，66／66本地完成，关服close1，TCP0 |
| 同场景100ms consumer延迟 | `run-e4f3d318-bc1b-415a-a6f7-3c7b312c11eb` |同39／66-of66／TCP0 |
| missing／expired／invalid-signature secure-profile及真实idle-read timeout | `native-security-dfb7e691-2664-44d9-b4ba-3e5f73dccfe4` |8检查，7／7 native事实，无session HTTP，正常停 |
| 原LimboAPI／Rememberme默认profile顺序 | `ref-combination-14e0cc95-bfb5-4ac9-b8ff-aad049d78343` |14客户端／30检查，27／27 local，仅正对照目标拒绝、TCP0 |
| 同原件显式pre-Limbo | `ref-combination-ff048450-ea5e-4741-abd5-a8297c926949` |同14／30、27-of27、TCP0 |
| 永不完成observer，200ms期限 | `native-failure-6526af40-ac35-4be3-bc64-1ba0cdc6c759` |10计数检查，3产生＝0完成＋1failed＋2drop，拒新track1，pending／tracked0 |
| stalled observer，队列容量2溢出 | `native-failure-9b3b3686-1041-4bbb-9e68-b21c9a1c0ca0` |10检查，12＝0＋1＋11，overflow1、拒track8、无残留 |

六错误200是wrong name、JSON null、invalid JSON、malformed UUID、numeric name、properties非array。均即时加密拒绝，一个`SESSION_RESPONSE_INVALID`加独立close，同handle**无**`SESSION_VERIFIED`／Profile／Permissions／Login。不log body／token／key；仅六结构例，非完整parser fuzz或响应体字节上限。

安全probe仅在临时配置启1.19.2／760 secure-profile enforcement，缺公钥、过期合成2048-bit RSA key、无效512-byte合成official signature均在public PreLogin**前**拒，不造正常business attempt／Player；各unique handle，result1→close2。独立1.18.2不答加密请求，服务端真实1000ms fixture读超时关闭，只有pending→`CLOSED`／`READ_TIMEOUT`，非假认证结果；session HTTP0。不验有效Mojang签名key／账号或所有revision，也不合成HTTP后有效key holder冲突的完整成功路径。

### 上游Java测试与命令

两个完整rebuild均真实运行既有上游测试，只在测试JVM供prototype guard属性：

| 模块 | 通过 | 跳过 | 失败／错误 |
| --- | --- | --- | --- |
| API |17|0|0／0|
| Native Java |4|4|0／0|
| Proxy |204|0|0／0|
| 合计 |**225**|**4**|**0／0**|

Windows四skip为Linux-only cipher integrity及compression integrity／under-reported-size／sanity，不计平台通过；共享库未重编也未以Linux运行。实验树XML及时间戳`upstream-test-results-*.json`记count／skip名／报告hash。这些上游测试与普通LASVCPlugin原26＋此前六Rememberme**分开**，不算业务／后端交付测试。

源码fetch／clean-tree和环境JDK／cache／network输入详[构建指南](../../../LASVCPlugin/tools/w08-probe/native-hook/SOURCE-BUILD.md)。在`LASVCPlugin/`运行：

```powershell
python tools/w08-probe/prepare_native_source.py --java-home "$env:JAVA_HOME" --offline --strict-validation --rerun-tasks --tests --verify-rebuild
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --native-source-build --strict-responses --require-native-shutdown-delivery
python tools/w08-probe/run_native_security.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --pre-limbo-profile
python tools/w08-probe/run_native_failure.py --java-home "$env:JAVA_HOME" --mode timeout --native-source-build
python tools/w08-probe/run_native_failure.py --java-home "$env:JAVA_HOME" --mode overflow --native-source-build
```

首次Git fetch停滞只在新忽略checkout留lock，核无相关Git进程后删该临时stale lock，再用会话network参数取精确commit。首次plugin／依赖解析失败或过terminal deadline，后有界build正常，未改仓库版本或持久化工作站proxy；属于本地setup，不是运行兼容修复。source generator有有限build watchdog／独立log，未升测试timeout／retry来掩盖invalid-response red。

### 剩余边界

G补选定Java源码构建来源，并新增有限malformed response拒绝／无效secure-profile／真实读超时，不代表W08完成。共享库源编译／Linux验收、完整secure-profile valid路径、响应字节／property数上界、JSON duplicate字段、official-service兼容、registry耗尽／observer抛异常／迟到副作用、crash恢复、导出幂等、业务登记前证据确认屏障、受支持ABI、多版本／Paper native、真实client／账号和LASLOG service登记准入仍开。本次`SESSION_VERIFIED`仍是合成session事实，非携凭据官方登录。

F local-only完成／latch限制仍在：超时已dispatch代码可partial／later执行，完成不证持久／远端接收，登记仍可能早于排队结果交付。源码验证已拒本次错误名字／结构，不包最终目标准入及全部登记后身份改写。global latch和时间容量仍原型选择。G不接受R02／R03窗口谓词、提供者／release／许可，不改W09 API／schema／route／window／challenge／人工能力／SSO／生产，目录仍V36／`w07-p1`／46。后续为可审受支持hook封装／兼容及剩余安全生命周期契约，产品选择继续明确分开。

最终隔离检查：Python编译及限定空白／冲突标记扫描通过，baseline仍为上述commit／tree且无修改。未启实验flag的官方snapshot16对照（`run-98b6263b-47b5-47cd-ac76-016b9199daf7/evidence.json`）通过D的29检查，`runtimeSha256`与原官方`aebade8b...`一致，普通制品隔离仍在。runner完成后不留实验运行进程，保留工作区既有未提交改动。

## 13. W08-H——审查包、干净还原与不兼容输入拒绝

### 冻结patch与信任边界

H封装已测G／F供审查，不新增native Java行为。受跟踪入口为[`native_bundle.py`](../../../LASVCPlugin/tools/w08-probe/native_bundle.py)、[审查包指南](../../../LASVCPlugin/tools/w08-probe/native-hook/REVIEW-BUNDLE.md)、`review-support.json`及独立审定`review-bundle-anchor.json`。生成bundle／临时clone／制品／证据均位于`LASVCPlugin/build/w08-probe/`。

接受的`native-review-v3.zip`含17个payload文件及`bundle-manifest.json`：**七修改＋五新增路径**的canonical patch、独立Python工具、两个Gradle init、七锁文件、492依赖记录、observer源码、API MIT／proxy GPL许可、support profile及指南。五新增包含全部四个native Java文件**和G实验marker**，补齐G仅tracked diff的封装缺口。源码原notice／header保留。ZIP不含可执行proxy、原参考插件二进制、凭据或本机网络默认值。

| 审定输入／输出 | SHA-256 |
| --- | --- |
| v3 ZIP |`7209aa6acb9dbf4d79dfefca688205f98081b3f0e96221d78174671ebc901180`|
| 独立固定bundle manifest |`301849342d591638ad6665165540fc9fff5ddf94545b0718748e502bec6ecfcb`|
| 本地support profile |`2e43fa936093464acefd0df30300e48d126718d96b80881d363c1be3f50d80ea`|
| 还原proxy，与G相同 |`b2aede8bc7655eb8e9f4b9220897df22771ff203d27d0ca2f1b8d5864fa91d6f`|
| 重编observer，与G相同 |`19e52d3b1a23239176bf29c3cd1f2308f971d734b36d2f70ed1d21b55bd72801`|
| 解析输入摘要，与G相同 |`3cdc88365eaeab90f65c290df752c513317ace145e7a9d07092bcacc062ea1a5`|

独立anchor固定**整个manifest**，而非只信payload自报hash；同时改payload与manifest也不能通过外部anchor。包内工具要求显式提供独立审定manifest摘要，不能从同一下载payload自行信任摘要。属于本地hash审查，不是签名、作者身份或上游发行来源证明；可改可信工具／anchor的一方仍可重定义信任。

allowlist精确限定§12 snapshot16 commit／tree、已测Java25／Gradle9.6.1、G proxy／observer／inventory、native marker和`InboundConnection`／`W08NativeSnapshot`／`W08NativeObservationEvent`的`javap -public`签名。原LimboAPI013034d／Rememberme1.1摘要只标此前已测输入，不代表任意插件兼容。原官方Velocity及其他制品／revision拒绝，不降级为按名字／close猜关联。

### 真实red：lock mode改变重复资源选择

v1干净还原成功编译，492依赖内容全部匹配，但JAR为`3e757cd33b0fb6eb666b66167952dc00d49d957a3ba3d232e2424710bdffc97e`而非G。逐entry比较无新增／删除、class内容全部一致，只有两项resource不同：

- `META-INF/LICENSE.txt`：G保QOS／SLF4J许可，还原保Checker Framework qualifiers许可。
- `META-INF/services/org.spongepowered.configurate.loader.ConfigurationFormat`：G保Gson provider，还原保Hocon provider。

并非无害时间戳。上游Shadow按优先次序排除重复路径。依赖checker从提前扫描改为各配置原`afterResolve`边界，**单独不足以修复**，v2仍得同一错误摘要。G每次命令均有`--write-locks`，初次还原只读现有锁；匹配G写锁模式后精确重现G，依赖内容及结果锁字节不变。因此H固定`--offline --write-locks --rerun-tasks`，在原解析边界验内容，构建后再核七冻结锁；不放宽摘要，也不复制G resource／class进结果。

保留v1／v2初始包；原拒绝v1 clone／log为`native-review-rebuild-1792854693647869400`，v2受控成功重跑为`native-review-rebuild-1792855276926590400`。原Shadow重复resource／service／license完整性只是**保留，并未修复或接受发行**。G同目录重编不能证明任意模式／平台可复现，本次只接受精确审定模式。

进一步`verify_native_lock_mode.py`单变量对照固定同一fresh patch checkout、两个init、inventory、offline及强制task rerun，只变`--write-locks`。只读锁重现`3e757cd3...`及上述两resource差异、492输入仍匹配；在同checkout启写锁重现`b2aede8b...`及精确observer／不变锁。报告`native-review-lock-mode-1792856484172654600.json`保双build log、逐字节entry比较及检查，不替换独立runtime证据指针，也不新增runtime矩阵计数。

### 独立还原与可执行检查

包内工具仅用Python标准库及外供JDK／Git／Gradle cache，不import／执行`prepare_native_source.py`或`prepare_native_hook.py`。新clone精确clean baseline，index-aware canonical apply冻结patch、复制locks，再核revision／12源码摘要／精确改动面／untracked／锁／native资源。index改动只在新clone。离线native Java／Shadow后验整个JAR摘要、marker／签名、inventory，再由包内observer源码编译并核G摘要。

`native-bundle-check.init.gradle`在每个已记录project配置解析时核包括可变Brigadier在内的**内容**，早于compiler／archive使用，最终492条覆盖匹配。不冻结／沙箱化更早执行的Gradle／plugin／build-logic bootstrap；ZIP不是完整供应链／cache归档。原native共享库仍只核资源hash，未重编。

接受的独立fresh build根为`native-review-rebuild-1792855681638781700`，log `native-review-rebuild-1792855681638781700-build-1792855682833423000.log`，SHA `173725ef5983c2396efbc3483c7056e2beb68abb6b2ed021432f6f3c804b597c`。`native-review-rebuild-evidence.json`记双制品路径／hash、runner SHA `2298e51778a13613df3198cbe682fdea4bbb4cbc065f9c55396cfa3556cc272e`、选项、ABI及依赖报告。

| H检查 | 实际结果／证据 |
| --- | --- |
| 独立proxy＋observer |与G精确同摘要，492输入／七结果锁匹配，核三个公开API契约 |
| 加载独立制品的普通bare runtime |39组，66产生／66 local完成，0失败丢弃，pending shutdown close1，禁止backend TCP0；`run-13126a35-231e-4426-ac27-021433da0d11/evidence.json` |
| 不兼容输入 |13通过；`native-review-checks-1792855942722945300/evidence.json` |

13项拒绝：patch字节改变、多余payload、自洽payload／manifest改写、独立工具未供外部anchor、另一真实repo revision、脏精确revision baseline、native源码改变、共享库字节改变、lock改变、额外untracked Java、原官方proxy、同class但resource不同的失败制品、错误Brigadier内容。修改只在独立新copy／checkout，不改接受build根；wrong-content只改临时预期inventory，不改共享cache依赖。API compile task在配置解析处失败，**无API class或proxy JAR产出**且未到proxy Shadow；更早的build-logic／deprecated-Configurate任务可能执行。

首轮负向harness错误要求log中无API task名字；Gradle即使解析阻止compiler输出也记`compileJava FAILED`。修正为核该失败边界、无class及无proxy archive，原失败log保`native-review-rebuild-1792855858298664400-build-1792855860659228300.log`。属于测试解释修正，不是放宽依赖检查。

在`LASVCPlugin/`外供有效JDK／cache并具已审bundle／anchor后：

```powershell
python tools/w08-probe/native_bundle.py verify
python build/w08-probe/native-review-v3/tools/native_bundle.py build --baseline build/w08-probe/velocity-source-snapshot16 --work-base build/w08-probe --java-home "$env:JAVA_HOME" --manifest-sha256 301849342d591638ad6665165540fc9fff5ddf94545b0718748e502bec6ecfcb
python tools/w08-probe/verify_native_bundle.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --native-source-build --native-review-build --strict-responses --require-native-shutdown-delivery
```

export须显式且拒覆盖版本；新审查用`native_bundle.py export`导出、审完整patch／manifest后单独记录外部anchor。这是已测输入还原包，**非受支持SPI／提供者发行**。H未将G的slow／Limbo／security／fault或225通过／四skip上游测试重算为本轮结果。有效账号／响应上界／native Linux／平台／第三方／runtime许可、registry／observer／crash／export恢复、持久／业务证据确认、Paper／多版本／真实client及service登记准入仍开。R02／R03及提供者政策仍须显式决定，不启W09；目录仍V36／`w07-p1`／46。

H最终检查：冻结包17 payload均通过外部manifest anchor；四个新增／改动Python工具编译通过，限定空白／冲突检查通过，原baseline仍clean。最终对照后进程检查无W08 Java／Python runtime残留；保留其他会话／进程与原有未提交改动。

## 14. W08-I——观察者异常、迟到副作用与native追踪容量

### 问题、输入与独立夹具

I核实三个真实运行问题：Velocity event future正常完成是否代表每个observer成功；已dispatch且timeout的回调能否继续有副作用；128项native追踪满额与复用如何表现。复用H **未改变**proxy，属于边界调查，不是新native源编或受支持提供者修复。

[`run_native_lifecycle_i.py`](../../../LASVCPlugin/tools/w08-probe/run_native_lifecycle_i.py)核H外部anchor／制品／API，单独编译[`W08LifecycleFixture.java`](../../../LASVCPlugin/tools/w08-probe/native-hook/lifecycle-i/W08LifecycleFixture.java)；[夹具指南](../../../LASVCPlugin/tools/w08-probe/native-hook/lifecycle-i/README.md)记录假设与结论。每个临时loopback proxy只加载`velocity`与`las-w08-lifecycle-i`，不加载base public probe或H observer，避免其拒绝／容量掩盖本轮控制。只用公开／实验API，无反射或native源码变更。

| 输入 | SHA-256 |
| --- | --- |
| 精确复用H proxy |`b2aede8bc7655eb8e9f4b9220897df22771ff203d27d0ca2f1b8d5864fa91d6f`|
| I fixture JAR |`76f3fc7099c8d0dbca228291b7e8c10589a53d30230976908ac8ba817539ad55`|
| I Java源码 |`911a577adfbd869b7cde915510799251c6260daf0bec2417183df6a72c1d3c15`|
| I runner |`a567d29814e58740f7a5d46e6d8acf49e6fccc55d12f12a596aa074a45ab8453`|

接受父目录为`LASVCPlugin/build/w08-probe/native-lifecycle-i-6cf23ce8-8a27-40c3-8cd3-0f307b737352/`，aggregate `evidence.json`记各mode报告摘要。每个mode显式`supportedProviderReady: false`并记known gap；`passed`仅表示观察／计数与边界断言相符，**不表示发现的缺口已修**。

### 实际结果

| 接受父目录内mode／报告 | 边界检查 | native汇总／真实结论 |
| --- | --- | --- |
| `throw-sync/evidence.json` |11|4产生／4`delivered`，0失败丢弃、healthy；一次故意抛出并记录的observer异常，后续tail仍执行，两offline控制仍登记后到独立target拒绝 |
| `throw-async/evidence.json` |11|exceptional `EventTask` continuation得到同计数／healthy，一次预期错误日志 |
| `late/evidence.json` |12|3产生＝0`delivered`＋1失败未确认＋2丢弃，unhealthy、trackRejected1；明确timeout后释放仍有一次回调副作用，但不能恢复native登记／追踪 |
| `registry/evidence.json` |15|128个不同online等待，129th socket关、已有128保持；释放槽无需重启可复用，随后offline控制到独立target拒绝；132／132正常future完成、trackRejected1、peakTracked128、healthy、无队列overflow |

四模式均干净关服、pending／tracked归零、禁止backend TCP0。throw模式各恰好一次**预期**handler错误，不是zero-error兼容结果；late／registry无handler错误。不新增上游225通过／四skip结果，也未重跑H39或G slow／Limbo／security／fault矩阵。

### 异常缺口：event future完成不等于消费者成功

固定snapshot16 commit `00759e52790e85e148efc08adb7e7dd29e6c5110`的`VelocityEventManager`捕获同步listener异常、记log后继续；`ContinuationTask.resume`同样记录exceptional continuation并恢复后续handler，最终aggregate future正常完成。真实控制覆盖两路径，含低优先native tail及首次异常后的继续登记。

`W08NativeDelivery`只等待`EventManager.fire(event).get(...)`，因此看见正常完成后递增冻结字段**`delivered`**，不记failed且health仍true。此前F／G／H计数应理解为**event-chain future正常完成**，而非每个observer处理成功。future异常／timeout／queue overflow，与被事件管理器吞掉的handler异常，是不同故障面；任意observer throw当前**不能可靠触发**原型失败锁。native登记仍可成功，本轮再由独立target拒绝；不证明必需外部consumer已接受证据。

此处收窄旧措辞，不改旧数字。必需consumer须有自身拥有的显式成功／失败契约，不能把broadcast future正常或无错误日志当业务确认。I未改Velocity通用异常隔离策略，也未新增业务ACK API。

### 迟到副作用：timeout不是取消或恢复

首个native RESULT回调等待临时`release-callback`文件，Login独立等`release-login`。runner先观察native200ms完成超时、确认尚无副作用，才释放回调并等真实effect／event tail，然后才释放Login。证明的是**真实timeout后local副作用**，不是按sleep猜取消或重放。

捕获RESULT snapshot仍为原不可变证据；回调完成不改已记failed／unconfirmed，也不清health。held Login到native guard得到`OBSERVER_UNAVAILABLE`，后续新连接拒track。两后来close事实计dropped，而此前已dispatch RESULT确可执行。不提供回滚／抢占、远端写、持久回执或crash／restart保证。

### 容量缺口与受控复用

registry建立128个真实758 socket、handle各异，均停在encryption request后且不发送encryption response。第129个native track拒绝、socket关闭，已有128 socket保持。关闭一个并观察其CLOSED tail后槽位释放，新socket以新handle进入encryption；剩余held socket通过逐个CLOSED-tail屏障关闭，分开queue压力与追踪容量。之后offline控制登记并到独立target拒绝。最终132事件、peakTracked128、trackRejected1、healthy、无overflow／loss。

但第129个连接仍发一次公开**PreLogin**。`W08NativeObservation.login()`在`track()`失败后请求close却返回`void`，`InitialLoginSessionHandler.handle(ServerLoginPacket)`继续发事件，只在后来核liveness。初次red的该callback snapshot仍open，最终报告则`closed: true`；这种次序差异也说明PreLogin／accessor存在不代表native已接受。两轮均未见该被拒online socket进入Login／登记；被拒offline／crypto变体及全部race仍未证安全。

最初“容量拒绝后无PreLogin”断言在`native-lifecycle-i-79434631-d1cf-4073-9f34-a347ed7e590a/registry/evidence.json`真实失败。随后错误清理一次关闭128 held socket，造成64队列overflow（129产生、1完成、128丢弃），属于cleanup混杂，**不能证明registry满本身必然全局unhealthy**。最终夹具显式记callback escape为未修缺口，并串行清理以隔离容量／复用，不假称预期early-abort契约已通过。

### 复现与后续门槛

在`LASVCPlugin/`具备已审H包／还原和Java25后：

```powershell
python tools/w08-probe/run_native_lifecycle_i.py --java-home "$env:JAVA_HOME"
```

可用`--mode throw-sync`／`throw-async`／`late`／`registry`限定。配置／control／编译／日志只在生成目录；callback200ms／queue64／registry128及held合成等待的30s read timeout均为**夹具设置**，不是产品默认或生产timeout改动。client无官方凭据／encryption response，请求体丢弃不保存；文件gate是本地控制，不是远端证据。runner关闭自己的socket／listener并停止自己的proxy。

下一技术工作更明确：使必需consumer成功／失败独立于吞异常的broadcast监听器，并在公开PreLogin**之前**停止被拒native追踪。仍须拒绝offline／race路径、observer副作用归属／期限、crash／replay协调证据。mandatory-consumer登记／ACK语义须窄审，不能静默升级为业务endpoint或授权屏障。稳定provider／ABI／native平台／有效账号／真实service／响应上界、持久业务确认及其余W08门槛仍开。不决定R02／R03触发重开，不启route／window writer／W09或新能力；目录仍V36／`w07-p1`／46。

I最终检查：Python runner语法、隔离Java编译／runtime及限定空白检查通过，H冻结17 payload仍核验通过；原baseline精确commit／tree且clean。最终进程检查无W08 Java／Python runtime残留，保留工作区原改动及无关进程；未commit或操作生产／SSO。

## 15. W08-J——被拒native追踪在PreLogin前终止

### 真实red与最小native修复

J修复I的特定callback-admission缺口。新严格控制在未改H上要求被拒track **在PreLogin之前**终止，`native-lifecycle-i-0f905171-037c-4db3-976c-6a0ae9ef8837/registry/evidence.json`真实失败：`Rejected native tracking still dispatched PreLogin: W08IOverflow`。与I初始red不同，本轮串行清理得到129／129正常future完成、healthy、peakQueue1、零overflow／drop，排除了批量清理混杂。

[`native-admission.patch`](../../../LASVCPlugin/tools/w08-probe/native-hook/admission-j/native-admission.patch)在冻结H v3上仅编辑两个Java单元：

1. `W08NativeObservation.login()`返回`boolean`，首次track成功true；被拒仍记`OBSERVER_UNAVAILABLE`／请求物理关闭，再返回false。重复调用不重新接受，上游packet-state本已要求首次登录状态。
2. `InitialLoginSessionHandler.handle(ServerLoginPacket)`核返回值，false立即返回，早于secure-key校验、PreLogin、profile或认证工作。这里`return true`表示**包已消费**，不是登录接受。

新增明确J marker，显式`requiredConsumerAcknowledgement: false`。公开snapshot／accessor／event API不变，内部方法descriptor从void改boolean；因此J编译**完整上游Java树**，不是假设二进制兼容的overlay。不新增独立verifier、retry、UUID／名字分流或业务政策。

### 源码／构建审查范围

[`prepare_native_admission.py`](../../../LASVCPlugin/tools/w08-probe/prepare_native_admission.py)核H并新clone还原，校验／apply J delta只使用该临时clone的index，再以继承内容checker及有独立J身份的派生init构建。核全部13累计源码路径、七锁、12保留native资源；`--offline --write-locks --rerun-tasks`保H审定模式及492依赖内容。不重跑G／F字面源码替换，也不改H／G树、制品、冻结17 payload v3或anchor。

接受源码根为`native-review-rebuild-1792912061665697200`；`native-admission-j/candidate-1792912061523026000/`保delta／init／manifest／build log／proxy／observer。累计改动为H12路径＋J marker；源码／许可notice继承H，delta／candidate不是新完整发行／供应链归档。

| 审定J输入／输出 | SHA-256 |
| --- | --- |
| Proxy |`042eb0f9de886d874fc5452dd3a8dd433b89c667249adaa892c3e957839898ae`|
| J delta |`2762db82a4115fa0cdf2d9abfd2095cfe94fa18b0523299b50f4ea7d99652ce7`|
| 派生J build init |`65f311f864f4c544a7cbba1013f8fbfa5c49ffb805d3db7ea6929768b306aa5a`|
| Builder |`68ae6dc5d94cc0f0f411d30f99f6241d222abc6bc9a9b4a97f8fc5b91e40b911`|
| Build log |`c5baaefd66215247a37f1a05dbedc46e44320ac0983199064cbf595cbed4d681`|
| Observer，与H相同 |`19e52d3b1a23239176bf29c3cd1f2308f971d734b36d2f70ed1d21b55bd72801`|
| 依赖inventory，与H相同 |`3cdc88365eaeab90f65c290df752c513317ace145e7a9d07092bcacc062ea1a5`|

`admission-j/review.json`另固定J proxy／delta精确摘要，属本地审查anchor，不是签名或上游／提供者接受。loader核H seed、source revision／tree、delta／init／内容hash、精确proxy／observer、marker／manifest身份、继承公开签名及内部boolean方法，不匹配不静默fallback。原**H runtime verifier仍以`Unsupported native runtime artifact digest`拒绝J**，没有扩大H allowlist。

逐entry与H比较，J只新增`META-INF/W08-J-THROWAWAY.json`，改manifest身份及两源码单元产出的三个class（`W08NativeObservation`、`InitialLoginSessionHandler`、内部`LoginState`）。其余entry内容全部匹配，包括H讨论的重复license／Configurate资源。这里只是一轮fresh完整源码构建、固定审定模式，不是跨平台／通用重编保证；bootstrap覆盖及未重编native库限制仍在。

### 严格拒绝与回归结果

生命周期夹具新增close cause，并支持`--expect-prelogin-abort`。该flag使满容量同时测试**online与offline**被拒请求：无PreLogin／Login、各有新handle的PENDING close／`OBSERVER_UNAVAILABLE`，不捏造认证结果，不影响已有128等待。释放槽后新handle可进入，串行清理后offline登记控制只到独立target拒绝。observer超时后，同样两种新请求须在PreLogin前停止；`--native-admission-build`加载审定J并要求这些严格断言。

接受生命周期父目录为`native-lifecycle-i-07364dc8-1202-4e37-9898-04768ae68804/`，共用runner保I命名目录／schema，但记录J runtime／provenance及`expectNativePreLoginAbort: true`。更新fixture JAR `34e597f752ac137d6ba62d1739e48f67f46c3bf0a198e5b9b40c7acb8fea251c`，Java源码 `395536ed158e5e8f68f759325e918972a636b876274b3d9114c3bc39a79f6fb1`，runner `232c8b003ae184ca85267cfca67d777a40f2eb55192fd3267574f09b233d8937`。

| J执行 | 实际检查／结果 |
| --- | --- |
| 严格registry |15；133产生／133正常future完成、0失败丢弃overflow，peakTracked128、trackRejected2、healthy；被拒两模式均无PreLogin，已有等待／复用保留 |
| 迟到回调／failure latch拒绝 |12；4产生＝0`delivered`＋1失败未确认＋3丢弃，trackRejected2、unhealthy／drained；online／offline早拒、迟到effect不清latch |
| 同步throw／exceptional continuation控制 |各11；各4`delivered`、0失败丢弃、healthy、1预期handler错误；明确剩余异常ACK缺口，非observer契约修复 |
| 普通bare `run-4fa2080f-53ca-4949-9080-dbe26b184e48/evidence.json` |39组，66／66正常完成、shutdown close1、零loss、禁止backend TCP0 |
| 原Limbo／Rememberme默认 `ref-combination-4399adce-de89-4daa-8db2-4788d37ba7df/evidence.json` |14客户端／30检查，27／27正常完成、零proxy错误、TCP0 |
| 同原件显式pre-order `ref-combination-a850d967-20aa-4eb8-b913-471cc5ad3e1b/evidence.json` |14客户端／30检查，27／27正常完成、零proxy错误、TCP0 |

四生命周期模式均drain／干净退出，pending／tracked归零、禁止backend TCP0；throw控制各保1预期错误，不宣称zero-error兼容。普通／组合回归继续覆盖native UUID／名guard、同字段clone正对照、Limbo handoff及关服交付。

J源编确实重跑上游Java suites：API17通过／native4通过＋4 Linux-only跳过／proxy204通过，合计**225通过、4跳过、零失败错误**。skip方法名与计数保candidate manifest及源码树XML。共享`.so/.dylib`仅核hash未重编，Windows Java fallback不是Linux平台接受。与普通插件26＋此前Rememberme6／业务测试分开，不升格LASLOG交付。

### 复现与剩余归属契约

在`LASVCPlugin/`具备已审H输入、有效外部JDK25／Gradle cache后：

```powershell
python tools/w08-probe/prepare_native_admission.py --java-home "$env:JAVA_HOME" --tests
python tools/w08-probe/prepare_native_admission.py --java-home "$env:JAVA_HOME" --verify
python tools/w08-probe/run_native_lifecycle_i.py --java-home "$env:JAVA_HOME" --native-admission-build --expect-prelogin-abort
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --native-source-build --native-admission-build --strict-responses --require-native-shutdown-delivery
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --native-admission-build
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --native-admission-build --pre-limbo-profile
```

省略J加载flag而要求`--mode registry --expect-prelogin-abort`会在H有意重现red。每次J构建新candidate／clone，须匹配本地review才加载runtime；[J指南](../../../LASVCPlugin/tools/w08-probe/native-hook/admission-j/README.md)记录窄patch及信任边界。

**J没有修复必需consumer成功／失败ACK。** Velocity仍记录并吞同步／continuation错误，broadcast future仍可正常完成；冻结`delivered`仍只计event future正常，不是全部handler成功或远端／业务接受。早return也不能回滚迟到effect。必需consumer归属／显式失败ACK及业务证据屏障仍是下一窄契约工作，不是已实现API。

已测容量／unhealthy早拒路径得到修复，不代表全部shutdown／crypto／offline race或登记后改写。native平台／有效账号／响应上界／Paper／完整client-plugin兼容、crash／export恢复、持久service准入、源码发行许可及稳定provider／SPI仍开。不决定R02／R03，不操作SSO／生产，不启route／window writer／W09或权限，目录仍V36／`w07-p1`／46。

J最终隔离检查：四个新增／改动Python工具编译通过，限定空白／冲突检查通过，H冻结17 payload仍核验，原上游baseline仍clean。运行后无W08 Java／Python进程残留，保原工作区改动及无关进程，未commit或操作生产／SSO。

## 16. W08-K——必需本地消费者回执与共用Login屏障

### 归属问题与显式实验契约

K处理I／J的真实缺口：Velocity broadcast future可在吞listener异常后正常完成，因此不能当必需consumer处理成功。K引入**独立必需consumer声明**，不再从该future推断成功。属于完整源码实验proxy／fixture契约，不是LASLOG endpoint或持久／远端／业务回执。

[`prepare_native_consumer.py`](../../../LASVCPlugin/tools/w08-probe/prepare_native_consumer.py)、[K指南](../../../LASVCPlugin/tools/w08-probe/native-hook/consumer-k/README.md)及独立本地`consumer-k/review.json`定义输入范围。K新clone还原冻结H、应用J，再生成可审K delta；累计18路径，新增`W08RequiredConsumer`、`W08NativeReceipt`、ProxyServer登记入口、event-manager Login边界及K marker，替换native delivery／确认。保原notice及H／J输入，不接入主插件JAR。

实验契约为：

1. **单一本地owner：**`registerW08RequiredConsumer(owner,consumer)`核已加载plugin instance及预设plugin ID。未知对象／错误ID、重复、首次native login attempt后的登记拒绝；缺必需consumer使dispatcher故障，并在PreLogin前拒新请求。默认owner `las-w08-native-observer`及数值上界只属夹具／原型，不是生产政策。plugin组合信任不是沙箱、service凭据或人工权限。
2. **精确回执键：**`accept(event)`返回`CompletionStage<W08NativeReceipt>`，handle／sequence／RESULT-CLOSED kind须与事件相同。同步throw、exceptional future、null stage／receipt、错键均使必需路径失败。匹配回执只是该consumer**声明local成功**，不证明其诚实写库或外部service已commit。
3. **调用及完成均有界：**单invocation线程＋一个有界handoff槽，隔离连future都不返回的阻塞`accept()`，不堵native I/O或delivery worker。保一个delivery worker／一个in-flight envelope及原有界队列；出队后调用、receipt等待与broadcast共用一个处理deadline。容量约束backlog，不承诺端到端业务deadline。
4. **计数分离：**`requiredAcknowledged`计匹配local receipt，`broadcastCompleted`计正常chain future（仍可包含吞掉的optional listener异常），K的`delivered`同时要求两者。broadcast停滞即使已有valid local receipt也保守触发管线故障；optional throw不能冒充必需consumer成功／失败。
5. **native结果屏障：**连接自有确认以内部只读stage暴露，监听器完成后共用的LoginEvent返回future异步等本连接结果确认。native登记commit guard仍独立核确认／原身份／live／healthy并保原锁。receipt不能覆盖后来queue／fault状态。Profile／Login监听和Limbo虚拟展示可已发生；保证位于正式native登记，不是全部展示前或业务准入。

timeout／failure使待确认future异常完成、锁unhealthy、如实drop未发envelope，并通过J早拒阻止后来online／offline PreLogin。不自动换consumer／重放／清故障。consumer不得等待自己正在gate的native登记；本地消费失败不把native认证事实改标为凭据失败。

### 真实Limbo回归与共用边界修正

初始`native-consumer-k/candidate-1792915345003759800/` proxy SHA为`1d24d4977d7e8f974e962225d9176efb7dd65d91f4253716ad8735d3dfe39e71`。只在AuthSessionHandler等待，18消费者模式／裸39均通过，但原Limbo两顺序真实失败（`ref-combination-9dbfeeff-c192-4132-9ed0-cce117655ecd`、`ref-combination-ca3f4bdf-996e-42a6-97a7-d5f07cdd84bd`）。同身份正对照被`RESULT_RECEIPT_MISSING`拒，而27事实最终正常完成、healthy，无timeout／error。

排序假设为绕过caller侧等待、handoff错键、处理延迟／失败。原JAR的`javap -p -c`及精确[LimboAPI013034d LoginTasksQueue源码](https://raw.githubusercontent.com/Elytrium/LimboAPI/013034de70f41f611f388e9c73e1a677e41b7870/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginTasksQueue.java)确认独立LoginEvent→`registerConnection`链，不经过native Auth完成方法；未把moving参考checkout当部署证明。

最终将异步屏障移至`VelocityEventManager.fire(LoginEvent)`返回future，native与Limbo caller共用同一确认，最终commit guard仍在；其他事件含无listener优化保原处理。固定Limbo使用的private五参数fire／continuation字段仍兼容；不改原JAR、不增反射、不放宽receipt／身份校验或增加timeout。`initial-auth-only-review.json`保初次失败摘要，最终review为v2。

### 接受构建与精确审查范围

最终源码根`native-review-rebuild-1792916081588303100`，输出`native-consumer-k/candidate-1792916081431657500/`，保K delta、18 source hash、template hash、492依赖核验及实际XML测试计数；七H锁／12 native资源核验，共享库未重编。offline写锁／强制task重跑及bootstrap供应链限制保H／J边界。

| K输入／输出 | SHA-256 |
| --- | --- |
| Proxy |`3a54a8d271d9de2ca9b7b5b32e8970e5908a88cf2fee1aa2cae9d46cf8db132a`|
| 显式登记consumer的回归observer |`a718c75b40bcbdd2c9a4b04a83253337c9d779745a952f3aae4e4ff83bd9896b`|
| 相对J的K delta |`a6d1e850ba6a00a1e437e4a57e176fc95c6aee4d7ac845a06be0e53d13a2cbf3`|
| 派生build init |`7a1d66dfb149e06b120956baab1c9fd1d210cfee07afa04a6316c44bbdd7264c`|
| 本次构建捕获的builder版本 |`1e46aaa83034fd9e743231cacd7c710dd44b6914012075f188ed16bf7c1489c2`|
| 最终build log |`5498a33e4b86d8745a06fcf37ed7f6c13db66b5f6cb031470f26f715b8b9eea3`|
| Consumer夹具 |`fb3dd435c1b874a415fda92bab07e813f8152e4f5515e401297f05fbdea51b1d`|
| Consumer夹具源码 |`087f2c43050538fd7f90e64052b01649092e49e6ec39a395e90efc946b34e22c`|

本地v2 review固定proxy／observer及实际K patch字节。loader核candidate目录边界、revision／tree、J seed、H bundle、init／内容／templates／marker及consumer／继承公开签名，拒绝不匹配，不静默降级。local hash不是作者签名、完整源码供应链来源或稳定上游SPI；H／J profile分开保留。

### 消费者矩阵与故障计数

接受18模式aggregate为`native-consumer-k-run-abc1adc6-71ff-4379-91fe-fa3a56c4c690/evidence.json`，runner SHA `c8ff6c6714cdef0fa0a6fe43020e620d82580fe0ccda76a2651aeef9b3af5978`。后增窄overflow控制为`native-consumer-k-run-13474f53-3160-4443-b2ce-a9c3ff4ec822/overflow/evidence.json`，runner SHA `91cdc5e6a482cd3adcec63d48fc7355d6e1da4c17c68aa057f8371242478039b`。当前一命令含19模式；两批证据保实际脚本版本。

| 模式 | 观察结果 |
| --- | --- |
| `normal`／`ack-gate` |2产生／2 receipt／2完成；Login已允许仍无登记，显式释放精确确认后才继续 |
| `throw`／`failed`／`null`／`wrong` |各4＝0完成＋1失败未确认＋3丢弃，0 receipt；同步throw／failed future／null stage／错sequence使必需路径故障并拒后来online／offline PreLogin |
| `replay` |拒另一连接旧RESULT回执；6＝原2完成＋1失败＋3丢弃，只2 valid receipt |
| `late`／`blocking` |故障后才释放才有真实effect／调用返回，不算有效native完成；4＝0＋1＋3，0 receipt，unhealthy保持 |
| `hung` |调用永远忽略中断；native等待有界，4＝0＋1＋3、pending／tracked0，**drained=false、invocation active1、executor未结束**；隔离proxy约3.37s正常退出 |
| `close` |确认前关闭不复活原连接；不可变事实仍可消费、另一连接正常，4／4 receipts完成 |
| `ownership` |未知owner对象／重复／track后登记拒绝，原consumer仍2／2 |
| `missing`／`owner-mismatch` |缺必需consumer在PreLogin前故障，三请求产生3 dropped close／trackRejected3，无调用或假认证结果 |
| `optional-throw` |1预期broadcast错误，2 valid required receipts／2正常chain完成、healthy；必需成功与optional异常隔离分开 |
| `optional-stall` |1 local receipt接受但broadcast超时；4＝0完成＋1失败＋3丢弃、health false，receipt不绕有界管线 |
| `shutdown` |1 CLOSED／PENDING／PROXY_SHUTDOWN事实被确认，不造认证成功 |
| `registry` |已有128等待保留，两拒绝模式止于PreLogin前，槽复用；133／133 receipts完成，peakTracked128／trackRejected2 |
| `overflow` |queue容量／peak2，持有一个确认并burst；15＝1 valid in-flight完成＋14丢弃、overflow1／trackRejected7；queued确认waiter失败，有效in-flight receipt也不能覆盖health false |

所有情况禁止backend TCP0、native事件pending／tracked0且proxy进程有限退出。**不是所有consumer都drain**：故意hung在shutdown如实报告仍运行daemon invocation；其他情况native调用executor结束。任意observer／外部工作不因报告被抢占、回滚或变安全。file gate属local控制，receipt／日志无官方凭据或原session请求体；future派生回调可故障后继续执行，但不能清latch。

### 普通与原件回归

| 最终K运行 | 实际结果 |
| --- | --- |
| Bare `run-832d4627-fb9c-4f96-9e5a-e532d5d1713c/evidence.json` |39组，66匹配receipt／66完成、shutdown close1、TCP0 |
| 原Limbo／Rememberme默认 `ref-combination-519a8a3d-f97c-4a56-9347-aadff98fae67/evidence.json` |14客户端／30检查，27receipt／27完成、无proxy错误、TCP0 |
| 同原件pre-order `ref-combination-468e41b6-78d1-4206-8bd6-3154ec9d0c58/evidence.json` |14客户端／30检查，27receipt／27完成、无proxy错误、TCP0 |

最终完整Java构建确实重跑API17／native4／proxy204＝**225通过**，另**4 Linux-only native跳过**、零失败错误；没有用初始构建代替最终event-manager修复测试。native共享库／Linux、真实账号及完整生产plugin兼容不因green升格；普通插件／业务／Rememberme测试保此前范围。

### 复现与下一接线边界

在`LASVCPlugin/`具备已审H／J输入及外部Java25／cache后：

```powershell
python tools/w08-probe/prepare_native_consumer.py --java-home "$env:JAVA_HOME" --tests
python tools/w08-probe/prepare_native_consumer.py --java-home "$env:JAVA_HOME" --verify
python tools/w08-probe/run_native_consumer.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --native-source-build --native-consumer-build --strict-responses --require-native-shutdown-delivery
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --native-consumer-build
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --native-consumer-build --pre-limbo-profile
```

K在这些固定组合中实验补齐“声明local consumer失败／本连接结果登记屏障”环节，**不提供远端／持久ACK**。后续gateway adapter须拥有真实LASLOG connection身份／service凭据、幂等事实提交、HTTP／crash不确定性恢复及当前授权核验。local receipt／native登记成功／trusted plugin ID不授浏览器绑定、SSO身份、route／window或游戏权。生产owner政策／上界／稳定ABI／平台／有效账号／Paper／完整保留插件仍待接受；R02／R03及D1–D3／W09门槛显式保留，主监听仍旧boolean白名单。不改domain schema／权限／SSO／生产，目录仍V36／`w07-p1`／46。

K最终检查：加强后的loader核实际patch／init字节及精确审定制品，H冻结17 payload仍核验通过；四个新增／改动Python工具编译、限定空白／冲突检查通过，原upstream baseline仍clean。最终串行进程检查无W08 Java／Python runtime残留，含故意hung调用所在proxy已退出；保原工作区改动及无关进程，未commit或操作生产／SSO。

## 17. W08-L——HTTP事实桥、提交歧义与只读对账

### 归属边界与仅限夹具的协议

L验证K local consumer到HTTP记录器之间“服务端可在响应丢失前提交”的行为。新增独立Java bridge与loopback collector，不新编native proxy，也不交付LASLOG业务endpoint。[adapter建议](minecraft-native-fact-delivery-proposal.md)及[夹具指南](../../../LASVCPlugin/tools/w08-probe/native-hook/fact-bridge-l/README.md)区分已测机制与待定生产契约。

`W08FactBridge`单独加载为K配置owner，为新producer-instance／native-handle取collector签发的`nativeStreamId`，再提交不可变RESULT／CLOSED seq／kind／证据。receipt须绑定protocol／operation ID-type／producer／handle／stream／seq-kind及精确body SHA-256才声明K local成功。collector从临时凭据解析fixture principal，不取body主体；SQLite串行事务原子保operation receipt与有序fact，重放前核当前认证／归属。

**这些ID与路径不是网关API。** 全部走`/__w08_l`而非`/api/v1`，stream仅为native观察关联，不是routing attempt、LASLOG已登记活动connection、人类或准入。SQLite／WAL及两个环境临时fixture凭据不是V1持久化／service配置选择。Java明确拒非loopback／fixture endpoint；不改主插件代码依赖、backend迁移接口、SSO或生产配置。

### 提交状态与native权分开

bridge在I/O前用有界内存保不可变operation ID、序列化body和digest（128 stream／512 operation），不自动POST retry或redirect。响应64KiB／严格UTF-8／JSON及request-body deadline，核精确receipt引用。传输失败／无效ACK为**未确认**，不证明服务端回滚。late模式native200ms先于HTTP2000ms到期，后来正确响应只改bridge认知，不清K失败stage／latch。

reconciliation显式触发且只GET。`REMOTE_RECORD_OBSERVED`是历史commit认知；404的`NOT_OBSERVED`不证明从未提交；不可用／forbidden保不确定。read不替换／完成失败POST future／native receipt／活动连接。获当前授权的旧精确replay只返历史receipt，不撤销terminal；同键改内容、错stream引用及跨gateway拒绝。

### 接受输入与结果

接受aggregate为`LASVCPlugin/build/w08-probe/native-fact-bridge-l-9edcb40f-7fcf-4dfc-b8ad-aa1833771c09/evidence.json`，**10模式／96边界检查通过**。各mode保观察、请求计数、collector记录、restart前后snapshot、native汇总及精确hash。初次较小10模式保`native-fact-bridge-l-ce37f19e-7f85-4811-b0fb-597d7bab857e`，最终额外验seq／terminal证据／并发精确重放及逐operation POST数。

| 输入 | SHA-256 |
| --- | --- |
| 未改K proxy |`3a54a8d271d9de2ca9b7b5b32e8970e5908a88cf2fee1aa2cae9d46cf8db132a`|
| L bridge JAR |`7a8141201e476fa71b9716c1a51db9bae6e53428f4292a1619e194f66147ce86`|
| L bridge Java源码 |`bb442a166ee7a2d0ad9d57a294b5d0f9e870eda19836510b5780af1b04983294`|
| 最终collector源码 |`96daa2e33538d0fd1813ca7e7bb15ea857a8084543b33ae48802540cdd184c8b`|
| 最终runner |`95a9d796bef6f28af4234b8d3aac7a110cd7e0d3a11a2882c793a1992bc7822c`|

| 模式 | 检查 | 实际结果 |
| --- | --- | --- |
| `normal` |8|1stream／register＋RESULT＋CLOSED＝3operation、2fact、terminal；K2 receipts完成，native只到独立target拒绝 |
| `protocol-controls` |13|真实proxy流＋独立raw控制流；精确receipt replay稳定，同键改body409，并发同写commit一次，拒seq gap／跨handle／证据改写，terminal不重开；401／403及当前revocation先于replay／read |
| `fact-commit-drop` |10|fact先commit再无响应关socket，bridge未确认／native失败；真实collector restart保1fact／2operation，GET找到commit但无native receipt |
| `register-commit-drop` |10|stream提交丢响应，无fact或local登记确认；collector restart保1stream／1operation，GET不复活login |
| `late` |10|精确fact ACK在native超时后到达，bridge记已ACK但K required receipt0，unhealthy／后来online-offline拒绝保持 |
| `invalid-ack` |9|fact已提交但response digest错误，拒local成功；诊断read可见原记录，不恢复权 |
| `oversized` |9|fact已提交但>64KiB response拒绝，历史可read而无native成功 |
| `redirect` |9|不跟redirect、trap TCP0，无fact；404 read仅诊断NOT_OBSERVED |
| `auth-denied` |9|stream登记后撤销fixture caller，fact POST／receipt GET拒，无fact或local成功 |
| `proxy-restart` |9|正常重启、同合成名仍新producer／handle／collector stream，2terminal stream／6operation／4fact，不挂旧身份 |

全部模式退出自己的proxy／collector，K invocation／queue drain、native pending／tracked0，**禁止backend及redirect-trap TCP均0**。失败模式native4产生＝0完成＋1失败未确认＋3丢弃，requiredACK0／trackRejected2。仅protocol control有故意POST replay，其余server请求记录未观察逐operation自动POST重复；此为实测，不保证所有HTTP栈／服务端组合。

### 丢失／恢复发现与明确剩余缺口

两commit-drop确实在同SQLite／WAL文件上终止重启collector，再以新获认证GET核记录。证明所测server fixture的**进程重启**，不是断电／PostgreSQL并发／backup-restore／latestness或生产持久性。proxy restart为正常退出，只证新代次／handle；bridge operation清单**不是持久outbox**，crash可丢。

数据库直接可见最重要限制：local failure后collector能保RESULT却**缺CLOSED**，此时实际client已结束；K latch可drop后来close。因此非terminal collector记录不是live游戏连接。生产仍须lease／heartbeat／代次fence／孤立记录／retention及持久client提交owner，不能从缺数据捏造精确close原因。

fixture当前revocation先于replay真实可测，但不是生产鉴权到commit fence。TLS／credential配置轮换／target scope、完整schema及重复response字段、load-backpressure及真实DB竞争仍开。只保有界adapter内存和scratch表，名称／凭据／上界／retention都不是已接受默认。既有游戏session依独立授权撤销契约，不自动套实验global observation latch。

在`LASVCPlugin/`具已审K输入与Java25后：

```powershell
python tools/w08-probe/run_native_fact_bridge.py --java-home "$env:JAVA_HOME"
```

下一归属工作是显式持久提交恢复，以及native evidence到真实attempt／connection模型映射。**R10** service身份scope、**R07** lifetime-live、**R11** 缩权到transfer commit、**R12** 持久化和**R13／R14** 提供者碰撞仍为门槛，**R02／R03**独立产品决定。[API草案](minecraft-gateway-api.md)仅指向这些未定边界，不将`/__w08_l`声明成已实现LASLOG路由。不启W09／route-window／challenge-binding-pass-admission／权限或生产SSO，仍V36／`w07-p1`／46；K此前225通过／四skip／39／Limbo不是本轮重跑计数。

L最终检查：两个新Python工具编译、bridge对已核K编译运行、限定空白／冲突检查均通过，H冻结17 payload仍核验，原upstream baseline clean。进程检查无W08 Java／Python runtime残留，保工作区既有改动及无关进程；未commit或操作生产／SSO。

## 18. W08-M——客户端journal、强杀proxy与历史恢复

### 问题与journal边界

M验证真实proxy进程终止后能否保精确已准备native-fact operation，并作**显式历史**恢复，同时分开缺close与旧native权。由L派生第二bridge并加载未改K，不改K／H／J／L输出、主插件、LASLOG或SSO。

[`W08Journal.java`](../../../LASVCPlugin/tools/w08-probe/native-hook/journal-m/W08Journal.java)是scratch append-only journal，独占锁、4MiB／64KiB上界、frame sequence及SHA-256链，在所测network／ACK边界前force HEADER／CAPTURE／OPERATION／STATE。新proxy代次拒非空旧journal；独立JVM `W08JournalRecovery`默认仅read历史receipt，显式resubmit才在获认证404后送原path／key／精确body。它不挂native future、不完成K receipt、不调用native登记。

journal记录fixture endpoint／credential fingerprint及producer，拒活跃writer／换凭据／换collector。完整frame损坏拒，不完整尾默认拒，只有显式prefix-only修复可截断尾并记录丢弃字节。仅检测已测偶发／部分损坏，不防恶意有效重写、完整suffix删除，不证文件系统断电顺序、加密／OS权限或生产latestness。

### 真实强杀证据

最终接受父目录`native-journal-m-42b95307-e464-4c49-b9ad-a789f1b7e4f6/`，**11模式／103断言**。五模式在journal gate停住时强杀实际Java proxy进程树，不使用shutdown hook／channelInactive。先要求活writer时恢复失败，杀进程退出后才以新JVM读已force prefix。

| 模式 | 结果 |
| --- | --- |
| `normal` |CAPTURE／OPERATION／state，正常RESULT＋CLOSED，collector3operation／2fact／terminal，只读恢复 |
| `capture-before-registration` |CAPTURE后强杀，1captured fact但0prepared operation／collector完全空 |
| `register-before-send` |REGISTER已落盘、POST前强杀，显式原key恢复只建1stream，重复恢复不重复 |
| `fact-before-send` |REGISTER已commit、RESULT已准备未POST，显式恢复恰1fact，不造CLOSED |
| `fact-after-response` |服务端响应已到、本地接受state未记，强杀后观察历史commit，无resubmit／native receipt |
| `fact-commit-drop`／`register-commit-drop` |collector先commit丢响应，restart保记录，新JVM只见原历史，不变local native成功 |
| `revoked-recovery` |当前fixture撤销阻止历史read／resubmit，journal不绕鉴权 |
| `journal-failure` |1000-byte上界可capture却不能prepare mutation，native失败且collector零mutation |
| `journal-integrity` |损坏／torn tail／错凭据／错collector拒，显式2-byte prefix repair通过且不改collector |
| `observed-close` |强杀前确实capture／prepare CLOSED，显式精确恢复一次使stream terminal |

全部退出自有进程、禁止backend／redirect TCP0，无恢复native权报告。`fact-before-send`直接展示丢失边界：恢复后collector有1fact但仍nonterminal，因为未capture CLOSED；`observed-close`只因kill前已真实观察并记下CLOSE才能terminal。文件不能创造缺失native事实。

| M输入 | SHA-256 |
| --- | --- |
| 派生bridge JAR |`09f631bdd54fe6f2e5225ba24ca6b785b6ed015281dc4cf254c8bdca684f5401`|
| 派生bridge源码 |`94f7c7de26e9f74e9023128747deb9c3adfc7e4569ea6fe29910e38507a9436b`|
| Journal源码 |`636ecfb52fb226ebc775121071c9254c76b2e9abc085b9c20ce39451fe877316`|
| Recovery源码 |`da3a946ddbc1aee7b7c4533f888b9a590110e253945b958f5239e1639ed668b2`|
| Runner |`db9e769c19edfa33bd4169f5b75909e324cba807a595c1a9d3452306037232e2`|

K仍为`3a54a8d271d9de2ca9b7b5b32e8970e5908a88cf2fee1aa2cae9d46cf8db132a`；runner以精确L源码／checked anchors派生M并记生成源hash。进程用新隔离文件及临时fixture凭据，恢复供同凭据但journal body不存secret。header fingerprint仅实验防错绑，不提供生产轮换或安全身份trust root。

### 保留失败与较小通过批次

最初`native-journal-m-8bbd662a-a448-48a8-bdfe-df2ce54c5e69/fact-before-send/evidence.json`因Java仍持Windows锁时Python外读而`PermissionError`。修正先证活writer时恢复进程拒绝，再强杀后核prefix；不关锁、不把read失败当持久丢失。之前较小全量通过保`native-journal-m-915e9fd4-c4bb-498a-9da9-b509cfa9e0dd/`，最终多验active writer及collector绑定。

### 限制与后续归属

M只证明所测**进程终止顺序**，不证storage断电／目录fsync、受保护latestness、retention／compaction、加密权限、aggregate恢复deadline或生产retry预算。有限scratch journal逐次有界调用，显式执行而非接受自动重试repair；capture-only不自动prepare／提交，恢复旧operation也不创routing／connection权。

关键仍是journal位于**consumer之后**：K可在送达前fault／drop CLOSED，journal完全看不到，仍loss／unknown。M仅恢复已capture／prepare close，不覆盖所有物理关闭／crash。producer fencing／live lease／缺native capture／真实LASLOG attempt-connection映射仍待归属，历史重交不替用户决定R02／R03或生产恢复政策。

在`LASVCPlugin/`具已审K／L与Java25后：

```powershell
python tools/w08-probe/run_native_journal.py --java-home "$env:JAVA_HOME"
```

[M指南](../../../LASVCPlugin/tools/w08-probe/native-hook/journal-m/README.md)与[adapter建议](minecraft-native-fact-delivery-proposal.md)记录最终边界。真实接线仍须R10 service身份轮换scope、R07 live-retention、R11 commit缩权、R12真实持久及支持provider／association契约。不改主插件接线、backend API／迁移、权限／window／binding／admission、SSO或生产，仍V36／`w07-p1`／46；K此前225／四skip及普通Limbo不重算为M测试。

M最终检查：Python runner编译、派生Java bridge／journal／recovery对已核K编译运行、限定空白冲突检查通过，H冻结17 payload仍核验、原baseline clean。最终无W08 Java／Python进程残留，含五强杀run及恢复JVM；保既有改动／无关进程，未commit或操作生产／SSO。

## 19. W08-N——最近观察租约与producer代次屏障

### 问题与隔离实现

N验证L／M下一边界：不可变receipt／history不证明当前连接存在，旧producer被替换后不能续证据。在scratch collector增加**独立recent observation通道**，从L checked anchors派生新bridge。K proxy／native delivery及主插件均未改；[N指南](../../../LASVCPlugin/tools/w08-probe/native-hook/liveness-n/README.md)与[投递建议](minecraft-native-fact-delivery-proposal.md)区分实验机制和生产lease／provider政策。

`native_liveness_collector.py`复用未改L RESULT／CLOSED handler，独立SQLite表及`/__w08_n/generations`、`/observations`、`/leases/{stream}`和current-generation read，fixture principal来自临时凭据。expected-generation CAS选择producer，同预期版本竞争仅一方成功；retired producer ID不能用新operation复用；旧activation精确replay只返`currentlySelected:false`，不重选。不同fixture principal代次独立。

Java夹具在**所属event loop**采样确切`ConnectedPlayer`／`MinecraftConnection` channel，不按名字／IP／UUID猜；异步hold Login在正式登记前，报告native stream／handle、当前generation及独立observation sequence。样本仅指“配置gateway最近报告确切channel active”，全部响应明确 **`currentPhysicalLivenessProven:false`**；不是人类身份、绑定、白名单或目标准入，采样／网络延迟始终有race。

### 实验状态规则

不可变native fact与recent观察分开存。fact／receipt GET或精确历史POST replay不续观察；observation精确replay保原deadline，只有仍有效且当前stream的新有序样本可续。同键改输入及seq gap拒绝。

真实CLOSED优先；`LOCALLY_INACTIVE`、`OBSERVATION_EXPIRED`、`PRODUCER_RETIRED`及`COLLECTOR_RESTART_UNKNOWN`均不能靠旧／新observation key续。collector用进程monotonic clock＋新boot ID，restart保代次历史但把旧boot deadline标unknown，不跨boot使用monotonic数值。此fail-closed证据模型**仅实验**，非生产timeout／恢复／active-active／接管／物理踢人政策。历史fact恢复不静默恢复recent evidence。

夹具参数：1500ms recent lifetime、100ms sample、500ms HTTP、held合成Login的30s native read timeout。暂停采样不踢native player，选择新producer只使证据退役，不是终止旧进程已建立游戏session；测试不允许任何backend target。

### 十模式接受证据

最终aggregate `native-liveness-n-81c02025-0889-4060-b671-f2fcbb676204/evidence.json`，**10模式／63断言通过**。各mode保证据state、producer／generation／lease行、native历史及owner-loop实际sample；一模式真实强杀proxy，replacement控制同fixture principal两个真实proxy。直接activation race是HTTP／DB并发控制，无game client。

| 模式 | 检查 | 实际边界 |
| --- | --- | --- |
| `normal-close` |6|client物理close后native CLOSED优先，旧observation replay不续closed stream |
| `history-only` |6|历史RESULT read及精确history replay不改observation deadline |
| `renewal-controls` |7|精确sample replay不延，改body冲突／gap拒；下一seq在有效期内续，inactive不重开 |
| `expiry` |7|暂停使远端证据过期，旧／新renew拒，owner-loop仍见本地channel active |
| `proxy-crash` |6|真实强杀留RESULT-only历史，不造CLOSED，recent过期 |
| `replacement` |6|新真实proxy选generation2，旧stream retired，同名新连接handle／stream不同 |
| `inflight-fence` |7|旧sample在serialized generation核验前进入，新producer选定后释放，服务端拒409，即使client先timeout |
| `collector-restart` |7|真实collector restart保代次fact却使旧boot证据unknown，本地channel仍active，renew拒 |
| `activation-race` |5|并发activation得201＋409，旧receipt不重选retired，第二fixture principal独立 |
| `revocation` |6|跨gateway／当前撤销先于read／replay，未授权不改lease |

全部自有proxy／collector退出，禁止backend／redirect TCP0、held Login未到target、无proxy错误。观察失效不报物理终止；crash控制保nonterminal native历史，不造原因／close。其他模式清理后可记录真实CLOSED，但这是早先证据过期之后的独立清理，不混同结论。

| N输入 | SHA-256 |
| --- | --- |
| 未改K proxy |`3a54a8d271d9de2ca9b7b5b32e8970e5908a88cf2fee1aa2cae9d46cf8db132a`|
| N bridge JAR |`f7d52440a7c7fc43293d5450a375e0abd5ad305fb8aad94b44fc02275e3efe8a`|
| 派生bridge源码 |`9e397cf1843a71fcd10eb13e0233d2a4e652be7fb5b6968cbbba273bf351b58e`|
| N collector |`733d8a4820508d4b74fdbd289a32d89ca5a3a23a57b973e63440bbe674f6c42f`|
| Runner |`228d77023ab3c6e5627f5f1835ed2b53ca5fb59c4d7a58d7b540cc6cab1303bf`|

### 保留失败：client timeout与server fence

初始`native-liveness-n-5a06a566-e18c-4d09-9739-e369f71d0a2c/inflight-fence/evidence.json`错误要求client在500ms deadline后、第二JVM尚启动时仍收到409；实际为status0／unconfirmed。最终**不增timeout**，记录gated operation ID，再要求generation2选定后collector该请求为409，旧seq／deadline不续。验证server fence，而不假称超时client应见迟到状态。较小九模式通过保`native-liveness-n-fb16dc35-852a-4308-b788-694b7448b06c`，最终新增renewal／inactive与过期后owner-loop检查。

共享L proxy runner新增可选held-socket read timeout，默认仍5000ms；修改后限定L normal（`native-fact-bridge-l-0bc67903-ceba-480b-ba9f-249ca9f8358b`，8检查）及M normal（`native-journal-m-0c90e761-3f1d-4b47-bade-913b17992029`，7检查）通过。此前完整K／L／M／上游测试仍历史证据，不新增N计数。

### 剩余接线与政策门槛

在`LASVCPlugin/`具已核K／L与Java25后：

```powershell
python tools/w08-probe/run_native_liveness.py --java-home "$env:JAVA_HOME"
```

N未把M journal与观察通道整合，也未解决K drop前native capture；未提供TLS／凭据配置轮换、真实PostgreSQL／restore-latestness、生产heartbeat容量、decision-transfer fence或outage后重建证据政策。单selected producer不是接受多proxy拓扑或挤占／踢旧session权；采样lease永不建立瞬时物理真相或当前LASLOG授权。

后续仍为native capture／loss计数及真实业务association／live／service契约：R07 lifetime-lease、R10凭据scope、R11 commit缩权、R12生产持久及提供者插件碰撞。R02／R03独立window选择，不改主插件接线、backend API／迁移、binding-admission／权限或生产SSO，目录仍V36／`w07-p1`／46。

N最终检查：三个新增／改动Python工具编译，派生Java对已核K编译运行，限定空白冲突检查通过；H冻结17 payload仍核验、原upstream baseline clean。串行进程检查无W08 Java／Python残留，含强杀proxy及迟到collector请求。保工作区既有改动和无关进程，未commit或操作生产／SSO。

## 20. W08-O——主源码新登录协调核心

### 用户明确的实现主线

用户要求按新需求推进而非维护旧入口。O在LASVCPlugin **main源码**实现可复用协调，不再新增collector／native变体；没有激活fake backend或宣称业务API已存在。[协调器契约](minecraft-login-coordinator-contract.md)与[验证指南](../../../LASVCPlugin/tools/login-core/README.md)定义adapter责任和真实接线门槛。

新`gateway/login`含`RoutingRules.kt`、`LoginContracts.kt`、`LoginCoordinator.kt`，现有`LasLogAdmissionClient`实现`TargetAdmission`，JSON请求／引用／期限校验不变。native context是确切channel引用＋每物理channel一次claim，不以名字／IP／Minecraft UUID作连接身份，也不生成业务attempt／connection ID，只采用经核验backend回复。

### 已实现需求流程

| Core操作 | 行为／归属 |
| --- | --- |
| `RoutingRules.select` | UUID_HINT official匹配／不匹配／缺失／不可用；LEGACY route→有效window→profile；route优先、精确名offline UUID，不写route／window或选开窗信号 |
| `begin` | 校验原始UUID来源，取得核验server attempt／expected premium UUID／请求native引用及期限，hint不直接授身份 |
| `recordNativeIdentity` | 核已建立不可变mode／name／UUID，独立记录outcome；相同fact共享原stage、矛盾结束，不等待native Login登记 |
| `finishIdentity` | 异步等outcome ACK，核最终effective身份，采用server connection，拒错引用／过期，OFFLINE不能跳owner确认 |
| `presentWaiting` | native正式登记后才进入配置restricted adapter并取display challenge，waiting key与gameplay map隔离 |
| Challenge重试替换 | 显式retry原operation，metadata-only不造secret，显式replace新key＋known old challenge，旧callback不能污染新状态 |
| `refreshConfirmation` | 仅server state能确认，核引用版本；旧read不回退、同版矛盾拒、confirmed不反转、ENDED不复活 |
| `requestTarget` | 每受控目标新seq／operation；adapter准备首次offline pass／current session，再复用JSONclient；首次unknown阻新签发直至权威session证据 |
| Native commit permit | 精确target／owner／单用／current context-intent-fence-deadline；新意图／已知失效／close／shutdown使旧permit无效 |
| Close／shutdown | 立即local fence、稳定known remote end、迟到匹配登记cleanup不挂重连、显式未知end；native disconnect失败仍尝试known remote end |

owner不阻塞等service；service方法本身也在独立executor，期限覆盖排队／调用／stage，queued开始前核ended，阻塞方法迟到返回不复活login。runtime必须提供有界非阻塞排队／拒绝型service executor及shutdown归属，core不抢占已阻塞代码。native／waiting effect仍owner端口，HTTP／持久／凭据／当前业务权归实现。`prepareAdmission`不是新REST route，真实pass-session／secret恢复／持久清理待映射。确认身份不等目标准入；后续offline用current session、不再browser prompt／initial pass，新物理offline仍确认。

### Native时序与实际commit

`finishIdentity`只等独立outcome及业务登记，不在native注册前等Paper或browser。framework正式登记是另一里程碑，之后才能经registered channel port展示waiting。真实adapter还须避免在PostLogin内等一个依赖PostLogin完成才启动的默认initial backend connection。初始选择、Paper到达及virtual Limbo进入释放仍需受支持provider适配。

transfer adapter须在native critical boundary `permit.claim(actualTarget)`并拥有最终target。未claim却报成功或观察到错目标是violation，结束flow；这是检测，不证明任意plugin／socket effect不可能先发生。local claim后跨系统缩权、未知invalidations及全部native redirects仍R11／provider工作。B不可用不踢实际managed A、不自动换其他game；无gamebackend才进restricted waiting。已知game arrival清旧waiting标记，后来返回实际重进。

全部limit／origin／mapping显式构造注入，test timeout／pass字符串／`laslog.example`不是生产默认。waiting期限在相关操作核验，driver仍须schedule实际close／expiry及pre-Player loss监控。游戏输入不接受SSO／人类凭据主体，browser绑定归server。

### 真实red→green与覆盖

`build/login-core-evidence/red-transitions-1792983756099259400/evidence.json`保四测试／四失败及源码XML：

1. 旧challenge迟到错误覆盖新replacement展示标记。
2. 同server version矛盾确认state被接受。
3. 重复final profile在已确认后返回缓存旧waiting view。
4. native adapter未消费permit却可报成功。

修复同时fence challenge成功失败、保每version remote state、幂等finalization返回当前view、核adapter claim／实际target。另测Native错向及disconnect失败仍known cleanup。第五red `red-expired-native-replay-1792985432426449600/evidence.json`（1／1失败）发现已接受相同native replay被过期initial-attempt期限误拒、踢既有gameplay；现在复用原stage，不新outcome／续期，首次证据仍核期限，矛盾／ended仍拒。

最终`build/login-core-evidence/green-service-isolated-1792986483938788000/evidence.json`：

| 验证 | 实际结果 |
| --- | --- |
| 新coordinator suite |34，零失败／错误／skip |
| 已接受routing规则 |7，零失败／错误／skip |
| 完整普通插件test |67＝原26＋新41，零失败／错误／skip |
| 异步边界 |真实owner／有界service executor、延迟失败乱序future／同步阻塞调用、deadline／invalidation，无阻塞owner wait |
| HTTP集成 |现有JSONclient真实loopback，用fixture服务端connection ID／header／对应Idempotency-Key |
| 打包 |普通及bundled含49一致当前核心class、匹配compiled classes，无W08／ref／native experiment泄漏 |
| 原件任务 |`verifyW08RefArtifacts` UP-TO-DATE，原Rememberme6保既有结果，不新增到67 |

测试为adapter fixture，不是真实route/profile lookup／SSO-browser consent／backend DB登记／native-waiting验收；67或class进JAR不表示端口已实现。较早65／66-test green保中间证据，K225／四skip及native原件矩阵仍以前批次。

| 最终输入／制品 | SHA-256 |
| --- | --- |
| Main coordinator |`fa028a366b86b8c025345e97660dc50c75e8800ac6c9a6213a9aa3790a51048e`|
| Main内部contracts |`5a64057847df1e2de52e517fbc98a71b85e3c74db57c29a1a3a7639dbc8c7c85`|
| Routing rules |`aa0894b063590c30ac3ac65add7292fdc8830d71649126be7dcff6140d2d637f`|
| JSON client admission port |`63ef90f8d14ea66ed8b57be030fe20c718edbf1abd2cfab1a5dc8e3288dacaf4`|
| 普通JAR |`18d6a7efe4525ca7d8169f4c697dcf250e4473577ce060994f83c832841f8aad`|
| Bundled JAR |`62fbcc5ae4b839eec9d15703acd110dbbe791f826b45556b46b39517598b9bf9`|

### 命令、setup观察与剩余真实适配器

在`LASVCPlugin/`具Java25及外部已解析cache后：

```powershell
.\gradlew.bat build w08ProbeJar w08LimboProbeJar verifyW08RefArtifacts --offline --no-daemon --console=plain
python tools/login-core/verify_login_core.py --label green-coordinator
```

首次offline在编译前因所选cache无Kotlin2.4.20 plugin停住；按现有版本、会话proxy联网解析后，offline成功，未改build／dependency版本。已知kapt originating-source警告非fatal。源码／XML／hash只识别本地证据，不是签名release或可复现保证。

下一须native入口／channel、restricted Paper-Limbo及真实已认证`LoginBackend` wire／持久映射，含首pass／current session及durable late-registration/end。内部DTO operation-session-version是adapter候选事实，不冻结wire字段。R02／R03／R06政策、R07 lifetime、R10 service身份、R11实际commit、R12持久及provider／client碰撞仍门槛。O不启新运行入口／W09真实业务流、backend迁移route／权限／SSO／生产，目录仍V36／`w07-p1`／46。

O最终检查：完整offline build-test-package及当前class JAR核验通过，Python证据工具编译、限定空白／控制字符／冲突检查通过，H冻结17 payload仍核验且原baseline clean。最终无login-test／proxy JVM或验证Python残留；保源码XML red及最终green快照、用户既有改动及无关进程，未commit或操作生产／SSO。

## 21. W08-P——新协调器的真实原生事件与Limbo接线

### 已实现适配器及精确provider改动

P把O未改的main协调器实际跑在native事件上。[`NativeLoginAdapter.java`](../../../LASVCPlugin/src/w08LoginAdapter/java/com/LZAlien/lASVCPlugin/w08login/NativeLoginAdapter.java)独立于普通source set；[`LoginFlowFixture.java`](../../../LASVCPlugin/tools/w08-probe/native-hook/login-p/LoginFlowFixture.java)显式提供进程内`LoginBackend`／admission port及原件Limbo展示。测试connection ID不冒充真实LASLOG登记。[指南命令](../../../LASVCPlugin/tools/w08-probe/native-hook/login-p/README.md)。

K最早的`LoginInboundConnection`公开snapshot但delegate方法为package-private，另一class loader插件不能调用。`prepare_login_adapter.py`在新disposable clone按冻结H→J→K还原，仅新增public实验`w08PhysicalConnection()`及P marker，完整Java源码构建；无反射／替代验证器／原件JAR patch。K共享LoginEvent返回future屏障及最终native guard保留。累计19路径；492依赖内容、七locks及12原生库资源与原输入一致。native二进制未重编，K225／四Linux-only skip**不是P重跑计数**。

### 实际生命周期与关闭归属

1. PreLogin尊重前拒绝，取确切物理channel／owner，安装有界context及physical-lifetime原子claim；异步`begin`后采用service给的native模式，不按name／IP／UUID值挂重连。
2. 成功RESULT仅等独立outcome port，Login可同时等该evidence；不等自己gate的登记或browser／waiting。失败／已关闭fact只作terminal local disposition，不伪造backend成功；PreLogin前key拒绝不造attempt。
3. Login核final Player确切物理归属，再走final身份／业务登记；native登记是另一受guard commit。PostLogin立即返回，owner工作仅在native已登记后进原件Limbo，再请求展示challenge；wire客户端必须实际收JoinGame及确认消息，不能只看callback。
4. channel close future立即调core `close`，独立于串行RESULT／CLOSED交付；outcome／registration未回时先fence。迟到匹配登记以旧稳定operation结束，不挂同名新连接。
5. adapter显式fixture上限16，CLOSED消费才释放context；native drop close可占槽，不能无限扩表／造fact。未解决crash／丢失／持久end归属。end观察nonblocking／thread-safe，native effect及诊断检查都在physical owner。
6. 未guard所选target先拒，再交core intent；default initial不能跳确认。自有guarded请求携permit不递归再授权。**P只验负向target**，actual ALLOW／到达、竞争同target请求、最终redirect及claim后缩权仍R11／provider工作。

### 最终十五模式证据

最终总报告：`LASVCPlugin/build/w08-probe/native-login-p-run-c365be97-0970-474f-873e-14c11654e570/evidence.json`，**15模式／210断言全部通过**。各模式报告旁保adapter／fixture／runner／builder源码快照及打包核心bytes。最终矩阵在异步dispatch前先设置target拒绝（continuation失败／拒执行不能保原ALLOW）及显式跨事件Player发布后重跑；前15模式green `bd97662d-1366-436e-95f7-f02daddd4d95`另保，不叠加计数。原Limbo可自行有早期protocol／profile工作，登记后保证只针对core的waiting port。

| 模式 | 检查 | 已验证边界 |
| --- | --- | --- |
| `normal` |16|独立outcome→业务登记→native guard登记→真实Limbo／challenge，wire JoinGame／消息且waiting仍active |
| `confirm-denied` |18|fixture server-confirmation read→fresh offline prepare／admission，拒绝后保实际waiting／gameplay TCP0 |
| `outcome-gate` |18|held outcome时Login／owner pulse可运行，但无业务native登记／challenge，释放后正常展示 |
| `close-route` |14|attempt reply前物理close，迟到route不推进 |
| `close-outcome` |14|result ACK前close，迟到reply不登记复活 |
| `close-registration` |14|登记未确认时close，迟到匹配connection仅一次稳定remote end、不native登记 |
| `pending-close` |12|真实encryption request后pre-Player关闭，CLOSED／PENDING，不造identity／outcome登记 |
| `tamper` |12|final profile UUID改写不能借原fact授权，无业务native登记 |
| `pre-denied` |12|保前PreLogin拒绝，无core attempt |
| `waiting-fail` |12|native登记后配置waiting失败，结束known connection，不challenge／gameplay兜底 |
| `outcome-timeout` |12|1500ms service deadline先关闭，迟到result不登记，terminal local receipt非backend ACK |
| `twins` |15|held route时同名并行socket context不同，不证明已登记共存／挤占 |
| `direct-uuid` |15|actual required protocol764 UUID以CLIENT hint到routing，握手／现代waiting前结束 |
| `reconnect` |13|同名fresh先到waiting再回旧登记，旧cleanup不挂／不结束新context，connection／end operation不同 |
| `key-rejected` |13|实际过期合成key在PreLogin前拒，未关联native RESULT／CLOSED消费，无伪service attempt |

各模式无proxy errors／gameplay TCP，全native queue／invocation健康drained、pending0、produced／delivered／required receipt无无法解释丢失，自有进程client均退出。正常Limbo为758，direct764只验早期输入。无Via／client translator，来源显式direct，不证明翻译后的原始UUID／完整modern waiting／有效官方账号／生产SSO consent。fixture1500ms service／既有K2000ms callback／30s waiting／短challenge／capacity16不是接受的生产默认。

| 最终输入／制品 | SHA-256 |
| --- | --- |
| P proxy |`23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`|
| Adapter源码 |`6f07dc2906fe3ee3240532d8eed1bc58cf834eaf0092a9bf5c5c57092765ad83`|
| Service／waiting fixture源码 |`e63df39b9e5d828f4a9cb96ddce8a3d045e68b8c1b7f7ff9ea549d965a3073b1`|
| 独立fixture／core JAR |`a94d42c142a2e17519dff714e94de6d2bd60ba87fe4ad3e5c7dea4af8c1551a2`|
| Runner |`ae0b39b352694864a36ccdaf28b6e7632d9ac33604a17f15e19fc386d8c0a247`|
| 原件LimboAPI |`1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18`|

P源码root `native-review-rebuild-1792997103722715800`，candidate `native-login-p/candidate-1792997103568892500`；完整source dependency check为492／492、无extra／missing。delta SHA `cd9d8683a04b1098d359858b2c3736a821455a256441d6efef047a045248e1e9`；build-log SHA `0a8fafc52bb02b3c316eebb7cd955119084c8ce3fe86bccd0e03aea76f88d4c8`。runner精确pin P，H／J／K profile独立保留。

### 保留诊断失败及下一交付

早期normal `native-login-p-run-600840e7-538f-4d06-bd3a-a6e7c0624a8c`发现adapter完成诊断运行service线程，现completion检查／日志显式dispatch physical owner。`805419ca-169f-4187-8779-e1825b6688de/outcome-gate`错误要求sibling consumer完成日志先于registration；core接受evidence即可合法schedule登记，fixture现记录实际port-return边界后再complete stage，held ACK时无登记断言保留。`ff8080d4-7862-41a1-8388-6bfbe578869c/outcome-gate`因client未读完Limbo output就close产生reset；改half-close／drain，不过滤proxy错误。初startup误填5000ms超既有K2000ms上限，已降回既有bound，未放宽。较小13模式green `cd1ee82f-75a1-47d6-a2b8-e13d7c0d525d`与最终15模式分开。

普通offline build／probe／ref tasks成功且**UP-TO-DATE**，保O67普通及以前6原件结果，不是P新测／重跑。新增`build/login-core-evidence/native-p-isolation-1792999759210036300/evidence.json`验证两普通JAR含49当前相同core class，SHA仍`18d6a7ef...`／`62fbcc5a...`且无新adapter／provider／fixture泄漏；独立runtime JAR不含普通plugin入口。未需改main协调器／普通dependency版本。

下一为真实已认证backend wire／持久／browser／首pass-current-session及durable unknown registration-end归属，另需Paper／完整waiting限制及expiry driver、正向target commit-fallback-revocation-plugin碰撞验收。内部port仍候选映射、不是已实现endpoint；R02／R03／R06／R07／R10／R11／R12及受支持provider-platform-realaccount门槛保留。不启W09／生产入口、route-window政策／权限／backend schema或SSO操作，目录仍V36／`w07-p1`／46。

P最终验证：Python编译及限定源码／空白／冲突检查通过，精确P loader重核parent／delta／build profile与physical-access signature，H冻结17 payload仍核验、原upstream baseline clean。每场景都核自有runtime退出，保既有用户改动／无关进程，未commit或操作生产／SSO。
