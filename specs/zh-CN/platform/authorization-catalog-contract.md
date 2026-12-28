# 共享能力目录与权限解释

[权限矩阵](permission-matrix.md) · [阶段历史](../implementation/platform/history-through-v70.md)

## 范围与含义

后端[能力定义](../../../back-end/laslog-server/laslog-core/src/main/java/org/las/log/authorization/CapabilityCatalog.java)拥有稳定键、来源与作用域、访客可授予性、委派、实现路径、依赖和剩余检查。权限矩阵及所属领域契约决定谁可操作。已有接线包括本人及平台、受管服务器、项目、作品路径，以及由各自资源所有者实现的访客键。可授予的访客键、已实现的定义、当前可用的所有者是不同概念。

`implemented: false` 表示定义尚不可用（如 `platform.content.read`），不是拒绝某用户。运行时 `ownerAvailable` 仍依赖所属资源和配置。比如 `server.session.end` 已定义并实现 `SERVER_ADMIN` 路径，但关闭后端开关时所有者不可用。只读来源调查有独立开关；任一启用都不证明提供者验收。目录元数据、令牌、页面控件和资源 ID 均不授权限。

公开解释用CANDIDATE/DENIED/UNAVAILABLE：CANDIDATE仅说明evaluatedPath当前候选权限存在，不是完整command准入或可复用ALLOW。remainingchecks保留owning operation validation/currentfacts/confirmation-version-audit/具体动作近期密码。不检查其他browser密码证据、不创建窗口。poll.vote需独立同poll poll.read；server.access.qualify仅资格非whitelist/game。

目录及解释均报告数值 `protocolVersion: 1` 和小写十六进制 SHA-256 `catalogRevision`。服务启动时按键排序定义，将 UTF-8 字段作长度前缀编码，并对依赖／检查集合排序；涵盖键、来源、作用域、访客可授予与委派、路径、实现标志及两个集合。运行时 `ownerAvailable`、使用者、时间及资源决策不参与摘要。摘要是关联标记，不是权限或对非可信响应的签名。

