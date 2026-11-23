# W09-D——基于已确认 Minecraft 连接直接准入

W09-E 固定组合的正向到达实验复现持有旧 ALLOW 的 R11 缺口；W09-F 的[持久执行屏障](gateway-execution-command-contract.md)针对已送达所有者的缩权，不等任意失联物理完成。参见[原生验证](../../../back-end/laslog-server/README.md#native-integration-verification)。

- 决定：[ADR-0035](../adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md)，2026-10-28已接受。
- 实现状态：真实main HTTP／MyBatis／PostgreSQL当前策略决定及插件直接HTTP／协调器适配已验；正向物理转服／生产执行仍待完成。
- 持久化：V40；V1–V39不变；已实现能力目录仍`w09-a1`／47。
- 前置：[W09-C](minecraft-browser-confirmation-contract.md)。
- [English](../../minecraft-gateway/direct-minecraft-admission-contract.md)。

## 权威与接口

`POST /api/v1/gateway/connections/{connectionId}/admissions` 使用网关 Bearer，`Idempotency-Key` 等于规范 UUID `transferId`。精确 JSON：`{transferId,transferSequence,targetServerId}`。sequence 为正整数且≤2^53−1，拒绝额外身份／主体／pass 字段；ID均为规范UUID。网关 scope 来自后端当前记录。

HTTP200 表示完成策略判定：`{requestId,data:{connectionId,transferId,transferSequence,targetServerId,decisionId,decision,reasonCode,authorizationRevision,issuedAt,expiresAt}}`。decision 为 ALLOW／DENY，ALLOW reason 为null，DENY为受众安全原因。当前权威不可用503；机器归属／scope不足404／403；输入冲突、旧sequence、过时重放409。响应no-store，不含人类账号细节或secret。

有效已确认连接就是认证会话。connection read 的 `offlineSessionReady` 仅在当前已核对、未过期的 OFFLINE `IDENTITY_CONFIRMED` 连接为true，不是可复用ALLOW，也不新增session／票据表。缺少某目标白名单不撤销有效绑定／确认。

## 事务与重放

SSO 查询在owning锁外按已存确认主体进行；进程当前观察／epoch保护包住平台共享gate→当前网关→目标→物理连接→legacy分支／身份。新请求和ALLOW重放均检查账号／资料、确切有效绑定、适用路由代次、当前目标scope／生命周期、封禁和白名单支持。多来源权益及访客资格沿用权威支持投影，继续核原状态与期限。

transfer ID 不可换连接／目标／sequence重用。每连接高sequence拒绝旧请求；相同当前操作仅在有效期内返回原结果／原期限。ALLOW重放另须当前授权快照相同，不在到期／撤权后刷新旧结果；真正新转移使用新ID／sequence重新判定。DENY为不可变拒绝，不因重放变成ALLOW。

`laslog.gateway.admission.enabled` 默认关闭；启用必须显式配置 `decision-validity`（正值且不超过一分钟SSO证据边界）及 `maximum-operations-per-connection`。结果期限再受SSO观察、连接及下一支持期限约束。最终SQL／期限／当前策略检查须回滚未完成或到期决定；不延长登记连接期限。

最小不可变operation键／引用保留防重用；准入详情无自由文字／身份secret／token，沿连接终止后90天受控清理。目标root删除明确清理其决定详情，保留最小key墓碑。必需写删缺失则失败，不全局禁trigger，也不改历史迁移。

## 执行边界

插件确认后直接请求准入，首次和后续换服均如此，不准备／签发／消费pass。仍检查本地目标／sequence／连接／期限及owner线程单次转服permit。B拒绝／不可用保留健康既有A，迟到旧结果不应用到新目标或重连。

本轮交付后端权威决定及适配逻辑。HTTP ALLOW不等于物理到达，也不证明跨系统撤权到commit竞态已解决；生产／新插件入口、持久liveness／arrival／恢复及正向provider commit仍由R07／R11／R12验收。合成身份fixture不成为生产主体或seed。

## 已执行验证——2026-10-28

已执行验证与局限见[阶段实现记录](../implementation/minecraft-gateway/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
