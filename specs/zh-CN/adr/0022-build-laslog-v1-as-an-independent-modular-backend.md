# ADR-0022：以独立的分模块后端建设 V1

- 决定日期：2026-10-01
- 状态：已接受。具体分发方式以[后端构建指南](../../../back-end/laslog-server/README.md)为准。

## 背景

旧版 LASLOG 的两个 Java 17 应用分别维护密码和业务存储。直接改造会同时涉及身份拆分、框架升级、旧数据迁移和权限兼容。新版选择由独立的 LAS SSO 负责账号，LASLOG 负责业务权限。

## 决定

- 新建 Java 21、Spring Boot、PostgreSQL 和 Flyway 工程，旧实现归档，不迁移旧版 LASLOG 业务数据。不得导入旧凭据或权限，也不据此删除游戏存档。
- BFF、业务领域和网关 API 位于同一应用。按职责划分源码与依赖，不要求每个领域各起一个进程或各建一个 Gradle 工程。独立的非 Web 主机工具不携带 BFF 和 SSO Starter。
- LASLOG 消费经核验的固定 SDK 制品，不从正在变化的相邻 SSO 源码替换依赖。[Nuxt 静态站点](0026-use-nuxt-static-spa-with-spring-bff.md)通过同源边缘访问后端，保留 `/api` 和协议路径。

## 影响

单进程允许业务变更、审计和必要通知意图在同一数据库事务提交。它不能使跨网络的投递或游戏执行变成同一事务。私有附件、独立删除台账和受保护的主机操作仍有各自的恢复与验收要求。

[系统架构](../engineering/v1-technical-implementation.md) · [模块与测试目录](../../../docs/zh-CN/development/README.md) · [历史验证](../implementation/README.md)
