# LASLOG 技术栈选型调研与横向对比

- 日期：2026-10-08；官方资料、发布 POM/源码及本地工程核对。
- 状态：研究结论与工程建议，不是新的产品 ADR、依赖升级或框架迁移；本轮未运行候选框架、性能基准、真实浏览器/游戏或 SSO 构建。
- 英文：[Technology Stack Selection](../../research/technology-stack-selection-2026-10-08.md)
- 专项英文证据：[后端/持久层详细调研](../../research/backend-persistence-stack-comparison-2026-10-08.md)；[中文专项](backend-persistence-stack-comparison-2026-10-08.md)。
- 所属方案：[技术实现](../v1-technical-implementation.md)、[实施计划](../v1-final-implementation-plan.md)。
- 后续执行证据：[2026-10-09 OSS/MyBatis探针](persistence-candidate-validation-2026-10-09.md)，33项零跳过；只更新原“未执行候选”边界，不代表性能优胜或生产采用。OSS明确没有商业Policy/audit/高级列便利功能。
- 当前决策（2026-10-09）：[ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md)已接受普通MyBatis starter 4.1.0作为新领域默认。实际后端接线及6项PG测试在53项完整构建中通过，零失败/错误/跳过，隔离SDK探针也通过。下文建议与“候选未验”表述保留2026-10-08原始快照；当前实施遵循已接受决策和[持久化契约](../persistence-contract.md)。D1-A JdbcClient保留，生产领域工作与W03前端选择仍待完成。

## 1. 结论

**建议保留当前 Java21 + Spring Boot/MVC + PostgreSQL + Flyway + Gradle 基线。保留已实现的 JdbcClient 切片，但新领域的数据访问默认应现在按完整 V1 需求定案；普通 MyBatis 是动态谓词/结果映射的优先候选，若生成 schema 的 SQL 编译期检查是核心目标，则优先比较 jOOQ。精确候选验收仍待完成。Nuxt 是前端推荐而非已选定事实，Vue+Vite 是最接近的简化替代。** 这不是“所有当前技术都是最优”的结论。

保留理由是领域适配和新增成本，不是旧代码不可动：当前有跨域原子事务、唯一活动绑定、行锁、同事务 audit/outbox、立即权限收缩、会话级 Token 和固定 Spring Servlet SDK 等需求。没有受控 LASLOG 性能比较，不能说 JdbcClient 比 MyBatis 快、MVC 比 WebFlux 快或 Nuxt 比 React 快。[L1][L2][L3][B]

| 层 | 当前事实/建议 | 判断 | 推荐与改选条件 |
| --- | --- | --- | --- |
| 架构 | 初期单实例模块化单体 | 高确定性 | 保留；出现独立团队/发布/故障隔离或量化扩容需求再拆服务 |
| 后端语言/平台 | Java21、Boot4.1.1/Spring7.0.9 | 高确定性 | 保留固定 SDK 兼容与现有边界；JDK发行版/补丁更新独立于编译基线 |
| HTTP | Spring MVC + JDBC | 高确定性 | 保留Servlet SDK/显式事务；证明大量非阻塞流/并发I/O收益后再评WebFlux |
| SQL访问 | 已实现JdbcClient；新领域待定 | 可调整 | V1已有可见性谓词组合及多投影需求，扩展前现在比较MyBatis/jOOQ，不等需求出现 |
| DB | PostgreSQL18.4开发/测试 | 高确定性（引擎） | 保留约束/partialunique/恢复工具链；生产补丁另审，不因文档latest自动升级 |
| 迁移/构建 | Flyway12.4.0 / Gradle9.6.1 | 高确定性 | 保留已有迁移/锁/探针；多DB change类型/既有组织标准可能推动Liquibase/Maven |
| 身份接入 | 独立SSO + Spring机密BFF | 高确定性 | 保留已有身份职责；浏览器SPA public client不是无效方案，但改变已确认Token/session模型 |
| 前端 | 推荐Vue3/TS/Nuxt4静态SPA | 中等，未实现 | 保留Vue/TS方向；若只需简单SPA且无Nuxt约定价值，Vue+Vite更简洁 |
| 队列/缓存 | 推荐PG outbox/job + 版本受控本地cache | 中等，需负载测量 | 无独立broker先做持久任务；高积压/多独立消费者/多实例需要再选broker/sharedcache |
| 附件 | 推荐受控文件卷 | 中等，需容量/RPO验证 | 单实例有界文件可行；共享实例/托管备份/容量需求支持改S3类对象存储 |
| 插件 | Velocity4.1.0、Java/Kotlin25 | 保留已定入口，runtime未验 | 工具链和实际部署build区别；必须验early-outcome/Paper/Limbo/全部转服 |
| 验证/监控 | JUnit/MockMvc/PG Testcontainers；推荐Vitest/Playwright/Micrometer | 高领域适配，新增配置未定 | 按证明对象分层；监控工具不替代审计，容器测试不替代游戏实机 |

