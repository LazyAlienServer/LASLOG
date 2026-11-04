# LimboAuth 与 LAS LOG 集成可行性调研

调研日期：2026-09-26。状态：源码调研与方案建议，不是已确认 ADR，也不是运行验收。

## 2026-09-29 分流范围更新

用户提出并采用 [ADR-0021](../adr/0021-prefer-client-uuid-routing-with-name-fallback.md) 的 UUID 优先方向：有实际客户端 UUID 时与官方名字资料比较选择握手，仍执行官方认证或独立离线网页确认；仅缺失时沿用 ADR-0020 的名字兼容路由及窗口。旧 OFFLINE 兼容记录不能再阻挡提供正确 UUID 的正版连接。UUID 分支不改兼容记录是实现建议，运行版本及转换器字段来源仍待验证。下文同名自动分流限制仅保留为无 UUID 分支的限制，不作所有新版连接的结论。

## 2026-09-27 决策更新

用户已接受 [ADR-0020](../adr/0020-use-one-authentication-route-per-name.md)：参考 LimboAuth 按名字选择一条当前认证路径，支持原版 1.18.2；不再要求同名正版/离线自动共存，另一模式需要换名或显式切换。UUID、绑定和存档仍分离。下文关于“必须完整支持同名双身份自动分流”的方案约束属于此前调研背景，已由该决策收窄。单入口、Paper 登录服和不迁移旧身份的约束继续有效。尚未选定插件实现路线，也未完成模式切换治理、缓存与失败重试契约或运行验证。

## 结论和边界

按 Elytrium/LimboAuth 评估：可以复用其混合认证能力，但尚未验证其原生流程完整满足 LAS LOG 的同名双身份规则。用户已明确只允许一个玩家连接地址，所有连接必须先经过 VC；双地址建议已被拒绝，不再作为 V1 选项。此前提出的永久离线路由记录也不应直接定案。

完整满足 LAS LOG 的 UUID 独立绑定、离线逐连接网页登录与账号级准入，需要定制。用户已明确保留现有 Paper 后端登录服，因此应比较薄化 fork 与专用 VC 插件的适配成本，尚未选定路线。纯桥接可以验证扩展点，但接到认证事件不代表全部规则已覆盖。fork 涉及身份查询、会话与放行链路，不是改几行配置。

源码调研读取了官方 master 源文件，后续已取得用户提供的插件截图、LimboAuth 配置和部分 Velocity 配置，未取得部署 JAR 或锁定完整提交 SHA。命令行 clone 因 HTTPS／网络问题失败，改为网页静态审阅；没有编译、启动、真实账号联调或创建远端 fork，不宣称审核了全部仓库。实施前应固定版本和提交。本笔记不保存用户配置中的密钥或令牌。

## 已确认的旧身份处理边界

- 用户选择不迁移旧 LimboAuth 身份，不把旧注册、密码、会话或 UUID 映射导入为 LAS LOG 绑定及认证依据；身份按新流程重新绑定。
- 同名正版和离线是两个独立游戏身份，分别保留已验证正版 UUID 和标准离线 UUID，可分别绑定同一或不同 LAS LOG 用户。
- 用户提供的旧配置启用了 `save-uuid: true`；其旧 UUID 改写行为不属于新方案的兼容目标。实现不得为保留同名角色而合并两种身份，但本决定不授权立即切换生产配置或清除旧库。
- 不设计旧身份迁移任务，也不因“不迁移”而删除、搬运或合并存档。同一实际 UUID 的现有后端数据仍可能被读取，需要在上线说明中明确；身份分离不代表自动得到空白角色。
- 单入口拓扑已确认；入口内的混合认证选择、失败重连和同名在线冲突仍待确定。本决定不自动接受实验性失败降级或永久离线路由记录，双地址已明确排除。权威规则见[身份与 Minecraft 访问](../identity-and-minecraft-access.md)。

## 已核实的上游行为

### 混合认证

登录前监听器选择在线或离线模式，最终以连接的 `isOnlineMode()` 确认正版验证成功。非严格模式对部分未注册、尚未强制正版的连接监视关闭事件，可能把后续连接改走离线；不是原连接无缝转换身份。该实现还依赖 Velocity 内部类型和反射。[认证监听源码](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/listener/AuthListener.java)

配置把 `ONLINE_MODE_NEED_AUTH_STRICT=false` 标记为实验功能，具有账号保存和缓存前提；查询限流、服务错误有独立分支。默认安装不等于启用了非严格降级。[配置定义](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/Settings.java)