V94 的项目权限不接受能力配置或普通角色。`project.audit.read` 只表示负责人或平台有界审阅；项目管理员日常审计使用 `project.daily_audit.read`。`project.work.create` 绑定项目；编辑、发布、归档、署名管理、草稿删除绑定精确作品。`project.work.edit` 可匹配当前明确确认协作的合资格作者，其他操作不可复用此解释。见[固定项目策略](../collaboration/project-management.md#固定治理策略v94)。

## API与隐私

- GET `/api/v1/authorization/capabilities`：currenteligible已入站browser，`{protocolVersion,catalogRevision,capabilities:[{key,source,scopeType,visitorGrantable,delegable,path,implemented,ownerAvailable,requiredCapabilities,remainingChecks}]}`；固定定义无peruserALLOW。
- POST `/api/v1/me/authorization/explain`：精确`{capability,resourceType,resourceId:null|UUID}`，SELF null为本人profile，PLATFORM必须null；resource传实际ID/type，非client assertion scope。
- POST `/api/v1/admin/authorization/explain`：另known LASLOG principalId；currentordinaryadmin/platform.authorization.explain，无SSO adminsearch/冒用目标login。unknown/crossissuer/unentered404，targetaccount锁外query。成功90d固定audit，无body/resourcecontent/credential。

POST沿Origin/freshCSRF，无mutation/autoretry。结果`{protocolVersion,catalogRevision,capability,evaluatedPath,decision,reason,sources,scopeType,scopeId,dependencies:[{kind,revision}],recheckAt,remainingChecks}`。revision精确decimalstring，recheckAt不晚于锁定SSO/调用者login/supportdeadline，不延长grant。source仅类别，不给assignmentID/role-auditreason/SSOepoch-version/别人private text-session-password。

resource拒绝将missing/inaccessible/closed/unmatched统一RESOURCE_ACCESS_NOT_ESTABLISHED，不给私有scope/resourceversion。owner缺失UNAVAILABLE非假DENIED/CANDIDATE。candidate时actualowner导scope/lifecycle/admission并pinversion，broad由childstorage/direct精确resource。overlap是union、保indefinite/later support。解释仅时点display，执行须owningtx重授权。

依赖含 PLATFORM 和 PROFILE；候选结果由所属领域补充确切资源／作用域版本，包括 `poll.vote` 的独立 SUPPORT_RESOURCE 和 SUPPORT_SCOPE。拒绝时不披露私有作用域或资源版本。客户端不得捏造 `ALLOWED`、接受不受支持的来源／作用域、使用不安全数字版本，或在 `recheckAt` 之后复用候选。

## 事务与接入

锁外SSOquery→exactobservations→发起BFFmarker-sid-login-epoch→sharedplatformgate→有序caller/targetprofile SHARE→actualresource/assignment→可选最小解释audit。工作后重查identity/SSO/login/resource/support，无锁内remote/脱离cacheddecision。platform/profileversion来自实际PG；业务服务继续target-impact-lastusable-password-confirm-version-audit-outbox，并共享发布capability/sourcepolicy。访客执行与解释共用resource-admission-effectivesupport谓词。

访客分配与邀请校验共用不可变定义。各业务服务继续执行完整所属规则，不提供任意权限创建、恢复管理员继承、通用授权缓存、可复用决定回执或游戏 ACK。浏览器路由依赖显式 BFF／入站启用，不取决于应用打包。

## 页面与验收

解释只接受已核对目录的同一协议及摘要、选定定义与请求对象。客户端检查全部目录行结构，但不展示或查询不识别的新增能力；已支持的键不得改变来源／路径／作用域和所需检查。候选须匹配所有者可用性、请求范围以及各路径确切版本证据；拒绝不披露私有作用域。版本失配、已知行矛盾或解释不匹配时安全拒绝，用户可明确重新读目录；不会自动查询或执行。旧 `catalogVersion` 不是兼容契约。

验收需核对作用域与来源、不产生令牌／夹具／恢复权限、非所属者隐私、访客准入与投票依赖、期限／重叠／缩权及迟到响应、审计回滚、确切 Origin／CSRF 和默认拒绝、可用且安全拒绝的 UI。具体写操作及目标环境验收独立。

## 已执行证据——2026-10-14

已执行验证与局限见[阶段实现记录](../implementation/platform/history-through-v70.md)。此节保留标题供已引用的历史资料定位。

## 阶段一人员查询与就绪条件（ADR-0039）

- [ADR-0039](../adr/0039-laslog-people-directory-handles-and-local-profile-disclosure.md) 与[人员身份、目录与资料披露契约](people-directory-and-handle-contract.md)确立三类人员查询入口与人员初始化门禁时，沿用既有六类权限来源、精确能力键与轻量化判定架构，**不建设三套独立策略服务或复杂通用策略引擎**：
  - 社区人员查询（社区目录与单人详细资料）归属 `MEMBERSHIP`／`PLATFORM` 平台成员能力（不可授访客、不可委派），**不复用**对访客开放的 `BASELINE` 能力 `profile.self.read`，也**不以**社区查询冒充 `platform.content.read` 已全域实现。
  - 平台治理查询归属既有普通平台管理员 `SYSTEM_ROLE`／`PLATFORM` 路径，要求调用者已初始化且持有对应权限，目标包含正常、已暂停与待初始化主体，不向 `Recovery Administrator` 开放。
  - 业务候选人查询沿用所属业务既有能力和权威作用域；新增或扩大资格须查目标已初始化，并在提交时重查，不以候选命中代替 `Eligibility`。治理检索、撤权、历史引用及既有关系管理不加该目标前置条件。业务人员摘要只作内部共享投影，不新增通用能力键或独立摘要 API。
  - 阶段一集中按**操作**定义初始化前置条件及豁免，不按 HTTP 方法、`SYSTEM_ROLE` 或各模块 `handle` 非空判断分散放行；权限解释可报告判定事实，不能充当授权。本人基础自助、解除既有关系的操作和必要本人前置读取、主机恢复及 Minecraft 原有安全路径按[权限矩阵](permission-matrix.md)与所属契约保留原检查；不改变既有权限来源或最后可用管理员的 `usable` 判定。
