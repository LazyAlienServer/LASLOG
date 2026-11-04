# LASLOG 需求优先技术栈选型

- 日期：2026-10-08
- 立场：本报告**不考虑当前已经写了什么代码、已经引入了什么依赖或已有团队习惯**，只根据 LASLOG V1 已确认的业务需求选择技术。
- 现有实现状态、SDK、当前依赖和迁移成本不参与第一轮推荐；它们只在最后作为迁移风险单独说明。
- 参考：[V1范围](../v1-scope.md)、[权限矩阵](../permission-matrix.md)、[生命周期](../operations-and-data-lifecycle.md)、[身份/Minecraft](../identity-and-minecraft-access.md)、[公共API](../common-api-contract.md)。
- 验证更新（2026-10-09）：[OSS/MyBatis候选结果](persistence-candidate-validation-2026-10-09.md)，隔离构建33项通过、零跳过。两候选均通过代表性PG正确性，jOOQ生成类型编译检查也通过。商业Policy/audit/hidden/redacted/readonly/computed等明确排除，不算OSS便利收益。
- 最终决策（2026-10-09）：用户按[ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md)选择**普通 MyBatis**。实际后端已接入starter 4.1.0及UUID/UTC Instant处理器，6项真实PG接入测试使完整构建达到53项、零失败/错误/跳过，并通过隔离SDK探针。新领域遵循[持久化契约](../persistence-contract.md)，D1-A JdbcClient保留。下文初轮排序为历史研究，数据访问已由该决策取代；生产领域schema/mapper及完整领域验收仍待完成，前端仍属独立W03门槛。

## 1. 需求约束

### 1.1 数据和事务

V1要求：

- 不可变 `(issuer, sub)` 身份锚点；
- 平台成员、访客授权、服务器权益、项目角色和内容 scope 独立存在；
- 同一 Minecraft 身份只能有一个活动 owner；
- 邀请最后名额、首绑定、选票替换、审核终态需要并发正确性；
- 业务事实、审计、通知 outbox 和可靠作业需要同事务提交；
- 服务器/项目/作品有归档、等待删除、hold、cancel、执行和最小墓碑；
- 恢复旧备份时不能复活删除根、过期内容或受保护投票数据；
- 数据库必须支持行锁、条件更新、唯一约束、部分唯一索引、可靠排序和队列领取。

这是一类**关系型、事务型、约束密集的业务系统**。文档字段是否已经冻结，不改变上述技术需求。

### 1.2 授权和查询

V1已经明确包含下列查询类型：

| 查询类型 | 需求来源 | 技术含义 |
| --- | --- | --- |
| 项目内容发现 | MEMBER_VISIBLE/PROJECT_PRIVATE | 要组合平台成员、项目成员、平台管理员、访客 assignment、owner admission、项目状态和内容生命周期 |
| 访客双门 | 权限矩阵/项目可见性 | grant、owner admission、内容 audience 和过期时间必须同时生效 |
| 白名单管理 | 白名单可见性规则 | 普通用户、服务器管理员、平台管理员看到不同字段和不同资源范围 |
| 内容投影 | 作品/公告/投票 | current revision、历史 revision、withdrawn、own ballot、aggregate、protected ballot 分离 |
| 授权解释 | 权限矩阵 | 返回来源、scope、到期、限制，但不能泄漏受限数据 |
| 列表分页 | 公共 API | 授权过滤先于分页，游标必须绑定排序/过滤/scope，并且每页重新授权 |

因此，需求中**已经有动态授权谓词和多结果投影需求**；还未冻结的是具体字段和接口，不是需求不存在。

### 1.3 实时网关

Minecraft 部分要求：

- Velocity 处理官方认证和真实连接；
- LASLOG 负责绑定、网页确认、白名单/封禁/账号状态判断；
- 每个游戏目标重新准入；
- 连接、转移、challenge、pass 有代次和过期；
- 权限减少必须传播到网关并获得执行回执；
- 网关断线、重复消息、迟到回复不能复活旧权限；
- 不因普通依赖故障踢掉已有健康连接。

这要求**持久状态 + 有序命令 + 幂等回执 + 版本屏障**，不能只使用临时 Pub/Sub 或短 HTTP 缓存。

### 1.4 内容、附件和恢复

- 作品、公告和投票需要不可变修订或冻结发布契约；
- Markdown 必须 allowlist，不能依赖浏览器简单过滤；
- 附件受到类型、大小、数量、引用和权限生命周期约束；
- 删除和恢复必须处理数据库、文件、修订和删除抑制根；
- 审计保留、投票隐私、撤回内容和受限调查字段不能混在普通查询缓存中。

## 2. 初轮需求优先推荐（2026-10-08 历史快照）

