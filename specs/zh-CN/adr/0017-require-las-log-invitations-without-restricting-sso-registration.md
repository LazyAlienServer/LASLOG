# 要求 LAS LOG 邀请但不限制 SSO 注册


## 决策

每个人首次进入 LAS LOG 都必须使用 LAS LOG 签发的准入邀请，在 SSO 认证后建立访客或成员关系。邀请只控制 LAS LOG，不控制 SSO 在 Minecraft、AlienCommons、Stratum 等其他服务中的账号创建和使用。

共享身份不等于获得内部平台准入，不能自动接纳每个 SSO 主体；反过来也不能让 LAS LOG 控制其他第一方服务的账号创建。另建 LAS LOG 凭据会重复认证并破坏 SSO 职责边界。

## 关键后果

W07-L澄清（2026-10-20）：[成员邀请附加权益](../servers/member-invitation-entitlements-contract.md)保单人入站本人确认，并按ADR-0028新增独立服务器来源，不附任意权限／管理角色。用户确认签发须原login近期密码。验证token／当前账号／target约束的拟成员规则检查仅附加可用服，可用于未入站者但不扩大内容受众。逐服精确当前规则、成员／全部来源／名额／必需效果原子提交；封禁待审归档期限旧规则使首次兑换整体拒绝。旧来源不转换覆盖，已是成员不耗名额，重复不重升成员或复活权益。V32本地753零跳过及133unit+132browser已验；下文W05证据为历史，物理游戏／真实SSO仍开。

W05-A2026-10-12按[契约](../platform/entry-invitation-contract.md)实现basic/member/currentSSO-login-admin/显式entry/target容量unique receipt/firstsecret，无auto-onboard/adminseed。B–G随后交付本地主机/平台/assignment治理；[W05-H](../platform/scoped-invitation-contract.md)现提供sealed访客快照、全部成功或回滚的兑换、独立source assignment及只历史不续期回执。当前本地396项零skip、340PG+6Linux/前端52+50。生产actualowner/成员附服务器规则、完整lifecycle/真实SSO-targethost待完，政策不变。

- 有 SSO 身份但没有有效 LAS LOG 邀请，不能建立首个 LAS LOG 资料或关系。未有 SSO 账号的人可由邀请进入 SSO 注册，随后返回兑换。每次兑换给已认证的不可变 SSO 主体建立独立结果；后续普通登录不需要邀请。
- 成员邀请单人单次。有上限的访客链接可由多个不同的 SSO 主体兑换，也可给已知 LAS LOG 主体增加或延长安全的访客访问，不改变其平台关系。
- 访客升级成员必须主动接受单人成员邀请，沿用原资料和独立作用域分配。
- 只有平台管理员能签发邀请，服务器或项目管理权限不包含平台准入。V1 仅定向给 LAS LOG 已知主体，不复用 SSO 的人工管理用户搜索接口，也不赋予 LAS LOG 管理员 SSO 管理权限。未知新用户使用非定向邀请，除非未来 SSO 提供专用最小权限查询契约。
- 平台成员、访客状态、服务器访问、项目成员和管理角色都是独立的业务事实。
