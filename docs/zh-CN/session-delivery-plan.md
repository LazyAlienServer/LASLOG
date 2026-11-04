# 并行 session 交付方案

- 整理日期：2026-11-04。[English](../session-delivery-plan.md)。
- 状态：分工与可复制任务说明；本文没有启动任何实现 session。
- 时间恢复方案讨论后扩充：[已完成／部分完成／缺失总表](project-status-and-backlog.md)。本版加入 E 和后续具体任务提示；第8节取代此前四角色启动建议。
- 依据：仓库当前 `AGENTS.md`、[交付计划](v1-design-delivery-plan.md)、[W01–W18 依赖](v1-final-implementation-plan.md)、[端点契约](gateway-endpoints-contract.md)、[真人管理验收指南](local-vc-management-test.md)。带日期的实现证据覆盖旧进度快照；需求文档不代表接口已实现。

## 1. 剩余工作

| 分工 | 当前缺口 | 安排 |
| --- | --- | --- |
| A：网关 UI | 登记／发现／绑定已有，凭据轮换／撤销表单未接 | 第一波，消费现有 API |
| B：Minecraft 连接 | 机器生命周期已有，人类本人／作用域查询、详情及明确断开未接 | 第一波，先冻结权限／API 小契约 |
| C：provider／兼容性 | 仅固定实验 native-P＋原始 LimboAPI＋protocol758 已验，冷 Paper／Via keepalive 失败未解决 | 第一波，独立插件工作 |
| D：应用分发 | 完整网站后端要选 BFF 构建开关／classifier，普通 JAR 是阶段性 foundation | 第一波，独占 LASLOG 构建文件 |
| E：时间可靠性 | 重启只恢复运行，统一故障／失效／受控恢复机制未实现 | 第一波E1契约／实现，E2自动政策另过门槛 |
| I：集成 | 真人确认、白名单、可用游戏到达及在线治理验收未完 | 协调者＋真人用户 |
| 发现／调查 | 已知主体选择、授权过滤分页、受限调查不完整 | 后续按真实消费者拆片 |
| W12–W16 | 项目治理／角色／可见性、文件、作品、公告、投票未实现 | 第二波，见第 6 节依赖 |
| W17–W18 | 全域生命周期／恢复／latestness、可观测性及发布验收未完 | 新域随交随接，最后全系统验收 |
| 登录时长 | 本地 idle30min／absolute8h 是配置，不等已定“记住我”政策 | 先由用户决策，再做持久化 |
| Q：离线重试窗口 | 有read／clear，native失败驱动开启／重触发契约与writer未齐 | Q1先决策，再Q2后端／插件接入 |

A–E 可在构建隔离、源码边界明确后并行。E1尽早冻结公共时间契约，B／新域消费它而非另加锁存；B的人类API另冻权限契约，C缺受支持接口就交可证明缺口，不伪称provider可用。两者不阻塞A。

当前基线为 V45／`w09-a1`／47 能力。既有 686 普通后端、107 选定 EntryBff、109 插件、166 前端单测／171 浏览器、7 个配置 native 场景／104 检查是历史证据，不是本次任务新跑结果。完整 V1 仍未完成。

## 2. 开 session 前的基线与执行规则

1. LASLOG与LASVCPlugin是独立仓库，用户于2026-11-04要求建立活动源码提交基线。分配前检查两仓库状态：预期源码已提交且工作树干净时，可从已审当前commit建独立branch／worktree，记录两hash；若仍有重要dirty／untracked工作，HEAD-only会漏代码，须提供包含预期删除、未跟踪源码／测试／文档、状态及路径／hash清单的完整快照。后续提交仍须用户授权。`backup/`是本机忽略的旧实现归档，原受跟踪实现保留于Git历史，不进入新任务基线。
2. 任务包排除秘密、私有运行配置、数据库／world 和生成输出。尤其原地保留受保护的 `back-end/laslog-server/build/local-sso/` 与 `LASVCPlugin/runs/management-test/`，不复制进任务包、不对它们执行 `clean`。评审过的 SDK、固定 native 制品等作为明确只读输入，不假定新 worktree 自带。
3. 优先每个 session 使用完整源码独立快照，隔离 `build/`、`.gradle`、`.nuxt`、`.output` 和测试输出。同工作树只分源码不够：编译／生成／测试须排队，共享 fixture 编辑须协调；别人正在测同一输出时不得强制重编译。
4. 协调者登记每 session 的源码根、基线清单、文件所有权、迁移预留和测试端口。现有前端 fixture 用13000／18090／18091，须串行或配置独立端口；native 套件也要登记其端口／进程。不能因为测试 HTTP 随机端口就认为全部子进程隔离。
5. 保留真人运行环境端口：SSO9000、LASLOG8090／HTTPS3443、PG54330、proxy／Paper25565–25567。LASLOG／网关运行由 I 协调，SSO 仍归独立 owner。其他 session 用 disposable fixture／独立 DB 或容器，不改运行库、不轮换凭据、不换 JAR、不重启。任何获准进程操作前重核身份。
6. LASSSO 继续由独立会话拥有：本次不编辑、构建、发布、迁移或启动。使用固定已评审 SDK；真实外部缺口写双语 SSO handoff，交用户审核。

