# 管理游戏连接

使用当前 LAS LOG 登录及准确的连接引用、网关或服务器范围。连接既不是 Minecraft 身份绑定，也不是浏览器或 SSO 会话。结束连接不等于封禁、白名单变更、释放身份或退出登录。玩家确认及身份绑定见[账号安全与 Minecraft](../account/security-and-minecraft.md)。

## 先用可见的检查工具

- **玩家：**在「会话与安全」（`/me/security`）的「本人游戏身份」里读取本人 Minecraft 记录，打开确切连接详情。可明确结束这条连接，不要求额外密码。「我的访问资格与连接记录」仍可只读查看。
- **服务器管理员：**在「服务器管理」（`/manage/servers`）选择目标服务器并读取详情，再打开「连接记录」。启用且获准时，可检查并明确提交本服条件断开；必须填写原因并完成同次登录的近期密码验证。
- **平台管理员：**在「网关管理」（`/admin/gateways`）选择网关，打开「游戏连接」读取记录；针对确切连接，填写原因、近期密码验证后明确提交断开。网关累计执行状态仍可在该网关或「执行与运行状态」中查询。

## 什么是客户端断线回执？

这里指网关已观察到该 Minecraft 连接实际关闭，且 LASLOG 接受了与原网关及该连接相匹配的原生关闭证据。它不是玩家在客户端点确认，也不是服务端发出踢出请求后的 HTTP 成功响应。

业务结果、执行状态和物理断开要分开看：请求已受理、数据库已记 `END`、命令已排队或已收到，都不能证明断开。匹配的 `PHYSICAL_CLOSED` 表示 LASLOG 已接受确切关闭证据；`UNKNOWN` 表示尚无确认，不表示仍在线；`NOT_REQUIRED` 表示无须执行物理关闭，不是观察到断开。关闭证据只能证明这条连接已关闭，不能单独说明是谁或哪次操作导致关闭。缺少证据时按[运维手册](../operations/runbook.md)调查，不要盲目再发断开请求。

## 通过 API 读取或结束确切连接

网页版使用下列对应角色的接口，不会改用网关服务凭据或其他角色接口。现有列表只返回已确认归属或已记录结束的保留记录；本页状态筛选不查其他页。不提供实时连接、当前服务器状态、全局查询或按 IP 查找。

| 谁 | 从哪里开始 | 边界 |
| --- | --- | --- |
| 参与者 | `GET /api/v1/me/minecraft/connections`；读取具体连接详情，通过其 `/end` 操作结束本人连接。 | 限本人连接。查询操作状态，不要据此推断浏览器退出或身份释放。 |
| 平台管理员 | `GET /api/v1/platform/gateways/{gateway}/minecraft/connections`；在指定网关下检查确切连接，再使用其 `/end`。 | 网关范围不同于单服务器范围。依要求提供当前权限、同次登录的近期密码、原因及确认。 |
| 有权的服务器管理者 | `GET /api/v1/servers/{server}/connections`；执行有条件 END 时先读 `.../{connection}/end-inspection`，再向 `.../{connection}/end` 提交 `expectedRevision`、`inspectionRef`、`confirmed:true` 和原因。 | `server.session.end` 是独立的可选流程：后端启用 `laslog.gateway.scoped-end.enabled`，匹配插件启用 `LASLOG_SCOPED_END_ENABLED=true`，且发起操作的同次登录在 15 分钟内验证密码。仅当执行时确切连接仍处于同一次已核实的到服状态才可动作；检查结果不证明实际位置。 |

按接口要求提供当前版本、CSRF／Origin 保护、确认和幂等键。响应丢失时可查询本次操作键；未知结果不会自动重发。仅待执行时，网页在 3 秒后开始查询，之后每 3 秒一次、最多 30 秒，不并行。状态不再待执行、页面隐藏、离开视图或授权变化后停止；可明确手动查询。范围 END 的 `PENDING` 和 `CLAIMED` 不是断开；`NO_ACTION` 表示未动作，`UNCERTAIN` 不是成功。只有该服管操作确实完成断开、取得匹配且已接受的关闭证据，并得到该操作的 `EXECUTED` 结果，才能归因给它。玩家自然断开或全局操作先关时，已有的 `PHYSICAL_CLOSED` 不会让服管操作变成成功。禁用或旧版消费者不会回退为全局 END。

## 可选网络来源证据

上报默认关闭，依赖插件与后端显式匹配的配置及确切尝试来源；不授予身份、权限，也不证明位置。具备当前读取权限的服管在连接详情中点「读取脱敏网络来源」，通过 `GET /api/v1/servers/{server}/connections/{connection}/source` 查询确切准入关联，仅返回掩码网络及来源、时限。平台管理员在具体网关连接详情中另行发起「调查完整网络来源」，通过 `POST /api/v1/platform/minecraft/connections/{connection}/source-investigations` 提交；须有独立调查权限、同次登录 15 分钟内密码验证、明确原因和确认，披露前还须审计。完整来源自原尝试起 30 天到期，不随迟报延期。没有本人来源接口、全局搜索、导出或浏览器持久化，离开页面或隐藏标签页即清除显示。证据缺失不等于准入失败，也不能据此扩大范围。不要在原版 `direct` 拓扑启用服管限定断开及来源上报。

## 相关契约

- [人工连接读取](../../../specs/zh-CN/minecraft-gateway/human-connections-contract.md)
- [本人 END](../../../specs/zh-CN/minecraft-gateway/own-minecraft-connection-end-contract.md)、[平台 END](../../../specs/zh-CN/minecraft-gateway/platform-connection-end-contract.md)及[限定范围 END](../../../specs/zh-CN/minecraft-gateway/scoped-connection-end-contract.md)
- [执行命令](../../../specs/zh-CN/minecraft-gateway/gateway-execution-command-contract.md)、[原生关闭证据](../../../specs/zh-CN/minecraft-gateway/native-closure-recovery-contract.md)及[网络来源证据](../../../specs/zh-CN/minecraft-gateway/minecraft-network-source-contract.md)
