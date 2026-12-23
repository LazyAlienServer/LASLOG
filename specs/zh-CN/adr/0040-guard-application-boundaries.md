# ADR-0040：在现有模块化单体内限制业务依赖方向

- 状态：按本轮重构要求执行，继承 [0022](0022-build-laslog-v1-as-an-independent-modular-backend.md)、[0025](0025-use-plain-mybatis-for-domain-persistence.md) 和 [0008](0008-enforce-authorization-at-resource-owning-services.md)。

## 背景

Gradle 模块边界不能阻止 core 内不同业务包互相使用持久化行，也不能阻止浏览器控制器直接处理事务。一次性拆包会同时改变大量受保护用例，很难隔离回归。

## 决定与影响

按[数据所有权和用例](../engineering/backend-boundaries.md)增量拆分。先冻结既有编译依赖，删除一个历史例外就同步收紧基线。用例负责权限复核、事务和锁序；读取可以有独立投影，写入保留原子性。已有架构不是空白，也不等于已经完成重构。保留同一部署单元与既有 Gradle 模块，不引入消息中间件、跨服务事务或统一仓储层。

字节码检查不能证明权限、锁序或 SQL 效率；评审仍需实际事务路径、并发回归和前后测量。[English](../../backend-boundaries.md)