### 共享文件与决策

| 共享区域 | 所有者／流程 |
| --- | --- |
| LASLOG `back-end/laslog-server/build.gradle.kts`、构建锁／settings | D 拥有分发整理；B 需要 source-set／task 时经 D 与 I 接入 |
| 插件 build／settings／locks／provider 打包 | C；跨仓库 runner 预期与 I／D 协调 |
| 公共时间机制与现有守卫 | E拥有获准的GatewayLoginClock／PasswordEvidenceCustody／SsoReconciliationService／SsoAccessObservationService纯时间改动及新公共包；I接安全链／运维接线，D管build task |
| `CapabilityCatalog`、evaluator、权限矩阵、visitor／responsibility registry | I 审 B／新域契约，再明确分配编辑；不能并行自增目录 |
| Flyway | I 按评审后的依赖分配全局连续编号；保留已用 V1–V45；不能各自占 V46 |
| `BffRuntimeConfiguration`、foundation／gateway security chain | I 集成精确路由／bean，不整体放行 API |
| `BrowserReturnPaths`、前端 `navigation.ts`、DB return-path CHECK | I 协调三处；建页面不等获准成为认证回跳 |
| `app.vue`、全局 CSS、workspace navigation、fixture `bff.mjs`、共享 execution 组件、文档索引／AGENTS | I 协调；业务 session 提小型接入请求，不抢改整文件 |

接入请求说明准确路径、所需契约、调用方、错误／隐私／版本语义、迁移依赖和测试。等待共享接入时继续自己边界内的独立工作。

## 3. 公共任务提示

把本段与第4或第7节的一个角色任务一起复制到新session。第2节完成后再替换源码根。分阶段角色必须选具体子任务，如C1／E1／L1／M1，不能顺带启动未决后继。

```text
在协调者指定的已审commit或完整dirty-source快照工作；仅HEAD的checkout只有在包含全部预期当前实现时才有效。
先读workspace／仓库AGENTS.md、docs/zh-CN/project-status-and-backlog.md和session-delivery-plan.md，再读归属契约／真实代码。按分配的角色／子任务在文件边界内完整实现。先报告基线、归属文件、外部输入、测试端口及契约门槛。未经明确授权不另起子agent。
保留现有脏工作；不 commit／push／生产部署。不修改／构建／启动 LASSSO，不拿真人持续环境当自动化 fixture。秘密不进输出或源码；用独立 PG fixture，检查跳过数。
身份、LASLOG 成员／角色、Minecraft 绑定、目标准入和 native 执行是独立事实。Token／导航／SSO 管理员不授权业务权限。保留精确 Origin／CSRF、发起 login 内15分钟近期密码证据、不自动重放 mutation；不加 MFA 发布门槛。
保留 ADR-0035 确认连接直接准入、ADR-0037 失联保已建立 gameplay、ADR-0038 gateway／精确名字发现＋明确绑定。pending／入队／HTTP ACK／业务 END 不等物理断开。不加 Join Pass、手填目标 UUID 映射或猜身份来源。
共享编辑和迁移编号先向 I 申请。归属契约 English／zh-CN 同步，受影响 ADR／权限变化交协调接入。先有意义的聚焦检查，再按影响做适当完整检查一次。报告准确命令、新跑与保留结果、failure／error／skip、文件、制品和缺口；fixture 不冒充真人／生产验收。
```

## 4. 第一波角色任务

### A：补齐网关管理 UI

```text
目标：基于已实现后端 API，为现有网站补齐凭据轮换和网关终态撤销。
拥有 LASLOG/front-end/app/utils/gateways.ts、app/pages/admin/gateways.vue、GatewayRegistrationPanel.vue、GatewayEndpointPanel.vue、新 GatewayCredentialPanel.vue，以及角色专属 unit／browser 测试。共享 fixture bff.mjs 经 I 接入。新建并拥有双语 docs/session-a-gateway-ui-contract.md，引用既有 gateway service／endpoint 契约。
读 GatewayManagementController／GatewayManagementService，不能猜响应结构。GET /api/v1/admin/gateways/{id} 取当前详情／版本；POST .../{id}/credentials/rotate 和 POST .../{id}/revoke 要 If-Match、Idempotency-Key、reason、confirmed。复用当前平台管理员／近期密码后端约束，本角色不改权限或表结构。
轮换立即替换唯一活动凭据，无并存窗口；新原文仅首次响应、只在内存、可明确清除。重放不能再读秘密；网络结果不确定不能静默签发另一把 key。完全相同提交的显式重试保原操作键，改输入／新操作需重查与重新确认。412、密码拒绝、会话结束均不自动重放命令。
说明轮换后需协调插件安装凭据，不实际操作 Main_LAS。撤销不可恢复，旧 key 仍拒绝，未完成物理执行可能继续 pending。保自动端点派生 scope 和既有 execution 查询，inventory 网关不提供手填 scope 表单。
测试严格响应解码、首次秘密清除／重放、旧版本、明确确认、无权／依赖不可用、移动／键盘及撤销 pending 展示；跑前端 lint／type／static 和相关浏览器检查。不借此宣称更多 provider 可用。
```

