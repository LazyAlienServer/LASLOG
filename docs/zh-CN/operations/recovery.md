# 配置删除台账并恢复 LASLOG

[后端运行手册](runbook.md)

**适用人员：** 对数据库、私有存储和恢复负责的基础设施操作者，不等同于网站管理员。**开始前：** 取得获准隔离目标、兼容可执行 JAR、配对业务备份和整个私有卷、独立保全的最新台账与 WAL／恢复点证据、存储及台账 UUID、当前 SSO／网关安全证据和有关负责人。演练或恢复时阻断普通入站及生产出站。未明确授权，不得对生产台账演练。

## 配置独立台账

1. 在 PostgreSQL 建立不同的台账数据库、不可登录的 schema 所有者和最小权限运行账号。运行口令由外部保护。台账备份／WAL 和恢复责任与普通业务备份／重置独立；共用 PostgreSQL 服务不能证明整实例回滚时的独立性。
2. 生成并保全一个台账 UUID。在正确数据库中用 schema 所有者执行一次 [schema.sql](../../../tools/deletion-ledger/schema.sql)，设置 psql 变量 `ledger_id`、`ledger_role`。用 [format 3 台账工具](../../../tools/deletion-ledger/README.md)；既有台账按 format 1 → 服务器根 → format 2 → 内容根 → format 3 使用已审升级脚本。不可重建台账或改写已应用 SQL；业务 Flyway 不配置台账。
3. 参照[外部配置示例](../../../back-end/laslog-server/config/server-deletion.yml.example)设置 `LASLOG_SUPPRESSION_LEDGER_ID`、`LASLOG_SUPPRESSION_DB_URL`、`LASLOG_SUPPRESSION_DB_USER`、`LASLOG_SUPPRESSION_DB_PASSWORD`、`LASLOG_SUPPRESSION_TIMEOUT_SECONDS`（1–30 秒）。运行账号只有 schema USAGE、表 SELECT、`append_root` EXECUTE，不准直接写入或改 head；单连接池独立于业务 DataSource。即使没有待删对象，业务激活仍要成功重放。

**成功：** 激活业务前启动确认独立库、身份、已验证前缀并成功重放。**失败时：** 库／UUID 错误、前缀不完整、落后本地检查点或重放失败都不要开放入站；不以空台账替换、不覆盖 head，不提升应用为超级用户。

## 核对配对备份并恢复

1. 停止私有卷的唯一写入者，配对取得一致的业务数据库和整个私有卷备份。保留存储 UUID、标记、清单、哈希和安全配置。头像及 QQ 在业务库（`profile_avatars`、`profile_contacts`），不在私有卷。每个头像的标准图上限 320 KiB、缩略图上限 24 KiB；1,000 组最多约 336 MiB 图片数据，另计数据库开销、WAL 和备份。2 MiB 是上传限制，不是落库大小。两张表都受备份加密、访问和到期约束；不记录或缓存私人数据，恢复擦除不能撤回先前披露。
2. 独立验证最新抑制台账 UUID／head、完整前缀及备份／WAL 连续性。整实例恢复时先恢复独立保全的最新台账，不能用随旧业务备份的台账替换。业务库和台账即使自洽也可能共同回滚；无法证实最新性就不开放。
3. 将业务库及配对私有卷还原到**新的隔离资源**，保持匹配的身份。以已审外置设置及密钥启动兼容应用。它在符合条件的共享／业务／安全保留清扫和业务激活之前验证并重放所钉住台账前缀的 SERVER、PROJECT、WORK、PRINCIPAL_WORKS 根。核对公告到期、逾期投票关闭、受保护选票身份关联截止与业务文字保留；父级保留不会暂停固定期限。
4. 对幸存作品、公告及投票附件运行所属存储 SIZE 和 FULL 检查，只按真实删除 intent 与孤儿策略处理。核对被删根、后代、资料文本／头像／联系方式和旧权限不复活，无关对象保留、存活文件字节与清单一致。缺清单／所属方、损坏或部分重放不得就绪或开放。重复重放证明幂等。
5. 核对当前 SSO epoch、密钥、删除状态和旧登录失效，另核网关当前凭据、作用域、封禁、权益、命令版本下限与关闭。删除台账与网关本地日志不能证明这些状态最新；不要重放旧游戏授权或扩展插件依赖。未通过容量、密钥、时钟及当前安全验证保持隔离。
6. 记录非秘密备份／台账标识、各时刻、实际结果和失败。以实际故障时刻、一致恢复点和安全放流时刻验证普通业务 **RPO ≤ 1 小时**及 **RTO ≤ 4 小时**。这是目标，不是已测结果，也不放宽抑制台账最新性要求。本地演练、健康状态或 HTTP 回执均不授生产开放权限。

