# ADR-0020：每个名字保留一条当前认证路径

- 状态：已接受（产品边界；实现契约待补充）
- 日期：2026-09-27
- 英文源文档：[ADR-0020](../../adr/0020-use-one-authentication-route-per-name.md)

## 适用范围修订——2026-09-29

[ADR-0021](0021-prefer-client-uuid-routing-with-name-fallback.md) 将本决定缩小为未提供客户端 UUID 的兼容流程。有 UUID 的连接先与官方资料比较选择路径，不被相反名字路由或重试窗口阻挡。下文保留原决策历史，其全局“一条路径”的描述不再适用于 UUID 分支。管理员清理与直接切换的取舍仍在讨论。

## 背景

等待拓扑修订（2026-09-29）：后续确认配置 Paper 登录服时使用 Paper，未配置时使用 LimboAPI 虚拟环境。下文保留 Paper 的表述记录原决策，不再是产品必须 Paper 的限制；两种展示共用认证及目标准入规则。

原版 1.18.2 初始登录包没有客户端 UUID。官方名字查询只能证明正版账号存在，不能证明当前连接者拥有它。LimboAuth 通过名字缓存、本地记录和外部查询选择握手路径，不能在认证前自动识别两个同名连接者。

## 决策

V1 参考“路由缓存 → LAS LOG 名字路由记录 → 官方名字查询”的流程，每个名字只有一条当前认证路径。用户接受放弃同名正版/离线自动共存；另一种模式需要换名或显式切换。

路由与身份、授权分离：正版仍须官方会话认证；离线仍使用精确名字派生的标准 UUID，每次连接都要网页确认。两种 UUID 的绑定和存档保持独立，切换不转移它们。不迁移旧 LimboAuth 身份，保留单一 Velocity 地址和现有 Paper 登录服。

已确定正版的路径失败后不自动降级。未知名字的离线重试采用下述已确认窗口，断线本身不能建立永久路由；官方查询异常不等于查无账号。不要求通过客户端 UUID 比较或强制 Mod 支持 1.18.2。

对没有路由的名字，官方查无资料时选择离线尝试，官方存在资料时选择正版尝试。首次正版尝试失败后可以进行限定的临时离线重试，但不直接创建永久路由。第一次成功的 LAS LOG 绑定以原子方式把路径确定为 `PREMIUM` 或 `OFFLINE`；断线和未完成流程不能确定路径。若离线绑定先完成，只授予离线身份和独立业务授权，不授予正版身份或数据；同名正版之后必须经平台管理员批准切换，并重新完成正版绑定。

## 影响与待设计项

### 已确认的大小写规则

路由记录、路由缓存和离线重试窗口统一使用 `Locale.ROOT` 小写（或等价的与区域无关规则）作为名字键。全部大小写写法共享路径和窗口，管理员切换影响所有变体的后续连接；改大小写不能绕过正版路径。离线 UUID 仍按精确原名计算，不合并不同大小写产生的 UUID、绑定或存档，也不因共享路由取得另一身份的归属权。

### 已确认的 5 分钟离线重试窗口

W09-B：[真实attempt-connection service](../w09-login-attempt-connection-contract.md)已读实际persisted legacy route-window，outcome-register重核captured generation。最初空读表无writer／opening endpoint，native失败关闭／commit丢reply清理均不开延window；R02-R03-R06仍显式决定，不因V38建表暗接受。

W08-O：[§20](../w08-gateway-evidence.md)只用已有效window／current route选择，不开重开管理。相同已接受native replay复用原ACK，不延attempt-window，也不因原attempt过期误踢gameplay；R02／R03／写政策分开。

W08-P：[§21](../w08-gateway-evidence.md)以明确进程内service port验native／physical-close／Limbo接线（15／210）；pre-Player close／key拒绝不伪造route-window信号或attempt。R02／R03／R06写入／重开政策不变。

W08-N：[§19](../w08-gateway-evidence.md)证据过期／producer退役／collector boot loss只是观察状态，不是凭据拒绝或native关闭原因，不替R02／R03选择开窗重开、不延共享名五分钟。

W08-M：[§18](../w08-gateway-evidence.md)历史journal恢复保原operation、不造缺CLOSED；恢复receipt／进程终止均不开重开或延五分钟window。R02／R03仍产品选择，不是storage repair副作用。

