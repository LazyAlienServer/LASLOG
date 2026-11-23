# V71 HTTP 契约

[English](../../api/README.md) · [领域规范](../README.md) · [浏览器接入指南](../../../docs/zh-CN/integration/browser-api.md) · [网关接入指南](../../../docs/zh-CN/integration/gateway-api.md)

| 契约 | 覆盖范围 |
| --- | --- |
| [OpenAPI 3.1](../../api/openapi-v71.json) | 浏览器 JSON 和私有头像上传、读取，不是运行时公开端点。 |
| [完整路由索引](../../api/controller-routes-v71.json) | 源码声明的方法、路径、处理器、调用方和传输类型，含表单、流、机器和内部协议。 |
| [通用 API 约定](common-api-contract.md) | 响应结构、错误、授权、并发及执行状态。 |

存在路由不等于有权限、已启用配置、已交付页面或通过部署与原生提供者验收。具体行为以各领域契约为准，接入步骤见指南。索引不列框架隐式方法、被拒绝的框架端点和 SPA 页面。
