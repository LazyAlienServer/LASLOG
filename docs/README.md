# LASLOG 文档

- **安装与升级：**在 [Releases](https://github.com/LazyAlienServer/LASLOG/releases) 核对所需版本的确切标签，使用同版手册与制品。旧版请用 [0.1.0-rc.4 同版手册](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/releases/0.1.0-rc.4.md)或更早版本的随包手册：[0.1.0-rc.1](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.1.0-rc.1)、[0.1.0-rc.2](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.1.0-rc.2)、[0.1.0-rc.3](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.1.0-rc.3)。
- **0.2.0-rc.2 候选：**[建站与升级](releases/0.2.0-rc.2.md) · [社区工作台与内容](zh-CN/community-workspace.md) · [中文使用指南](zh-CN/README.md) · [English references](#english-references)
- **已发布 0.2.0-rc.1：**使用[同版手册及制品](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.2.0-rc.1)，不要使用其他候选的文件替换。

## 登录后仍然不能操作？

在 `/onboarding` 查看入站状态。尚未加入时需要[邀请](zh-CN/getting-started/join-laslog.md)，已加入但待初始化时只需[补齐资料](zh-CN/account/profile-and-notifications.md)。只有游戏进不去时，另查[服务器规则与白名单](zh-CN/servers/player-access.md)。

## 查规则还是查版本？

| 问题 | 依据 |
| --- | --- |
| 这一版交付了什么？ | [版本变化](../CHANGELOG.md)记录用户可见的改动。核验候选制品使用同批 `SHA256SUMS` 和 `release.json`；发行候选或预发布不代表生产放行。 |
| 站点配置填在哪里？ | [配置参考](zh-CN/operations/configuration.md)解释必填条件和样例；[独立浏览器会话](zh-CN/operations/independent-browser-sessions.md)说明 SSO 登记、期限、撤销同步及 RC1 配置迁移。 |
| 如何调用接口？ | [浏览器请求示例](zh-CN/integration/browser-api.md) · [网关请求示例](zh-CN/integration/gateway-api.md) · [API 索引与内部入口](../specs/zh-CN/api/README.md) |
| 某项操作应该允许吗？ | [权限矩阵](../specs/zh-CN/platform/permission-matrix.md)及[领域规范](../specs/README.md)。导航可见不等于已获授权。 |
| 改哪个模块、跑什么检查？ | [开发与验证](zh-CN/development/README.md)。[历史验证记录](../specs/zh-CN/implementation/README.md)只证明当时的范围，不代表今日部署。 |

## English references

- **Current source:** [Community workspace and content](community-workspace.md) · [工作台与社区内容入口](zh-CN/community-workspace.md). These pages describe the development source, not the contents of a published package or the settings of a deployed site.
- **Inbox:** [Notification filters and reads](zh-CN/account/profile-and-notifications.md). Opening a notice marks only that notice without blocking navigation. Confirming **Mark all as read** covers the whole current inbox, not just the filtered page. Later deliveries stay unread; neither action accepts invitations, acknowledges announcements, or votes.

- **Install or upgrade:** verify the exact version tag in [Releases](https://github.com/LazyAlienServer/LASLOG/releases) and use its matching bundle and guide. For `0.1.0-rc.4`, use the [version-pinned guide](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/releases/0.1.0-rc.4.md).
- **0.2.0-rc.2 candidate:** [Changes, installation and upgrade](releases/0.2.0-rc.2.md#english). Verify the full bundle with the matching `SHA256SUMS` and `release.json`. Use the application JAR and static site from the same verified ZIP. Pair with LAS SSO `0.1.0-rc.3` and optional LASVCPlugin `1.1.0-rc.2` stock. A release candidate or prerelease does not authorize production deployment. For published `0.2.0-rc.1`, use its [version-pinned guide](https://github.com/LazyAlienServer/LASLOG/blob/v0.2.0-rc.1/docs/releases/0.2.0-rc.1.md#english).
- [Monitoring and host time](operations/monitoring.md) · [Browser session contract](../specs/browser-session.md) · [Minecraft activity](../specs/activity-contract.md)
- **Read-only community migration preflights (isolated copy):** [Project governance](operations/project-governance-impact.md) · [Work credits](operations/work-credit-impact.md)
- Signing in does not grant membership. Redeem the invitation at `/onboarding`, set your handle at `/me/profile` and return to the receipt. Members must provide a QQ number; visitors need not. The directory never lists QQ numbers. A receipt does not prove current game access.
- [Development and checks (Chinese)](zh-CN/development/README.md) · [HTTP contracts](../specs/zh-CN/api/README.md) · [Browser OpenAPI with examples](../specs/api/openapi.json) · [All declared routes](../specs/api/controller-routes.json). `v1` identifies the API, not a package version or database migration. The index includes machine and internal routes; their presence does not enable them.
- **Browser API type check:** In `front-end/`, install dependencies with `yarn install --immutable --mode=skip-build`. From the repository root run `npm --prefix tools/api-contract ci --ignore-scripts` and `npm --prefix tools/api-contract run check`. The check resolves frontend dependencies such as `markdown-it`; it does not build Nuxt.
- **Community browser verification:** Generate the static site with the pinned Node, install Chromium, and reserve loopback port `18214`. With Java 21, Docker and the reviewed SDK, run `:integration-tests:verifyHumanBrowserFlow` using `-PlaslogBrowserNode=<node>` and `-PlasSsoArtifactRepository=<SDK Maven repository>`. `COMMUNITY` is the default. An explicitly requested historical mode fails if its own worker is missing; it is never substituted. Relevant PRs and candidates require a passing, executed COMMUNITY test against the same generated site. It uses fixture sessions with the real BFF and PostgreSQL, not live SSO.
- **Candidate verification:** The [candidate workflow](../.github/workflows/candidate.yml) gates V105 against the real core JAR, executable JAR, distribution ZIP and saved runtime image before scanning and upload. It compares the executable from the reloaded image without starting the application. For local checks use `python -B tools/ci/verify_project_upgrade_inventory.py <core-jar> --application <application-jar>`; pass `--distribution-zip` and `--runtime-tar` to check the actual archives. Checks with only local JARs are archive probes, not candidate, database-recovery or deployment evidence.
