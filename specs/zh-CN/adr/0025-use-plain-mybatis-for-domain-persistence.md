# ADR-0025：使用普通 MyBatis 作为领域数据访问默认

- 日期：2026-10-09
- 状态：用户“那就MyBatis吧”已确认；后端基础接入已验证，领域实现仍待完成。
- 英文：[ADR-0025](../../adr/0025-use-plain-mybatis-for-domain-persistence.md)
- 实施规范：[持久化契约](../engineering/persistence-contract.md)

## 决策

新 LASLOG 业务领域默认使用**普通 MyBatis**，不使用 MyBatis-Plus。应用服务负责当前授权和 Spring 事务，Mapper 接口/XML 负责参数化 SQL 与结果映射，PostgreSQL/Flyway 负责约束和 schema。小型固定基础查询及现有 D1-A 可以继续用 JdbcClient；同事务协调时两者必须使用同一 Spring 管理数据源/事务管理器。

版本目录和 Gradle 生成锁固定 `org.mybatis.spring.boot:mybatis-spring-boot-starter:4.1.0`，解析 core3.5.19/MyBatis-Spring4.1.0、Boot4.1.1/Framework7.0.9。runtime 不引入 jOOQ 或 Plus；隔离对照探针保留为历史选型证据。

## 理由

完整V1已有条件授权查询、scope投影、keyset分页及精确PG锁/条件写需求。SQL本身可直接审核和通过数据库执行计划调优；MyBatis提供共享片段、ResultMap、TypeHandler，不要求schema代码生成或额外SQL DSL。

AI能生成映射/CRUD样板，但不能保证SQL、权限或并发永不出错。真实DB测试、权限负例、字段披露和查询审查仍必须做。这不是MyBatis比jOOQ/JDBC吞吐更高的结论。

## 其他方案

- jOOQ OSS通过代表性测试，生成schema检查更早发现错误；本次未选其codegen/DSL/edition工作方式，不假定商业Policy/audit/高级列自动化免费。
- JdbcClient适合固定SQL，但完整领域按用户选择采用Mapper/映射组织。
- Plus通用CRUD和改写插件非V1必需，不隐式添加，不用generic service/逻辑删除替代领域状态转换。
- JPA可行，但managed-state/flush模型不是本次锁敏感显式SQL的选定路线。

## 后果与证据

二级cache关闭、一级localcache为STATEMENT，禁止MyBatis参数日志；扫描仅`@Mapper`接口，XML位于`mybatis/<domain>/`，UUID/UTC Instant handler集中注册。锁查询`useCache=false/flushCache=true`，带写入RETURNING的select标`affectData=true`。字段投影、分页/count授权、期限和影响行数由领域显式管理。

2026-10-09实际后端`build verifySsoStarterDependency --offline --no-daemon --console=plain` **53项通过、零失败/错误/跳过**，含6项新增真实PG的配置/映射/RETURNING/混用回滚/cache/版本竞争测试。SDK探针须通过`-PlasSsoArtifactRepository`外部提供已审核仓库，见[后端运行说明](../../../back-end/laslog-server/README.md#plain-mybatis-persistence-baseline--2026-10-09)。fixture表/mapper仅在test sources；未新增生产领域mapper/controller/schema迁移或OIDC流程。默认拒绝和D1-A默认关闭继续成立；SSO只读消费，未构建/启动。

05:27 UTC复验加入`--rerun-tasks`，10个构建/探针任务全部执行；7份新XML报告再次确认53项、零失败/错误/跳过。其中33项后端用例使用真实PG（含6项MyBatis），与独立候选对照的33项不同，不混算。Boot JAR检查确认已打包选定MyBatis库/配置/处理器，排除测试fixture、jOOQ、MyBatis-Plus及SSO starter。

06:49 UTC后续[W02-A保管切片](../web-security/security-state-contract.md)新增首个生产内部MyBatis Mapper/XML和V4安全状态表，达到历史71项构建；随后W02-B新增V5–V6刷新状态及17项测试，当前完整后端88项零失败/错误/跳过并通过SDK验证。上文53项/无生产Mapper是初次接入证据；保管仍默认关闭，业务/OIDC路由和完整领域验收待完成。
