# ADR 中文索引

最新：[0038自动发现网关端点并绑定业务服务器](0038-discover-gateway-endpoints-and-bind-business-servers.md)，用户2026-11-03要求VC清单自动上报，业务服明确绑定连接端点，移除插件UUID映射；凭据及逐玩家当前准入不变。

最新：[0037失联保既有游戏连接](0037-preserve-established-gameplay-during-laslog-outages.md)，用户2026-10-29选择“仅阻止新入服和转服”；无失联期间有限物理撤权时限，pending不是成功。关闭恢复实现及四场景见[W09-H](../minecraft-gateway/native-closure-recovery-contract.md)。

最新接受决定：[0036持久网关执行指令](0036-deliver-game-reductions-through-durable-gateway-commands.md)／[英文](../../adr/0036-deliver-game-reductions-through-durable-gateway-commands.md)。2026-10-29 W09-F本地验证见[执行契约](../minecraft-gateway/gateway-execution-command-contract.md)；送达不是物理ACK，未执行仍pending，不放宽ADR-0006。

根目录 [`docs/adr/`](../../adr/) 保存完整 ADR 原文。本页给出中文摘要；实现或评审时仍应打开对应英文 ADR，并以最新已确认决策为准。

| 编号 | 中文主题 | 摘要 |
| --- | --- | --- |
| 0001 | 项目与服务器边界 | V1 不建立项目-受管服务器关系；未来接入也不能让一方越权治理另一方。 |
| 0002 | 账号生命周期 | SSO 权威负责全局状态；LAS LOG 保留业务关系，按停用、删除待定和永久删除分别处理。 |
| 0003 | 作品生命周期 | 个人/项目作品分开归属；发布后修订不可变，归档与永久删除分离。 |
| 0004 | 跨域集成边界 | 只通过 OIDC、受控服务 API 和专用服务主体集成，不读写 SSO 数据库；V1 不做游戏服务器项目集成。 |
| 0005 | 受控委派 | 采用受发布分类限制的单一项目管理员角色；负责人权限不随意委派，角色可选到期。 |
| 0006 | 项目负责人共识 | 多名平等负责人；新增负责人须全体同意；唯一负责人丢失则归档等待平台处理。 |
| 0007 | 归档与删除 | 归档只读可恢复；独立已发布作品删除等待 7 天，项目/服务器等待 30 天。 |
| 0008 | 备份恢复与删除抑制 | 删除台账独立于备份；恢复先重放删除抑制和保留规则，避免旧备份复活数据。 |
| 0009 | 审计与敏感证据 | 审计追加不可改；普通、网络、受保护选票和安全事件采用分层可见性/保留。 |
| 0010 | 版本与维护 | 采用协调 SemVer；不兼容变更进入受控部分维护，不可逆迁移后向前修复。 |
| 0011 | 平台邀请与成员关系 | 首次进入必须平台管理员签发邀请；访客和成员关系独立，成员升级需要本人接受。 |
| 0012 | Minecraft 身份 | SSO 负责身份，LAS LOG 负责 UUID 绑定、白名单和访问判定；离线已按 ADR-0019 改为持久绑定并逐次网页确认。 |
| 0013 | 服务器管理员 | 每台服务器一个固定作用域管理员角色，不可委派；可管理日常服务器业务但不能管生命周期/凭据。 |
| 0014 | 白名单主体 | 白名单申请绑定 SSO 账号而不是 UUID；正版与离线身份分别按其验证和绑定规则关联，访客资格是独立前置门槛。 |
| 0015 | 投票契约 | 投票打开后问题、选项、受众和资格规则冻结；读取、投票、隐私和结果显示分开设计。 |
| 0016 | 删除级联 | 删除根统一控制后代清理；共享项目内容保留已删除主体的最小署名，个人作品随主体删除。 |
| 0017 | 访客内容访问 | 访客能力只能来自明确目录和资源作用域，不能由宽泛角色或内容可见性自动推导。 |
| 0018 | 访客双重授权 | 访客受保护内容读取必须同时通过“内容所有者/管理者准入”和“平台管理员匹配分配”两侧门槛，任一缺失默认拒绝。 |
| 0019 | [离线绑定与逐次认证](0019-bind-offline-identities-and-authenticate-every-connection.md) | 沿用标准离线 UUID，首次网页确认独占绑定；每次连接由当前绑定者确认，主动解绑或 SSO 永久删除后均保留存档并允许他人重新绑定后接手角色，不转移 LAS LOG 账号权限。 |

## 新增路由决策

