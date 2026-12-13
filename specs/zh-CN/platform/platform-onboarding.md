# 平台准入与邀请

[使用邀请](../../../docs/zh-CN/getting-started/join-laslog.md) · [邀请接口与时序](entry-invitation-contract.md) · [资料与人员目录](people-directory-and-handle-contract.md) · [权限矩阵](permission-matrix.md)

## 边界

SSO 负责注册、凭据、认证及全局账号生命周期。LASLOG 决定本地关系、人员就绪、资源访问和治理权限。LASLOG 的邀请不创建 SSO 账号，也不限制账号在其他服务中的使用。

| 问题 | 看什么 | 不能推断什么 |
| --- | --- | --- |
| 当前是谁？ | 已验证的发行方和主体，对应本地 `principalId` | 登录成功不等于已入站 |
| 是否加入社区？ | `GET /api/v1/entry-state` 的 `relationship`：`UNENTERED`、`VISITOR`、`MEMBER` | 成员关系不等于项目成员、服务器资格或治理角色 |
| 是否已就绪？ | `initialization.state` 和 `missing` | 待初始化不撤销关系或既有授权，也不是账号冻结 |
| 现在可以操作吗？ | 资源所属服务在操作时核对当前证据、范围和限制 | 目录标签、邀请回执或权限解释不能替代决定 |

## 仅邀请进入

普通用户第一次入站须登录并明确兑换有效邀请。无 SSO 账号时先在身份服务完成注册，再回到 LASLOG 检查账号和邀请。认证回调、查看状态或检查邀请不创建关系。首位管理员及受限恢复采用独立的[主机确认流程](host-recovery-contract.md)，不依赖普通邀请或已完成的人员初始化。

- `BASIC_VISITOR` 只建立访客自助基线。`SCOPED_VISITOR` 可附带[限定范围的分配](scoped-invitation-contract.md)。两者都不会将访客升级为成员或将成员降为访客。
- `MEMBER_INVITATION` 是单人、单次成员邀请，仅可另附[服务器权益](../servers/member-invitation-entitlements-contract.md)。已是成员时接受另一份可用成员邀请，不耗名额，也不领取其中的权益。
- 阻止受保护使用须按[访问治理](access-governance-contract.md)暂停。终止单一来源、降级或退出登录不等于暂停。

## 邀请签发规则

只有已完成本人初始化、具备当前 `platform.invitation.manage` 的普通平台管理员可以签发。服务器管理员、项目负责人、项目管理员或恢复管理员不能仅凭该身份签发。配置创建时封存；需要改变内容时签发新邀请。管理端的修改、缩短和撤销既有分配走[独立访客授权](visitor-assignment-contract.md)，不依赖再次兑换。

## 链接期限与计数

- 默认有效期 7 天，最长 30 天。单人和定向邀请仅有 1 个名额，共享访客邀请必须设置有限容量。每个主体对同一邀请至多成功兑换一次，最后一个名额竞争最多一人成功。
- 明确拒绝、账号状态不允许、平台暂停、必要条件未满足或事务回滚都不消耗名额。成功兑换将关系、唯一回执、名额、必要审计及通知意图和当次权益或待激活记录一起提交。通知意图不等于已送达或已读，见[通知](notification-contract.md)和[提醒偏好](../servers/whitelist-reminders-contract.md)。
- 过期、耗尽或已撤销的链接不能用于新兑换。自然到期和耗尽不取消已接受的待激活组，明确撤销可以关闭待激活组。已授予来源由所属服务独立管理，不因链接失效而自动撤回。重复兑换不续期、不恢复后来取消的资格。

## 定向邀请

只可定向到已知 LASLOG 主体。提交 `targetPrincipalId`，依据不可变身份绑定判断是否匹配，不能用昵称、`@handle`、SSO 用户名、QQ 或 Minecraft UUID 定向。目标不符不消耗名额，也不泄露目标信息。未知主体使用非定向邀请，共享邀请不得定向。LASLOG 不代理 SSO 管理员用户搜索。

## 平台关系

