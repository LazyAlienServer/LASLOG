---
status: accepted
---

# LASLOG失联时保留既有游戏连接

2026-10-30验证补充：[W09-I](../minecraft-gateway/natural-expiry-contract.md)含短暂受控proxy→LASLOG失联期间自然到期。后端到期pending时既有gameplay保留，恢复通信后执行限制。实测恢复时间不构成有限失联deadline，也不改变本决定。

用户于2026-10-29明确选择：LASLOG不可达时“仅阻止新入服和转服”。

- 已获准入且已建立的游戏连接，不仅因LASLOG通信／当前核验不可用而断开。
- 新登录／入服及每次新目标转服仍须当前LASLOG授权；不可用不给缓存或合成ALLOW，不自动fallback到其他游戏服。
- 网络失败不是ban／账号拒绝／独立物理关闭；pending指令及未知执行继续明确pending。
- 通信恢复后按确切owner指令契约领取执行保留限制；已送达有效收紧仍按要求fence／实际关闭affected gameplay。
- 此策略不承诺LASLOG失联期间有限的物理撤权时限。这是明确可用性选择，不允许把pending收紧标已执行。
- 不因此放过本地journal损坏／容量失败时的新native工作，也不重定义provider物理关闭、SSO密码证据或其他领域授权。

关联：[ADR-0006](0006-apply-authorization-reductions-before-success.md)、[ADR-0036](0036-deliver-game-reductions-through-durable-gateway-commands.md)、[W09-H](../minecraft-gateway/native-closure-recovery-contract.md)。[English](../../adr/0037-preserve-established-gameplay-during-laslog-outages.md)。
