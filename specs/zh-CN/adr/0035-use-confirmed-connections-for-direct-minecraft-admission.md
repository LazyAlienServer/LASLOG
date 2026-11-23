---
status: accepted
---

# 使用已确认连接直接申请 Minecraft 准入

2026-10-28，回顾最初仅临时票据的离线模型及已实现的连接确认状态后，用户接受取消独立 Join Pass 步骤。

- 已认证网关使用 LASLOG 签发的 connection ID、transfer ID 及单调递增 transfer sequence，申请实际目标服准入；不自报人类主体／身份／mode，不携带 bearer pass。
- LASLOG 从已存、有效、经浏览器确认的连接推导身份及 owner，每次转服重核当前 SSO／平台／绑定／legacy 分支以及目标 scope／生命周期／白名单／封禁／访客支持。
- 已确认 OFFLINE 连接就是后端管理的离线认证会话，仅在同一物理网关连接内跨后端复用；断线、绑定结束及相关安全限制使其失效。它不是可转交凭证，也不授目标准入。
- 不再单独签票、交付 secret、换票或消费票，不建立对应 API／表。网页确认仍使用已有单次挑战。
- 准入结果绑定 connection／target／transfer／sequence。原请求重放不能续期或返回过时 ALLOW，新转移重新判定。丢回复须核对当前状态／重新准入，不能视为已物理到达。
- 启用实现时必须显式配置准入决定有效期，本决定不选择生产时长；申请准入不延长既有有限登记连接期限。游戏 liveness／arrival／物理 commit 及撤权协调另行验收。

仅替代 ADR-0011／ADR-0019 及此前网关草案的 Join Pass 要求。离线独占归属、新连接逐次网页确认、标准 offline UUID／存档及逐目标服当前授权保持不变。见 [W09-D](../minecraft-gateway/direct-minecraft-admission-contract.md)，[English](../../adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md)。