```text
后端：Java 21 LTS + Spring Boot 4.x + Spring Security
HTTP：Spring MVC / Servlet
数据访问：jOOQ 3.21 OSS 作为复杂 SQL 默认候选
数据库：PostgreSQL 18
迁移：Flyway
作业：PostgreSQL outbox + 持久 job lease
缓存：带授权 revision 的本地缓存；多实例时再选共享缓存
消息：初期不引入 broker；需要独立消费者时优先 RabbitMQ，事件回放/高吞吐才选 Kafka
文件：private blob abstraction；初期本地受控卷，达到共享/恢复目标后接 S3 类存储
前端：Vue 3 + TypeScript + Vite + Vue Router + Pinia
BFF：Spring MVC confidential BFF + HttpOnly session cookie
插件：Velocity + Java/Kotlin，独立于后端语言运行
测试：JUnit/MockMvc + PostgreSQL Testcontainers + Vitest + Playwright + 真实代理验收
监控：Micrometer/Actuator + Prometheus-compatible metrics + structured logs
```

### 最重要的调整

纯需求选型下，我不把 JdbcClient 作为数据访问默认。

**当时推荐 jOOQ 作为新领域默认候选，MyBatis 作为更低复杂度的备选；用户随后选择了 MyBatis 的显式 SQL/Mapper 工作流。** 初轮比较理由是完整 V1 的核心负担包括：

- 多 scope 条件；
- 多表 join 和受控 projection；
- keyset pagination；
- PostgreSQL 锁和条件写；
- `RETURNING`、版本、时间、枚举、UUID 等类型；
- 同时需要保留 SQL 的可见性和事务可审查性。

jOOQ code generation 能让数据库 schema、列、类型和 Java 查询 DSL 更紧密；MyBatis 更简单、更接近手写 SQL，但 XML SQL 的列/联接错误通常不能由 Java 编译器发现。

这不是说 jOOQ 一定性能更好。没有 LASLOG 工作负载基准，性能不能作为已证明结论。

