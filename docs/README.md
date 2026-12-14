# LASLOG 文档

[中文使用指南](zh-CN/README.md) · [开发与验证](zh-CN/development/README.md) · [English references](#english-references)

| 读者 | 先看这里 | 需要深入时 |
| --- | --- | --- |
| 成员或访客 | [用邀请加入](zh-CN/getting-started/join-laslog.md) | [目录与 QQ 可见范围](zh-CN/account/profile-and-notifications.md) · [会话与游戏身份](zh-CN/account/security-and-minecraft.md) |
| 管理员 | [管理社区访问](zh-CN/administration/platform-governance.md) | [服务器](zh-CN/servers/manage-servers.md) · [项目](zh-CN/collaboration/manage-projects.md) |
| 部署和值班人员 | [部署前选择场景](zh-CN/operations/runbook.md) | [首次建站](zh-CN/operations/runbook.md#首位管理员与受限恢复) · [从备份恢复](zh-CN/operations/recovery.md) |
| 开发者 | [模块依赖与测试](zh-CN/development/README.md) | [浏览器接入](zh-CN/integration/browser-api.md) · [网关接入](zh-CN/integration/gateway-api.md) · [领域规范](../specs/zh-CN/README.md) |

## 登录后仍然不能操作？

先在 `/onboarding` 核对社区关系。尚未加入时需要邀请，已加入但待初始化时只需[补齐资料](zh-CN/account/profile-and-notifications.md)。如果只是进不了游戏，另查[服务器规则与白名单](zh-CN/servers/player-access.md)。

## 查规则还是查版本？

[契约规范](../specs/README.md)描述系统必须如何工作。[历史验证记录](../specs/zh-CN/implementation/README.md)说明当时验证了什么，不能证明某个站点已安装或启用这些功能。

[0.1.0-rc.1 预发布包](releases/0.1.0-rc.1.md)包含同一提交的[后端](../back-end/laslog-server/README.md)和静态前端，配套 LAS SSO 与 Starter `0.1.0-rc.3`、LASVCPlugin `1.1.0-rc.1`。LASLOG 迁移至 V88。候选制品须独立核对摘要；这不是生产放行记录。

## English references

**Joining and finding people.** Signing in does not join the community. Inspect and redeem an invitation at `/onboarding` without a `qq` field. Set your unique handle in `/me/profile`; members also need a QQ number, visitors do not. Read the original receipt after setup: activation is automatic but not guaranteed. A receipt is not a current game admission decision.

**Visibility.** Eligible members who have completed setup can find members and visitors at `/people`. A member’s QQ number appears only on an eligible member’s individual profile, never in a directory or business summary. Visitors cannot use shared profile or avatar links to bypass this rule. Exceptional administrative contact reads require a separate permission, recent password proof, a reason, confirmation and an audit record.

**Development.** The web application and the non-web host tool depend on the core library, not on each other. Cross-module checks live in `integration-tests`. See the [module diagram and test commands (Chinese)](zh-CN/development/README.md) and the [HTTP contract index](../specs/zh-CN/api/README.md).

- [Monitoring and host time](operations/monitoring.md) · [Independent login: deployment and recovery](operations/independent-browser-sessions.md)
- [Browser session contract](../specs/browser-session.md) · [Minecraft population and playtime](../specs/activity-contract.md)
- The [0.1.0-rc.1 candidate](releases/0.1.0-rc.1.md) pairs backend and static site with LAS SSO 0.1.0-rc.3 and LASVCPlugin 1.1.0-rc.1. Verify its checksums; this is not production approval.
