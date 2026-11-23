# LASLOG 架构

[English](../../engineering/v1-technical-implementation.md) · [产品文档](../../../docs/zh-CN/README.md) · [架构决策](../adr/README.md)

LASLOG V1 是独立的模块化 Java 应用及一个 Nuxt 静态 SPA；不替代 LAS SSO，也不在 Velocity 内处理业务授权。本页说明源码边界，并非部署或迁移计划。

```mermaid
flowchart LR
    Browser[浏览器] --> Edge[同源 HTTPS 边缘]
    Edge --> Web[Nuxt 静态文件]
    Edge --> App[LASLOG：Spring BFF 和业务 API]
    Browser --> SSO[独立 LAS SSO]
    App <-->|OIDC 与服务准入查询| SSO
    App --> Db[(业务 PostgreSQL / Flyway)]
    App --> Store[(私有附件卷)]
    App --> Ledger[(独立抑制台账库)]
    Player[玩家] --> VC[Velocity 和 LASVCPlugin]
    VC -->|独立认证的机器 API| App
    VC --> Wait[受限等待]
    VC --> Game[受管游戏后端]
```

| 边界 | 职责 |
| --- | --- |
| LAS SSO | 凭据、认证、密码证据及权威账号状态；人类主体的稳定键是已验证的 `(issuer, sub)`，不是用户名或 Minecraft UUID。 |
| 浏览器及 [BFF](../web-security/bff-runtime-contract.md) | 同源静态网站与机密 Spring 运行时。SDK Token 留在服务端；OIDC 跳转、回调及签名后通道退出由 BFF 处理，不进入 SPA 兜底。重启结束旧本地登录；高风险命令使用发起登录内 15 分钟密码证据，V1 不加 MFA，也不自动重放命令。 |
| LASLOG 业务服务 | 负责入站、业务权限、审计、项目、内容和游戏准入决定。未声明路由默认拒绝；会话、SSO 角色或权限解释不是授权。写入由所属服务检查当前权限、版本、时限及事务效果。 |
| [持久化](persistence-contract.md) | PostgreSQL、不可改写的已应用 Flyway 迁移、普通 MyBatis 显式 SQL（保留既有专用 JDBC）。由所属事务协调共享状态；[作品](../collaboration/work-management.md)和其他内容拥有各自版本和存储契约。 |
| LASVCPlugin 和[网关](../../../docs/zh-CN/integration/gateway-api.md) | 单一 Velocity 入口负责原生生命周期和确切目标执行。客户端 UUID 提示只分流，不证明身份。连接确认后逐目标重新判断，无独立 Join Pass。LASLOG 失联保留既有健康游戏连接，拒绝依赖当前权限的新入服及转服。 |
| [运维及恢复](../../../docs/zh-CN/operations/recovery.md) | 私有存储单写入者、配对业务库和完整私有卷、独立管理的抑制台账。旧备份不能证明最新性。主机初始化／恢复工具独立且非 Web，并非第二个网站。 |

制品与配置见[后端指南](../../../back-end/laslog-server/README.md)和[前端指南](../../../front-end/README.md)；业务及接口见 [V1 范围](v1-scope.md)、[权限矩阵](../platform/permission-matrix.md)和 [V71 API](../../api/README.md)。
