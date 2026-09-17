# 受管服务器先归档再永久删除

> 对应英文 ADR：[`0016-archive-managed-servers-before-permanent-deletion.md`](../../adr/0016-archive-managed-servers-before-permanent-deletion.md)

## 决策

服务器必须先归档，平台管理员才能发起永久删除。等待 30 天后删除服务器业务数据和凭据，但不删除用户、项目或全局 UUID 链接，只留最小墓碑和审计。

## 关键后果

- 发起需二次认证和理由；任一平台管理员可取消或 hold。
- 执行删除白名单、封禁、申诉、规则、配置、凭据、服务器公告等依赖数据，删除根由独立台账抑制历史复活。
- 新服务器可复用旧显示名，但必须是全新标识，不继承权限或关系。

