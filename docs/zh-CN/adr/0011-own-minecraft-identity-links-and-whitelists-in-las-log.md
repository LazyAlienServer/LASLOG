# 在 LAS LOG 持有 Minecraft 身份链接和白名单

> 对应英文 ADR：[`0011-own-minecraft-identity-links-and-whitelists-in-las-log.md`](../../adr/0011-own-minecraft-identity-links-and-whitelists-in-las-log.md)

## 决策

SSO 证明账号身份；LAS LOG 持有 Minecraft UUID 链接、按服务器白名单资格、封禁和访问判定。白名单申请绑定 SSO 账号，不绑定 UUID。

## 关键后果

- 正版 UUID 通过网关短期挑战、浏览器 SSO 登录和确认来绑定；一个 UUID 同时最多一个有效链接，换绑需解除后重新挑战。
- 离线玩家每次登录都完成浏览器认证并取得绑定到连接/服务器/观察到的 UUID+用户名的单次短期通行证，不创建持久离线链接。
- 一个主体可有多个并发离线连接，每条连接独立挑战、通行证、判定和审计。
- 账号删除后移除其 UUID 链接、白名单和封禁；后来的新主体可重新绑定 UUID，不能继承旧权限或处罚。

