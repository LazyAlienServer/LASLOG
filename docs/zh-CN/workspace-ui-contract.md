# 工作空间前端重组

- 日期：2026-11-01。本地前端与BFF导航接线已实现。
- [English](../workspace-ui-contract.md)。架构继续采用[ADR-0026](adr/0026-use-nuxt-static-spa-with-spring-bff.md)。

2026-11-03补充：[网关端点](gateway-endpoints-contract.md)为原只读网关页面增加网关登记和明确业务绑定；轮换／撤销表单仍未接入。下文UI快照记录2026-11-01原范围。

## 导航与页面归属

视觉参考`front-end/design/官网v2`：淡灰紫网格、白色大圆角卡片、紫色标题／分隔线、底部五项悬浮导航、移动端单列。继续复用已有业务组件与类型化API，不以演示统计、外部登录提供方或假数据填充未实现内容领域。

| 路由 | 当前用途 |
| --- | --- |
| `/`、`/login` | 公共概览与SSO入口 |
| `/workspace` | 本人身份／入站摘要与任务入口 |
| `/me/profile`、`/me/access`、`/me/security` | 本人资料；授权／来源解释；当前会话、密码验证与退出 |
| `/onboarding`、`/notifications`、`/setup` | 接受邀请；本人通知／提醒偏好；主机确认初始化／恢复 |
| `/servers`、`/servers/<UUID>` | 明确读取参与者列表，查看所选规则／本人申请、续期、权益与申诉 |
| `/server-rules` | 用原引用检查不再出现在列表中的服务器本人历史 |
| `/manage/servers` | 作用域内服务器管理，分配置／管理员、申请审核、权益／冷却、封禁／申诉、生命周期 |
| `/admin/invitations`、`/admin/members`、`/admin/administrators`、`/admin/visitor-access` | 当前平台治理流程 |
| `/admin/audit`、`/admin/operations`、`/admin/gateways` | 审计／保留导出；通知／对账／执行汇总；网关登记列表与执行检查 |

网关签发、轮换、撤销和范围编辑表单尚未接入网关页面；已有后端API，本轮只增加只读界面。项目、作品、公告、投票和附件仍是独立待实现业务模块。

## 授权与交互

`SessionBoundary`区分匿名与依赖失败；`EntryAccess`读取真实入站状态，区分未入站、非管理员和未知。身份Token中的`businessPermissions`、导航、服务器卡片及前端中间件均不授业务权限。固定服务器管理员依据真实受管列表使用作用域管理，不从平台管理员展示推断。后端逐操作身份、作用域、版本、理由、确认、密码及审计检查继续生效。

打开页面不自动兑换邀请、接受规则、申请访问、标记通知已读或重放命令。选定参与服务器后，只有确切UUID出现在当前可参与列表中才读取规则；本人历史仍可明确用原引用查询。管理分区切换会卸载原操作控件并清除其确认；切换服务器清除版本检查与草稿。封禁／生命周期提交后，执行引用独立保留，编辑表单失效不应隐藏执行检查；`202 / ENFORCEMENT_PENDING`不等玩家已断开。

## 回跳与浏览器表单

前端`navigation.ts`与后端`BrowserReturnPaths`仅允许明确本地页面。登录另允许规范`/servers/<UUID>`及历史`/server-rules`；密码返回使用17项固定页面集合，参与详情／历史规则统一返回`/servers`。query、fragment、凭据、API命令、外部URL及重复`returnTo`被拒绝或归入前端安全默认，不通过重新认证运输业务操作体。

V44仅扩展`local_password_reauthentication_return_path_check`，V1–V43不改，已有事务、login、state digest及时间不变。真实PostgreSQL升级测试从V43已有BOUND事务开始，迁移后逐项比较整行，并测试可接受／必须拒绝的返回路径。

普通HTML在Nuxt meta和本地HTTPS edge均使用`strict-origin-when-cross-origin`；`/minecraft-confirm`保留`no-referrer`，challenge fragment读入内存后清地址。客户端导航返回普通页面时恢复策略。BFF协议响应继续使用自身no-referrer。精确Origin与CSRF不放宽，字面`Origin: null`仍拒绝。

本地edge先将API／OIDC与`/logged-out`转发Spring，再执行SPA fallback；无扩展名参与详情可读取`200.html`，缺失资产404。该工具仅用于回环集成，不是生产部署配置。

## 实际验证

- 兼容Node24.15.0／Yarn4.12.0：ESLint、Stylelint、typecheck、静态生成通过；166项单测及完整167项Chromium浏览器／HTTP测试通过。不改项目重试、超时和默认worker；最终外参`--workers=2`。
- 覆盖导航、入站／管理员边界、动态参与服务器、确认不可继承、新规则重置同意、网关文本转义、对账未知、命令与执行状态分开及原业务回归。
- 已看桌面1440、手机375与横屏812截图；24px大文本、reduced-motion、skip link、键盘／原生控件无横向溢出检查通过。截图在已忽略`front-end/test-results/`。
- 普通后端完整build共683项，零失败／跳过；聚焦密码保管／返回路径15项包含在683内。BFF runtime32项、另一次selected entry BFF104项通过，零失败／error／跳过。使用真实隔离PostgreSQL及签名OIDC fixture，不冒充真人SSO密码。
- 固定外部SDK的opt-in BFF JAR构建通过；已重启本地BFF／HTTPS edge，Flyway日志确认V43→V44成功，保留私有key／配置。BFF重启后已有浏览器登录需重新认证。
- `node tools/gateway/check-local-workspace.mjs`在真实HTTPS3443且不拦截响应下通过：顶层reauthenticate401、普通logout303、global logout401均携带正确HTTPS Origin；缺资产404、动态SPA fallback、fragment清除、no-referrer及返回普通策略、null-Origin403均通过。匿名401符合预期，不证明已认证密码流程完成。

首轮完整UI有三项可复现回归：两项fixture仍期待旧工作台操作后卸载，但同时返回未变化管理员权；另有封禁执行状态只在生命周期区显示。fixture现模拟真实操作后权限变化并断言页面被收回；执行检查保持独立显示。一次dev页面启动超时在聚焦27及最终167中未复现。首次后端完整命令在容器／连接池关闭阶段超过runner时限，延长runner时限后完整683通过，不改产品／测试超时。已有关闭连接警告及Nuxt Windows cache-driver警告保留为观察。

## 剩余真人验收

用户此前已报告真实登录成功。本轮不宣称重新完成真人登录→SSO重新输入密码→返回→已认证退出／back-channel验收；需用户在HTTPS入口输入本人凭据。主机保护的首位管理员初始化及Minecraft／provider／生产验收仍归原契约。本轮未seed业务权限、修改SSO、commit或部署生产。