### B：人类 Minecraft 连接管理

```text
目标：为本人／服务器作用域实现有界 Minecraft 连接检查，并通过既有持久执行机制明确结束连接。
写代码前与 I 冻结：route／DTO、保留历史与 current／native unknown 的区分、本人／作用域权限、披露字段、版本／幂等、断开影响范围及密码政策。权限矩阵有 session.self.manage、server.session.read/end，但当前目录无这些项，需协调 catalog／evaluator 接入。若本 Minecraft 切片复用 session.self.manage，要明确已实现操作范围，不宣称独立的 LASLOG 浏览器会话管理也已齐备。广义平台调查 UI 和 SSO 会话管理另属工作。
拥有新增 gateway/management 应用类、mapper／XML、对应 ssoRuntime 人类 controller／配置、聚焦测试、前端 MinecraftConnectionPanel.vue／utils/minecraft-connections.ts，以及双语 docs/session-b-minecraft-connections-contract.md。契约评审后 I 精确分配既有 execution／login／authorization 接点。不重写机器注册／准入、PasswordEvidenceCustody、token custody、网关 UI 或全局导航。
只返回当前调用者有权的本人／scope 行和白名单字段，不泄漏原始 IP、native handle、凭据、challenge 或他人的私有等待连接。绑定关系不让服管获得全局列表。保留记录不等真实在线，无物理证据时 UNKNOWN，不能标 OFFLINE。多目标归因及 scoped termination 语义必须先冻结。
明确断开在归属事务内重核 actor／owner／scope，绑定已检查状态／版本，按契约记理由／确认／审计，原子排现有精确 owner 持久执行。DB END 或新建 command 不能算断开成功；提供真实 pending／status，丢回复／重放／owner 失联不能造 ACK 或复活准入。不以解绑身份、legacy route 改写、白名单修改或 SSO 全局退出替代。
若需分页，为本消费者完成真实签名有界 cursor／授权语义并申请共享 API 变化；最近100条列表不能标成完整分页。
真实 PG 验跨主体／跨服拒绝、旧版本／并发断开、必需写失败回滚、权限失效、重放、pending／status 隐私。浏览器验重新认证后明确操作、不自动重试、移动／键盘。与 I 协调 disposable native 测试证明精确物理效果和不伤无关健康目标；与真人验收分开报告。
```

### C：provider 支持与客户端兼容

```text
目标：C1解决冷Paper／Via unmatched keepalive；C2建立有证据的受支持provider／client路径。明确分配C1或C2，两项分别报告；共享文件只有一个provider owner，可并行只读调查，不并行抢改provider。
拥有 LASVCPlugin native provider 源码／打包、provider 专属测试、必要 tools/w08-probe 或 tools/w09-login 兼容 runner。Main gateway runtime／coordinator 改动先向 I 提精确申请，B 可能需要同处 execution 接点。拥有新增双语 LASLOG/docs/session-c-provider-compatibility-contract.md，不抢改共享文档索引。LASLOG runner source-set 修改经 I／D。
固定实验 P、原始 LimboAPI 和现有758基线保作控制。保留 paper-transfer-ad40e20b...（真实 unmatched keepalive）和 paper-transfer-6d056cc4...（外网 PaperVersionFetcher 超时）失败捕获，重跑绿不等修好。
先建立能红的 cold／handoff 复现，区分自然失败与延迟注入控制。每个控制仅改一变量；证明真实客户端可用 Paper 到达／teleport 及后续转服，不能只凭 HTTP ALLOW 或服务器 join 日志。不隐藏错误、丢 unmatched 包、加产品超时或静默换制品宣称兼容。
标准／上游 provider 或现代协议先确认受支持的 immutable original UUID／native attempt 证据及生命周期／owner 执行接口。不能从可变 GameProfile／名字／UUID 猜来源、反射绕边界或启未知版本。缺接口就交可证明缺口和外部契约建议，不伪造已实现 provider。
保 HTTP 非阻塞和精确 owner／sequence／floor／closure。拒 B 保既有 A，迟到／被替代 ALLOW 不得生效。插件不加直连 DB／checkpoint 服务依赖。Paper waiting／AUTO 是另过门槛的适配器，Paper 作为 gameplay target 不证明 waiting。
跑聚焦插件回归和相关隔离真实 native／Limbo／Paper 矩阵，给制品 hash、版本、cold／warm 控制和限制。本任务不替换真人环境 proxy／JAR，不轮换其凭据。
```