恢复启用 BFF 的实例时，按 [C2 恢复契约](independent-browser-sessions.md#恢复与回退)另行校验正式流作用域、游标及退役证据。禁止用单库回档撤销已提交的安全状态，也不能切回旧登录模式以绕过恢复闸门。

### 阶段一人员资料与邀请权益

- 从业务备份恢复时设置 `laslog.onboarding.restored-backup=true`，在独立删除台账重放后、允许自动激活前关闭无法证明仍有效的待激活邀请并清除临时同意。普通重启不设置此项；恢复核验完成后，从普通启动配置移除。恢复后不自动补发已关闭附件，不重放旧登录或兑换。
- 头像切换前停掉旧写入者并完成抑制重放。启用入站时设置 `laslog.profile.avatar.backfill-enabled=true`，由应用分批回填并验证 256×256 标准图及 64×64 缩略图，再收紧缩略图非空约束；执行该切换的数据库身份须具有对应表的 `ALTER TABLE` 权限，不为此授予超级用户。已收紧的库恢复后，`laslog.profile.avatar.reverify=true` 重新核图。异常未清除前不开放社区或作用域头像读取，不回退到原图。
- 开放前确认后台 SSO 对账实际运行且非活跃主体容量及积压满足要求；云端失联不等于删除证明。用恢复前后的业务关系、邀请来源、当前及历史 handle、QQ 与双图复核。旧客户端仍带 `redeem.qq` 时不得单独切换严格后端。

**不要把回填开关当作一次性迁移脚本。** 每个新进程都需要头像任务打开读取。已收紧约束的正常启动可直接确认状态；从备份恢复时，`reverify=true` 要配合已启用的任务。健康探针通过不等于资料已开放，另用获准账号验证目录、详情和两种头像。

## 处理卡住的服务器删除或前向修复

平台管理员只能对已归档服务器请求永久删除，原 30 个绝对日不因其他操作重算。REQUEST／UNHOLD 需发起登录的近期密码；CANCEL／HOLD 不另要求密码。各项仍需当前权限、理由、确认及确切版本。逾期 UNHOLD 可立即进入受控处理；无人为立即执行入口。参见[管理服务器](../servers/manage-servers.md)。

有界调度器提交 EXECUTING，追加／验证独立根，再清理所属后代并记录墓碑和必要生命周期事实。台账、所有者或清理失败时保持抑制，修复真实依赖后让有界 worker 按同一身份重试。不要重置映射、关闭触发器、删抑制根或复活请求。不可逆清理后不能用旧 JAR／快照作为安全回滚，继续隔离并以已审的新迁移前向修复。

## 相关契约

- [恢复目标](../../../specs/zh-CN/adr/0005-verify-backups-through-recovery-exercises.md)、[独立台账](../../../specs/zh-CN/adr/0030-separate-server-suppression-database-from-business-restores.md)、[服务器删除](../../../specs/zh-CN/servers/server-deletion-contract.md)、[保留](../../../specs/zh-CN/platform/retention-audit-export-contract.md)、[数据生命周期](../../../specs/zh-CN/engineering/operations-and-data-lifecycle.md)
- [个人资料](../../../specs/zh-CN/platform/profile-contract.md)、[私有作品附件](../../../specs/zh-CN/collaboration/work-management.md)、[物理关闭恢复](../../../specs/zh-CN/minecraft-gateway/native-closure-recovery-contract.md)
