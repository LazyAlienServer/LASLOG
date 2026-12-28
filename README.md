# LASLOG

LASLOG 管理社区成员、项目协作和 Minecraft 服务器访问。LAS SSO 验证账号，LASLOG 决定社区权限。**已有站点的成员不用安装软件**，请从站点的「入站与邀请」开始。

## 搭建站点

- **最新已发布：**[LASLOG 0.1.0-rc.4](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.1.0-rc.4)（预发布）。安装或更新请使用 [0.1.0-rc.4 同版建站与升级手册](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/releases/0.1.0-rc.4.md)；网页和后端必须同包使用。
- **当前候选：**[0.2.0-rc.1 候选指南 / Candidate guide](docs/releases/0.2.0-rc.1.md)，尚未发布。新增[社区工作台与内容功能](docs/zh-CN/community-workspace.md)；从已发布 `0.1.0-rc.4` V88 必须隔离停写、分段升级，不能靠启动新版跳过复核。
- **运行环境：**Linux、Java 21、PostgreSQL 18.4、HTTPS 与 [LAS SSO 0.1.0-rc.3](https://github.com/LazyAlienServer/LASSO/releases/tag/v0.1.0-rc.3)。安装包内置 SDK，无需 Node 或 Gradle。Minecraft 可选，仍使用 [LASVCPlugin 1.1.0-rc.2 stock](https://github.com/LazyAlienServer/LASVCPlugin/releases/tag/v1.1.0-rc.2)。

候选或预发布不代表生产放行。[版本索引](docs/README.md) · [版本变化](CHANGELOG.md) · [English](docs/README.md#english-references)

## 使用与管理

| 要做的事 | 操作指南 |
| --- | --- |
| 第一次加入 | [兑换邀请并完善资料](docs/zh-CN/getting-started/join-laslog.md) · [账号与登录](docs/zh-CN/account/security-and-minecraft.md) |
| 玩 Minecraft | [申请白名单或续期](docs/zh-CN/servers/player-access.md) · [在线人数和游玩时长](docs/zh-CN/servers/minecraft-activity.md) |
| 项目协作 | [创建和管理项目](docs/zh-CN/collaboration/manage-projects.md) · [网页与 API 的区别](docs/zh-CN/collaboration/use-collaboration.md) |
| 管理社区 | [邀请与平台权限](docs/zh-CN/administration/platform-governance.md) · [服务器访问审核](docs/zh-CN/servers/manage-servers.md) |
| 排查故障 | [启动与就绪](docs/zh-CN/operations/runbook.md#排查就绪状态和时钟故障) · [监控与告警](docs/zh-CN/operations/monitoring.md) |

## 参与开发

按[开发指南](docs/zh-CN/development/README.md)选择前端、后端或联调。开发线是 `develop`，不是仓库默认的 `main`。复现已发布版本请检出对应标签。

[API 与调用示例](specs/zh-CN/api/README.md) · [贡献指南](CONTRIBUTING.md) · [版本与任务范围](ROADMAP.md)

[全部指南](docs/README.md) · [业务规范与架构决策](specs/README.md) · [术语](CONTEXT.md) · [旧实现说明](backup/README.md) · [许可证](LICENSE)
