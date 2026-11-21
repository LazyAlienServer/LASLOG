# 身份与 Minecraft 访问

2026-11-19／V64：[PREMIUM精确owner解绑](t17-premium-identity-release-contract.md)保发起login900秒密码和一个确认，仅release已检查link代次，不加OFFLINE save交接项。只为exact已附owners排END，不断同UUID unbound pending。旧release前attempt不能迟到register/旧challenge附新owner，须新认证attempt/fresh challenge。release不动legacy route/roles/entitlements/bans/saves/SSO，OFFLINE合同独立保留。

[W09-H](w09-native-closure-recovery-contract.md)／ADR-0037明确失联可用性：保已准入既有gameplay，拒需当前权威的新入服／转服，通信／执行恢复前收紧保pending。重启／缺owner／business-END reason不是物理证据，仅已持久捕获exact close可重投；恢复不确认replacement、不复用旧browser consent。V43／47，不改token权限。

[W09-F](w09-gateway-execution-command-contract.md)／ADR-0036现以持久command、单调准入版本、owner fence及物理回执执行确切connection／native／target收紧。link／SSO／suspend连接结束排全局END，目标收紧保独立support／无关健康目标。不加identity-token权、Join Pass或新principal。旧ALLOW／active终止／丢ACK实测通过，未送达仍pending，生产freshness／重启／provider分开。

[W09-E](w09-positive-paper-transfer-contract.md)验隔离确认OFFLINE→真实ALLOW→native／Limbo→Paper／client及精确UUID，不等真实正版／SSO或完整生产provider。ALLOW后来源减少而未送达执行fence时，原及时回复仍可到达；R11明确保留，不用后端重放拒绝掩盖。

[W09-D](w09-direct-minecraft-admission-contract.md)／ADR-0035替代C时的pass／session-readiness分步：确认OFFLINE连接就是后端会话，直接申请当前目标准入，无独立票。V40／普通658／选定BFF93／插件80及真实browser-native6／68／直接DENY通过，正向物理到达／commit和生产生命周期执行仍分开。

实现更新（2026-10-28）：[W09-C §4](w09-minecraft-browser-confirmation-contract.md)已用6场景／64条具名检查验隔离真实 native／Limbo → 生成浏览器页面 → 真实 BFF／PG 确认闭环。当前 SSO／绑定／路由保护保留，OFFLINE 每条新连接仍须当前 owner 确认。插件78、前端157unit／5项 browser通过；此前后端636／BFF93为当期证据。下一 offline session／pass、逐目标服准入／正向转服及完整真实账号／provider验收。

B2026-10-12 login/forcedpwd900秒/refresh-negative/end-sid-restart243/211PG前端27+17，无profile-role-game/epoch。ActualSSO/client/TLS/资格command待完，[契约](w04-password-evidence-contract.md)，W02历史。

## 责任边界

W05-A enabledcallback/protectedbrowser绑定service-accessEpoch/basicentry-invite精确query-login-domain，271/237PG/front30+22。真denial结束当前browser，queryfault503非假denial/无game终止。issuer整体恢复/周期传播/actualSSO另验，[契约](w05-entry-invitation-contract.md)。

- SSO 负责注册、凭据、密码认证、会话和全局账号生命周期。LASLOG V1 不要求 MFA，既有二次认证采用近期 SSO 密码证据，见 [ADR-0023](adr/0023-use-password-reauthentication-without-mfa-in-v1.md)。
- LAS LOG 以 SSO 的不可变 `(issuer, sub)` 标识人，并负责 LAS LOG 资料、平台关系、业务角色、Minecraft 身份链接、白名单资格、封禁和访问判定。
- SSO token 只证明身份；其中的角色、权限、Minecraft UUID、QQ、项目、白名单或封禁字段都不能直接作为 LAS LOG 业务授权。
- LAS LOG 不读写 SSO 数据库，只通过受支持的 OIDC 和受控服务 API 集成。

## LAS LOG 会话边界

