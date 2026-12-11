# 接入 Minecraft 网关

[登记并绑定网关](../gateway/register-and-bind.md) · [管理游戏连接](../gateway/manage-game-connections.md)

**适用人员：** LASVCPlugin 和原生提供者维护者。**开始前：** 取得隔离网关、唯一专用凭据、明确目标绑定及已审匹配提供者的授权。机器 Bearer 不是浏览器登录，SSO 不授机器权限。不要使用旧草案路径或独立通行令牌。

1. 通过登记取得网关凭据，保存在源码、用户共享配置、观测数据及浏览器之外。每次机器调用使用确切网关的当前凭据。不要并用两个有效密钥；浏览器凭据治理走独立接口。
2. 上报本机当前原生端点库存，请管理员将确切发现端点绑定至启用的业务服务器。地址、名字或声明目标都不是业务权限。保留实际交互中的所有者、库存版本及目标版本。
3. 用同一物理连接的原始握手和完整 Login Start 登记当前尝试。只有原包确实未提供 UUID 才会按名字分流；原包携带的 UUID 只用于分流，正版仍要原生认证。转换后字段、IP、最终 profile 和回执不能反推原始 UUID 或物理关闭。需要时由当前绑定者在真实浏览器流程确认确切连接；确认不授目标准入。
4. Velocity 负责初始选择和原生转服，插件在原生重写之后对最终端点调用 `POST /api/v1/gateway/connections/{id}/admissions`。把决定绑定至所有者、最终端点及其当前版本、序号及期限；不复用过期或已取代的 ALLOW，不采用迟到结果，不另造 Join Pass。正常业务拒绝可为 HTTP 200 且 `decision: DENY`；需与传输失败区分。
5. 用有界鉴权 HTTP 长轮询获取持久命令，不是 SSE。精确关联原生所有者、连接、版本，只走声明的执行通道（有条件服管 END 是独立通道）。使用对应领取、回执和原生关闭日志恢复，不得为未观察到的关闭提交物理证明。可选来源上报须证明来源且有获准配置；地址不证明身份或权限。
6. 若后端启用了 [Minecraft 活动统计](../../../specs/zh-CN/minecraft-gateway/activity-contract.md)，用原网关凭据协商独立 HTTP 心跳。插件无需新增配置键；后端未开启或上报失败不阻塞游戏流程。不要把等待区、仅获准而未到达的连接或断点之后的时间申报为有效游玩。

**成功：** 合格配置在当前授权后使客户端实际进入确切目标；以后转服被拒时保留原已建立的健康游戏连接。物理关闭必须有匹配的原生事实，不能用 HTTP 响应、接受、排队或逻辑 END 替代。

**失败时：** 缺证据就保留待处理或未知。LASLOG 不可用时保留已建立的健康连接，拒绝依赖当前权限的新入服与转服，恢复后按确切所有者对账；故障期间不承诺有限时长内的物理结果。原版适配要求受控插件组合和直连拓扑；Paper 端 Via 不改变入口证据。原版不启用服管限定范围 END 和来源上报，见[原版配置](../gateway/register-and-bind.md)。历史原生候选结论不转用于原版、其他协议、生产转发或真人验收。

## 相关契约

- [确切机器路由](../../../specs/api/controller-routes-v71.json)、[服务凭据](../../../specs/zh-CN/minecraft-gateway/gateway-service-credentials-contract.md)、[端点库存及绑定](../../../specs/zh-CN/minecraft-gateway/gateway-endpoints-contract.md)
- [尝试及连接协议](../../../specs/zh-CN/minecraft-gateway/login-attempt-connection-contract.md#3-真实service-wire)、[重试窗口](../../../specs/zh-CN/minecraft-gateway/legacy-retry-window-contract.md)、[浏览器确认](../../../specs/zh-CN/minecraft-gateway/minecraft-browser-confirmation-contract.md)、[直接准入](../../../specs/zh-CN/minecraft-gateway/direct-minecraft-admission-contract.md)
- [执行命令](../../../specs/zh-CN/minecraft-gateway/gateway-execution-command-contract.md)、[限定范围 END](../../../specs/zh-CN/minecraft-gateway/scoped-connection-end-contract.md)、[原生关闭](../../../specs/zh-CN/minecraft-gateway/native-closure-recovery-contract.md)、[来源上报](../../../specs/zh-CN/minecraft-gateway/minecraft-network-source-contract.md)、[入口及提供者](../../../specs/zh-CN/minecraft-gateway/configured-plugin-entry-contract.md)、[失联政策](../../../specs/zh-CN/adr/0037-preserve-established-gameplay-during-laslog-outages.md)