## 2. 评估方法与事实起点

按优先顺序：**业务正确性→固定SSO/工具链兼容→可审查SQL/事务和缓存语义→维护/运维成本→容量与扩展→团队熟悉度→版本与许可成本**。没有人数、熟悉度和生产并发数据，不做伪精确评分/成本/benchmark排名。[L1][L2]

本地来源：版本目录Boot4.1.1/Security7.1.1/Jackson3.1.7/Tomcat11.0.26；锁Framework7.0.9、PG JDBC42.7.13、Flyway12.4.0；Java21、Gradle9.6.1、PG18.4；SDK `.20261007.1` 只在compile-only probe。非探针deny-all，前端不存在；47后端/17插件为历史已执行证据，本轮未重跑。[L3][B]

官方Boot4.1.1要求Java17–26、Framework7.0.9+，支持Gradle8.14+的8.x及9.x、Maven3.6.3+，Tomcat11.0.x/Jetty12.1.x Servlet6.1。这表明现平台落在范围内，不证明每个第三方override都无故障。[S1]

## 3. 架构、语言与Web模型对比

| 选项 | 官方机制/可用能力 | LASLOG适配评价与代价 |
| --- | --- | --- |
| 模块化单体 | Spring Modulith提供module API/internal/dependency模型及验证/测试，说明Spring生态可组织逻辑模块；不要求安装该库。[S2] | 成员降级/role/link/权益/audit/outbox同DB事务可协调；发布/故障单元大，要控制后台预算及模块依赖 |
| 多服务 | 跨网络成为不同持久/执行边界；broker的投递语义不能自动给外部系统exactly-once。[Q2][Q3] | 独立扩容/团队ownership有价值，但现阶段要增加补偿、协议版本、失效传播、部署面；没有需求证明值得 |
| Java21 | 现SDK与后端baseline；Java21 virtualthread面向大量I/O等待而非更快单线程。[S3][L3] | 保留语言/bytecode基线，不因插件用25强行统一；高IO并发可量测opt-in，DBpool/SSObudget仍有界 |
| Java25/runtime升级 | JEP491在JDK24交付，消除多数synchronized导致的virtualthread pinning；Boot范围容纳25。[S1][S4] | 技术上可评更新runtime/JDK补丁，但需SDK/driver/部署回归；本轮没有证明升级收益或批准升级 |
| Kotlin JVM | 官方Java互操作、nullable/platform types；Boot有Kotlin支持。[S5][S1] | 可减少DTO/空值样板，适合熟悉团队；增加compiler/serialization/proxy约定，平台类型仍需核验。Java不是唯一能调用SDK的语言 |
| MVC+JDBC | Spring针对blocking JDBC/JPA常规架构推荐MVC；可混用非阻塞HTTP client。[B] | 贴合Servlet SDK/当前过滤器、命令与显式事务；bounded IO/async longpoll仍需容量规划 |
| WebFlux+JDBC | eventloop假设非阻塞；blocking调用移scheduler并未充分利用模型。[B] | 需要调度/事务context边界，driver仍blocking；不以“响应式”名义默认改选 |
| WebFlux+R2DBC | reactive连接/事务绑定subscriber context，有真实SQL事务能力。[B] | 大量stream/nonblocking全链路可评；SDK reactive支持、取消/重试/锁及driver行为需重新验 |
| Quarkus/Micronaut | 官方有REST/transaction/AOT或compile-time repositories。[B] | 可行Java替代；换框架还要适配SSO公开Spring API，不是仅换DB库，没有实测内存/冷启动优势 |

