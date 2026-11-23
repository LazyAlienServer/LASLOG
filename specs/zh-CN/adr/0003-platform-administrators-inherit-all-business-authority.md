# 平台管理员继承全部业务权限

W07-F澄清（2026-10-16）：[直接延长权益](../servers/extension-cooldown-contract.md)在平台继承或scope管理下同样检查currenttarget-scope/version/reason-confirm/audit，无额外pwd。提前结束申请冷却独立保留平台权限`server.whitelist_cooldown.end`，须原login近期pwd与exact已查来源digest，服务器管理员不持有。两项均不替人接受规则、不创建成员、不绕ban。

> 对应英文 ADR：[`0003-platform-administrators-inherit-all-business-authority.md`](../../adr/0003-platform-administrators-inherit-all-business-authority.md)

## 决策

平台管理员自动拥有所有 LAS LOG 业务权限和所有管理作用域，不必再逐项获得服务器/项目分配。小团队接受该角色的高影响面，以换取跨域支持和事故处置的简单性。

## 关键后果

- 授予或使用平台管理员是最高风险操作，需要二次认证、强确认、理由和完整审计。
- 至少保留一名可用平台管理员；不能通过普通管理移除最后一名。
- 多名管理员使用独立账号，V1 不要求 MFA，禁止共享凭据；授予/撤销仍需近期 SSO 密码认证、理由、通知和审计，见 ADR-0023。
- SSO 删除不受平台角色否决；若失去最后可用管理员，走受主机授权的恢复流程，不自动把权限转给他人。

## 本地实现证据——2026-10-12

[W05-C](../platform/administrator-governance-contract.md)existingmember任免/currentSSO-admin/原login近期pwd/reason-confirm/expectedrevision。exclusivegate快照保并发/selfremoval usable，V12永久minimal与两年reason分离/通知intent原子，旧邀请减权后重查。PG/BFF/browser通过，投递/余治理cleanup/真实SSO-TLS待，此assignment不新增server/project/contentAPI。

[E](../platform/access-governance-contract.md)lastusable扩暂停降级、暂停保assignment失usable/降级撤角色写永久minimal，frozen-unknown其它不满足；cleanup/auditoutboxfailure rollback、继承不绕暂停。futuregame/SSO另验、Dlocal通知。

[W06-C](../platform/authorization-catalog-contract.md)共用当前platform source检查及ordinaryadmin known-target解释。storedrole不能令unentered/suspended/terminal/nonmember合资格；CANDIDATE保留具体pwd-confirm-target-version-lastusable-audit。resource明确只VISITOR path，访客路径拒绝不重新定义member-owner-platformadmin资源继承，actualdomain adapter仍待。470本地零skip/401PG+6Linux、front55+54，无newrole/Recovery继承。

最新[W07-A](../servers/server-management-contract.md)验证actualserver管理继承，无冗余serverassignment。currenteligibility/member/admin/exactscope/suspension/deadline/version-confirm-audit仍必须。按2026-10-14用户决定，继承的普通profile/rules/link编辑不额外要求recentpwd；create/admin任免要求。这是operation-specific reauth澄清，非继承绕过。497本地零skip/428PG+6Linux/front64+64；完整content/player/game/lifecycle仍所属后续。

[W07-B](../servers/rules-acceptance-contract.md)新增独立本人participant同意路径，admin继承不能替人接受或绕member/visitor受众，个人ack非whitelist/gameauthority。按确认政策，新发布文案本身不令既有entitlement无效。
