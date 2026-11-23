# W07-D 成员申请审核与独立权益

当前[W07-P](../platform/business-text-retention-contract.md)按精确结果来源／待审续期保护治理申请人工意见过期。初始preview同当前字段mask强tag，续期preview仍变化no-store envelope；历史重复审核脱敏到期文字，保决定审核人结果引用／SYSTEM拒绝码，不重开授予。下文非空／清理待完仅在合资格过期范围被后续取代。

- 日期：2026-10-14
- 状态：成员审核／独立权益本地切片已实现验证；完整W07继续所属后续
- [English](../../servers/whitelist-review-contract.md)
- 依据：whitelist-management、W07-A/B/C、权限矩阵、ADR0003/0006/0011/0023

## 切片

currentusable fixedserveradmin exactserver或ordinaryplatformadmin查看pending memberapplication，明确APPROVE/REJECT。PAUSED不阻止审核，server须ACTIVE，actorSSO-login-epoch/profile-role/expiry最终SQL后重查，普通review无额外recentpwd。note沿governance512字符/no control，reject及selfapprove须nonblank理由，其他approve可null；applicant可读reviewerprincipal/time/note/selfreview/result及独立ownentitlementhistory。

approve另锁外queryexactknownapplicantSSO，commandtx查currenteligible非暂停非terminal platformmember；application terminal＋独立sourceapplication权益原子创建，默认无限期或明确未来微秒UTCdeadline。effectiveentitlement阻止新initialapp/重复grant，旧storedACTIVE已到期须先terminal对账再新approvedgrant，不复活。权益expiry/memberdemotion不改APPROVED历史。

firstterminalcommit胜；并发stale reviewer取已处理immutable结果，不覆reviewer/note/expiry、不重发endedentitlement；withdraw/close同样胜。reject无权益，同服从decisiontime起绝对7d冷却并与existingwithdraw取最长；新规则不废原acceptedrule/pendingapplication，新申请续期仍按确认policy currentrules。

本切片无directgrant/renewal/extend/adminremove/surrender/ban/appeal/archive-delete、visitor权益或gatewayconsumer。memberentitlement本地durablerecord非gameALLOW，无registeredliveconnection/credential，不造physicalACK；任何gameadmission/source启前owningregistration-reductionexecution契约须消费revision/expiryfence。误approve后续纠正为结束权益，不能改terminalreview，相关治理紧接后续。

## 存储、锁与效果

保V1–V23追加V24，application扩APPROVED/REJECTED及安全endcode，separateappendonly reviewnote/reviewer/source与uniqueapp/principal/server独立entitlementownership。ACTIVE→EXPIRED/MEMBERSHIP_REMOVAL终态，expiry-source-identityimmutable/revisionCAS。requiredevidence/safeapp-entitlementaudit/inappintent同tx，失败回滚全部facts；genericplatformaudit不复制statement/reviewnote。

锁外SSO→exactevidence→BFFlogin-epoch→sharedread/exclusivewriteplatformgate→server/currentactorrole/profile→application/targetprofile→entitlement-review-auditintent→最终source-time-target重查。解释candidate保target/state-version/expiry-confirmoperation条件。无条件登记server-entitlements cleanupowner，HTTP关闭仍完整；demotion结束all memberACTIVE（due→EXPIRED，其余MEMBERSHIP_REMOVAL），advanceentitlement/server/platformrevision/history-intent先success，失败回滚member/pendingapp/roles/entitlements。独立bounded SYSTEM expiryworker非directnow>=expiry执行替代，不延迟securitytoken。

## API／页面

- GET `/api/v1/servers/{server}/applications/review-queue`：actualmanagement oldest100pendingminimal及服务端selfReview标记，无statement或foreignserver；标记仅页面提示，command按actualprincipal重查自审。
- GET `/api/v1/servers/{server}/applications/{application}/review-preview`：actualmanagement application/statement/originalrules/applicantprincipal/review projection、stable appETag/no-store/requestIdheader。
- POST同application `/review`：strict `{decision:APPROVE|REJECT,note:null|string,expiresAt:null|UTC,confirmed:true}`＋appIfMatch，REJECT须expiry null，无actor/principal/entitlementclaim；missing428/malformed400/pendingstale412，alreadyterminal当前management授权后只读processedresult。
- GET `/api/v1/servers/{server}/entitlements/me`：ownrecent100/runtimeexpiredstate/deadline，无可复用effective/gamepermission或otherprincipal。
- 既有ownappdetail加可选immutable reviewprojection，无varyingrequestId/currententitlementstate污染ETag。

`server.whitelist_application.review`actualscope/inheritedadmin，无separatereviewerrole；页面明确inspectcase/version、decision-deadline-note-confirm，变更清confirm，error重inspect/no retry。ownpage escapedresult-note、独立entitlementlifecycle，区分rejectcooldown/approvedhistory/recordexpiry，currentSSO/account/lifecycle仍独立检查；nativecontrol/375px大文本reducedmotion/keyboard同交。

## 验证

目录`w07-d1`/30定义，review CANDIDATE仅管理来源非预授权target资格或替人同意。ownoverview加activeEntitlementId，仅期限内localrecord引用阻initialsubmit、非gameallow；variableentitlement状态单独no-storehistory。appdetail只加APPROVED/REJECTED的immutable review，其他null，无currententitlement/requestId/varyingidentity污染strongETag。

PG V23upgrade/noseed/ownership/appendonly/approvedsource完整、currentScope/crossserver/roleexpiry/targetSSO-member-suspend、selfreviewreason/optionalexpiry/defaultlifetime、PAUSEDreview/firstterminal approve-reject-withdrawraces/historyreplay-nonrevival、7d边界/不改approvedbody/effectiveentitlementsubmitbarrier/newgrantdue对账、boundedSYSTEMexpiry/demotion/multicleanuprallback、requirednorow-intent/audit-finalSQLdeadline。BFF strict/method-Origin-CSRF-ETag/privacy、front明确escapedreview/ownhistory-expiry/conflict-mobile及全回归隔离；local证据非realSSO-TLS-game或完整W07/M2。

## 已执行证据——2026-10-15

已执行验证与局限见[阶段实现记录](../implementation/servers/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
