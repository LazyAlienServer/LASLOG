# W07-E 成员直接授予、行政移除与本人放弃

[W09-F](../minecraft-gateway/gateway-execution-command-contract.md)为remove／surrender加持久执行跟踪：同一授权mutation有待执行command时返回202／X-Game-Execution=ENFORCEMENT_PENDING，data仍原detail。当前管理者／确切持有人可明确读no-store execution status；ACK不改detail body／ETag。其他有效独立support不造最后支持command。下文密码／冷却／来源政策不变；NOT_REQUIRED不证明物理断开。

[W07-P](../platform/business-text-retention-contract.md)增加明确到期才可NULL的授予结束邀请理由／当前表示mask，不改来源数字revision；精确活动待办保护自身、无关支持不保护旧来源。指纹到期但键结果墓碑保留，先到期再判断冲突；原放弃移除密码冷却不可复活规则保留，下文为当时历史证据。

- 日期：2026-10-15
- 状态：本地实现及验收已通过；外部SSO/TLS/game及余W07领域仍待
- [English](../../servers/entitlement-governance-contract.md)
- 用户确认：仅行政移除须发起login近期密码（15min）；directgrant/本人surrender无额外pwd。

## 范围政策

actualserveradmin／platform继承对known当前eligiblemember授独立MEMBER权益，必填singleline reason≤512字符、可选future微秒UTCexpiry；PAUSED不阻此独立authority。无虚假application，DIRECT_GRANT applicationId=null，保actualgrantor/immutable reason/selfgrant；selfgrant同reason-audit-notice允许。不创建任意identity/visitorqualification，visitor仍待完整ownerhook。

不能绕已有SUBMITTED或重复effectiveentitlement；newgrant前reconcile storedACTIVE due，ended后新ID、无revival。directgrant不替目标accept rules，资格独立；未来banwriter启前须完整接directgrant/application/admissiongate。

adminremove须actualscope/reason-confirm/entitlementIfMatch/原browser-login近期pwd，只结束exact权益ADMINISTRATIVE_REMOVAL，保APPROVED/review/source，产生同服绝对7d重新申请cooldown；不是ban/directgrant仍独立。本人明确警告＋checkedversion可surrender owncurrent，VOLUNTARY_SURRENDER无新增cooldown，不抹其他既存cooldown。管理员不能替人surrender。sameendedstate重授权/currentversion noop保originalendedAt，其他terminal不改；exactexpiry先于manualend，不能错记adminremove/surrender。

误approve纠错为移除独立权益，不改APPROVED。无gateway/gameconsumer、extend-renewal、ban-appeal/visitor/archive-delete；localACK非physical执行，retention/liveSSO-TLS-game后续。

## 持久事务

保V1–V24追加V25，source／terminal扩展、DIRECT_GRANT immutablegrantor-reason-self/source-shape/applicationnull，保approvalsource约束。appendonlychange加ADMINISTRATIVE_REMOVAL/VOLUNTARY_SURRENDER，私有reason只owneddetail/change，不入generic安全audit。行政remove记录意图email CHANNEL_UNAVAILABLE（SSO无verifiedcontact），不sent/不排历史投递；requiredinappintent同tx、delivery独立。

24h actor-server-key receipt绑定normalizedtarget/reason/expiry，replay重查actor-target资格返originalsource，不重授/续期/复活；不同或过期key拒。sharedread/exclusivewritegate，锁外SSO→exactobs→login-epoch→optional原loginpwd→actor-profile-server→target-entitlement→history-audit-intent→finalscope-deadline；required全部同回滚，既有unconditionalexpiry/demotionowner覆盖approval/directMEMBER来源。

## API／页面

- GET `/api/v1/servers/{server}/entitlements/targets/{principal}`：actualmanagement known目标最小principal/资格快照＋recent100entitlementrefs/serverrevision，无SSOsearch或造member。
- GET `/api/v1/servers/{server}/entitlements/{entitlement}`：management稳定storedsource/grantattribution/strongETag，无runtimeeffective-expiry状态污染；终态revision含owned endreason/channel。
- POST `/api/v1/servers/{server}/entitlements`：strict`{principalId,expiresAt:null|UTC,reason,confirmed:true}`＋serverIfMatch/IdempotencyKey，无role/actor/appclaim。
- POST exact权益 `/remove`：`{reason,confirmed:true}`＋entitlementIfMatch，original-loginpwd。
- GET exact权益 `/me`：ownstable detail/ETag，otheruser/server404。
- POST exact权益 `/surrender`：`{confirmed:true}`＋entitlementIfMatch，owncurrentaccount-login，无额外pwd。

`w07-e1`目录新增grant/remove SCOPED_ASSIGNMENT/SERVER_ADMIN（platform继承）及surrender BASELINE/SERVER_SELF；candidate只source，remove保specificpwd/version/reason-audit。ownhistory支持DIRECT_GRANT及新terminal且独立stable detail。management明确target/server/exact权益，own明确surrender警告；target-action-body-version变清confirm/key，errorinspect/noautoretry-storage，refresh/pwdreturn无autoexecute；escapedreason/nativecontrol/375px大文本reducedmotion-keyboard同验。

## 验收

PG V24upgrade保旧无seed/sourceownership/appendonly/receiptconstraint、currentmembertarget-SSO-suspension/exactscope-selfgrant、pendingcollision/active-dueexpiry/newrecord-nonrevival、grantkeyrace-replay、removepwd-loginisolation/IfMatch-reason、surrenderownership/警告nocooldown、admin7d边界/expiry-remove竞态、requiredaudit-norowintent/channelrollback、finalSQL role-pwd-targetfreshness及同服demotion。BFF strictJSON-canonicalref/CSRF-Origin-version/defaultdeny-privacy，front明确escapedconflict/noautoreplay/mobile/fullregression/artifacts，实际执行后才计数。

## 已执行证据——2026-10-15

已执行验证与局限见[阶段实现记录](../implementation/servers/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
