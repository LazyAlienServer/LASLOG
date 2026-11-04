# 平台准入与邀请

[W07-P](w07-business-text-retention-contract.md) V36在必需root后保留启动增加独立BUSINESS lane、完成后激活；精确来源待办／共享邀请保护，仅清合资格历史文字摘要，不改成员当前权限或键结果墓碑。普通probe-only默认及独立台账开通恢复义务保留；837本地JVM／SDK／BFF／host验证此边界，非完整生产恢复，下文release为历史。

V35／[W07-O](w07-retention-audit-export-contract.md)扩展启动门槛：验证独立root重放后，按固定截止对账可清共享安全保留，再激活业务；安全依赖保留并聚合可见，不代表全平台或生产恢复放行。平台专属普通CSV／明确状态纳入当前822项／145unit+145browser本地边界，下文更早release为历史。

V34／[W07-N](w07-server-deletion-contract.md)在业务入站激活前要求显式独立台账配置并完成服务器root重放。用户选择现有PG服务的独立备份数据库，不强制第二实例；台账缺失／身份错／落后／前缀不完整阻启动，不能关删除设置绕恢复。普通探针模式无台账依赖。[操作规程](server-deletion-operations.md)；798 JVM／SDK／BFF／host零跳过及141unit+141browser验证本地边界，不证明生产整实例恢复／保留或真实SSO。下文更早release为历史。

当前[W07-L](w07-member-invitation-entitlements-contract.md)（2026-10-20）在[K独立来源模型](w07-multiple-entitlements-contract.md)上实现单人成员邀请可选服务器附加。签发1–10服须原login近期密码／理由确认／检查版本，接收须逐服当前规则明确确认。成员、本人接受、独立MEMBER_INVITATION来源、名额及必需审计通知同事务。验证邀请后仅可按用途读取附加可用服规则，含未入站拟成员，不扩大一般内容／服务器受众。保已是成员不消耗及已兑换历史不复活。V32／`w07-l1`41定义，753后端／SDK／BFF／host零跳过及133unit+132browser通过。下文W05快照边界为历史；游戏／真实SSO／保留仍开。

本地W05-A–H交付invite/host-admin-inbox-access/profile/逐人scopedassignment与原子邀请快照，无seed。[最新H](w05-scoped-invitation-contract.md)记录396项零skip、340PG+6Linux/front52+50；actualowner/serverrules/futurecleanup/Windows-SSO待，W05未整体完。

[C](w05-administrator-governance-contract.md)普通任免/lastusable，[E](w05-access-governance-contract.md)preview暂停恢复降级/现platformcleanup同tx；futureowner精确登记participant/证明complete才角色，registry非absentdomain实现。暂停保identity关系拒protecteduse/恢复不复活ended/再promotion新invite。

[D](w05-notification-contract.md)recent100/read/admin积压含E安全kind，暂停保notice但不可读至恢复。[W07-M](w07-whitelist-reminders-contract.md)新增本人全局普通偏好／当前白名单并集提示，不改入站或安全生命周期通知；通用内容／分页／保留仍开，DELIVEREDinbox非read。

[F](w05-profile-contract.md)/[ADR0027](adr/0027-own-profile-fields-are-laslog-owned.md)本人可选displayName64/bio500codepoint，私有ownAPI/可replaceclear/与SSOusername-sub-authority分开。strongIfMatch/sharedrevision受治理变化冲突，audit无旧新text，无publiclookup/avatar/contact。

[G](w05-visitor-assignment-contract.md)逐principal-capability-scope-expiry独立record/resourceownerdoublegate、member升降保留。[H](w05-scoped-invitation-contract.md)新增`SCOPED_VISITOR`：1–10条sealed不可变capability/resource/绝对期限，普通admin签发须原login近期密码，明确兑换原子建立独立assignment。回放只返回历史不续期、不复活endedgrant；撤销/到期link只阻未来兑换。actualowner当前absent使scoped签发不可用，snapshot/grant metadata非ALLOW；member/basic不附visitorgrant，成员邀请服务器权益仍由未来领域实现。

## 边界

