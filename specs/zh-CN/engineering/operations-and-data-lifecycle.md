# 运维与数据生命周期

[W07-P](../platform/business-text-retention-contract.md)／ADR-0032交V36 root后BUSINESS保留：UTC结束／精确待办解决+两年、共享邀请保护及原操作历史期限。固定私有事务行字段擦除保最小决定actor来源／当前权限；独立有界BUSINESS平台gate事务与SECURITY marker分离，零行／最终时钟失败回滚，旧业务恢复激活前再对账。聚合进度非生产恢复放行。837 JVM／SDK／BFF／host零跳过、153unit+148browser及完整module-POM静态V36隔离通过；下文这些owner清理待完为历史。

## 权限变化的生效

[W05-G](../platform/visitor-assignment-contract.md)individualscope减权/精确expiry shared-exclusivegate，ownerhook lostsupport/overlap/pre-newgrantnonrevival，worker明确SYSTEMaudit非假user。actualresourcegame所属，missingowner不静默cleanup-allow。

[W05-E](../platform/access-governance-contract.md)本地暂停恢复降级/checkedimpact/lastusable/registeredcleanup-auditnotify同tx，future登记匹配Bean-postcondition/missing遗漏不成功。现有protectedauth-business gate重查/logoutCSRF可用，无game/fullfuturecleanup。

- 权限减少必须在成功返回前生效。
- 撤销、到期、降级、暂停、封禁、归档和访客准入移除都会失效受影响的当前授权状态。
- 缓存授权只有能证明仍新鲜时才能使用；过期且无法解析权威状态时，受保护操作默认拒绝。
- 已建立的 Minecraft 连接遵循独立可用性规则，不因依赖短暂不可用而单独断开。

## 审计

当前[W07-O](../platform/retention-audit-export-contract.md)／[ADR-0031](../adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)，V35／`w07-o1`／46定义，交中央审计／管理员理由／主机审计／导出证据到期及依赖安全的通知会话历史。用户选择通知投递+90天已读未读一致、登录刷新终态+90天，活动待办／当前代次恢复继续保护；明确选择有界普通CSV导出代替手动保全。822 JVM／SDK／BFF／host零失败错误跳过及145unit+145browser通过，含真实旧业务恢复对账。其他业务正文理由／受限调查及生产恢复仍独立，不暗删权限或全域历史。

- 面向人类管理员的审计证据只追加，不能编辑或在策略到期前手工删除。
- `platform.audit.export`须当前普通平台管理员、原login近期密码、明确UTC区间筛选／理由确认；只导普通元数据，31天／1000条／4MiB、超限不截断，无凭据／自由理由／受保护正文，记不可变两年生成证据、不续原期限。无人工提前删或手动保全接口。
- 稳定事件记录操作者/服务主体、目标、权威作用域、时间、请求来源、结果和适用的前后状态。
- 拒绝/失败的受保护操作记录稳定原因码，但不能泄露不可访问资源的细节。
- 普通授权拒绝保留 90 天；管理和删除治理证据在所属业务域有规定时通常保留两年。完整网络证据、受保护选票、撤回内容和导出遵循受限调查规则，不属于管理员普通可见资料。

## 归档与永久删除