### D：完整应用成为默认后端分发

```text
目标：完整且正确配置的 LASLOG 网站后端成为常规制品／运行入口，操作员无需选择特殊 BFF classifier。BFF 仍是同进程架构，不是第二后端服务。
拥有 LASLOG/back-end/laslog-server/build.gradle.kts 和获准 locks／settings、构建隔离测试、backend README、双语 docs/session-d-application-distribution-contract.md。经 I 协调 B source-set 请求和 C runner 预期。构建整理不顺带改安全链／业务；不可避免 bootstrap 改动先精确申请。
完整应用用固定已评审外部 SSO SDK，不用 sibling source build／移动 HEAD。保交付 hash、依赖对齐和有用 SDK adapter／probe 验证。host-tool.jar 仍独立 non-Web，不启动 custody／Flyway。所有运行制品均不带 test-only probe／fixture。若保留 foundation-only，明确命名而不冒充完整网站后端。
正常打包包含预期完整应用，但运行功能仍要求显式有效配置；缺秘密／配置 fail closed，不 seed user／key／admin、不放行路由。不硬编码工作站路径／代理／私有配置。不改 remember-me／持久 Cookie／会话时长；保 ADR-0024 重启结束旧登录及15分钟密码证据。
验证默认／显式 task 和启动说明、制品内容／manifest、固定依赖解析、disposable fixture 下完整配置启动、运行包无禁止的测试类、host-tool 分离、缺配置拒绝。制品名冻结后 local launch script 引用经 I 更新。不 clean、不重启真人 BFF；独立输出并给 I 旧命令迁移步骤。
```

### E：时间故障状态与受控恢复

```text
E1目标：实现用户确认的首阶段——统一故障／恢复状态、安全就绪、精确失效和受控人工恢复，暂保现有检测阈值。E2有界自动恢复另过门槛，不因E1完成而默认包含。
读双语本地时钟事件／恢复指南和当前GatewayLoginClock、PasswordEvidenceCustody、SsoReconciliationService、SsoAccessObservationService，以及custody／deadline／high-watermark消费者。拥有新org/las/log/security/time类、对应测试及双语docs/session-e-time-recovery-contract.md。向I取得上述四类纯时间改动精确租约；共享BFF／config／security接线协调完成。M／B／新域消费已冻时间接口，不另造独立锁存。
实现前冻结状态转换、UTC与单调时钟职责、受影响证明、本地时间代次与SSOepoch／进程代次区分、事务最终检查、人工恢复权限。评估相邻增量检测跳变＋累计漂移监控；不能盲目重建启动基准给旧证明续期。保留持久version／deletion／gateway时间高水位。改持久结构需I分迁移并真实升级测试。
事件可使不确定SSO缓存、密码slot、pending challenge／callback及在途旧代证明失效，不擦成员／角色／白名单或已接受撤权工作。终态／过期不复活，恢复不重启15分钟、旧ALLOW不变新准入。最终提交核时间代次，不锁内远程IO。不开放未鉴权／reset-all HTTP入口，不猜恢复权限；若首阶段人工恢复仍为有序重启，明确限制，不冒充热恢复。
liveness与受影响安全readiness分开；安全错误原因／事件指标／限频日志标明时钟故障和恢复，不带token／session秘密。已有gameplay遵守ADR0037，不因失联mass kick、不造物理ACK。不改SSO或OS时间服务政策。
用确定性clock和真实PG／BFF接点证明+1.003秒复现、倒退／大幅／反复跳时、漂移／采样／挂起行为、并发旧请求提交、密码／challenge／准入不延长不复活、撤权工作保留、readiness和受控恢复。测试不重启真人runtime、不改主机时钟。
E1证据完成后才设计E2：冻结可信向前范围、可信信号、稳定要求与人工场景；短采样稳定不证明UTC正确。不得静默启自动恢复或以扩大skew／容差代替。
```

## 5. 协调者 I 与集成顺序

I 拥有基线／共享文件登记、运行环境、跨仓库 API 决策、最终索引／文档更新和真人验收。不因此获得创建业务授权或操作用户 SSO 账号的许可。

