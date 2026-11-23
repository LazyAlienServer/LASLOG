# 使用有限委派管理权限

> 对应英文 ADR：[`0001-use-limited-delegation-for-administrative-authority.md`](../../adr/0001-use-limited-delegation-for-administrative-authority.md)

## 决策

平台和服务器管理采用有限委派：平台管理员独占这些管理员角色的授予/撤销；服务器管理员只在被分配的服务器内处理业务，不能再授予管理员权限。项目是自治例外，可定义项目内角色，但不能获得平台、服务器或其他项目权限。

## 关键后果

- 每台服务器使用一个固定作用域、可多人持有但不可委派的服务器管理员角色。
- 服务器管理员可管理日常内容和玩家业务，但不能创建／归档／删除服务器、轮换网关凭据或任命管理员；白名单自审批准／自授予仅按已确认理由＋selfreviewaudit例外，自己ban／punishment／banappeal仍须另一scopeadmin或platformadmin处理。
- 项目使用两级受控委派：负责人配置一个项目管理员角色，普通项目角色另行定义；不允许额外管理员层级、同级任命或自我提权。
- 项目负责人可多人平等存在，新增负责人需全体一致同意；项目创建者自动成为首名负责人。
- 角色分配要求有效成员关系；普通成员退出/移除立即结束依赖角色，负责人变更遵循负责人不变量。
- 平台管理员保留跨项目继承权限，但日常代行属于平台项目干预，必须有理由、通知和审计。

## 本地服务器实现证据——2026-10-14

[W07-H](../servers/ban-appeal-contract.md)对实际scope／平台继承落实独立selfban/appeal冲突：任何人不能create-lift-review针对本人的ban；封禁管理员不删除其role，由另一eligibleadmin处理。施加他人ban者可审该人申诉；create currentScope/reason-version-confirm无额外pwd，lift/ACCEPT另须原login近期pwd，无委派或fixtureauthority。

[W07-E](../servers/entitlement-governance-contract.md)落实已确认exactscope自授例外，immutable actualgrantor/reason/selfgrant及独立member权益，不创建adminrole/delegation。adminremove须reason/精确version/原login近期pwd；仅holder可surrender本人权益。独立selfban/appeal冲突规则不变。

[W07-D](../servers/whitelist-review-contract.md)落实scope memberreview及已确认selfapprove例外，须reason及不可变自审证据；其他selfconflict不变。approve创建独立account-server权益，非platform/serverrole或gameadmission。

[W07-A](../servers/server-management-contract.md)为真实持久服务器实现固定不可委派role。仅currentordinaryplatformadmin任命knowneligiblemember或撤角色，原login近期pwd/reason-confirm/IfMatch；effectivemember Server Administrator仅编辑自身server profile/rules/HTTPS，普通编辑无额外近期密码要求。暂停覆盖storedrole，demotion原子结束，expired-ended须新记录。切片未实现玩家业务、project委派、网关凭据或server lifecycle。
