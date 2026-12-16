# HTTP 契约与路由

[领域规范](../README.md) · [浏览器接入指南](../../../docs/zh-CN/integration/browser-api.md) · [网关接入指南](../../../docs/zh-CN/integration/gateway-api.md)

| 契约 | 覆盖范围 |
| --- | --- |
| [OpenAPI 3.1](../../api/openapi-v71.json) | 浏览器 JSON 和私有头像上传、读取，不是运行时公开端点。 |
| [完整路由索引](../../api/controller-routes-v71.json) | 源码声明的方法、路径、处理器、调用方和传输类型，含表单、流、机器和内部协议。 |
| [通用 API 约定](common-api-contract.md) | 响应结构、错误、授权、并发及执行状态。 |

文件名中的 `v71` 是路由清单标识，不是产品发布版本或迁移上限。 人员资料与邀请接口的早期变更见 [0.1.0-c2.4 发布记录](../../../docs/releases/0.1.0-c2.4.md)。人员资料通过 `/api/v1/people`、`/api/v1/admin/people` 与 `/api/v1/profiles/{selector}` 对外；`selector` 是本地 UUID 或当前 `@handle`。头像路由仍使用 UUID，资源路径只读关联缩略图。兑换不接受 `qq`；本人初始化、原兑换回执及变更后服务器同意各有独立路径。

[Minecraft 活动](../minecraft-gateway/activity-contract.md)新增四条浏览器只读 API 和两条可选网关上报路由。网关使用机器 Bearer，仅列入路由索引；浏览器 API 仍须当前登录、资料初始化及相应作用域。在线不是白名单资格。

存在路由不等于有权限、已启用配置、已交付页面或通过部署与原生提供者验收。具体行为以各领域契约为准，接入步骤见指南。索引不列框架隐式方法、被拒绝的框架端点和 SPA 页面。
