# 受管服务器先归档再永久删除

> 对应英文 ADR：[`0016-archive-managed-servers-before-permanent-deletion.md`](../../adr/0016-archive-managed-servers-before-permanent-deletion.md)

## 决策

服务器必须先归档，平台管理员才能发起永久删除。等待 30 天后删除服务器业务数据和凭据，但不删除用户、项目或全局 UUID 链接，只留最小墓碑和审计。

## 关键后果

- [W07-N／ADR-0030](0030-separate-server-suppression-database-from-business-restores.md)（2026-10-20确认／2026-10-21本地验收）：复用现有PostgreSQL的独立备份台账库，hold保原截止，仅REQUEST／UNHOLD须原login近期密码；CANCEL／HOLD仍须当前平台权限／理由确认版本，无额外密码。[V34服务器root执行重放](../servers/server-deletion-contract.md)已验798 JVM／SDK／BFF／host零跳过及141unit+141browser；真实业务pg_dump恢复不能复活独立已删root。生产台账新鲜度／整实例恢复、通用保留与物理游戏仍独立；下文J删除待完为历史。

- W07-J澄清（2026-10-20）：用户确认归档／恢复均须原login最近15分钟SSO密码、理由确认及精确版本。归档原子关闭待审初始／续期、不新增冷却，保独立权益／封禁／期限；恢复保持入口PAUSED、不复活旧记录。归档中继续按scope处理封禁／解封／申诉，不提供游戏访问。[本地V30验收](../servers/server-archive-contract.md)720项零跳过及125unit+125browser，不开始删除倒计时、不证明物理游戏断开。下文永久删除／抑制／保留流程仍为未实现所属工作。

- 发起需二次认证和理由；任一平台管理员可取消或 hold。
- 执行删除白名单、封禁、申诉、规则、配置、凭据、服务器公告等依赖数据，删除根由独立台账抑制历史复活。
- 新服务器可复用旧显示名，但必须是全新标识，不继承权限或关系。
