# 要求 LAS LOG 邀请但不限制 SSO 注册

> 对应英文 ADR：[`0017-require-las-log-invitations-without-restricting-sso-registration.md`](../../adr/0017-require-las-log-invitations-without-restricting-sso-registration.md)

## 决策

每个人首次进入 LAS LOG 都必须使用 LAS LOG 签发的准入邀请，在 SSO 认证后建立访客或成员关系。邀请只控制 LAS LOG，不控制 SSO 在 Minecraft、AlienCommons、Stratum 等其他服务中的账号创建和使用。

## 关键后果

- 有 SSO 身份但没有有效 LAS LOG 邀请，不能建立首个 LAS LOG 资料/关系；后续普通登录不需重复邀请。
- 成员邀请单人单次；有上限的访客链接可多人兑换，也可为已有访客增加/延长安全访客权限。
- 访客升级成员必须主动接受单人成员邀请，沿用原资料和独立作用域分配。
- 只有平台管理员签发邀请；V1 定向仅限 LAS LOG 已知主体，不复用 SSO 管理员用户搜索接口。

