# LASVCPlugin 历史原生选服候选

本页是固定补丁 Velocity 的历史实现及回放说明，不是当前部署指引。当前源码和原版 Velocity 配置见[登记网关并绑定端点](../../../docs/zh-CN/gateway/register-and-bind.md)。此前 W09-J 的 P／Limbo 758 及后续 P1 实验见[历史记录](../implementation/minecraft-gateway/history-through-v70.md)。两条路线均沿用 [ADR-0038](../adr/0038-discover-gateway-endpoints-and-bind-business-servers.md) 的自动发现和明确绑定，不改后端业务 API 或 SSO。
- 前置[F](gateway-execution-command-contract.md)、[H](native-closure-recovery-contract.md)、[I](natural-expiry-contract.md)。

## 1. 入口与制品

实际`lasvcplugin`入口现读取显式`plugins/lasvcplugin/gateway.properties`并构建`GatewayRuntime`：真实认证登录／准入HTTP client、有界service executor、确认读取、独立执行轮询及必须启用的已观察关闭持久恢复。不再注册旧boolean listener或使用`PlayerAuthURL`。此前listener保留为`gateway/LegacyTransferListener.kt`及原回归测试，启动不选择它。

普通 plain／`-all.jar` 不含原生提供方。只安装由 `nativeProviderPJar` 生成的 `LASVCPlugin-1.0-SNAPSHOT-native-cutover-all.jar`，不并装普通插件或探针；不打包 Velocity／LimboAPI 或测试认证。使用 LASVCPlugin 的已审源码和输入清单生成 `build/w08-probe/native-cutover/velocity-LASVC-NATIVE-CUTOVER-CANDIDATE.jar`，提供方校验实际运行代理的固定 SHA-256，不接受标准 Velocity 或旧 P/P1 代理。未配置专用等待后端时另需固定 LimboAPI `1.1.27-SNAPSHOT`（SHA-256 `1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18`）。代理显式设置 `-Dlas.w08.native=true -Dlas.w08.native.lifecycle=true -Dlas.w08.consumer.owner=lasvcplugin`。

本次获准的范围仅为开发源码切换。配对制品 SHA-256：代理 `07240726db4cd6bc4b84b8588fda9aa437e5bf7c2bf38f0f7c2d3dbbfd58208e`；插件 `203b17f69614e89b5925b34db5dde3ffae51829176064de1ee4d5e1bede027bc`。不替换现有运行环境。

## 2. 配置与交互

`LASVCPlugin/config/gateway.properties.example`列全部输入，不给生产时间／容量默认值，须逐项替换占位。UTF-8文件最大64KiB、regular／非symlink；重复／未知key、错误boolean／duration／target及缺项均拒启动。无热重载／自动换key／自动生成配置。

- `backend-uri`须HTTPS且路径精确`/api/v1/gateway/`；仅显式`allow-loopback-http=true`及支持的loopback hostname接受HTTP。
- `confirmation-origin`为第一方HTTPS origin。挑战URL仅内存chat展示，不进配置／runtime日志或存储。
- `credential-environment`指定含LASLOG签发gateway Bearer的环境变量名，配置不存secret。journal绑定凭据gateway UUID及backend URI，不存secret、不允许另供owner override。
- 使用 `provider=velocity-native-cutover-snapshot16` 和 `login-ingress=direct`。Velocity 必须直接收到原始 Minecraft 握手及 Login Start，不能置于前置 Minecraft 代理／翻译之后，也不接受 HAProxy PROXY 协议。代理仅能核对本地固定解码链，不可能识别所有链外改写；Paper 端 Via 位于此边界之后。
- 移除 `target.*`、`initial-target` 和 `auto-enter`。显式设置 `endpoint-interval`。首次游戏服由 `velocity.toml` 和 `PlayerChooseInitialServerEvent` 选择；原生 `/server`、菜单／插件等转服仍受 Velocity 权限及最终目标准入。`ServerPreConnectEvent` 结束后，只对实际重写后的注册端点申请准入；无全局或缓存 ALLOW。拒绝 B 保健康的 A，不另造应用回退目标。
- 仅已领取准入并尝试连接游戏后端后的传输失败，可按原生 Velocity 机制寻找后续目标；新候选必须独立过门。策略拒绝、没有 owner permit 或专用等候失败不触发游戏回退。
- 登录／service／native transfer／等待界限、service线程／队列、确认interval、执行wait／interval／deadline／batch及全部journal bounds须显式。service timeout覆盖HTTP timeout；execution timeout大于long-poll wait。P跟踪容量1–128，不超过固定native registry；journal records至少覆盖跟踪容量。
- `journal-directory`须已在受保护本地存储上预建；相对路径以配置目录解析。owner／parent ACL／storage由H边界下运维配置；启动不自动创建、修复或重置缺失／损坏日志。

