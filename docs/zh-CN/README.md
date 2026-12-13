# LASLOG 使用指南

第一次使用？先[兑换邀请](getting-started/join-laslog.md)。如果你在搭建新站点，还没有管理员，请从[首位管理员与受限恢复](operations/runbook.md#首位管理员与受限恢复)开始。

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

网页上可以[创建或管理项目](collaboration/manage-projects.md)。[协作功能一览](collaboration/use-collaboration.md)区分网页功能和仅提供 API 的操作。

通过 API 使用：[作品和私有附件](collaboration/publish-works.md) · [公告](collaboration/publish-announcements.md) · [投票](collaboration/run-polls.md)。

## 管理员

- **服务器管理员：**[管理服务器、发布规则和审核申请](servers/manage-servers.md)。
- **平台管理员：**[管理成员、权限及管理员资格](administration/platform-governance.md)，[登记游戏网关并绑定服务器](gateway/register-and-bind.md)。

## 部署与值班

1. [配置后端、身份服务与 HTTPS，排查启动问题](operations/runbook.md)
2. [配置 C2 正式撤销流并核对浏览器登录期限](operations/independent-browser-sessions.md)
3. [配置进程外监控和告警](operations/monitoring.md)
4. [准备独立删除台账、备份与恢复演练](operations/recovery.md)

## 开发与接入

[工程结构、格式和测试](development/README.md) · [浏览器客户端](integration/browser-api.md) · [Minecraft 网关](integration/gateway-api.md) · [HTTP API](../../specs/zh-CN/api/README.md) · [权限矩阵](../../specs/zh-CN/platform/permission-matrix.md) · [领域规范](../../specs/zh-CN/README.md) · [配对版本](../releases/0.1.0-c2.4.md)
