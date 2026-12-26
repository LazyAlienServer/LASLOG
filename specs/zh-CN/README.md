# LASLOG 契约规范

[使用指南](../../docs/zh-CN/README.md) · [当前源码的社区入口](../../docs/zh-CN/community-workspace.md)

这里描述各领域的业务、授权和工程契约，不是安装手册。部署请查[对应版本说明](../../docs/README.md)；已发布版本与本地候选见[版本记录](../../CHANGELOG.md)。路由与规范均不代表部署或生产验收。

- [HTTP 契约与路由](api/README.md)
- [架构和组件边界](engineering/v1-technical-implementation.md)与 [V1 范围](engineering/v1-scope.md)
- [领域边界与实测](engineering/backend-boundaries.md) · [社区重建依赖与验收计划](engineering/community-delivery.md)（非发布清单）
- [架构决策（ADR）](adr/README.md)
- [实现与验证记录](implementation/README.md)（非规范）

## 平台

| 契约 | 职责 |
| --- | --- |
| [平台准入与基础邀请](platform/entry-invitation-contract.md) | 平台准入与显式兑换邀请 |
| [限定范围邀请](platform/scoped-invitation-contract.md) | 密封的限域访客邀请及兑换 |
| [档案、头像与成员联系方式](platform/profile-contract.md) | LASLOG 持有的档案字段及展示边界 |
| [人员身份、目录与资料披露](platform/people-directory-and-handle-contract.md) · [后端设计](platform/people-backend-design.md) | 必要 `@handle`、统一初始化、三类查询与披露边界 |
| [平台管理员治理](platform/administrator-governance-contract.md) | 常规平台管理员任命与撤销 |
| [主机恢复](platform/host-recovery-contract.md) | 主机确认的初始化与受限恢复 |
| [平台访问治理](platform/access-governance-contract.md) | 平台暂停、成员移除与责任清理 |
| [访客授权指派](platform/visitor-assignment-contract.md) | 面向访客的直接限域授权 |
| [授权目录](platform/authorization-catalog-contract.md) | 共享能力判断与权限解释 |
| [站内通知](platform/notification-contract.md) | 收件箱、发件箱与投递边界 |
| [保留与审计导出](platform/retention-audit-export-contract.md) | 共享保留及有界的常规审计导出 |
| [业务文本保留](platform/business-text-retention-contract.md) | 业务自由文本到期，不抹除决策 |
| [权限矩阵](platform/permission-matrix.md) | 能力来源、作用域与角色边界 |
| [平台准入](platform/platform-onboarding.md) | 成员关系、准入和邀请规则 |

## Web 安全

