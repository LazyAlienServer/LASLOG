# 管理项目

[English](../../collaboration/manage-projects.md) · [协作概览](use-collaboration.md)

当前 Web 应用的项目操作仅通过 API 提供。使用获准的客户端和本人当前 LAS LOG 会话。除受创建限制者外，活跃平台成员可创建项目；访客不能创建或加入项目。

1. 先读 `GET /api/v1/me/project-creation`，符合条件时通过 `POST /api/v1/projects` 创建，并保存返回的项目 ID。已有项目可按权限读取 `GET /api/v1/projects/{project}` 及其 `/authority`、`/governance` 视图。
2. 有权管理者通过 `POST /api/v1/projects/{project}/member-invitations` 邀请成员。受邀者通过 `GET /api/v1/me/project-invitations` 查看，再通过 `POST /api/v1/me/project-invitations/{invitation}/response` 明确回复。通过项目成员视图确认结果；待处理邀请不是成员关系。
3. 项目 `/visibility` 和 `/visitor-admission` 接口分别管理可见性与访客准入。成员可见内容不赋予项目成员身份；访客阅读须准入开启且有匹配授权。所有者和角色分配与成员关系不同，各有治理接口。
4. 移除成员前读取 `GET /api/v1/projects/{project}/members/{principal}/removal-impact`，核对目标与所有者保护后再确认提交。归档、暂停与延时永久删除是不同状态；应查具体状态，不以不可见判断删除。

使用确切 ID、当前版本和接口要求的确认、CSRF 与近期密码。遇到冲突先重读并重新判断；成员操作响应丢失时，携原键查 `GET /api/v1/me/project-operations/by-key` 后再决定。独立访客授权见[平台治理](../administration/platform-governance.md)。

## 相关契约

- [项目管理](../../../specs/zh-CN/collaboration/project-management.md)
- [项目可见性](../../../specs/zh-CN/collaboration/project-visibility.md)
