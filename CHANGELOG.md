# LASLOG 发行变化

这里按版本记录对使用者有影响的变化。已发布的版本附对应 Release；本地候选不代表可下载或已验收。[版本目标](ROADMAP.md)

## [0.1.0-rc.3](docs/releases/0.1.0-rc.3.md) · 预发布

- **建站：**发行包提供配置描述和独立安装入口。可选 LASDeploy 向导。常规登录、重试和 Minecraft 运行参数随应用载入，不再要求站点维护这些固定值。
- **升级：**新版托管站点可准备独立候选，保留原有密钥、台账和作品卷。健康检查核对运行容器实际挂载。没有配置描述的旧发行包请按原版指南操作，不要重新初始化。

## [0.1.0-rc.2](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.1.0-rc.2) · 预发布

- **登录配置：**浏览器登录、安全状态、后通道退出、已知令牌撤销、会话撤销同步及资格查询集中到 `laslog.sso`。会话撤销同步随登录启用，自动使用浏览器登记的发行方和受众；仍须单独提供同步凭据与已核验代次。空闲期限和绝对期限在 `laslog.sso.session` 下设置，登录与权限规则不变。
- **安装与升级：**按[部署运行手册](docs/zh-CN/operations/runbook.md)选择首次安装或升级。RC1 升级须同时迁移外置 YAML 与环境变量，保留同一登记、代次及已提交进度，不能通过换配置重置游标。详见[配置迁移](docs/zh-CN/operations/independent-browser-sessions.md#从-rc1-迁移-sso-配置)。独立删除台账的空白库安装辅助命令不用于已有站点升级或恢复。

## [0.1.0-rc.1](https://github.com/LazyAlienServer/LASLOG/releases/tag/v0.1.0-rc.1) · 2026-12-14 · 预发布

- **站点安装：**静态站点和 Java 应用同包交付；登录组件已内置。请使用匹配的身份服务和插件，按[安装说明](docs/releases/0.1.0-rc.1.md)校验 ZIP 及包内文件。
- **加入社区：**登录后凭邀请入站。兑换不再提交 QQ；本人在资料页设置站内名，正式成员补齐 QQ。邀请附带权益自动尝试激活，结果从[本人回执](docs/zh-CN/getting-started/join-laslog.md)查询。
- **登录：**站点管理独立会话。重启会结束本地登录，保持登录选项不延长服务端截止时间。安装此版本使用 [RC1 的撤销同步与期限配置](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.1/docs/zh-CN/operations/independent-browser-sessions.md)。
- **游戏：**支持绑定代理发现的端点，在线人数和游玩时长默认关闭。游戏服准入独立于统计。

**升级须知：**同时切换网页和后端。使用过实验版统计库时，先排查同号迁移冲突。构建依赖的剩余风险、测试范围和提交摘要见[本版验收附件](https://github.com/LazyAlienServer/LASLOG/releases/download/v0.1.0-rc.1/verification-0.1.0-rc.1.json)，不代表生产放行。
