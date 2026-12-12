# 阶段实现与验证记录 — minecraft-gateway

[实现记录](../README.md)

阶段性验收摘要，非现行契约。来源为这些契约拆分前的已跟踪 Git 原文（V71 基线 `17f0e19`，原 `docs/` 路径及其 `zh-CN/` 对照）。本页不分发日志、私有夹具、配置或产物。

## V40–V45：直接准入、持久命令、关闭恢复及端点库存

2026-10-28–11-03: 隔离后端／提供者夹具覆盖确切准入、迟到响应、物理关闭和关闭日志恢复。V43 历史进程崩溃演练有四种模式／38 个具名检查，其中已捕获关闭可重放，未捕获仍待处理。固定提供者输入不认证原版或现代 Velocity、目标环境或真人。

[现行所属契约](../../minecraft-gateway/native-closure-recovery-contract.md)

## V63–V70：本人／平台／服管 END、解绑、重试及来源

2026-11-19–22: 隔离 HTTP／PostgreSQL 测试覆盖确切归属与回执、分开的领取通道、未知与物理事实、原始保留期限、幂等键不复用和恢复抑制。较早的一次固定实验 P/Limbo/protocol 758 服管 END 观察到确切物理关闭；后来一次冷启动游戏运行在该检查前断线。来源验证只覆盖原始 DIRECT，不认证生产转发。历史运行不认证受支持矩阵或现有配置。

[现行所属契约](../../minecraft-gateway/scoped-connection-end-contract.md)

## 旧版原生验收

以下仅供重现早期定制代理的结果。使用当前官方 Velocity 时，改看[后端联调步骤](../../../../back-end/laslog-server/README.md#官方-velocity-隔离联调)。不要把旧通过记录套用到新插件、真实账号或现代客户端。

- `verifyGatewayConfiguredEntry` 使用插件提交 `9ec1b5d8716f2c4108304cdca16d3bb913cebe99` 的 `LASVCPlugin-1.0-SNAPSHOT-native-cutover-all.jar`。默认 `configured` 矩阵包含七个场景，`positive` 只是单项诊断。一次观察到准入及到达上报后，Paper 因 unmatched keepalive 断开，不能计为玩家已成功进入。
- `verifyGatewayTransferNativeFlow`、`verifyGatewayNaturalExpiry` 使用 `6d575d8b45564e294627aeefefb7bab493aafab0` 的旧产物。`verifyGatewayClosureRecovery` 和 `verifyOfflineReleaseNativeFlow` 另有固定恢复及离线释放夹具，不可共用当前插件目录。
- 各命令须在隔离检出中使用配套的 JDK 21、JDK 25、固定 SDK、已生成的前端、Chromium、Docker、观察器和对应的 Via、Paper、LimboAPI 制品。脚本需显式传入 `--plugin-root`，需要原生证据的还要提供同期 `--native-evidence`，缺少输入不能推定通过。

[目录、参数和采集器原始清单](https://github.com/LazyAlienServer/LASLOG/blob/99faec67ca688f60bedf325f48b04b7340f8c3fd/back-end/laslog-server/README.md#native-integration-verification)
