# 限制审计可见性并禁止用户冒用

> 对应英文 ADR：[`0013-limit-audit-visibility-and-prohibit-user-impersonation.md`](../../adr/0013-limit-audit-visibility-and-prohibit-user-impersonation.md)

## 决策

审计只在查看者获授权的作用域内公开；管理员不能编辑事件或提前删除，也不能登录为用户或取得用户会话。支持工具只解释判定，不替用户执行。

## 关键后果

- 服务器管理员看到本服务器脱敏来源信号；项目负责人/管理员不能看到 Minecraft IP。
- 项目负责人可看项目业务审计；项目管理员没有通用审计权，只看资源历史和自己的操作回执。
- 平台管理员只有在安全调查中才能查看 30 天内完整 IP；查询/导出本身被审计。
- 审计到期由自动保留流程执行，管理员无修改/提前删除操作。

