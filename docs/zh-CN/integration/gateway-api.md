# 接入 Minecraft 网关

配置现有插件请看[登记并绑定网关](../gateway/register-and-bind.md)。下面给维护代理适配器的开发者。**代理向 LASLOG 站点发请求，不向 SSO 发请求。** 站点再自行确认账号和业务资格。示例值均为虚构。

## 取得凭据并上报端点

1. 由平台管理员在 LASLOG 登记网关，将仅首次交付的凭据保存在代理的受保护运行环境中。机器请求使用 `Authorization: Bearer <当前网关凭据>`，不用用户 Cookie、CSRF 或 SSO 令牌。更换后旧密钥立即失效；不要将原文放进源码、网页、日志或诊断导出。
2. `GET /api/v1/gateway/endpoints` 读取 `data.revision` 和 `data.endpoints`。从 Velocity 获取当前全部游戏端点，排除专用等待服。以下假定当前清单版本为 `"3"`，唯一游戏端点为 `survival`：

```http
PUT /api/v1/gateway/endpoints HTTP/1.1
Host: log.example.org
Authorization: Bearer <当前网关凭据>
Content-Type: application/json

{"expectedRevision":"3","endpoints":[{"serverName":"survival","address":"game.example.org","port":25565}]}
```

3. 这是**完整清单**，不是增量；遗漏的端点会标为不在场。`412` 时重新获取清单并与当前代理状态核对。网关不能提交绑定。管理员在网站将上报端点绑定到启用的业务服务器后，代理重新读取，例如：

```json GET /api/v1/gateway/endpoints 200
{
  "requestId": "019b2465-1600-7000-8000-000000000021",
  "data": {
    "revision": "5",
    "endpoints": [{
      "endpointId": "019b2465-1600-7000-8000-000000000022",
      "serverName": "survival", "address": "game.example.org", "port": 25565,
      "present": true, "revision": "2", "serverId": "019b2465-1600-7000-8000-000000000004"
    }]
  }
}
```

`present` 不是在线探测。未绑定、已移除或版本已变化时不能凭旧数据放行。更新清单用外层 `revision`，判断转服用目标行的 `revision`。

## 确认连接并请求准入

在同一物理连接上，用原始握手和完整 Login Start [登记尝试、报告原生结果、登记连接](../../../specs/zh-CN/minecraft-gateway/login-attempt-connection-contract.md#3-真实service-wire)。原包确实未带 UUID 时才按名字分流；携带的 UUID 也不是正版认证证明。不要从转换后协议、最终 profile 或 IP 反推原始身份。需要浏览器确认时，由当前绑定者确认该次连接，不能据此直接放行。

Velocity 选服及其他插件改写结束后，检查**最终目标**。将下例的 `{id}` 换成 LASLOG 签发的连接 ID，不用插件本地跟踪号。每次新转服使用新的 `transferId`，同一连接的 `transferSequence` 递增；唯一一个 `Idempotency-Key` 必须和 `transferId` 相同。

```http
POST /api/v1/gateway/connections/{id}/admissions HTTP/1.1
Host: log.example.org
Authorization: Bearer <当前网关凭据>
Content-Type: application/json
Idempotency-Key: 019b2465-1600-7000-8000-000000000024

{"transferId":"019b2465-1600-7000-8000-000000000024","transferSequence":2,"targetServerName":"survival","endpointRevision":"2"}
```

HTTP `200` 只说明判定已返回。例如，目标服封禁会得到下列结果（节选）：

```json POST /api/v1/gateway/connections/{id}/admissions 200
{"data":{"decision":"DENY","reasonCode":"SERVER_BANNED","targetServerName":"survival","endpointRevision":"2","transferSequence":2}}
```

- `DENY`：拒绝本次目标。玩家已在健康的 A 服，切换 B 服被拒或无法判定时，不要断开 A。
- `ALLOW`：仍须核对所属网关、物理连接、请求 ID 与序号、最终端点与版本、解析出的业务服务器、执行版本及有效期。已断开、被新请求取代、过期或迟到的决定不能应用。重放不延长有效期，不能改目标；不另发通行令牌。原生到达才证明实际进入。
- 非 200 或超时：检查凭据、绑定、请求格式、版本或依赖状态。拒绝需要新判定的入服和转服，保留原健康连接。恢复后按真实归属对账，不把超时当成物理断开。

## 运行与恢复

通过带鉴权的有界 HTTP 长轮询领取执行命令，不是 SSE。按原生所有者、连接、版本匹配领取和回执。使用受保护的关闭日志恢复；没有观察到物理关闭就保留未知或待处理，不能把逻辑结束、接受命令或超时当作关闭证据。见[连接处置](../gateway/manage-game-connections.md)。

原版 Velocity 要求受控插件组合及直连拓扑，不支持限定范围的服管 END 和来源上报。Paper 侧 Via 不会改变入口证据。历史原生提供者实验不证明其他协议或生产转发可用。

[活动统计](../../../specs/zh-CN/minecraft-gateway/activity-contract.md)由后端选择开启，使用原凭据和独立 HTTP 心跳。上报失败不阻塞游戏。等待区、未到达和观测中断后的时段不计入有效游玩。

## 相关契约

- [全部机器路由](../../../specs/api/controller-routes.json)（`channel: machine`）· [凭据](../../../specs/zh-CN/minecraft-gateway/gateway-service-credentials-contract.md) · [当前端点格式与准入](../../../specs/zh-CN/minecraft-gateway/gateway-endpoints-contract.md)。旧协议仅传 `targetServerId` 的请求不适用于已启用端点清单的网关。
- [重试窗口](../../../specs/zh-CN/minecraft-gateway/legacy-retry-window-contract.md) · [浏览器确认](../../../specs/zh-CN/minecraft-gateway/minecraft-browser-confirmation-contract.md) · [策略和期限](../../../specs/zh-CN/minecraft-gateway/direct-minecraft-admission-contract.md)
- [执行命令](../../../specs/zh-CN/minecraft-gateway/gateway-execution-command-contract.md) · [限定范围 END](../../../specs/zh-CN/minecraft-gateway/scoped-connection-end-contract.md) · [原生关闭](../../../specs/zh-CN/minecraft-gateway/native-closure-recovery-contract.md) · [来源上报](../../../specs/zh-CN/minecraft-gateway/minecraft-network-source-contract.md) · [提供者](../../../specs/zh-CN/minecraft-gateway/configured-plugin-entry-contract.md) · [失联政策](../../../specs/zh-CN/adr/0037-preserve-established-gameplay-during-laslog-outages.md)