风险推断：连接关闭也可能是主动退出或网络故障，不唯一表示正版认证失败。必须测试实际版本，不能把缓存判断作为正版所有权证明；任何离线路径均不得继承正版 UUID 的授权。

### 当前配置的模式选择与重连行为

以下结论来自用户提供的非敏感配置与上游 master 源码静态对照，不是部署 JAR 或客户端运行验收。当前 `force-offline-mode=false`、`check-premium-priority-internal=true`、`online-mode-need-auth=false`、`online-mode-need-auth-strict=true`。

在没有其他插件预先强制离线或拒绝连接时，选择顺序为：先读取按小写名字保存的模式缓存；未命中时优先查本地记录（密码哈希非空判为离线，空判为正版），仍未知才查询外部名字资料。外部名字存在只是 `PREMIUM_USERNAME`，不是当前连接已通过正版验证；监听器再据选择要求 Velocity 执行在线握手或直接走离线模式。当前外部查询限流/错误的兜底配置均为 `true`，表示倾向要求在线验证，不是验证失败后直接放行。[模式判定实现](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/LimboAuth.java)、[登录前处理](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/listener/AuthListener.java)

| 前提 | 当前模式处理 | 是否因模式选择需要重连 |
| --- | --- | --- |
| 有效缓存或本地记录将名字判为离线 | 直接离线模式，再走本地注册/登录等要求 | 不需要先失败一次 |
| 无缓存/本地记录，外部查询明确不存在该正版名字 | 直接离线模式 | 不需要先失败一次 |
| 被分配在线模式，官方会话认证成功 | 以已验证正版连接继续 | 正常不需要 |
| 被分配在线模式，但连接无法通过官方认证 | 可能由客户端中止，或被 Velocity 断开 | 当前严格配置不会因为重连就自动降级 |

