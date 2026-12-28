# LAS LOG V1 权限矩阵

| 已实现能力 | 来源／作用域 | 可授访客／委派 | 执行条件 |
| --- | --- | --- | --- |
| `platform.gateway.manage` | SYSTEM_ROLE／PLATFORM_ADMIN／PLATFORM | 否／否 | 当前平台管理员；mutation原登录近期密码、理由确认、版本与幂等；service身份不能治理自己 |
| 工作台与导航 /api/v1/overview/home | 当前登录人的入站、资料、服务器、项目、作品、公告和游戏绑定权限 | 不创建独立授予 | 只调用所属域授权读取；限制或异常不返回该区块数据。平台管理员或有服务器管理范围才显示全局管理入口；仅有项目管理权从项目进入。作用域不互相推导，命令仍逐次核权。 |
| 管理概览 /api/v1/overview/management | 当前合格登录、资料就绪，平台管理员或固定服务器管理员 | 不创建独立授予 | 只请求选中区块；平台数据由各 owner 独立授权。固定服务器管理员仅见本作用域的服务器与待审总量、相应入口，不显示人员标识或平台运行、存储和中央审计。返回前核验当前登录、授权、确切作用域、版本及有效期限。仅有项目管理权不能访问。 |
| 本人待办 /api/v1/me/action-items | 已入站本人；按源域复核当前资格 | 无新增权限或统一办结操作 | 仅本人邀请、负责人表决、署名、延期权益重新同意、当前公告修订确认和有资格参与的投票。不因平台管理员身份扩大范围；消息已读不改变业务。 |
| 公告与投票中心 `/api/v1/{announcements,polls}/browse`、`/manageable` | 当前账户、资源的权威作用域 | 不创建新授予 | 浏览核当前受众；可管理按对应作用域直接管理权另算，不含项目干预。筛选不会扩大作用域。仅平台或服务器管理员可进入 `/manage/announcements`、`/manage/polls`；仅有项目直接管理权走对应业务页，查询不授写权限。 |
| 公告确认进度与人员 | 与该公告当前管理权及当前有效修订绑定 | 普通读者仅 `self` | 管理列表与摘要仅统计当前受众，单独游标才披露人员与确认时间；不披露历史名单。投票汇总规则独立，管理员也不得提前查看，不在中心披露个人选票。 |

## 判定模型

下表定义业务权限，不代表接口已开放。[授权目录契约](authorization-catalog-contract.md)说明判定解释，[V71 后端 API 入口](../api/README.md)列出接口及运行门槛。解释只给候选来源、已验证版本和复查期限，不是可复用的 ALLOW。查看他人解释须当前 `platform.authorization.explain`，并保留最小 90 天访问审计，不披露私文、会话或密码证据。

