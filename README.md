# LASLOG

LASLOG 管理社区成员、项目协作和 Minecraft 服务器访问。LAS SSO 验证账号，LASLOG 决定社区权限。**已有站点的成员不用安装软件**，请从站点的「入站与邀请」开始。

## 搭建站点

先按版本选择安装说明，不要跨版本混用配置或把网页与后端分开升级。

| 手上的版本 | 从这里开始 |
| --- | --- |
| **已发布 `0.1.0-rc.1`** | 从 [GitHub 预发布页](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.1.0-rc.1)下载 `laslog-0.1.0-rc.1.zip` 和同名 `.sha256`，不要下载源码压缩包。按 [RC1 发行说明](docs/releases/0.1.0-rc.1.md)校验包内外摘要，并使用该版本的模板与安装手册。 |
| **当前源码 `0.1.0-rc.2`（本地候选，未发布）** | 先读 [RC2 候选说明](docs/releases/0.1.0-rc.2.md)与[部署运行手册](docs/zh-CN/operations/runbook.md)。升级时先读[独立浏览器会话与 RC1 配置迁移](docs/zh-CN/operations/independent-browser-sessions.md)，不要用当前模板启动已发布的 RC1。 |

两版均需要 Java 21、PostgreSQL 18.4、独立的 [LAS SSO 0.1.0-rc.3](https://github.com/LazyAlienServer/LASSO/releases/tag/v0.1.0-rc.3) 和站点 HTTPS 入口。部署发行 ZIP 时使用同包的静态网页与 Java 应用（已内置登录 SDK），无需 Node 或 Gradle。只建网站无需安装插件；接入游戏再[登记网关并绑定服务器](docs/zh-CN/gateway/register-and-bind.md)。已发布的 LASVCPlugin `1.1.0-rc.1` 仍可配对；`1.1.0-rc.2` 为开发中的候选。已有站点先核对升级和[恢复条件](docs/zh-CN/operations/recovery.md)，不要重复初始化。

预发布和本地候选均不代表生产放行。[当前配置参考](docs/zh-CN/operations/configuration.md) · [版本变化](CHANGELOG.md) · [English](docs/README.md#english-references)

## 使用与管理

| 要做的事 | 操作指南 |
| --- | --- |
| 第一次加入 | [兑换邀请并完善资料](docs/zh-CN/getting-started/join-laslog.md) · [账号与登录](docs/zh-CN/account/security-and-minecraft.md) |
| 玩 Minecraft | [申请白名单或续期](docs/zh-CN/servers/player-access.md) · [在线人数和游玩时长](docs/zh-CN/servers/minecraft-activity.md) |
| 项目协作 | [创建和管理项目](docs/zh-CN/collaboration/manage-projects.md) · [网页与 API 的区别](docs/zh-CN/collaboration/use-collaboration.md) |
| 管理社区 | [邀请与平台权限](docs/zh-CN/administration/platform-governance.md) · [服务器访问审核](docs/zh-CN/servers/manage-servers.md) |
| 排查故障 | [启动与就绪](docs/zh-CN/operations/runbook.md#排查就绪状态和时钟故障) · [监控与告警](docs/zh-CN/operations/monitoring.md) |

## 参与开发

修改源码先看[版本与任务范围](ROADMAP.md)，再按[开发指南](docs/zh-CN/development/README.md)选择模块和回归检查。开发线是 `develop`，不是仓库默认的 `main`。复现已发布版本请检出对应标签。

[全部指南](docs/README.md) · [业务规范与架构决策](specs/README.md) · [术语](CONTEXT.md) · [旧实现说明](backup/README.md) · [许可证](LICENSE)