W08-L：[§17](../w08-gateway-evidence.md)区分已记录native历史与本地确认／当前connection。丢响应、receipt对账、缺CLOSED或consumer故障都不替R02／R03选择开窗重开；共享五分钟及原认证证据不变。

W08-K：[§16](../w08-gateway-evidence.md)的local receipt成功失败属于native事实处理／登记顺序，不改不可变认证结果、不选择开窗谓词／重开规则。R02／R03与五分钟／共享名分开，consumer故障不是凭据失败。

W08-J：[§15](../w08-gateway-evidence.md)在已测online／offline容量／unhealthy拒绝中于PreLogin前停止；PENDING／OBSERVER_UNAVAILABLE是local不可用，不是官方负认证或R02／R03开窗／重开信号。五分钟／共享名规则不变。

W08-I：[§14](../w08-gateway-evidence.md)的listener异常／迟到effect／容量拒绝仍PreLogin属observer／admission边界，不是官方负认证。future正常或这些本地失败都不选择开窗／重开规则，R02／R03及五分钟／共享名范围不变。

W08-H：[§13](../w08-gateway-evidence.md)独立还原审定G实验并拒不兼容输入；包完整性／合成native事实不决定R02开启谓词或R03重开行为。已确认五分钟／共享名边界不变，不启route／window writer。

W08-G：[§12](../w08-gateway-evidence.md)源码实验拒malformed／wrong-name合成session200，并观测invalid secure-profile／read-timeout事实；只是验证／unavailable／关闭，不是fallback资格。原五分钟及待定R02／R03触发重开均不变，不能把unknown／response error默认为开窗口信号。

W08-F边界：[§11](../w08-gateway-evidence.md)验受控本地shutdown／结果处理和最终身份拒绝，含timeout／overflow明确未确认。本地handler完成或failure latch均不开窗口；R02／R03独立，五分钟／重开／route生命周期政策不变。

W08-E边界：[§10](../w08-gateway-evidence.md)在已改snapshot16代理中实验分开native HTTP／crypto事实与关闭，仍无法推断加密响应前客户端离开的原因，关服交付也不完整。native结果／handle不等于开窗口决定；R02／R03未接受，本已确认五分钟规则不变。

对尚无路由、首次正版尝试未完成的名字，允许按名字开启 5 分钟离线重试窗口。用户接受窗口期间其他同名连接也可能进入离线流程；它不是客户端专属或证明身份的凭证。网页必须明确显示“本次为离线身份”并要求主动确认，不自动绑定；绑定者、平台准入和访问检查继续执行。

到期未绑定时，后续连接恢复正常路径判断；首次成功绑定立即失效窗口，权威路径覆盖重试缓存。已有正版路径不能使用该降级。失败检测、重复触发限制和多网关执行仍待具体化；不将任意断线视为已证实的认证失败，也不直接采用上游缓存时长。

W08-D证据说明（2026-10-23）：[§9](../w08-gateway-evidence.md)已验固定public Player前生命周期不能区分HTTP204、依赖／传输／crypto失败与客户端关闭；即使建议中的精确native hook也无法推断加密响应提交前客户端退出的真实原因。接受unknown未完成关闭还是仅明确204触发，以及R03重开／去重，仍须产品决定。五分钟期限、已建route／UUID_HINT排除均不变；D不开窗口，也不接受fork／提供者。

### 已确认的路径变更权限

仅平台管理员可切换已有名字的路径，使用全局系统角色权限 `minecraft.authentication_route.change`。用户可以申请，但没有自助切换按钮。管理员记录理由、说明对现有登录路径的影响并审计；范围管理员和网关不能执行该治理动作。绑定归属不变。本次确定执行权限，申请处理、不同绑定者冲突、初始路由创建和移除仍待设计。

本决定替代同名两种模式自动可达的预期，不合并其身份归属。初始路由创建/移除、管理员处理申请、不同绑定者冲突、纠错恢复、缓存 TTL/失效、限定重试参数、首次绑定原子持久化及连接冲突验收仍待设计；完成前不提供无约束的模式切换 API。

尚未决定 fork 或部署哪种插件，不直接采用上游缓存参数或实验性断线降级。需固定实际部署版本后运行验证。