- 归档是可恢复、只读的保留，不是删除请求，也不启动倒计时。
- 删除根等待期：独立已发布作品 7 天；项目或受管服务器 30 天。
- 从未发布的草稿在所属域允许时可直接删除。
- 人类管理员只能在明确授权范围内请求、取消或设置 hold；等待期结束后的执行属于受控内部流程，不能人工绕过。
- 永久删除只保留各业务域定义的最小墓碑和必要审计证据，不保留隐藏业务副本。
- SSO 账号永久删除会移除 LAS LOG 身份绑定及各业务域规定的账号所属数据，但不会删除后端离线角色的游戏存档。释放的 UUID 可以重新绑定并交接保留的角色数据，无需管理员另行释放；这不恢复已删除账号，也不转移其权限。见[离线身份解绑与换绑](../minecraft-gateway/identity-and-minecraft-access.md#离线身份解绑与换绑)。

## 删除抑制台账

[W07-N](../servers/server-deletion-contract.md)／[ADR-0030](../adr/0030-separate-server-suppression-database-from-business-restores.md)（2026-10-21）实现服务器root抑制：现有PG服务的独立库／凭据／备份恢复，不可变最小root、身份前缀checkpoint验证的有界启动重放。REQUEST／UNHOLD近期密码、CANCEL／HOLD无额外密码，hold保原30天截止。受控claim／独立append／root清理墓碑与真实pg_dump恢复通过798 JVM／SDK／BFF／host零跳过及141unit+141browser；V34业务入站须配置重放，探针不需。通用按年龄保留／其他删除根仍未实现。[操作恢复规程](../../../docs/zh-CN/operations/recovery.md)区别业务恢复与整实例／最新台账核验，启动不能证明同时回滚的两库仍最新。

- 永久删除的项目、受管服务器、主体拥有的个人作品集合或独立删除的已发布作品，在所属域要求时成为删除根。
- 独立台账记录删除根类型、不可复用标识、删除时间、删除作用域版本和审计引用，而非每一行已删除数据。
- 台账不是普通应用备份；恢复时必须重新应用它，防止已删除根及其后代重新可见。
- 自动保留对账还会清除“备份创建后才到期”的内容。

## 备份与恢复

Gateway依赖澄清2026-10-29：[W09-H](../minecraft-gateway/native-closure-recovery-contract.md)保持Velocity仅通过LASLOG HTTP API及自身本地关闭文件集成，用户不希望新增独立外部插件依赖。在线gateway恢复checkpoint存储是未选择建议，不是已实现的发布要求。恢复gateway权威前仍按既有规程隔离恢复并独立核验备份／WAL最新性；内部一致的旧业务备份或服务器删除台账本身不证明后续ban／execution状态已保留。见[Gateway恢复边界](../../../docs/zh-CN/operations/recovery.md#核对配对备份并恢复)。这是已记录边界，不是新增自动回退识别或已完成恢复验收。

- 备份保护可恢复的活动业务数据，以及重建服务所需数据库、日志、凭据和配置。
- 备份不对后续删除、到期或账号生命周期拥有权威性。
- 恢复必须进入隔离环境；先验证存储和数据库一致性，再允许普通流量。
- 暴露恢复数据前必须完成：删除抑制重放、保留期限对账、当前 SSO 状态对账和必要的派生投影重建。
- 恢复失败不能成为关闭删除抑制或把过期授权当权威的理由。

## 恢复演练

- 演练验证备份确实可用、完整且团队知道如何恢复，而不仅是“文件存在”。
- 在隔离环境恢复代表性数据，检查数据库/附件一致性，重放删除抑制和保留规则，重建派生投影，记录恢复时间和缺陷。
- 至少包含一个已永久删除的根，证明历史恢复不能复活它。
- 记录所用备份、操作者、环境、步骤、验证结果、时长、缺陷和整改负责人，不把不必要的生产秘密复制到报告。

## 管理员恢复

[W05-B](../platform/host-recovery-contract.md)本地V11 claim/operation/security audit、runtime选Windows/Linux非Web adapter与浏览器确认已实现。Linux native append-only/identity/readback/concurrency隔离container已验；Windows Event Log/目标host storage-retention/SSO-TLS待验。outbox intent非投递；purge/普通auditview待完。

- 全部可用平台管理员丢失时，使用受主机授权的 Recovery Administrator 流程，不创建隐藏网页账号或手工改库。
- 恢复凭证单次使用、10 分钟有效；近期 SSO 密码认证和主机确认后，Recovery Administrator 最多 1 小时，正式管理员建立后立即结束。按 ADR-0023，V1 不要求 MFA，其他恢复限制不变。
- 恢复角色只能检查管理员状态、暂停无法访问的管理员、创建一名正式管理员、关闭恢复模式和查看本次恢复审计。
- 不能访问普通用户、服务器、项目、内容、删除或审计导出权限。SSO 故障和数据库丢失有各自恢复流程，本流程只解决 LAS LOG 没有可用平台管理员。

## 协调发布与版本

- 不兼容的 API、事件、权限键和持久化变化采用 SemVer 兼容的协调发布。
- 兼容组件可独立升级；不兼容变更只让受影响能力进入 Partial Maintenance，其余功能继续可用。
- 不可逆迁移前可回滚到上一兼容版本；迁移后若不可逆，保持维护并向前修复，不能假装安全回滚。
- 被移除权限键标记为 retired，默认不授予；只有经审查的迁移才能映射到替代键。
- 每次发布需写明支持的组件版本、迁移顺序、回滚边界、健康检查和恢复动作。小团队可通过同步交流完成发布，但仍需保留该记录。

## 通知与运行失败

W07-O新投递同事务记保留起点；旧信箱无历史投递证据，首次治理保守起算，待投递保留。列表／已读在worker前执行90天过期，已读不续期。已投递outbox由相同已定起点信箱承接后可过期，不丢信箱；管理员`delivered`为仍保留逻辑有效信箱数非终生累计。平台gate共享清理和process marker安全清理分开有界事务、独立有限调度，原W02材料回执策略仍独立。启动先root再可清共享安全到期，保护依赖及其他owner／生产检查仍明确保留。

[W07-M](../servers/whitelist-reminders-contract.md)／ADR-0029已交当前白名单并集提醒与本人全局普通偏好。必需回执／SYSTEM90天审计／intent／信箱在独立事务原子投递，最终重查时间，无可独立积压的旧提前提示、不回滚先前来源减权。仅真实权益作用域进入单调有界轮转扫描，偏好不筛安全／生命周期／来源终止事件；已投递原截止阶段保持历史。778 JVM／SDK／BFF／host零跳过及137unit+136browser通过。分页／保留执行／独立删除抑制恢复／生产告警容量仍开，下文W05-D偏好提醒待完为历史。

[W05-D](../platform/notification-contract.md)现将已有W05 outbox原子投到dedup本地inbox，本人recent100/明确read、ordinaryadmin aggregate积压；独立finite scheduler重试PENDING。DELIVERED仅持久inbox非看过/read，safekind无auditreason/otheridentity。各域richcontent/preference/reminder/paging/retention/productionalert-capacity待完。

- 通知失败永远不回滚已经成功的业务动作或权限收紧。
- 应用内通知重试；持续失败上报平台管理员。
- V1 因 SSO 没有已验证邮箱通知契约，不发送高风险邮件、不自建邮箱，也不把邮件排队到未来突然发送；不可用通道显式记录为 `CHANNEL_UNAVAILABLE`。
- 运行告警、指标、具体重试间隔和 on-call 归部署运维契约，不属于业务权限。

## 待实现运维契约

备份拓扑／频率、加密和保留策略的实现，以及 [ADR-0005](../adr/0005-verify-backups-through-recovery-exercises.md) 恢复目标在实际部署环境的验收仍待完成。监控指标和阈值、值班责任、运行手册和部署拓扑，以及具体的发布流水线、数据库迁移工具和回滚自动化仍需按实际部署另行制定。

## 阶段一人员资料恢复（ADR-0039）

- [ADR-0039](../adr/0039-laslog-people-directory-handles-and-local-profile-disclosure.md) 与[人员身份、目录与资料披露契约](../platform/people-directory-and-handle-contract.md)将当前及历史 `@handle`、256×256 标准头像与 64×64 缩略头像全部纳入人员资料域统一终态抑制（`profile_is_suppressed`）的幂等擦除、写入防复活触发器及备份恢复抑制重放清单，并明确该统一终态判定**仅限人员资料域，不得未经逐域审查擅自扩大至其他业务域**。恢复历史备份后、重新开放流量前，必须完成上述字段与派生索引的抑制重放校验；上线开放缩略图读取前，必须先完成存量头像 64×64 缩略图批量回填与一致性校验（不引入长期回退机制）。
