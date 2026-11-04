# jOOQ OSS / MyBatis 候选验证与商业功能边界

- 日期：2026-10-09
- 起因：按用户“推进”执行需求优先的数据访问对照验证，并核验“jOOQ 开源版功能不全”的疑问。
- 状态：隔离候选验证完成；本对照构建自身不修改LASLOG runtime、不冻结领域schema或新增业务路由。
- 英文：[Candidate Validation](../../research/persistence-candidate-validation-2026-10-09.md)
- 探针：[运行说明](../../../tools/persistence-probe/README.md)，[构建](../../../tools/persistence-probe/build.gradle.kts)，[数据库场景](../../../tools/persistence-probe/src/test/java/org/las/log/probe/PersistenceCandidateTest.java)。
- 后续决策：用户按[ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md)选择**普通 MyBatis**。实际后端已接入starter/配置/类型处理器及6项PG fixture测试，后端53项和SDK探针通过；本报告33项对照仍是独立历史选型证据。

## 1. 直接回答

**是，jOOQ OSS 功能确实不等于商业版。** 先前以“Apache2.0+支持PG18”论证它可用，尚不足以证明所需便利功能都免费；本次补齐 feature-level 核对。尤其 Policies、审计/隐藏/脱敏/只读/客户端计算列等对业务开发有价值，但不在3.21 OSS中。

本次仅使用OSS制品，已实际证明基础codegen、生成类型、条件SQL、keyset、PG锁、RETURNING和Spring事务可实现测试需求。**没有证明OSS自动提供授权或业务审计。** MyBatis也通过同一组正确性场景，不能因为缺少商业自动化便称其事务能力更弱。

## 2. 实际验证结果

固定输入：Java21、Boot4.1.1、Framework7.0.9、Jackson3.1.7、jOOQ3.21.7、MyBatis starter4.1.0/core3.5.19/Spring4.1.0、Flyway12.4.0、pgJDBC42.7.13、PG18.4、Gradle9.6.1。版本由独立Gradle锁生成，两个starter都真实auto-configure，不是仅手动创建库对象。

执行目录 `LASLOG/tools/persistence-probe`：

```powershell
& "../../back-end/laslog-server/gradlew.bat" build --offline --no-daemon --console=plain
```

**33项通过，0失败/错误/跳过**：30项数据库/配置场景＋3项编译场景。启动了真实PostgreSQL Testcontainers；codegen和测试各用独立容器、同一Flyway fixture，两个codegen运行的28文件SHA256一致。此结果不与LASLOG后端47项或插件17项相加宣称一轮全量验证。

| 验证内容 | jOOQ OSS | MyBatis |
| --- | --- | --- |
| member/private/admin/visitor/suspended/unknown授权视图 | 通过显式Condition | 通过共享XML谓词 |
| 重叠grant不重复、撤一个仍有效、admission关闭 | 通过 | 通过 |
| 授权先于LIMIT、keyset同时间IDtie-breaker、count无越权 | 通过 | 通过 |
| literal包含引号/通配符、攻击文本只作绑定值 | 通过 | 通过 |
| self/server-admin/platform-admin scope和排除restricted字段 | 通过 | 通过 |
| 测试列表一次SQL执行，无nestedselect | 通过 | 通过 |
| UUID/enum/JSON/可空及非空UTC微秒时间/大版本 | 原生生成类型+明确DTO转换 | ResultMap+UUID/Instant handlers |
| 同事务JDBC更新后重复FOR UPDATE真发DB | 通过两次执行计数 | 通过STATEMENT/无二级cache |
| 最后邀请名额只有一个赢家，领域重复不再占位 | 通过 | 通过 |
| 并发首绑定partialunique、ON CONFLICT RETURNING | 通过 | 通过affectData mappedSELECT |
| CAS版本竞争只有一个成功 | 通过 | 通过 |
| audit/outbox/业务同rollback及混用JDBC | 通过 | 通过 |
| SKIPLOCKED并发领取不重叠 | 通过 | 通过 |
| 截止相等及确认lockwait后重新检查期限 | 通过 | 通过 |
| 不存在列/错误值类型 | 生成DSL被javac拒绝 | 故意错列Mapper能装载，执行时报BadSqlGrammar |

SQL捕获器仅保存SQL模板，不收集boundvalues。测试只证明这些投影和绑定行为，不代表所有异常/trace配置已满足生产秘密处理。

## 3. OSS 与商业版差异映射到LASLOG

| 能力 | 3.21 OSS | 对LASLOG的影响 |
| --- | --- | --- |
| 基础表/record/enum codegen、typed列 | 有，本轮已用 | 减少列名/值类型错误；仍需管理schema同步 |
| JOIN/EXISTS/Condition/绑定值 | 有，本轮已用 | 可实现可见性条件，但所有适用查询必须显式复用 |
| seek、FOR UPDATE、SKIPLOCKED、RETURNING | 有，本轮已用 | 覆盖代表性分页/竞争/领取，不自动signedcursor/lease协议 |
| `Policy`自动DML行级策略注入 | **商业版** | OSS不能依赖全局自动补权；list/count/detail/mutation各要显式谓词/owningservice gate及负例 |
| audit columns自动created/modified字段 | **商业版** | 显式写timestamp/actor或DB机制；即使付费，这也不是reason/outcome/拒绝/事件等领域audit |
| hidden/redacted/readonly/client computed列 | **商业版** | 明确选择DTO字段、限制写入口/DB权限；generated record不是安全DTO |
| 高级SQL model traversal/replacement/transform/diagnostics | **商业版** | 不把自动queryrewriter当安全机制；一般权限组合仍可手写Condition |
| spatial、部分procedural/temporal DSL | **商业版** | 当前无GIS/DSL创建procedure需求；需要DBtrigger时用Flyway原生SQL，不受jOOQ DDL builder限制 |
| 历史RDBMS/JDK版本化支持与付费SLA | **版本/edition限定** | PG18/Java21适合3.21 OSS；今后jOOQ升级须逐次核验DB/JDK矩阵，不能无限期承诺旧版支持 |

