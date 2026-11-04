# W07-H 服务器封禁与本人申诉

[W09-G](w09-game-reduction-reporting-contract.md)补ban创建／重放202 pending及当前manager／确切holder execution GET，不改稳定ban detail／ETag或self／密码／申诉政策。active native-Paper ban终止已验；lift不取消旧floor／pending，新准入仍当前策略检查。

[W07-P](w07-business-text-retention-contract.md)增加明确到期才可NULL的理由说明意见／当前字段mask强tag。ACTIVE封禁待审申诉保护证据，族结束待办解决+两年才清文字，保actor状态期限冷却与固定SYSTEM码；本人管理范围／自冲突密码仍原门槛。下文非空清理待完仅对合资格到期历史被后续取代。

- 日期：2026-10-17
- 状态：本地实现与验收已通过；完整W07/M2及真实SSO/game仍开
- [English](../w07-ban-appeal-contract.md)
- 用户确认：创建封禁无额外pwd；手动解封／接受申诉须原login近期密码15min；申诉必填多行纯文本≤2000 Unicode码点。

## 规则

实际scope管理员／platform继承管理exact ACTIVEserver的knownLASLOG主体。封禁独立于member：ACTIVE→LIFTED/EXPIRED/APPEAL_ACCEPTED终态不复活，默认无限期或future微秒UTC。create须singleline reason≤512-confirm/serverIfMatch/key24h，同人同服最多storedACTIVE，新建前reconcile due。禁止对本人create/lift/review（含平台继承）；施加封禁者可审核他人申诉。lift须banIfMatch/reason-confirm/原login近期pwd。create-lift-expiry的audit/required站内intent同tx，创建emailStatus=CHANNEL_UNAVAILABLE，非发送或排历史邮件，无identity/UUID造假。

effectiveban阻initial/renewal提交、approve、directgrant及extend执行，含历史receipt重授权。原entitlement与APPROVED不改、expiry继续。create同tx将exact人服所有pendinginitial-renewal系统REJECTED/nullhumanreviewer/banref，形成7d申请冷却，只发ban通知不重复普通review通知。expire/lift不重开申请或授权益，cooldownwaiver不能绕ban。当前无gameconsumer/physicaldisconnectACK，未来registeredgateway须接同restriction再启admission。

ownappeal exact当前有效ban，保holder-ban-server-statement-time；每ban最多SUBMITTED，终态ACCEPTED/REJECTED/WITHDRAWN/MOOT；ownactor-ban-key24h canonicalreceipt不重做。reject/withdraw同ban7绝对日，reject必填理由、accept可选；submit-withdraw-reject无额外pwd，ACCEPT须currentScope/原loginpwd/ban+appealversion。仅holder撤回、currentversion-confirm；自然expiry/lift同tx将pendingappeal MOOT无冷却，ACCEPT同tx结束ban APPEAL_ACCEPTED且不MOOT自身。firstterminal重授权仅返历史；worker前也直接now判restriction。最终SQL后重查scope-SSO-password-deadline。

## 持久/API/页面

保V1–V27追加V28：ban/appeal/receipt/immutable终态证据、compositeownership/partialunique/appendonly/deferredaccepted一致。applicationreview增HUMAN/SYSTEM及banref，系统拒绝无humanreviewer/固定安全note/exactcausingban，无fakeUUID。exclusiveplatformgate→orderedprofile-server-ban-app-appeal，无锁内HTTP；demotion保独立ban/appeal。own/exactscope可见recent100，stable detail strongETag、timevarying status no-storeenvelope。

