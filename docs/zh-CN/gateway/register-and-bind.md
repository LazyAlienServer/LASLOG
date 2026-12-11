# 登记网关并绑定端点

LAS LOG 内的变更需要当前平台管理员；插件、秘密及存储由代理运维人员负责。实例须运行支持端点发现的后端及对应的 Web 应用。受管服务器是业务记录；创建记录或绑定代理端点都不会部署 Minecraft 服务。

## 登记并发现端点

1. 在 `/manage/servers` 创建或找到目标启用业务服务器，另行核对规则、白名单与封禁策略。开启白名单申请入口需要已发布的规则，也是独立操作；暂停入口会阻止新申请，本身不会结束正在进行的游戏。见[服务器管理](../servers/manage-servers.md)。
2. 在**网关管理**（`/admin/gateways`）到 SSO 完成近期密码验证，再填写网关名称、原因并明确确认提交。此时登记的是空网关，无需服务器 UUID 或手工目标映射。
3. 立即安全保存一次性交付的服务凭据。通过运维管理的秘密存储将其放入代理进程的指定环境变量；不要写入配置文件、聊天或日志。刷新或重放不能恢复秘密。登记响应不确定时先读取列表，不要直接再登记一个网关。
4. 安装官方 Velocity 4.1.0 build 22、固定 LimboAPI 和 `LASVCPlugin-1.0.0-activity.1-stock-all.jar`。只加载已验证不干扰身份或准入的代理插件。按所用 LASVCPlugin 版本的配置样例填写 `plugins/lasvcplugin/gateway.properties`：`login-ingress=direct`、网关 HTTPS API 根路径、第一方确认来源、凭据环境变量名、`endpoint-interval` 及明确时限和容量。新版自动使用包内唯一适配器，不再配置 `provider`。预建受保护的 journal；不因启动失败重置。LimboAPI 的 `main.pre-limbo-profile-request-plugins` 包含 `lasvcplugin`，不设置外部 `waiting-server`、`target.*`、`initial-target` 或 `auto-enter`。
5. 启动已配置的代理。插件会上报实际 Velocity 目标名称及连接地址。回到 `/admin/gateways` 读取列表，检查指定网关，再读取端点和可绑定服务器。发现过程不会自动创建业务服务器或建立绑定。

LASLOG 后端只配置一个浏览器入口 `laslog.bff.public-origin`；SSO 回调和 Minecraft 确认链接都使用它。升级后删除后端旧的 `laslog.gateway.binding.confirmation-origin`。Velocity 插件的 `confirmation-origin` 仍需独立配置为同一 HTTPS 来源，用于校验收到的链接。

可选的 [Minecraft 活动统计](../operations/runbook.md#启用-minecraft-活动统计)默认关闭，由配对的 LASLOG 后端启用。插件沿用当前网关凭据和 HTTPS 入口，不另设心跳配置；采集状态不改变准入结果。

## 绑定并验证

选择已发现的端点和目标启用服务器，填写原因并明确确认绑定。回读绑定，检查目标及上报的存在状态。每个端点至多绑定一个业务服务器，同一业务服务器可绑定多个端点。Velocity 名称变更会产生新的未绑定端点。缺席端点可保留旧绑定，但不能用于准入；已上报存在不表示实际可达。需要解绑时明确操作；如变更仍待处理，分别检查执行状态和玩家实际结果。

验证时分别观察浏览器确认、对所选端点的准入和客户端实际可交互。玩家在 Limbo 明确确认后，同一连接恢复 Velocity 原先选中的游戏路由；后续 `/server <服务器>` 仍受代理命令权限和当前目标白名单约束。确认、发现及绑定都不授准入；平台管理员角色不等于白名单。另见[账号安全与 Minecraft](../account/security-and-minecraft.md)。

## 轮换凭据或终态撤销网关

1. 在 `/admin/gateways` 读取列表，选择准确的网关，再点**读取当前凭据详情**。核对状态、版本、凭据代次及端点绑定派生的服务器范围。如需重新验证密码，在同一次浏览器登录中完成近期密码认证，然后重新读取详情。认证返回不会自动提交任何操作。
2. 选择**轮换凭据**或**终态撤销网关**，填写原因，再明确确认已检查的版本。轮换立即停用旧凭据，不改变派生范围；请通过安全渠道向代理运维人员交付仅显示一次的新凭据。本页不安装凭据或重启代理。撤销不可恢复，立即停用凭据并清除范围，不签发新凭据。
3. 版本被拒绝时须重读后重新确认。结果不确定时，可先读取当前详情，再决定是否明确重试保留的原命令。已提交的操作只返回回执，不会重放秘密；放弃原命令不会撤销可能已提交的操作。页面不会自动重试。
4. 操作后先重新读取当前网关详情，再检查端点。如游戏执行待确认，请另行读取执行状态；撤销提交或待处理回执不证明任何玩家已物理断开。

## 设置失败时

- **没有端点：** 核对网关、凭据环境变量及配置插件的启动状态，再刷新。缺少有效配置、原生提供方、凭据或日志会阻止新操作，不会回退到旧登录路径。
- **拒绝绑定或版本过期：** 重新读取端点和服务器，核对端点存在、服务器启用、当前权限及密码证据；再次明确确认后才提交。
- **已绑定却无法进入：** 分别检查浏览器确认、目标映射、当前准入与实际转服。检查指定连接，不要只看网关列表。见[管理游戏连接](manage-game-connections.md)。

**原版边界：** `direct` 要求 Velocity 是原始握手及 Login Start 的入口；不用前置 Minecraft 代理、入站翻译或 HAProxy PROXY 协议。准入在受控插件组合的 `ServerPreConnectEvent` 上检查所选端点，没有补丁版的 socket 前内部检查。不要在此拓扑启用服管限定范围 END 或来源上报。可重复的 [隔离联调](../../../back-end/laslog-server/README.md#官方-velocity-隔离联调)覆盖固定 1.18.2 客户端与指定 Paper/Via；不证明真人 SSO、正版会话、所有客户端版本或生产部署。

## 相关契约

- [网关端点发现和绑定](../../../specs/zh-CN/minecraft-gateway/gateway-endpoints-contract.md)
- [网关服务凭据](../../../specs/zh-CN/minecraft-gateway/gateway-service-credentials-contract.md)
- [配置插件入口与提供方](../../../specs/zh-CN/minecraft-gateway/configured-plugin-entry-contract.md)
- [白名单申请入口](../../../specs/zh-CN/servers/whitelist-application-contract.md)
