# LASLOG 版本与任务入口

| 要确认的事 | 去哪里看 |
| --- | --- |
| 已经交付什么 | [变更记录](CHANGELOG.md)及[安装说明](docs/README.md)。按对应 Release 的标签、完整提交和附件摘要复现，不能只认文件名。 |
| 在哪条线上改 | 默认分支和日常开发线都是 `develop`；`main` 是另一条历史。修复已发布版本先从对应标签比较差异，不假设开发线包含发行修复。 |
| 这次具体做什么 | [GitHub Issues](https://github.com/LazyAlienServer/LASLOG/issues) 中已接受的事项或本次明确授权的任务。以任务的验收条件为准，历史清单不自动排入下一版。 |
| 改哪里，如何验证 | [开发快速开始](docs/zh-CN/development/README.md) · [贡献规范](CONTRIBUTING.md) · [术语](CONTEXT.md) · [生效契约](specs/zh-CN/README.md) |

## 源码与发行基线

- **`0.2.0-rc.2` 候选：**见[建站与升级指南](docs/releases/0.2.0-rc.2.md)。业务库目标仍为 V105；正式 `0.2.0-rc.1` 的完整 V105 不重复分段，正式 `0.1.0-rc.4` V88 仍按四段离线切换。项目固定治理与作品署名的闸门各自有效；不从旧库猜测权限或同意。
- **旧版：**安装或升级到 `0.1.0-rc.4` 请用[同版手册](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/releases/0.1.0-rc.4.md)。更早版本用[对应说明与制品](docs/README.md)，不能直接使用 V105 升级入口。

配对仍为[固定 LAS SSO SDK](back-end/laslog-server/README.md#获取固定-sdk)及可选的[官方 Velocity 插件](docs/zh-CN/gateway/register-and-bind.md)。按同一批次的网页、后端、配置及固定依赖核对，不以版本号或历史通过记录替代。

本地验证、GitHub 候选、预发布和正式发布的区别见[构建候选与发布](docs/zh-CN/development/README.md#构建候选与发布)。正式上线仍须评审目标环境容量、故障处置、备份恢复和剩余依赖风险；候选或预发布可下载不等于生产放行。
