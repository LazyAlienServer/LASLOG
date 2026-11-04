# Minecraft 网关技术契约——工作草案

## 状态与范围

W09-D／[ADR-0035](adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md)替代独立Join Pass。[直接准入](w09-direct-minecraft-admission-contract.md)已用V40／当前逐目标检查及不可变有序回执，确认连接就是离线会话，无票据API／表。正向物理转服／liveness／撤权commit／provider验收分开；下文旧段落保当期范围。

W09-B：[真实login attempt-connection](w09-login-attempt-connection-contract.md)已交routing-outcome-pending登记-read-end HTTP-PG及插件main adapter；physical-handle tombstone fence无reply前create及commit登记丢回复竞争。883 backend-native JUnit／plugin74／native-realbackend10模式105runtime断言通过、TCP0。native-fact ACK／pending登记不确认人工身份，identity link-browser-pass-admission及正向transfer-provider政策仍后续。

W09-A：[服务凭据契约](w09-gateway-service-credentials-contract.md)／ADR-0033已实现所选LASLOG给每gateway独立Bearer单key／立即停旧、平台专用管理及真实stateless service身份-current-scope核验。V37／`w09-a1`／47及860零skip JVM-SDK-BFF-host为本地应用证据，下文connection-binding-admission字段及native physical-commit-recovery-provider门槛不由该service前置交付。

W08-O：[§20](w08-gateway-evidence.md)实现[主源码core](minecraft-login-coordinator-contract.md)：server ID／独立结果receipt／final身份登记／native后waiting-challenge／server确认read／每目标guard。首offline admission unknown阻再签发直至权威session证据；service调用隔离，真实backend-native-waiting／凭据／物理commit契约不由core交付。

W08-P：[§21](w08-gateway-evidence.md)新增隔离actual-native adapter／原件Limbo接线，15模式／210断言、TCP0；确切physical close独立于排队fact，登记后waiting避Login／PostLogin循环。backend是进程内测试port，不是真实service／browser／凭据；完整Paper-waiting／正向target到达-finalcommit-provider验收仍有门槛。

W08-N：[§19](w08-gateway-evidence.md)独立native history验recent observation／expected-generation CAS，closed／expired／retired／collector boot丢失不重开、历史replay不续。即使recent也不证明瞬时物理live，过期也不必物理关闭；lease／generation／接管／重建政策仍实验，不提供业务live connection／admission或生产踢人规则。

W08-M：[§18](w08-gateway-evidence.md)验证强制journal frame与独立历史恢复，在所测强杀后恢复原prepared operation，只重交已capture／prepare close。恢复不具native stage／connection权，consumer journal也不能找回K从未交付的事实。受保护latestness／生产outbox／service-live-association及R02／R03仍未定，fixture repair／resubmit不是已启业务API。

W08-L：[§17](w08-gateway-evidence.md)及[投递建议](minecraft-native-fact-delivery-proposal.md)只验loopback collector，不是真实LASLOG登记。精确历史operation receipt与K local完成／当前live／业务connection权分开；commit丢响应local仍未确认，GET对账／late ACK不复活login，collector有RESULT无CLOSED不等于活动连接。真实service身份scope、client持久恢复及attempt／connection映射仍属归属门槛，不升格fixture namespace／schema／policy。

W08-K：[§16](w08-gateway-evidence.md)实测显式local receipt及共用LoginEvent完成屏障；配置的已加载plugin owner按精确handle／sequence／kind声明处理，native commit仍核receipt／身份／live／health。补齐已测local seam，不授LASLOG连接／远端commit／绑定／route-window／游戏权。真实service认证、幂等结果登记及恢复仍属下一归属契约；数值／owner／fault政策是实验，不是生产默认。

W08-J：[§15](w08-gateway-evidence.md)在独立审定完整源码制品中实验修复native track拒绝仍PreLogin；已测容量／unhealthy latch下online／offline均以PENDING／OBSERVER_UNAVAILABLE关闭，不发布普通prelogin attempt。接受track／登记仍不是LASLOG连接、consumer／业务ACK、fallback或目标准入。I吞observer异常缺口仍在，不启wire／endpoint／权限契约。

