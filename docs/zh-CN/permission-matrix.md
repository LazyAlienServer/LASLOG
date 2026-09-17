# LAS LOG V1 权限矩阵

## 判定模型

每次受保护操作都根据“授权主体、动作、权威目标资源、权威作用域、当前限制”重新判定。角色、成员关系、负责人关系或访客分配只提供候选权限，不能绕过 SSO/平台状态、暂停、封禁、生命周期、到期或删除等待期。默认拒绝；作用域必须由资源所属服务从权威数据推导，不能信任客户端传入。

权限键只代表一个稳定业务能力，不代表某个资源实例。

## 权限来源

- `BASELINE`：所有可使用 LAS LOG 的已准入主体都有的自助能力，不能逐项授予/撤销；完全阻止使用应使用平台访问暂停。
- `MEMBERSHIP`：由有效平台成员关系产生，不是可分配角色。
- `SYSTEM_ROLE`：发布受控的系统角色。V1 只有平台管理员和按服务器固定的服务器管理员。
- `SCOPED_ASSIGNMENT`：限定在一台服务器或一个项目的角色分配。
- `VISITOR_ASSIGNMENT`：明确允许授予访客、带资源作用域和可选到期时间的分配。
- `SERVICE_ASSIGNMENT`：给指定非人类服务主体的集成权限。

## 平台与自助

| 权限键 | 来源 | 访客 | 成员 | 平台管理员 | 边界 |
| --- | --- | ---: | ---: | ---: | --- |
| `profile.self.read/update` | BASELINE | 是 | 是 | 是 | 只读/改自己的 LAS LOG 资料 |
| `notification.self.read` | BASELINE | 是 | 是 | 是 | 查看、确认自己的通知 |
| `session.self.manage` | BASELINE | 是 | 是 | 是 | 管理自己的 LAS LOG 会话和 Minecraft 连接，不管理 SSO 会话 |
| `authorization.self.explain` | BASELINE | 是 | 是 | 是 | 解释自己的有效判定，不泄露受限证据 |
| `platform.content.read` | MEMBERSHIP | 否 | 是 | 是 | 普通已发布平台/服务器成员受众内容；永不授予访客 |
| `project.create` | MEMBERSHIP | 否 | 是 | 是 | 需有效成员且未被禁止创建项目 |
| `platform.invitation.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 创建、查看、撤销访客链接和成员邀请 |
| `platform.visitor_access.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 建立、延长、缩短、移除访客分配 |
| `platform.membership.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 成员准入/移除；升级仍要本人接受邀请 |
| `platform.access_suspension.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 带理由、通知、审计地暂停/恢复平台访问 |
| `platform.administrator.manage` | SYSTEM_ROLE | 否 | 否 | 是 | 管理平台管理员且至少保留一名可用管理员 |
| `platform.audit.read/export` | SYSTEM_ROLE | 否 | 否 | 是 | 查看/导出平台审计；导出需二次认证 |
| `platform.authorization.explain` | SYSTEM_ROLE | 否 | 否 | 是 | 解释他人的 LAS LOG 判定，不冒用其会话 |

V1 不设置独立的邀请管理员、成员管理员或审计管理员。平台管理员继承服务器和项目业务权限，但日常介入仍须遵守理由、通知、二次认证和审计要求。Recovery Administrator 是短期主机授权，不属于本矩阵，也不能继承平台业务权力。

## 服务器生命周期（仅平台管理员）

| 权限键 | 作用 |
| --- | --- |
| `server.create` | 创建受管服务器及初始配置 |
| `server.lifecycle.archive/restore` | 归档/恢复；恢复后申请入口仍为 `PAUSED` |
| `server.deletion.request/cancel/hold` | 发起、取消或挂起 30 天删除等待期 |
| `server.administrator.manage` | 任命、到期或撤销指定服务器的固定服务器管理员 |
| `server.credential.rotate` | 轮换该服务器网关服务凭据 |

删除等待期结束由受控保留流程执行，不设置人工“立即执行删除”权限。

## 服务器管理员（每台服务器固定作用域）

服务器管理员可管理本服务器的普通资料、规则、资源、申请入口、白名单申请/授予/延长/移除、服务器封禁/申诉、连接、公告和投票：