Spring choice也不意味着OIDC只能Spring实现；协议本身独立，但当前已交付SDK的HttpSecurity/Servlet hooks确实减少使用Spring的接入成本。[L1][B][S6]

## 4. 数据访问横向比较（重点）

### 4.1 候选都能用事务和精确SQL

JdbcClient、MyBatis、MP自定义mapper、JPA native/custom query、jOOQ都可实现数据库锁/条件写及事务；**显式SQL和FOR UPDATE不是排除MyBatis的理由**。库不自动提供owner唯一性、权限policy、signedcursor或outbox协议。[B][D1]

| 候选 | 优势 | 维护成本/风险 | 当前选择结论 |
| --- | --- | --- | --- |
| JdbcClient/Spring JDBC | 少依赖；namedparameters；固定SQL和映射贴近事务代码 | 大量dynamicquery和resultmapping要手工组织；SQL schema非编译期检查 | 保留已实现D1-A和短期安全作业；不是全V1不可替换标准 |
| MyBatis | Mapper/XML/ResultMap/TypeHandler、动态SQL；精确PG SQL及Spring事务 | 多配置/运行时SQL、nestedselect N+1、local/namespace cache需治理 | **新领域优先候选**；已有条件可见性与结果映射需求支持现在评估 |
| MyBatis-Plus | 常规CRUD、wrapper及可选插件，仍可写customSQL | generic mutation/countrewrite/逻辑删除/插件范围须审，不自动符合终态/保留 | 有大量重复CRUD及熟悉团队再选，不因采用MyBatis就必选MP |
| JPA/Hibernate | entity/relations/repositories/dirtychecking，减少aggregate常规持久代码 | persistencecontext/flush时序；复杂queue/claim仍需nativeSQL；也能N+1 | 可行但对当前state/lock/queue密集切片收益较弱，不称其不能事务 |
| jOOQ | schema codegen/typedSQL composition、keyset seek、PG locks | 需要DSL学习、迁移→codegen可复现流程；rawSQL仍runtime检查 | complex joins/projections且愿管codegen时强候选，不能声称收费才能用PG18 |

### 4.2 已核验MyBatis兼容性

官方starter表4.0支持Boot4.0+/Java17+，MyBatis-Spring4.x支持Spring7.0+/MyBatis3.5+；发布的 **starter4.1.0** parent POM列Boot4.1.0、MyBatis-Spring4.1.0、core3.5.19、Java17。LASLOG Boot4.1.1/Framework7.0.9/Java21位于支持线范围内。文档站仍显示4.0.0，因此具体制品以release/POM核验，不能拿starter3.x的Boot3要求判断4.x不兼容。[M1][M2][M3][B]

精确LASLOG依赖图/Bean扫描/UUID/nullable timestamptz/record mapping/同事务rollback尚未做candidate probe。这是**官方范围适配**，不是已在LASLOG完成验收。MyBatis-Plus也已有boot4-starter（从3.5.13），此轮核对3.5.17，但其具体组合亦未本地验。[B]

### 4.3 MyBatis的配置条件

