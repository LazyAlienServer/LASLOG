# 使用稳定的人类主体和专用服务主体


## 决策

人类主体使用不可变 SSO `(issuer, sub)`；非人类集成使用独立、可撤销、限作用域的 Service Principal。用户名、显示名、QQ 或 Minecraft UUID 都不是人类主体键。浏览器草稿只用当前入站响应中的 LASLOG `principalId`（对应唯一的 `(issuer, sub)`）作为本源内非授权性分区键，不保留原始 SSO 标识或登录证明；更换账号不会读出原账号草稿。

邮箱同样不是人类主体键。Velocity 插件、定时任务和后端组件不得共用平台管理员账号：这会破坏最小权限、单独撤销和可靠的操作者审计。长期登录也不能独立允许不可逆或平台级操作，以免无人照看或被盗会话保留过高权限。

## 关键后果

- 主体键可跨改名和资料变化保持稳定，删除后进入终态墓碑。
- 每个服务主体须有独立凭据、最小能力范围、轮换、撤销和审计身份，不能登入人类管理界面或冒用用户。SSO 身份令牌可携带稳定主体、认证时间及认证保证级别，但所有业务权限仍由 LAS LOG 本地解析。
- 日志、邀请定向、关系和审计均以稳定主体为准。
- 平台管理员变更、强制移除负责人、新增负责人同意、永久删除请求及备份/保留/删除台账政策变更，仍需近期 SSO 密码认证；ADR-0023 取消 MFA，不取消新鲜度和权限检查。

[ADR-0033](0033-use-laslog-managed-single-gateway-credentials.md)／[W09-A](../minecraft-gateway/gateway-service-credentials-contract.md)已实现每gateway独立随机单凭据／独立keyed摘要、立即停旧、终态撤销、server scope及local current-generation事务核验。人工管理用`platform.gateway.manage`及原登录近期密码，stateless service chain显式不改browser session ID／身份，不授人工token role或游戏准入。