- LAS LOG 后端作为机密依赖方，在 SSO 认证成功后建立自己的站点安全会话。
- 初期单实例业务进程重启按 ADR-0024 结束旧浏览器登录及二次认证证据，重新顶层 SSO 后建立新本地会话。SSO 自身持久会话与 Minecraft 故障策略分别治理，重新登录不改变业务权限。
- 浏览器不把可复用的 SSO 或 LAS LOG bearer token 存入 localStorage。
- 自助服务只能查看和结束自己的 LAS LOG 会话及 Minecraft 连接，不能管理 SSO 会话。
- OIDC back-channel logout 可结束相关依赖方会话，但不能代替账号状态同步。
- 既有二次认证操作可在当前会话内复用 15 分钟内已验证的 SSO 密码认证。同一主体的不同浏览器或独立登录会话不共享窗口，Token 刷新不重新起算。证据传递与失效仍按 ADR-0023 由 D1 完成。

实现边界（2026-10-09）：[W02-A/B](w02-security-state-contract.md)提供内部启动代次会话元数据、加密保管、原子撤销意图、已提交刷新意图/CAS及结果回执；当前后端88项零跳过。不认证浏览器、不授自助操作、不生成近期密码证据、不执行游戏断开；SDK/HttpSession生命周期、replay/worker与真实OIDC仍待完成。用户于2026-10-11接受受期限约束的丢失结果远端遗留并后置历史RT补偿，本地登录拒绝仍适用。

## 游戏身份隔离与旧系统切换

- Minecraft 游戏身份按模式与 UUID 区分：`(PREMIUM, 已验证正版 UUID)` 或 `(OFFLINE, 标准名字派生离线 UUID)`。正版 `Steve` 和离线 `Steve` 是两个独立身份，同名不代表归属相同。
- 每个身份分别绑定，可以属于同一个或不同的 LAS LOG 用户；绑定其中一个不会占用另一个。白名单资格与账号级限制仍属于 LAS LOG 用户，不属于显示名字或合并后的游戏身份。
- V1 不迁移旧 LimboAuth 身份到 LAS LOG：旧本地注册、凭据、记忆登录会话及旧 UUID 映射不构成新系统的绑定归属或认证依据。各身份首次进入新系统时，按对应流程重新绑定；旧本地注册不在 LAS LOG 中预占身份。
- 正版连接保留官方认证所得 UUID，离线连接保留按精确名字计算的标准离线 UUID。不为保留同名角色而将一方改写成另一方 UUID，也不把已有离线绑定默默转换成正版绑定。
- 系统切换不在两个身份之间复制、合并或重新分配游戏存档。这不是清档或删除指令：后端若保留相同实际 UUID 的数据，新系统仍可能读到它，包括首次确认绑定的新用户。清空或隔离既有存档须另行明确决定；此前已确认的解绑/换绑存档交接规则不变。
- 身份独立不承诺同名角色能够同时在线。[ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md) 规定有客户端 UUID 时优先比较分流；只有未提供时才使用 [ADR-0020](adr/0020-use-one-authentication-route-per-name.md) 的一条当前名字路由兼容流程。两条分支均不合并身份归属或存档。

## V1 优先按客户端 UUID 分流

- 在查名字路由前检查实际登录包中的客户端 UUID。该值只提供分流提示，不证明归属。原版 1.18.2 没有此字段，不能只凭后端版本判断；协议转换后的字段来源及部署 API 行为需验证。
- 有 UUID 时，通过有效官方资料缓存或官方查询取得名字资料。UUID 相同则要求官方会话认证；不同或官方明确查无资料则选择离线。比较 UUID 数值，不比较格式或 UUID 版本号。无可用结果且查询故障时返回可重试错误，不退回名字路由。
- 名字路由和 5 分钟窗口不能覆盖此分支。提供正确 UUID 的正版客户端即使遇到 OFFLINE 兼容路由也能尝试官方认证；声明不匹配时，即使兼容路由为 PREMIUM，也能选择独立离线身份。两条分支都不能绕过封禁、账号状态、绑定归属或服务器资格。
- 正版必须通过官方认证并得到预期 UUID，证据矛盾则拒绝并要求刷新。离线始终按精确名字计算标准 UUID，不使用声明值作为最终身份。未绑定身份仍要网页绑定，每次离线连接仍要由当前绑定者网页确认。
- UUID 分支的正版认证失败结束本次尝试，不创建或使用兼容分支的重试窗口。必填 UUID 格式错误不能被当作省略；只有实际缺失才进入下述兼容分支。
- 状态隔离建议：UUID 分支的绑定/准入不把相反的兼容路由当作限制，也不创建或覆盖兼容路由/窗口；尝试、连接、挑战保存服务端选择的分支。同一已绑定身份后来无 UUID 连接且兼容路由不存在时，由当前绑定者网页确认建立路由。该写入策略仍是实现建议，详见 ADR-0021 和网关契约。

