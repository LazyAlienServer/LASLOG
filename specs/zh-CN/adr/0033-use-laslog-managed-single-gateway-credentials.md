---
status: accepted
---

# 采用LASLOG自管的网关单密钥凭据

2026-10-26用户在了解service身份及轮换影响后选择简单第一方案：LASLOG给每个网关独立随机凭据，更换后旧凭据立即失效，不做新旧并存。它与人工SSO登录、游戏目标准入分开。

## 决定

2026-11-03修订：[ADR-0038](0038-discover-gateway-endpoints-and-bind-business-servers.md)以网关端点发现及明确人工业务绑定替代正常手工target-scope配置。支持空网关登记，inventory模式scope由绑定派生；下方凭据／认证决定不变。

- 每个Velocity实例有稳定非人工gateway ID及独立256-bit随机Bearer secret，仅持久化域隔离的密钥化验证摘要及key ID。
- 平台管理员以当前browser权限、发起登录近期密码、明确reason-confirm及版本检查管理网关／允许server集合／签发轮换撤销；服务器管理员不能管理凭据。
- 同时只允许一代凭据，轮换保gateway身份并原子递增generation／revision、替换摘要；网关撤销后不可恢复，新登记用新ID。
- secret仅首次响应交付，幂等重放只返metadata，不返明文／新secret。丢响应须显式按当前版本轮换。
- service请求通过HTTPS携凭据，由凭据推导gateway身份，并在拥有操作的事务中重核current gateway／generation／scope；旧认证／receipt不能绕过当前撤销。browser cookie／SSO身份token不能认证service API。
- server scope仅限制gateway请求，不授玩家权限；登记／native证据／browser确认／当前账号及每目标准入仍独立。

## 后果

更新插件密钥期间可短暂中断service调用，轮换不等自动踢全部在线玩家。不引入自动重叠／续期／人工冒充。摘要密钥备份轮换及生产TLS配置仍属运维，其他route／lifetime／nativecommit决定不变。

见[实现契约](../minecraft-gateway/gateway-service-credentials-contract.md)，[English](../../adr/0033-use-laslog-managed-single-gateway-credentials.md)。
