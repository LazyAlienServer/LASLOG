# LASLOG 规范

操作步骤见[使用指南](../docs/README.md)和[当前源码的社区入口](../docs/community-workspace.md)。这里说明产品规则与接口约束；以[中文领域规范](zh-CN/README.md)为准。页面、路由和局部实测不能代替随包版本或目标环境验收。

| 要确认的问题 | 对应资料 |
| --- | --- |
| 有哪些能力，谁可以使用？ | [V1 范围](zh-CN/engineering/v1-scope.md) · [权限矩阵](zh-CN/platform/permission-matrix.md) |
| 请求要发到哪里，如何处理响应？ | [HTTP API 与路由](zh-CN/api/README.md) · [浏览器登录协议](zh-CN/web-security/bff-runtime-contract.md) |
| 登录能保持多久，何时会失效？ | [独立会话](zh-CN/web-security/independent-browser-session-contract.md) · [English](browser-session.md) |
| 等候、转服和断线如何计时？ | [Minecraft 活动统计](zh-CN/minecraft-gateway/activity-contract.md) · [English](activity-contract.md) |
| 平台管理员能在线查阅哪些状态和日志？ | [运行状态与普通审计在线查询](zh-CN/platform/admin-operations-contract.md) · [English](admin-operations.md) |
| 哪个组件负责，为什么这样做？ | [系统架构](zh-CN/engineering/v1-technical-implementation.md) · [架构决策](zh-CN/adr/README.md) |
| 后端如何分工和验收？ | [领域边界与验收](zh-CN/engineering/backend-boundaries.md) · [English](backend-boundaries.md) |
| 重建分哪些批次，如何判断完成？ | [交付依赖与验收计划](zh-CN/engineering/community-delivery.md) · [English](community-delivery.md) |

[历史实现和验收记录](zh-CN/implementation/README.md)保留当时的范围和限制，不作为当前环境的配置指南。