- **登录与二次认证。** 身份、会话、SSO／管理员令牌、CSRF 证明、导航、ID、版本、游标和回执均不能替代当前业务授权。启用[浏览器登录](../web-security/bff-runtime-contract.md)时使用独立浏览器会话，缺少或错配撤销同步配置时拒绝启动。普通操作核当前登录、已同步的撤销状态和所属域的当前权限；初登、治理、邀请、平台继承、敏感资料及游戏操作保留各自的[当前资格检查](../web-security/independent-browser-session-contract.md#状态撤销与权限)。不能把普通读取的失联规则用于绕过资格检查。二次认证使用[发起登录内的近期 SSO 密码证据](../web-security/password-evidence-contract.md)，从认证时起最多 15 分钟；V1 不要求 MFA（[ADR-0023](../adr/0023-use-password-reauthentication-without-mfa-in-v1.md)）。进程重启终止旧本地登录及近期密码证据（[ADR-0024](../adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)）。未知 epoch 保持适用范围封闭，直到经核验恢复；相同事实替换也不能复用旧 ALLOW。`sid` 退出不等于账号资格或游戏连接结束。[SSO 对账](../web-security/sso-reconciliation-contract.md)是内部操作，仅普通平台管理员可查汇总状态，不披露主体或凭据。OAuth 结果只用于[已知令牌清理](../web-security/security-state-contract.md)，本地拒绝不等待远端撤销回执。
- **入站与分配。** [邀请兑换](entry-invitation-contract.md)建立或保留本人接受的关系，不授管理权。[作用域访客邀请](scoped-invitation-contract.md)和[附权益成员邀请](../servers/member-invitation-entitlements-contract.md)只允许按目的检查封存内容。已就绪者整组授予，待初始化者先保存待激活组；自然到期不取消已接受的组，明确撤销可关闭待激活组，重放不续期。附带服务器权益的签发需要发起登录内近期密码、理由、确认和服务器版本，接收时逐服明确同意。
- **治理与资料。** [管理员治理](administrator-governance-contract.md)和[访问治理](access-governance-contract.md)保护最后一名可用管理员；降级按领域清理依赖，暂停保留关系，恢复只解除限制。[本人资料](profile-contract.md)的文字、站内名、头像与联系方式共享强 ETag，不可代改。社区目录、单人详情、治理查询和特殊联络查阅按下表分别授权。
- **通知。** [通知](notification-contract.md)的分页、未读总数、单条及全部已读均限当前收件人，GET 不确认，其他收件人的 ID 返回 404；管理汇总不授收件箱权，[普通提醒](../servers/whitelist-reminders-contract.md)开关不影响安全或生命周期通知。标记已读不办结业务事项。 投递统计和诊断限当前就绪平台管理员，不可查看收件人、原始错误、正文或代他人重试。
- **Minecraft 人员操作。** [连接历史](../minecraft-gateway/human-connections-contract.md)按存储的已确认归属或精确本服关联读取，包括合资格的归档保留历史；已知主体查找仅限活动服务器既有 GRANT 用途，不是全站目录。[本人 END](../minecraft-gateway/own-minecraft-connection-end-contract.md)用 `session.self.manage` 结束存储归本人的一条已确认连接，核当前登录、SSO、epoch、资料、Origin／CSRF、已检查版本、确认、幂等键、必需审计及精确操作与指令映射，无额外密码。[平台 END](../minecraft-gateway/platform-connection-end-contract.md)用不可委派的 `platform.minecraft_connection.manage`（`SYSTEM_ROLE`／`PLATFORM`／`PLATFORM_ADMIN`）有界检查选定网关的已确认历史或执行单条全局 END，写入与重放须发起登录内近期密码、理由、确认、版本、幂等键及当前角色；GET 不加密码。可用性取决于实际准入、网关与执行服务。[作用域 END](../minecraft-gateway/scoped-connection-end-contract.md)用不可委派的 `server.session.end`，只对执行时仍在管理服的同一次原生到达生效，须理由、确认、当前版本、幂等键及近期密码；未知、别处或已换代均不动作，不回退全局 END。`server.session.read` 只见关联掩码来源；[完整未到期来源](../minecraft-gateway/minecraft-network-source-contract.md)另用不可委派的 `platform.minecraft_source.investigate`（`SYSTEM_ROLE`／`PLATFORM`／`PLATFORM_ADMIN`），须发起登录内近期密码、理由、确认及必需审计。均不授批量 END、管理员绑定或 SSO 治理权。
- **网关归属。** 每台网关仅一个当前[凭据](../minecraft-gateway/gateway-service-credentials-contract.md)，替换立即停用旧键。[端点发现](../minecraft-gateway/gateway-endpoints-contract.md)仅见网关自身 Velocity 目标，不等于业务绑定；私有元数据和端点绑定用 `platform.gateway.manage`，变更须发起登录内近期密码、理由、确认及端点版本，服务器管理员不能绑定。[尝试与连接](../minecraft-gateway/login-attempt-connection-contract.md)、[浏览器确认](../minecraft-gateway/minecraft-browser-confirmation-contract.md)和[直接准入](../minecraft-gateway/direct-minecraft-admission-contract.md)是独立检查：原生结果不等于绑定，确认不等于资格或目标准入；ALLOW／重放仍核当前 SSO、绑定、分支、作用域、服务器、封禁和支持。[旧式重试窗口](../minecraft-gateway/legacy-retry-window-contract.md)仅复用已认证的精确原生结果，另核当前时间、进程、尝试及名称头；未知、关闭、陈旧、UUID_HINT 或已有路由不打开窗口。原事实／绝对期限不重放成新权。安全 END、界面导航、配置映射或[插件请求](../minecraft-gateway/configured-plugin-entry-contract.md)不授予权限。
- **缩权不等于物理回执。** [执行](../minecraft-gateway/gateway-execution-command-contract.md)和[原生关闭](../minecraft-gateway/native-closure-recovery-contract.md)核当前服务主体及精确归属，无须已撤目标作用域；日志重放只恢复已观察的历史关闭。[人工执行检查](../minecraft-gateway/game-reduction-reporting-contract.md)重新检查当前调用方权限，不授准入或披露原始连接。内部绑定／SSO 失效可汇入主体状态，不授 SSO 写权限。[自然到期](../minecraft-gateway/natural-expiry-contract.md)属于系统操作，剩余独立来源仍可支持游戏。到达、permit、数据库检查及待执行指令不证明物理实施；[ADR-0006](../adr/0006-apply-authorization-reductions-before-success.md)要求相应屏障和物理证据。失联时已建立游戏与新准入分别处理，不承诺有限物理执行时限（[ADR-0037](../adr/0037-preserve-established-gameplay-during-laslog-outages.md)）。
- **服务器与白名单。** 见[服务器管理](../servers/server-management-contract.md)、[规则](../servers/rules-acceptance-contract.md)、[白名单](../servers/whitelist-management.md)及[访客资格](../servers/visitor-qualification-contract.md)。创建及角色变更须发起登录内近期密码，普通配置及本人确认规则不加密码；规则换版不取消既有白名单。初次申请须无有效权益，说明最多 2,000 码点；普通审核不加密码，拒绝及自审通过必填理由，首个终态有效。[独立来源](../servers/multiple-entitlements-contract.md)保各自期限依赖，续期到期前延长原记录，自然到期后新建；移除／放弃同时关闭所附续期，不新增续期冷却。最后访客支持丧失时结束依赖权益并关闭待审访客申请，不新增冷却；成员变化不改来源或独立访客支持及封禁。当前[封禁](../servers/ban-appeal-contract.md)阻提交、批准、直接授予和延长，冷却豁免不能绕过；设封禁拒绝确切待审初次申请及续期。[归档与恢复](../servers/server-archive-contract.md)关闭待审申请无新冷却，恢复为 PAUSED，不复活原有权益。
- **保留与恢复。** [服务器删除](../servers/server-deletion-contract.md)依赖独立抑制服务，hold 不改原 30 天截止。[审计导出](retention-audit-export-contract.md)仅普通平台管理员读普通元数据 CSV，最多 31 天／1,000 行／4 MiB，不含自由理由、凭据或受保护正文，先提交不可变生成证据再返回文件。[业务文字到期](business-text-retention-contract.md)只保最小元数据；只有固定系统流程可清除到期文字。[主机恢复](host-recovery-contract.md)绑定发起登录、密码及主机确认，最多一小时，不继承普通权限。绝对截止遵循 [V1 宿主机 UTC 边界](../web-security/bff-runtime-contract.md#v1-host-utc)；就绪、恢复和对账回执不授权。
- **其他所属边界。** 本人浏览器安全操作只允许当前代次的本人清单及精确本地 END，不授 SSO 结束或冒用权；清单使用用途绑定的五分钟保护游标（见[浏览器 API](../../../docs/zh-CN/integration/browser-api.md)）。[访客分配](visitor-assignment-contract.md)变更须当前普通平台管理员、发起登录内近期密码、理由、确认及版本，并由实际服务验证精确作用域。[服务器资格](../servers/visitor-qualification-contract.md)支持 `server.access.qualify`，不是独立的 `server.content.read` 路径。[项目资料](../collaboration/project-management.md)仅含必填名称（1–64 Unicode 码点）及选填摘要（最多 500），不授项目到服务器或游戏权。

每次受保护操作都根据“授权主体、动作、权威目标资源、权威作用域、当前限制”重新判定。角色、成员关系、负责人关系或访客分配只提供候选权限，不能绕过 SSO/平台状态、暂停、封禁、生命周期、到期或删除等待期。默认拒绝；作用域必须由资源所属服务从权威数据推导，不能信任客户端传入。

高风险操作影响沿用对应操作的当前领域权限和精确作用域，不增设可授权能力。封禁、白名单移除与访客撤销的影响不披露被抑制人员；游戏连接数量另须 `server.session.read`，且仅统计可见的确切 ALLOW 关联，不证明实时在线或断开。项目负责人路径与平台干预路径独立，不扩大项目管理员权限。影响读取不替代命令检查，不解除最后可用平台管理员保护，也不免除密码、理由、明确确认或版本限制。

权限键只代表一个稳定业务能力，不代表某个资源实例。

## 权限来源

- `BASELINE`：所有可使用 LAS LOG 的已准入主体都有的自助能力，不能逐项授予/撤销；完全阻止使用应使用平台访问暂停。
- `MEMBERSHIP`：由有效平台成员关系产生，不是可分配角色。
- `SYSTEM_ROLE`：发布受控的系统角色。V1 只有平台管理员和按服务器固定的服务器管理员。
- `SCOPED_ASSIGNMENT`：限定在一台服务器或一个项目的角色分配。
- `VISITOR_ASSIGNMENT`：明确允许授予访客、带资源作用域和可选到期时间的分配。
- `SERVICE_ASSIGNMENT`：给指定非人类服务主体的集成权限。

## 平台与自助

| 权限键 | 来源 | 访客 | 成员 | 平台管理员 | 边界 |
| --- | --- | ---: | ---: | ---: | --- |
| `profile.self.read/update` | BASELINE | 是 | 是 | 是 | 只读/改自己的 LAS LOG 资料 |
| `people.directory.read` | MEMBERSHIP | 否 | 是 | 是 | 要求已初始化。可查社区目录、单人详情和社区头像；数字分页只统计可见资料，仅为获准的正式成员行返回活动摘要。原游标页和单人详情仍可读取经净化的社区活动，仅单人详情可披露符合条件的成员 QQ。 |
| `platform.people.directory.read` | SYSTEM_ROLE | 否 | 否 | 是 | 已初始化普通管理员可查询本地非终态人员，包括暂停和待初始化主体。结果不含 QQ。 |
| `notification.self.read` | BASELINE | 是 | 是 | 是 | 查看、确认自己的留存通知；关联入口另按所属业务当前权限过滤，不授予业务读取或操作能力 |
| `notification.self.preferences.update` | BASELINE | 是 | 是 | 是 | 仅修改本人全局普通白名单提醒；精确版本／确认／审计，无额外密码，不静音安全生命周期、不代改他人。 |
| `session.self.manage` | BASELINE | 是 | 是 | 是 | 管理自己的 LAS LOG 会话和 Minecraft 连接，不管理 SSO 会话 |
| `authorization.self.explain` | BASELINE | 是 | 是 | 是 | 解释自己的有效判定，不泄露受限证据 |
| `platform.content.read` | MEMBERSHIP | 否 | 是 | 是 | 普通已发布平台/服务器成员受众内容；永不授予访客 |
| `project.create` | MEMBERSHIP | 否 | 是 | 是 | 需有效成员且未被禁止创建项目 |
| `platform.invitation.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 创建、查阅邀请与兑换历史、撤销未来兑换和待激活附件；历史不披露凭据，撤销不回收已授资格 |
| `platform.visitor_access.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 按人员和资源查看独立授权记录；在原版本、近期密码、理由与确认门槛下建立、延长、缩短或撤销 |
| `platform.membership.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 成员准入与移除；升级仍由本人兑换。特殊查阅已登记成员 QQ 须发起登录内近期密码、理由、确认及审计。不是普通成员详情的读取条件。 |
| `platform.access_suspension.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 带理由、通知、审计地暂停/恢复平台访问 |
| `platform.administrator.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 管理平台管理员且至少保留一名可用管理员 |
| `platform.audit.read/export` | SYSTEM_ROLE | 否 | 否 | 是 | 查看/导出平台审计；导出需二次认证 |
| `platform.authorization.explain` | SYSTEM_ROLE | 否 | 否 | 是 | 解释他人的 LAS LOG 判定，不冒用其会话 |

V1 不设置独立的邀请管理员、成员管理员或审计管理员。平台管理员继承服务器和项目业务权限，但日常介入仍须遵守理由、通知、二次认证和审计要求。Recovery Administrator 是短期主机授权，不属于本矩阵，也不能继承平台业务权力。

### 阶段一人员身份初始化、查询与资料披露（ADR-0039）

本节的人员门禁与披露条件适用于上表列出的能力，不新增授权。见[人员身份契约](people-directory-and-handle-contract.md)及[独立浏览器会话权限边界](../web-security/independent-browser-session-contract.md#状态撤销与权限)。

- **集中操作门禁，不隐式撤权**：初始化要求必要唯一 `@handle`，正式成员另须有效 QQ；访客 QQ 选填。`displayName` 可选、可清空，未设时显示 `@handle`。普通业务读取、参与和治理（含普通平台管理员）要求调用者已初始化；不按 `SYSTEM_ROLE` 整体豁免。待初始化返回 `403 PROFILE_INITIALIZATION_REQUIRED`，不改变原成员／访客关系、角色、白名单、访客分配、归属或历史。
- **门禁只消费事实**：按操作复用当前本地入站、成员及最少存在性信息；不为此装载 QQ 正文，不给所有请求加门禁，不授予或缓存权限。无需就绪的操作不触发门禁查询；本人状态可为解释缺项读取事实，不能反过来要求先就绪。
- **调用者例外**：认证／登出／CSRF、本人 `entry-state`／初始化／资料／通知／授权解释／安全会话、入站邀请检查与兑换、`BOOTSTRAP`／`RECOVERY` 保留原准入，不额外检查初始化；附加邀请资格不因兑换自动向待初始化者开放。本人按原约束退出项目、放弃白名单、撤回申请或申诉时，保留取得本人精确记录、版本或影响所必需的读取，不扩大为普通领域读取。所有权、作用域、版本、确认、幂等和既有业务限制不变。现有入口包括：
  - 项目成员本人：`GET /api/v1/projects/{projectId}/membership-exit-impact` 与 `POST /api/v1/projects/{projectId}/membership-exit`；负责人本人：`POST /api/v1/projects/{projectId}/owner-exit` 及退出所需的本人关系和版本读取，不豁免负责人治理列表。
  - 服务器权益、申请和申诉本人路径（均在 `/api/v1/servers/{serverId}` 下）：`POST /entitlements/{entitlementId}/surrender`（`GET /entitlements/{entitlementId}/me`）、`POST /applications/{applicationId}/withdraw`（本人范围内读取 `/applications/me` 与 `/applications/{applicationId}`）、`POST /appeals/{appealId}/withdraw`（本人范围内读 `/bans/{banId}/appeals/me` 与 `/appeals/{appealId}/me`）。
- **目标规则与安全不变量**：新授或扩大资格须在候选筛选及写入时核验目标已初始化，查询结果不能替代提交检查。已存在的业务候选路由包括 `GET /api/v1/projects/{projectId}/member-targets` 与 `/administrator-assignment-targets`（同一项目路径下）、`GET /api/v1/works/{workId}/attribution-targets`、`GET /api/v1/servers/{serverId}/entitlements/targets`；所有入口沿用具体用途与作用域。治理查询、撤权、历史引用及既有关系处置不加此目标条件。`usable` 与最后可用管理员保护不看初始化；`MinecraftBrowserConfirmation`、身份绑定（包括首次／新增绑定）、直连准入及在线游戏安全机制不改。
- **社区人员查询（`MEMBERSHIP`／`PLATFORM`，仅合资格且已初始化的正式成员）**：`GET /api/v1/people`、按 `@handle` 或 `principalId` 的单人详情与社区头像共享成员准入和披露边界。访客／未入站拒绝，知道 UUID 不授访问；平台管理员按相同投影读取，只可见本地有效任命标签，不披露治理元数据。不同于 `profile.self.read`，不借此标记 `platform.content.read` 已全域实现。
- **QQ 按目的披露**：仅合资格且已初始化的正式成员在普通详情看本地正常、已初始化正式成员的 QQ。目录、普通摘要与访客／降级主体普通详情无 QQ。特殊治理查阅仅按现有成员联络目的，由当前已初始化且拥有 `platform.membership.manage` 的普通管理员调用；要求发起登录内近期密码、单行非空理由、确认与 `MEMBER_CONTACT_READ` 最小审计，不扩张至访客。
- **访客业务摘要与作用域头像**：仅在双侧授权的业务场景随业务响应返回必要摘要（`principalId`、`handle`、`displayName`、`hasAvatar`，不含 `bio`、QQ 或 SSO 状态）。资源所属服务在同一授权快照验证当前资源读权和目标关联，复用投影、头像读取与预算；不提供通用摘要 API 或访客 `principalId` 直读。
- **治理查询与目标本地判定**：`GET /api/v1/admin/people` 仅向已初始化且持有对应权限的普通平台管理员开放，可检索同 `issuer` 正常、暂停或待初始化的非终态本地主体（含精确 `principalId` 排障）。批量无 QQ、无逐目标 SSO。资料、头像、摘要与特殊成员联络查阅按本地状态，不因目标 SSO 冻结／删除待定隐藏；调用者自身 401／403／503 在查目标前返回。保留单目标治理安全核验；部署须启用后台对账并检查非活跃主体容量。

[旧式路由治理](../minecraft-gateway/legacy-route-governance-contract.md)已实现 `minecraft.authentication_route.change`（`SYSTEM_ROLE`／`PLATFORM`／`PLATFORM_ADMIN`），只限当前平台管理员，不可委派或授予访客。浏览器接口依赖已配置 BFF、准入及网关登录，且须有实际 `OfficialNameProfiles` 服务。GET 检查当前权限，不加近期密码；CLEAR、明确 SWITCH 及原键命令重放须发起登录内 15 分钟密码证据。新变更须具体理由、确认、明确影响确认、已检查版本、幂等键及必需审计。CLEAR 清除现有路由或残留重试窗口，不等于切换到 OFFLINE；SWITCH 须已有路由并明确选择模式，两者均清残留窗口。仅影响所有大小写变体的未来旧式名称选路，UUID_HINT 独立。当前归属冲突或官方查询结果不明时拒绝。按契约保留已确认的精确连接，不踢人、不授管理员绑定 CRUD 或 SSO 权限、不转移身份、权限及存档，也没有用户申请流程。

## 服务器生命周期（仅平台管理员）

| 权限键 | 作用 |
| --- | --- |
| `server.create` | 创建受管服务器及初始配置 |
| `server.lifecycle.archive/restore` | 均须原login近期密码／理由确认／server版本；归档关闭待审无新冷却，恢复仍PAUSED／不复活 |
| `server.deletion.request/cancel/hold` | 仅平台管理员：归档后等待绝对30天；REQUEST／UNHOLD近期密码，CANCEL／HOLD无额外密码；全需理由确认和双版本，hold保原截止，EXECUTING不可取消，无人工执行绕过。 |
| `server.administrator.manage` | 任命、到期或撤销指定服务器的固定服务器管理员 |
| `platform.gateway.manage` | 网关凭据轮换与服务器作用域管理，不另提供逐服务器凭据权限 `server.credential.rotate` |

删除等待期结束由受控保留流程执行，不设置人工“立即执行删除”权限。

## 服务器管理员（每台服务器固定作用域）

服务器管理员可管理本服务器的普通资料、规则、资源、申请入口、白名单申请/授予/延长/移除、服务器封禁/申诉、连接、公告和投票。直接授予可新增独立来源，延长／移除仅精确一条；移除后的7d新申请冷却不取消其他有效来源，主体级禁入使用封禁。成员及合资格访客来源保持独立：

`server.profile.update`、`server.rules.manage`、`server.resources.manage`、`server.application_intake.manage`、`server.whitelist_application.review`、`server.whitelist_entitlement.grant/extend/remove`、`server.ban.manage`、`server.ban_appeal.review`、`server.session.read/end`、`server.audit.read`、`server.announcement.manage`、`server.poll.manage`。

`server.profile.update` 同样管理本服公开地址覆盖和有序展示字段（继承平台默认、明确确认、强 `If-Match`、必要配置审计），不授权修改平台默认、网关内部入口或准入。

`server.session.read` 仅查询由本服实际 ALLOW 关联的保留连接历史（含允许查看的归档历史），不表示当前在线；关联来源只有掩码。

`GET /api/v1/manage/servers` 及 `applications`、`appeals`、`bans`、`entitlements` 子路由只在当前合格登录、资料就绪和平台或确切服务器管理范围内提供聚合/分页读取；返回前重新核验范围。`administrators` 仅平台管理员，返回当前有效的固定任命。工作清单、台账和连续处理不新增能力键，不改变原审查、近期密码、确切版本、幂等或审计条件，不构成实际入服或执行证据。

他们不能创建/归档/删除服务器、任命管理员、轮换网关凭据或管理项目。可自审/自授予自己的白名单，但必须标记自审并审计；不能对自己施加/解除封禁或审核自己的封禁申诉，需另一名服务器管理员或平台管理员。服务器归档后普通配置、角色及白名单建立／延长停止，但封禁／解封／申诉治理与本人申诉按原限制继续，解封不覆盖归档；独立自动到期及历史读取继续，恢复不会自动开放申请入口。

直接授予面向已知且当前合资格的成员或具独立有效资格的访客，须理由、确认、服务器 If-Match、幂等键，且无待审申请，不加近期密码。授予新增独立来源，不因已有有效支持而拒绝，也不改变既有来源。行政移除须发起登录内近期密码、理由、确认及精确权益版本；新增 7 天重新申请冷却，保留原审批及来源历史，并执行必需的通知及审计。

直接延长 `server.whitelist_entitlement.extend` 沿用实际本服作用域或平台继承，只能操作一条精确、当前有效的定期来源，并须保持原来源资格（含访客所依赖的有效支持）。须设置更晚到期或明确无限期，并核理由、确认、权益 If-Match、当前目标资格及必需通知、审计；不加近期密码。独立的 `server.whitelist_cooldown.end` 仅限 SYSTEM_ROLE／SERVER_PLATFORM_ADMIN，**不在服务器管理员固定角色内**：须发起登录内近期密码、理由、确认、服务器 If-Match 及精确来源摘要，仅豁免已检查的来源 ID，不授白名单或绕过封禁。

## 服务器参与者自助

| 权限键 | 成员 | 访客 | 备注 |
| --- | ---: | ---: | --- |
| `minecraft.identity_link.self.manage` | 是 | 是 | 查看本人有效 PREMIUM／OFFLINE 绑定并按模式完成挑战；[OFFLINE 释放](../minecraft-gateway/offline-identity-release-contract.md)与 [PREMIUM 解绑](../minecraft-gateway/premium-identity-release-contract.md)为独立的现任归属人自助操作。变更和重放须发起登录内近期密码、已检查版本及确认，读取不加密码；OFFLINE 另须存档交接确认，PREMIUM 不接受此确认。不会仅凭相同 UUID 归属待确认连接，也不能覆盖未释放的他人绑定。 |
| `server.relationship.self.read` | 是 | 是 | 查看自己的申请、资格、冷却、封禁、申诉及公开结果 |
| `server.rules.self.accept` | 是 | 需独立有效`server.access.qualify` | 本人明确接受当前不可变规则，不授qualification/白名单/game；参与者展示同受众 |
| 本人服务器资格汇总（非可授角色） | 是 | 逐服需独立有效 `server.access.qualify` | `GET /me/server-access` 和工作台服务器卡片只读。仅本人可见、未抑制的活动服务器。展示权益并集、受理、封禁、本人申请、规则和冷却事实，不提供游戏准入、规则同意或命令资格。 |
| 服务器展示（非可授角色） | 是 | 逐服需独立有效 `server.access.qualify` | `GET /servers/{id}/presentation` 只返回活动且未抑制服的展示资料及生效公开玩家地址；不返回内部端点、个人或管理记录。公告、投票、统计另按各自读权；访客只获准查看统计人数，不查角色数、在线名单或排行。 |
| `server.whitelist.apply` | 是 | 需 `server.access.qualify` | 还需入口开放、本人接受当前规则、无封禁/冷却或已有有效权益 |
| `server.whitelist.renew` | 是 | 需 `server.access.qualify` | 明确本人精确来源ID版本／原资格／有效定期／30d窗口／本人currentruleack／OPEN／无待审或冷却／server版本／说明确认，无额外pwd |
| `server.whitelist.withdraw` | 本人SUBMITTED | 本人SUBMITTED | 明确本人撤回＋checkedapplicationversion，同服24h重新申请冷却，无管理员替人撤回 |
| `server.whitelist.surrender` | 是 | 是 | 本人精确来源版本／warning-confirm，无额外pwd或新cooldown；其他来源及旧cooldown／ban／visitorassignment仍独立 |
| `server.ban_appeal.submit` | 是 | 是 | 本人有效ban/version/statement≤2000/confirm-key/onepending，同ban reject-withdraw7d，无额外pwd或虚构member/visitor资格 |

访客白名单资格只有在至少一个匹配的 `server.access.qualify` 有效时才有效；服务器管理员只能处理已合资格的白名单业务，不能扩大访客外层范围。

### Minecraft 活动统计读取

| 数据 | 成员 | 访客 | 边界 |
| --- | --- | --- | --- |
| 全服人数、角色数和趋势 | 是 | 否 | 汇总不返回名单或网关标识 |
| 单服人数和趋势 | 按当前作用域 | 按当前作用域 | 沿用参与者或单服管理员的历史读取边界；角色数仅成员 |
| 在线角色名单与游玩参与统计 | 按当前作用域 | 否 | 单服也仅成员；名单按当前资料可见性脱敏，每页复核权限 |
| 本人时长与 Minecraft 账号明细 | 仅本人 | 仅本人 | 不接受指定他人；不可逆删除中的服务器分项立即隐藏 |
| 社区资料活动与当前游戏账号概览 | 是 | 否 | 沿用 `people.directory.read`；不展示游戏 UUID、绑定引用或分服活动，不借治理／业务查询披露 |
| 本人前台网页访问 | 是 | 是 | 已入站且已初始化；沿用本人资料读取门禁，独立 Origin／CSRF，不记录网址 |
| 选择 Minecraft 默认展示账号 | 是 | 是 | `minecraft.identity_link.self.manage` 当前本人及当前绑定；独立 Origin／CSRF，不要求解绑的密码或执行证据；不改变游戏权限 |
| 时长排行榜 | 按当前作用域 | 否 | 含单服榜均仅成员，每页重新核权；本地正常且已初始化的上榜者显示昵称或 `@handle`，不返回内部主体 UUID 或 Minecraft 身份 |

以上读取须当前登录、已入站并完成初始化。使用独立浏览器会话时，OP 暂时不可用不撤销仍有效的本地普通读权；仅凭平台继承权限读取归档服仍需当前 SSO 资格。安全或授权状态无法确认则保留拒绝或不可用。机器上报仅写自己网关。统计结果不授资格、白名单、结束连接或治理权限；详见[活动统计契约](../minecraft-gateway/activity-contract.md)。

## Minecraft 网关服务权限

ADR-0035 移除此前规划但未进入已实现47键目录的 `server.offline_join_pass.issue`。浏览器owner确认及目标准入资格继续要求，不新增独立签票权限或接口；`minecraft.access.evaluate`从已存确认连接推导身份／owner，不接受请求自报人类／UUID。

每台网关是仅限自己服务器的 `SERVICE_ASSIGNMENT`：

`minecraft.binding_challenge.create`（创建身份绑定或离线连接确认挑战；模式和身份来自网关，创建挑战不占用或覆盖绑定）、`minecraft.access.evaluate`（请求服务器+UUID+连接的权威判定）、`minecraft.connection.report`（报告连接生命周期和最小来源信号）、`minecraft.disconnect.execute`（执行属于自己的断开指令）。服务凭据不与人类账号共享。

## 项目成员与治理

| 权限键 | 负责人 | 在任项目管理员 | 普通项目成员 | 平台管理员 |
| --- | --- | --- | --- | --- |
| `project.member.manage` | 是 | 是；不得移除同级／负责人 | 否 | 独立干预 |
| `project.member_invitation.respond` | 否 | 否 | 受邀者本人 | 否 |
| `project.membership.leave` | 是（先退出负责人） | 是 | 是 | 否，仅本人退出 |
| `project.profile.update` | 是 | 是 | 否 | 独立干预 |
| 旧项目一次性分类（不可授） | 是，当前成员且项目可变，明确确认受影响任期 | 否 | 否 | 否，平台身份不替代负责人 |
| `project.business_status.manage`（已分类项目） | 是，当前成员且项目可变 | 是，仍在任的当前项目成员 | 否 | 否，平台身份本身不授权 |
| 已分类项目进度、阶段及任务日常管理（不可分配） | 是，当前成员且项目可变 | 是，仍在任的当前项目成员 | 否 | 否，平台身份不替代项目关系 |
| 已分类项目任务读取及自助（非角色授予） | 当前项目成员 | 当前项目成员 | 当前项目成员；只编辑及删除自建任务，只有当前指派者可改状态或勾选 | 须按实际项目成员、创建者或指派关系判定 |
| `project.administrator.manage` | 是 | 否 | 否 | 介入 |
| `project.owner.manage` | 所有负责人一致同意 | 否 | 否 | 仅强制介入 |
| `project.visibility.manage` | 是 | 否 | 否 | 介入 |
| `project.visitor_admission.manage` | 是 | 否 | 否 | 介入 |
| `project.lifecycle.archive/restore` | 是 | 否 | 否 | 介入 |
| `project.deletion.request/cancel` | 是 | 否 | 否 | 代表负责人介入 |
| `project.deletion.hold`、`project.suspension.manage` | 否 | 否 | 否 | 是 |
| `project.audit.read` | 是 | 否 | 否 | 有界继承审阅 |
| `project.daily_audit.read` | 是 | 仅日常业务审计 | 否 | 有界继承审阅 |
| 协作成员名册、合资格人数（只读） | 现时可读项目且为正式成员 | 同左 | 同左；按实际项目读取权限 | 仍核正式成员及实际项目读取；与原治理列表独立 |
| 本人待处理邀请简介（只读） | 仅确切受邀者本人 | 同左 | 同左 | 平台身份不替代受邀者；不授项目权限 |

V94 使用[固定项目策略](../collaboration/project-management.md#固定治理策略v94)：管理员具有与负责人相同的日常管理范围，无普通授权角色、委派能力或逐项目开关。任免、负责人共识及其他核心保留；平台干预仍独立。保留历史和原任期，不授权未获精确复核的旧库。

[项目类型与业务状态](../collaboration/project-management.md#项目类型与业务状态v6)增加独立分类和状态操作。V92 不迁移任何权力；V94 切换固定治理，不改变分类的现时确认规则。一次性分类需要负责人查看、明确确认并提交当前管理员影响；两项操作均核当前登录／SSO、平台与项目成员、受抑制／冻结状态、版本、确认、幂等和必需审计。未经授权的访问不因读到状态、工作台路径或旧回执而获权。平台人员只有实际拥有同一项目的合法内部关系才可作为该关系执行普通操作；不新增独立的状态干预入口。

普通成员准入仍须邀请并由当前有效平台成员接受，不能由管理者直接添加；受邀者失败不消耗或转让邀请，邀请原始有效期七天。唯一直接建立成员关系的窄例外是下述以特定唯一负责人丧失原因归档的零负责人恢复。普通成员退出结束依赖角色/管理员分配；负责人先走仅结束负责人关系的独立 owner-exit，再显式退出成员关系。普通成员移除不能悄悄改变负责人。

### 项目治理接口与审阅边界

上表资料／创建政策现有真实已批准源码路径，未来内容所属仍不可用；当前项目治理接口如下：

| 精确权限键 | 来源／PROJECT 路径 | 可委派 |
|---|---|---|
| `project.member.manage`、`project.profile.update`、`project.business_status.manage`、`project.announcement.manage`、`project.poll.manage` | `SCOPED_ASSIGNMENT`／`PROJECT_ADMIN` | 否，固定日常策略 |
| `project.member_invitation.respond`、`project.membership.leave` | `BASELINE`／`PROJECT_SELF` | 否，仅本人精确目标/关系 |
| `project.administrator.manage`、`project.owner.manage`、`project.visibility.manage`、`project.visitor_admission.manage`、`project.lifecycle.archive`、`project.lifecycle.restore`、`project.deletion.request`、`project.deletion.cancel` | `SCOPED_ASSIGNMENT`／`PROJECT_OWNER` | 否 |
| `project.deletion.hold`、`project.suspension.manage` | `SYSTEM_ROLE`／`PROJECT_PLATFORM_ADMIN` | 否 |
| `project.audit.read`、`project.daily_audit.read` | `SCOPED_ASSIGNMENT`／`PROJECT_READ`；合法平台审阅继承 `SYSTEM_ROLE` | 否 |

权限解释保留既有六种来源。`project.create` 只供未受新建限制的有效平台成员；`project.content.read` 仍须符合访客准入和生命周期。资料写入须验证当前固定日常关系、可变状态、版本及操作键；平台在独立干预路径提供 context／理由。PROFILE 历史只查询精确项目，不保留旧、新文本。权限说明不是执行许可。

当前合资格平台管理员可无干预理由、近期密码地读取治理、成员/负责人名册、管理者邀请详情、管理员任命与保留期内的历史角色证据、负责人提案/响应和合法业务审计/历史。读取仍核当前 SSO/登录/平台、精确项目/资源及保留期限，只披露业务 DTO，不授普通负责人/委派写权限，也不披露受保护选票、Minecraft 来源或平台安全材料。

实际平台写类别走显式干预接口：成员邀请/移除、管理员任免、强制负责人移除/窄恢复、可见性/准入、归档/恢复，以及代表负责人的删除请求/取消。每次要求适用 context/理由、已检查版本/确认、必需审计及负责人通知意图；目标准入/状态限制继续有效。普通退出和邀请响应仍限本人，平台不能冒充。每次负责人新增批准、强制移除、恢复任命和删除发起使用发起登录 900 秒近期密码证据，不给普通治理或读取增加统一密码门槛。

普通新增负责人要求候选人是已有合资格项目成员，在项目锁及 `ownerSetVersion` 下获所有当前负责人一致同意；提案无人工到期，集合变化使旧待决同意失效。主动退出/强制移除拒绝移走最后一人。只有 `SOLE_OWNER_DELETED` 或 `SOLE_OWNER_DEMOTED` 归档且零负责人时可显式原子创建新成员记录及 `PLATFORM_INTERVENTION_REPLACEMENT` 负责人，不复活记录、不自动恢复/解除暂停/重置删除/授其他角色。

项目根删除仍按原两年期限保留必需最小不可变业务审计、可见性尝试和负责人同意证据，读取逻辑到期、由既有 BUSINESS 通道清理。已删除项目审计/历史及最小墓碑仅当前平台审阅可见，不是前负责人 ACL。本源码映射不声称最终测试、浏览器或部署验收通过。


## 项目动态与统一点赞（V97）

| 操作 | 当前授权 |
| --- | --- |
| 读动态和点赞数量 | 当前可读项目／作品；访客须有独立当前项目授权和访客准入。作品发布行还须当前可读、已发布、有确证首次发布时间。 |
| 发布手动动态 | 资料就绪、有效正式成员且当前为该项目成员；项目可变。 |
| 编辑手动动态 | 仍为合格项目成员的原作者；核强版本，不能借管理员权限编辑他人内容。 |
| 暂存、替换动态图片 | 当前原作者及精确动态版本；新建只用本人已核验的暂存范围。在正文命令内采用引用；上限每条 9 张、合计 10 MB。 |
| 读动态图片 | 动态当前可读，且精确动态仍引用该图片。暂存或解除引用的图片不对读者开放。 |
| 删除与置顶 | 合格原作者可删本人；负责人和已分类项目的有效管理员可删其他人的动态、置顶／取消置顶。平台审阅本身不授权写入。 |
| 点赞 / 取消 | 资料就绪的当前正式成员、目标可读且可变；不要求加入目标项目。仅 `WORK` 或 `PROJECT_POST`，访客、草稿和系统事件不可点赞。 |
| 读点赞人员 | 当前有目标阅读权限的正式成员，按社区人员披露边界过滤。 |
| 读通知对应的点赞汇总 | 本人对应的时段、仍是实际创作者及当前可读目标；不适用均不可用。原消息或已读状态不是授权。 |

归档或平台强制暂停时不写入；项目自行标记完工或暂停不等于归档。此切片不新增可委派权限键、访客键、管理干预、订阅或偏好。详见[动态合同](../collaboration/project-activity.md)。

### 项目私有媒体（V99）

不新增权限键。长说明使用当前 `project.profile.update`，封面由当前项目负责人或合资格固定项目管理员管理。已有任务、完成备注及阶段图片沿用各自所属命令的编辑资格、强版本、同源和 CSRF；上传不绑定正文，不授读取权。正文与原图按所属文档重新核权。本人待回应邀请只有精确当前版本的封面缩略图，不授原图、长说明或项目读取权；撤回、到期、回应及封面替换即时失效。见[项目文档与私有图片](../collaboration/project-management.md#项目文档与私有图片v99)。

## 作品能力

已批准T10/T11 catalog `t10-t11-a1`干净切换，实现/证据另见[作品合同](../collaboration/work-management.md)。六个Source保持不变，精确闭合定义不按prefix推权。

| 精确键 | 来源/作用域/路径 | 委派 |
|---|---|---|
| work.create | MEMBERSHIP/PLATFORM/WORK_CREATE | 否，当前Member创建本人PERSONAL |
| work.edit/publish/archive/visibility.manage/visitor_admission.manage/attribution.manage/draft.delete/deletion.request/deletion.cancel | BASELINE/WORK/WORK_OWNER | 否，个人owner；SYSTEM_ROLE只能显式干预候选 |
| work.attribution.respond/withdraw | BASELINE/WORK/WORK_SELF | 否，精确本人请求/关系，不授一般read/manage |
| work.deletion.hold | SYSTEM_ROLE/WORK/WORK_PLATFORM_ADMIN | 否 |
| project.work.create | SCOPED_ASSIGNMENT/PROJECT/PROJECT_WORK | 否，现任有效项目成员 |
| project.work.edit/publish/archive/attribution.manage/draft.delete | SCOPED_ASSIGNMENT/WORK/PROJECT_WORK | 否，精确作品日常管理；仅 edit 允许精确作者协作 |
| project.work.deletion.request/cancel | SCOPED_ASSIGNMENT/PROJECT/PROJECT_OWNER | 否，OWNER_RESERVED |
| work.read | 既有VISITOR_ASSIGNMENT/WORK/VISITOR | 个人作品双门槛，不增第八访客键 |

作品拥有者作用域不变。V103 起新建个人或项目作品的实际创建者自动取得首位作者署名，不补历史作品，也不增加权限。项目作品由当前有效的精确创建者、项目负责人及在任项目管理员管理。显式接受协作、且同一次成员关系仍有效的精确作者仅编辑该作品文字、封面和附件；不发布、归档、删除草稿或管理署名。历史署名、贡献者或外部身份本身不授权。退署名或离开项目撤销对应的协作支持，不改变作品归属或独立受众读取。署名管理者可邀请符合条件的项目外用户；仅准确受邀人可决定接受或拒绝。

WORK 解释绑定精确 WORK；项目作品创建及核心永久删除操作绑定 PROJECT。PLATFORM 个人作品创建无 resourceId。平台角色不能替代普通写，干预候选或说明不是执行许可。写命令仍重新验证实际授权、确认、版本、审计及适用密码。

READABLE当前可读；MANAGEABLE当前manager/owner/platform管理授权含冻结摘要，不代表每项可写；MINE为当前可读且personal owner=caller或project immutable creator=caller，加入/拥有/管理项目或署名不纳入他人作品。退出后本人创建的published仅在仍有正常受众read时留MINE；筛选只收窄，cursor绑定relationship。有用途文件随当前作品读取；未使用文件与库存需要作品管理关系或当前精确作者协作。读取不授权写。

作品目录、标签联想与标签单独读取沿用对应作品的当前可读授权。仅统计当前可见作品，不返回创建者或不可展示的署名；`PARTICIPATING` 不授予访问权限。标签写入与内容编辑同权、同版本，不增加上传、署名或治理能力。

### 文件与存储管理读取

`platform.storage.read`：`SYSTEM_ROLE / PLATFORM / PLATFORM_ADMIN`，不可委派、不可授访客、不是新增角色。每次使用需当前在任平台管理员、资料就绪、当前登录和新鲜资格；权限解释仅给候选，精确资源仍逐请求核验。隐藏、正在抑制和已删除的范围不返回，项目公告草稿仍由有权限的项目负责人或当前在任、有资格的项目管理员读取。此能力不授获文件内容、历史调查、选票、修改或删除权限。

`platform.operations.read` 与 `platform.audit.read` 同属 `SYSTEM_ROLE / PLATFORM / PLATFORM_ADMIN`，每次受保护读取重新核验当前资格；不可委派或授访客，不新增角色。分别限定为[当前本地运行证据、保留期内的普通审计元数据](admin-operations-contract.md)。目标引用不是资源授权；在线审计不授予理由、受保护投票、网络来源、撤回材料调查或导出权限。`platform.audit.export` 的近期密码与单独确认仍然适用。

### 私有文件的图片预览

`variant=thumbnail` 或 `variant=preview` 仅改变作品、公告和投票各自的文件 GET 表示，不授予新能力或扩大受众。作品未用文件仍要求管理读取；公告历史附件仍只通过原调查权限、近期密码及证据流程读取；投票附件不扩大选票披露。HEAD 和历史调查传输仅原件。没有按文件 ID 绕过所属域、公开 URL 或平台管理员专用底层下载接口。

### 平台项目与作品管理列表

两张管理列表仅使用现有平台审阅身份；服务器职务、项目关系、普通成员和访客都不获得此范围。`GET /api/v1/platform/projects` 与 `GET /api/v1/platform/works` 各自复用所属域当前授权和短会话游标，筛选先于分页，仅返回 `items,nextCursor`，不返回项目总数、作品正文、私人文件或隐藏身份。作品默认必须已发布并满足普通成员受众条件；项目归属作品继承父项目可见性。平台审阅身份、调用者本人项目关系及访客额外授予均不等于社区可见。许可范围内的私密和草稿须主动筛选；不新增调查或干预权限。摘要仅只读，所有干预均在完整详情中使用已有精确接口。

## 公告能力

- `platform.announcement.manage`：平台管理员管理平台公告。
- `server.announcement.manage`：该服务器服务器管理员或平台管理员管理服务器公告。
- `project.announcement.manage`：项目负责人或当前有效项目管理员管理项目公告。
- 成员通过 `platform.content.read` 读取普通平台/服务器公告；访客必须同时有 `announcement.read`（单条公告）或 `project.content.read`（项目公告）和对应公告/项目的访客受众准入。

公告管理不授予服务器资格、投票或其他作用域权限；失去管理角色立即失权，创建者没有永久覆盖权。草稿、撤回版本和历史修订需相应审计/安全调查权限才能查看。

## 投票能力

- `platform.poll.manage`：平台管理员。
- `server.poll.manage`：目标服务器服务器管理员或平台管理员。
- `project.poll.manage`：项目负责人或当前有效项目管理员。
- 成员投票资格分别来自平台成员、服务器有效资格或项目成员；管理员身份本身不产生投票资格。
- 访客读取需要 `poll.read` + 投票访客准入；访客投票还需 `poll.vote` 且仍满足投票契约，`poll.vote` 不包含读取权。
- 管理员遵守与普通参与者相同的结果显示时间，不能预览隐藏结果；受保护选票详情只能通过平台安全调查、二次认证、理由和不可变审计访问。
- 决策投票通过只记录治理结论，不自动授予角色、白名单、封禁、归档、删除或结束会话。

## 访客能力目录与双重门槛

| 权限键 | 作用域 | 内容/资格侧门槛 |
| --- | --- | --- |
| `server.content.read` | 一台服务器 | 该条公告/投票受众包含访客 |
| `project.content.read` | 一个项目 | 负责人打开项目访客准入；公告/投票还需自身受众包含访客 |
| `work.read` | 一件个人作品 | 作品所有者打开访客准入 |
| `announcement.read` | 一条公告 | 公告管理者把访客加入受众 |
| `poll.read` | 一项投票 | 已发布投票的冻结受众包含访客 |
| `poll.vote` | 一项投票 | 冻结投票契约允许访客投票，且另有读取权 |
| `server.access.qualify` | 一台服务器 | 这是访问资格门槛，不是内容准入 |

`platform.content.read` 永远不在访客链接/分配中。访客读取每次都同时检查“匹配有效分配”和“内容所有者/管理者开启准入”；任一缺失、到期、缩短、移除或关闭都立即拒绝。`poll.vote` 不包含 `poll.read`，`server.content.read` 不包含 `server.access.qualify`，资格也不包含白名单。

## 审计、删除与恢复

- `audit.self.read`：只能看已向自己披露且脱敏的记录。
- `server.audit.read`：服务器管理员限本服务器；平台管理员可跨服务器。
- `project.audit.read`：项目负责人和平台管理员；项目管理员无通用审计，只看自己管理资源历史和操作回执。
- `platform.audit.read/export`：仅平台管理员；导出需二次认证并审计查询、理由、范围和结果。
- `platform.security_investigation.read`：平台管理员临时读取明确授权的完整 IP、他人受保护选票关联或受限撤回内容。
- `server/project/work.deletion.hold`：平台管理员对相应删除根设置/解除理由化 hold。
- Recovery Administrator 只能执行受限主机恢复动作，不能读取普通业务或导出审计。

### 内容受限调查实现边界——2026-11-17

`platform.security_investigation.read`每次核当前有效平台Member/Administrator，不是普通内容管理或`platform.audit.read/export`。真实owner仅读取指定公告仍保留修订，或指定受保护投票principal的有界签名分页选票。每次须具体理由、明确确认、本次发起login内15分钟密码证据。正常无/过期密码证据返回`403 RECENT_AUTHENTICATION_REQUIRED`；custody/DB/session不可获取仍按原认证不可用契约处理。旧调查成功、回执或文件descriptor不产生未来披露权。

历史附件使用独立JSON POST携带精确revision/理由/确认，再核同一当前权限及revision/file引用后私有流式响应；不以普通下载旁路历史权限。成功和拒绝尝试均须精确证据private不可变访问审计及配套平台审计，必需审计写失败绝不披露。过期逻辑在worker清理前已拒绝。

有效CLOSED受保护投票关闭后两个UTC日历年，系统原子将最终selection迁入新随机UUID记录，不保actor、原接受时间/UUIDv7顺序或旧→新map，并毁全部可重连回执/key/fingerprint/投票audit/通知链。近期调查event不提前删：原event ID、调查actor、时间、outcome保到自身原两年期限；只在精确内部hard-cutoff context清poll/subject/自由reason及中央target/before/after关联。这是受管关联到期，不是管理员改审计；安全事件不得延长该最终关联硬期限。

UTC日历年按各自锚点计算；闰日附近，较早vote审计/回执可能比final关联硬期限稍晚到期。此时不提前删原事件：只在精确受管hard-cutoff清poll/target/关系/自由reason；原actor最小receipt返回`pollId:null`且无选择/披露权，key fingerprint销毁。原actor/time/outcome及原期限保留，到自身期限才正常清，不延长protected关联，也不允许回执重建选择。

**V1范围决定，2026-11-18：**任何角色均不获得事件确认/保留WRITE、手动延期或独立证据保管权限。`platform.security_investigation.read`只在既有保留和删除边界内受审计读取，不续期限、不暗留业务副本。既有server/project/work删除hold独立保留，不暂停按年龄保留到期或protected去关联。这是明确排除出V1，不是尚未实现的发布门槛；见[ADR-0031](../adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)。


## 跨域强制规则

审计对人类管理员只追加不可改；任何主体不得冒用用户会话。平台管理员继承不绕过 SSO 拒绝、主体永久删除、平台暂停、服务器封禁、访客双门槛、投票隐私或删除等待期。权限减少必须在成功响应前生效；依赖服务故障不产生新权限，缓存过期且无法确认时受保护操作 fail closed；已建立 Minecraft 连接遵循其独立可用性规则。每个服务主体独立、限作用域、可撤销，不得获得人类管理员角色。
