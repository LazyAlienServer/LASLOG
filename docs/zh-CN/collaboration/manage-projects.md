# 管理项目

[协作概览](use-collaboration.md)

使用本人当前 LAS LOG 会话。除受限制者外，活跃平台成员可创建项目；访客不能创建或加入项目，只能在准入和授权均支持时读取对应内容。

## 在网页操作

1. 打开「项目」（`/projects`），可按项目关系、类型和业务状态筛选，再点「读取项目第一页」。未分类是明确结果，不是准备中。点击「查看项目资料」进入详情。
2. 在「建立新协作项目」点「检查本人项目创建资格」。有资格时填写名称和可选简介，选择不可更改的长期型或工程型，以及「准备中」或「进行中」作为初始业务状态。勾选确认后点「明确创建项目」。没有回执时先按原操作键检查，勿另建项目。
3. 在「我的项目邀请」（`/me/projects`）点「读取项目邀请第一页」，检查对应邀请，选择接受或拒绝，勾选确认后点「明确提交本人回应」。接受只建立成员关系，不授予项目角色或负责人身份。
4. 从对应项目的「设置」进入此项目治理并检查当前权限。负责人和在任、有资格的管理员可以日常管理；管理员只能查看日常业务审计。任免、负责人集合、可见性、归档与删除仍由负责人办理。全平台「项目管理」（`/manage/projects`）只供当前平台管理员介入和审阅，不替代项目内部管理。看得到不等于可以修改，遭拒时不要改走干预流程。

项目详情点「明确读取当前项目资料」，再点「检查业务状态操作权限」。未分类时，仅负责人可预览受影响的管理员任期，选择实际当前状态和不可变的类型，并在有影响时明确确认。负责人及有效项目管理员可变更已分类项目的业务状态；完成可备注，重开只回到进行中。完成不归档也不冻结。若检查或提交被拒，请重新读取，不用平台干预代替。

若需登录或近期密码验证，认证后返回工作台（`/workspace`）。请重新打开项目页，明确选择项目并重新核对当前版本与权限；页面不会保存或自动重放待处理操作。

## 通过 API 接入

1. 先读 `GET /api/v1/me/project-creation`，符合条件时通过 `POST /api/v1/projects` 创建，并保存返回的项目 ID。已有项目可按权限读取 `GET /api/v1/projects/{project}` 及其 `/authority`、`/governance` 视图。
2. 有权管理者通过 `POST /api/v1/projects/{project}/member-invitations` 邀请成员。受邀者通过 `GET /api/v1/me/project-invitations` 查看，再通过 `POST /api/v1/me/project-invitations/{invitation}/response` 明确回复。通过项目成员视图确认结果；待处理邀请不是成员关系。
3. 项目 `/visibility` 和 `/visitor-admission` 接口分别管理可见性与访客准入。访客阅读须准入开启且有匹配授权。管理员候选在 `/administrator-assignment-targets`，精确任命在 `/administrator-assignments`。退役角色历史和原操作回执仍有各自保留和读取范围，不是当前授权。
4. 移除成员前读取 `GET /api/v1/projects/{project}/members/{principal}/removal-impact`，核对目标与所有者保护后再确认提交。归档、暂停与延时永久删除是不同状态；应查具体状态，不以不可见判断删除。

使用确切 ID、当前版本和接口要求的确认、CSRF 与近期密码。遇到冲突先重读并重新判断；成员操作响应丢失时，携原键查 `GET /api/v1/me/project-operations/by-key` 后再决定。独立访客授权见[平台治理](../administration/platform-governance.md)。

## 相关契约

- [项目管理](../../../specs/zh-CN/collaboration/project-management.md)
- [项目可见性](../../../specs/zh-CN/collaboration/project-visibility.md)
