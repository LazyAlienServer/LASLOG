# 将服务器抑制台账数据库与业务恢复分开

> 对应英文ADR：[`0030-separate-server-suppression-database-from-business-restores.md`](../../adr/0030-separate-server-suppression-database-from-business-restores.md)

用户于2026-10-20选择复用现有PostgreSQL实例、独立凭据／备份的台账数据库，避免再运维一个数据库服务。独立的是备份恢复生命周期，不强制独立进程。同时确认：hold保留原30天截止，REQUEST／UNHOLD须原login近期密码，CANCEL／HOLD不额外要求。

## 比较与后果

- 不强制第二套PostgreSQL：它增加运维成本，本身也不能证明已恢复最新独立台账。追加文件是备选，非本轮选择。
- 台账显式开通，不由业务Flyway创建；runtime角色只读／调用受限追加函数，不可改删root或重置head。应用不用owner凭据，台账UUID固定于业务备份之外。
- 恢复业务库不能覆盖台账；整实例恢复须先恢复并独立验证最新台账及连续性，缺失／未验证保持隔离。两库同时回滚不能自行证明新鲜度，启动身份／前缀／checkpoint检查不是外部备份新鲜度证明。
- 执行者先提交本地EXECUTING再独立追加，台账I/O不持业务事务，然后只对已验证root幂等清理。失败保持抑制和可重试，不假称完成或允许取消不可逆工作。
- V34业务入站启动须完成外配身份／独立库校验和root重放，不能关闭删除设置绕过；普通探针模式不需台账。全域保留／当前SSO／目标主机恢复放行仍须另验。
- 仅平台管理员治理，绝对30天不可缩短；hold阻执行不停止计时，执行claim后不能取消／hold／恢复复活。待删先明确取消才可恢复，精确版本／理由确认／审计仍必需，无MFA。
- [W07-N](../servers/server-deletion-contract.md)记录已交manifest与本地验收；未来存储／凭据／内容／游戏须先扩展删除重放再开放。
