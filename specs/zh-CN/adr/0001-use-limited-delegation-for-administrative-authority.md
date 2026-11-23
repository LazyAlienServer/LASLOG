# 使用有限委派管理权限


## 决策

平台和服务器管理采用有限委派：平台管理员独占这些管理员角色的授予/撤销；服务器管理员只在被分配的服务器内处理业务，不能再授予管理员权限。项目是自治例外，可定义项目内角色，但不能获得平台、服务器或其他项目权限。

集中管理会把服务器和项目的所有日常工作都交给平台管理员；完全委派则引入递归授予和撤销继承，使授权和审计过于复杂。因此项目自定义角色及其分配与平台定义的系统角色、管理员任命分开。

## 关键后果

- 每台服务器使用一个固定作用域、可多人持有但不可委派的服务器管理员角色。
- 服务器管理员可编辑本服说明、规则、公告及其他日常业务内容，但不能更改审计证据，也不能创建、归档或永久删除服务器、轮换服务凭据、任命管理员或跨范围行使权限。只有符合[白名单管理](../servers/whitelist-management.md)和[权限矩阵](../platform/permission-matrix.md)中明确理由及自审审计的例外，才可批准本人申请或直接授予本人白名单权益；本人封禁、处罚和封禁申诉须由另一名具备该范围权限的管理员或平台管理员处理。
- V1 不建立项目与服务器的关联。若未来增加关联，仍须保持项目自治；服务器权限不能代替独立项目权限来编辑、归档、删除或治理项目。
- 每个项目只有一个由负责人配置、可由多人持有的项目管理员角色；可定义多个普通角色，但不设额外管理层级。负责人只能从系统划定的可委派项目管理权限中配置管理员角色；负责人资格、角色定义、管理员任免、归档及永久删除不得委派给该角色。
- 项目管理员只管理获准的普通成员及负责人明确标注可委派的普通角色分配；不能任免同级、移除负责人、转移归属、授予仅负责人可授的角色或给自己授予角色，也不能执行其他负责人保留操作或提权。所有项目角色和项目自有权限都不得越出本项目范围。
- 角色分配要求有效成员关系，移除普通成员立即撤销其所有依赖角色。项目管理员及普通角色分配可设到期时间；在未到期前可延长期限并记录授权变更审计，过期后重新授予必须新建记录，不改写旧记录。
- 项目可有多名同等权限的负责人，负责人资格不自动到期。创建者自动成为首名负责人，无须重复任命为项目管理员。新增负责人须现任全体一致同意；负责人可自愿离开，强制移除仅由平台管理员在重新认证后干预，并记录理由和完整审计。常规变更必须保留至少一位负责人；唯一负责人账号被 SSO 永久删除时，归档项目，直至平台管理员任命新负责人或按独立流程永久删除项目。
- 任何活跃 SSO 主体均无须审批或预先分配角色即可创建项目，服务器封禁不影响此资格。创建项目的滥用由单独的创建暂停处理，不通过停用账号或变更无关角色处理。仅平台管理员可施加或解除暂停，须有理由、通知本人并审计；可设期限或无限期，不影响现有项目权限，解除后立即恢复创建资格。
- 任一负责人可独立创建或修改项目角色、任免项目管理员。这些日常治理即时生效，通知其他所有负责人并完整审计；负责人资格变更与破坏性生命周期操作遵循独立规则。
- 平台管理员保留跨项目继承权限，但不代行日常项目治理。仅违规、安全事件、负责人无法履责、争议或负责人请求时干预，须记录理由、通知每名负责人并完整审计。
- V1 没有通用角色申请中心。平台、服务器及项目管理员由所属治理方任命；白名单申请仍是独立流程。将来仅在负责人启用时才可提供项目普通角色申请。

## 本地服务器实现证据——2026-10-14

[W07-H](../servers/ban-appeal-contract.md)对实际scope／平台继承落实独立selfban/appeal冲突：任何人不能create-lift-review针对本人的ban；封禁管理员不删除其role，由另一eligibleadmin处理。施加他人ban者可审该人申诉；create currentScope/reason-version-confirm无额外pwd，lift/ACCEPT另须原login近期pwd，无委派或fixtureauthority。

[W07-E](../servers/entitlement-governance-contract.md)落实已确认exactscope自授例外，immutable actualgrantor/reason/selfgrant及独立member权益，不创建adminrole/delegation。adminremove须reason/精确version/原login近期pwd；仅holder可surrender本人权益。独立selfban/appeal冲突规则不变。

[W07-D](../servers/whitelist-review-contract.md)落实scope memberreview及已确认selfapprove例外，须reason及不可变自审证据；其他selfconflict不变。approve创建独立account-server权益，非platform/serverrole或gameadmission。

[W07-A](../servers/server-management-contract.md)为真实持久服务器实现固定不可委派role。仅currentordinaryplatformadmin任命knowneligiblemember或撤角色，原login近期pwd/reason-confirm/IfMatch；effectivemember Server Administrator仅编辑自身server profile/rules/HTTPS，普通编辑无额外近期密码要求。暂停覆盖storedrole，demotion原子结束，expired-ended须新记录。切片未实现玩家业务、project委派、网关凭据或server lifecycle。
