# LASLOG 架构决策记录

架构决策沿用原编号。协议和当前业务行为见[所属领域规范](../README.md)，验证范围见[实现与验证记录](../implementation/README.md)。各 ADR 中的阶段证据不代表生产放行；后续已确认决定可修订原决定。

## 平台治理、访问与恢复

- [ADR-0001：使用有限委派管理权限](0001-use-limited-delegation-for-administrative-authority.md)
- [ADR-0002：协调不兼容组件升级](0002-coordinate-incompatible-component-upgrades.md)
- [ADR-0003：平台管理员继承全部业务权限](0003-platform-administrators-inherit-all-business-authority.md)
- [ADR-0004：项目先归档再永久删除](0004-archive-projects-before-permanent-deletion.md)
- [ADR-0005：通过恢复演练验证备份](0005-verify-backups-through-recovery-exercises.md)
- [ADR-0006：报告成功前先应用权限收紧](0006-apply-authorization-reductions-before-success.md)
- [ADR-0007：不把业务授权放入 SSO 令牌](0007-keep-business-authorization-out-of-sso-tokens.md)
- [ADR-0008：由资源所属服务最终授权](0008-enforce-authorization-at-resource-owning-services.md)
- [ADR-0009：合并角色授予，独立评估业务限制](0009-combine-role-grants-and-evaluate-business-restrictions-separately.md)
- [ADR-0010：使用稳定的人类主体和专用服务主体](0010-use-stable-human-and-dedicated-service-principals.md)
- [ADR-0011：由 LASLOG 持有 Minecraft 绑定和白名单](0011-own-minecraft-identity-links-and-whitelists-in-las-log.md)
- [ADR-0012：使用最小来源信号审计 Minecraft 访问](0012-audit-minecraft-access-with-minimal-source-signals.md)
- [ADR-0013：限制审计可见性并禁止用户冒用](0013-limit-audit-visibility-and-prohibit-user-impersonation.md)
- [ADR-0014：使用受约束的恢复管理员](0014-use-a-constrained-recovery-administrator.md)
- [ADR-0015：约束 SSO 生命周期传播并终结已删除主体](0015-bound-sso-lifecycle-propagation-and-terminalize-deleted-principals.md)
- [ADR-0016：受管服务器先归档再永久删除](0016-archive-managed-servers-before-permanent-deletion.md)
- [ADR-0017：要求 LASLOG 邀请但不限制 SSO 注册](0017-require-las-log-invitations-without-restricting-sso-registration.md)
- [ADR-0018：访客内容读取要求双侧授权](0018-require-two-sided-visitor-content-authorization.md)
- [ADR-0019：绑定离线身份并对每次连接重新认证](0019-bind-offline-identities-and-authenticate-every-connection.md)

## 新增路由决策

- [ADR-0020：按名字的兼容路径](0020-use-one-authentication-route-per-name.md)：无客户端 UUID 时使用持久名字路由、5 分钟窗口和大小写共享键；受 ADR-0021 范围修订。
- [ADR-0021：客户端 UUID 优先](0021-prefer-client-uuid-routing-with-name-fallback.md)：有 UUID 时先与官方资料比较，再执行对应认证；仅缺失时按名字兼容。状态写入隔离已由 ADR-0034 接受，实际版本仍须验证。

## D0 工程提案

- [ADR-0022：独立分模块后端](0022-build-laslog-v1-as-an-independent-modular-backend.md)：新建、备份归档、不迁移旧业务数据；本地基础和启动器交付已有验证，生产依赖供应与完整接入另行验收。

## 认证因素决策

- [ADR-0023：V1 无 MFA](0023-use-password-reauthentication-without-mfa-in-v1.md)：用户已确认不要求第二因素，既有二次认证改为近期 SSO 密码；初始化/恢复仍主机确认，权限/审计不变，证据和期限接入待 D1 实现。
- 2026-10-12：[W04-B](../web-security/password-evidence-contract.md)本地发起login/严格签名auth_time/900秒/refresh负例/终止已验，实际SSO/TLS/W05主机恢复仍待验；不增加MFA或授予。
- [ADR-0024：初期业务重启后重新登录](0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)：结束旧本地浏览器登录/近期证据，重新顶层 SSO；可靠安全作业、SSO 持久会话和业务权限分别保留。

