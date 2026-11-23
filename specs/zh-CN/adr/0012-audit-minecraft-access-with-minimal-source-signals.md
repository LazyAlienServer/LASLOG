# 使用最小来源信号审计 Minecraft 访问

> 对应英文 ADR：[`0012-audit-minecraft-access-with-minimal-source-signals.md`](../../adr/0012-audit-minecraft-access-with-minimal-source-signals.md)

## 决策

每个挑战、判定和连接独立审计。IP、网关/浏览器网络观察和随机会话标记只能作为异常信号，不能证明设备身份，也不能单独拒绝访问。

V69 [来源合同](../minecraft-gateway/minecraft-network-source-contract.md)只记录已鉴权的精确 PreLogin 观察。DIRECT 需关闭代理协议且真实 socket 与 player peer 一致；TRUSTED_PROXY 需启用协议、独立核实监听信任边界、精确实际 socket allowlist 及不同的转发 player peer。无法证明则保持关闭。本轮实证为隔离 DIRECT，非生产转发信任。

## 关键后果

- 记录主体、服务器、网关连接、正版/离线模式、观察 UUID/用户名、结果/原因、非秘密引用、连接时间和断开原因；不记录密码、cookie、完整链接或 bearer 凭据。
- 完整IP最多保留30天，普通访问、随机浏览器会话标记和最小来源信号保留90天。2026-11-18的[V1范围决定](0031-use-fixed-shared-retention-and-bounded-audit-export.md)替代原安全事件延期例外：V1不提供提升或手动延长为两年事件证据的机制；调查读取不续这些固定来源期限。
- 用户可查看/结束自己的连接；服务器管理员限本服务器且需理由；平台管理员可跨服务器。
- 不设固定账号并发上限；确认／准入请求使用显式运行限制，异常并发触发通知／告警而非自动封禁。ADR-0035取消独立pass，新准入记录不含pass引用。
