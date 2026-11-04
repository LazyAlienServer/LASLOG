# 服务器删除台账开通与隔离恢复

运行时后续[W07-P](w07-business-text-retention-contract.md)，V36／w07-p1：root重放后、激活前对账可清共享安全及BUSINESS保留，旧业务备份也要清已知到期文字，保最小决定及他服有效邀请归因。下文独立最新台账／整实例／当前SSO安全投影放行仍必需，837本地绿测试／进度或CSV不证明生产恢复；开通仍在业务Flyway之外。

- 适用[W07-N](w07-server-deletion-contract.md)，V34／`w07-n1`／45定义。
- [English](../server-deletion-operations.md)
- 以下为操作员规程，不会自动执行部署命令。本地验收只用隔离PostgreSQL18.4库／角色。

[W07-O](w07-retention-audit-export-contract.md) V35在root后、业务激活前执行可清共享审计信箱／旧代次终态历史对账；当前代次恢复及未完成工作继续保护，已完成且过期的详细删除审计不为永久引用而重建。822 JVM／SDK／BFF／host及145unit+145browser验证此范围。下文其他owner保留、当前SSO安全投影、最新台账整实例放行证据仍须完成；导出或绿色聚合进度不是恢复放行。

## 复用现有PostgreSQL服务，一次开通

使用独立数据库、不可登录的schema owner和最小权限runtime登录。密码沿既有外部秘密管理开通，应用不持owner／超级用户凭据。下述名称描述职责，不是本机默认值。

1. 基础设施操作员在业务库之外创建台账库／角色，配置独立备份／WAL连续性和恢复责任，将它排除在普通业务恢复／重置任务之外。
2. 外部生成固定台账UUID并与独立恢复配置保存。以台账schema owner连接台账库，用psql变量`ledger_id`和`ledger_role`显式执行[`tools/deletion-ledger/schema.sql`](../../tools/deletion-ledger/schema.sql)。这是一次性初始化，不是重置或业务迁移；不能新建空台账绕过恢复失败。
3. 脚本仅向runtime授schema USAGE、表SELECT和`append_server` EXECUTE，不授UPDATE／DELETE／直接INSERT／改head。备份使用owner／操作员角色，不扩大runtime权限。
4. 将[`config/server-deletion.yml.example`](../../back-end/laslog-server/config/server-deletion.yml.example)合并到已审BFF／onboarding配置。外配`LASLOG_SUPPRESSION_LEDGER_ID`、`LASLOG_SUPPRESSION_DB_URL`、`LASLOG_SUPPRESSION_DB_USER`、`LASLOG_SUPPRESSION_DB_PASSWORD`、`LASLOG_SUPPRESSION_TIMEOUT_SECONDS`；超时1–30秒，连接／读取／查询等待有界。独立池最多一个连接，不替换Spring业务DataSource。
5. 业务库不能兼任台账，UUID不符、台账落后于本地checkpoint、序号前缀不完整或重放失败均拒绝启动。V34业务入站即使没有待删任务也须配置并重放；普通探针模式无此依赖。

## 正常操作与失败

先归档，REQUEST才开始绝对30天。CANCEL／HOLD保护数据不额外要求密码；REQUEST／UNHOLD须原login最近15分钟SSO密码。全部仍须当前平台权限／理由确认／精确root及请求版本。超期UNHOLD后可能立即由系统执行，无人工立即执行接口。

独立scheduler每tick处理1–10个root：平台gate内提交EXECUTING、释放业务锁、独立台账追加验证、再原子清理已交后代和记录墓碑／必需生命周期intent。重试复用execution／audit标识；台账／未知owner／清理失败保持普通root视图被抑制，修复实际依赖后等待后续有界tick。不能删台账、重开请求、禁触发器或补空台账修复。安全运行警告不含token／理由／内容，SQL／领域失败仍默认拒绝。

## 恢复业务备份

1. 保持恢复应用／网络隔离，只恢复业务备份到恢复库，不覆盖最新独立台账。整实例恢复先取得最新独立保留台账，并以外部备份／WAL证据核验UUID、连续性和新鲜度。
2. 使用兼容V34或后续应用及已审外配身份／台账配置。启动按100条分页重放完整固定前缀（本地上限100000 root），旧业务快照早于真实删除也清理root。墓碑状态优先于旧取消请求；取消历史自身不被复活或改为新请求。
3. 检查被删服务器ID／内容／权益不存在，墓碑匹配独立root，其他资料／服务器保留；复用被删ID被拒。未知manifest owner／root不一致会阻止重放和启动，不暴露半恢复数据。
4. 再完成独立要求的保留对账、当前SSO／epoch／key／安全状态检查、旧login失效和投影重建，才开放普通流量。本轮提供服务器root抑制，不是全平台保留／恢复放行或物理游戏ACK。
5. 记录备份标识、台账UUID／head及独立验证的新鲜度、操作员、隔离结果和遗留缺陷，不复制秘密。本地用真实pg_dump／独立库恢复，并对保留较早取消请求的快照重放后来的真实删除；未恢复生产实例或证明部署RPO／RTO。

若业务和台账一起回滚，二者相互一致仍不足以证明最新。恢复独立台账／WAL证据并核验前保持隔离，绿色健康检查不能替代该证据。

## Gateway执行恢复边界——2026-10-29

现有独立删除台账只覆盖删除抑制root，不能证明旧业务快照恢复后的gateway credential／scope、白名单／ban事实、execution-version floor、pending指令或已接受physical closure仍是最新。W09-H插件journal可恢复已知且已捕获的关闭信号，不是这些后端事实的完整独立副本。

用户要求插件不新增独立外部依赖：Velocity仍仅使用LASLOG HTTP API及自身本地journal。建议中的独立后端存储gateway在线checkpoint扩展未选择、未实现。本澄清不新增runtime／数据库开通或自动恢复放行。

Gateway恢复因此仍遵循既有隔离恢复规程：操作员核实所选备份及独立保留的WAL／恢复点，检查相关后续限制／安全变更存在，或先解决已知缺口，再恢复新入服／转服流量。已知较旧的恢复点不会因内部execution表相互一致就变最新；没有独立验证最新性，恢复后的gateway路径就尚未通过恢复放行验证。不从本规程推断新增插件连接、自动checkpoint对账、自动重建权限或物理ACK。
