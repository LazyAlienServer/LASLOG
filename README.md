# LASLOG

LASLOG 管理社区成员、Minecraft 服务器访问和项目协作。LAS SSO 负责验证账号；加入哪个社区、能访问哪台服务器、能管理哪个项目，由 LASLOG 判断。

## 我想做什么？

| 角色 | 从这里开始 |
| --- | --- |
| 新成员或访客 | [兑换邀请并完善资料](docs/zh-CN/getting-started/join-laslog.md) · [管理账号和登录](docs/zh-CN/account/security-and-minecraft.md) |
| 玩家 | [申请白名单或续期](docs/zh-CN/servers/player-access.md) · [查看在线人数和游玩时长](docs/zh-CN/servers/minecraft-activity.md) |
| 协作者 | [加入或创建项目](docs/zh-CN/collaboration/manage-projects.md) · [哪些协作功能可以在网页使用](docs/zh-CN/collaboration/use-collaboration.md) |
| 管理员 | [审核服务器访问](docs/zh-CN/servers/manage-servers.md) · [管理平台权限](docs/zh-CN/administration/platform-governance.md) |
| 运维人员 | [配置站点](docs/zh-CN/operations/runbook.md) · [接入网关](docs/zh-CN/gateway/register-and-bind.md) · [备份与恢复](docs/zh-CN/operations/recovery.md) |
| 开发者 | [代码与测试怎么组织](docs/zh-CN/development/README.md) · [系统架构](specs/zh-CN/engineering/v1-technical-implementation.md) · [HTTP API](specs/zh-CN/api/README.md) |

## 运行一个站点

1. 按[后端指南](back-end/laslog-server/README.md)准备 Java 21、PostgreSQL 和固定版本的 SSO SDK。使用可执行应用 JAR；浏览器登录服务（BFF）已包含在内。主机维护工具不是网站。
2. 按[运维手册](docs/zh-CN/operations/runbook.md)登记 SSO 客户端，配置数据库、私有存储、删除台账和需要开放的功能。启用 BFF 只使用 [C2 独立登录](docs/zh-CN/operations/independent-browser-sessions.md)，必须配置匹配的正式撤销流。构建成功不会自动开放业务接口。
3. 按[网页端指南](front-end/README.md)生成 Nuxt 静态文件。让同一 HTTPS 站点把 API 和登录回调交给后端处理。Minecraft 服务器另需配置 LASVCPlugin。

[全部指南](docs/README.md) · [业务规范与架构决策](specs/README.md) · [术语](CONTEXT.md) · [旧实现说明](backup/README.md) · [许可证](LICENSE)
