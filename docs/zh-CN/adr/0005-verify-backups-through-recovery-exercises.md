# 通过恢复演练验证备份

> 对应英文 ADR：[`0005-verify-backups-through-recovery-exercises.md`](../../adr/0005-verify-backups-through-recovery-exercises.md)

## 决策

可恢复性必须通过实际隔离恢复证明，而不能只看备份任务成功。初始运维目标为 RPO 15 分钟、RTO 4 小时；保留 14 份日备份、8 份周备份、12 份月备份和至少 30 天 PostgreSQL WAL。

## 关键后果

- 每月自动检查备份完整性、WAL 连续性和恢复密钥可用性。
- 每季度以及数据库/备份系统重大变更后做完整隔离演练：恢复 PostgreSQL/MongoDB、重放删除抑制、重建 Redis、启动兼容版本并验证关键业务。
- 演练至少包含一个永久删除根；不得连接生产邮件、Minecraft、webhook 或用户，临时数据和凭据随后销毁。