## 持久化工程决策

- [ADR-0025：普通 MyBatis](0025-use-plain-mybatis-for-domain-persistence.md)：用户已选新领域默认；显式SQL/ResultMap/TypeHandler、Spring事务、无二级cache、STATEMENT本地cache，真实PG验证，D1-A JDBC可保留；不采用Plus/jOOQ生产依赖。

## 浏览器架构、业务留存与网关

- [ADR-0039：人员身份初始化、目录查询与本地资料披露](0039-laslog-people-directory-handles-and-local-profile-disclosure.md)：必要 `@handle`、统一初始化门禁、三类查询、分轨 QQ 披露及双规格头像。
- [ADR-0038：发现网关端点并绑定业务服务器](0038-discover-gateway-endpoints-and-bind-business-servers.md)：自动上报 Velocity 端点并显式绑定业务服务器，替代插件端手工业务 UUID 映射。
- [ADR-0037：LASLOG 失联时保留既有游戏连接](0037-preserve-established-gameplay-during-laslog-outages.md)：拒绝依赖当前权限的新入服和转服；待执行不等于成功，失联期间不承诺有限的物理撤权时限。
- [ADR-0036：通过持久网关指令执行游戏权限收紧](0036-deliver-game-reductions-through-durable-gateway-commands.md)：网关长轮询领取并执行确切归属的命令，送达本身不是执行回执，不放宽 ADR-0006。

- [ADR-0035：已确认连接直接准入](0035-use-confirmed-connections-for-direct-minecraft-admission.md)：用户取消独立Join Pass，确认连接为后端离线会话，保逐新连接owner确认及逐目标当前授权；V40／W09-D本地已验，正向物理commit／撤权仍门槛。
- [ADR-0034：按分支隔离绑定路由写入](0034-isolate-minecraft-binding-route-writes-by-login-branch.md)：UUID_HINT不写兼容route-window，legacy缺路由须当前owner明确确认，不选择窗口开重开政策。

- [ADR-0033：LASLOG自管网关单凭据](0033-use-laslog-managed-single-gateway-credentials.md)：用户选独立随机service key、更换立即停旧；平台近期密码管理、scope-current-generation事务核验，V37／W09-A本地已验，不等游戏准入。

- [ADR-0032：已结束业务文字保留两年](0032-retain-ended-business-text-for-two-years.md)：精确来源待办／跨服邀请保护，逻辑过期及不可逆仅文字擦除，保决定事实；V36／W07-P本地已验。

- [ADR-0031：固定共享保留与普通日志导出](0031-use-fixed-shared-retention-and-bounded-audit-export.md)：用户选已投递通知／终态历史90天、安全依赖保护，改做普通CSV导出而非手动延长；V35／W07-O本地已验。

- [ADR-0030：台账库与业务恢复分离](0030-separate-server-suppression-database-from-business-restores.md)：复用 PostgreSQL 实例但分离数据库、权限和备份恢复；启动时重放删除根。暂缓不改原期限；仅 REQUEST／UNHOLD 需要近期密码。

- [ADR-0029：按当前支持并集提醒](0029-remind-current-whitelist-support-union.md)：用户选择汇总30／7／1天、全局普通静音、只补当前最近阶段，安全生命周期不可静音；V33／W07-M本地已验。

- [ADR-0028：独立白名单权益来源](0028-preserve-independent-whitelist-entitlement-sources.md)：用户选择同服多来源并存、当前支持取并集，来源结束可回退到其他有效来源；投影可重建且不替代实时限制，V31／W07-K本地实现。

- [ADR-0027：本人展示字段归 LASLOG](0027-own-profile-fields-are-laslog-owned.md)：用户选择可选显示名64码点/纯文本简介500码点；本人读取编辑、SSO身份权限独立、强版本/隐私审计，W05-F本地已验。

- [ADR-0026：Nuxt静态SPA与Spring BFF](0026-use-nuxt-static-spa-with-spring-bff.md)：用户选文件路由/会话中间件，本地已验，BFF保管Token/CSRF/授权；client/origin和W04认证待完。

- 本索引是阅读辅助，不复制 ADR 的完整正文。
- 权限键、状态、等待期或边界发生变化时，同步更新相应架构决策和所属领域规范。未获确认的提议不是 V1 已定行为。