**商业功能边界修正：**3.21 OSS没有自动Policies、audit/hidden/redacted/readonly/clientcomputed列、高级转换、部分procedural/spatial和历史版本支持。基础codegen/Condition/seek/locks/RETURNING已用OSS3.21.7实测；授权/list-count条件、安全DTO列与业务审计要显式写。商业audit列即使购买，也不替代reason/outcome/拒绝等领域证据。依据：[官方edition清单](https://www.jooq.org/doc/3.21/manual/reference/commercial-only-features/)、[Policies](https://www.jooq.org/doc/3.21/manual/sql-building/queryparts/policies/)、[验证报告](persistence-candidate-validation-2026-10-09.md)。

## 3. 数据访问方案

| 方案 | 需求匹配 | 主要优势 | 主要风险 | 结论 |
| --- | --- | --- | --- | --- |
| jOOQ | 高 | SQL DSL、代码生成、类型化列/投影、`seek()`、`FOR UPDATE`、`SKIP LOCKED` | 需要迁移后稳定 codegen；团队要掌握 DSL；生成代码管理 | 初轮优先候选，最终未采用 |
| MyBatis | 高 | 精确 SQL、Mapper、ResultMap、TypeHandler、动态 SQL、Spring 事务 | XML/运行时 SQL、缓存和 N+1 需严格规范 | **已按ADR-0025选定普通starter 4.1.0** |
| JdbcClient | 中高 | 极少抽象、SQL直观、事务容易审查 | 复杂 projection 和重复 mapping 由开发者手工维护 | 小型基础查询或特定安全仓库使用 |
| MyBatis-Plus | 中 | 大量普通 CRUD 便利 | wrapper、插件、count、逻辑删除可能掩盖领域状态规则 | 不作为默认，除非 CRUD 重复度很高 |
| JPA/Hibernate | 中 | 实体关系、聚合生命周期、dirty checking | flush 顺序、persistence context、lazy/N+1 和锁 SQL 控制成本 | 不作为首选；对部分读模型可评估 |

### 3.1 jOOQ 为什么符合需求

- 复杂查询仍保持 SQL 语义，而不是把授权规则隐藏在 ORM 状态管理中；
- 可以把可见性条件、scope、版本和排序构造成明确 DSL；
- `seek()`适合 keyset cursor；
- 锁、`SKIP LOCKED`、条件更新和 PostgreSQL 专用表达式可直接审查；
- generated table/field 类型能减少列名、类型和投影拼写错误；
- Spring transaction 仍由 owning service 控制，jOOQ 不自动替代授权。

### 3.2 jOOQ 的硬性实施条件

1. Flyway 迁移必须先于 codegen；
2. CI 中固定 codegen 输入、数据库 schema 和生成输出；
3. 生成类不能被业务手工修改；
4. 复杂查询必须有真实 PostgreSQL 测试；
5. raw SQL escape hatch 仍需参数绑定和审查；
6. 生成模型只保证数据库结构类型，不保证授权正确；
7. 评估 OSS 版本的 PostgreSQL/Java 支持和企业版长期支持边界。

### 3.3 MyBatis 什么时候胜出

如果团队更擅长 SQL/XML，或者 codegen 引入的工程成本过高，MyBatis 是完全合理的首选：

- Mapper 接口表达领域查询；
- XML 管理复杂 SQL 和动态条件；
- ResultMap 管理不同角色的投影；
- TypeHandler 统一 UUID/time/enum/JSON；
- `#{}`绑定值，排序字段用 allowlist；
- 权威/锁查询禁用不合适的 cache；
- service 层统一事务，Mapper 不自行提交。

MyBatis Boot 4.1.0支持线覆盖Boot 4、Spring 7和Java 17+，因此不能以“Boot 4不兼容”排除它。后续候选探针及实际后端6项PG接入测试已验证范围内精确依赖图、类型映射、缓存设置和混用事务回滚；不等于完整领域验收。

## 4. 数据库选型

### 首选：PostgreSQL

需求优先选择 PostgreSQL，理由是：

- 关系、角色、scope、成员和内容引用天然关系化；
- 部分唯一索引适合“只有一个活动 owner/当前项”；
- 行锁适合邀请名额、审核、绑定、选票替换；
- JSON/数组/全文或 PostgreSQL 类型可以作为局部能力，不改变主模型；
- `SKIP LOCKED` 适合 outbox/job claim；
- 备份、恢复、迁移和 Testcontainers 生态成熟；
- 审计、删除根、生命周期状态更容易由约束和事务共同维护。

### 为什么不是其他数据库

| 选项 | 可以做到什么 | 需求侧问题 |
| --- | --- | --- |
| MySQL/InnoDB | 事务、`FOR UPDATE`、`SKIP LOCKED` | 可以实现；条件唯一性、隔离和已有 PostgreSQL 语义需要另行设计/验证 |
| SQLite | 轻量、单文件、事务 | 同一数据库同一时间只有一个 writer，不适合完整并发写模型和独立恢复拓扑 |
| MongoDB | 多文档 ACID 事务 | 不是没有事务；但成员/角色/scope/投影/引用的关系建模和授权查询成本更高 |
| CockroachDB/Yugabyte | 分布式 SQL | 对当前单实例需求过度，引入分布式事务、延迟和运维复杂度 |

## 5. 迁移与构建

### Flyway

需求要求：

- 迁移顺序可追踪；
- 已应用内容不可随意修改；
- 恢复和升级可以在隔离数据库重放；
- 不可逆删除/权限变化有明确 rollback boundary。

Flyway versioned migration 的 history/checksum/按版本顺序执行很匹配这组需求。

Liquibase 在多数据库、changeset 元数据、precondition/context/label 方面更强。如果未来要求同时支持多个数据库产品或复杂组织级变更治理，再评估 Liquibase。

无论哪一种，rollback 脚本都不能恢复已经永久删除的业务授权和内容；删除抑制台账必须独立存在。

### Gradle

需求需要：

- 固定 Java toolchain；
- 固定完整传递依赖；
- 固定 SDK 字节和来源；
- 多配置验证；
- 后端和插件使用相近工程工具。

Gradle dependency locking 能将解析版本写入 lockfile，适合 V1 的可重现构建。Maven 也能通过 BOM、dependencyManagement 和明确版本实现可重现构建，因此 Maven 不是能力上被排除；需求侧选择 Gradle 主要是插件/SSO 工程统一，而不是 Maven 做不到。

## 6. Web、BFF 与前端

### 后端：Spring MVC

根据需求，LASLOG 是受保护的管理和协作系统：

- 业务请求需要数据库事务；
- 需要 Session、CSRF、OIDC、审计和表单流程；
- 外部网关请求数量需要受控；
- 没有已证明的全链路 reactive 数据库需求。

因此选 MVC + JDBC/jOOQ/MyBatis，而不是先选 WebFlux + R2DBC。WebFlux/R2DBC 只有在大量长连接、流式 API 或外部 I/O 并发成为实测瓶颈时才进入候选。

### 前端：Vue 3 + TypeScript + Vite

纯需求角度更倾向 Vue + Vite，而不是强制 Nuxt：

- V1 没有匿名公开内容 SEO 要求；
- 页面主要是登录后的管理、表单、列表、权限和确认流程；
- BFF 在 Spring 后端，不需要把身份逻辑放入 Node 服务；
- Vite + Vue 是较小的客户端构建面；
- TypeScript 可以为 API DTO、枚举、状态机和页面状态提供静态检查。

Nuxt 的优势是路由、布局、middleware 和大型页面工程约定。若页面数量、团队工作方式或后续 SSR/混合渲染需求证明这些约定有价值，再选 Nuxt；这不是需求强制的结论。

React/Next、SvelteKit 也可行，但没有需求侧证据表明它们能改善 BFF、权限、恢复或游戏接入。

## 7. 可靠作业、消息、缓存与文件

### 初期：PostgreSQL Outbox + Job Lease

业务需求明确要求通知、撤销、审计和网关执行不能因为网络错误丢失，因此先选择：

```text
业务事实 + audit + outbox 同一事务
→ worker 租约领取
→ 外部执行
→ 幂等执行回执
```

### 为什么初期不用 Broker

V1 没有确定的高吞吐事件流、多团队消费者或跨地域事件回放需求。直接引入 Kafka/RabbitMQ 会增加 broker 运维、重试、观察、消息版本和数据库双写边界。

- RabbitMQ 更适合任务队列、确认和重新投递；
- Kafka 更适合持久事件流、分区、回放和多个消费者；
- Redis Pub/Sub 是 at-most-once，不能独立承担可靠撤销；Redis Streams 才有更强持久语义。

当 outbox 积压、消费者数量、重放或独立扩展目标达到明确阈值时再选 broker。

### 缓存

缓存只能是授权投影，不是权威。所有缓存项绑定：

- principal/scope/resource；
- authorization revision；
- state/lifecycle revision；
- expiresAt；
- invalidation generation。

权限收缩必须主动失效；无法确认权威状态时，保护操作 fail closed。第一阶段可以只用进程内受控缓存；多实例时再选 Redis 等共享投影。

### 文件

附件有明确大小和类型限制，因此先实现 private blob abstraction：

- 本地受控卷可作为开发/单实例实现；
- staging→validated→ready→referenced；
- 数据库和文件没有跨系统原子事务；
- 恢复和删除必须处理二者一致性。

达到共享实例、容量、RPO/RTO 或托管备份要求时，改用 S3 类对象存储。对象存储仍不能替代 PostgreSQL 的业务事务和删除抑制台账。

## 8. 当前决策摘要（2026-10-09）

```text
架构：模块化单体
语言：Java 21
后端：Spring Boot + Spring Security + Spring MVC
数据库：PostgreSQL
数据访问：普通 MyBatis starter 4.1.0（ADR-0025 已选）；已有 D1-A JdbcClient 保留
迁移：Flyway
构建：Gradle + dependency locking
BFF：Spring confidential BFF + HttpOnly session cookie
前端：Vue 3 + TypeScript；Vue+Vite 与 Nuxt 在 W03 独立冻结
可靠作业：PostgreSQL outbox + job lease + idempotent receipts
缓存：authorization-revision-bound local cache；多实例后再共享
附件：private blob abstraction，先卷后对象存储
消息：初期不引入 broker；任务规模证明后 RabbitMQ/Kafka 二选一
插件：Velocity + Java/Kotlin，独立于后端
测试：JUnit/MockMvc/真实PostgreSQL/Testcontainers/Vitest/Playwright/真实代理
监控：Micrometer/Actuator + Prometheus-compatible metrics + structured logs
```

后端53项与隔离候选探针33项为两组独立证据，不相加作为一轮全量验收；生产领域schema/mapper、授权负例、真实SSO/游戏接入及性能仍须对应批次验证。

## 9. 有证据时才重新评估

| 触发信号 | 改选动作 |
| --- | --- |
| XML SQL/schema drift造成实际维护缺陷 | 先补真实PG测试和SQL审查；确需生成schema检查时再依据已有探针评估jOOQ |
| 复杂 PostgreSQL DSL、keyset、projection维护成本已量化 | 比较是否值得引入jOOQ及codegen，不自动推翻普通MyBatis决策 |
| 大量重复单表 CRUD 且团队熟悉 MP | 评估 MyBatis-Plus，但领域状态转换仍用专用 service/SQL |
| 活动连接/网关指令导致 PG job backlog | 评估 RabbitMQ；需要事件回放和多消费者才评 Kafka |
| 多实例共享缓存成为性能瓶颈 | 评估 Redis/Streams，但不使用 Pub/Sub-only 做安全撤销 |
| 附件容量/恢复目标超出单实例卷 | 引入 S3 类对象存储和独立 blob 复制/保留策略 |
| 端到端 I/O 并发被实测证明为主要瓶颈 | 评 WebFlux/R2DBC 或 Java virtual threads，必须重验事务/SDK/取消语义 |

最终选择由真实 workload、故障模型、团队能力和验收结果决定。需求优先并不意味着不测试：它意味着先选择最匹配需求的候选，再验证当前工程能否正确落地。
