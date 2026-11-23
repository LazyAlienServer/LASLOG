# 报告成功前先应用权限收紧

W09-H／ADR-0037：[关闭恢复／失联契约](../minecraft-gateway/native-closure-recovery-contract.md)在LASLOG网络不可用时保既有gameplay、拒新入服／转服，未送达收紧仍pending且不承诺失联有限执行时限。三次实际proxy强杀仅恢复已forced捕获close，未捕获仍pending。V43分business-end reason与独立接受physical closure，重启／DB END均非ACK。明确pending与成功执行，不把outage重标成功。

W09-G2026-10-29：[全来源执行报告](../minecraft-gateway/game-reduction-reporting-contract.md)把pending／status扩到已交人类缩权，新增八来源真实active native-Paper终止验证。scope aggregate含级联／旧未决，不是单次操作成功回执。revoked gateway401不证明物理执行，其command仍pending；opaque归属跨私有详情清理防subject假clean。

2026-10-29 [W09-F](../minecraft-gateway/gateway-execution-command-contract.md)／ADR-0036新增同事务持久指令、确切owner版本floor和物理关闭证据回执。权益结束在执行前返回202／ENFORCEMENT_PENDING；独立授权状态读取不改detail ETag。真实10／96 native-Paper矩阵阻止E持有旧ALLOW、关闭affected active、重投丢ACK。只关闭已送达owner实测边界，不替代全生产／liveness／restore；未送达仍pending。

2026-10-28 W09-E实测native／Paper：来源减少提交后原ALLOW重放已409，但随后交付此前及时回复仍能到Paper。该前序实验不放宽本 ADR；[持久执行](../minecraft-gateway/gateway-execution-command-contract.md)覆盖已送达 owner 的缩权。仍须持久owner fence／在途结果／物理ACK及mutation pending，不能凭SQL成功／当前读取声称已执行。

[W07-H](../servers/ban-appeal-contract.md)独立ban与exactpending申请SYSTEM拒绝和submit-approve/directgrant-extend同exclusiveplatformgate；owningcommand内currentBanPolicy检查，cooldownwaiver或storedentitlement不绕。requiredaudit/notificationintent失败同回滚restriction与applicationeffect，后续delivery失败不重开已commit限制。直接now及独立boundedexpiryworker执行到期；lift/ACCEPT须在原bandeadline前完成且重查scope-SSO/原loginpwd。ban/appeal跨demotion保留，无local成功等physicalgamedisconnect/admissionACK。

[W07-G](../servers/renewal-contract.md)复用exclusiveplatformgate于renewalsubmit-review-withdraw及manualendingcleanup；到期前批准在finalSQL后重查olddeadline，自然expired不复活、replacement新ID。adminremove/surrender与pendingrenewal关闭及requiredSYSTEM证据同tx，失败同时回滚ending与closure；demotion在结束member权益role前关闭所有initial/renewalpending。通知投递独立，非gameACK。

[W07-F](../servers/extension-cooldown-contract.md)将同一exclusiveplatformgate串行用于直接延长及exactcooldownsource结束；即使改无限期，也须在原expiry前commit，finalSQL跨role/SSO/oldexpiry全部回滚。cooldownend pin精确sourceID/digest/serverversion/原loginpwd及来源deadline，后续同time来源不继承waiver。既有expiry/demotionowner读取延长后的currentfact，保原approval/grant历史；localresult非physicalgameACK。


## 决策

新授予的权限最多可延迟一分钟生效；但成功返回的撤销、缩小作用域、降级或封禁必须立即阻止后续请求使用旧权限。

这是 LAS LOG 自身的权限收紧规则；SSO 所拥有的账号状态变化遵循 [ADR-0015](0015-bound-sso-lifecycle-propagation-and-terminalize-deleted-principals.md) 的跨服务传播上限。每次授权都读权威存储会带来延迟、负载和集中可用性依赖；仅依靠一分钟缓存则会让已被撤权的人在窗口内继续进行敏感操作。

## 关键后果

- 授权缓存可让新增权限晚最多一分钟生效，不能让被移除权限继续可用。
- 收紧动作主动失效相关缓存，只有新请求不能再使用旧权限后才报告成功。
- 到期按记录的结束时间判定，不能只依赖缓存过期；永久删除、负责人变更和管理员角色授予执行前要读权威状态。

## 本地平台实现证据——2026-10-13

[W07-D](../servers/whitelist-review-contract.md)新增无条件memberentitlementcleanup，直接deadline独立于boundedSYSTEMworker。demotion全部ACTIVE成员权益due→EXPIRED、其余MEMBERSHIP_REMOVAL，resource-platformrevision/history-audit-intent同tx；失败回滚member/pendingapplication/role，APPROVEDhistory不改。localeffect非physicalgameACK，gameconsumer须actualexecutionfence后开admission。

[W05-E](../platform/access-governance-contract.md)exclusivePGgate串行暂停降级，现有entry-invite-admin-recovery-inbox/auth-pwd-callback权威重查、无TTL旧权。降级撤admin/registered责任后visitorcommit，revision-resource-digest/pwdSSO/auditoutbox/postcondition同tx，missing/remaining拒rollback。仅localroutes，future scope/gamephysicalACK/inactivelifecycle仍所属。

[W06-C](../platform/authorization-catalog-contract.md)pin currentplatform/profile及actualvisitorresourceproof，解释与实际服务同release source/admission-effectivesupport谓词。PGgatewait证明减权后旧admin不出candidate，profilerowwait跨SSOfreshness不返candidate；poll.read移除/expiry-revoke立刻撤匹配support，保overlap。公开recheckAt/version仅display非cachedpermit，不由本切片推断revisioncache或gameACK。

[W07-A](../servers/server-management-contract.md)即使HTTP关闭仍登记actual `servers`责任owner；多服memberdemotion在success前结束全部已交role、advance server/platformrevision、写immutablehistory/requiredintent，失败回滚member与全部scope。expiry在使用及role-read/最终SQL后直接执行，独立于有界SYSTEM worker；scope编辑不能跨roleexpiry提交，list/detail不返回读取期间过期role。证据仅本地管理，无physicalgameACK。

[W07-C](../servers/whitelist-application-contract.md)新增无条件`server-applications`participant；demotion在member收缩成功前关闭全部pending、写SYSTEM history/intent，impact缺失变化或notification/cleanup失败rollback member与application。PAUSED只拒新submit，own withdraw仍可明确执行。submit/withdraw最终SQL后重查rules ack/intake/cooldown/ownership/deadline，application success不等entitlement/game。