W08-I：[§14](w08-gateway-evidence.md)表明listener异常被吞后native`delivered`仍计aggregate future正常完成，不是必需consumer成功ACK。拒绝native track仍可发PreLogin，事件／accessor存在不是native准入。timeout后仍可能有迟到副作用，但已测latch保持关闭。显式必需consumer失败及发事件前native拒绝仍是未实现门槛，不新增wire字段／endpoint或route／window权。

W08-H：[§13](w08-gateway-evidence.md)冻结精确输入实验审查包，独立还原G proxy／observer字节；39运行组／13拒绝检查证明payload／source／dependency／runtime改变不静默替换提供者。manifest有外部hash anchor，非签名；bootstrap供应链／native平台／真实service兼容仍缺。接受包不交付endpoint／凭据／LASLOG连接／持久证据确认，不授route／window或目标准入。

W08-G：[§12](w08-gateway-evidence.md)本轮完整固定上游Java树构建，保F local生命周期／登记guard。实验实现并验native200结构／名字校验、PreLogin前invalid secure-profile事实；官方名字忽略大小写匹配，返回精确大小写与offline UUID语义分开。非业务endpoint／schema或native SPI接受；共享库编译／有效账号兼容／响应上界／恢复／R02／R03／提供者及真实service仍开。

W08-F：[§11](w08-gateway-evidence.md)实验补E受控本地关服交付缺口，在全部Login监听后native登记核原UUID／精确名字／mode。timeout／overflow是明确local loss／处理未确认，不是远端拒绝或确定未交付，不自动replay。local future完成或native登记成功不签发LASLOG连接、不复活过期attempt、不授权fallback或游戏目标。提供者／API／schema／policy仍建议，完整源码／恢复／兼容仍开。

W08-E：[§10](w08-gateway-evidence.md)以独立snapshot16 class overlay实验实现部分native handle／证据建议，裸31组及Limbo两顺序各11／27通过；关服drain／loss、生产资源上界、受支持ABI、最终身份完整性guard仍缺。handle是进程内观察身份，不是LASLOG签发attempt／connection凭据，也不授权复活过期attempt。本草案API、route／window谓词及提供者验收不变。

W08-D（2026-10-23）：[§9](w08-gateway-evidence.md)新增八项差分，裸16／22各29检查。不同服务／crypto原因及hold200／204前关闭仍public unknown，native重复HTTP不等于重复attempt。[接管§5.1](minecraft-authentication-takeover.md)建议受支持native handle、不可变认证证据及独立关闭事实；未实现／接受这些API或选提供者。unknown关闭／仅204资格及重开仍属R02／R03，不写网关schema／route／window或启service。

W08-C（2026-10-23）：[§8证据](w08-gateway-evidence.md)在固定裸16／22及实际LimboAPI013034d下，以public profile**对象identity**再接确切Player identity缩小原attempt→Player接缝；同名同UUID并发仍不同，首次关联前未知clone／到期别名不猜。没有提供受支持不可变连接handle或Player前精确认证失败，仍须提供者／顺序契约。未按名字IP／UUID值兜底、未塞profile marker、未写route／window；不将本草案提升为已实现API／schema。

最新W08-B2：[§7证据](w08-gateway-evidence.md)实际登录插件＋官方Paper26.2-92，三直连案例要求真实JoinGame位置及显式可选UUID；三连续1.18.2经snapshot16／modern forwarding触发原DeluxeHub ConnectOther，拒目标仍留等待、禁止目标TCP零，各十一检查通过。gate为隔离本地夹具非真实service／准入接入；早期冷启动keepalive不匹配未解，完整W08及W09门槛仍开。

