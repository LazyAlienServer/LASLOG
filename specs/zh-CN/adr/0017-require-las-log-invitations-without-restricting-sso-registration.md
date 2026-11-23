# 要求 LAS LOG 邀请但不限制 SSO 注册

> 对应英文 ADR：[`0017-require-las-log-invitations-without-restricting-sso-registration.md`](../../adr/0017-require-las-log-invitations-without-restricting-sso-registration.md)

## 决策

每个人首次进入 LAS LOG 都必须使用 LAS LOG 签发的准入邀请，在 SSO 认证后建立访客或成员关系。邀请只控制 LAS LOG，不控制 SSO 在 Minecraft、AlienCommons、Stratum 等其他服务中的账号创建和使用。

## 关键后果

W07-L澄清（2026-10-20）：[成员邀请附加权益](../servers/member-invitation-entitlements-contract.md)保单人入站本人确认，并按ADR-0028新增独立服务器来源，不附任意权限／管理角色。用户确认签发须原login近期密码。验证token／当前账号／target约束的拟成员规则检查仅附加可用服，可用于未入站者但不扩大内容受众。逐服精确当前规则、成员／全部来源／名额／必需效果原子提交；封禁待审归档期限旧规则使首次兑换整体拒绝。旧来源不转换覆盖，已是成员不耗名额，重复不重升成员或复活权益。V32本地753零跳过及133unit+132browser已验；下文W05证据为历史，物理游戏／真实SSO仍开。

W05-A2026-10-12按[契约](../platform/entry-invitation-contract.md)实现basic/member/currentSSO-login-admin/显式entry/target容量unique receipt/firstsecret，无auto-onboard/adminseed。B–G随后交付本地主机/平台/assignment治理；[W05-H](../platform/scoped-invitation-contract.md)现提供sealed访客快照、全部成功或回滚的兑换、独立source assignment及只历史不续期回执。当前本地396项零skip、340PG+6Linux/前端52+50。生产actualowner/成员附服务器规则、完整lifecycle/真实SSO-targethost待完，政策不变。

- 有 SSO 身份但没有有效 LAS LOG 邀请，不能建立首个 LAS LOG 资料/关系；后续普通登录不需重复邀请。
- 成员邀请单人单次；有上限的访客链接可多人兑换，也可为已有访客增加/延长安全访客权限。
- 访客升级成员必须主动接受单人成员邀请，沿用原资料和独立作用域分配。
- 只有平台管理员签发邀请；V1 定向仅限 LAS LOG 已知主体，不复用 SSO 管理员用户搜索接口。
