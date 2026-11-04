# LASLOG 后端与持久层专项横向调研

- 日期：2026-10-08；官方资料/发布POM/源码及LASLOG工程核对，未执行候选构建、性能测试或SSO操作。
- 英文完整来源：[Backend/Persistence Comparison](../../research/backend-persistence-stack-comparison-2026-10-08.md)。本文件同步事实/评价/限制，逐项原始来源编号在英文第9节。
- 全栈综合结论：[技术栈选型调研](technology-stack-selection-2026-10-08.md)。
- 状态：研究建议，未接受新的领域政策、迁移或技术替换。
- 2026-10-09更新：[实际OSS/MyBatis验证](persistence-candidate-validation-2026-10-09.md)33项零跳过，覆盖PG18.4 auto-config/type/transaction/locking/codegen；已测试边界新增执行证据，未测试完整领域/性能仍排除。商业Policy/audit/高级列自动化不属于OSS。
- 已接受结果（2026-10-09）：[ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md)选择普通MyBatis starter 4.1.0，实际后端已接入并新增6项真实PG测试（后端53项、零失败/错误/跳过、隔离SDK探针通过）。新领域遵循[持久化契约](../persistence-contract.md)，已有D1-A JdbcClient保留。下文基线、排序及未验证清单保留原研究快照，不代表当前候选状态；领域schema/mapper/授权及负载验收仍待完成。

## 1. 先按业务约束评估

| 需求 | 所有候选必须证明 |
| --- | --- |
| 唯一活动Minecraft owner | 数据库约束+原子claim/credential消费；锁不存在的row不能阻止并发insert |
| 最后邀请名额/审核终态/选票replace | 锚点锁或guardedwrite、affected-row检查、锁等待后资格/时间重查 |
| outbox/审计 | owning service同事务，外部执行后以租约/version写回，不宣称网络exactly-once |
| 授权分页 | WHERE授权在LIMIT前，sort/tiebreaker固定，每page和count当前权限重查 |
| 收缩即时生效 | query/entitycache不能替代authorization revision barrier或物理gatewayACK |

