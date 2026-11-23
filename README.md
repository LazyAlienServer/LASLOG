# LAS LOG

LAS LOG 是一个依托 SSO 确认身份的平台，提供成员管理、Minecraft 准入管理、项目协作、作品、公告和投票。

- [使用指南](docs/README.md)、[契约规范](specs/README.md)、[领域术语](CONTEXT.md)和[架构决策](specs/zh-CN/adr/README.md)。
- [后端配置与验证](back-end/laslog-server/README.md)：Java 21、PostgreSQL、Flyway 及单个 Spring 应用内的 BFF；主机维护工具单独打包，不是 Web 服务。
- [前端配置与部署](front-end/README.md)：Nuxt 静态单页应用及其同源 BFF 通信。
- [V71 后端 API](specs/zh-CN/api/README.md)及[运维手册](docs/zh-CN/operations/runbook.md)。

LAS SSO 和 LASVCPlugin 由各自负责人独立维护。启用功能须明确配置应用、身份服务和基础设施；本地源码或静态 API 契约不能证明已部署或与特定提供者兼容。[旧实现](backup/README.md)仅供参考，无需迁移旧版 LASLOG 业务数据。

[许可证](LICENSE)
