# 不把 LAS LOG 业务授权放入 SSO Token


## 决策

SSO token 只证明已认证身份，不携带或授予 LAS LOG 角色、权限、所有权、服务器/项目权限、封禁或白名单状态。LAS LOG 自己存储并判定这些可变事实。

若把业务角色放入身份令牌，尚有效的旧令牌可能保留已撤销的权限，还会让 SSO 发布依赖 LAS LOG 才有的角色模型；项目范围的角色分配也会使令牌膨胀且难以失效。

## 关键后果

- LAS LOG 验证 token 签名、issuer、audience、有效期和稳定 subject 后，再解析本地授权。
- 可携带必要的认证声明，但任何 LAS LOG 接口都不把 token 角色/权限声明当业务权威。
- 本地缓存遵循 [ADR-0006](0006-apply-authorization-reductions-before-success.md) 的权限收紧和主动失效规则。

