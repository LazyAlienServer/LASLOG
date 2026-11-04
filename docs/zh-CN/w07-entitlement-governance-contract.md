# W07-E 成员直接授予、行政移除与本人放弃

[W09-F](w09-gateway-execution-command-contract.md)为remove／surrender加持久执行跟踪：同一授权mutation有待执行command时返回202／X-Game-Execution=ENFORCEMENT_PENDING，data仍原detail。当前管理者／确切持有人可明确读no-store execution status；ACK不改detail body／ETag。其他有效独立support不造最后支持command。下文密码／冷却／来源政策不变；NOT_REQUIRED不证明物理断开。

[W07-P](w07-business-text-retention-contract.md)增加明确到期才可NULL的授予结束邀请理由／当前表示mask，不改来源数字revision；精确活动待办保护自身、无关支持不保护旧来源。指纹到期但键结果墓碑保留，先到期再判断冲突；原放弃移除密码冷却不可复活规则保留，下文为当时历史证据。

- 日期：2026-10-15
- 状态：本地实现及验收已通过；外部SSO/TLS/game及余W07领域仍待
- [English](../w07-entitlement-governance-contract.md)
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

- **普通377＋SDK适配105＋BFF105＋host7＝594项**，零失败／错误／跳过。E较D567新增23项真实PG领域＋4项BFF/PG；所属规则／申请审核／权益治理PG套件79项、entry BFF/PG49项。V24→V25保既存APPROVED申请／审核／审批来源权益，不seed grant-ending-visitorowner。必需通知零行回滚、receipt精确24h、新grant+surrender不抹旧cooldown、最终SQL跨密码／role／SSO／权益deadline和同服role-membercleanup均通过。
- 完整`build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`以固定`.20261007.1`SDK/modulemetadata通过；SDK/BFF也以POM-only通过。单独opt-in POM-only BFF `bootJar`通过。ZIP核验ordinary/host/BFF均含V25，仅BFF含SDK及HTTP治理controller，不含测试类；ordinary/host仍SDK-free，未启动生产或应用生产migration。
- **92unit＋92browser/HTTP**，immutable install、ESLint/Stylelint/typecheck/staticgenerate以Node24.19.0/Yarn4.12.0通过。E新增8unit＋8browser，覆盖PAUSED／无recentpwd的明确directgrant、serverversion变化丢弃checkedtarget-confirm后须重查、pending/effectivebarrier、exacttarget-detailETag、pwd拒绝／return无replay、admin渠道回执、ownwarning+surrender无pwd、conflict无retry、理由escaped及375px／24px大文本／reducedmotion／keyboard／landscape。新控件导致2项旧宽泛selector歧义后改精确匹配，最终完整执行无重试或timeout修改。
- 默认Playwright Chromium版本未安装；最终用已支持外参`PLAYWRIGHT_CHROMIUM_EXECUTABLE`选择现有Chromium、外参`--workers=2`，无工作站路径或默认值落库。生成仍有已记录upstream Windows file-URL cache-driver warning；browserfixture仅验UI/transport，不证明真实SSO/game执行。

下一所属为续期／直接延长与冷却治理、封禁申诉、完整visitorqualification、服务器lifecycle、registeredgame执行与retention；完整W07/M2及liveSSO-targethost仍开。
