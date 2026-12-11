# LASLOG 文档

按任务浏览[使用指南](zh-CN/README.md)：包括加入平台、账号与 Minecraft、服务器、协作、平台治理、网关、运维和 API 接入。

## Single-instance V1: host UTC

LASLOG trusts NTP-synchronized host UTC. Verify time synchronization on the LASLOG, database, SSO and gateway hosts before deployment. Monitor stale synchronization, excessive offset and significant clock steps outside the application; verify alerts reach the on-call operator even if a host is unreachable. Readiness does not attest to clock accuracy, and a clock step does not latch LASLOG or trigger a restart.

Wrong UTC can delay or advance time-only expiry and irreversible scheduled work. Committed revocations, one-time consumption and closures do not reopen. A real LASLOG restart still invalidates the previous generation's local logins and proofs, without dropping accepted security work. If UTC is materially wrong, isolate affected traffic and halt affected jobs; verify synchronization and review committed effects before reopening. See the [monitoring guide](operations/monitoring.md) and the [Chinese runbook](zh-CN/operations/runbook.md#排查就绪状态和时钟故障).

Stop the old writer before migrating. Old artifacts cannot publish SSO observations on the new schema; do not roll back the binary alone or restore pre-migration security data to reopen traffic.

## C2 and release inventory

- Release inventory / 发布记录：[0.1.0-c2.4](releases/0.1.0-c2.4.md) · [0.1.0-c2.3](releases/0.1.0-c2.3.md)
- C2 deployment and recovery: [English](operations/independent-browser-sessions.md) · [中文](zh-CN/operations/independent-browser-sessions.md)

## 相关契约

- [契约规范](../specs/README.md)、[权限矩阵](../specs/zh-CN/platform/permission-matrix.md)、[HTTP 契约](../specs/zh-CN/api/README.md)。
- [Minecraft population and observed playtime](../specs/activity-contract.md) · [在线人数与观测时长](../specs/zh-CN/minecraft-gateway/activity-contract.md)
