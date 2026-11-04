# W07-C 成员初始申请、入口与撤回

当前保留后续：[W07-P](w07-business-text-retention-contract.md)，V36／w07-p1。保护结束两年后说明人工意见仅带expiredTextFields才可NULL，当前字段mask强tag替代含旧正文tag、数字revision不变，适用撤回If-Match绑定当前表示。SUBMITTED正文输入校验／规则来源决定冷却事实与原权限保留，下文为当时历史证据。

- 日期：2026-10-14
- 状态：成员初始提交／入口／撤回本地切片已实现验证；审核／权益仍所属后续
- [English](../w07-whitelist-application-contract.md)
- 用户确认：必填纯文本申请说明最多2000 Unicode码点，可换行，无UUID/contact/附件或server自定义题目。

## 本切片边界

当前合资格platformmember在ACTIVE/OPEN服本人已接受精确currentrules后明确提交一个initialapplication；提交非approve/白名单/game。含本人current/history读取及明确withdraw，withdraw施加同principal/server绝对24h冷却。terminal statement/source/identity/rules历史immutable；memberdemotion原子CLOSED所有pending memberapplication、SYSTEM/MEMBERSHIP_REMOVAL且无新cooldown，后续member不重开。暂停保pending历史但拒protecteduse。

fixedserveradmin或currentplatformadmin带reason-confirm/strongserverIfMatch/currentScope切ACTIVE服OPEN/PAUSED，OPEN须currentpublishedrules。普通intake切换无额外recentpwd，最小安全audit及requiredadminintent；PAUSED是明确展示状态/error非generic权限拒，不关闭pending、不阻止本人withdraw。

review/approve-reject/renewal/directentitlement/ban/cooldownoverride/archive-delete/game继续紧接后续，无production权益／banwriter，不加synthetic默认permission/whitelist。相关writer启前须原子处理submitted-entitlement-ban冲突及已交cleanup。SERVERvisitorowner保持不可用，不grantvisitorqualification、不nooplastsupportcleanup；不宣称已交managementqueue/reviewer接口。

## 持久化与并发

保V1–V22追加V23，intake扩OPEN/PAUSED并OPEN必须currentrules。immutableinitialapplication principal-server/acceptedrules/source-statement/time，同principal/server最多一SUBMITTED、revisionCAS，本切片仅SUBMITTED→WITHDRAWN/CLOSED。exactacceptance ownershipDBFK，唯一24hreceipt绑定actor-server-key及normalizedstatement/rulesID-version；replay重授权返回原历史application，不再创建或续terminal。不同数据／过期key冲突。

锁外SSOquery→exact observation→BFFmarker-sid-login-epoch→writeexclusive/sharedread platformgate→profile-server-application→audit-outbox。submit pin OPENserver/IfMatch/currentrules+ownacceptance/noSUBMITTED/withdrawcooldown；全部SQL后重查。withdraw须ownexactapp strongIfMatch/confirm，已WITHDRAWN授权noop保原deadline，CLOSED拒withdraw/revive。requiredhistory/audit-intent/cleanup失败原子rollback，实际inboxdelivery独立。

无条件登记`server-applications`责任owner，HTTP关亦覆盖已交pendingeffect。demotionimpact精确applicationID-revision，全部pendingclose/advanceplatformrevision/requiredSYSTEMaudit-intent先membercommit；missing-changed-remainingfail。事务无remoteI/O。

## API与页面

- PUT `/api/v1/servers/{id}/intake`：`{intake:OPEN|PAUSED,reason,confirmed:true}`＋serverIfMatch，裸serverdetail/ETag。
- GET `/api/v1/servers/{id}/applications/me`：本人recent100 minimalmetadata、pendingreference/cooldown/time/currentintake-rules；降级后ownhistory仍可读，不授qualification。
- GET `/api/v1/servers/{id}/applications/{applicationId}`：本人exactdetail/正文/immutableacceptedruleversion＋strongappETag/requestIdheader，otherperson/foreignserver404。
- POST `/api/v1/servers/{id}/applications`：严格`{statement,rulesId,rulesVersion:string,confirmed:true}`＋serverIfMatch/IdempotencyKey；本切片currentmember，replay先授权再返原reference。
- POST `/api/v1/servers/{id}/applications/{applicationId}/withdraw`：`{confirmed:true}`＋appIfMatch，ownstate/no-storebusinessresponse。

`server.whitelist.apply`候选只currentmemberpath，非完整intake/rules/cooldown/onepending；`server.relationship.self.read`baseline只ownserverrelationship，非others；`server.application_intake.manage`actualscope/inheritedadmin。明确submit/withdrawconfirm，无autoretry/GETmutation；statementVueescaped，action-target-body-version变失checkedfact/confirm/key。生成participant规则页含ownsubmit/history/detail/withdraw，管理页含intake-reason。

## 已执行证据——2026-10-14

**普通335＋SDK105＋BFF96＋host7＝543项，零失败／错误／跳过，其中474项PostgreSQL、6项Linux原生。** C较B519新增19真实PG申请／入口／冷却／cleanup与5BFF PG。member申请须currentrules ack、OPEN、currentmember、无pending及withdrawcooldown，statement必填纯文本≤2000码点；submit/withdraw幂等/CAS/actor-owned，terminal/history/acceptedrule immutable；PAUSED明确冲突但owner仍可撤回，新submit不创建权益/game。demotion在success前SYSTEM/MEMBERSHIP_REMOVAL关闭全部pending且无新cooldown；cleanup/notification/最终SSOfreshness失败rollback。intake要求actualscope/reason/confirm/ETag，OPEN必须rules。V22升级无seed/acceptance-receiptownership/append-only/replay/same-differentkeyrace/required零行通知/withdraw回滚/cooldown边界/privacy/真实gate过，旧回归纳入V23FK reset。A的V20→V21 domain登记测试明确target21保历史“无applicationowner”断言，未删生产V23登记。

module-metadata/POM-only SDK-BFF、独立opt-in BFF bootJar、ordinary/host/BFF隔离及V23制品过，固定SDK/hash/version/lock不变。前端lint/Stylelint/typecheck/static及**77unit＋77browser/HTTP**过；C新增6applicationDTO-transport＋1membershipsourceDTO与7browserflow，覆盖明确submit/paused/cooldown/private detail/withdraw/conflict/demotionhistory/mobile/intake。未实现approve/reject/entitlement/ban/visitor/game writer，无productionmutation；完整W07/M2仍待，保V1–V23。

回归记录：额外全量JVM运行暴露既有real429 fixture `next_at=PG now()`与随后即时JVMclockclaim边界，出现无到期task。测试现明确过去JVM锚定时间并先断言READYinactive行；未改生产polling/authorization。随后完整module-metadata/POM-only BFF过，无testretry/DBskip。browser全量外参`--workers=2`非持久workstation默认。

## 验收

真实PG V22upgrade/noseed/constraint/immutablehistory/receiptreplay/currentacceptance/intake-CAS/duplicate竞态/exactcooldown/pausedwithdraw/privacy/auditoutboxrollback/finalSQLdeadline/完整demotionclose及cleanupfailrollback。BFF strictJSON-UUID-method/scope-CSRF-Origin-version/owneddetail，前端statement码点/escaped/明确noretry/currentbody/historyterminalconflict/mobile及全回归隔离。localapplicationcommit非review/entitlement/visitor/game准入。