因此，“离线玩家必须先失败并重连”不是原生插件的一般流程；只有先走在线握手、却无法完成的连接才遇到降级问题。上游 Velocity 在 `hasJoined` 返回未验证结果或服务错误时断开，没有在这些分支原地建立离线身份。[Velocity 握手实现](https://raw.githubusercontent.com/PaperMC/Velocity/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java)

将 strict 改为 false 也不是通用无重连方案：上游只对本地状态未知、尚未强制正版等特定连接，在关闭事件后把按名字保存的模式缓存改为离线，影响后续连接；已固定正版的名字不因此普遍开放给同名离线身份。这与 LAS LOG 要求的同名双身份独立共存仍有差异，不能把切换一个配置项当成完整实现。[实验重连条件](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/listener/AuthListener.java)

“不需要重连”仅描述当前模式选择，不代表跳过 LimboAuth 本地认证、自动获得 LAS LOG 资格，或现成支持 Paper 中的网页登录等待。单入口下同名正版/离线自动区分且所有客户端均无需重连，尚无运行验证结论。

### 身份、会话与放行

| 上游行为 | 与 LAS LOG 的差异 |
| --- | --- |
| 账号模型以小写名字作主键 | 大小写产生不同离线 UUID 时，我们要求独立绑定，不能合并账号 |
| 原生游戏内密码／TOTP 登录与客户端令牌登录 | 我们要求浏览器 SSO 登录和 LAS LOG 确认，不同步或接收 SSO 密码 |
| 支持根据数据库记录改写后端 UUID | 必须保持已确认的 UUID 语义，不能默默继承另一身份存档 |
| 存在名字/IP 会话缓存及本地自动放行分支 | 每条新离线连接必须重新网页确认，入服资格由 LAS LOG 决定 |

来源：[账号模型](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/model/RegisteredPlayer.java)、[本地认证与客户端令牌](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/handler/AuthSessionHandler.java)、[UUID 处理](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/listener/AuthListener.java)、[会话与放行](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/LimboAuth.java)。

配置关闭一项功能不等于消除所有旁路。需逐一测试原生密码、模组令牌、管理员强制登录、正版自动登录、转服与故障回退；要求以[现有身份设计](../identity-and-minecraft-access.md)为准。

### 扩展接口

存在 `PreRegisterEvent`、`PreAuthorizationEvent`；`TaskEvent` 提供等待、取消和继续结果，可试验暂停本地认证并异步请求 LAS LOG。等待事件本身不自动生成可展示网页链接的场景。[注册事件](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/event/PreRegisterEvent.java)、[认证事件](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/event/PreAuthorizationEvent.java)、[等待／继续结果](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/event/TaskEvent.java)

LimboAPI 有登录回调队列、虚拟等待区创建及继续登录阶段的接口。因此独立插件桥接存在实现基础，但不能据此认定名字、缓存和所有权模型也已兼容。[登录回调](https://raw.githubusercontent.com/Elytrium/LimboAPI/master/api/src/main/java/net/elytrium/limboapi/api/event/LoginLimboRegisterEvent.java)、[LimboFactory](https://raw.githubusercontent.com/Elytrium/LimboAPI/master/api/src/main/java/net/elytrium/limboapi/api/LimboFactory.java)

上游 Backend API 是后端插件消息查询，不是现成的 OIDC、网页登录回调或 LAS LOG HTTP 适配器。[实现](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/listener/BackendEndpointsListener.java)

## 登录服拓扑不能混同

LimboAuth 使用 LimboAPI 在 VC 内提供虚拟服务器，不要求另开 Paper 登录服。[LimboAuth](https://github.com/Elytrium/LimboAuth)、[LimboAPI](https://github.com/Elytrium/LimboAPI)

此前用户确认现有登录服为 VC 后端 `lobby` 的独立 Paper；后续决定将等待环境做成配置：配置 Paper 时使用该服，未配置时使用 LimboAPI 虚拟环境，不再要求所有部署必须 Paper。两者共用 LAS LOG 网页确认与逐目标准入。Paper 适配仍需实现网页登录前进入受限后端、展示链接和认证后转服，不能把虚拟世界接口直接当作 Paper 转服接口。

此处“认证前进入后端”指尚未完成 LAS LOG 网页绑定/认证，不是先进入 Paper 再执行 Minecraft 官方握手。所有玩家共用同一个公开连接地址，Paper 与正式服均只能经 VC 到达；不通过第二个域名、端口或直连 Paper 实现正版/离线分流。

正式服的准入仍由 LAS LOG 判定、VC 执行；进入 Paper 登录服不代表认证完成，也不授予正式服资格。是否需要额外的 Paper 插件，应由展示和等待区限制需求决定，尚未确定。

## 建议的定制边界（未实施）

2026-09-29：基于已确认的单独 Paper 登录服和运行插件清单，新增[认证接管建议](../zh-CN/minecraft-authentication-takeover.md)，优先验证 LASVCPlugin 单一协调、替代活动 LimboAuth 的路线。该建议尚未决定生产部署；早期官方握手失败可能先于 Player 创建，需独立验证公开 API 观测或窄适配层，不能只依赖 `DisconnectEvent` 或复制上游关闭监听。Rememberme 功能与 LimboAPI 的其他依赖仍待核对。

1. VC 插件负责协议、连接标识、链接发送和执行路由／放行／断开；Paper 登录服提供受限等待场景；LAS LOG 负责绑定、网页确认、白名单、封禁和账号状态；SSO 负责人的认证。
2. 插件调用受鉴权的 LAS LOG API，不直连 SSO/LAS LOG 数据库，不再建立本地密码权威。
3. 为活动连接生成挑战并展示链接，网页明确确认后取得连接专属结果，再检查目标服资格；网页成功不直接等于入服。
4. 正版认证成功仍检查绑定和准入；离线逐连接确认。断线、到期、解绑或账号拒绝后，旧凭据不能复用。
5. 若采用 fork，优先隔离身份查询、认证决策和会话，并把原虚拟等待区流程适配为 Paper 后端路由；保留有价值的协议适配。是否仍需 LimboAPI 应按实际源码耦合验证，不预设必须保留或一并 fork。

在已确认的 Paper 拓扑下，比较“专用 VC 插件＋借鉴或合规复用混合认证代码”与薄化 fork 的改动量、旁路控制和升级成本。不能只因上游支持混合认证，就认定完整 fork 更省维护；两条路线均未完成运行验证。

## 版本与许可证

### 2026-09-29 用户报告的 Velocity 版本

当前部署版本由用户报告为 **Velocity 4.1.0**。官方构建列表可定位稳定参考 build 22 和源码修订 `a078053e26eff94b106afcaf594f9fde2897c592`，已核对该修订的登录包和握手处理：认证前通过公开 `PreLoginEvent#getUniqueId()` 暴露包内 UUID，并允许选择在线/离线模式；1.18.2 原始登录包仍无 UUID。这更新了此前“尚未知道 Velocity 软件版本”的状态，但不等于确认部署 build、校验 JAR 或验收 LimboAuth/LimboAPI 的内部类型和反射兼容性。具体来源及验证边界见[网关契约版本记录](../zh-CN/minecraft-gateway-contract.md#部署版本与源码核对2026-09-29)。

### 此前上游及配置资料

补充部署信息已由运行列表澄清：2026-09-29 用户提供 `velocity plugins` 控制台输出，加载 ID 为 `velocity, limboapi, limboauth, luckperms, minimotd-velocity, plan, rememberme, velochatx`。当前 VC 进程没有加载 ViaVersion/ViaBackwards；之前的 `viaversion/`、`viabackwards/` 文件夹只能证明配置目录存在，不能据此认定安装运行。后端 Via 状态仍未知。清单确认上述插件 ID 已加载，但不确认文件名所示版本与运行构建一致；也没有 LASVCPlugin。后续需核对认证事件顺序、LimboAuth 的 UUID 改写以及 Rememberme 实际功能，不能因没有 Via 就假定所有资料均未被其他插件修改。

条件性源码参考：当前上游 `VelocityVersionProvider` 对代理原生支持的前端协议保持原版本，后端再按目标服选择；所以“代理装 Via”不等于“预登录一定已按 1.18.2 转换”。不原生支持的前端协议需确认 UUID 是否保留或被合成，不能仅按事件 UUID 非空选择分支。来源和观测要求见中英文网关契约，尚未进行部署运行验证。

可见构建声明为 LimboAuth 1.1.14、Java 17 编译目标，依赖 LimboAPI 1.1.26 和 Velocity 3.4.0-SNAPSHOT。这不是用户实际版本，也不是兼容所有新版本的承诺。[构建](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/build.gradle)、[依赖](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/gradle.properties)

用户截图中的文件名为 `limboauth-1.1.14.jar` 和 `limboapi-1.1.27-SNAPSHOT.jar`，LimboAuth 配置的 `version` 为 `1.1.14`。这些不是 JAR 校验或实际加载版本的证明；Velocity 的 `config-version = "2.8"` 也不是 Velocity 软件版本。

LimboAuth 源文件声明 AGPL 第 3 版或后续版本。fork 须保留许可证／版权说明并评估源码提供义务；AGPL 第 13 条涉及修改版的远程网络用户，不能仅凭“内部服务”假定豁免。最终组合的许可范围须按实际集成核对，本笔记不是法律意见。[上游声明](https://raw.githubusercontent.com/Elytrium/LimboAuth/master/src/main/java/net/elytrium/limboauth/event/TaskEvent.java)、[AGPL 正文](https://opensource.org/license/agpl-3.0)

## 最小验证清单

- 收集 Velocity、LimboAuth、LimboAPI 和 Paper 的实际版本、JAR 校验值及脱敏配置，固定相关源码提交。
- 验证未完成 LAS LOG 认证的连接可进入受限 Paper 登录服并收到链接，但不能通过命令、插件、传送门或故障回退进入正式服。
- 验证正版成功、凭证无效、官方超时／限流、主动断开与重连，区分认证失败和网络失败。
- 在同一连接地址验证失败后客户端是否仍在线、是否必须重连，以及同名正版和离线交替尝试时是否被按名字共享的缓存误路由。重连提示、尝试关联和有效期仍待设计；不能把 IP、断开或一次失败作为身份所有权或永久模式判定，也不能据此跳过离线网页确认。
- 验证名字大小写变体、同名正版／离线、实际后端 UUID，以及解绑和永久删除后的重绑；确保不读取旧绑定作为所有权依据、不按旧映射改写 UUID、不跨身份搬运存档。
- 验证同 IP 不免认证、旧链接不复用、重复连接不挤掉已认证玩家、重启不复活授权。
- 验证无白名单、封禁、访客资格到期，以及所有转服途径统一执行 LAS LOG 决定。
- 若采用实验性重连降级，须单独确认用户体验和状态边界，不能把任意断开永久解释为离线身份。

下一步：在已确认的单入口、全程经 VC 拓扑内，继续确定同名正版/离线的认证选择与失败处理边界，并确认是否接受必要时重连同一地址；不再安排旧身份迁移或双地址方案。取得实际版本后，在隔离环境验证网关握手及 Paper 登录服路径，再比较并选择定制路线。已确认的业务边界同步到中英文身份设计；未实施 fork、桥接或业务代码，未修改生产配置、旧数据库、游戏存档或远端仓库。