最新W08-B1（2026-10-22）：[证据§5](w08-gateway-evidence.md)已验实际LimboAPI `git-013034d`及Rememberme1.1 hash／descriptor，记录代理 **4.1.0-SNAPSHOT build16**、Paper **26.2-92**；原Rememberme六测试＋普通21通过，同17裸代理案例在16／22各过，三1.18.2 Limbo场景／十检查通过。小范围虚拟进入提示释放后Login被拒、无后端尝试，完整等待／提供者／关联／真客户端仍开。下文build22及未知制品为当时快照，不是当前部署识别。

证据更新（2026-10-21）：[W08-A](w08-gateway-evidence.md)已交固定build22 loopback实机观测（21插件JUnit零跳过、17合成场景），覆盖字段存在、诚实早期close歧义、迟到profile及public Inbound→Player identity接缝。不关闭重试／分支写／提供者选择，也不验收部署插件／Paper／Limbo；下文政策和schema建议保持原状态，不启用W09。

这是实现工作草案，不代表 API、迁移或运行验收完成。规则来自[身份设计](identity-and-minecraft-access.md)、[ADR-0020](adr/0020-use-one-authentication-route-per-name.md) 及其范围修订 [ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md)。当前方向为 UUID 优先，兼容状态写入隔离仍是建议。表名、接口、数据库、公共响应、服务鉴权及投递拓扑均未冻结。英文源文档为 [Minecraft Gateway Contract](../minecraft-gateway-contract.md)。

SSO 认证人；LAS LOG 管理绑定、路由和准入；Velocity 执行官方握手并控制连接。配置 Paper 登录服时由其提供受限等待，未配置时使用 LimboAPI 虚拟环境；两种适配器都不授予游戏权限、不补做官方认证。[API 字段草案](minecraft-gateway-api.md) 单独细化请求/响应，不能改变本契约约束。

[认证接管建议](minecraft-authentication-takeover.md) 将本契约映射到 Velocity 事件及现有插件组合。早期正版失败可能在 Player 创建前发生，不能只依赖 `DisconnectEvent`，5 分钟窗口的实际触发仍需验证。

## 1. 公共约定（建议）

### 部署版本与源码核对——2026-09-29

