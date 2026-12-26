# V6 项目治理迁移预检

## V94 切换复核

本地 `0.1.0-rc.4` 项目升级候选包含 Flyway V1–V101（无 V72）。V93 Minecraft 资料活动保持独立；V94 校验固定权限切换，V95 增加项目进度与任务，V96 增加作品目录与标签，V97 增加项目动态与点赞，V98 增加任务截止提醒，V99 登记项目私有媒体。V94 复核仍适用于原权限切换。V99 依赖已安装的 V97、V98 清除顺序；数据库与私有文件存储必须使用同批匹配备份。此处仅记录候选清单，不是发布或部署指令。 V100 为随后发布的公告记录安全搜索摘要，不补扫既有正文。

只在已核对备份、抑制台账和实际版本的隔离离线恢复库运行（支持 V92 基线）。应用须停写，使用只读服务条目执行：

```sh
python tools/community-preflight/fixed-project-policy-review.py --service laslog_project_restore
```

输出一条 CSV 记录 `evidence`、`digest`、`clean`、`blocker_count`。受限证据绑定项目／负责人集合和作品版本、当前成员关系、精确任命及版本、期限、历史审计引用、旧能力并集和新策略影响，以及当前／待决署名。报告不导出联系方式、SSO、昵称、内容或审计理由；UUID 仅供授权复核。

1. 和负责的项目负责人及发布审批方逐项核对任命、当前及潜在权限、作品创建者和受影响作用域。受限变更记录应留存批准的**精确摘要**、各项决定与审计引用；证据按适用的审计保留规则保存。不得用通用开关、旧任命或猜测替代同意，也不得续期旧任命。
2. `blocker_count` 非零时不得批准。用 V94 前现有授权流程显式撤销／停用未解决的普通授权，保留原回执；署名冲突按现有有权流程核对解决，来源不能确认则停留原版本。有效历史作者署名保留但不授编辑。任何变更后重新采集并复核。
3. 只在执行 V94 的 Flyway database 会话传入批准摘要和复核编号。在离线演练的 `LASLOG_DB_URL` 加 PgJDBC 查询项（已有查询串则用 `&`），替换占位并编码：
   ```
   ?options=-c%20laslog.fixed_policy_review_digest%3D<64-hex-digest>%20-c%20laslog.fixed_policy_review_reference%3D<case-ref>
   ```
   使用迁移数据库角色和正常迁移启动路径；不要手工标记 Flyway 或拆分脚本。检查与切换同一事务；版本、任期、成员或阻断有变化则 V94 原子回滚，重新复核而不是重复旧审批。无项目及作品的空库无需批准；已迁移实例启动不再需要此设置。
4. 核对 Flyway 的 V94 成功记录以及 `laslog.fixed_project_policy_activation` 的摘要、复核编号、数据库角色、时间和数量。移除一次性连接配置。保留受限复核记录及历史回执，数据库激活凭据不复制个人证据。开放访问前验证四类角色的边界。此步骤不授权部署。

[English](../../operations/project-governance-impact.md) · [项目治理合同](../../../specs/zh-CN/collaboration/project-management.md) · [社区交付门槛](../../../specs/zh-CN/engineering/community-delivery.md)

只在**隔离的离线恢复副本**上执行。先核对备份、模式版本，并按既有恢复流程对照独立删除抑制台账；不得连接生产库、在线只读副本或仍接收应用流量的应用库。此清单不运行 Flyway、不执行恢复、不写库。它读取现有项目治理模型（V50、V51 作品能力、V54 公告、V56 投票，以及截至 V89 开发基线的任期和资料就绪门槛）。在副本上使用仅有必要读取和函数执行权限的账号，从仓库根目录运行：

```sh
psql -X -v ON_ERROR_STOP=1 --csv -d 'service=laslog_project_restore' \
  -f tools/community-preflight/project-governance-impact.sql
```

`laslog_project_restore` 是操作方配置的离线副本连接服务。输出请限制访问：UUID 和授权历史仍是敏感数据。清单不输出名称、角色名、正文、理由、联系方式、SSO 身份、令牌或凭据。成功时即使库中没有项目，也会输出 `SNAPSHOT`。在 `REPEATABLE READ READ ONLY` 事务内按同一个 UTC `as_of` 判断任期；它是报告时刻，不是备份时刻。退出非零表示此次报告未完成，不能把部分输出或没有输出当作无风险。