当前候选用 `laslog.sso` 配置浏览器登录；独立会话的两项期限和撤销同步设置见[配置参考](../../docs/zh-CN/operations/configuration.md#浏览器入口与身份服务)及[部署、迁移和恢复指南](../../docs/zh-CN/operations/independent-browser-sessions.md)。配置迁移不改变下列授权与安全契约。

| 契约 | 职责 |
| --- | --- |
| [安全状态](web-security/security-state-contract.md) | 本地浏览器会话与令牌保管 |
| [前端基础](web-security/frontend-foundation-contract.md) | 静态前端、代理接入与注册约束 |
| [BFF 运行时](web-security/bff-runtime-contract.md) | BFF 分发、配置、路由、CSRF 和后台作业 |
| [独立浏览器会话](web-security/independent-browser-session-contract.md) | 活动、双截止、状态撤销与业务权限边界 |
| [密码证据](web-security/password-evidence-contract.md) | 绑定发起登录的近期密码证据 |
| [SSO 安全屏障](web-security/sso-security-fence-contract.md) | 状态观察、失效和登录／回调屏障 |
| [SSO 对账](web-security/sso-reconciliation-contract.md) | 有界查询调度与非活跃主体对账 |
| [登录与加入社区](web-security/identity-onboarding-contract.md) | 身份、账号资格、成员关系和业务权限的检查顺序 |
| [工作区界面](web-security/workspace-ui-contract.md) | 导航、页面职责和浏览器交互 |

## 受管服务器

| 契约 | 职责 |
| --- | --- |
| [服务器管理](servers/server-management-contract.md) | 受管服务器配置及固定的管理员作用域 |
| [规则确认](servers/rules-acceptance-contract.md) | 参与者预览与本人确认特定版本规则 |
| [访客资格](servers/visitor-qualification-contract.md) | 独立于内容访问及入服的服务器资格 |
| [白名单申请](servers/whitelist-application-contract.md) | 成员首次申请、受理与撤回 |
| [白名单审核](servers/whitelist-review-contract.md) | 成员申请审核及产生的权益 |
| [权益治理](servers/entitlement-governance-contract.md) | 直接授予、管理移除及本人放弃 |
| [延期与冷却](servers/extension-cooldown-contract.md) | 权益延期与精确结束冷却 |
| [续期](servers/renewal-contract.md) | 申请续期既有权益 |
| [多权益来源](servers/multiple-entitlements-contract.md) | 独立来源与推导出的有效支持 |
| [附带权益的成员邀请](servers/member-invitation-entitlements-contract.md) | 可密封附加服务器权益的成员邀请 |
| [白名单提醒](servers/whitelist-reminders-contract.md) | 按有效支持并集提醒及本人偏好 |
| [封禁与申诉](servers/ban-appeal-contract.md) | 服务器封禁及被封禁本人申诉 |
| [服务器归档](servers/server-archive-contract.md) | 归档、恢复及不复活边界 |
| [服务器删除](servers/server-deletion-contract.md) | 不可逆删除与独立抑制 |
| [白名单管理](servers/whitelist-management.md) | 白名单申请、权益与访问限制 |

## Minecraft 网关

| 契约 | 职责 |
| --- | --- |
| [插件配置入口](minecraft-gateway/configured-plugin-entry-contract.md) | LASVCPlugin 入口、分发与 provider 边界 |
| [网关服务凭据](minecraft-gateway/gateway-service-credentials-contract.md) | 网关身份、单凭据及目标作用域 |
| [登录尝试与连接](minecraft-gateway/login-attempt-connection-contract.md) | Native 结果及待确认连接登记 |
| [Minecraft 浏览器确认](minecraft-gateway/minecraft-browser-confirmation-contract.md) | 精确身份确认及浏览器／native 流程 |
| [直接入服](minecraft-gateway/direct-minecraft-admission-contract.md) | 基于已确认连接、按当前政策判断入服 |
| [网关执行命令](minecraft-gateway/gateway-execution-command-contract.md) | 向精确的 native owner 持久投递执行命令 |
| [游戏权限收缩报告](minecraft-gateway/game-reduction-reporting-contract.md) | 汇报不同权限收缩来源的执行状态 |
| [Native 关闭恢复](minecraft-gateway/native-closure-recovery-contract.md) | 实际观测到的 native 关闭证据及恢复 |
| [自然到期](minecraft-gateway/natural-expiry-contract.md) | 定时处理在线游玩支持自然到期 |
| [结束本人连接](minecraft-gateway/own-minecraft-connection-end-contract.md) | 本人精确结束自己的单个连接 |
| [平台侧结束连接](minecraft-gateway/platform-connection-end-contract.md) | 按平台权限跨网关检查并精确结束连接 |
| [服管侧结束连接](minecraft-gateway/scoped-connection-end-contract.md) | 按当前服务器作用域有条件地精确结束连接 |
| [旧式路由治理](minecraft-gateway/legacy-route-governance-contract.md) | 平台清除（CLEAR）和显式切换（SWITCH）共享旧式路由 |
| [旧式路由重试窗口](minecraft-gateway/legacy-retry-window-contract.md) | 由权威失败结果开启临时 OFFLINE 重试 |
| [OFFLINE 身份释放](minecraft-gateway/offline-identity-release-contract.md) | 确认存档交接后由确切所有者释放 |
| [PREMIUM 身份释放](minecraft-gateway/premium-identity-release-contract.md) | 当前所有者精确解绑所查验的 PREMIUM 代次 |
| [网关端点发现与绑定](minecraft-gateway/gateway-endpoints-contract.md) | 端点清单、业务绑定和准入边界 |
| [Minecraft 身份与访问](minecraft-gateway/identity-and-minecraft-access.md) | 游戏认证、身份绑定和访问规则 |
| [登录协调器](minecraft-gateway/minecraft-login-coordinator-contract.md) | 登录生命周期、等待和目标准入 |
| [网络来源](minecraft-gateway/minecraft-network-source-contract.md) | 来源可信度与受限披露 |
| [人员连接查询](minecraft-gateway/human-connections-contract.md) | 本人及服管的连接历史和授权用途主体选择 |
| [在线人数与观测时长](minecraft-gateway/activity-contract.md) | 上报、查询资格、断档和留存 |

## 协作

| 契约 | 职责 |
| --- | --- |
| [公告管理](collaboration/announcement-management.md) | 受众、发布、更正和确认 |
| [投票管理](collaboration/poll-management.md) | 资格、投票、结果和选票隐私 |
| [项目治理](collaboration/project-management.md) | 成员、负责人和项目生命周期 |
| [项目可见性](collaboration/project-visibility.md) | 当前受众与限定范围披露 |
| [作品管理](collaboration/work-management.md) | 归属、附件、署名和生命周期 |

## 工程与运维规则

代码目录、格式和测试入口见[开发指南](../../docs/zh-CN/development/README.md)。

| 契约 | 职责 |
| --- | --- |
| [数据生命周期与发布规则](engineering/operations-and-data-lifecycle.md) | 保留、删除抑制、恢复和协调发布要求 |
| [持久化规范](engineering/persistence-contract.md) | 数据归属、事务及迁移约束 |
