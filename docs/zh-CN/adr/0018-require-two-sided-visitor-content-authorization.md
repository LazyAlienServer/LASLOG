# 要求访客内容双侧授权

> 对应英文 ADR：[`0018-require-two-sided-visitor-content-authorization.md`](../../adr/0018-require-two-sided-visitor-content-authorization.md)

## 决策

访客读取受保护内容必须同时满足：内容所有者/管理者开启访客准入，以及平台管理员签发且仍有效的匹配 Visitor Access Assignment。缺少任一侧默认拒绝。

## 关键后果

- `platform.content.read` 属于平台成员能力，永不授予访客。
- 项目负责人控制项目准入；个人作品所有者控制作品准入；公告/投票管理者控制单条受众；平台管理员控制具体访客、作用域和到期时间。
- 内容读取不产生投票或服务器资格；`poll.vote`、`server.access.qualify` 都必须独立配置和判定，资格也不等于白名单。