## V1 按名字兼容分流（未提供客户端 UUID）

- 名字路由记录、路由缓存和 5 分钟离线重试窗口共用忽略大小写的键：使用 `Locale.ROOT`（或等价的与区域无关规则）将提交名字转为小写。`Steve` 与 `steve` 共用一条路径和一个重试窗口。管理员切换路径会影响所有大小写写法的后续连接，不能通过改大小写绕过既定正版路径。
- 归一化只用于路由。计算离线 UUID 时保留提交名字的精确大小写，各变体仍是独立绑定、独立存档的 Minecraft 身份；共享路径不授予另一变体的归属权。

- 本分支支持原版 1.18.2 及其他实际未提供 UUID 的连接，不要求客户端 Mod。其路由/窗口限制仅用于本分支，不限制 UUID 分支。
- 判断顺序为：有效路由缓存、LAS LOG 当前名字路由记录、无记录时查询官方名字资料。存在正版资料则尝试官方认证，明确不存在则走离线认证；无可用状态时的查询错误、超时和限流返回可重试的暂时不可用，不视为不存在正版资料。
- 路由记录只选择握手路径，不是身份绑定、所有权声明、白名单资格或认证证明。不导入旧 LimboAuth 密码记录建立该状态。缓存反映当前路由记录，不能覆盖权威记录。
- 正版路径必须完成官方会话认证并保留认证所得正版 UUID；离线路径使用网关按精确名字计算的标准离线 UUID，每次新连接仍由当前绑定者进行网页确认。
- 对无 UUID 客户端，V1 不保证同名正版和离线自动共存；未选中的模式需要换名或由管理员处理兼容路由。管理操作不转移绑定、权限或存档，也不能倒过来认证既有连接；有 UUID 的连接遵循上方独立分流规则。
- 既有兼容路由的管理仅限平台管理员，需理由、影响说明和审计。用户可申请但不能执行，范围管理员和网关服务主体不持有人类治理权限，绑定保持独立。清理还是直接切换、申请流程和不同绑定者冲突仍在讨论；该管理不是对 UUID 分支的全局模式限制。
- 已确定的正版路径认证失败后不自动降级。对尚无路由、首次正版尝试未完成的名字，V1 允许开启按名字记录的 5 分钟离线重试窗口。窗口不绑定已证明的客户端或个人：期间其他同名连接也可能进入离线路径。已接受这一共享分流影响，不能用 IP 或未经验证的客户端 UUID 证明重连者就是原连接者。
- 窗口只允许尝试离线。网页必须明确显示“本次为离线身份”，要求用户主动确认，不能自动绑定。既有身份归属、平台准入、网页认证和目标服准入检查仍适用；窗口不授予正版身份或数据。
- 窗口到期仍未完成绑定时，后续连接恢复正常路径判断。首次绑定成功即建立权威路径并立即失效临时窗口，权威路径优先于缓存中的重试状态。断线本身永不建立永久路由。失败检测、重复触发规则和多网关执行细节仍待实现设计；官方资料查询异常仍须与明确查无资料区分。
- 对没有 LAS LOG 路由的名字，官方明确查无资料时选择离线尝试；官方确认存在资料时选择正版尝试。首次正版尝试失败后，可以允许该名字在限定条件下重连尝试离线；这只是临时尝试，不会单独创建路由记录。
- 在本兼容分支中，首次成功网页绑定确定 `PREMIUM` 或 `OFFLINE` 路由。针对已经绑定的身份，扩展建议为由当前绑定者网页确认后建立缺失路由，无须解绑重绑。断线、超时、未完成确认均不建立路径；路径成立后仅由上述平台管理员流程管理。
- 本分支中即使官方名字存在，离线绑定先完成也不授予正版身份或数据。同名正版以后无 UUID 连接时，需要管理员处理兼容路由；有 UUID 的连接则不需要，仍按官方资料比较，完成官方认证和自身绑定/准入检查。
- 本决定采纳分流设计，不代表已决定部署或 fork LimboAuth。仍保留单一 Velocity 入口；后续确认的等待环境支持下述可配置 Paper 或虚拟 Limbo。缓存时长、记录创建/变更/移除及运行验证需由实现契约具体化。

