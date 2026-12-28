---
status: accepted
---

# 建立 LASLOG 人员身份初始化、目录查询与本地资料披露边界

日期：2026-12-08。本决策确立 LASLOG 阶段一的人员体系，修订 [ADR-0027](0027-own-profile-fields-are-laslog-owned.md) 的人员标识、初始化与披露规则，以及[平台准入](../platform/platform-onboarding.md)和[入站邀请](../platform/entry-invitation-contract.md)的 QQ 采集归属。规则见[人员领域契约](../platform/people-directory-and-handle-contract.md)和[后端设计](../platform/people-backend-design.md)。

## 背景

在引入人员目录之前，旧实现存在以下问题。这些例子不是现行 API：

1. LASLOG 后端仅持有不可变 `principalId` UUID、可空且可重名的 `displayName` 及独立 `profile_contacts(qq)`，缺少必要、人类可读且唯一的站内身份标识；多处界面与选人流程直接暴露或要求输入 `principalId`，或以 `LASSSO` 的认证登录名（`/api/auth/session` 的 `user.username`）代替社区身份。
2. 成员联络 QQ 既在 `POST /api/v1/invitations/redeem` 成员邀请兑换时采集，又在 `/api/v1/me/profile/contact` 补填，若再分散设置 `@handle` 与昵称，将形成多次碎片化填写；且 QQ 按仅管理员可见的高敏信息处理，与熟人社区成员内部联络需求不符。
3. 当时的 `GET /api/v1/profiles/{principalId}` 与 `/api/v1/profiles/{principalId}/avatar` 允许任意已入站访客仅凭知晓 `principalId` 探测存在性并下载任意主体头像，而 `WorkAttributionService` 等业务接口又已向授权访客返回 `displayName`，存在权限边界割裂与凭 ID 越权读头像风险。
4. 资料、头像与 `memberContact` 读取路径逐目标同步查询 SSO `service-access`，头像下载共享硬编码全进程 `Semaphore(8)` 且未区分缩略图与预算预留，后台对账 `ReconciliationMapper` 仅过滤 `NOT p.terminal` 导致已确认终态删除主体持续占用 `maxKnown` 容量。

## 决定

1. **人员身份标识、统一初始化与存量保护**
   - **`@handle` 确立为必要、人类可读的唯一站内身份标识**（由 LASLOG 独立持有，同 `issuer` 大小写不敏感唯一、规范化存储与展示统一为小写 ASCII），不再作为可选资料属性；仅用于社区辨识、查询与可读路由，不用于登录或授权。
   - `principalId` 继续作为不可变的内部业务主体标识用于全站持久化关联、权限绑定、审计追责与写操作提交；`displayName` 为非唯一、可选、可清空的展示昵称，无昵称时展示 `@handle`。
   - **明确与既有 `username` 去重边界**：经实仓核查，LASLOG 后端无 `username` 业务字段；既有 `/api/auth/session` 中的 `user.username` 为 `LASSSO` 认证登录名（`preferred_username`），仅用于 SSO 会话身份确认与切换账号核对，与 LASLOG `@handle` 完全解耦，不复用、不派生、不同步。
   - `@handle` 首次设置后不可清空为 `null`，保留 **30 天修改冷却**（在写锁事务内按 V1 宿主机 UTC 判定，对外仅返回不可变 UTC 下次可修改时间点以保持强 ETag 稳定）、存活期当前与历史名称归属锁定及本人满冷却后重新使用机制；校验失败或规范化同值 no-op 不推进修订号、不刷新冷却。
   - **统一人员初始化流程**：`@handle` 必填，QQ 的首次填写和清空后的重新填写统一走本人资料补齐路径（成员必填、访客选填），昵称、头像与简介均不阻塞初始化；访客已就绪仍可自愿补填 QQ，不重开或重复完成人员初始化，已有号码按本人资料规则维护。访客升级时保留已有 `@handle`、昵称及关系，只补齐缺失必填项；离开后仍可继续补齐，无需旧令牌或再次兑换。兑换请求不再接受 `qq`（包括显式 `null`），调用方协同切换，不保留兼容路径。
   - **关系与权益分别提交**：待初始化不撤销已有成员／访客关系、角色、白名单、分配或归属；已合法兑换的附带权益在人员就绪提交后自动尝试整组激活，失败不回滚初始化，无需重新领取。链接自然到期只阻止新兑换；待激活包受各项自身截止（取最早非空值；全空不设时间型失效）、可核验的明确撤销及当前业务条件约束。已生效的各来源按各自期限使用。签发者正常卸任不追溯无效，不新增签发者在线核验。仅原规则或必要版本变化时由本人重确认变化内容。
   - **按操作集中执行门禁**：普通业务（含普通平台治理）要求调用者先完成初始化，`SYSTEM_ROLE` 不豁免；认证、自助初始化、本人资料／通知／安全管理及原规则许可的本人退出、放弃、撤回（含必要的窄范围前置读取）不受门禁阻断。新增或扩大业务资格要求目标已初始化；治理检索、撤权、历史读取与不扩大资格的既有关系管理不得仅因目标待初始化而排除该目标。
   - **专项保护边界**：最后一名可用平台管理员保护（`usable`）及主机确认 `BOOTSTRAP`／`RECOVERY` 独立于初始化；阶段一不修改 `MinecraftBrowserConfirmation`、身份绑定、`GatewayAdmissionService`、在线游戏及其安全机制。