- [ADR-0020：按名字的兼容路径](0020-use-one-authentication-route-per-name.md)：无客户端 UUID 时使用持久名字路由、5 分钟窗口和大小写共享键；受 ADR-0021 范围修订。
- [ADR-0021：客户端 UUID 优先](0021-prefer-client-uuid-routing-with-name-fallback.md)：有 UUID 时先与官方资料比较，再执行对应认证；仅缺失时按名字兼容。状态写入隔离为建议，实际版本待验证。

## D0 工程提案

- [ADR-0022：独立分模块后端](0022-build-laslog-v1-as-an-independent-modular-backend.md)：新建/backup 归档/无旧数据迁移已确认，Java 21/Boot 4.1/Gradle/PostgreSQL/Flyway 基础已有；公共规范、starter 交付和业务接入仍未完成。

## 认证因素决策

- [ADR-0023：V1 无 MFA](0023-use-password-reauthentication-without-mfa-in-v1.md)：用户已确认不要求第二因素，既有二次认证改为近期 SSO 密码；初始化/恢复仍主机确认，权限/审计不变，证据和期限接入待 D1 实现。
- 2026-10-12：[W04-B](../web-security/password-evidence-contract.md)本地发起login/严格签名auth_time/900秒/refresh负例/终止已验，实际SSO/TLS/W05主机恢复仍待验；不增加MFA或授予。
- [ADR-0024：初期业务重启后重新登录](0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)：结束旧本地浏览器登录/近期证据，重新顶层 SSO；可靠安全作业、SSO 持久会话和业务权限分别保留。

## 持久化工程决策

- [ADR-0025：普通 MyBatis](0025-use-plain-mybatis-for-domain-persistence.md)：用户已选新领域默认；显式SQL/ResultMap/TypeHandler、Spring事务、无二级cache、STATEMENT本地cache，真实PG验证，D1-A JDBC可保留；不采用Plus/jOOQ生产依赖。

## 同步规则

- [ADR-0035：已确认连接直接准入](0035-use-confirmed-connections-for-direct-minecraft-admission.md)：用户取消独立Join Pass，确认连接为后端离线会话，保逐新连接owner确认及逐目标当前授权；V40／W09-D本地已验，正向物理commit／撤权仍门槛。
- [ADR-0034：按分支隔离绑定路由写入](0034-isolate-minecraft-binding-route-writes-by-login-branch.md)：UUID_HINT不写兼容route-window，legacy缺路由须当前owner明确确认，不选择窗口开重开政策。

- [ADR-0033：LASLOG自管网关单凭据](0033-use-laslog-managed-single-gateway-credentials.md)：用户选独立随机service key、更换立即停旧；平台近期密码管理、scope-current-generation事务核验，V37／W09-A本地已验，不等游戏准入。

- [ADR-0032：已结束业务文字保留两年](0032-retain-ended-business-text-for-two-years.md)：精确来源待办／跨服邀请保护，逻辑过期及不可逆仅文字擦除，保决定事实；V36／W07-P本地已验。

- [ADR-0031：固定共享保留与普通日志导出](0031-use-fixed-shared-retention-and-bounded-audit-export.md)：用户选已投递通知／终态历史90天、安全依赖保护，改做普通CSV导出而非手动延长；V35／W07-O本地已验。

- [ADR-0030：台账库与业务恢复分离](0030-separate-server-suppression-database-from-business-restores.md)：复用PG实例但独立库／权限／备份恢复，业务入站启动重放；hold保原截止，保护操作免额外密码，V34／W07-N本地已验。

- [ADR-0029：按当前支持并集提醒](0029-remind-current-whitelist-support-union.md)：用户选择汇总30／7／1天、全局普通静音、只补当前最近阶段，安全生命周期不可静音；V33／W07-M本地已验。

- [ADR-0028：独立白名单权益来源](0028-preserve-independent-whitelist-entitlement-sources.md)：用户选择同服多来源并存、当前支持取并集，来源结束可回退到其他有效来源；投影可重建且不替代实时限制，V31／W07-K本地实现。

- [ADR-0027：本人展示字段归 LASLOG](0027-own-profile-fields-are-laslog-owned.md)：用户选择可选显示名64码点/纯文本简介500码点；本人读取编辑、SSO身份权限独立、强版本/隐私审计，W05-F本地已验。

- [ADR-0026：Nuxt静态SPA与Spring BFF](0026-use-nuxt-static-spa-with-spring-bff.md)：用户选文件路由/会话中间件，本地已验，BFF保管Token/CSRF/授权；client/origin和W04认证待完。

- 本索引是阅读辅助，不复制 ADR 的完整正文。
- 任何权限键、状态、等待期或边界变化，必须同时更新对应英文 ADR、英文领域文档和本目录中文对应文档。
- 未写入英文源文档或未获确认的提议，不应被视为 V1 已定案。