## 正版 Minecraft 身份绑定

- Velocity 为正版连接执行 Minecraft 官方会话认证。用户名/资料查询、皮肤或客户端提交的 UUID 不能证明所有权；只有认证成功的连接才能提供已验证正版 UUID。
- LAS LOG 只接受经过鉴权且有权限的网关服务主体提交的认证结果。浏览器不能自行指定可信登录模式或已验证 UUID。
- 官方认证失败或认证服务不可用时，不能获得该正版 UUID 的既有绑定或权限。若该尝试改走同一网关入口下的离线流程，必须独立完成 LAS LOG 认证，不能继承正版身份。

1. 游戏网关使用已验证的正版 UUID，向 LAS LOG 请求短期、单用途的绑定挑战。
2. 网关把带标记链接发送给当前连接的玩家。
3. 玩家打开链接，经 SSO 登录后在 LAS LOG 确认绑定。
4. LAS LOG 校验挑战、服务器、连接上下文、过期时间和单次使用状态后，才把 UUID 绑定到当前 SSO 主体。
5. 之后登录按“服务器 + UUID”结合当前 LAS LOG 身份和服务器访问状态重新判定。
6. 换绑必须先解除旧 UUID 绑定，再以新 LAS LOG 主体完成新的挑战；用户名不是身份键。

## V1 Minecraft 登录与等待环境

- V1 对玩家只提供一个连接地址，正版和离线玩家共用。所有玩家连接先进入 Velocity（VC），Paper 登录服与正式服均为 VC 后端。不采用正版/离线分开的地址或端口，也不让玩家绕过 VC 直连 Paper。
- 等待环境可配置：配置已注册且受限的 Paper 登录服时使用该后端，未配置时使用代理内的 LimboAPI 虚拟等待环境。这替代此前必须使用 Paper 的拓扑约束；两适配器共用连接专属网页确认和正式服准入规则。已配置却无效/不可达的 Paper 不等于未配置，也不能静默放入正式服。
- 官方会话认证发生在网关握手、网页等待之前。Paper 和虚拟 Limbo 都不能倒过来证明离线连接的正版身份；虚拟世界不是注册后端服务器，须通过独立等待适配器处理。
- 已通过正版验证、已绑定且获得目标服允许决定的连接，在满足所选分支条件后可以直入正式服。按 [ADR-0034](adr/0034-isolate-minecraft-binding-route-writes-by-login-branch.md)，无 UUID 且尚无路由时先由当前绑定者网页确认建立路由。未绑定正版及新离线连接进入受限登录服，接收可点击链接。
- 网关发起 LAS LOG 挑战，并在连接保持期间发送链接；流程不依赖断开连接提示中的链接可点击。
- 浏览器确认可建立尚未被占用的正版/离线身份绑定，或验证当前离线绑定者对本次连接的授权。Velocity 转移仍在线的玩家前，必须重新取得目标服的 LAS LOG 访问决定；浏览器确认本身不等于允许入服。
- 没有目标服资格的玩家可留在登录服查看最小必要原因及适用的申请入口；既有账号限制和平台邀请要求继续生效。
- 绑定/离线认证链接不是平台邀请。尚无 LAS LOG 资料的玩家，必须另外完成邀请准入后才能确认挑战。
- 网关统一检查命令、传送门、插件转服和故障回退等所有进入正式服的路径。登录服只提供受限等待和认证功能，进入登录服不产生普通平台或服务器内容的访问权。
- 后端登录服与正式服只允许授权代理连接，并在所选服务端支持时使用经过认证的玩家信息转发。
- 玩家断线后，该连接待使用的挑战及准入权威失效；重新连接建立新连接，不能复用旧确认或决定。

## 离线 Minecraft 访问

