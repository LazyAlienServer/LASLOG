# 独立删除台账

本目录提供台账架构的安装和升级 SQL。台账必须是独立的 PostgreSQL 数据库；它不属于业务 Flyway 迁移，应用也不会自动初始化它。角色、外部配置、独立备份、重放和验证边界见[恢复操作规程](../../docs/zh-CN/operations/recovery.md)及[服务器删除规则](../../specs/zh-CN/servers/server-deletion-contract.md)。

新装 `0.2.0-rc.2` 空白站点请从[运行手册](../../docs/zh-CN/operations/runbook.md)开始。按[显式新装规程](../../docs/zh-CN/operations/recovery.md#显式新装)预配两个独立空库及账号，并在解压根按该规程为 `python3 -B deploy/database/laslog_db.py install` 提供全部必需参数。工具用 `schema.sql` 安装格式 3 台账，业务库仍由应用迁移；它不升级或重建已有台账。`schema.sql` 使用 psql 变量 `ledger_id` 和 `ledger_role`；运行时登录角色不得拥有该架构。旧版请用对应发行说明：[0.1.0-rc.2](../../docs/releases/0.1.0-rc.2.md)、[0.1.0-rc.1](../../docs/releases/0.1.0-rc.1.md)；`0.1.0-rc.1` 不含此安装工具。

新建台账使用**格式 3**，采用带类型的 `roots`（`SERVER`／`PROJECT`／`WORK`／`PRINCIPAL_WORKS`）和七参数的 `append_root`；所有类型共用同一台账 UUID、全局序列和头部位置。仅 `WORK` 的 `owner_type` 为 `PERSONAL` 或 `PROJECT`，其余类型均为 `null`。公告和投票的后代记录通过其实际父根核对，不另设根类型。

升级已有台账前，先停止所有写入方并单独备份台账，再由所有者显式执行：**格式 1 → `upgrade-server-roots.sql` → 格式 2 → `upgrade-content-roots.sql` → 格式 3**。格式 2 仅执行后一步；格式 3 不重新初始化或升级。向适用的脚本提供现有 `ledger_id` 和预先创建的 `ledger_role`。保留所有原有根记录及其序号、UUID、头部位置和完整前缀；脚本会拒绝标识错误或前缀不完整的台账。缺少升级或升级不兼容时，运行时拒绝启动，即使旧台账为空。不得对已有台账执行新库初始化，也不得新建标识来绕过不匹配。

`business-checkpoint-upgrade.sql` 是业务迁移使用的源码片段，不要手工执行。启动时，各业务模块必须先重放已验证的台账记录。缺少任一类型的处理方，应用将拒绝启动；不要跳过重放或重建台账。历史演练结果不能证明目标环境已升级。
