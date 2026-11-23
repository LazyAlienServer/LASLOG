# 管理游戏连接

[English](../../gateway/manage-game-connections.md)

使用当前 LAS LOG 登录及准确的连接引用、网关或服务器范围。连接既不是 Minecraft 身份绑定，也不是浏览器或 SSO 会话。结束连接不等于封禁、白名单变更、释放身份或退出登录。玩家确认及身份绑定见[账号安全与 Minecraft](../account/security-and-minecraft.md)。

## 先用可见的检查工具

平台管理员可在**执行与运行状态**（`/admin/operations`）选择已知主体或网关，也可在 `/admin/gateways` 查看指定网关的执行状态；成员治理变更也可能显示执行状态。这些面板用于检查执行，不是通用连接目录或手动 END 表单。

分开读取业务结果及游戏执行状态。请求已受理、数据库已记 `END`、命令已排队或状态为待处理／未知，都不能证明物理断开。应找同一连接已接受的精确原生关闭观察；若要确认是某项操作造成的，还须核对相应的执行结果。观察缺失或陈旧时按[运维手册](../operations/runbook.md)调查，不要把不确定性变成又一次断开请求。

## 通过 API 读取或结束确切连接

本人可在 `/me/access` 读取自己的历史；有权服管可在 `/manage/servers` 选中并明确检查确切服务器后，打开**连接记录**。分页、详情及物理证据为只读，既往允许转移不证明实际到达或仍在线。手动 END、平台全局连接列表和来源调查仍须通过 API。使用所属接口，不用服务凭据或其他角色接口替代。

| 谁 | 从哪里开始 | 边界 |
| --- | --- | --- |
| 参与者 | `GET /api/v1/me/minecraft/connections`；读取具体连接详情，通过其 `/end` 操作结束本人连接。 | 限本人连接。查询操作状态，不要据此推断浏览器退出或身份释放。 |
| 平台管理员 | `GET /api/v1/platform/gateways/{gateway}/minecraft/connections`；在指定网关下检查确切连接，再使用其 `/end`。 | 网关范围不同于单服务器范围。依要求提供当前权限、同次登录的近期密码、原因及确认。 |
| 有权的服务器管理者 | `GET /api/v1/servers/{server}/connections`；执行有条件 END 时先读 `.../{connection}/end-inspection`，再向 `.../{connection}/end` 提交 `expectedRevision`、`inspectionRef`、`confirmed:true` 和原因。 | `server.session.end` 是独立的可选流程：后端启用 `laslog.gateway.scoped-end.enabled`，匹配插件启用 `LASLOG_SCOPED_END_ENABLED=true`，且发起操作的同次登录在 15 分钟内验证密码。仅当执行时确切连接仍处于同一次已核实的到服状态才可动作；检查结果不证明实际位置。 |

按接口要求提供当前版本、CSRF／Origin 保护、确认和幂等键。响应丢失时查询原操作或受支持的原键状态；检查过期或目标变化时重新读取并判断。范围 END 的 `PENDING` 和 `CLAIMED` 不是断开；`NO_ACTION` 表示未动作，`UNCERTAIN` 不是成功，`EXECUTED` 并有匹配的已接受关闭事实才是正面结果。禁用或旧版消费者不会回退为全局 END。

## 可选网络来源证据

没有来源查询表单或本人来源接口。上报默认关闭，依赖插件与后端显式匹配的配置及确切尝试来源；不授予身份、权限，也不证明位置。具备当前读取权限的服务器管理者可通过 `GET /api/v1/servers/{server}/connections/{connection}/source` 查询确切准入关联，仅返回掩码网络及安全的来源、时限字段。平台调查使用 `POST /api/v1/platform/minecraft/connections/{connection}/source-investigations`，须具备当前调查权限、同次登录 15 分钟内密码验证、明确原因及确认，披露前还须审计。完整来源自原尝试起 30 天到期，迟报不会延期。没有全局搜索／导出，也不会回退到同名身份。证据缺失不等于准入失败，也不能据此扩大范围。隔离环境的 DIRECT 证据不认证生产转发拓扑。

## 相关契约

- [人工连接读取](../../../specs/zh-CN/minecraft-gateway/human-connections-contract.md)
- [本人 END](../../../specs/zh-CN/minecraft-gateway/own-minecraft-connection-end-contract.md)、[平台 END](../../../specs/zh-CN/minecraft-gateway/platform-connection-end-contract.md)及[限定范围 END](../../../specs/zh-CN/minecraft-gateway/scoped-connection-end-contract.md)
- [执行和原生关闭](../../../specs/zh-CN/minecraft-gateway/gateway-execution-command-contract.md)及[网络来源证据](../../../specs/zh-CN/minecraft-gateway/minecraft-network-source-contract.md)