本清单描述 **V92 之前的源模型**，应在 V92 之前备份的隔离恢复副本上用于核对旧事实。V92 保留存量项目未分类，不转换角色或权限。实际分类由现任负责人在应用内另行查看和确认当前管理员任期影响；旧报告不能证明实时授权或作为确认。详见[项目类型与业务状态](../../../specs/zh-CN/collaboration/project-management.md#项目类型与业务状态v6)。

## 按项目、主体、能力逐项核对

- `PROJECT_TYPE_UNDECIDED` 列出每个存量项目，包括归档项目。`ACTIVE`／`ARCHIVED`、可见性、暂停和删除都是旧事实，不等同于独立业务状态，也不是长期型或工程型的证据。类型和新业务状态分别确认，不用游戏或服务器范围推断。`SUPPRESSED_PROJECT_ROW_PRESENT` 先按恢复流程核查，不分类、不复活。缺少负责人、负责人关系和待决负责人提案需复核，不能补造成员关系、替他人同意或自行补任。
- `ADMIN_CAPABILITY_SELECTION` 按项目精确列出旧版 11 个选项，包括未选项和空配置。旧版由负责人为**每个项目配置一份共享选择**，不是每位管理员自行选择。`SELECT_ADMIN_CAPABILITY`／`DESELECT_ADMIN_CAPABILITY` 逐个列出单项切换对仍在任管理员的影响，也包含衍生读取能力。逐人明确批准应保留或变动的选项；空配置、管理员任命或平台角色都不能解释为全选，更不能授予负责人保留权力。
- `ORDINARY_ROLE_DEFINITION` 列出各普通角色实际采用六个可分配作品键中的哪些、是否退役、是否可由管理员分配。`REMOVE_ASSIGNMENT` 比较单独撤掉一个提供支持的管理员任命或普通角色分配后，同一项目同一主体还剩哪些来源。区分失权、支持期限缩短，以及无净变化；被其他角色或负责人身份覆盖的分配仍是独立来源。对空角色或无效分配看定义和任期行；没有撤销影响行只表示该分配没有纳入计算的支持，不表示可以删历史或激活分配。
- `ASSIGNMENT_TERM` 给出原始开始、到期、结束时间、修订及成员证据。已结束记录不生效；到期是开上界（`expires_at > as_of`），仍在任且到期为空表示无期限。现有查询不等待 `created_at` 才生效；时钟顺序异常应复核，不由报告纠正。同项目同主体的同一普通角色或同类管理员任期重叠，以数据库的半开区间另列 `SAME_ASSIGNMENT_KEY_TERM_OVERLAP`；不同角色支持同一能力不等于任期冲突。不得续期、重置或复活旧任期；负责人不是定期任命。
- `DELEGATED_ROLE_ACTOR` 是 **V94 之前**委派前提的证据：仍在任、为当前项目成员且持有 `project.role_assignment.manage` 的管理员，只能操作仍有效且明确标为可由管理员分配的角色，不能对本人、负责人或仍在任的管理员进行分配操作。即使在任管理员缺少成员关系或配置能力，现有同级保护仍排除该目标。`ASSIGNMENT_GRANT_RECEIPT` 将精确分配 ID 连到仍在保留期的成功回执及操作人，但不能证明操作人当时用了哪条授权路径。`GRANT_PROVENANCE_NOT_RECONSTRUCTIBLE` 不等于未经授权；不能假定历史授予持续依赖授予人当前的身份，也不能因授予人失去委派而自动连带撤销。平台审阅与显式干预另有实时门禁、理由和审计，不替代普通写授权。

`CAPABILITY_BASELINE`／`OVERLAPPING_CAPABILITY_SUPPORT` 列出存储支持来源及期限；`at_project_scope` 表示通过报告所建模的本地检查（包括成员／负责人关系、主体抑制、资料就绪和项目状态）。`PROJECT_MANAGEABLE_LIST`、`WORK_MANAGER_READ`、`ANNOUNCEMENT_MANAGER_READ`、`POLL_DRAFT_READ` 是报告用的读取分面，不是可授予的键。有效管理员即使未选任何能力，仍满足可管理项目列表的角色条件。作品管理读取的并集不含 `project.work.create`；该键仍可能影响创建者读取自己草稿，须另核作品。平台读取只在存在独立读取路径的分面列作来源，不替代委派或写授权。读取分面不证明可读某条内容，更不证明可投票。对报告建模的支持，取剩余来源的最晚期限，有任一无期限来源则并集无期限；**没有来源**时空期限表示无支持，而不是永久授权。这是来源支持期限，不是登录或许可期限。

`REVIEW` 包括待定决策、影响测算和异常，不代表变更已获批准或当前可执行。`SCOPE_GAIN`／`SCOPE_LOSS` 表示本地作用域检查后的增减；`DORMANT_SUPPORT_*` 指当前作用域受阻但关系支持发生变化，`SHORTER_SUPPORT`／`LONGER_SUPPORT` 在受阻期间也值得复核。`NO_NET_SCOPE_OR_TERM_CHANGE` 不代表来源不变。结合变更前与剩余来源，以及假设新增支持核对，而非只读效果标签。恢复后主体和项目状态可能改变，不得把当前不生效的待保留记录转为有效授予。本报告无法证明实时签发方、登录、SSO、子资源、审计、同意、并发或干预条件。

### 测算一次拟议的普通角色授予

提交一个项目／主体／角色及任期，四个变量缺一不可。到期时间使用带明确时区、秒的小数不超过六位的 ISO 8601，或字面量 `UNBOUNDED` 表示无期限。以下示例 ID 仅用于说明格式，不是已批准目标：

```sh
psql -X -v ON_ERROR_STOP=1 --csv -d 'service=laslog_project_restore' \
  -v grant_project_id=00000000-0000-0000-0000-000000000001 \
  -v grant_principal_id=00000000-0000-0000-0000-000000000002 \
  -v grant_role_id=00000000-0000-0000-0000-000000000003 \
  -v grant_expires_at=2027-06-01T00:00:00Z \
  -f tools/community-preflight/project-governance-impact.sql
```

`PROPOSED_ORDINARY_GRANT` 报告首先命中的本地阻塞项，或 `LIVE_AUTHORIZATION_REQUIRED`；只有后者再输出 `GRANT_ORDINARY_ROLE`，列出角色键和读取影响。实际授予或延期仍需实时目标准入、合格操作人及原有各项检查；预检不是许可。撤销不要求目标资料就绪或重新观察目标 SSO，但仍需核对操作人、作用域、目标限制、有效任期和未退役的精确角色；`revoke_project_and_term_checks_pass` 只覆盖存储中的项目、角色和任期条件。整批拟议变更应另行审批，按完整授权并集比较前后（多个重叠来源一起撤销不能累加单项结论），并在切换前针对批准方案在隔离副本复核。此预检不安装目标模型、不替项目分类。
