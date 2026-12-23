# 架构决策记录

按问题查找决定及其理由。编号保留原始顺序，不代表优先级。产品现在如何工作见[领域规范](../README.md)，过去验证了什么见[历史记录](../implementation/README.md)。

## 平台治理、访问与恢复

- [0001 限制管理权限委派](0001-use-limited-delegation-for-administrative-authority.md) · [0003 平台管理员继承业务权限](0003-platform-administrators-inherit-all-business-authority.md)
- [0007 不把业务授权放进 SSO 令牌](0007-keep-business-authorization-out-of-sso-tokens.md) · [0008 资源所属服务做最终授权](0008-enforce-authorization-at-resource-owning-services.md)
- [0009 分开判断角色授予和业务限制](0009-combine-role-grants-and-evaluate-business-restrictions-separately.md) · [0010 稳定的人类主体与专用服务主体](0010-use-stable-human-and-dedicated-service-principals.md)
- [0013 审计可见性和禁止冒用](0013-limit-audit-visibility-and-prohibit-user-impersonation.md) · [0014 受限恢复管理员](0014-use-a-constrained-recovery-administrator.md)
- [0015 账号状态传播和永久删除](0015-bound-sso-lifecycle-propagation-and-terminalize-deleted-principals.md) · [0017 社区邀请不限制 SSO 注册](0017-require-las-log-invitations-without-restricting-sso-registration.md)
- [0018 访客读取需要双侧授权](0018-require-two-sided-visitor-content-authorization.md) · [0027 本人展示字段由 LASLOG 管理](0027-own-profile-fields-are-laslog-owned.md)
- [0039 人员身份初始化、目录和资料披露](0039-laslog-people-directory-handles-and-local-profile-disclosure.md)

## 浏览器登录与工程结构

- [0040 业务依赖方向与增量收紧](0040-guard-application-boundaries.md)

- [0002 协调不兼容组件升级](0002-coordinate-incompatible-component-upgrades.md) · [0022 独立的分模块后端](0022-build-laslog-v1-as-an-independent-modular-backend.md)
- [0023 近期密码验证，不要求 MFA](0023-use-password-reauthentication-without-mfa-in-v1.md) · [0024 重启后重新登录](0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)
- [0025 使用原生 MyBatis](0025-use-plain-mybatis-for-domain-persistence.md) · [0026 Nuxt 静态站点与 Spring BFF](0026-use-nuxt-static-spa-with-spring-bff.md)

## 生命周期与数据恢复

- [0004 项目归档和永久删除](0004-archive-projects-before-permanent-deletion.md) · [0016 服务器归档和永久删除](0016-archive-managed-servers-before-permanent-deletion.md)
- [0005 恢复演练](0005-verify-backups-through-recovery-exercises.md) · [0030 删除台账与业务恢复分离](0030-separate-server-suppression-database-from-business-restores.md)
- [0031 历史保留和有界审计导出](0031-use-fixed-shared-retention-and-bounded-audit-export.md) · [0032 已结束的业务文字保留两年](0032-retain-ended-business-text-for-two-years.md)

## Minecraft 准入、路由与网关

- [0006 收紧权限后才能报告成功](0006-apply-authorization-reductions-before-success.md) · [0036 持久网关指令](0036-deliver-game-reductions-through-durable-gateway-commands.md) · [0037 失联时保留已有游戏连接](0037-preserve-established-gameplay-during-laslog-outages.md)
- [0011 身份绑定和白名单归属](0011-own-minecraft-identity-links-and-whitelists-in-las-log.md) · [0012 最小来源信号](0012-audit-minecraft-access-with-minimal-source-signals.md) · [0019 离线身份逐连接认证](0019-bind-offline-identities-and-authenticate-every-connection.md)
- [0020 缺少 UUID 时按名字路由](0020-use-one-authentication-route-per-name.md) · [0021 优先使用 UUID 提示](0021-prefer-client-uuid-routing-with-name-fallback.md) · [0034 按登录分支隔离路由写入](0034-isolate-minecraft-binding-route-writes-by-login-branch.md)
- [0028 独立的白名单权益来源](0028-preserve-independent-whitelist-entitlement-sources.md) · [0029 按当前有效支持合并提醒](0029-remind-current-whitelist-support-union.md)
- [0033 网关凭据](0033-use-laslog-managed-single-gateway-credentials.md) · [0035 已确认连接直接准入](0035-use-confirmed-connections-for-direct-minecraft-admission.md) · [0038 发现端点并绑定业务服务器](0038-discover-gateway-endpoints-and-bind-business-servers.md)
