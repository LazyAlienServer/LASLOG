# 独立删除账本

本目录提供一次性架构初始化脚本，须显式对现有 PostgreSQL 实例上的独立数据库执行。它不属于业务 Flyway 迁移，应用也不会自动初始化它。

角色、外部配置、独立备份、重放和验证边界见[恢复操作规程](../../docs/zh-CN/operations/recovery.md)及 [W07-N](../../specs/zh-CN/servers/server-deletion-contract.md)。`schema.sql` 需要 psql 变量 `ledger_id` 和 `ledger_role`；运行时登录角色不得拥有该架构。

新建账本使用**格式 3**，采用带类型的 `roots`（`SERVER`／`PROJECT`／`WORK`／`PRINCIPAL_WORKS`）和七参数的 `append_root`；所有类型共用同一账本 UUID、全局序列和头部位置。仅 `WORK` 的 `owner_type` 为 `PERSONAL` 或 `PROJECT`，其余类型均为 `null`。公告和投票的后代记录通过其实际父根核对，不另设根类型。

升级已有账本前，先停止所有写入方并单独备份账本，再由所有者显式执行：**格式 1 → `upgrade-server-roots.sql` → 格式 2 → `upgrade-content-roots.sql` → 格式 3**。格式 2 仅执行后一步；格式 3 不重新初始化或升级。向适用的脚本提供现有 `ledger_id` 和预先创建的 `ledger_role`。保留所有原有根记录及其序号、UUID、头部位置和完整前缀；脚本会拒绝标识错误或前缀不完整的账本。缺少升级或升级不兼容时，运行时拒绝启动，即使旧账本为空。不得对已有账本执行新库初始化，也不得新建标识来绕过不匹配。

`business-checkpoint-upgrade.sql` 是由上层负责的 T09 业务迁移所用的源码片段，不是额外迁移，也不是运维执行步骤。启动时，完整的全局前缀会分派给实际安装的 `SuppressionReplay.Owner` 实现，之后才允许执行保留期处理并进入就绪状态；任何类型缺少负责方都会拒绝启动。不提供按类型拆分的数据库、客户端或头部位置，不提供虚假的清除操作，也不预注册未来类型。已有格式升级证据仅供历史参考，不表示本次运行了升级，也不证明生产环境已处于最新状态。本次文档更新未改动任何运维数据库。
