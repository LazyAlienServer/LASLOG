# LASLOG 版本与任务入口

| 要确认的事 | 去哪里看 |
| --- | --- |
| 已经交付什么 | [变更记录](CHANGELOG.md)及[安装说明](docs/README.md)。按对应 Release 的标签、完整提交和附件摘要复现，不能只认文件名。 |
| 在哪条线上改 | 日常开发看 `develop`；`main` 是另一条历史。修复已发布版本先从对应标签比较差异，不假设开发线包含发行修复。 |
| 这次具体做什么 | [GitHub Issues](https://github.com/LazyAlienServer/LASLOG/issues) 中已接受的事项或本次明确授权的任务。以任务的验收条件为准，历史清单不自动排入下一版。 |
| 改哪里，如何验证 | [开发快速开始](docs/zh-CN/development/README.md) · [贡献规范](CONTRIBUTING.md) · [术语](CONTEXT.md) · [生效契约](specs/zh-CN/README.md) |

## 源码与发行基线

本版从 `develop` 的 `b934a59` 准备 LASLOG `0.1.0-rc.4`。同版本号的源码构建不等于已发布制品；安装从 [RC4 建站与升级](docs/releases/0.1.0-rc.4.md)开始。RC3 托管站点可以准备升级候选。RC1、RC2 保留[对应说明和安装包](docs/README.md)，不能用新版向导直接接管或重新初始化。RC1 升级还须迁移浏览器登录及撤销同步配置，保留原登记、代次和进度。

RC4 使用[固定 LAS SSO SDK](back-end/laslog-server/README.md#获取固定-sdk)，不是相邻 SSO 源码构建；Minecraft 接入使用[配套的官方 Velocity 插件](docs/zh-CN/gateway/register-and-bind.md)。同批网页、后端、配置和固定依赖验收后才能比较结果，不能用同名构建或旧版通过记录替代。候选不改变登录保证、游戏准入、业务授权或部署拓扑。

本地验证、GitHub 候选、预发布和正式发布的区别见[构建候选与发布](docs/zh-CN/development/README.md#构建候选与发布)。正式上线仍须评审目标环境容量、故障处置、备份恢复和剩余依赖风险；候选或预发布可下载不等于生产放行。