- V1 沿用服务端/代理按原始用户名计算的标准离线 UUID：`UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(UTF_8))`，不改成按 LAS LOG 账号生成 UUID。改名或改变大小写会改变计算输入，不能默默改名或转移既有绑定。
- 首次使用未绑定的离线身份时，必须有活动网关连接的挑战，并由已完成平台准入的 LAS LOG 用户在网页明确确认。确认成功后，建立归该用户所有的持久离线身份绑定；仅连接或取得链接不会占用该身份。
- 同一离线 UUID 在 LAS LOG 管理的服务器范围内最多有一名有效绑定者。首次绑定须原子处理：并发竞争只允许一个用户成功，其他用户不能覆盖；重试已经成功的确认不会产生第二名绑定者。
- 每次新的离线网关连接都必须由当前绑定者在网页确认，即使 UUID 已绑定也不能跳过。已绑定或拥有白名单本身不能代替本次确认；其他 LAS LOG 用户即使自己也有目标服白名单，仍不能使用该身份，拒绝结果不披露绑定者的私密账号资料。
- 按 [ADR-0035](adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md)，已确认连接就是后端管理的离线会话，网关直接申请实际目标的当前准入，不再单独签发 Join Pass。首次绑定／确认不授白名单或目标访问。
- 每次目标服判定都重查原身份绑定仍有效且属于本次确认者。解绑再绑定不能让旧挑战、决定或会话复活，即使重新绑定给同一个人也是如此。
- 每个目标服务器都要重新做权威判定，不能把一个服务器的决定带到另一个服务器。
- 同一网关连接内切换后端服务器时，已认证的离线访问会话继续有效，所以换服本身不要求再次浏览器确认；断线重连则需要重新认证。
- 同一主体可持有多个离线身份绑定及多个并发离线连接；每条连接独立授权、记录和终止。这不保证同一个 Minecraft UUID 可以同时占用多个后端玩家连接。
- IP 和随机浏览器会话信号只用于异常检测，不能证明设备身份，也不能悄悄变成授权规则。

## 离线名字与大小写变体

- 对已确定采用离线模式的连接，按其实际的 `(OFFLINE, UUID)` 查询绑定。名字或大小写不同且产生不同 UUID 时，视为独立的 Minecraft 身份；LAS LOG 不为一个绑定者保留名字的全部大小写变体，也不要求沿用另一个已绑定身份的名字写法。
- 例如 `Steve` 和 `steve` 产生不同离线 UUID，可以分别绑定到同一个或不同的 LAS LOG 用户。本次 UUID 未绑定，就走首次网页登录确认与绑定流程，不必先释放另一个 UUID；本次 UUID 已绑定，则仍只能由该 UUID 的当前绑定者确认连接。
- 新的 Minecraft 身份不意味着必须新建 LAS LOG 账号，也不能绕过平台邀请准入。不会因名字相似自动迁移原绑定或游戏存档；入服仍依据本次认证的 LAS LOG 用户当前的白名单、限制和账号状态判断。
- 独立绑定不保证能够同时连接：当前 Velocity 在关闭顶号功能时，连接注册按忽略大小写的名字检查在线冲突。这类连接冲突不能解释为另一个 UUID 的绑定归属；受影响玩家可能需要等待冲突连接结束，才能进入登录服完成绑定或认证。

## 离线身份解绑与换绑

实现记录（2026-11-05／V49）：[仅OFFLINE exact-owner契约](t17-offline-identity-release-contract.md)已交本人详情、发起login近期密码／双确认释放、不可变operation结果、持久确切owner执行及明确physical状态。真PG／browser／固定P native证据包含新活动challenge／新owner代次，旧release／物理callback不影响后来claimant。authority同事务失效，断连为异步，在accepted物理证据前仍pending／UNKNOWN。此操作不读、删除或迁移任何save文件；PREMIUM解绑／legacy route管理仍为独立未实现政策项。