- SSO 负责账号注册、凭据、认证和全局账号生命周期。
- LAS LOG 负责已认证 SSO 主体能否建立 LAS LOG 资料，以及以平台访客还是平台成员身份进入。
- LAS LOG 邀请不会创建、限制或阻止该 SSO 账号在其他第一方服务中的使用。

## 仅邀请进入

- 每个人第一次进入 LAS LOG 都必须使用有效的 LAS LOG 准入邀请。
- 仅有 SSO 账号或身份 token 不会自动创建 LAS LOG 资料、访客关系或成员关系。
- 无 SSO 账号者可从邀请进入 SSO 注册；已有账号者正常登录。认证后都返回 LAS LOG 兑换邀请。
- 兑换访客访问链接时，若没有 LAS LOG 资料则创建持久的 SSO 绑定访客资料，再应用预配置访问权限。
- 已有访客/成员兑换时保留原平台关系，只新增或延长配置的访客访问分配。
- 单人 `MEMBER_INVITATION` 建立平台成员关系；成功准入后日常登录不再需要新邀请。

## 邀请签发规则

- 只有平台管理员可以创建任何 LAS LOG 准入邀请。
- 访客链接可允许一个或多个不同主体兑换；共享链接必须设置有限的最大兑换次数和链接过期时间。
- 同一授权主体对同一访客链接最多成功兑换一次；重复请求返回原结果，不再次延长权限。
- 平台管理员在签发前配置可授予访客的权限和有效期。
- 链接第一次成功兑换后配置冻结；需要不同权限必须新建链接。
- 每次成功兑换生成独立的访客访问分配。最后一个名额并发竞争最多成功一个主体。
- 撤销链接只阻止后续兑换，不撤销已经生成的分配。
- 链接只能新增能力或延长有效期；收回、缩小作用域或缩短到期时间由平台管理员直接执行，不等待用户再次兑换。
- 兑换后平台管理员可逐项调整访客分配；分配可到期或无限期，也可移除而不删除 SSO 账号/ LAS LOG 资料。
- 成员邀请始终单人、单次，不得做共享链接。服务器管理员、项目负责人和项目管理员不能签发平台邀请。

## 链接期限与计数

- 成员邀请和访客链接默认 7 天，最长可配置 30 天。
- 每个访客链接必须有有限兑换上限：单人链接为 1，共享链接为管理员选定的有限数值。
- 链接过期只影响未来兑换，不缩短已生成分配。
- `EXPIRED`、`EXHAUSTED`、`REVOKED` 是终态；之后必须重新签发。
- 兑换名额只有在“资料准入、关系建立（如需）和全部访问分配”作为一个事务成功提交后才消耗。
- 认证失败、资格拒绝、账号状态拒绝或事务失败不消耗名额；并发最后名额最多准入一人。
- 平台暂停、SSO 停用或 SSO deletion-pending 的主体不能兑换。
- 链接终态后仍可查看签发人、不可变配置、成功兑换者、时间和最终状态。

## 定向邀请

- V1 只允许定向到 LAS LOG 已知的授权主体。
- 定向绑定不可变的 SSO `(issuer, sub)`；用户名、显示名、QQ 和 Minecraft UUID 不能作为定向键。
- 其他主体只得到不泄露信息的“目标不匹配”结果且不消耗名额。
- 有 SSO 账号但没有 LAS LOG 资料者使用非定向链接；兑换确认前展示当前 SSO 账号并提供切换账号路径。
- 成员邀请和单人访客链接可定向或非定向；共享访客链接必定非定向。
- LAS LOG 不调用或代理 SSO 的人类管理员用户搜索接口，也不把 LAS LOG 平台管理员提升为 SSO 管理员。
- 若未来要定向到 LAS LOG 未知的 SSO 主体，必须新增最小权限的内部 SSO 查询契约；在契约存在前该能力不可用。

## 平台关系

