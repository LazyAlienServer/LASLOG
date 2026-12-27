# LASLOG 使用指南

已有站点？从站点提供的 LASLOG 地址打开网页，[用邀请加入](getting-started/join-laslog.md)，不用安装软件。搭建最新已发布版本请看 [0.1.0-rc.4 同版手册](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/releases/0.1.0-rc.4.md)。[0.2.0-rc.1](../releases/0.2.0-rc.1.md) 尚未发布；[工作台与社区内容](community-workspace.md)描述的是当前候选功能，不代表已有站点已配置。

## 成员、访客和玩家

| 我想…… | 操作指南 |
| --- | --- |
| 设置站内名和头像、查找成员或访客、确认谁能看到我的 QQ | [管理个人资料和通知](account/profile-and-notifications.md) |
| 查看其他登录、退出或确认游戏身份 | [保护账号与确认 Minecraft 身份](account/security-and-minecraft.md) |
| 不再使用某个离线身份 | [释放离线 Minecraft 身份](account/release-offline-identity.md) |
| 进入服务器、续期或申诉 | [规则、白名单和封禁](servers/player-access.md) |
| 看有多少人在线、自己玩了多久 | [在线人数、本人时长和排行](servers/minecraft-activity.md) |
| 查看游戏连接记录 | [查询和管理连接](gateway/manage-game-connections.md) |

## 项目与协作

从[协作功能一览](collaboration/use-collaboration.md)进入[项目](collaboration/manage-projects.md)、[作品和私有附件](collaboration/publish-works.md)、[公告](collaboration/publish-announcements.md)或[投票](collaboration/run-polls.md)。各流程按当前资源权限开放，指南也列出对应 API。

## 管理员

- **服务器管理员：**[管理服务器、发布规则和审核申请](servers/manage-servers.md)。
- **平台管理员：**[管理成员、权限及管理员资格](administration/platform-governance.md)，[登记游戏网关并绑定服务器](gateway/register-and-bind.md)。

## 部署与值班

- **0.2.0-rc.1 候选：**[建站与升级](../releases/0.2.0-rc.1.md) · [运行手册](operations/runbook.md) · [首位管理员与受限恢复](operations/runbook.md#首位管理员与受限恢复) · [配置参考](operations/configuration.md) · [独立会话与撤销同步](operations/independent-browser-sessions.md)
- **日常维护：**[监控和告警](operations/monitoring.md) · [删除台账、备份与恢复](operations/recovery.md) · [启动故障排查](operations/runbook.md#排查就绪状态和时钟故障)
- **社区迁移只读预检（仅限隔离副本）：**[项目治理](operations/project-governance-impact.md) · [作品署名](operations/work-credit-impact.md)

## 开发与接入

[工程结构、格式和测试](development/README.md) · [浏览器客户端](integration/browser-api.md) · [Minecraft 网关](integration/gateway-api.md) · [HTTP API](../../specs/zh-CN/api/README.md) · [权限矩阵](../../specs/zh-CN/platform/permission-matrix.md) · [领域规范](../../specs/zh-CN/README.md) · [版本索引](../README.md)