- 用户报告当前代理为 **Velocity 4.1.0**，作为适配目标；尚未确认具体构建、JAR 校验值、插件兼容性或实际运行行为。
- 官方 [4.1.0 构建列表](https://fill.papermc.io/v3/projects/velocity/versions/4.1.0/builds) 列出稳定参考构建 22、`velocity-4.1.0-22.jar`，源码修订为 `a078053e26eff94b106afcaf594f9fde2897c592`。这是上游参考，不代表已取得用户部署文件。
- [4.1.0 PreLoginEvent API](https://jd.papermc.io/velocity/4.1.0/com/velocitypowered/api/event/connection/PreLoginEvent.html) 在认证前提供可空的 `getUniqueId()`，结果支持 `forceOnlineMode()` / `forceOfflineMode()`。参考修订的[登录处理](https://github.com/PaperMC/Velocity/blob/a078053e26eff94b106afcaf594f9fde2897c592/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java) 在选择握手前将登录包 UUID 传入事件，因此该版本存在公开 API 分流入口，不必为了取得该值反射读取登录包。
- 参考修订的[登录包解析](https://github.com/PaperMC/Velocity/blob/a078053e26eff94b106afcaf594f9fde2897c592/proxy/src/main/java/com/velocitypowered/proxy/protocol/packet/ServerLoginPacket.java) 对原版 1.18.2 仍无 UUID，1.19.1 起有可选分支，1.20.2 起必填。API 注释的早期版本边界与解析代码不一致，应以实际字段及相关协议验收判断，不能只依据注释。代理为 4.1.0 不会让旧客户端原始包自动带上 UUID。
- 已确认运行清单（用户提供的 `velocity plugins` 控制台截图，2026-09-29）：`velocity`、`limboapi`、`limboauth`、`luckperms`、`minimotd-velocity`、`plan`、`rememberme`、`velochatx`。当前代理进程没有加载 ViaVersion/ViaBackwards；之前目录截图只能证明存在配置目录。后端是否装 Via 仍未知。此清单确认加载 ID，不确认精确版本或功能行为；列表同样没有 LASVCPlugin。
- 用户补充目录截图（2026-10-22）：LimboAPI `1.1.27-SNAPSHOT`、LimboAuth `1.1.14`、LuckPerms `5.5.65`、MiniMOTD `2.2.4`、Plan `5.6-build-2965`、Rememberme `1.1`、VeloChatX `2.0.8`。[W08§4–5](w08-gateway-evidence.md)记录文件名及后来真实LimboAPI／Rememberme摘要。实际LimboAPI descriptor为`git-013034d`（Java21／Velocity3.5参考），非当前上游同名快照；新截图识别代理`velocity-4.1.0-SNAPSHOT-16.jar`、Paper26.2-92，已核官方参考，未取得用户代理／Paper JAR。Rememberme原二进制保存上次服且可覆盖初始等待目标，未来协调器须视为candidate非权限。
- 用户确认拓扑（2026-10-22）：Paper26.2-92为登录／等待服，业务多版本；图中ViaFabric0.4.14+77-main／ViaBackwards5.0.3位于业务服。Paper登录服另图为DeluxeHub3.8.2、ViaVersion5.11.1-SNAPSHOT、ViaBackwards5.11.1-SNAPSHOT；部分玩家可选自装客户端Via，版本／设置未指定。[W08§6](w08-gateway-evidence.md)分记链路，实际JAR摘要／活动转换路径／forwarding尚未验；不推定所有业务服同组件或代理新增安装。
- 已查旧业务服Via元数据未列26.2，不用于判断新版登录snapshot能力。客户端转换可早于Velocity初始观测，应分记收到的协议／UUID、客户端原生版本及转换证据；玩家自报非可信来源。不要求客户端mod，来源不明合成字段按ADR-0021保留兼容待决。
- 以下仅是条件性源码参考，不是部署行为：当前上游 ViaVersion 的 [VelocityVersionProvider](https://github.com/ViaVersion/ViaVersion/blob/master/velocity/src/main/java/com/viaversion/viaversion/velocity/providers/VelocityVersionProvider.java) 分开选择前端和后端协议，代理原生支持的客户端协议在前端保留，后端按目标服选择。因此代理装 Via 不意味着所有初始登录都先变成后端 1.18.2 协议。
- 上游 [VelocityChannelInitializer](https://github.com/ViaVersion/ViaVersion/blob/master/velocity/src/main/java/com/viaversion/viaversion/velocity/handlers/VelocityChannelInitializer.java) 在 Velocity 解码器前插入处理器。对代理不原生支持的客户端可能发生前端转换，不能仅凭事件 UUID 非空断言客户端原始包有字段。需记录原始客户端协议、有效前端协议、目标后端协议及转换前 UUID 是否存在。原版 1.18.2 即使在后续转换中补出 UUID，也仍属 LEGACY_NAME；无法确认字段来源的转换连接应作为待解决兼容情形，不能默认为 UUID_HINT 或原始缺失。
- 早期代理观测无ViaVersion／ViaBackwards，新提供业务／登录服位置为用户报告，客户端可选自装Via。代理前转换须重查UUID来源，锁登录snapshot二进制，DeluxeHub若配置目标请求也须最终准入。保留制品兼容／forwarding／完整登录转服仍待验，Rememberme上次服已由W08-B1识别；多客户端不等于单一后端协议。2026-09-29构建升级及条件性Via源码不证明实际转换链。

- 接口使用经过鉴权的 HTTPS。浏览器写操作要求 LAS LOG 会话、CSRF 防护、当前权限及适用的二次认证；网关使用独立服务主体，不能使用浏览器或共享管理员凭据。
- 标识不透明且不可复用，时间使用服务端 UTC。客户端时间不能延长到期边界。
- 写操作的幂等键限定调用方和动作。同键不同输入返回 `IDEMPOTENCY_CONFLICT`；同输入重试也要检查调用方当前权限。幂等记录时长和含秘密响应的重放需公共契约定义，不在普通日志/审计或响应历史中保存挑战、通行证原文。
- 建议错误字段为 `code`、受众安全的 `message`、`requestId`。401 未认证、403 无权限、409 状态/版本冲突、410 临时资源过期、429 限流、503 无法确认权威状态。最终服从未来的平台公共 API 契约。
- 连接所属网关及允许访问的服务器从存储关系推导；客户端提供的服务器、UUID、模式不是权威。认证路由不等于游戏访问许可。

## 2. 逻辑数据记录（建议）

| 记录 | 主要字段 | 约束 |
| --- | --- | --- |
| `minecraft_name_routes` | `name_key`、`mode`、`version`、建立/变更时间、审计引用 | 小写名字对应一条仅用于无 UUID 连接的兼容路由，不限制 UUID 分支、不代表归属 |
| `minecraft_route_generations` | `name_key`、`generation` | 即使尚无正式路由，也能串行化首次绑定与管理变更；可用等价锁/唯一约束方案 |
| `minecraft_retry_windows` | 名字键、窗口 ID、触发尝试 ID、开启/到期时间、状态 | LEGACY_NAME 大小写共享，固定 5 分钟；UUID_HINT 不开启或使用 |
| `minecraft_login_attempts` | 尝试/网关 ID、精确名字、协议版本、声明 UUID、`uuid_source`、`routing_method`、选定模式、资料证据引用、可空路由代次、结果 | 服务端确定分支与证据；网关观测字段来源，不能由浏览器选择 |
| `minecraft_gateway_connections` | 网关/连接/尝试 ID、精确名字、小写键、声明 UUID、`routing_method`、模式、有效 UUID、可空路由代次、状态、连接/断开时间 | 声明 UUID 用于分流不证明身份；独立复算离线 UUID；路由代次仅用于 LEGACY_NAME |
| `minecraft_identity_links` | 绑定 ID、模式、UUID、主体、建立/结束时间 | 同一 `(mode, uuid)` 最多一个活动所有者；重新绑定产生新绑定身份/版本 |
| `minecraft_binding_challenges` | 挑战 ID、秘密摘要、连接/网关、`routing_method`、模式、有效 UUID、可空路由代次、到期、状态 | 活动连接专属，5 分钟单次，继承不可改写的连接分支；LEGACY_NAME 必须有兼容代次 |
| OFFLINE确认连接 | 既有connection／link／principal／state | ADR-0035下该记录就是跨后端认证会话，无独立offline-session或Join Pass凭证表 |
| `gateway_admission_operation_keys`／`gateway_admission_decisions` | gateway／transfer／connection／sequence／target／decision ID及不可变结果／revision／期限 | V40防重用key在所属详情／root清理后保留，每次目标请求核当前权威 |

必须分别保存精确名字和小写路由键。路由不能因缓存过期消失；最后一次解绑或账号永久删除后是否保留路由，仍属产品待决项。不能借路由所有者字段暗中保留已删除个人资料。

身份唯一和首次路由创建必须由数据库约束保证，不能只先查后写。具体 SQL 和数据库引擎待选。审计按领域保留规则执行，不永久保留所有连接操作数据。

## 3. 路由与缓存

### UUID 优先判断

1. 存在实际客户端声明 UUID 时使用 `UUID_HINT`。从有效缓存或官方查询取得资料：相同则官方认证，不同或明确不存在则离线。查询失败且无可用资料返回 `PROFILE_LOOKUP_UNAVAILABLE`，不退回 LEGACY_NAME。必填字段格式错误直接拒绝，不能当作省略。
2. 仅未提供 UUID 时使用 `LEGACY_NAME`：当前兼容路由 → 无路由时有效的 5 分钟窗口 → 官方资料判断（存在尝试正版、不存在离线、异常暂不可用）。
3. `UUID_HINT` 在分流及后续绑定/准入时均不受相反名字路由和窗口限制；`LEGACY_NAME` 继续检查路由代次，正式路径优先于窗口。官方资料缓存不同于模式缓存。
4. 正版仍必须经官方认证得到预期 UUID；离线始终使用精确名字派生 UUID 并要求当前绑定者网页确认。UUID_HINT 正版失败结束尝试，不进入或开启兼容窗口；资料匹配不是认证结果。

### 分支写入隔离（建议）

- UUID_HINT 即使绑定成功，也不创建/覆盖名字路由、不改变重试窗口；相反兼容模式不能拒绝它的绑定或准入。
- LEGACY_NAME 首次成功网页绑定，或已绑定身份由当前绑定者确认，原子建立缺失路由。旧绑定不能默默推导路径，握手选择和官方认证本身不建立经网页确认的归属或路径。
- 因此新版成功登录不会反复改变后来 1.18.2 的路径；降低客户端协议后是新尝试，不能改写之前会话的分支。

### 建议区分三类缓存

- 官方资料缓存只保存查询事实，不保存连接者已认证状态。建议初始值：存在缓存 10 分钟、不存在缓存 1 分钟，尚未确认为需求；错误不作负缓存，相同键并发查询合并，容量设上限。
- 路由缓存仅投影兼容状态及代次。可靠失效/租约建立前，每条 LEGACY_NAME 连接在线查询，在绑定/准入时重查；不能对 UUID_HINT 执行此模式限制。两分支都继续检查当前业务授权及绑定。
- 临时窗口使用服务端固定 5 分钟期限，读取时判断过期，不能等待定时清理。窗口期限和绑定挑战的 5 分钟是两个独立期限。
- 建议活动窗口内重复失败不续期，避免不断延长；到期后允许再次开启的次数/频率待定。

### 失败信号仍需技术验证

1.18.2 初始包无 UUID。只关联 LEGACY_NAME 正版尝试及结果来判断窗口，UUID_HINT 结果不能触发。LimboAuth 关闭监听不能区分无效凭据、主动退出或网络故障。需固定实际版本验证失败条件，也需验证转换器 UUID 来源、可选省略、必填错误及启动器行为；官方查询失败不等于查无账号。静态源码分析不等于运行验收。

## 4. 首次绑定事务（建议）

前置：活动连接、有效挑战、已准入且当前可用的 LAS LOG 主体、对应模式的身份依据、浏览器明确确认。离线页面明确显示 OFFLINE 和精确名字，不能因窗口自动绑定。绑定不要求已有目标服白名单，入服单独检查。

建议事务顺序：

1. 一致顺序锁定挑战和目标身份，仅 LEGACY_NAME 还需要兼容名字代次。
2. 重查期限、连接归属/活动状态、存储的分支与证据、绑定归属和足够新鲜的 SSO/LAS LOG 状态；仅 LEGACY_NAME 检查路由/代次。
3. 相反兼容模式仅使 LEGACY_NAME 返回 `ROUTE_CHANGED`，不拒绝 UUID_HINT。两分支中 UUID 已属于别人均返回不暴露所有者的 `IDENTITY_UNAVAILABLE`。不同大小写 UUID 可分别绑定。
4. 缺失身份建立绑定，既有身份要求当前绑定者确认。仅 LEGACY_NAME 原子建立缺失路由并提升代次，不能覆盖竞争胜者。UUID_HINT 不写兼容状态，也不因并发确定了不同兼容模式而失败。
5. 同事务消耗挑战、写审计和投递工作。只有 LEGACY_NAME 建立路径时才失效共享窗口，UUID_HINT 绑定或登录不改变它。
6. 返回绑定结果，另行判定目标准入。无白名单不回滚有效绑定；网关按确认连接及实际目标直接请求准入，不签Join Pass。

同主体重试已完成确认只返回原结果，不重复授权，也不能恢复已断开的连接或后来已结束的绑定。冲突确认拒绝或要求基于最新状态重新明确确认，不默默转换身份。

网关连接与数据库不具备天然的分布式原子性。心跳、断线投递和状态新鲜度上界需在实现中规定；转服必须使用仍属于该网关的同一活动连接，迟到网页成功不能附着到重连。断线后网关立即拒绝本地使用旧凭证，LAS LOG 观察断线后失效未使用挑战/通行证。

## 5. 接口清单（建议，未冻结）

| 方法与路径 | 调用者 | 用途 |
| --- | --- | --- |
| `POST /api/v1/gateway/login-attempts` | 网关 | 登记名字、观测协议/UUID 及其来源，取得服务端确定的分支、模式和资料证据或兼容代次 |
| `POST /api/v1/gateway/login-attempts/{id}/outcome` | 所属网关 | 报告官方认证成功/失败、中断或依赖异常；按待定结果规则开启窗口 |
| `POST /api/v1/gateway/connections` | 网关 | 登记握手后活动身份，校验模式及有效 UUID |
| `POST /api/v1/gateway/connections/{id}/challenges` | 所属网关 | 创建可在两种等待环境展示的绑定/当前绑定者确认链接 |
| `POST /api/v1/minecraft/challenges/inspect` | 浏览器 | 查看确认页所需挑战信息，不消耗、不暴露绑定者账号，最小化未认证展示 |
| `POST /api/v1/minecraft/challenges/confirm` | 可用浏览器主体 | 按挑战存储的分支完成首次绑定或当前绑定者的连接/兼容路由确认 |
| `GET /api/v1/gateway/connections/{id}` | 所属网关 | 对账最小连接和网页确认状态，不代表游戏准入 |
| `POST /api/v1/gateway/connections/{id}/admissions` | 所属网关 | 从已存确认连接取得当前逐目标准入，绑定transfer ID／sequence，无pass或自报身份 |
| `POST /api/v1/gateway/connections/{id}/events` | 所属网关 | 按事件 ID 去重、序号有序报告转服/心跳/断线 |
| `POST /api/v1/admin/minecraft/name-routes/{nameKey}/changes` | 平台管理员 | 携带预期版本、理由和幂等键切换路径 |

网关不能代替浏览器指定被认证的人。挑战链接不是入站邀请。URL 中临时秘密的传递必须规定日志脱敏、无外部资源确认页及合适的 Referrer Policy；最终令牌传输和同源浏览器处理需会话公共契约明确。

建议稳定错误码：`ROUTE_CHANGED`、`IDENTITY_UNAVAILABLE`、`CHALLENGE_EXPIRED`、`CHALLENGE_USED`、`CONNECTION_ENDED`、`SSO_STATE_UNAVAILABLE`、`PROFILE_LOOKUP_UNAVAILABLE`、`ACCESS_DENIED`、`VERSION_CONFLICT`、`IDEMPOTENCY_CONFLICT`。拒绝原因按受众展示，管理证据仅入审计。用户申请切换的提交/处理接口待申请流程确定。

## 6. 管理员切换与投递（建议）

已确认权限：仅平台管理员管理既有兼容路由，记录理由、说明影响并审计；不转移绑定、权限和存档，影响 LEGACY_NAME 所有大小写变体。UUID_HINT 不服从此模式记录，拒绝访问仍应使用实际业务限制。清理还是直接指定模式、不同绑定者冲突待定。`/changes` 接口及下方 `targetMode` 是之前的直接变更提议，不是已定案的清理规则。

直接变更提议使用 `expectedVersion`、`targetMode`、`reason`；清理替代方案没有 `targetMode`，但无模式时仍保留新代次。状态、代次、审计和 outbox 同事务，消费端幂等应用。宣告成功前，受影响 LEGACY_NAME 确认/准入须拒绝旧代次，不能单凭兼容版本误失效 UUID_HINT。

**待产品确认：**断开受影响 LEGACY_NAME 连接还是保留已建立会话、只应用到新连接。先前断开重连、失效大小写变体旧挑战/通行证的提议仍未接受，范围限于兼容受影响连接；单纯兼容路由变更不应终止 UUID_HINT 会话。两种管理操作均不撤销白名单或绑定。

## 7. 可配置等待环境与转服

1. Velocity 在进入等待后端前确定分支和身份。未绑定正版、新离线连接进入配置的 Paper 登录服或 Limbo 环境；建议 LEGACY_NAME 无兼容路由时，已绑定正版也先由当前绑定者网页确认建立路由。UUID_HINT 已验证、已绑定且有资格的正版可直接入服，不被相反兼容路径阻挡。
2. LASVCPlugin 在选定等待后端展示连接专属网页链接；网页确认结果不依赖展示后端是 Paper 还是 Limbo。
3. 网页确认更新 LAS LOG。建议可靠事件通知网关重新检查，事件本身不是可复用放行凭据；轮询/对账补偿丢失事件，具体传输未定。
4. 网关直接请求实际目标准入，重核当前connection／link／owner／账号限制、服务器生命周期、资格、封禁及访客支持，不准备／消费pass。
5. 只转移同一活动连接到该目标；命令、传送门、其他插件及 fallback 均经过相同检查。离线访问会话可跨后端，但一次服务器允许决定不能跨目标复用。
6. 转服失败不授其他目标权限，新转移请求新准入，丢回复不证明到达；原网络重放只返回仍有效且权威当前的原结果，不延长期限。

配置的等待后端是唯一非正式服例外。初始选择、命令转服、传送门、插件请求转服、被踢 fallback 和自动重试的其他目标都必须向 LAS LOG 发起新的目标专属准入。最终 `ServerResult.getServer()` 必须由网关协调者控制；未集成的后续重定向处理器会破坏契约。超时或授权未知时只拒绝本次新转服，已建立游戏连接按独立断开规则处理。

正式服只接受授权代理的可信转发，Paper 和浏览器不能执行绕过检查的转服。上线前还要明确访问决定期限、网关重连/对账、命令确认和服务密钥轮换。

## 8. 验收场景与剩余事项

- 原版 1.18.2 无 UUID 使用 LEGACY_NAME，实际客户端 UUID 字段使用 UUID_HINT，转换器合成字段单独验收；无强制 Mod。
- `Steve`/`steve` 共享路由和窗口，离线 UUID/绑定保持独立。
- 官方存在/不存在/异常分别处理，认证失败不授予正版身份。
- 窗口读取时精确执行 5 分钟期限；另一同名人进入窗口仍须明确确认 OFFLINE。
- 首次绑定竞争不能产生两个所有者或冲突兼容记录；UUID_HINT 可独立绑定不同已验证模式。无白名单可绑定但不能入服。
- 正式兼容路径只在 LEGACY_NAME 压过窗口；正确正版 UUID 不受 OFFLINE 路由/窗口限制，不匹配 UUID 可在 PREMIUM 兼容路由下选择离线。验收需覆盖后续绑定/准入，不只看握手。
- 伪造匹配 UUID 仍须通过官方认证，任意离线 UUID 被复算；UUID_HINT 不改兼容状态、不因相反兼容模式被拒绝，正版失败也不创建窗口。管理员版本冲突不能覆盖新决定。
- 断线/重连、重复事件、过期挑战/通行证、解绑再绑定、SSO 拒绝均不复活旧连接权限。
- 网页确认、转服命令、传送门和 fallback 都不能绕过准入；依赖不可用本身不踢出现有游戏会话。
- 待决：状态写入隔离及既有绑定者确认；转换器 UUID 来源；窗口触发/再开；兼容路由生命周期；清理与直接切换及主体冲突；LEGACY_NAME 活动会话；数据库、服务鉴权、投递/活动状态上界、公共响应、通行证/决定 TTL、限流和实际版本测试。