访客和成员均有持久的本地资料。首次设置 `handle` 是普通业务就绪的必要条件，成员还须有有效 QQ，访客自愿填写。昵称可重复、可清空，展示回退到 `@handle`；简介和头像选填。**邀请兑换不接受 `qq`**，缺项走[本人资料初始化](profile-contract.md)。中断后继续补齐即可，不再次消费邀请。

未就绪者仍可按原有条件完成本人资料、通知、安全与必要的退出操作。普通治理不豁免初始化；最后一名可用管理员的保护仍独立判定。合资格的已初始化成员可在社区目录查找成员或访客；访客不能直读他人社区资料或头像。仅正常、已初始化的正式成员目标在合资格成员读取的单人详情中披露 QQ。详见[披露规则](profile-contract.md#谁可以看什么)。

创建项目须具备有效成员关系并满足创建条件。普通已发布内容的成员受众资格不自动授予投票、项目私有内容、草稿、审计、管理或游戏访问权。

## 访客转正式成员

必须由本人登录后主动兑换成员邀请。升级沿用原主体、资料、已有昵称和 `handle`，不重置冷却，不改写既有业务归属或独立访客分配。缺少成员必填项时先补齐；资料已就绪且符合条件时即可使用成员能力。附带服务器权益的接收须逐服确认当前规则，已就绪者整组授予，待初始化者先保存待激活记录。名额只消费一次，详细条件见[兑换与激活](entry-invitation-contract.md#兑换与激活)。

## 成员移除与责任清理

- 平台管理员移除成员前核对目标、受影响的角色与关系，按[访问治理](access-governance-contract.md)完成理由、确认和近期密码验证。不得移除[最后一名可用平台管理员](administrator-governance-contract.md)。
- 降级后保留访客资料、当前及历史站内名、本人 QQ 和独立访客分配。成员专属能力结束，重新加入须接受新成员邀请。暂停则保留关系，恢复访问不复活已结束的授权。
- 按所属领域清理平台、服务器、项目角色和成员关系。多负责人项目保留其他负责人，唯一负责人项目归档并等待治理。保留作品及历史归属，可信终态按各领域规则抑制和擦除。
- 结束依赖成员身份的白名单来源，关闭相应申请且不产生拒绝冷却，不删除封禁与历史。对剩余[独立来源](../servers/multiple-entitlements-contract.md)重新判断。关系变更、必要清理与执行意图原子提交，失败回滚；游戏端是否已执行另查[执行回执](../minecraft-gateway/gateway-execution-command-contract.md)。

## 可授予访客的能力

平台管理员只能从发布时明确标记为“可授予访客”的目录选择，未知键一律不授予。V1 目录为：

`server.content.read`、`project.content.read`、`work.read`、`announcement.read`、`poll.read`、`poll.vote`、`server.access.qualify`。

目录排除项目创建、发布/编辑、平台/服务器/项目管理、签发邀请、白名单审核/管理、封禁/申诉、成员/角色/负责人治理、审计、归档和永久删除等权限。所有访客内容读取还必须满足“内容所有者/管理者开启访客准入 + 平台管理员有匹配有效分配”两侧条件，任一缺失默认拒绝。

## 配置预设

`BASIC_VISITOR` 只有自助基线。交互或服务器访问预设（`INTERACTIVE_VISITOR`、`SERVER_VISITOR`）描述配置意图，不是可直接提交的邀请类型、角色或独立许可。实际附加权限按 `SCOPED_VISITOR` 的不可变快照处理，资源侧也必须允许。`server.access.qualify` 不等于白名单或游戏准入。

## 开放业务前

运维人员须按[恢复规程](../../../docs/zh-CN/operations/recovery.md)准备独立删除台账并完成[抑制重放](../servers/server-deletion-contract.md)，按[共享保留](retention-audit-export-contract.md)和[业务文字保留](business-text-retention-contract.md)核对启动条件。仅探针可用不是业务放行。历史版本与测试边界见[实现记录](../implementation/platform/history-through-v70.md)。