- 与Spring事务管理器用同一DataSource；mapper不是多语句事务边界，领域service仍负责事务。
- `#{}`绑定value，`${}`文本替换不可接收任意用户SQL结构；ORDER BY字段用serverallowlist。
- local cache默认SESSION；权威/锁查询推荐STATEMENT/no secondlevel及明确cachebypass。`cacheEnabled=false`不关闭一级local cache。
- 二级cache需namespace显式启用；不是所有mapper默认已有cache。跨namespace/JdbcClient/maintenance写不自动提供DB-wide coherence，混用需清楚边界。
- PG `RETURNING`映射为select时核验`affectData=true`及cache/flush；UUID/time/typehandler真实往返验证。
- MyBatis和JdbcClient都不能自动解决权限收缩传播/网关物理ACK。[M3][M4][M5][B]

**为什么保留已有JdbcClient切片：**D1-A SQL固定、映射少、同事务和恢复已验，支持保留这部分实现；不能据此决定完整V1默认。项目发现、访客双门、自己与管理员的服务器记录、受限内容/选票视图已经要求条件谓词和多投影。具体用户筛选字段仍需合约冻结，实际映射重复尚未测量，但需求不必等重复代码写出来才承认；应现在据此评估新领域选型。[L1][L2][B]

### 4.4 设计中已经存在的需求

| 已有设计 | 数据访问需求 | 依据 |
| --- | --- | --- |
| 成员可见/项目私有列表 | 分页前组合平台成员、项目成员、平台管理员只读、访客grant/admission与生命周期条件 | [项目可见性](../project-visibility.md) |
| 自己与服务器/平台管理员记录 | 申请、权益、封禁、申诉的不同scope和字段投影；筛选字段另行冻结 | [白名单可见性](../whitelist-management.md) |
| 访客内容双门 | matching assignment、owner admission及精确过期条件 | [权限目录](../permission-matrix.md) |
| 作品/公告/投票视图 | current/history/withdrawn/自己的ballot/aggregate不同字段披露 | [作品](../work-management.md)、[公告](../announcement-management.md)、[投票](../poll-management.md) |
| 通用数据库类型 | UUID、可空timestamptz、revision、enum在各域一致转换 | [公共契约](../common-api-contract.md) |

条件授权即使使用有限固定SQL模板，也是当前设计需求，不等于允许用户提交任意SQL。可复用类型转换及投影映射可预见，但手写mapper重复量尚未实测。MyBatis提供Java Mapper签名/结果类型/转换，不会通过生成schema检查XML中的列与join；jOOQ codegen提供更强SQL/schema编译检查，两者都不代替业务授权。已有需求足以在全面实现前选型，既不证明性能优胜，也不要求重写D1-A。

**jOOQ事实修正：**3.21 OSS的官方矩阵列Java21与PostgreSQL18，runtime/meta/codegen为Apache2.0；PG18本身不强制商业许可。3.22 OSS矩阵列Java25，旧DB版本/长期支持有edition边界，应审exact版本。没有本地codegen/PG18.4专项验收。[M6][B]

## 5. 数据库与迁移

| 选项 | 已核验能力 | LASLOG评价 |
| --- | --- | --- |
| PostgreSQL | 行锁/事务、partial unique index、SKIP LOCKED；后者仅适合queue-like领取而非完整权威视图。[D1][D2][D3] | activeowner/pending申请唯一性、rootcleanup、现有PG SQL和真实测试直接契合；仍要备份/锁等待/索引/容量治理 |
| MySQL8.4/InnoDB | FOR UPDATE/FOR SHARE及NOWAIT/SKIP LOCKED，commit/rollback释放锁。[D4] | 有能力实现同业务；部分条件唯一性需不同schema策略、隔离/锁查询按其语义再验。改选理由应来自既有运维优势，非它无事务 |
| SQLite | 官方支持web/本地场景，但每DBfile同一时刻仅一个writer。[D5] | 嵌入/低写并发有优势；LASLOG worker/ballot/claim并发和现PG专用锁schema不匹配，不能替代PG持久测试 |
| MongoDB | 有跨documents/collections的ACID事务。[D6] | 不是“没有事务”；大量关系/权限joins与referential策略更需应用建模，现跨关系流程更自然落关系库 |

