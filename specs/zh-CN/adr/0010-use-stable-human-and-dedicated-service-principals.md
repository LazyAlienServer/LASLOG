# 使用稳定的人类主体和专用服务主体

> 对应英文 ADR：[`0010-use-stable-human-and-dedicated-service-principals.md`](../../adr/0010-use-stable-human-and-dedicated-service-principals.md)

## 决策

人类主体使用不可变 SSO `(issuer, sub)`；非人类集成使用独立、可撤销、限作用域的 Service Principal。用户名、显示名、QQ 或 UUID 都不是人类主体键。

## 关键后果

- 主体键可跨改名和资料变化保持稳定，删除后进入终态墓碑。
- 每台 Minecraft 网关有独立服务凭据，不能共享或获得人类管理角色。
- 日志、邀请定向、关系和审计均以稳定主体为准。
- 平台管理员变更、强制移除负责人、新增负责人同意、永久删除请求及备份/保留/删除台账政策变更，仍需近期 SSO 密码认证；ADR-0023 取消 MFA，不取消新鲜度和权限检查。

[ADR-0033](0033-use-laslog-managed-single-gateway-credentials.md)／[W09-A](../minecraft-gateway/gateway-service-credentials-contract.md)已实现每gateway独立随机单凭据／独立keyed摘要、立即停旧、终态撤销、server scope及local current-generation事务核验。人工管理用`platform.gateway.manage`及原登录近期密码，stateless service chain显式不改browser session ID／身份，不授人工token role或游戏准入。
