# LASLOG 持久化候选方案验证

在 Java 21、Spring Boot 4.1.1、Framework 7.0.9 和 PostgreSQL 18.4 上独立对比 jOOQ **开源版 3.21.7** 和 MyBatis starter **4.1.0**，不用于生产。此独立构建不使用 LASLOG 应用源码、生产迁移、控制器、凭据或同级 SSO 构建。代表性架构只是一次性测试夹具，不是定版的领域架构。

用户随后通过 [ADR-0025](../../specs/zh-CN/adr/0025-use-plain-mybatis-for-domain-persistence.md) 选用原生 MyBatis。基础接线和六项 PostgreSQL 夹具测试已纳入实际后端。此次对比仅作为历史选型依据；新增领域功能遵循[持久化契约](../../specs/zh-CN/engineering/persistence-contract.md)。

## 运行

使用 JDK 21 和 Docker，在本目录下执行：

```powershell
& "../../back-end/laslog-server/gradlew.bat" build --no-daemon --console=plain
```

依赖解析完成后，已验证的命令为：

```powershell
& "../../back-end/laslog-server/gradlew.bat" build --offline --no-daemon --console=plain
```

现有 LASLOG wrapper 仅用来启动 Gradle；Gradle 使用本目录的设置、构建配置和锁文件。缺少 Docker 时，代码生成和测试会失败，不会跳过数据库验收。工作站代理、缓存和 JDK 路径均由外部提供。

## 验证内容

- Flyway 迁移一次性 PostgreSQL 容器供 jOOQ 生成代码；测试用同一 SQL 迁移另一个容器。在该输入下执行两次代码生成，28 个文件的哈希完全一致。
- `verifyOssDependencies` 只允许 `org.jooq:jooq/jooq-meta/jooq-codegen:3.21.7`，发现商业版或试用版依赖组即验证失败。
- 两个自动配置的库使用相同的 Spring 事务管理器、数据源、测试夹具和 `Candidate` 接口。
- 成员、访客、管理员的显式可见性谓词；重叠授权、精确截止时间、稳定的键集分页及授权范围内的计数。
- 筛选值按字面含义绑定；受测列表和投影分别仅执行一次查询，且不选取受限列。
- UUID、原生枚举、JSONB、可空的微秒精度 UTC 时间戳和大版本号的映射。
- JDBC 写入后实际再次执行加锁查询；最后一个名额和活跃所有者的竞争场景；条件版本控制、`SKIP LOCKED` 领取、审计／发件箱回滚和混用 JDBC 时的回滚。
- 确认发生 PostgreSQL 锁等待后重新检查截止时间。
- jOOQ 生成的架构代码会让 `javac` 拒绝不存在的列和错误的值类型；MyBatis 中故意写错的 SQL 可随映射器编译，但会在数据库执行时报错。

**2026-10-09** 的构建通过了 **33 项测试**，失败、错误和跳过数均为零：其中 30 项为数据库／配置用例，3 项为生成架构的编译用例。生成产物和报告位于被忽略的 `build/` 下。

## 版本与验证边界

未使用商业版 Policy、审计／计算／隐藏／遮蔽／只读列自动化、过程式 DDL 构建器或付费查询转换。`JooqCandidate.readable` 和 MyBatis 的 `readable` 片段均显式实现测试数据的访问条件。带类型的字段无法防止遗漏授权谓词，生成的记录仍含受限列。只有明确选取的 DTO 字段可以离开仓储层。

测试夹具未实现完整策略、OIDC、安全网关注册、签名游标、持久化幂等回执、保留期处理、独立删除抑制或实际转服约束。发件箱检查只证明本地事务和领取行为，不证明外部执行可靠。没有性能排名、生产容量测试、完整的查询计划研究，也没有真实 SSO 或游戏验收。