- 离线身份被绑定期间，其他用户不能认领；服务器资格到期或被移除也不释放绑定。常规释放由当前绑定者通过既有的二次认证自助解绑流程完成。
- 解绑立即失效未完成challenge／准入权威／活动离线访问会话，同事务排确切owner断连；accepted closure证据前physical仍pending／UNKNOWN，失联不能假报已关闭。新owner须新活动连接challenge／网页确认，不继承原entitlement／ban／role／authorization。
- 继续遵守既有 SSO 生命周期规则：停用/删除待定时保留绑定但拒绝访问；账号永久删除时移除其活动身份绑定。应用永久删除状态时，同时失效受影响的挑战、准入权威和会话，后来的绑定者不能复用旧凭证。
- 主动解绑和 SSO 账号永久删除后的自动释放采用相同规则：释放离线角色，允许其他用户重新认领，并保留既有后端 UUID 和游戏数据。新绑定者可以接手该 UUID 下保留的背包、末影箱、进度及角色数据；V1 在这两种情况下均不自动清空、隔离或迁移存档，永久删除也不额外引入角色封存或管理员释放步骤。
- 主动解绑页面必须展示目标离线角色，并明确提示“其他用户重新绑定后，可能获得该角色的原有游戏数据”。当前绑定者须明确确认这一后果，并完成既有二次认证；LAS LOG 将该确认与解绑一同审计。
- LAS LOG 既有的非阻塞账号删除影响页须说明：SSO 永久删除会释放离线身份，但不会删除其游戏存档，后来的绑定者可能接手这些存档。提示不可用不阻止 SSO 删除；自动释放也不要求已删除用户再完成主动解绑的确认流程。
- 角色交接不转移 LAS LOG 账号、平台或管理角色、白名单资格及按账号施加的封禁。新绑定者必须自行认证，并独立满足目标服务器当前的入服条件。
- 如需清档，另行通过服务器自身的管理流程处理，不作为 LAS LOG 解绑或 SSO 账号永久删除的附带动作。保留后端离线角色存档不代表保留已删除用户的 LAS LOG 账号资料或个人作品，后两者继续遵循既有删除规则。
- 本规则替代原先“离线只发临时通行证、不持久绑定”的设计，见 [ADR-0019](adr/0019-bind-offline-identities-and-authenticate-every-connection.md)。

## Minecraft 访问判定

普通连接必须同时满足：

```text
已验证且已绑定的正版身份，或由当前绑定者确认的离线会话
+ SSO 与 LAS LOG 状态允许使用
+ 目标服务器存在有效白名单资格
+ 不存在目标服务器封禁
+ 访客具有目标服务器的有效 server.access.qualify（如主体是访客）
= 允许进入
```

`server.access.qualify` 只是访客申请/保留白名单的前置资格，不等于白名单，也不直接允许进入服务器。网关只接收短期、可执行的允许/拒绝结果和必要原因，不接收多余用户资料。

## 网关服务主体

- [ADR-0038](adr/0038-discover-gateway-endpoints-and-bind-business-servers.md)／[端点契约](gateway-endpoints-contract.md)：VC上报自身name／address／port端点，平台管理员绑定已有业务服，scope由绑定派生。玩家仍逐次核身份／白名单／封禁／目标；发现不授准入，改名不自动迁移业务历史。

- [W09-B](w09-login-attempt-connection-contract.md)已实现gateway-owned attempt-native evidence-pending connection登记-read-end、实际server ID；physical-handle墓碑fence已观察close先create及丢登记reply，pending仍BIND_IDENTITY／AWAITING_CONFIRMATION，不授link／offline session或target。native集成用真实backend但synthetic direct client／profile fixture，实际browser绑定准入后续。
- [ADR-0033](adr/0033-use-laslog-managed-single-gateway-credentials.md)／[W09-A](w09-gateway-service-credentials-contract.md)已实现LASLOG给每gateway独立随机Bearer credential，仅存独立keyed验证摘要；轮换原子替换唯一凭据，撤销终态。平台管理mutation需原登录近期密码／理由确认／版本，service身份不授人工权或玩家准入。首个真实service接口仅报自己current身份scope，游戏attempt／connection／绑定准入仍后续。
- 每个网关使用独立的非人类 Service Principal，且只限于自己的受管服务器。
- 网关只能创建绑定挑战、请求访问判定、报告连接生命周期/允许的来源信号，以及执行属于自己的断开指令。
- 凭据不与人类账号、浏览器客户端或其他集成共享。
- 平台管理员创建服务器、任命服务器管理员和轮换网关凭据；服务器管理员不能委派该角色或轮换凭据。

## 会话、断开与审计