2. **三类人员查询入口、复用摘要结构与克制分层**
   - 保留三类人员查询入口，**不建设独立的通用人员摘要 HTTP API**：
     1. **社区人员查询**：包含社区目录搜索与单人详细资料读取（按 `@handle` 或 `principalId`），共享基础查询能力、合资格正式成员准入边界及本地披露规则。
     2. **平台治理查询**：归属持有对应权限的已初始化普通平台管理员（`SYSTEM_ROLE`／`PLATFORM`，排除 `Recovery Administrator`），支持查询同 `issuer` 下正常、已暂停及待初始化的非终态主体（保留精确 `principalId` 排障兜底），不接通 LASSSO 全量账号目录。
     3. **业务候选人查询**：由项目、服务器、作品等各业务模块按自身权限与权威资源作用域自行确定候选范围与业务资格。
   - **业务人员摘要**仅作为各模块复用的内部人员引用数据结构随所属已授权业务响应按页批量返回，不额外开放通用批量摘要接口。
   - 保留 **Discoverability（可发现性）**、**Visibility（资料可见性）** 与 **Eligibility（业务资格）** 三个逻辑维度指导接口审查与权限判定，但不为此拆建三套独立服务或复杂的通用策略引擎；四类查询场景的字段差异仅体现查询目的与投影不同，不建设四套独立人员资料体系。

