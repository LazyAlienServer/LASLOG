# Independent deletion ledger

Explicit one-time schema for a separate database on the existing PostgreSQL instance. It is not part of business Flyway and is never automatically initialized by the app.

See [operator/recovery procedure](../../docs/server-deletion-operations.md) / [中文规程](../../docs/zh-CN/server-deletion-operations.md) and [W07-N](../../docs/w07-server-deletion-contract.md) for roles, external configuration, independent backups, replay and verification boundaries. `schema.sql` expects psql variables `ledger_id` and `ledger_role`; the runtime login must not own the schema.

Fresh databases use **format 3** typed `roots` (`SERVER`/`PROJECT`/`WORK`/`PRINCIPAL_WORKS`) and the seven-argument `append_root`; all kinds share one existing ledger UUID and global sequence/head. Only WORK carries `owner_type` (`PERSONAL`/`PROJECT`); it is null for the other kinds. Announcement/poll descendants are reconciled through their actual parent roots, not invented independent root kinds.

For an existing ledger, stop every writer and independently back up the ledger before explicit owner execution. **Format 1 → `upgrade-server-roots.sql` → format 2 → `upgrade-content-roots.sql` → format 3**. A format 2 ledger runs only the content-roots upgrade; a current format 3 ledger is not freshly provisioned or re-upgraded. Supply the existing `ledger_id` and preprovisioned `ledger_role` to the applicable script. Preserve every original root/sequence, UUID, head and complete prefix; the scripts refuse wrong identity or incomplete prefix. Missing/incompatible upgrade fails runtime startup closed, even for an empty old ledger. Never run fresh provisioning over an existing ledger or create a new identity to bypass a mismatch.

`business-checkpoint-upgrade.sql` is a source fragment for the parent-owned T09 business migration, not an additional migration or operator execution step. Startup dispatches the complete global prefix to actual installed `SuppressionReplay.Owner` implementations before eligible retention/readiness; missing kind owners fail closed. No per-kind database/client/head, fake purge or future kind registration is provided. Existing format-upgrade evidence is historical, not a new execution or production latestness claim. No operator database has been changed by this documentation update.

## 中文：格式与升级边界

新建独立 ledger 使用 **format3**，root 类型仅 SERVER／PROJECT／WORK／PRINCIPAL_WORKS，共享同一 ledger UUID、全局 sequence/head 和完整 prefix。只有 WORK 的 owner_type 为 PERSONAL／PROJECT，其他类型为 null；公告／投票是实际父 root 的后代，不新增虚构 root 类型。

既有库先停所有 writer、独立备份，再由 owner 明确执行：**format1 → upgrade-server-roots.sql → format2 → upgrade-content-roots.sql → format3**。format2 只执行后一步；format3 不重复初始化或升级。使用原 ledger_id／预置运行角色，保留原 root、sequence、identity/head/prefix。identity 错或 prefix 不完整必须拒绝，不能换新 UUID 或对旧库跑 schema.sql 绕过；缺升级时即使旧库为空也 fail closed。业务 Flyway 不创建此独立 schema。完整 replay 由真实 owner 分派，随后才可 retention/readiness。本次只修文档，未执行迁移／数据库操作或证明生产最新性。