- 平台访客拥有持久 SSO 绑定的 LAS LOG 资料，但没有平台成员关系。
- 平台成员关系独立于 SSO 状态和各类管理角色。
- 创建项目要求有效平台成员关系；访客、暂停或已结束关系均不符合。
- 授权必须区分匿名用户、已认证访客和平台成员。
- 平台成员、服务器访问、项目成员和管理权限是相互独立的事实，除明确规则外互不推导。
- 有效平台成员可读取普通已发布的平台/服务器内容、作品和可见投票，但不能因此投票、读取项目私有内容、草稿、审计或执行管理操作。
- 服务器资格是成员邀请唯一可附带的普通服务器能力；每台服务器的资格独立，可到期/移除，并要求接受当前服务器规则。
- 附加成员邀请签发须原login15分钟近期密码、必填理由确认及精确已检查server版本。逐服当前规则接受与成员／全部独立来源原子提交；封禁／待审／归档／到期／旧确认／失败使首次兑换整体拒绝且不耗名额。已有访客来源不覆盖不转换，普通接收不加密码；已是成员仍不消耗、不领取附加授予。

## 访客转正式成员

- 只有平台管理员可以向现有访客签发单人、单次成员邀请。
- 访客必须认证并主动兑换；V1 不静默升级。
- 兑换在原主体和原资料上激活平台成员关系，不创建重复资料。
- 原有访客分配独立保留，直到自身到期或被移除；成员资格不自动推导所有服务器/活动能力。
- 成员基线能力（包括创建项目和成员受众内容读取）在兑换后生效。
- 访客链接永远不能升级平台成员；现有成员兑换成员邀请返回“已经是成员”且不消耗邀请。
- 记录并通知签发人、接受主体、时间及前后平台关系。

## 成员移除与责任清理

- 平台管理员可带理由移除平台成员关系；资料不删除，回到平台访客状态。
- 成员专属能力立即结束；独立访客分配继续到自身到期或显式移除。
- 若还要收回访客能力，必须逐项、审计化处理，不能把降级当作隐式副作用。
- 再次成为成员需要接受新的单人成员邀请。
- 单独的平台访问暂停可阻止受保护使用，同时保留 SSO 账号、LAS LOG 资料和业务历史。
- 移除前展示受影响的管理员角色、负责人和成员关系，并要求二次认证确认。
- 不能移除最后一名平台管理员；必须先让另一名管理员生效。
- 该主体持有的其他平台/服务器管理员、项目管理员、普通角色和成员关系随成员关系结束。
- 多负责人项目保留其他负责人；唯一负责人项目归档，等待平台介入。
- 已创作作品和历史共享内容不删除，署名保留为持久访客资料/已删除用户表示。
- 成员持有的白名单资格结束，受影响连接断开，待处理申请关闭且不产生拒绝冷却；之后必须以访客资格重新申请或获授，服务器封禁和历史记录不变。
- 所有关系变更原子提交；失败时仍保持成员状态，避免访客继续持有禁止的管理权限。

## 可授予访客的能力

平台管理员只能从发布时明确标记为“可授予访客”的目录选择，未知键一律不授予。V1 目录为：

`server.content.read`、`project.content.read`、`work.read`、`announcement.read`、`poll.read`、`poll.vote`、`server.access.qualify`。

目录排除项目创建、发布/编辑、平台/服务器/项目管理、签发邀请、白名单审核/管理、封禁/申诉、成员/角色/负责人治理、审计、归档和永久删除等权限。所有访客内容读取还必须满足“内容所有者/管理者开启访客准入 + 平台管理员有匹配有效分配”两侧条件，任一缺失默认拒绝。

## 配置预设

所有访客都有不可配置的自助基线：登录 LAS LOG、编辑自己的资料、查看通知和授权说明、自助管理安全/会话；不包含任何受保护内容。彻底阻止需使用平台访问暂停。

平台管理员可从以下预设开始，再在访客目录内细化作用域和期限：

- `BASIC_VISITOR`：只有访客自助基线。
- `INTERACTIVE_VISITOR`：可参与被允许的投票和活动。
- `SERVER_VISITOR`：仅针对明确选择的服务器获得申请/访问资格。

预设只是创建辅助，不是角色。链接存储不可变能力快照；后续预设变化不影响已存在链接或分配；兑换后的逐项调整都产生明确历史。
