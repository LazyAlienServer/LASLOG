# ADR-0024：业务后端重启后重新建立浏览器登录

- 决定日期：2026-10-02
- 状态：已接受，适用于 V1 单实例的 独立浏览器会话。

## 决定

LASLOG 进程真正重启后，上一启动代次的登录、浏览器绑定、未完成的登录和重认证事务、近期密码证明全部失效。必须在接受流量前完成失效处理。旧 Cookie 或迟到的回调不能恢复这些状态。

用户重新通过顶层 SSO 授权码和 PKCE 流程登录。如果 SSO 主会话仍有效，普通登录可能无需再次输入密码；高风险操作仍须在新登录内取得[近期密码证明](../web-security/password-evidence-contract.md)。

**关闭浏览器不等于后端重启。** `persist=true` 只允许浏览器关闭后保留 Cookie。服务端仍执行原空闲和绝对截止，`/me/security` 显示的是浏览器登录，不是物理设备。按 [独立浏览器会话部署指南](../../../docs/zh-CN/operations/independent-browser-sessions.md)核对期限和签名覆盖；持久 Cookie 也不能跨重启恢复登录。

## 理由与取舍

跨重启保留登录需要同时恢复浏览器关联及完整撤销状态。只恢复登录、丢弃撤销关联会让仍可用的登录失去撤销路径。单实例选择重新认证，不引入跨重启或多实例登录恢复。

## 必须保留的行为

- 重启不重置撤销同步游标，保留[已接受的已知令牌撤销作业、安全屏障和重放回执](../web-security/security-state-contract.md)。独立浏览器会话不使用持续访问／刷新令牌。
- 重启不是全局退出，不重置 SSO 会话、成员关系、角色或白名单。已建立的游戏连接遵守[失联规则](0037-preserve-established-gameplay-during-laslog-outages.md)。
- [校正宿主机时间](../web-security/bff-runtime-contract.md#v1-host-utc)本身不是进程换代。不得借重启重算期限、丢弃审计或自动重放命令。

[历史实现与验证](../implementation/web-security/history-through-v70.md)