3. **资料披露、QQ 成员可见与访客／`principalId` 权限收紧**
   - **本地状态核验目标**：社区目录、单人详细资料、头像／缩略图、业务人员摘要与治理联络查阅均移除目标主体实时 SSO `service-access` 查询，改为基于 LASLOG 本地状态核验；SSO `ACCOUNT_FROZEN` 与 `DELETION_PENDING` 不直接导致社区资料、联络信息或业务记录消失。调用者自身认证、入站、权限、暂停、未初始化或[该操作所需的当前 SSO 资格](../web-security/independent-browser-session-contract.md#状态撤销与权限)不可用错误一律在查目标前按真实状态码（401／403／503）返回，仅将目标缺失、跨 issuer、已暂停、待初始化或终态抑制等状态按入口规则折叠或拒绝。
   - **本地平台管理员标签**：允许在社区目录与成员视角的个人详细资料中向合资格正式成员展示本地有效任命的平台管理员身份标签（仅反映 `platform_administrators.active && member && !suspended && !profile_is_suppressed`，排除 `Recovery Administrator`、服务器管理员与项目管理员）；不代表实时可用权限，不公开 `issuer`、`subject`、`usable`、任免记录或审计。
   - **QQ 调整为社区内部成员可见联络资料**：已初始化的合资格正式成员查看本地正常、已初始化的正式成员个人详细资料时可直接读取 QQ，**不再要求近期密码验证、查阅理由或专门治理审计**；社区目录、业务摘要及访客（含降级成员）的普通资料不披露 QQ。保留仅面向成员目标的特殊治理查阅（如已暂停或待初始化但已登记号码的成员），继续要求 `platform.membership.manage`、发起登录内近期密码、单行非空理由、明确确认与 `MEMBER_CONTACT_READ` 最小审计；不扩大到访客。
   - **严禁将「知道 `principalId`」等同于取得访问授权**：通过 `principalId` 或 `@handle` 直接读取他人详细资料及直接读取他人社区头像均归属社区人员查询，仅向已初始化的合资格正式成员开放；访客调用社区目录、按 `@handle` 查人或凭 `principalId` 直接读取他人资料／头像一律返回 `403 ACCESS_DENIED`（本人仍通过 `/api/v1/me/profile` 与 `/api/v1/me/profile/avatar` 读取自身资料）。
   - **访客在已授权业务场景中的摘要与头像读取**：访客在已通过双侧授权的业务场景（如获权读取的作品署名、已关闭具名投票结果等）中，可通过该业务响应读取必需的业务人员摘要（含 `principalId`、`handle`、`displayName`、`hasAvatar`；不含 `bio`、`qq` 及 SSO 状态），并仅在资源读取权与主体关联在同一授权快照中得到验证时，通过资源作用域路径读取对应缩略图；复用资料投影、头像读取与预算控制。

4. **数据生命周期、有限统一终态抑制与对账容量修复**
   - 所有业务模块继续持久化不可变 `principalId`，修改 `@handle` 不影响任何已有业务关系。
   - 可信永久删除触发彻底擦除当前及历史 `@handle`、256×256 标准图、64×64 缩略图、昵称、简介、QQ、派生搜索索引与缓存，并纳入备份恢复抑制重放；擦除后 `@handle` 回到未注册池，不引入基于 HMAC 的永久占位机制，外部旧 `/profiles/@{handle}` 链接不保证跨主体生命周期永久指向。
   - **有限范围统一终态抑制**：仅在人员资料域（资料、目录、`@handle`、双尺寸头像、联络 QQ、防复活守卫与恢复重放）统一采用 `profile_is_suppressed` 判定（涵盖 `platform_principals.terminal`、合资格无冲突 `ACCOUNT_DELETED` 可信删除事实及经独立台账验证的 `PRINCIPAL_WORKS` 抑制根，排除仅排序水位与 `PRINCIPAL_NOT_FOUND`），**不得未经逐域审查擅自扩大替代其他业务域的既有终态判定**。
   - **修复对账容量占用并要求生产启用**：生产环境启用人员体系时必须启用 [SSO 后台对账](../web-security/sso-reconciliation-contract.md)覆盖非活跃主体并保持积压与故障可诊断；同时修复实仓非活跃对账发现来源未排除已终态抑制主体而持续占用 `maxKnown` 容量槽位的问题。

5. **头像双规格回填优先与轻量化前置预算控制**
   - 支持 256×256 标准头像与 64×64 缩略头像，事务外完成解码与双尺寸重编码，短事务内原子更新、共享资料修订号与强 `If-Match`、同步终态擦除与恢复重放；不在本决策指定存储结构。
   - **先回填后开放，不引入长期回退机制**：必须优先完成存量头像的 64×64 缩略图批量回填与一致性校验后再开放缩略图读取能力，不引入长期缺失回退标准图的双轨机制。
   - **内存与并发预算前置取得**：读取与上传路径的并发额度、单主体限额及内存缓冲／解码预算必须在分配字节缓冲、读库或解码像素**之前**取得；DB 读取并发严格低于主连接池容量，严禁持数据库连接等待传输额度或客户端读写；所有路径确定性释放。保持轻量化可配置资源控制，不引入不必要的通用资源治理框架或 Prometheus 绑定。

6. **认证与游戏边界**
   - 人员就绪不替代认证、资格屏障、删除证据或 Minecraft 安全检查。独立浏览器会话的授权边界见[会话契约](../web-security/independent-browser-session-contract.md)，不改变人员资料的本地披露规则。
   - 社区资料可以附带[经净化的 Minecraft 与最近活跃摘要](../minecraft-gateway/activity-contract.md#本人展示偏好与社区资料)。保留正式成员门槛和既有 QQ 边界；不附带身份或服务器凭据。采用独立的默认展示偏好，不用默认账号决定准入、历史归属或个人累计统计。

## 被否决的替代方案

- **将 `@handle` 保留为可选资料属性**：无法提供全站稳定一致的人类可读标识，仍迫使选人、提及与资料地址长期依赖可重名昵称或内部 UUID 兜底。
- **直接复用 `LASSSO` 登录名（`user.username`）作为社区 `@handle`**：混淆认证凭据标识与社区公开标识，且把社区改名规则耦合到 SSO 90 天登录名冷却。
- **建设独立的通用人员摘要 HTTP API 或三套独立策略引擎**：新增一个需要绕开各业务模块重新校验资源受众的通用批量接口，既放大越权与存在性探测面，又造成过度分层。
- **继续允许访客凭 `principalId` 直接读取他人资料或头像**：将知道内部 UUID 等同于取得访问授权，破坏访客最小暴露原则。
- **引入长期缩略图缺失回退返回 320 KiB 标准图机制**：使列表缩略图接口的带宽、内存与并发预算长期处于双轨不确定状态；改为上线前先完成存量回填。
- **使用 HMAC 摘要对已删除主体的 `@handle` 做永久占位**：与 ADR-0015 永久删除清除个人标识语义冲突，且增加密钥轮换与恢复重放复杂度。
- **将阶段一绑定为先完成跨仓库 SSO 信任与会话重构**：改造面覆盖 `LASSSO`、固定 SDK 与 `LASLOG` 全站，阻塞人员体系交付。

## 后果

- 人员身份、初始化、查询与披露收敛为清晰一致的单一本地模型，消除列表 N+1 目标 SSO 查询、分散多处填写 QQ／资料、访客凭 `principalId` 越权读头像以及终态主体泄漏占用对账容量的问题。
- 生产环境启用人员体系前，必须完成存量头像 64×64 缩略图批量回填与校验，启用可诊断的 SSO 后台对账，并与实际调用方协调切换入站兑换契约。
- 存量未初始化用户在完成自助初始化前将被门禁阻断于普通社区业务之外，但其成员关系、治理角色、Minecraft 既有准入及最后一名可用管理员保护均不受破坏。
- 阶段一规则与[资料契约](../platform/profile-contract.md)、[平台准入契约](../platform/platform-onboarding.md)、[入站邀请契约](../platform/entry-invitation-contract.md)、[平台管理员治理契约](../platform/administrator-governance-contract.md)、[平台访问治理契约](../platform/access-governance-contract.md)、[主机恢复契约](../platform/host-recovery-contract.md)、[权限矩阵](../platform/permission-matrix.md)、[授权目录契约](../platform/authorization-catalog-contract.md)、[SSO 对账契约](../web-security/sso-reconciliation-contract.md)、[人员连接与选人契约](../minecraft-gateway/human-connections-contract.md)、[运维与数据生命周期契约](../engineering/operations-and-data-lifecycle.md)及 [ADR-0027](0027-own-profile-fields-are-laslog-owned.md)共同界定实施范围；现行生产行为不因本决策通过而改变。