保留PG是当前领域/工具链总成本优势，无benchmark证据证明PG对所有负载比MySQL快。18.4是现开发/测试输入；官方18文档已展示其他patch，不以此自动变更数据库。[L3][D1]

| 迁移方案 | 机制 | 选择理由/改选条件 |
| --- | --- | --- |
| Flyway | versionedmigration顺序一次应用、history/checksum、已用迁移修改检测。[G1] | 已有V1–V3、PG-specificSQL可审、upgrade测试；推荐保留并forwardfix |
| Liquibase | changeset author/id/path、SQL/XML/YAML/JSON、precondition/context/label。[G2] | 多DB change类型/组织管理流程可有优势；现无此收益证明。rollback指令不能恢复已删业务数据 |
| ORM autoDDL | 属运行时schema生成/更新路线 | 现要求独立可追踪migration/恢复，不采用为schema权威；ORM可与Flyway并存 |

## 6. 前端、BFF与渲染

前端尚未实现，归档Nuxt只说明仓库有参考，不证明团队偏好或新栈已验。[L1][L3]

| 选项 | 官方事实 | 当前建议与代价 |
| --- | --- | --- |
| Nuxt4/Vue3/TS、CSR静态输出 | 默认universal，但`ssr:false`支持CSR；generate输出静态目录，无Nitroserverendpoints。[F1] | 页面多时路由/layout约定减少组织工作；Node只dev/build。额外Nuxt/module约定、版本兼容须评；不采用SSR只是因为页面主要protected、无anonymousSEO要求 |
| Vue3+Vite+Router/Pinia | Vue官方create-vue以Vite搭新工程，TypeScript/vue-tsc支持。[F2] | **最接近且更轻的替代**；单纯SPA且愿显式组织route/layout时可优先，和BFF一样可行 |
| React+Vite / Next | TS/React路线可构建同类UI；Next官方有staticexport但dynamicroutes/requestserver特性有限。[F3] | 团队React更熟/组件需求明确时合理；全新生态迁移无当前证明收益。不能说Next必须常驻Node |
| SvelteKit | 官方staticadapter/SPA fallback，SSR/CSR配置影响输出。[F4] | 可行，需团队/控件/工程验证；无LASLOGbundle/perf比较，不凭“更轻”默认改 |

推荐保留Vue/TypeScript方向，Nuxt与Vite选择的确定性低于后端/数据库。W03冻结前可用同一个列表+表单+protectedroute+deep-link回跳验证构建复杂度，不先写全前端再换。TS类型在emit时擦除，API类型/codegen不替代runtime校验/服务端授权。[F5]

身份路线保留Spring confidential BFF/session：SDK已有authorization-code/request-repository/customizer/refresh接点；浏览器不持可复用OAuthTokens。PublicSPA+PKCE在Spring官方也受支持，不是无效技术，只是让Token归属、刷新及十五分钟localgate变成另一套已确认模型外的成本。Cookie仍须CSRF、secure/header/pathproxy，不是天然免XSS/CSRF。[S6][L1]

## 7. 作业、缓存、存储和监控

