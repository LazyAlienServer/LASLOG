# 平台管理员继承全部业务权限

> 对应英文 ADR：[`0003-platform-administrators-inherit-all-business-authority.md`](../../adr/0003-platform-administrators-inherit-all-business-authority.md)

## 决策

平台管理员自动拥有所有 LAS LOG 业务权限和所有管理作用域，不必再逐项获得服务器/项目分配。小团队接受该角色的高影响面，以换取跨域支持和事故处置的简单性。

## 关键后果

- 授予或使用平台管理员是最高风险操作，需要二次认证、强确认、理由和完整审计。
- 至少保留一名可用平台管理员；不能通过普通管理移除最后一名。
- 多名管理员必须使用独立账号和独立 MFA，禁止共享凭据。
- SSO 删除不受平台角色否决；若失去最后可用管理员，走受主机授权的恢复流程，不自动把权限转给他人。

