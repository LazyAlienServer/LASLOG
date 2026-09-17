# 合并角色候选权限，但单独评估业务限制

> 对应英文 ADR：[`0009-combine-role-grants-and-evaluate-business-restrictions-separately.md`](../../adr/0009-combine-role-grants-and-evaluate-business-restrictions-separately.md)

## 决策

先合并主体拥有的基线、成员、系统角色、作用域分配和访客分配，再独立检查 SSO/平台状态、封禁、生命周期、到期、受众和其他业务限制。拥有角色不等于无条件允许。

## 关键后果

- 权限键稳定、可测试；资源作用域由资源服务推导。
- 访客内容读取使用“内容准入 + 平台管理员分配”双门槛；权限减少立即生效。
- 白名单、投票资格、项目成员和服务器访问保持独立事实，不因某一角色自动推导。