登录只消费同一物理连接的原始事实一次。协议 759 及以下（限代理支持）无 UUID 字段；760–763 可选；764 起必填。确实未提供才走名字分流；原包提供的 UUID 仅用于分流，不能证明正版。来源未知、缺失必填字段或畸形包不按名字兜底。可解码不等同于客户端已验证可玩；原生登录、等待方式和后端还须分别支持该协议。

专用 `waiting-server` 须为 Velocity 注册的精确名称并限制玩法、管理权限和后端直连；不发现为游戏端点、不绑定，拒绝普通转服进入。显式配置无效、不可达或等待路由被改写时拒绝，不回退。确认后仍在专用等待服，另发起原生选服。省略 `waiting-server` 才用 Limbo；确认后恢复同一连接已选中的原生首次路由。两种模式均在原生登记且实际进入等待环境后显示链接。

插件仅保留下列身份命令；`/laslog enter` 已移除：

```text
/laslog link retry
/laslog link replace
```

retry 显式复用原 challenge operation；replace 按既有 core 契约用新 key。命令不授管理权或重放 secret；浏览器确认只验证当前连接，不授游戏服权限。最终端点仍需取得当前决定，并在发起后端连接前消费本次单用 owner permit。

## 3. 生命周期与失败

配置、凭据、provider 或 journal 缺失／无效时拒绝启动和新登录／转服，插件不回退到旧 API。端点是否存在及绑定由端点契约在准入时检查，不是启动所需的手工映射。运行后仍按 ADR-0037 在 LASLOG 失联时保留既有游玩、拒绝依赖当前权威的新工作；本地存储故障拒绝新工作，不合成限制。

启动后阶段失败会释放已构建transport／worker／provider waiting及journal ownership。关闭先停确认／execution poller、结束当前core连接，**等待确切物理close callback后再取native-end提交快照**，然后在native owner外drain capture、关闭journal／provider／transport／service。重复runtime shutdown共享同一完成状态。未捕获close仍unknown，business end成功不等物理证据。required native consumer按proxy生命周期sealed，故不支持hot reload。

正常日志仅固定操作kind、opaque handle及固定非secret状态白名单，不带name／click URL／凭据／response body／配置value。启动失败用固定诊断，不输出可能携带输入的异常payload。

## 4. 隔离验证入口与历史边界

重现此历史候选使用保留的 LASVCPlugin `9ec1b5d8716f2c4108304cdca16d3bb913cebe99` 检出及本页的固定制品对，不使用当前官方 Velocity 插件检出。

候选正常入口使用 `verifyGatewayConfiguredEntry`，向插件 `tools/w09-login/run_real_transfer.py` 传 `--matrix configured`。完整矩阵包括外部等候后原生选服、Limbo 恢复原生初始路由、无白名单、在线权益撤销、游戏服不可达、在线端点解绑、持有 ALLOW 时解绑。`-PlaslogConfiguredEntryMode=positive` 只检查外部等候的正向情形，不替代七场景；客户端当前固定 1.18.2／758。参见[后端验证说明](../../../back-end/laslog-server/README.md#native-integration-verification)。

当前候选仍未完成验证：原始直连探针只到**登录分流决定**（757／758 无字段、763 可选字段缺失和存在、764 必填字段及全零与截断对照）。外部等候正向演练观察到等待、网页确认、当前 ALLOW 和服务端到达报告，但 Paper 随后因 unmatched keepalive 断开，**未证明客户端可用**。此结果只属于当时的确切制品对，不转用于后续路由修订，也不证明现代 Paper 可用。本轮未完成七场景或最终制品验收。

上述最终制品对在真实原生事件、Limbo 线协议及 TCP 边界、合成 HTTP 业务权威下通过七项路由边界检查（传输回退、拒绝、重写、不可达及无效等候、PROXY、入站 Via）；独立竞态检查表明较新的转服申请使旧的异步回退失效。这两份隔离回执不等于 `verifyGatewayConfiguredEntry` 的七场景或真实 Paper 客户端可用性。

`verifyGatewayTransferNativeFlow`、`verifyGatewayNaturalExpiry`、`verifyGatewayClosureRecovery` 及 `verifyOfflineReleaseNativeFlow` 保留原测试语义，使用各自已评审的历史检出和固定产物独立调用，不将旧 `expiry`／`offline` 矩阵传给候选。历史实验或候选的隔离证据都不证明公开 provider、所有客户端、真实账号／SSO、生产转发或部署，也不证明自然 Paper keepalive 故障已修复。