| 候选 | 正确能力和边界 | 当前推荐/改选触发 |
| --- | --- | --- |
| PG outbox/job | 可在业务事务同写；SKIPLOCKED+lease领取；网络副作用仍至少一次/幂等。[D3][L1] | 初期少独立进程、降低双写边界；需pool预算/vacuum/index/清理，积压压垮DB时再拆worker/broker |
| RabbitMQ | publisherconfirm和consumerack独立；断线可redelivery，consumer仍幂等。[Q1] | 适合独立taskdelivery，多consumer/queue能力有实需时评；brokerconfirm不等于物理disconnect完成 |
| Kafka | partitionlog/replay/idempotent producer/transaction；外部destinationexactly-once仍需目标合作。[Q2] | 大事件流、多独立回放/消费者需求才值得；不自动原子PG+Kafka或nativegameexecution |
| Redis cache/PubSub/Streams | PubSub at-most-once，断线消息丢失；Streams提供持久与更强语义。[Q3] | 单实例先versioncontrolledlocalcache；multiinstance可评sharedcache/stream，不能PubSub-only当可靠撤销 |
| 文件卷 | 推荐privateblob abstraction；DB/files没有共同事务，需staging/reference/cleanup。[L1] | 有界附件/单实例较简单，但总量未量化；sharedinstance/托管storage或RPO需要时改对象存储 |
| S3类对象存储 | AWS S3 privateaccess、strongread-after-write，单keyatomic不提供跨key/PG事务。[O1] | 不是大文件专用，20MB也能用；IAM/network/cost及永久删除version/lifecycle须验，不泛化AWS保证到所有compatible产品 |
| Micrometer/Actuator | Micrometer多registry指标facade/Observation。[O2] | 贴合Boot；Prometheus/Grafana只是推荐collector/view，目标运维已有OTLP平台可替换输出，不重写业务metrics |

不引入broker/cache是**有条件的初期决策**。没有预计连接数/附件总量/outbox吞吐/运维投入，不能宣称当前DB队列或文件卷一定足够；以W06/W09/W17预算和故障演练决定。[L2]

## 8. 构建、插件与测试

Gradle9.6.1有resolveddependency locking，和现versioncatalog/toolchains/hashprobe一致；Maven同样有BOM/dependencyManagement/明确版本，不能说它不可复现。保留理由是三个活动工程已用Gradle、现锁/任务已验，无迁移收益；lock不固定同坐标SNAPSHOT字节，仍需固定delivery/hash。[G3][G4][L3]

Velocity的异步EventTask/Continuation能暂停处理、I/O后恢复；这支持非阻塞准入但不是最终target/race安全证明。保留已定单入口和Java/Kotlin25插件，必须实机验证officialauth/earlyfailure/bothwaiting/lateprofile-targetwrites。插件25不强制后端21一起升级。[V1][L1]

测试选择：JUnit/MockMvc针对policy/httpsecurity，真实PG Testcontainers针对锁/constraint/migration；H2/mock不具有相同PG语义。Vitest复用Viteconfiguration，Playwright独立BrowserContexts适合两个浏览器会话隔离；它们不是游戏协议测试替代。[T1][T2][T3][B]

## 9. 选择执行建议

1. 保留平台/DB/迁移/构建、已实现D1-A，不将研究变依赖升级；JDK/数据库patch按新版本回归计划更新。
2. 现在评估新领域默认：普通MyBatis4.1.0处理已有条件谓词/多投影；若生成schema的SQL检查优先则比较jOOQ3.21，不把五种库一起引入，也不等待重复代码出现。
3. 候选probe复用同schema/SQL/事务/缓存freshness：identityclaim race、audit+outbox rollback、lock query确实发DB、UUID/time、conditionalversion、authorizedkeyset/count和genericsecret不泄漏。
4. 比较真实维护成本：一次新增filter、一次列重命名、一次projection改变、重复映射/配置量；性能若测须同SQL/roundtrips/caches/workload，记录p95/p99/poolwait/lockwait，不把cache改变当库速度。
5. MyBatis与JDBC短期混用允许但保持同DataSource/transaction、避免同数据不协调cache；是否渐进迁移由利益决定，不为了类名统一重写安全仓库。
6. W03前冻结Nuxt vs Vue+Vite，W06/W09前定DB/SSOquery/broker预算，W17定storage/RPO；业务门槛和SDKgap仍保留原W/R编号。

## 10. 来源与限制

全部来源于2026-10-08访问，officiallatest页面随发布改变；exact release/POM/源码强于首页宣传。本报告选择理由标为工程判断，mechanism不推导benchmark/安全验收，未检查全部transitivelicense/生产镜像，也未claim正式生产支持。[B]

