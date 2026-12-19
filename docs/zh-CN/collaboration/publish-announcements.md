# 发布并确认公告

[协作概览](use-collaboration.md)

**仅 API：没有网页公告列表、发布或确认入口。** 以下步骤供获准的接入人员使用。用本人 LASLOG 登录，核对平台、服务器或项目范围；能读取公告不代表能管理公告。

1. 按 `scopeKind` 和适用的 `scopeId` 查询 `GET /api/v1/announcements`。有权管理者通过 `POST /api/v1/announcements` 创建草稿，保存 ID，检查其 `/authority` 和 `/draft`。发布前决定受众、到期时间以及是否要求确认。附件归可编辑草稿或修订草稿所有，不归任意已发布版本所有。
2. 使用当前版本和 `PUBLISH` 调用 `POST /api/v1/announcements/{id}/commands` 生成发布修订。以目标受众身份读取 `GET /api/v1/announcements/{id}`，核对范围、修订与展示。保存草稿不等于发布；更正生成单独修订；到期、归档及撤回可能停止展示。
3. 要求确认时，通过 `POST /api/v1/announcements/{id}/acknowledgements` 提交实际展示的 `revisionId` 和 `confirmed:true`。用 `GET /api/v1/announcements/{id}/acknowledgements/self` 核对。确认旧版不代表确认更正后的内容。

写入需要原幂等键及当前浏览器会话保护。版本过期时先重读再确认，响应丢失时携原键查询 `GET /api/v1/me/announcement-operations/by-key`。撤回内容调查须单独授权，不属于普通读取。

## 相关契约

- [公告管理](../../../specs/zh-CN/collaboration/announcement-management.md)