`server.profile.update`、`server.rules.manage`、`server.resources.manage`、`server.application_intake.manage`、`server.whitelist_application.review`、`server.whitelist_entitlement.grant/extend/remove`、`server.ban.manage`、`server.ban_appeal.review`、`server.session.read/end`、`server.audit.read`、`server.announcement.manage`、`server.poll.manage`。

他们不能创建/归档/删除服务器、任命管理员、轮换网关凭据或管理项目。可自审/自授予自己的白名单，但必须标记自审并审计；不能对自己施加/解除封禁或审核自己的封禁申诉，需另一名服务器管理员或平台管理员。服务器归档后普通写操作停止，恢复不会自动开放申请入口。

## 服务器参与者自助

| 权限键 | 成员 | 访客 | 备注 |
| --- | ---: | ---: | --- |
| `minecraft.identity_link.self.manage` | 是 | 是 | 完成/解除自己的正版 UUID 绑定 |
| `server.relationship.self.read` | 是 | 是 | 查看自己的申请、资格、冷却、封禁、申诉及公开结果 |
| `server.whitelist.apply/renew` | 是 | 需 `server.access.qualify` | 还需入口开放、接受规则、无封禁/冷却 |
| `server.whitelist.surrender` | 是 | 是 | 只交回自己的资格 |
| `server.ban_appeal.submit` | 是 | 是 | 只申诉自己的有效封禁 |
| `server.offline_join_pass.issue` | 有资格 | 需资格+白名单 | 只签发当前连接短期通行证，不新增资格 |

访客白名单资格只有在至少一个匹配的 `server.access.qualify` 有效时才有效；服务器管理员只能处理已合资格的白名单业务，不能扩大访客外层范围。

## Minecraft 网关服务权限

每台网关是仅限自己服务器的 `SERVICE_ASSIGNMENT`：

`minecraft.binding_challenge.create`（创建绑定挑战）、`minecraft.access.evaluate`（请求服务器+UUID+连接的权威判定）、`minecraft.connection.report`（报告连接生命周期和最小来源信号）、`minecraft.disconnect.execute`（执行属于自己的断开指令）。服务凭据不与人类账号共享。

## 项目成员与治理

| 权限键 | 负责人 | 项目管理员 | 普通成员/角色 | 平台管理员 |
| --- | --- | --- | --- | --- |
| `project.member.manage` | 是 | 仅被委派时 | 否 | 介入 |
| `project.member_invitation.respond` | 否 | 否 | 受邀者本人 | 否 |
| `project.membership.leave` | 是（受负责人规则约束） | 是 | 是 | 介入 |
| `project.profile.update` | 是 | 仅被委派时 | 否 | 介入 |
| `project.role_assignment.manage` | 是 | 仅被委派时 | 否 | 介入 |
| `project.role_definition.manage` | 是 | 否 | 否 | 介入 |
| `project.administrator.manage` | 是 | 否 | 否 | 介入 |
| `project.owner.manage` | 所有负责人一致同意 | 否 | 否 | 仅强制介入 |
| `project.visibility.manage` | 是 | 否 | 否 | 介入 |
| `project.visitor_admission.manage` | 是 | 否 | 否 | 介入 |
| `project.lifecycle.archive/restore` | 是 | 否 | 否 | 介入 |
| `project.deletion.request/cancel` | 是 | 否 | 否 | 代表负责人介入 |
| `project.deletion.hold`、`project.suspension.manage` | 否 | 否 | 否 | 是 |

项目负责人自动拥有项目内全部权限；管理员角色只能从发布时允许委派的能力中选择。普通角色可被标记为管理员可分配，但项目管理员不能给自己加角色、任命同级、创建新管理员层级、转移负责人或越出项目作用域。所有角色分配可选到期，负责人不会自动到期。V1 无项目-服务器关联权限。

## 作品能力

### 个人作品

个人作品权限来自当前主体所有权，不可委派：`personal.work.create`（有效成员）、`edit`、`publish`、`archive`、`visibility.manage`、`visitor_admission.manage`、`attribution.manage`、`draft.delete`、`deletion.request/cancel`。从未发布的草稿可直接删除；已发布过的作品删除走 7 天请求等待期，平台管理员可 hold。

### 项目作品

项目负责人可管理全部项目作品；普通成员/项目管理员只有在项目配置或角色被授予时才能创建、编辑、发布、归档、署名和删除未发布草稿。已发布过作品的删除请求/取消仅负责人或平台介入可用，不能委派。

### 读取