| 编号 | 官方/本地来源 |
| --- | --- |
| [L1] | [LASLOG技术方案](../v1-technical-implementation.md)、[权限矩阵](../permission-matrix.md) |
| [L2] | [最终实施计划](../v1-final-implementation-plan.md) |
| [L3] | [版本目录](../../../back-end/laslog-server/gradle/libs.versions.toml)、[build](../../../back-end/laslog-server/build.gradle.kts)、[lock](../../../back-end/laslog-server/gradle.lockfile) |
| [B] | [后端专项原始证据与45+引用](../../research/backend-persistence-stack-comparison-2026-10-08.md) |
| [S1] | [Boot4.1系统要求](https://docs.spring.io/spring-boot/4.1/system-requirements.html) |
| [S2] | [Spring Modulith fundamentals](https://docs.spring.io/spring-modulith/reference/fundamentals.html) |
| [S3] | [Java21 virtualthreads](https://docs.oracle.com/en/java/javase/21/core/virtual-threads.html) |
| [S4] | [JEP491，JDK24](https://openjdk.org/jeps/491) |
| [S5] | [Kotlin Java interop](https://kotlinlang.org/docs/java-interop.html) |
| [S6] | [SpringSecurity authorization grants](https://docs.spring.io/spring-security/reference/servlet/oauth2/client/authorization-grants.html) |
| [M1] | [MyBatis starter支持表](https://mybatis.org/spring-boot-starter/mybatis-spring-boot-autoconfigure/) |
| [M2] | [starter4.1.0 POM](https://repo.maven.apache.org/maven2/org/mybatis/spring/boot/mybatis-spring-boot/4.1.0/mybatis-spring-boot-4.1.0.pom) |
| [M3] | [MyBatis-Spring transaction](https://mybatis.org/spring/transactions.html) |
| [M4] | [MyBatis configuration](https://mybatis.org/mybatis-3/configuration.html) |
| [M5] | [MyBatis mapper XML](https://mybatis.org/mybatis-3/sqlmap-xml.html) |
| [M6] | [jOOQ DB matrix](https://www.jooq.org/download/support-matrix)、[JDKmatrix](https://www.jooq.org/download/support-matrix-jdk)、[license](https://www.jooq.org/legal/licensing) |
| [D1] | [PG18 rowlocks](https://www.postgresql.org/docs/18/explicit-locking.html) |
| [D2] | [PG18 partialindexes](https://www.postgresql.org/docs/18/indexes-partial.html) |
| [D3] | [PG18 SELECT](https://www.postgresql.org/docs/18/sql-select.html) |
| [D4] | [MySQL8.4 lockingreads](https://dev.mysql.com/doc/refman/8.4/en/innodb-locking-reads.html) |
| [D5] | [SQLite适用范围](https://sqlite.org/whentouse.html) |
| [D6] | [MongoDB transactions](https://www.mongodb.com/docs/manual/core/transactions/) |
| [G1] | [Flyway versionedmigrations](https://documentation.red-gate.com/flyway/flyway-concepts/migrations/versioned-migrations) |
| [G2] | [Liquibase Community5 changesets](https://docs.liquibase.com/community/user-guide-5-0/what-is-a-changeset) |
| [G3] | [Gradle9.6.1 locking](https://docs.gradle.org/9.6.1/userguide/dependency_locking.html) |
| [G4] | [Maven dependency/BOM](https://maven.apache.org/guides/introduction/introduction-to-dependency-mechanism.html) |
| [F1] | [Nuxt4 rendering](https://nuxt.com/docs/4.x/guide/concepts/rendering) |
| [F2] | [Vue tooling](https://vuejs.org/guide/scaling-up/tooling.html) |
| [F3] | [Next staticexport](https://nextjs.org/docs/app/guides/static-exports.md) |
| [F4] | [SvelteKit staticadapter](https://svelte.dev/docs/kit/adapter-static) |
| [F5] | [TypeScript类型擦除](https://www.typescriptlang.org/docs/handbook/2/basic-types.html) |
| [Q1] | [RabbitMQ confirms/ACK](https://www.rabbitmq.com/docs/confirms) |
| [Q2] | [Kafka4.1 deliverysemantics](https://kafka.apache.org/41/design/design/) |
| [Q3] | [Redis PubSub/Streams区别](https://redis.io/docs/latest/develop/pubsub/) |
| [O1] | [S3 consistency/privacy](https://docs.aws.amazon.com/AmazonS3/latest/userguide/Welcome.html) |
| [O2] | [Micrometer concepts](https://docs.micrometer.io/micrometer/reference/concepts.html) |
| [V1] | [Velocity EventTask](https://docs.papermc.io/velocity/dev/event-api/) |
| [T1] | [PG Testcontainers](https://java.testcontainers.org/modules/databases/postgres/) |
| [T2] | [Vitest](https://vitest.dev/guide/) |
| [T3] | [Playwright browsercontexts](https://playwright.dev/docs/browser-contexts) |

[L1]: ../v1-technical-implementation.md
[L2]: ../v1-final-implementation-plan.md
[L3]: ../../../back-end/laslog-server/gradle/libs.versions.toml
[B]: ../../research/backend-persistence-stack-comparison-2026-10-08.md
[S1]: https://docs.spring.io/spring-boot/4.1/system-requirements.html
[S2]: https://docs.spring.io/spring-modulith/reference/fundamentals.html
[S3]: https://docs.oracle.com/en/java/javase/21/core/virtual-threads.html
[S4]: https://openjdk.org/jeps/491
[S5]: https://kotlinlang.org/docs/java-interop.html
[S6]: https://docs.spring.io/spring-security/reference/servlet/oauth2/client/authorization-grants.html
[M1]: https://mybatis.org/spring-boot-starter/mybatis-spring-boot-autoconfigure/
[M2]: https://repo.maven.apache.org/maven2/org/mybatis/spring/boot/mybatis-spring-boot/4.1.0/mybatis-spring-boot-4.1.0.pom
[M3]: https://mybatis.org/spring/transactions.html
[M4]: https://mybatis.org/mybatis-3/configuration.html
[M5]: https://mybatis.org/mybatis-3/sqlmap-xml.html
[M6]: https://www.jooq.org/download/support-matrix
[D1]: https://www.postgresql.org/docs/18/explicit-locking.html
[D2]: https://www.postgresql.org/docs/18/indexes-partial.html
[D3]: https://www.postgresql.org/docs/18/sql-select.html
[D4]: https://dev.mysql.com/doc/refman/8.4/en/innodb-locking-reads.html
[D5]: https://sqlite.org/whentouse.html
[D6]: https://www.mongodb.com/docs/manual/core/transactions/
[G1]: https://documentation.red-gate.com/flyway/flyway-concepts/migrations/versioned-migrations
[G2]: https://docs.liquibase.com/community/user-guide-5-0/what-is-a-changeset
[G3]: https://docs.gradle.org/9.6.1/userguide/dependency_locking.html
[G4]: https://maven.apache.org/guides/introduction/introduction-to-dependency-mechanism.html
[F1]: https://nuxt.com/docs/4.x/guide/concepts/rendering
[F2]: https://vuejs.org/guide/scaling-up/tooling.html
[F3]: https://nextjs.org/docs/app/guides/static-exports.md
[F4]: https://svelte.dev/docs/kit/adapter-static
[F5]: https://www.typescriptlang.org/docs/handbook/2/basic-types.html
[Q1]: https://www.rabbitmq.com/docs/confirms
[Q2]: https://kafka.apache.org/41/design/design/
[Q3]: https://redis.io/docs/latest/develop/pubsub/
[O1]: https://docs.aws.amazon.com/AmazonS3/latest/userguide/Welcome.html
[O2]: https://docs.micrometer.io/micrometer/reference/concepts.html
[V1]: https://docs.papermc.io/velocity/dev/event-api/
[T1]: https://java.testcontainers.org/modules/databases/postgres/
[T2]: https://vitest.dev/guide/
[T3]: https://playwright.dev/docs/browser-contexts