JdbcClient、MyBatis、MP自定义SQL、JPA native/customquery及jOOQ均有完成这些SQL/transaction的路线。它们的差异在维护、映射、缓存、生成SQL和集成，不在“有没有FOR UPDATE”。[官方PG锁](https://www.postgresql.org/docs/18/explicit-locking.html)、[SELECT](https://www.postgresql.org/docs/18/sql-select.html)。

## 2. 已核对工程输入

Java21/Gradle9.6.1；Boot4.1.1/Security7.1.1/Framework7.0.9/Jackson3.1.7/Tomcat11.0.26；Hikari7.0.2/pgJDBC42.7.13/Flyway12.4.0/PG18.4。Jackson annotations另为2.21，hibernate-validator是校验库而非JPA ORM。

已有JdbcClient repository使用namedbinding、ON CONFLICT、FOR UPDATE和public transactional入口；V1–V3是实际数据库能力，不是全领域表。固定SDK `.20261007.1`在isolated probe、非runtime，production仍probe-only。47项报告是之前的LASLOG验证，本轮未重跑。[catalog](../../../back-end/laslog-server/gradle/libs.versions.toml)、[lock](../../../back-end/laslog-server/gradle.lockfile)。

## 3. MyBatis 的真实兼容性

**Boot4不支持MyBatis的笼统结论已过时。**

1. [官方starter表](https://mybatis.org/spring-boot-starter/mybatis-spring-boot-autoconfigure/)4.0线支持Boot4.0+/Java17+；3.0线支持Boot3.2–3.5，两者分开。
2. [starter4.1.0 release](https://github.com/mybatis/spring-boot-starter/releases/tag/mybatis-spring-boot-4.1.0)及[发布POM](https://repo.maven.apache.org/maven2/org/mybatis/spring/boot/mybatis-spring-boot/4.1.0/mybatis-spring-boot-4.1.0.pom)列Boot4.1.0、MyBatis-Spring4.1.0、core3.5.19、Java17，非snapshot。
3. [MyBatis-Spring范围](https://mybatis.org/spring/)4.x支持Framework7.0+；[4.1.0POM](https://repo.maven.apache.org/maven2/org/mybatis/mybatis-spring/4.1.0/mybatis-spring-4.1.0.pom)参考Framework7.0.8。
4. LASLOG4.1.1/7.0.9/Java21位于官方支持线范围；exactoverridegraph、扫描、typehandler和cachebypass未本地验收。

文档站header仍4.0.0/2025-12-01，因此支持范围用表、exactcandidate用release/POM，不用movingmaster或旧starter3线来下结论。

其他候选：MP官方有[boot4-starter](https://baomidou.com/en/getting-started/install/)从3.5.13，此轮3.5.17 POM用Boot4.0.1/MyBatis-Spring4.0.0；勿与plainstarter叠加。Boot4.1.1有JPA/Hibernate和jOOQ集成，分别官方POM列ORM7.4.5.Final与jOOQ3.21.7；都不在当前LASLOGruntime。[英文来源P1/P2/H1/J1]。

## 4. 横向比较

| 方案 | 机制和优势 | 成本 | 判断 |
| --- | --- | --- | --- |
| JdbcClient | prepared/namedparameters、RowMapper/classmapping、delegates模板 | complexquery/映射手工维护，字符串SQL非schema编译检查 | 当前最小新增成本，现fixedquery易审 |
| MyBatis | Mapper/XML/provider、ResultMap/constructor/TypeHandler、dynamicSQL | cache/config/N+1/runtimeSQL管理 | 最接近SQL保留替代，复杂列表与重复mapping可有收益 |
| MP | genericCRUD/wrapper/optionalpagination-versionplugins、customSQL | generic写/countrewrite/pluginorder/逻辑删除要审 | 有大量CRUD与团队熟悉才选，不代替领域command |
| JPA/Hibernate | derivedrepositories/JPQL/native、managedentities/dirtychecking/locks | persistencecontext/flush时序/cache及nativequeues | aggregate实体生命周期主导时价值大，当前lock/state密集切片优先级较低 |
| jOOQ | typedDSL/codegen、binds/FOR UPDATE/SKIPLOCKED/seek | DSL学习/迁移codegen构建，rawSQL仍不类型安全 | complexjoins/projections主导时强候选 |

库选型不自动提供signedcursor、业务授权、independentdeletionledger或原子外部执行。[英文S1/M7/H2/J3–J7]

## 5. 事务与缓存：MyBatis的采用条件

[MyBatis-Spring官方事务](https://mybatis.org/spring/transactions.html)：同Springtransaction使用一个SqlSession、transactionmanager和SqlSessionFactory必须同DataSource；mapper在事务外调用会自动提交，不能手动commit/rollback/close管理session。JdbcClient同样通过Spring资源同步参与事务。两者可以同事务，但JDBC写不会触发MyBatisnamespace cache失效。

[核心配置](https://mybatis.org/mybatis-3/configuration.html)、[JavaAPI](https://mybatis.org/mybatis-3/java-api.html)、[XML](https://mybatis.org/mybatis-3/sqlmap-xml.html)确认：

- 一级localcache按SqlSession，默认SESSION；重复sameinput可复用对象，在update/commit/rollback/close清理。
- `localCacheScope=STATEMENT`限制跨statement共享。`cacheEnabled=false`不等于关闭一级localcache。
- 二级cache需namespace `<cache/>`或annotation/config才建立；globalcacheEnabled默认true不代表所有查询已有二级cache。
- namespacecache/selectuseCache/DMLflushCache与transactionalcache有特定范围，不是DB-widecoherence。
- 权威/锁查询推荐STATEMENT、不开二级region、lockingSQL明确bypass，核验query真发DB；维护SQL/其他mapper/JDBC/process变更不能靠TTL自动满足授权收缩。

Springproxytransaction外部调用才拦截，selfinvocation不启新事务，新thread不自动继承imperativetransaction；任何框架都要遵守。[英文S5]

## 6. 类型与SQL安全

- JdbcClient/`#{}`只绑定values；`${}`未经转义文本替换，不能接受任意clientSQL，ORDERBY/table/column用allowlist。
- MyBatis支持PG RETURNING用mappedSELECT；core3.5.12+ `affectData=true`表达变更事务追踪，明确flushCache/useCache处理mutationresult。
- TypeHandler和constructor映射支持typedcontract，不会让javac检查XML实际列。
- UUID、nullabletimestamp、revision、enum需实PGroundtrip。pgJDBC timestamptz原生对应OffsetDateTime，不直接支持Instant；当前代码显式UTC转换，不能假定generichandler无差异。
- nestedselect/lazyload都可能N+1；JPA persistencecontext writebehind与ActionQueue可以改变DMLflush顺序；MP countjoin优化/乐观锁插件不覆盖所有customwrites；jOOQrawSQL仍需安全binding。
- Flyway持续为schema权威，genericlogicaldelete不能替代terminaldeletion/privacyretention。[英文M7/M8/T1/H4/P3/P4/P5/J6]

## 7. jOOQ 版本与许可

[官方DB矩阵](https://www.jooq.org/download/support-matrix)3.21 OSS列PG18，[JDK矩阵](https://www.jooq.org/download/support-matrix-jdk)3.21 OSS列Java21、development3.22 OSS列Java25。[许可](https://www.jooq.org/legal/licensing)OSS runtime/meta/codegen为Apache2.0、可商业用，generatedoutput归应用license；商业版另有旧dialect/支持条款。

因此PG18不迫使购买commercialjOOQ，Bootmanaged3.21.7是可信候选；major支持不代表PG18.4每feature通过。具体新版本源许可也须核对：本轮Spring7/MyBatis3.5.19/MP3.5.17/Hibernate7.4.5源码为Apache2.0，不能沿用旧Hibernate许可印象。未审全部transitivelicense或付费SLA。[英文X1]

## 8. MVC、响应式及其他框架

| 模型 | 能力 | 当前判断 |
| --- | --- | --- |
| MVC/JDBC | blockingimperative，兼容ServletSDK，可callnonblockingHTTP | 保留当前安全链/commonAPI/transaction；不保证无限并发 |
| WebFlux/JDBC | blocking移scheduler可行但非完整nonblocking | context成本、JDBC仍blocking，无实测收益 |
| WebFlux/R2DBC | reactive SQL/transaction绑定subscribercontext | 能做事务，不误称无锁；需driver/SDK/cancel/error重新验证 |
| Quarkus | JakartaREST/Vert.x/Narayana事务 | 有效替代但框架和SDK适配重做，无LASLOGmemory/startup测量 |
| Micronaut | compile-timerepository/AOT、JDBCmapping非ORMcontext | 有机制优势，仍需SQL/事务和SSO验收，不能AOT即推断capacity |

Spring官方指出nonblocking通常不是“单请求更快”，主要是合适I/O等待下的线程/内存并发收益；virtualthreads也是测量型选择。当前fixedSDKprobe用HttpSecurity/Servletsuccess，不证明reactive或其他框架SDKportable。[英文S6/S7/S8/Q1/Q2/N1/N2]

## 9. 推荐顺序与未验证项

1. **保留MVC及已有JdbcClient切片**，以D1-A实际fixedSQL/事务/恢复为理由，不能按当前空壳大小决定完整V1，也不把锁敏感当作排除MyBatis的理由。
2. **现在评MyBatis4.1.0作为新领域优先候选**；V1已设计项目条件可见性、访客双门、自己/管理员scope及多种受限投影，需求不必等重复mapping代码出现。实际重复量/用户筛选字段仍待测量/冻结；权威querybypasscache、service事务不变。
3. **jOOQ3.21**针对schema-typed复杂query可优先，前提愿维护codegen。MyBatis和jOOQ排序随实际问题调整。
4. **MP/JPA**分别按CRUD/团队或aggregate管理收益评，不默认全部引入。

已验官方机制/支持线，**未验**候选exactLASLOGgraph、mapping/cache/混用rollback、PG18.4-specificfeature/codegen、reactiveSDK/nativeimage、实际吞吐/p95/p99/内存。后续候选probe用同schema/SQL/结果/transaction/cachefreshness测试，再测roundtrips/queryplan/lock-poolwait/transactionduration/映射allocations/真实权限分页。不在本报告编造benchmark。