- `platform.content.read`：成员读取已发布的 `MEMBER_VISIBLE` 个人作品。
- `work.read`：访客分配 + 作品所有者开启访客准入，只读一个已发布个人作品。
- `project.content.read`：访客分配 + 项目访客准入，只读一个项目中的合资格已发布内容。

读取不产生编辑、发布、署名、归档或删除权；作者/贡献者署名也不产生额外读取或管理权。项目归档/暂停覆盖后代作品操作。

## 公告能力

- `platform.announcement.manage`：平台管理员管理平台公告。
- `server.announcement.manage`：该服务器服务器管理员或平台管理员管理服务器公告。
- `project.announcement.manage`：项目负责人，或被配置委派的项目管理员管理项目公告；普通角色不能获得。
- 成员通过 `platform.content.read` 读取普通平台/服务器公告；访客必须同时有 `announcement.read`（单条公告）或 `project.content.read`（项目公告）和对应公告/项目的访客受众准入。

公告管理不授予服务器资格、投票或其他作用域权限；失去管理角色立即失权，创建者没有永久覆盖权。草稿、撤回版本和历史修订需相应审计/安全调查权限才能查看。

## 投票能力

- `platform.poll.manage`：平台管理员。
- `server.poll.manage`：目标服务器服务器管理员或平台管理员。
- `project.poll.manage`：项目负责人，或配置委派的项目管理员。
- 成员投票资格分别来自平台成员、服务器有效资格或项目成员；管理员身份本身不产生投票资格。
- 访客读取需要 `poll.read` + 投票访客准入；访客投票还需 `poll.vote` 且仍满足投票契约，`poll.vote` 不包含读取权。
- 管理员遵守与普通参与者相同的结果显示时间，不能预览隐藏结果；受保护选票详情只能通过平台安全调查、二次认证、理由和不可变审计访问。
- 决策投票通过只记录治理结论，不自动授予角色、白名单、封禁、归档、删除或结束会话。

## 访客能力目录与双重门槛

| 权限键 | 作用域 | 内容/资格侧门槛 |
| --- | --- | --- |
| `server.content.read` | 一台服务器 | 该条公告/投票受众包含访客 |
| `project.content.read` | 一个项目 | 负责人打开项目访客准入；公告/投票还需自身受众包含访客 |
| `work.read` | 一件个人作品 | 作品所有者打开访客准入 |
| `announcement.read` | 一条公告 | 公告管理者把访客加入受众 |
| `poll.read` | 一项投票 | 已发布投票的冻结受众包含访客 |
| `poll.vote` | 一项投票 | 冻结投票契约允许访客投票，且另有读取权 |
| `server.access.qualify` | 一台服务器 | 这是访问资格门槛，不是内容准入 |

`platform.content.read` 永远不在访客链接/分配中。访客读取每次都同时检查“匹配有效分配”和“内容所有者/管理者开启准入”；任一缺失、到期、缩短、移除或关闭都立即拒绝。`poll.vote` 不包含 `poll.read`，`server.content.read` 不包含 `server.access.qualify`，资格也不包含白名单。

## 审计、删除与恢复

- `audit.self.read`：只能看已向自己披露且脱敏的记录。
- `server.audit.read`：服务器管理员限本服务器；平台管理员可跨服务器。
- `project.audit.read`：项目负责人和平台管理员；项目管理员无通用审计，只看自己管理资源历史和操作回执。
- `platform.audit.read/export`：仅平台管理员；导出需二次认证并审计查询、理由、范围和结果。
- `platform.security_investigation.read`：平台管理员临时读取明确授权的完整 IP、他人受保护选票关联或受限撤回内容。
- `server/project/work.deletion.hold`：平台管理员对相应删除根设置/解除理由化 hold。
- Recovery Administrator 只能执行受限主机恢复动作，不能读取普通业务或导出审计。

## 跨域强制规则

审计对人类管理员只追加不可改；任何主体不得冒用用户会话。平台管理员继承不绕过 SSO 拒绝、主体永久删除、平台暂停、服务器封禁、访客双门槛、投票隐私或删除等待期。权限减少必须在成功响应前生效；依赖服务故障不产生新权限，缓存过期且无法确认时受保护操作 fail closed；已建立 Minecraft 连接遵循其独立可用性规则。每个服务主体独立、限作用域、可撤销，不得获得人类管理员角色。

