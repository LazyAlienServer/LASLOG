# Independent deletion ledger

Explicit one-time schema for a separate database on the existing PostgreSQL instance. It is not part of business Flyway and is never automatically initialized by the app.

See [operator/recovery procedure](../../docs/server-deletion-operations.md) / [中文规程](../../docs/zh-CN/server-deletion-operations.md) and [W07-N](../../docs/w07-server-deletion-contract.md) for roles, external configuration, independent backups, replay and verification boundaries. `schema.sql` expects psql variables `ledger_id` and `ledger_role`; the runtime login must not own the schema.