- 每次绑定挑战、首次认领、绑定冲突、解绑/换绑、离线网页确认、通行证、访问判定、连接建立和已知断开都独立记录。
- 用户只能查看和结束自己的 Minecraft 连接。
- 服务器管理员只能查看和结束本服务器连接，管理员终止必须写明理由。
- 平台管理员可跨服务器处理，但受审计和敏感证据规则约束。
- 完整IP最多保留30天；普通访问记录和最小化来源信号保留90天。依2026-11-18的V1范围决定，不提供提升为安全事件或手动延长保留，调查不续这些期限。见[ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)。
- V1 不设置固定的每账号并发连接上限。异常并发通过限流、用户提示或管理员告警处理，不自动等同于封禁。

## SSO 账号状态同步

- SSO 是“主体能否使用第一方服务”的权威来源。
- 初始 SSO 生命周期接入仅查询：LAS LOG 按幂等和版本顺序应用 service-access 观察，并在观察缺失/过期时查询权威端点。独立持久生命周期事件之后补充；Back-channel Logout 不能替代它。
- 运行中的 LAS LOG 最迟在一分钟内执行 SSO 拒绝；观察到拒绝后立即失效本地会话/授权缓存并断开受影响的 Minecraft 连接。事件延期不放宽该要求：初始仅查询接入须周期刷新活动主体，包括空闲的 Minecraft 连接。刷新/延迟契约仍待完成，已有查询端点不代表已满足要求。
- 服务短暂不可用不延长已过期的身份状态；无法确认当前状态时，受保护操作 fail closed。LAS LOG 存储暂时不可用本身不作为单独断开已建立连接的理由。
- 停用和 deletion-pending 是可逆限制，保留 LAS LOG 关系；SSO 永久删除后，LAS LOG 主体终结并按各业务域的删除和署名规则处理。

## 待实现契约

[设计与交付计划](v1-design-delivery-plan.md) 将认证强度/SSO 放入 D1、授权基础放入 D2、分流/绑定/转服放入 D3，并要求相关实现之前留下关闭证据。后续集成/发布是验证这些选择，不是推迟决定。

- 分流实现：协议转换后的 UUID 来源、启动器行为和官方资料新鲜度；分支隔离的路由/窗口写入与绑定事务；兼容路由创建/移除、清理与直接切换、管理员申请与绑定者冲突、缓存失效和重试失败信号。管理权限仍仅限平台管理员，运行验证待完成，不以第二地址或直连 Paper 绕开问题。
- 正版/离线及大小写变体名字在代理和后端插件中的运行时冲突处理与验收，尤其是按忽略大小写的名字存储数据的插件；以及同 UUID 并发连接的处理，避免未完成认证者挤掉已认证玩家。同名正版/离线身份分离、不同离线 UUID 独立绑定及不迁移旧身份已确认，这些兼容性细节不能默默合并身份或迁移其数据。
- OIDC 回调、会话 cookie、查询新鲜度/主动刷新/对账、网关访问/断开 API，持久化模型、凭据加密、尚未由业务规则固定的限流/超时参数和验收测试仍需具体化。独立生命周期状态事件延期；无活动主体的删除仍须设计查询对账契约。

## 实现参考

- [Velocity Player API](https://jd.papermc.io/velocity/3.4.0/com/velocitypowered/api/proxy/Player.html)：每条连接的官方认证状态及断开行为。
- [Velocity 登录前判定 API](https://jd.papermc.io/velocity/3.4.0/com/velocitypowered/api/event/connection/PreLoginEvent.PreLoginComponentResult.html)：按连接选择在线/离线模式；选择模式不等于认证成功。
- [Velocity 后端安全](https://docs.papermc.io/velocity/security/)与[玩家信息转发](https://docs.papermc.io/velocity/player-information-forwarding/)。
- [Velocity 离线资料实现](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/api/src/main/java/com/velocitypowered/api/util/GameProfile.java)：默认离线 UUID 根据用户名生成，不代表 LAS LOG 主体。
- [Velocity 离线 UUID 计算](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/api/src/main/java/com/velocitypowered/api/util/UuidUtils.java)：V1 沿用的、大小写敏感的精确计算规则。
- [Velocity 连接注册实现](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/VelocityServer.java)：忽略大小写的在线名字冲突检查属于连接限制，不等于 LAS LOG 绑定归属。
