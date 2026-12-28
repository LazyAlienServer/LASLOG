# 使用协作功能

[当前源码的社区页面](../community-workspace.md)提供项目、作品、公告和投票入口。通知、访客授权和权限诊断不授予编辑、文件上传或投票权限。实际站点提供的入口以所用制品和已启用功能为准。

## 开始前

用本人账号登录 LASLOG，先检查要操作的项目和当前权限。看得到项目不代表已加入，也不代表可以编辑。需要验证密码时，只在 SSO 页面输入。

通过 API 操作时，按资源 ID（不是显示名）核对目标及权限，按接口要求提供会话保护、当前版本、确认、理由、同次登录的近期密码凭证或幂等键。不要在请求中填写密码或其他秘密。

## 选择操作流程

- [管理项目](manage-projects.md#在网页操作)：查看或创建项目、回复邀请、按权限管理成员和项目设置。
- [发布作品与管理文件](publish-works.md)：准备正文、管理私有文件并核对发布结果。
- [发布并确认公告](publish-announcements.md)：发布指定修订并核对确认记录。
- [管理投票并提交选票](run-polls.md)：核对投票资格并检查本人选票或结果。

平台干预与敏感内容调查有独立 API 和审计要求，不替代日常资源权限。不要用干预接口绕过普通拒绝。

## 遇到问题

- **不可见或被拒绝：** 核对登录、资源范围、资格和生命周期。收到安全的未找到响应时，不要据此推断资源是否存在或尝试其他 ID。
- **版本或状态冲突：** 重新读取，对照原始意图检查新状态，明确确认调整后的动作。刷新或重新认证不会使过期操作变得有效。
- **响应丢失：** 若该领域提供操作查询，使用原操作键查询；也可先读取归属资源再判断。不要另发一次变更来试探第一次是否成功。

成员治理及访客授权另见[平台治理](../administration/platform-governance.md)。

## 相关契约

- [项目管理](../../../specs/zh-CN/collaboration/project-management.md)和[项目可见性](../../../specs/zh-CN/collaboration/project-visibility.md)
- [作品管理](../../../specs/zh-CN/collaboration/work-management.md)
- [公告管理](../../../specs/zh-CN/collaboration/announcement-management.md)
- [投票管理](../../../specs/zh-CN/collaboration/poll-management.md)
