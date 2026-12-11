# 工作空间前端重组

- 日期：2026-11-01。本地前端与BFF导航接线已实现。
- 架构继续采用[ADR-0026](../adr/0026-use-nuxt-static-spa-with-spring-bff.md)。

2026-11-03补充：[网关端点](../minecraft-gateway/gateway-endpoints-contract.md)为原只读网关页面增加网关登记和明确业务绑定；轮换／撤销表单仍未接入。下文UI快照记录2026-11-01原范围。

## 导航与页面归属

视觉参考`front-end/design/官网v2`：淡灰紫网格、白色大圆角卡片、紫色标题／分隔线、底部五项悬浮导航、移动端单列。继续复用已有业务组件与类型化API，不以演示统计、外部登录提供方或假数据填充未实现内容领域。

| 路由 | 当前用途 |
| --- | --- |
| `/`、`/login` | 公共概览与SSO入口 |
| `/workspace` | 本人身份／入站摘要与任务入口 |
| `/activity` | 从工作台「常用入口」查看 Minecraft 活动，不加主导航项；需入站并完成资料初始化，访客不显示排行 |
| `/me/profile`、`/me/access`、`/me/security` | 本人资料；授权／来源解释；当前会话、密码验证与退出 |
| `/onboarding`、`/notifications`、`/setup` | 接受邀请；本人通知／提醒偏好；主机确认初始化／恢复 |
| `/servers`、`/servers/<UUID>` | 明确读取参与者列表，查看所选规则／本人申请、续期、权益与申诉 |
| `/server-rules` | 用原引用检查不再出现在列表中的服务器本人历史 |
| `/manage/servers` | 作用域内服务器管理，分配置／管理员、申请审核、权益／冷却、封禁／申诉、生命周期 |
| `/admin/invitations`、`/admin/members`、`/admin/administrators`、`/admin/visitor-access` | 当前平台治理流程 |
| `/admin/audit`、`/admin/operations`、`/admin/gateways` | 审计／保留导出；通知／对账／执行汇总；网关登记列表与执行检查 |

网关签发、轮换、撤销和范围编辑表单尚未接入网关页面；已有后端API，本轮只增加只读界面。项目、作品、公告、投票和附件仍是独立待实现业务模块。

## 授权与交互

`SessionBoundary` 区分匿名与依赖失败；`EntryAccess` 读取真实入站状态，区分未入站、非管理员和未知。身份 Token 中的 `businessPermissions`、导航、服务器卡片及前端中间件均不授业务权限。作用域内的服务器管理员以实际受管服务器接口的响应为准，而不是以平台管理员界面是否可见为准。后端逐操作核查当前身份、作用域、版本、理由、确认、密码及审计要求。

打开页面不自动兑换邀请、接受规则、申请访问、标记通知已读或重放命令。选定参与服务器后，只有确切UUID出现在当前可参与列表中才读取规则；本人历史仍可明确用原引用查询。管理分区切换会卸载原操作控件并清除其确认；切换服务器清除版本检查与草稿。封禁／生命周期提交后，执行引用独立保留，编辑表单失效不应隐藏执行检查；`202 / ENFORCEMENT_PENDING`不等玩家已断开。

## 回跳与浏览器表单

前端`navigation.ts`与后端`BrowserReturnPaths`仅允许明确本地页面。登录另允许规范`/servers/<UUID>`及历史`/server-rules`；密码返回使用17项固定页面集合，参与详情／历史规则统一返回`/servers`。query、fragment、凭据、API命令、外部URL及重复`returnTo`被拒绝或归入前端安全默认，不通过重新认证运输业务操作体。

V44仅扩展`local_password_reauthentication_return_path_check`，V1–V43不改，已有事务、login、state digest及时间不变。真实PostgreSQL升级测试从V43已有BOUND事务开始，迁移后逐项比较整行，并测试可接受／必须拒绝的返回路径。

普通HTML在Nuxt meta和本地HTTPS edge均使用`strict-origin-when-cross-origin`；`/minecraft-confirm`保留`no-referrer`，challenge fragment读入内存后清地址。客户端导航返回普通页面时恢复策略。BFF协议响应继续使用自身no-referrer。精确Origin与CSRF不放宽，字面`Origin: null`仍拒绝。

本地edge先将API／OIDC与`/logged-out`转发Spring，再执行SPA fallback；无扩展名参与详情可读取`200.html`，缺失资产404。该工具仅用于回环集成，不是生产部署配置。

## 实际验证

已执行验证与局限见[阶段实现记录](../implementation/web-security/history-through-v70.md)。此节保留标题供已引用的历史资料定位。

## 剩余真人验收

用户此前已报告真实登录成功。本轮不宣称重新完成真人登录→SSO重新输入密码→返回→已认证退出／back-channel验收；需用户在HTTPS入口输入本人凭据。主机保护的首位管理员初始化及Minecraft／provider／生产验收仍归原契约。本轮未seed业务权限、修改SSO、commit或部署生产。