- 管理GET `/api/v1/servers/{s}/bans/targets/{principal}` status/serverrevision/recent100；GET `/bans/{ban}`；POST `/bans` `{principalId,reason,expiresAt,confirmed}`＋serverIfMatch/key；POST exactban`/lift` `{reason,confirmed}`＋banIfMatch。
- 本人GET `/bans/me`、`/bans/{ban}/appeals/me`；POST exactban`/appeals` `{statement,confirmed}`＋banIfMatch/key；GET `/appeals/{appeal}/me`；POST exactappeal`/withdraw` `{confirmed}`＋appealIfMatch。
- 管理GET `/appeals/review-queue`、`/appeals/{appeal}`；POST exactappeal`/review` `{decision:ACCEPT|REJECT,note:null|string,expectedBanRevision,confirmed}`＋appealIfMatch。stable detail bareETag，其余envelope；reconcile实际EXPIRED/MOOT不能冒充请求的lift/accept。
- `w07-h1`增server.ban.manage/server.ban_appeal.review scoped SERVER_ADMIN及server.ban_appeal.submit baseline SERVER_SELF，共39；candidate保OPERATION_SPECIFIC_PASSWORD（实际仅lift/ACCEPT须pwd），非gameALLOW。

管理明确server-known target-ban-appeal后reason-expiry-pwd-version-confirm；本人warning-submit/withdraw、escaped/native。变更清confirm/key、error重查无retry-storage-returnreplay；验375px/大文本/reducedmotion-keyboard-landscape、scope/privacy/selfconflict/time/concurrency/rollback/upgrade/defaultoff/完整回归/module-POM/制品隔离，执行后计数。完整W07/M2/visitor/serverlifecycle-reminder-retention/liveSSO-game仍开。

## 已执行证据——2026-10-17

- **普通443＋SDK适配105＋BFF118＋host7＝673项**，零失败／错误／跳过；H较G645新增23真实PG领域＋4 BFF/PG＋1独立有界／不重叠scheduler。所属server/rules/application/review/governance套件145、entry BFF61通过。V27→V28保HUMANreview／理由／APPROVED权益，无ban-appeal-receiptseed。scope/privacy/selfconflict、create无额外pwd、lift/ACCEPT原loginpwd、施加者可审他人、oneactiveban/pendingappeal、exact7d/24hreceipt／2000Unicode、并发terminalwinner、naturalexpiry/MOOT与manual区别、appendonly／独立权益及demotion保留均过。
- create同tx将exactpendinginitial-renewal SYSTEM拒绝/nullhumanreviewer/exactbanref／7d申请cooldown，不重复普通review通知。currentBanPolicy/platformgate阻initial-renewal/directgrant／历史grantreceipt/extend，cooldownwaiver不绕ban，解封不重开拒绝申请或创建权益。required／零行通知失败回滚ban-appreject／accept-ending-appeal／receipt，finalSQL跨role-SSO-password-originalbanexpiry回滚及boundedSYSTEM expiry/MOOT通过。
- 完整`build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`以固定`.20261007.1`modulemetadata过，SDK/BFF亦POM-only过；独立opt-in POM-only BFF `bootJar`过。ZIP核验ordinary/host/BFF含V28，仅BFF含SDK及BanController，无测试类。保V1–V27，无SSO编辑／构建启动、生产migration或authoritymutation。
- Node24.19.0/Yarn4.12.0 immutable install/lint/Stylelint/typecheck/staticgenerate与**116unit＋116browser/HTTP**零失败／跳过通过；H新增8unit＋8browser，验strictban-appeal-source-terminalDTO/ETag、exactversion-proof-body-key无pwdclaim、明确create-ownappeal-withdraw-review/selfrefusal、pwd拒绝无returnreplay、conflict无retry、SYSTEMban归因、MOOT/EXPIRED真实回执、privateescapedtext及375px/24px/reducedmotion-keyboard-landscape。外参现有Chromium／`--workers=2`，无retry/timeout变更或工作站路径默认。
- JVM执行出现瞬时Gradle loopbackpreamble及containerpool关闭连接warning，最终报告零failed/skipped；静态生成保已知Windows Nitro file-URLwarning并出现plugintiming提示，生成及实际staticdeep-linkbrowser通过。仅执行观察，非live缺陷修复宣称。

下一所属为完整visitorqualification/contentownerhook、serverlifecycle/reminder-retention，再registeredgame执行及真实SSO/TLS-targethost；本地restrictionACK不满足physicaldisconnect/admissionACK，完整W07/M2未关闭。
