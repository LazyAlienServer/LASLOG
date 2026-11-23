# 接入 Minecraft 网关

[English](../../integration/gateway-api.md) · [登记并绑定网关](../gateway/register-and-bind.md) · [管理游戏连接](../gateway/manage-game-connections.md)

**适用人员：** LASVCPlugin 和原生提供者维护者。**开始前：** 取得隔离网关、唯一专用凭据、明确目标绑定及已审匹配提供者的授权。机器 Bearer 不是浏览器登录，SSO 不授机器权限。不要使用旧草案路径或独立通行令牌。

1. 通过登记取得网关凭据，保存在源码、用户共享配置、观测数据及浏览器之外。每次机器调用使用确切网关的当前凭据。不要并用两个有效密钥；浏览器凭据治理走独立接口。
2. 上报本机当前原生端点库存，请管理员将确切发现端点绑定至启用的业务服务器。地址、名字或声明目标都不是业务权限。保留实际交互中的所有者、库存版本及目标版本。
3. 先启动当前原生尝试，再注册待确认连接。只记录真实观察到的原生结果，精确关联所有者及尝试。名字、回执、IP、协议翻译或证据缺失不能推导原始 UUID 或原生关闭。需要时使用同一所有者的浏览器确认；网站使用本人的 Cookie、CSRF 和明确同意。
4. 首次入服及每次转服均用 `POST /api/v1/gateway/connections/{id}/admissions` 查询当前准入。把决定绑定至实际选中端点、所有者、版本、序号及期限；不复用过期或已取代的 ALLOW，不采用迟到结果，不另造 Join Pass。正常业务拒绝可为 HTTP 200 且 `decision: DENY`；需与传输失败区分。
5. 用有界鉴权 HTTP 长轮询获取持久命令，不是 SSE。精确关联原生所有者、连接、版本，只走声明的执行通道（有条件服管 END 是独立通道）。使用对应领取、回执和原生关闭日志恢复，不得为未观察到的关闭提交物理证明。可选来源上报须证明来源且有获准配置；地址不证明身份或权限。

**成功：** 合格配置在当前授权后使客户端实际进入确切目标；以后转服被拒时保留原已建立的健康游戏连接。物理关闭必须有匹配的原生事实，不能用 HTTP 响应、接受、排队或逻辑 END 替代。

**失败时：** 缺证据就保留待处理或未知。LASLOG 不可用时保留已建立的健康连接，拒绝依赖当前权限的新入服与转服，恢复后按确切所有者对账；故障期间不承诺有限时长内的物理结果。固定 P/Limbo/protocol 758 证据是实验，不认证 stock Velocity、现代原始 UUID 来源、Paper 等待／AUTO、生产转发或真人验收。

## 相关契约

- [确切机器路由](../../../specs/api/controller-routes-v71.json)、[服务凭据](../../../specs/zh-CN/minecraft-gateway/gateway-service-credentials-contract.md)、[端点库存及绑定](../../../specs/zh-CN/minecraft-gateway/gateway-endpoints-contract.md)
- [尝试及连接协议](../../../specs/zh-CN/minecraft-gateway/login-attempt-connection-contract.md)、[重试窗口](../../../specs/zh-CN/minecraft-gateway/legacy-retry-window-contract.md)、[浏览器确认](../../../specs/zh-CN/minecraft-gateway/minecraft-browser-confirmation-contract.md)、[直接准入](../../../specs/zh-CN/minecraft-gateway/direct-minecraft-admission-contract.md)
- [执行命令](../../../specs/zh-CN/minecraft-gateway/gateway-execution-command-contract.md)、[限定范围 END](../../../specs/zh-CN/minecraft-gateway/scoped-connection-end-contract.md)、[原生关闭](../../../specs/zh-CN/minecraft-gateway/native-closure-recovery-contract.md)、[来源上报](../../../specs/zh-CN/minecraft-gateway/minecraft-network-source-contract.md)、[入口及提供者](../../../specs/zh-CN/minecraft-gateway/configured-plugin-entry-contract.md)、[失联政策](../../../specs/zh-CN/adr/0037-preserve-established-gameplay-during-laslog-outages.md)
