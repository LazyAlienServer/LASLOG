# LASLOG 文档

[中文操作指南](zh-CN/README.md) · [开发指南](zh-CN/development/README.md) · [English references](#english-references)

## 常见问题

- **登录成功，却没有访问权限？** [检查是否已经加入社区并完善资料](zh-CN/getting-started/join-laslog.md)。登录 SSO 不会自动成为成员。
- **已加入社区，还是进不了游戏？** [确认 Minecraft 身份](zh-CN/account/security-and-minecraft.md)，再[检查目标服务器的规则和白名单](zh-CN/servers/player-access.md)。
- **需要邀请成员或分配权限？** 先分清[平台管理员](zh-CN/administration/platform-governance.md)、[服务器管理员](zh-CN/servers/manage-servers.md)和[项目负责人](zh-CN/collaboration/manage-projects.md)各自能做什么。
- **首次部署或升级？** 阅读[配置顺序](zh-CN/operations/runbook.md)、[C2 登录的配置与恢复](zh-CN/operations/independent-browser-sessions.md)和[数据恢复步骤](zh-CN/operations/recovery.md)。

## 查规则还是查版本？

[契约规范](../specs/README.md)描述系统必须如何工作。[发布清单](releases/0.1.0-c2.4.md)列出本批应用、前端和插件的配对关系，沿用[上一批的身份服务与 SDK](releases/0.1.0-c2.3.md)。[历史验证记录](../specs/zh-CN/implementation/README.md)说明当时验证了什么，不能证明某个站点已安装或启用这些功能。

## English references

- [Monitoring and host time](operations/monitoring.md) · [Independent login: deployment and recovery](operations/independent-browser-sessions.md)
- [Browser session contract](../specs/browser-session.md) · [Minecraft population and playtime](../specs/activity-contract.md)
- [Paired artifacts and migration prerequisites](releases/0.1.0-c2.4.md)
