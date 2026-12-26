# 登记网关并绑定端点

LASLOG 平台管理员在 LASLOG 网页登记和绑定，代理运维人员在 Velocity 主机安装插件并保管凭据。本指南适用于 [LASLOG `0.1.0-rc.4`](../../releases/0.1.0-rc.4.md)，随完整包放在 `guide/gateway.md`。先按[运行手册](../operations/runbook.md)确认网页与后端配套，再按[配置说明](../operations/configuration.md#minecraft-网关与活动统计)启用网关功能。旧站点请按对应版本操作：[RC1 网关指南](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.1/docs/zh-CN/gateway/register-and-bind.md) · [RC2 随包说明](../../releases/0.1.0-rc.2.md) · [RC3 同版指南](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.3/docs/zh-CN/gateway/register-and-bind.md)。创建服务器记录或绑定端点不会部署 Minecraft 服务。

## 登记并发现端点

1. 在 `/manage/servers` 创建或找到目标启用业务服务器，另行核对规则、白名单与封禁策略。开启白名单申请入口需要已发布的规则，也是独立操作；暂停入口会阻止新申请，本身不会结束正在进行的游戏。见[服务器管理](../servers/manage-servers.md)。
2. 在「网关管理」（`/admin/gateways`）的「接入网关」完成近期 SSO 密码验证，填写网关名称和原因，勾选确认，点「明确登记网关」。这一步不用填写服务器引用或目标映射。
3. 立即安全保存一次性交付的服务凭据。通过运维管理的秘密存储，将凭据原值注入插件 `credential-environment` 指定的 Velocity 进程环境变量（样例为 `LASLOG_GATEWAY_CREDENTIAL`）。不要添加 `Bearer ` 前缀，也不要写入配置文件、聊天或日志。刷新或重放不能恢复秘密。登记响应不确定时先读取列表，不要直接再登记一个网关。
4. 按 [LASVCPlugin `1.1.0-rc.2` 安装与配置](https://github.com/LazyAlienServer/LASVCPlugin/blob/v1.1.0-rc.2/docs/zh-CN/operations/configuration.md)使用官方 Velocity 4.1.0 build 22 和 `LASVCPlugin-1.1.0-rc.2-stock-all.jar`，配置样例须与插件同版。`plugins/lasvcplugin/gateway.properties` 的 `backend-uri` 指向 LASLOG 的 HTTPS 网关 API（如 `https://log.example.com/api/v1/gateway/`），不是 SSO。默认使用固定 LimboAPI；也可显式指定 `waiting-server`，指向受限的专用等候服。不要将等候服或其别名绑定为业务服。两种方式不自动回退。启动前预建 `journal-directory` 指定的受保护日志目录，故障时不要重置。
5. 启动已配置的代理。插件会上报 Velocity 目标名称及连接地址。回到「网关管理」，点「读取网关列表」，在对应名称旁点「检查」。可在「概览」重新查看接入指南并核对已上报事实；保存凭据和插件配置只能由运维人员手动确认。进入「端点管理」，点「读取端点与可绑定服务器」。发现端点不会自动创建业务服务器或建立绑定。平台管理员也可在服务器设置中读取所选服务器的绑定摘要，点开确切网关及端点；服务器设置不披露端点地址或维护绑定。

当前 LASLOG 后端只配置一个浏览器入口 `laslog.sso.public-origin`（模板用 `LASLOG_SSO_PUBLIC_ORIGIN`）；SSO 回调和 Minecraft 确认链接都使用它。RC1 升级按[会话配置迁移](../operations/independent-browser-sessions.md#从-rc1-迁移-sso-配置)移动旧浏览器来源。若更早的后端配置仍有 `laslog.gateway.binding.confirmation-origin`，不要带入。Velocity 插件的 `confirmation-origin` 则仍须设置为同一 HTTPS 来源，用来校验收到的确认链接。

可选的 [Minecraft 活动统计](../operations/runbook.md#启用-minecraft-活动统计)默认关闭，由配对的 LASLOG 后端启用。插件沿用当前网关凭据和 HTTPS 入口，不另设心跳配置；采集状态不改变准入结果。

## 绑定并验证

选择已发现的端点和目标启用服务器，填写原因，勾选确认，再点「明确提交端点绑定」。重新读取，核对目标和端点是否存在。每个端点只能绑定一台业务服务器，同一台服务器可绑定多个端点。Velocity 改名后会出现一个尚未绑定的新端点。端点未上报存在时不能用于准入；上报存在也不代表可连接。需要解绑时请明确提交；如变更仍待处理，分别检查执行状态和玩家实际结果。

验证时分别观察浏览器确认、对所选端点的准入和客户端实际可交互。使用默认 Limbo 时，玩家明确确认后在同一连接恢复原先选中的游戏路由。使用专用等候服时，玩家确认后仍留在等候服，须重新发起 `/server <服务器>` 请求。两种方式都受代理命令权限和当前目标白名单约束。确认、发现及绑定都不授准入；平台管理员角色不等于白名单。另见[账号安全与 Minecraft](../account/security-and-minecraft.md)。

## 轮换凭据或终态撤销网关

1. 在 `/admin/gateways` 读取列表，选择准确的网关，打开「凭据与安全」，再点**读取当前凭据详情**。核对状态、版本、凭据代次及端点绑定派生的服务器范围。如需重新验证密码，在同一次浏览器登录中完成近期密码认证，然后重新读取详情。认证返回不会自动提交任何操作。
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
