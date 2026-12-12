# 近期密码验证

[用户操作](../../../docs/zh-CN/account/security-and-minecraft.md) · [浏览器登录](bff-runtime-contract.md) · [V1 认证因素](../adr/0023-use-password-reauthentication-without-mfa-in-v1.md)

密码只在 LAS SSO 输入。LASLOG 保存的是一次验证的结果，不是密码或通用授权。证明从 SSO 实际验证密码时起最多有效 **15 分钟**，只属于发起验证的那次浏览器登录。另一浏览器、同账号的新登录、普通登录回调、令牌刷新或确认弹窗都不能提供或延长它。

## 发起与查询

| 请求 | 结果 |
| --- | --- |
| `POST /api/auth/reauthenticate` | 需要当前身份、精确 `Origin` 和当前会话的 CSRF 证明。建立验证事务，303 跳转到 `/oauth2/authorization/las-sso`。 |
| `GET /api/auth/recent-password` | 仅查询当前登录。返回不缓存的 `{recent,authTime,expiresAt}`；`recent=false` 时两个时间均为 `null`。 |

`returnTo` 只接受不超过 256 字符的规范站内页面路径；不能带查询、片段或外部地址，不能指向 `/api`、`/oauth2`、`/login`、`/logged-out`、`/internal`、`/actuator`、`/minecraft-confirm` 及其下级路径。未传时使用 `laslog.bff.default-return-uri`。请求不接受账号选择、密码、主体或原业务命令。

## 只有原登录能完成验证

1. 建立与 `loginId` 和进程代次关联的五分钟事务。每次登录只有一个当前事务；重新发起时替换旧事务和证明。生成新的 state、nonce 和 PKCE，要求 `prompt=login` 和 `max_age=0`。
2. 在兑换前拒绝错误浏览器、已替换、已消费、过期、正在处理或登录已经结束的回调。持久记录仅保存 state 摘要。令牌交换不占用数据库行锁。
3. 验证 OIDC 签名、发行方、受众、时间和 nonce，并精确匹配原登录的 `issuer`、`sub` 和 `sid`。已验证的主体或 `sid` 不一致时结束原登录，不切换账号。要求 `acr=urn:las:loa:1`、字符串数组 `amr` 包含 `pwd`，且签名的 `auth_time` 为非负整数秒。仅有认证方式声明不够。
4. `auth_time` 不早于事务发起秒，且 `auth_time <= now < auth_time + 900 秒`。事务本身必须未满五分钟。取得锁后和提交前均检查期限，不用 JWT 时钟容差、令牌签发时间或回调延迟延长期限。
5. 成功轮换会话标识和 CSRF 证明后，原子地消费事务并保存证明。保留发起登录，不用重认证结果替换普通身份。旧模式保留原授权客户端，按[凭据保管规则](security-state-contract.md)处理新收到的材料。独立登录不因重认证建立刷新令牌依赖。

## 失效和业务提交

本地记录位于 `laslog.local_password_reauthentication`，不保存密码、原始 state、nonce、PKCE、令牌、客户端密钥、命令或业务权限。退出、精确撤销、到期或[进程重启](../adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)使对应事务和证明不可再用。数据库失败不能转为放行。宿主机 UTC 回拨可能影响纯时间判断，但不会重开已消费事务或恢复已撤销的证明。

返回页面后，用户须重新检查目标并明确提交。每个受保护命令仍需重新核对当前登录、密码证明、业务权限、对象版本和必要的主机确认。前端显示的状态不是许可；无法查询不等于验证成功。V1 不要求 MFA。