1. 准备完整源码快照与文件／端口登记。A、C1可先开；E1公共时间契约与D制品／task接口尽早冻，B中央改动前冻权限／API。
2. 仅在表结构评审后按依赖分配迁移编号，各片提供真实前序 schema 升级测试；不改 V1–V45、不撞号。
3. A独立对现有API验收；先接E1已审公共时间接口和D分发接口，再接B受影响公共接线及C已验证runtime变化。其间无关源码／测试可继续，不要求B／C全部工作等E／D所有任务做完。
4. 隔离或串行跑受影响 PG／BFF／前端，再做一次适当完整回归。Docker 关闭而跳过 DB 测试不验持久化。记录实际制品 hash、新跑与保留证据。
5. 协调替换窗口前保真人环境。[时钟事件及有序运行恢复](local-vc-management-test.md#安全时钟事件2026-11-04)恢复了已观察故障，不等机制改造；用户须新登录。E用fixture测试，任务不委托自动重启真人runtime或放宽保护。
6. 与真人执行管理指南：登录／近期密码、建业务服、绑端点、游戏确认、规则／申请／审核、可用 A 入服、拒 B 保 A、允许 B、多来源／最后来源结束、ban／archive／unbind 及真实物理回执。真人 SSO 生命周期测试与其 owner 协调，独立记录真人与 fixture 证据。
7. 最终分别报告已实现、自动化已验、真人已验、未解决和生产门槛，不能把 pending 或未支持 provider 标为完成。

### Session 完成报告

```text
角色／基线 manifest／源码根：
实现及归属契约：
修改路径；向 I 申请或由 I 接入的共享改动：
API／schema／catalog／制品变化及已分配迁移号：
命令、环境、新跑测试数（failure／error／skip）：
真实 native／browser 制品及非秘密证据路径：
遇到的失败与保留历史证据：
真人验收已做／待做：
未决政策、支持限制及下一依赖：
```

## 6. 第二波与保留明确决策

- **W12 项目基础：** 当前成员、负责人／角色／委派、可见性与生命周期一起交付，读 project-management／project-visibility 双语设计。注册真实 responsibility／visitor／resource owner，证明降级／删除影响；项目 CRUD 表不够。
- **W13＋首个内容消费者：** 与具体作品或公告切片共同冻结受限 Markdown、附件存储／下载鉴权、限制和修订／生命周期归属。不先造闲置通用存储框架。沿用作品／公告／投票已定 V1 类型／数量／大小，不开放可执行上传、公开附件 token 或服务端外链抓取预览。
- **W14 作品／W15 公告／W16 投票：** W12／W13 接口稳定后可按域并行。每域拥有 package、页面／测试、不可变修订、当前授权、通知／审计、保留及删除根 hook。共享 registry／能力 release／迁移顺序归 I。可读不等可投，管理者不自动能看受保护选票。
- **W17／W18：** 集成独立抑制、到期／保留证据、独立核验 latestness 的隔离恢复、活跃游戏 SSO freshness／调度、受支持分发、监控和真实发布验收。进程 crash 测试不证明断电／全实例恢复／生产 SLA。
- **先决策再实现：** “记住我”时长／关浏览器行为、可选跨重启登录保留、身份unlink、legacy route reset／改模式／冲突、R02／R03早期失败／重触发、未支持provider接口、未选restore checkpoint提案。实现session不自行猜，普通登录时长／15分钟近期密码／游戏lifetime独立。

当前推荐 **A／B／C／D／E五个实现角色＋I协调**，受第8节资源／门槛约束。下方为后续可分配任务，不表示依赖已存在。

## 7. 后续波次任务提示

公共提示＋一个角色块即可交接。下列拟新增路径先由I预留，归属双语契约在共享接入前记录准确route／DTO／锁／保留。

### F：项目治理与可见性（W12）

```text
目标：完整真实项目，不交CRUD空壳。读project-management／project-visibility、权限矩阵及生命周期双语契约。拥有新增backend project包／mapper／XML／测试、ssoRuntime project controller、前端项目专属page／component／utils／测试及双语docs/session-f-project-contract.md。共享catalog／registry／route／迁移号归I。
先冻资料字段／搜索／API／锁／版本／幂等。实现成员专属创建、已知主体7天邀请／当前接受、退出／移除、负责人一致同意新增／最后负责人保护、分类角色／管理员委派及无自提权。交付操作须伴随可见性、visitor双门槛、平台干预、归档／暂停、30天删除／root抑制、SSO／平台成员生命周期。未来后代用明确扩展hook，不对缺失内容伪报清理成功。
验负责人集合竞态、当前失权、访客／成员读取负例、必需audit／notification intent失败回滚、降级／删除participant完整、真实升级／root replay及页面。给H／J／K冻scope／authority／lifecycle接口；不加项目游戏服整合，不把未实现内容能力标available。
```

### G：受限 Markdown 与私有附件（W13，与首消费者H协作）

```text
目标：围绕H真实作品修订消费者交付受限正文和有界私有附件。拥有新增content／attachment包／mapper、受保护storage adapter、共享编辑／上传／下载组件及聚焦测试、双语docs/session-g-content-files-contract.md。H拥有作品生命周期和引用，写代码前共同冻接口。存储／provisioning方案、key／quota／孤儿政策先评审，不用工作站路径默认。
保已定类型／数量／大小：作品每修订含cover最多10文件，单个20MB／总50MB，仅JPEG／PNG／WebP／GIF／PDF／纯文本／Markdown，cover限允许图片。验证实际signature／type／extension、opaque存储名、完整大小和中断上传。不支持HTML／SVG／压缩包／可执行／embed／服务端抓预览／公开bearer附件URL。前后端Markdown验证／渲染一致。
每次下载经owner重核当前受众／revision／lifecycle，附件ID不授权。与H／N冻staging归属／expiry、DB引用原子接受、crash文件一致性、有界孤儿／retention／root清理。验无权／旧下载、恶意内容、限制竞态、中断／提交不确定、DB-file恢复一致。不能脱离真实消费者造闲置通用文件服务。
```

### H：作品与署名（W14）

```text
目标：个人／项目作品的真实发布／修订／文件／页面。读work-management双语政策。拥有新增work包／mapper／XML／controller／测试、作品前端及双语docs/session-h-works-contract.md。消费F项目scope／authority、G附件／reference契约，不复制另一套policy。
实现精确PERSONAL或PROJECT所有权、owner与署名分离、draft／publish／unpublish／archive／restore、当前member／private／visitor受众、不可变revision和当前manager鉴权。署名要recipient同意／30天到期，不默认给read／manage。共享作品主体删除后保最小化已删除用户署名。
与N／G接已发布作品7天删除／cancel／hold及外部subject／project root purge、visitor分配清理、revision／file retention、notification／audit。验跨owner／project拒绝、失权、当前／受限历史读取、revision／consent／delete竞态及附件原子性。临时无保护文件URL不能算发布完成。
```

### J：公告（W15）

```text
目标：平台／服务器／项目公告。拥有announcement包／controller／mapper／测试、公告前端及双语docs/session-j-announcements-contract.md。依F稳定scope、G正文／附件，复用现有server／platform权限、notification／audit的已审接口。
实现独立于游戏白名单的受众、visitor双门槛、当前scoped管理／平台干预、不可变发布纠正、priority／pin并发、expiry／archive、明确当前revision ack、不可逆withdraw。日常manager不能仅因管理当前内容浏览受限旧／撤回正文。接父root删除及两年历史／正文／附件保留。
验第四pin竞态、旧revision ack、撤回披露／当前受众、不依赖scheduler时机的expiry、当前失权、DB-file清理和页面pending／conflict／error。与N冻event／retention hook，不拿独立mock公告当验收。
```

### K：投票与选票隐私（W16）

```text
目标：平台／服／项目投票。拥有poll包／controller／mapper／测试、投票前端和双语docs/session-k-polls-contract.md。依F／G与真实server／platform资格，实现前冻read／vote／manage／investigation权限区分。
实现OPEN冻结契约、每次提交当前资格、唯一当前选票原子replace／withdraw、选择／弃权、NAMED／PROTECTED披露、结果时机、quorum／decision计算、截止即授权边界、close／cancel／archive及历史。已接受选票不因后来失资格改写历史；manager／creator不能预览隐藏结果、读他人protected选项或代投。决议通过不执行其他业务命令。
按owner政策接通知、root删除、deleted-user展示、90天替换／撤回和两年protected／cancel关联保留。验vote-close／replace竞态、晚获资格、精确结果／隐私／保留／restore和真实页面。L2调查是另受保护消费者，不是manager暗门。
```

### L1／L2：授权发现、分页与受限调查

```text
先分L1：已知LASLOG主体选择及明确选中的一个现有有界列表消费者。拥有新增directory／discovery query／mapper／controller和前端picker／paging模块／测试，双语docs/session-l-discovery-investigation-contract.md。读common-api／权限／隐私；I选首消费者并分精确现有文件租约。B和L1共用一个cursor契约，不造两套框架。
L1只给当前有权的本地LASLOG字段／行，稳定有界签名cursor／filter绑定、expiry／tamper处理、每页当前鉴权。计数／错误／存在信号不能泄不可读主体／资源。不虚构跨SSO搜索，不枚举凭据，不用用户名／MC UUID替换不可变人类UUID。
L2只有在当前权限／近期密码／具体理由／不可变访问审计／字段／保留契约及真实evidence owner齐备后开。普通metadata CSV不等通用audit read或无限调查。每次例外披露有界，证明拒绝／过期／audit写失败回滚／不重放；未来选票／内容owner未交付就不算available。不交fetch-everything管理接口或空实现冒充完整调查。
```

### M1／M2：本人浏览器会话与 Minecraft 身份界面

```text
M1交本人LASLOG浏览器session列表／结束及自有MC绑定／账号状态展示。拥有新增identity/management包／controller／mapper／测试、专属SessionManagementPanel／MinecraftIdentityPanel及utility／测试、双语docs/session-m-own-security-contract.md。E管时间证据类，I分配custody终止hook、现有/me/security接入、capability／route。B管MC连接列表／断开，不重复实现。
先冻当前／其他本地session结束、actor／owner、version／idempotency／CSRF、token工作／container效果、隐私和结束当前会话的响应。复用durable custody／index／revocation，不暴露原始token／Cookie／sid／secret。LASLOG与SSO会话分开，身份绑定与游戏资格分开。不改remember-me或重启保登录。
M2 unlink与legacy-route管理需明确风险／密码／当前连接影响、owner冲突／reset或mode／申请流程产品决策。只交已决定子任务，不从拟定权限键推政策。身份释放不能转移owner／save，DB END不冒充物理关闭。验跨主体拒绝、竞态、当前／其他session失效、安全工作保留和页面行为。
```

### N：恢复、可观测性与发布运维（W17／W18）

```text
目标：完整纳入域运维证据／runbook，再做release验收。拥有隔离recovery／backup／verification工具、operations专属health／metrics／runbook／测试及双语docs/session-n-operations-contract.md。E管时间readiness，各域拥有自己的purge／retention participant，共享registry／worker接线归I。可先规划，完整restore须等纳入域齐。
冻结真实拓扑／TLS／key保管、DB-blob一致性、独立备份suppression／latestness核验、RPO-RTO、query／capacity、告警／on-call输入。独立fixture恢复真实旧DB＋files并用独立最新抑制证据，验retention／去标识／当前SSO-epoch-key及重复replay。同PG独立ledger不证明共同回滚后仍最新，不静默引入未选online checkpoint服务或插件DB依赖。
观测安全readiness、worker／backlog／pending执行／time fault及retention／recovery阻塞，不把secret／subject作metrics标签。cleanup进度不等game ACK。给评审过的制品／配置／迁移／rollback或前向修复说明和缺输入拒绝。不restore覆盖真人DB／world，不生产部署，不自动改SSO／OS。最终release要I完整需求证据矩阵和用户决定。
```

### P：Paper waiting／AUTO 适配器

```text
目标：交付规定的受限Paper等待adapter／AUTO选择，与Paper游戏目标测试分开。拥有新增插件waiting adapter／配置／测试及双语docs/session-p-waiting-contract.md；C管native provider／core，经I给精确接点租约。所需provider生命周期接口受支持且waiting契约冻结后开。
保正版native认证先于waiting、连接绑定浏览器challenge、全目标coordinator／当前准入、移动／command／portal／plugin／fallback限制。区分未配置Paper与配置了但无效／不可用，不静默放进gameplay。AUTO不等选任意能连的后端。保已验Limbo对照、拒B保已建立A。
真实证明waiting进入／退出／timeout／challenge／reconnect、所有target rewrite／fallback及client／proxy／Paper兼容和native归属。不反射／猜UUID，不接管legacy密码库，不部署到真人持续proxy。
```

### Q1／Q2：首次失败离线重试窗口补齐

```text
Q1冻结缺失R02／R03 failure-to-window／重触发契约，决定后Q2才实现。当前login读已有window，浏览器绑定建确认route／清window，不等符合条件的正版失败后自动开窗口。读ADR0020／0021、当前gateway／takeover及W09 login，区分native明确失败、profile查询不可用、未完成／unknown close。
拥有双语docs/session-q-retry-window-contract.md、专属测试／新增retry-window owner类。现有GatewayLoginService／Mapper／schema、插件native-failure hook经I／C／E精确租约，不抢C provider或M2 legacy管理。后端拥有当前machine／attempt／native证据和大小写不敏感5分钟权威窗口，不用client／IP／name猜归属或插件本地timer。
保UUID_HINT分支独立、既有premium route不自动降级、成功确认绑定结束临时窗口，精确重放／重复不延长原期限。实现前冻哪些failure／unknown符合、迟到fact、到期后重开。验跨gateway竞态、大小写、route-binding竞争、旧fact、expiry／replay／不延长、物理与身份分离。fixture seed窗口不算production writer验收，不静默转移账号／link／save。
```

### R：活跃游戏 SSO 时效与端到端证据

```text
目标：补真实登记活跃连接从query到native效果／容量／失联／恢复证据。复用W06对账和W09command，不另写身份／权限系统。拥有专用integration／load／acceptance fixture／report及双语docs/session-r-active-game-contract.md。C管native runner／core，经I／D申请测试扩展租约。E定时间语义，N管生产capacity／alert。
验active source、query budget／调度／429／网络延迟、当前denial／epoch效果、事务排队、迟到ALLOW fence和受支持负载下精确owner物理回执。健康连通在明确支持输入下满足已定界限；ADR0037失联保已建立gameplay、未决撤权pending，不编造失联有限物理时限。
合成身份仅明确test source，保真实PG／browser／native／Paper归属。fixture与真实SSO／正版账号验收分别报告；真实SSO账号变更／登记用户与owner／用户协调。验idle-active、backlog、来源重叠、自然到期、失联恢复、安全工作保留；HTTP成功／入队不等执行。给I准确真人待验矩阵，不seed真人库业务授权。
```

## 8. 启动波次与执行登记

| 波次 | 角色 | 入口门槛／可用并行度 |
| --- | --- | --- |
| 0 | I | 完整脏源码快照、外部SDK／native输入、文件／端口租约、拟定契约；本次未启动实现 |
| 1 | E1／A／D／C1／B | 隔离后五源码流；E1／B共享契约先冻再接。四实现名额则E1／A／D／C1，随后B；A不用等provider完成 |
| 2 | F／L1／M1／N准备，C2跟进 | 消费稳定platform／time／build；L1／B统一cursor／selection，M1／B分浏览器与游戏会话 |
| 3 | G配合H，再J／K | Fscope／authority和G消费者契约稳定；G／H为协作对，不造不兼容存储；J／K接口冻后可开，不必等所有无关页面精修 |
| 4 | P／Q2／R／L2／N全恢复／I真人发布 | 相关provider／evidence owner／域输入存在；Q1决策可更早做；R可更早做当前支持fixture切片；最终V1验收等全部纳入域 |

C1／C2共享native所有权，不是两个无边界provider编辑者。E2／M2保持决策门槛，不因E1／M1完成自动开。独立源码快照的full／native套件也受资源排程。

写代码前给每session一条非秘密登记：

```text
任务／子任务／状态：NOT_STARTED／CONTRACT_FIRST／IN_PROGRESS／REVIEW_READY／VERIFIED／BLOCKED
源码根＋原HEAD＋完整dirty-source manifest ID：
独占路径（含新路径）＋临时精确共享文件租约：
只读SDK／native／component输入及hash：
批准接口／决策版本＋依赖＋迁移编号：
测试DB／container／port／输出根＋构建执行时段：
归属双语契约＋验收命令＋交接去向：
阻塞问题（不猜默认）＋下一评审门槛：
```

## 9. 集成与验收规则

### 大角色内可审阅切片

这是同一角色的顺序集成检查点，不授权多个agent同时改其共享文件。新agent可从更新后的完整源码基线和上一片报告续接；每个开放操作须有完整授权／审计／生命周期契约，未就绪capability／route保持不可用。

| 角色 | 建议切片顺序 |
| --- | --- |
| B | B1权限／query／status契约及真实过滤读取 → B2持久终止／status／native效果及UI |
| E | E1a契约／统一状态／readiness → E1b证明失效／最终写屏障／受控恢复 → E2另评自动政策 |
| F | F1创建／成员邀请 → F2负责人共识／角色／委派 → F3可见性／干预／生命周期／root效果及完整UI |
| G／H | 共同scope／file／revision契约 → G1 staging／校验配H1草稿／发布 → G2授权下载／repair配H2修订／署名 → H3删除／retention／root／file验收 |
| J | J1受众／发布／修订 → J2 pin／priority／ack → J3撤回／lifecycle／retention／页面 |
| K | K1冻结发布／当前选票 → K2隐私／结果／quorum → K3关闭／取消／保留／restore／页面 |
| L／M／Q | L1先于L2；M1后才决策门槛M2；Q1决策后Q2 writer；不自动批准政策 |
| N | N1拓扑／runbook／可观测 → N2完整域隔离restore／latestness → N3明确release证据 |

以下规则适用于每个检查点：

- 按已审接口／依赖合入，不按哪个AI先做完。I据snapshot manifest只导入预期新增／修改／删除源码，不拿.git／私有输入／生成树覆盖另一个workspace。
- 契约稳定可先接无关已完工作；保失败证据，wire／schema／catalog一起审，先跑受影响检查再排全矩阵。
- 任务标VERIFIED须声明切片的真实API／持久化／当前授权／UI／错误／重放／audit／notification／retention／lifecycle义务通过，报告新跑与skip；真人／生产另字段。
- 每个新resource owner随域交降级／删除／visitor／retention效果，N不事后替缺失hook兜底；共享missing-owner仍fail closed。
- A–E完成是可用基础里程碑，不等完整V1。F／G／H／J／K及适用M／P／R／N／I仍需交付。总表中排除／未决项不能成为隐藏默认。
