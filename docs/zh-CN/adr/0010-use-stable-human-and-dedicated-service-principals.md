# 使用稳定的人类主体和专用服务主体

> 对应英文 ADR：[`0010-use-stable-human-and-dedicated-service-principals.md`](../../adr/0010-use-stable-human-and-dedicated-service-principals.md)

## 决策

人类主体使用不可变 SSO `(issuer, sub)`；非人类集成使用独立、可撤销、限作用域的 Service Principal。用户名、显示名、QQ 或 UUID 都不是人类主体键。

## 关键后果

- 主体键可跨改名和资料变化保持稳定，删除后进入终态墓碑。
- 每台 Minecraft 网关有独立服务凭据，不能共享或获得人类管理角色。
- 日志、邀请定向、关系和审计均以稳定主体为准。

