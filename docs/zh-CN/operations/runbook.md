# 部署与运行 LASLOG 后端

[后端模块](../../../back-end/laslog-server/README.md) · [监控和告警](monitoring.md) · [备份和恢复](recovery.md)

**适用人员：** 已授权的运维或接入维护者。**开始前：** 明确确切源检出、固定依赖与制品、获准目标、独立台账／WAL 证据、密钥保管和各方负责人。不要使用他人运行服务或既有私有配置。按真实环境制定部署拓扑、TLS、阈值、容量和值班办法。

## 启动前先确定场景

| 场景 | 先做什么 | 常见误判 |
| --- | --- | --- |
| 首次建站 | 准备独立删除台账和业务库，登记 C2 接入，再按[主机确认流程](#首位管理员与受限恢复)建立首位管理员 | SSO 管理员自动成为 LASLOG 管理员 |
| 版本升级 | 核对[制品及迁移历史](independent-browser-sessions.md#1-核对制品和数据库)，停止旧写入者，同批切换网页与应用 | 相同版本号等于相同制品或数据库历史 |
| 数据恢复 | 先隔离流量，按[配对备份与恢复](recovery.md#核对配对备份并恢复)核实抑制重放、撤销进度和头像数据 | 恢复旧库或换回旧 JAR 就能安全回退 |
| 开启统计 | 先验证网关、插件、准入和页面，按下文单独开启 | 安装插件或完成迁移即开始采集 |

## 配置应用

1. 选用可执行应用 JAR，而非 core 库或独立非 Web 宿主工具。BFF 在同一进程内；旧的构建开关与 `-bff.jar` 已停用。通过后端模块说明选用已审 SDK 仓库和对应启动方式。
2. 配置业务数据库和[独立删除台账](recovery.md#配置独立台账)。在源码、静态文件和构建产物之外提供数据库及所选功能的必要配置。保留私有存储 UUID、标记及单写入者边界，使用实际的绝对私有存储根，不用共享构建目录。
3. 检查 [BFF 样例](../../../back-end/laslog-server/config/bff.yml.example)、[网关样例](../../../back-end/laslog-server/config/gateway.yml.example)、[台账样例](../../../back-end/laslog-server/config/server-deletion.yml.example)和[应用默认配置](../../../back-end/laslog-server/laslog-core/src/main/resources/application.yml)。只启用批准的开关；环境配置名称或可执行 JAR 本身不会启用业务。
4. 检查 `/actuator/health/liveness` 和 `/actuator/health/readiness`，仅这两个健康探针公开。就绪包含数据库及所需私有存储检查，不证明宿主机 UTC 可信、备份最新性、适用提供者、容量或放行。在获准身份验证前先检查匿名会话传输及保护路径拒绝。
5. 单实例 LASLOG 启动前，独立确认宿主机已通过 NTP 与经审定的时间源同步，并分别核对数据库、SSO 和网关所在主机。用进程外监控告警同步丢失或陈旧、偏差过大及大幅跳调，指定阈值和值班收件人；确认故障主机失联时告警仍能送达，参见[监控和告警指南](monitoring.md)与 [`deploy/monitoring/`](../../../deploy/monitoring/)。LASLOG 不做时钟采样、不锁住就绪，也不自动重启。
6. 开启 BFF 即启用 C2 独立会话，没有会话模式开关。按 [C2 部署与恢复](independent-browser-sessions.md)核对配对版本、受众登记、正式流、两项期限及回退边界。缺少正式流、发行方或受众不匹配，或仍配置 `legacy`，都会拒绝启动；不能从样例推定部署值。

**失败时：** 配置、身份有误或无法分清信任边界时停住。不要替换成旧环境、关闭就绪检查或扩大应用台账权限。

## 首位管理员与受限恢复

在 `/setup` 操作前，先区分三种情况：

- **从未初始化且没有管理员记录**：用独立的非 Web 主机工具签发 `BOOTSTRAP`。操作者在原浏览器登录内完成近期密码验证并明确绑定，主机侧核对绑定的主体并完成确认，最后回到同一登录明确激活。全程共用原 10 分钟期限，页面、绑定或主机确认本身都不授权。激活后刷新入站状态，在 `/me/profile` 补齐资料再做普通治理。
- **已初始化且确认没有可用管理员**：不能再用 `BOOTSTRAP`。按[受限恢复契约](../../../specs/zh-CN/platform/host-recovery-contract.md)使用 `RECOVERY`。激活只给原登录一小时的受限操作窗口，不直接任命管理员。每项操作还要准备、主机确认、浏览器明确执行。
- **管理员仅缺少资料，或无法确认账号状态**：缺资料时先自助补齐；状态未知时先恢复资格核验。两者都不能作为「无可用管理员」的证据。

主机和浏览器分别使用受保护的配置。领取凭据只交付一次，不放进 URL、命令行或日志。主机和系统日志的证据要求见[主机确认契约](../../../specs/zh-CN/platform/host-recovery-contract.md)。数据库回档另按[备份恢复流程](recovery.md)处理。

## 隔离浏览器和 SSO 设置

1. 从 SSO 所属方取得批准的专用 FIRST_PARTY 注册。使用 code/PKCE S256、`openid profile`、LASLOG 资源受众和服务端 `client_secret_basic`；源码外保管密钥、会话托管密钥及证书。真实 issuer、用户、服务器和可测试操作另行授权。
2. 登记实际 HTTPS 来源的 `/login/oauth2/code/las-sso` 与 `/logged-out`。将签名的 `/internal/oidc/backchannel-logout` 路由到已批准可达地址。在同一浏览器来源下操作，保留 OIDC 和 `/api/v1` 路径，不能走 SPA 兜底。裸前端开发来源不是安全 OIDC 入口。
3. 即使仅用于本地联调，也要使用已登记、可通过 HTTPS 访问的 C2 OP。按 [BFF 模板](../../../back-end/laslog-server/config/bff.yml.example)提供受保护的外部配置；正式流输入须由登记方提供，不能用旧 OAuth 凭据充当机器凭据，也不能猜测 `epoch`。
4. 可用仓内[本地 HTTPS 边缘工具](../../../tools/gateway/local-https-edge.mjs)加外置边缘配置、生成的静态文件和回环上游；它不是生产反代。[匿名工作台探测](../../../tools/gateway/check-local-workspace.mjs)仅适用于其固定回环地址上的获准实例，不能验证正式流或真人登录。初始业务管理员应走[主机确认流程](#首位管理员与受限恢复)，不能从 SSO 声明直接获得或靠植入用户。

[旧配置生成器](../../../tools/gateway/prepare-local-sso.py)、[旧启动器](../../../tools/gateway/start-local-services.py)和[固定 HTTP OP 探测](../../../tools/gateway/check-local-sso.mjs)只兼容旧版回环 HTTP OP 与 C2 之前的 LASLOG，不能用于新版验收。前两个工具要求 `--legacy-op`，使用后端私有目录 `build/local-sso-legacy/`，仅供获准的隔离旧版复现。保留已有私有配置，不要把旧工具生成的文件复制给当前应用。

LASLOG 的浏览器入口只在后端 `laslog.bff.public-origin` 配置，Minecraft 确认链接沿用此值，不需另设绑定来源。Velocity 仍在自己的 `gateway.properties` 设置 `confirmation-origin`，以独立校验链接。

**成功：** 确切来源的匿名／保护／表单传输检查通过；另行获准的用户实际验证登录和同次登录的密码流程。**失败时：** 分开调查 OIDC 注册／issuer／转发、身份认证与业务拒绝，仅保留安全关联信息。匿名流程不证明真人登录、密码证据或 Minecraft 准入。

## 显式在开发会话启用限定范围 END

生产及未配置时仍默认关闭。仅为选定的开发会话，在 LASLOG 仓库根的 PowerShell 中执行：

~~~powershell
& .\back-end\laslog-server\config\gateway-development.ps1
~~~

[开发脚本](../../../back-end/laslog-server/config/gateway-development.ps1)不会启动进程。它仅在变量未设置时给后端 `LASLOG_GATEWAY_SCOPED_END_ENABLED` 和插件 `LASLOG_SCOPED_END_ENABLED` 设置默认值；可在调用前分别将任一设置为 `false`。把两个已配置的开发进程都作为同一 Shell 的子进程启动。后端还需参照[网关执行样例](../../../back-end/laslog-server/config/gateway-execution.yml.example)审查外置 YAML，由正常 Spring 配置导入或 `--spring.config.additional-location` 加载。插件仍需要自身已审配置、网关凭据和匹配提供者。它不设置来源上报、代理或全局执行默认值，也不启用生产环境。

以上开关只适用于获批的历史原生开发会话；**不要为官方 Velocity 拓扑运行此脚本**。原版不启用限定范围 END 或来源上报，也不能降级为全局 END。新隔离原版环境见[网关登记](../gateway/register-and-bind.md)，不接受 HAProxy PROXY 协议或入站 Minecraft 翻译；进入游戏 Paper 不证明外部等候、现代协议或生产部署已验收。

## 启用 Minecraft 活动统计

统计默认关闭。使用当前应用并按 [0.1.0-rc.1 发布记录](../../releases/0.1.0-rc.1.md)核对配套插件与迁移基线，先停旧写入者，再迁移 LASLOG 至 V88。只在已启用网关、连接上报、绑定和直接准入的获批环境设置 `laslog.activity.enabled=true`；浏览器查询另需 C2 BFF 和平台入站。插件使用同一网关凭据和服务端给出的心跳间隔，无独立配置。修改 `laslog.activity.heartbeat-seconds`（默认 60，30–60 整秒）或 `laslog.activity.sample-minutes`（默认 5，允许 1、5、10、15）后重启；历史不重算。

排查先区分未启用、网关缺观测及浏览器资格不可用。超过三倍心跳间隔就不能再显示为当前完整观测，恢复不补记断点。OP 暂时不可用时，仍有效的 C2 独立登录可按当前本地权限读取统计，不能据此放行新游戏连接。停采时关闭 `laslog.activity.enabled` 后重启，不回滚安全状态。参见[活动契约](../../../specs/zh-CN/minecraft-gateway/activity-contract.md)。

## 排查就绪、状态和时钟故障

1. 按当前操作者权限读 `/api/v1/admin/sso-reconciliation/status`、`/api/v1/admin/notifications/status`、`/api/v1/admin/retention/status`；执行状态按各领域特定权限。401／403／503 分别是未登录／拒绝／不可用，不是空队列，也不准冒用。仅记安全的请求 ID、错误码和时刻，不记录地址、QQ、令牌、Cookie 或私密请求响应。
2. 区分确切操作和累计状态。202、数据库 END、FENCED、已排队或无响应时保留待执行／未知，不作物理成功报告。参见[连接管理](../gateway/manage-game-connections.md)。LASLOG 失联时保已有健康游戏会话，拒新的依赖性入服及转服；失联不承诺物理处置时限。
3. 宿主机严重失步时，即使就绪探针仍为 200，也应按预演流程隔离流量，暂停受影响的授权处理和不可逆清理。错误 UTC 后退可让仅因时间被判过期的记录重新满足截止条件；前跳可能提前结束定时封禁或执行清理。独立确认可信 UTC 并核对已提交的影响后才恢复服务；纠正 UTC 不撤销已提交操作。保留数据库、台账、密钥及命令，不清除历史水位或安全记录，不放宽时差、不延长原截止。必要时仅重启获准的受影响进程；[真实重启仍结束旧本地登录](../../../specs/zh-CN/adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)，须重新建立所需登录、密码证明和挑战。告警有延迟，不能替代抗回拨保护；无法确认可信 UTC 时继续隔离。
4. 单实例升级先停旧写者，再迁移、启动新版。旧制品不提供新观测所必需的顺序字段，不能直接回退制品继续对账，也不能通过还原旧数据库回退；遇到回执丢失、过期提交或终态复活，先隔离，再在保留当前安全数据的前提下前向修复。

## 相关契约

- [BFF 运行时](../../../specs/zh-CN/web-security/bff-runtime-contract.md)、[前端边界](../../../specs/zh-CN/web-security/frontend-foundation-contract.md)、[宿主恢复](../../../specs/zh-CN/platform/host-recovery-contract.md)
- [限定范围执行](../../../specs/zh-CN/minecraft-gateway/scoped-connection-end-contract.md)、[来源上报](../../../specs/zh-CN/minecraft-gateway/minecraft-network-source-contract.md)、[提供者边界](../../../specs/zh-CN/minecraft-gateway/configured-plugin-entry-contract.md)、[失联策略](../../../specs/zh-CN/adr/0037-preserve-established-gameplay-during-laslog-outages.md)
- [HTTP 契约](../../../specs/zh-CN/api/README.md)、[数据生命周期](../../../specs/zh-CN/engineering/operations-and-data-lifecycle.md)、[发布记录](../../releases/0.1.0-rc.1.md)
