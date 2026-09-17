# 约束 SSO 生命周期传播并终结已删除主体

> 对应英文 ADR：[`0015-bound-sso-lifecycle-propagation-and-terminalize-deleted-principals.md`](../../adr/0015-bound-sso-lifecycle-propagation-and-terminalize-deleted-principals.md)

## 决策

SSO 权威决定主体能否使用第一方服务。SSO 本地立即冻结/限制；运行中的 LAS LOG 通过持久事件和权威查询，最多一分钟内执行 service-access 拒绝。不要求所有业务服务同步确认，也不在每个请求都查询 SSO。

## 关键后果

- 事件持久可重试，LAS LOG 幂等按版本应用；观察缺失/过期时查询 SSO，过期状态不能被恢复服务延长。
- 观察到拒绝后失效本地会话/缓存并断开受影响 Minecraft 连接；依赖故障本身不单独断开已建立连接。
- deletion-pending 保留角色、成员、负责人、UUID、白名单和封禁，取消后可在新登录恢复；永久删除终结主体、删除个人作品/附件并移除 UUID 链接、白名单和封禁。
- 共享项目内容保留 `已删除用户` 署名；唯一负责人项目归档；服务器失去唯一管理员时由平台管理员接管。

