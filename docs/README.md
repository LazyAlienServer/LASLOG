# LASLOG 文档

**操作步骤**请查[中文使用指南](zh-CN/README.md)。**部署**先区分 [已发布的 RC1](releases/0.1.0-rc.1.md) 和 [当前 RC2 源码候选（未发布）](releases/0.1.0-rc.2.md)。RC1 使用其发行文档；RC2 从[部署运行手册](zh-CN/operations/runbook.md)开始。[English references](#english-references)

## 登录后仍然不能操作？

在 `/onboarding` 查看入站状态。尚未加入时需要[邀请](zh-CN/getting-started/join-laslog.md)，已加入但待初始化时只需[补齐资料](zh-CN/account/profile-and-notifications.md)。只有游戏进不去时，另查[服务器规则与白名单](zh-CN/servers/player-access.md)。

## 查规则还是查版本？

| 问题 | 依据 |
| --- | --- |
| 这一版交付了什么？ | [版本变化](../CHANGELOG.md)区分已发布版本与本地候选。已发布制品以对应 Release 的摘要和 `verification-*.json` 为准。 |
| 当前候选的配置应该填在哪里？ | [配置参考](zh-CN/operations/configuration.md)解释必填条件和样例；[独立浏览器会话](zh-CN/operations/independent-browser-sessions.md)说明 SSO 登记、期限、撤销同步及 RC1 配置迁移。 |
| 某项操作应该允许吗？ | [权限矩阵](../specs/zh-CN/platform/permission-matrix.md)及[领域规范](../specs/README.md)。导航可见不等于已获授权。 |
| 改哪个模块、跑什么检查？ | [开发与验证](zh-CN/development/README.md)。[历史验证记录](../specs/zh-CN/implementation/README.md)只证明当时的范围，不代表今日部署。 |

## English references

- The [published RC1](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.1.0-rc.1) has [version-specific installation instructions](releases/0.1.0-rc.1.md#installation-boundaries). Use the application JAR and static site from the same verified ZIP; the Starter is embedded.
- [RC2](releases/0.1.0-rc.2.md) is an unpublished local candidate. See the [runbook (Chinese)](zh-CN/operations/runbook.md) and [independent browser sessions and RC1 configuration migration](operations/independent-browser-sessions.md). The current `laslog.sso` template is not for RC1. LAS SSO `0.1.0-rc.3` and LASVCPlugin `1.1.0-rc.1` remain compatible; plugin `1.1.0-rc.2` is in development.
- [Monitoring and host time](operations/monitoring.md) · [Browser session contract](../specs/browser-session.md) · [Minecraft activity](../specs/activity-contract.md)
- Signing in does not grant membership. Redeem the invitation at `/onboarding`, set your handle at `/me/profile` and return to the receipt. Members must provide a QQ number; visitors need not. The directory never lists QQ numbers. A receipt does not prove current game access.
- [Development and checks (Chinese)](zh-CN/development/README.md) · [HTTP contracts](../specs/zh-CN/api/README.md)