所有商业标记依据[官方3.21商业功能清单](https://www.jooq.org/doc/3.21/manual/reference/commercial-only-features/)、[Policy](https://www.jooq.org/doc/3.21/manual/sql-building/queryparts/policies/)、[audit columns](https://www.jooq.org/doc/3.21/manual/code-generation/codegen-advanced/codegen-config-database/codegen-database-forced-types/codegen-database-forced-types-audit/)。不等于PostgreSQL本身不支持trigger/computed/spatial功能，也不等于rawSQL不能执行它们。

**禁止绕过收费功能：**不复制商业源码、不反射开启功能、不伪装商业license。选择OSS显式实现业务规则、正式商业版或换MyBatis是合法架构选择，本探针只走OSS。

## 4. 维护成本和已发现边界

- 两套实现均有共享readable谓词，list/count复用；OSS没有自动策略防漏，MyBatis共享片段也不是自动授权，二者都需owning-service边界和负例。
- jOOQ默认生成列中包含restricted_evidence，OSS不会因“typed”自动隐藏；本测试通过明确列清单排除，generatedRecord不得直返前端。
- jOOQ需要额外codegen source set、临时PG、Flyway→codegen流程和生成目录；本轮重复同configuration实例调用失败，因为generator会规范化/修改配置，修为每次freshconfiguration后28文件一致。这是探针集成经验，不是性能或jOOQ业务bug结论。
- MyBatis多了3个constructor ResultMap、2个UUID/Instant TypeHandler和共享SQL片段；复杂SQL改动不在javac校验，错误列用例由真实DB捕获。
- jOOQ `JSONB`/PG enum天然生成，仍须DTO映射；MyBatis本探针对JSON用text投影、enum name映射。不要把这次映射差异宣称为全类型覆盖。
- 两者同事务并发正确；正确性来自service事务+PG约束/锁，不能由库品牌归因。jOOQ的已证明差异是生成schema相关错误较早失败。

## 5. 选型结论与下一步

**用户已选择普通MyBatis作为新领域默认，见ADR-0025及[持久化契约](../persistence-contract.md)。** 初轮对照偏向jOOQ组合SQL/schema检查，该排序现为历史证据。商业功能缺失未阻断本次代表性需求，但codegen/DSL/edition维护并非最终选定工作流。

MyBatis4.1.0在同场景下也合格。如果项目优先稳定手写SQL、较少codegen/edition版本约束，而且愿依赖真实DB测试发现SQL drift，则MyBatis仍是合理默认；本结果不证明它更慢或权限更不安全。若要全局自动Policy等，OSS不满足该技术目标，需要明确评估商业版或数据库RLS等另一个设计，不能混同现有业务要求。

领域实现前仍须冻结所属schema/API/锁图、读写授权边界及强制投影。对照探针仅在tools内，普通MyBatis基础接线现已进入实际后端，生产领域mapper/table/路由仍待完成。本次没有p95/p99/内存/代表性大数据plan/长期负载测量；没有完整SSO、幂等receipts、signedcursor、隐私保留、删除抑制、native转服验收。

原推荐比较两套合格方案对已设计条件查询/投影及实际schema检查的支持，不以现有实现或迁移成本为优势。正确性探针通过不等于已量化长期维护收益，也不会消除edition约束；普通MyBatis已接受决策仍要求显式SQL审查和真实数据库领域测试。

## 6. 复现与证据

- [schema](../../../tools/persistence-probe/src/shared/resources/db/probe/V1__representative_schema.sql)
- [jOOQ显式实现](../../../tools/persistence-probe/src/test/java/org/las/log/probe/JooqCandidate.java)
- [MyBatis适配](../../../tools/persistence-probe/src/test/java/org/las/log/probe/MyBatisCandidate.java) / [XML](../../../tools/persistence-probe/src/test/resources/mappers/ProbeMapper.xml)
- [公共事务](../../../tools/persistence-probe/src/test/java/org/las/log/probe/ProbeOperations.java) / [编译差异测试](../../../tools/persistence-probe/src/test/java/org/las/log/probe/GeneratedSchemaCompilationTest.java)
- [版本锁](../../../tools/persistence-probe/gradle.lockfile)，报告位于 `tools/persistence-probe/build/test-results/test/`，generated位于 `build/generated/jooq/`。
- 官方基础能力：[seek](https://www.jooq.org/doc/3.21/manual/sql-building/sql-statements/select-statement/seek-clause/) / [row locks](https://www.jooq.org/doc/3.21/manual/sql-building/sql-statements/select-statement/for-update-clause/)明确OSS可用；[版本支持](https://www.jooq.org/download/support-matrix) / [JDK支持](https://www.jooq.org/download/support-matrix-jdk) / [许可](https://www.jooq.org/legal/licensing)与功能矩阵分别核验。
