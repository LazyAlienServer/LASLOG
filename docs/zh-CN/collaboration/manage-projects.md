# 管理项目

[协作概览](use-collaboration.md)

使用本人当前 LAS LOG 会话。除受限制者外，活跃平台成员可创建项目；访客不能创建或加入项目，只能在准入和授权均支持时读取对应内容。

## 在网页操作

1. 打开「项目」（`/projects`），选择要查看的项目范围，点击「读取项目第一页」。列表显示你可以查看的项目名称、简介、标识和状态。点击「查看项目资料」进入详情。
2. 在「建立新协作项目」中点击「检查本人项目创建资格」。如果可以创建，填写名称和可选简介，勾选确认后提交。收到回执后记下项目标识。如果没有收到结果，先按原操作键查询，不要重新创建。只有确认需要重试时，才使用页面保留的原命令。
3. `/me/projects` 用于本人的定向邀请；明确查看并接受或拒绝。`/manage/projects` 中先选项目并明确读取治理与当前权限，再进入有权访问的成员、角色、负责人或生命周期面板。可见不等于可写；查看目前状态和版本，按面板要求明确确认。不允许时不能用平台干预替代普通权限。

若需登录或近期密码验证，认证后返回工作台（`/workspace`）。请重新打开项目页，明确选择项目并重新核对当前版本与权限；页面不会保存或自动重放待处理操作。

## 通过 API 接入

1. 先读 `GET /api/v1/me/project-creation`，符合条件时通过 `POST /api/v1/projects` 创建，并保存返回的项目 ID。已有项目可按权限读取 `GET /api/v1/projects/{project}` 及其 `/authority`、`/governance` 视图。
2. 有权管理者通过 `POST /api/v1/projects/{project}/member-invitations` 邀请成员。受邀者通过 `GET /api/v1/me/project-invitations` 查看，再通过 `POST /api/v1/me/project-invitations/{invitation}/response` 明确回复。通过项目成员视图确认结果；待处理邀请不是成员关系。
3. 项目 `/visibility` 和 `/visitor-admission` 接口分别管理可见性与访客准入。成员可见内容不赋予项目成员身份；访客阅读须准入开启且有匹配授权。所有者和角色分配与成员关系不同，各有治理接口。
4. 移除成员前读取 `GET /api/v1/projects/{project}/members/{principal}/removal-impact`，核对目标与所有者保护后再确认提交。归档、暂停与延时永久删除是不同状态；应查具体状态，不以不可见判断删除。

使用确切 ID、当前版本和接口要求的确认、CSRF 与近期密码。遇到冲突先重读并重新判断；成员操作响应丢失时，携原键查 `GET /api/v1/me/project-operations/by-key` 后再决定。独立访客授权见[平台治理](../administration/platform-governance.md)。

## 相关契约

- [项目管理](../../../specs/zh-CN/collaboration/project-management.md)
- [项目可见性](../../../specs/zh-CN/collaboration/project-visibility.md)
