# 配置删除台账并恢复 LASLOG

[后端运行手册](runbook.md) · [建空台账](#显式新装) · [只读升级预检](#只读升级预检) · [备份与恢复](#核对配对备份并恢复) · [删除卡住](#处理卡住的服务器删除或前向修复)

由负责数据库、私有存储与恢复的基础设施人员操作，不等同于网站管理员。全新站点从[新装](#显式新装)开始，不需要旧站备份。**仅升级、演练和恢复**需要兼容应用、配对业务及整个私有卷备份、独立保全的最新台账与 WAL／恢复点、存储及台账 UUID、当前 SSO／网关安全证据和有关负责人。演练与恢复使用获准的新隔离目标并限制出入站，不以生产台账演练。

<a id="配置独立台账"></a>
## 新装与升级预检

从核验过 `SHA256SUMS` 的 [0.2.0-rc.2 候选包](../../releases/0.2.0-rc.2.md) **解压根目录**操作，不需要源码；其他版本请查各自的随包手册。整套部署需要 Python 3.11+；独立数据库检查命令支持 Python 3.10+。使用原版 PostgreSQL 18.4 `psql`，目标必须是 PostgreSQL 18.4 主库。维护时停止应用、后台作业和其他数据库写入者，断开两个目标库的其他客户端并阻断重连。安装只指向获准的新空库，演练只指向新隔离资源，不指向线上站点。升级目标也须先经授权隔离；显式数字回环地址和端口不代替人工核对集群身份。

以随包 `deploy/database/pg_service.conf.example` 为起点，在解压目录外建立 `0600` 的实际服务配置。`[laslog_business]` 供应用迁移和处理业务，`[laslog_ledger]` 供运行时记台账；库名、登录和密码必须不同。使用 `127.0.0.1` 或 `::1` 和实际端口（模板端口不是默认值）。初装另需 `[laslog_ledger_admin]`，它连接同一台账端点，能 `SET ROLE` 到预建的不可登录所有者。

自动配置时，各服务条目只填 `host`、`port`、`dbname`、`user`、`passfile`；各运行账号和安装账号用单独的 `0600` 文件，每个只保留一条精确 `主机:端口:库名:用户名:口令` 记录，不用通配符。`:` 与 `\` 按 PostgreSQL 密码文件规则转义。仅独立数据库工具可按情形使用获准的本机认证；不要把密码写入服务文件、命令行或日志。`$PSQL`、`$SERVICE_FILE` 使用绝对路径，`$LEDGER_ID` 使用独立保全的规范小写非零 UUID，不是凭据。

### 显式新装

新站的两个空库和最小权限账号可手工建立，也可在已获准的 PostgreSQL 主库用[包内可选预配工具](independent-browser-sessions.md#可选只为新站预配空数据库)。预配不执行本节的台账安装，也不用于已有站点或恢复。

1. 由基础设施操作者在准确目标上预建两个完全空的专用数据库（不含自定义 schema、对象或扩展）。业务登录需要库的 `CREATE` 以及 `public` 的 `USAGE`／`CREATE`，以便应用创建 `public.flyway_schema_history` 和 `laslog` schema。台账所有者需要其库的 `CREATE`；台账运行登录可连接，但不拥有库、schema 或表，没有库的 `CREATE`，不是超级用户，不继承所有者。独立保存台账备份、WAL、UUID 和恢复点；共用集群的两个库并不能防止实例级共同回滚。初装不修改旧库，不创建数据库或账号，不写应用配置。
2. 明确确认只初始化**全新的**空台账。工具重用 `tools/deletion-ledger/schema.sql`，在同一事务中创建格式 3、授予最小权限并核对 UUID／空 head；失败则回滚。网络中断导致提交结果不明时，先只读检查，不能盲重试。

   把下面的所有者、台账运行账号换成实际预建的角色；运行账号须与 `[laslog_ledger]` 的 `user` 一致。

   ```sh
   python3 -B deploy/database/laslog_db.py install --psql "$PSQL" --service-file "$SERVICE_FILE" \
     --ledger-id "$LEDGER_ID" --ledger-owner laslog_ledger_owner --ledger-role laslog_ledger_app --confirm clean-install
   ```

3. 成功为 `LEDGER_FORMAT=3 LEDGER_HEAD=0 BUSINESS=EMPTY`。业务库保持空白，**由应用 Flyway 迁移**。在受保护的外置配置填业务 `LASLOG_DB_URL`、`LASLOG_DB_USER`、`LASLOG_DB_PASSWORD` 和台账 `LASLOG_SUPPRESSION_LEDGER_ID`、`LASLOG_SUPPRESSION_DB_URL`、`LASLOG_SUPPRESSION_DB_USER`、`LASLOG_SUPPRESSION_DB_PASSWORD`、`LASLOG_SUPPRESSION_TIMEOUT_SECONDS`（1–30 秒），参照[外部设置](configuration.md)。业务的 Flyway 历史必须位于 `public`；不要开启 baseline 或更换历史位置。台账连接独立于业务 DataSource；业务激活前，即使台账为空也须验证并完成应用重放。

### 只读升级预检

```sh
python3 -B deploy/database/laslog_db.py preflight --psql "$PSQL" --service-file "$SERVICE_FILE" --ledger-id "$LEDGER_ID"
```

- 工具从同批核心 JAR 的 `db/migration/` 读取正式清单，校验已应用的次序、名称、类型、脚本、Flyway 校验和与成功状态。已发布 RC4 目标为 V88；当前候选目标为 V105，均无 V72。`PREFLIGHT_OK` 时可查看业务当前版本、台账格式／head 和业务重放位置。`NOT_RECORDED` 表示早于 V34 或尚无成功重放记录，不是重放完成。记录落后时由兼容应用按已保全前缀重放；UUID 不匹配、记录领先或前缀不完整则阻断。
- V79/V80 的正式脚本是人员资料与邀请权益；早期同号活动统计实验、其他应用的历史、失败／跳号／未来版本、或存在业务对象但缺失正常 Flyway 历史的旧库均不能直接接续。停止并保留现场，另审数据迁移方案；不执行 `repair`、`baseline`，不改校验和、不补造历史、不导入 OP 或参考 BFF 的迁移。
- 格式 1、2 只识别，不自动更新。先独立保全台账并停止所有写入者，确认外部证据后，由所有者使用已审 `tools/deletion-ledger/upgrade-server-roots.sql`（仅 1 → 2）与 `tools/deletion-ledger/upgrade-content-roots.sql`（仅 2 → 3），提供原 `ledger_id` 和现有 `ledger_role`。格式 3 不执行旧脚本，也不要把空台账用作替代。升级后重新预检，成功后才在隔离状态用应用执行 Flyway 并核对重放。`business-checkpoint-upgrade.sql` 属于迁移源码片段，不能手工执行。
- `PREFLIGHT_OK` 只证明已应用的迁移是合法前缀；不证明到达目标版本、台账已重放、备份最新、停写仍保持或应用就绪。正式 RC1 V105 切换前应看到 `BUSINESS=V105 TARGET=V105`、`FLYWAY_PENDING=0`、`LEDGER_FORMAT=3`，人工比较 `BUSINESS_CHECKPOINT` 与独立见证的最新 `LEDGER_HEAD`，要求 `REPLAY_PENDING=0` 且配对私有卷标记吻合；不重复分段。正式 RC4 V88 必须另行[离线分段升级](project-governance-impact.md#从-rc4-v88-离线分段升级)，不靠启动新版跳过中间复核。

经审核决定更新旧台账时，可使用同一个受保护服务文件中的 `[laslog_ledger_admin]`。先确认连接目标、原 UUID 和原运行角色；格式 2 **跳过第一条**，格式 3 不执行任一条。下面的 `laslog_ledger_owner`、`laslog_ledger_app` 换成现有角色名；第一条失败时停止，不运行第二条。

```sh
PGSERVICEFILE="$SERVICE_FILE" "$PSQL" -X -w -d 'service=laslog_ledger_admin' -v ON_ERROR_STOP=1 \
  -v ledger_id="$LEDGER_ID" -v ledger_role=laslog_ledger_app \
  -c 'SET ROLE laslog_ledger_owner' -f tools/deletion-ledger/upgrade-server-roots.sql
PGSERVICEFILE="$SERVICE_FILE" "$PSQL" -X -w -d 'service=laslog_ledger_admin' -v ON_ERROR_STOP=1 \
  -v ledger_id="$LEDGER_ID" -v ledger_role=laslog_ledger_app \
  -c 'SET ROLE laslog_ledger_owner' -f tools/deletion-ledger/upgrade-content-roots.sql
```

两个格式切换各自使用一个事务；如果状态停在格式 2，从当前状态复核后只执行第二条。不要还原旧 header 或重新初始化。

## 核对配对备份并恢复

**日常备份：**按第 1–2 步取得同一停写点的业务和私有卷备份以及独立保全的台账最新证据；异机加密保存对应版本、配置、密钥、卷／台账 UUID、恢复点和校验清单。只有隔离环境按余下步骤实际恢复并验证后，才可视为可恢复备份。**确需回档时，先关闭入口并阻断生产出站。** 核对当前安全状态使用独立证据；如需重接实际身份服务，须在审查通过后仅开放获准的必要路径，不恢复普通入站、游戏或通知出站来做验证。

1. 停止私有卷的唯一写入者，配对取得一致的业务数据库和整个私有卷备份。保留存储 UUID、标记、清单、哈希和安全配置。头像及 QQ 在业务库（`profile_avatars`、`profile_contacts`），不在私有卷。每个头像的标准图上限 320 KiB、缩略图上限 24 KiB；1,000 组最多约 336 MiB 图片数据，另计数据库开销、WAL 和备份。2 MiB 是上传限制，不是落库大小。两张表都受备份加密、访问和到期约束；不记录或缓存私人数据，恢复擦除不能撤回先前披露。
2. 独立验证最新抑制台账 UUID／head、完整前缀及备份／WAL 连续性。整实例恢复时先恢复独立保全的最新台账，不能用随旧业务备份的台账替换。业务库和台账即使自洽也可能共同回滚；无法证实最新性就不开放。
3. 将业务库及配对私有卷还原到**新的隔离资源**，保持匹配的身份。以已审外置设置及密钥启动兼容应用。它在符合条件的共享／业务／安全保留清扫和业务激活之前验证并重放所钉住台账前缀的 SERVER、PROJECT、WORK、PRINCIPAL_WORKS 根。核对公告到期、逾期投票关闭、受保护选票身份关联截止与业务文字保留；父级保留不会暂停固定期限。
4. 对幸存作品、公告及投票附件运行所属存储 SIZE 和 FULL 检查，只按真实删除 intent 与孤儿策略处理。核对被删根、后代、资料文本／头像／联系方式和旧权限不复活，无关对象保留、存活文件字节与清单一致。缺清单／所属方、损坏或部分重放不得就绪或开放。重复重放证明幂等。
5. 核对当前 SSO epoch、密钥、删除状态和旧登录失效，另核网关当前凭据、作用域、封禁、权益、命令版本下限与关闭。删除台账与网关本地日志不能证明这些状态最新；不要重放旧游戏授权或扩展插件依赖。未通过容量、密钥、时钟及当前安全验证保持隔离。
6. 记录非秘密备份／台账标识、各时刻、实际结果和失败。以实际故障时刻、一致恢复点和安全放流时刻验证普通业务 **RPO ≤ 1 小时**及 **RTO ≤ 4 小时**。这是目标，不是已测结果，也不放宽抑制台账最新性要求。本地演练、健康状态或 HTTP 回执均不授生产开放权限。

恢复启用浏览器登录的实例时，按[会话恢复与回退](independent-browser-sessions.md#恢复与回退)核对撤销同步的作用域、游标和退役记录。不能用单库回档撤销已提交的安全状态，也不能切换到旧登录模式绕过检查。

### 私有图片派生件

如沿用整卷备份，派生件可以随卷保留；它们不是可恢复原件的前提。只在**应用与唯一写入者均已停止**且路径确认为本实例私有卷时，才可离线移走 `objects/<分片>/<UUID>.thumb`、`objects/<分片>/<UUID>.preview` 与 `staging/<UUID>.thumb.part`、`staging/<UUID>.preview.part`。不要移走原件 `.bin`、卷标或实际库存／删除意图。重开前在隔离环境验证真实存活附件的 FULL 校验，抽查跨域拒绝、已删除附件不再授权以及无派生时仍可读原图；之后由正常授权的图片访问补生。回退不需要反向数据库迁移；回退后旧版应用忽略这些派生件，移走它们并不是回退库表或覆盖整卷备份的理由。

### 解压包内的恢复入口

还原后先执行 `preflight`，再用兼容应用完成隔离重放；检查时关闭应用及其他数据库客户端。用独立保全证据中的**最新**台账序号（不能从刚还原的数据库反推）执行：

```sh
python3 -B deploy/database/laslog_db.py recovery-check --psql "$PSQL" --service-file "$SERVICE_FILE" \
  --ledger-id "$LEDGER_ID" --expected-ledger-head "$INDEPENDENT_HEAD"
```

这是只读检查：核对完整台账前缀及业务检查点等于经独立见证的 head。它不还原备份、不写检查点，不代替私有卷、台账／WAL 最新性、撤销同步和安全状态的独立核验。

只有按会话恢复手册独立完成对账、确需退役旧正式撤销代际时，才使用写操作 `rotate-formal-epoch`。在同一服务文件加入 `[laslog_business_recovery]`，使用同一业务端点的独立维护账号；不得提升运行账号。将已审证据保存为受保护的 JSON 对象，字段为 `issuer`、`recipient`、`old_epoch`、`old_generation`、`old_fence`、`old_applied`、`old_acknowledged`、`old_oldest`、`old_through`、`legacy_epoch`、`legacy_generation`、`new_epoch`、`new_oldest`、`new_through`、`signing_key_sha256`、`backup_sha256`、`terminal_inventory_sha256`、`evidence_sha256`、`ledger_id`、`ledger_through`。`ledger_through` 用 JSON 整数；其他序号也用整数，其余字段用字符串，空占位 `legacy_epoch` 用空字符串。不得放入密钥或口令。

```sh
python3 -B deploy/database/laslog_db.py rotate-formal-epoch --psql "$PSQL" --service-file "$SERVICE_FILE" \
  --ledger-id "$LEDGER_ID" --evidence-file "$EVIDENCE_FILE" --confirm OFFLINE-Reconciled-Formal-Epoch
```

命令要求正式 V85+、独立台账已重放至见证的 head，使用包内 `tools/recovery/rotate-formal-epoch.sql` 的事务和确切旧状态保护。提交结果不明时先查不可变退役审计和当前状态，不盲重试。命令成功也不能开放入站；须再核验当前的正式撤销流、资格、安全状态和旧会话失效。

<a id="阶段一人员资料与邀请权益"></a>
### 人员资料与邀请权益

沿用 `0.1.0-rc.4` 随平台业务自动维护头像的行为，新装、升级、重启都不需要配置开关。已有站点先按[升级流程](runbook.md#升级已有站点)隔离、备份、停旧写入者，沿用原库、卷标识、登录登记和密钥，不执行 `init`。

1. 启动后，应用先重放独立删除台账，再分批补齐 64×64 缩略图、核验缩略图和 256×256 标准图，最后收紧缩略图非空约束。普通重启只确认已完成的约束，不重新扫描。
2. 若从备份恢复已收紧约束的库，首次启动设 `laslog.profile.avatar.reverify=true` 强制重新核图，验收后移除。恢复邀请还需下方的独立设置。
3. 看到 `Avatar reads ready` 后，用有权限的账号验证社区目录、人员详情和两种头像。就绪为 `UP` 不代表这些读取可用。

核验完成前，目录、人员详情、他人的两种头像、自己的缩略图、作品和具名选票中的头像可能返回 `503 AUTHORIZATION_STATE_UNAVAILABLE`。本人编辑资料和读取自己的标准图不受此检查，仍需正常授权。若持续失败，查应用日志：`SQLSTATE 42501` 时核对业务库身份是否有权修改 `laslog.profile_avatars` 表结构，不授予超级用户；`invalid stored image` 时隔离排查受损图片。修复后任务自动重试，不跳过核验或回退到标准图。

**仅限已发布的 RC3 包：**向导和 `laslog.py init` 不启用头像任务。需要上述功能时，使用[手动主机 JAR 配置](configuration.md#手动配置)，在独立、受保护的外部 `application.yml` 中保留 `laslog.profile.avatar.backfill-enabled: true`，每次启动都需要。不要改向导托管文件。升级到自动维护版本后移除旧开关；设为 `false` 也不会禁用维护。

- 从业务备份恢复时设置 `laslog.onboarding.restored-backup=true`，在独立删除台账重放后、允许自动激活前关闭无法证明仍有效的待激活邀请并清除临时同意。普通重启不设置此项；恢复核验完成后，从普通启动配置移除。恢复后不自动补发已关闭附件，不重放旧登录或兑换。
- 开放前确认后台 SSO 对账实际运行且非活跃主体容量及积压满足要求；云端失联不等于删除证明。用恢复前后的业务关系、邀请来源、当前及历史 handle、QQ 与双图复核。旧客户端仍带 `redeem.qq` 时不得单独切换严格后端。

## 处理卡住的服务器删除或前向修复

平台管理员只能对已归档服务器请求永久删除，原 30 个绝对日不因其他操作重算。REQUEST／UNHOLD 需发起登录的近期密码；CANCEL／HOLD 不另要求密码。各项仍需当前权限、理由、确认及确切版本。逾期 UNHOLD 可立即进入受控处理；无人为立即执行入口。参见[管理服务器](../servers/manage-servers.md)。

有界调度器提交 EXECUTING，追加／验证独立根，再清理所属后代并记录墓碑和必要生命周期事实。台账、所有者或清理失败时保持抑制，修复真实依赖后让有界 worker 按同一身份重试。不要重置映射、关闭触发器、删抑制根或复活请求。不可逆清理后不能用旧 JAR／快照作为安全回滚，继续隔离并以已审的新迁移前向修复。

## 相关契约

- [恢复目标](../../../specs/zh-CN/adr/0005-verify-backups-through-recovery-exercises.md)、[独立台账](../../../specs/zh-CN/adr/0030-separate-server-suppression-database-from-business-restores.md)、[服务器删除](../../../specs/zh-CN/servers/server-deletion-contract.md)、[保留](../../../specs/zh-CN/platform/retention-audit-export-contract.md)、[数据生命周期](../../../specs/zh-CN/engineering/operations-and-data-lifecycle.md)
- [个人资料](../../../specs/zh-CN/platform/profile-contract.md)、[私有作品附件](../../../specs/zh-CN/collaboration/work-management.md)、[物理关闭恢复](../../../specs/zh-CN/minecraft-gateway/native-closure-recovery-contract.md)
