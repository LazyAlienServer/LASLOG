# 通过 API 使用协作功能

[English](../../collaboration/use-collaboration.md)

项目、作品、公告和投票已有后端 API，但**当前 Web 应用没有这些协作流程的页面**。通知、访客授权或权限诊断不等于项目浏览器、编辑器或投票表单。本指南面向参与者和有权管理资源的人员：请使用获准的 API 客户端，或联系已开放相应后端的实例运维人员。

## 开始前

使用本人当前的 LAS LOG 登录。确认项目、作品、公告或投票的不可变 ID，不要用显示名代替。先读取资源；如有权限或治理查询接口，也一并检查。成员关系、所有者身份、访客授权、可见性及资源生命周期是不同的检查项。写入时依接口要求提供浏览器会话保护、当前版本、明确确认、原因、同次登录的近期密码证据或幂等键。不要在业务请求中填写密码或其他秘密；密码验证在 SSO 完成。

## 选择操作流程

- [管理项目](manage-projects.md)：创建项目、邀请成员并检查可见性与治理状态。
- [发布作品与管理文件](publish-works.md)：准备正文、为私有清单文件指定用途并验证发布。
- [发布并确认公告](publish-announcements.md)：发布确切修订并检查确认记录。
- [管理投票并提交选票](run-polls.md)：准备投票、核对投票资格并验证选票或结果。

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
