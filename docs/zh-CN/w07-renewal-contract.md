# W07-G 成员续期申请

- 日期：2026-10-16
- 状态：本地实现及验收已通过；完整W07/M2及外部SSO/game仍开
- [English](../w07-renewal-contract.md)
- 用户确认：行政移除／本人放弃与关闭待审续期同tx、不加拒绝冷却；自然到期保待审。批准默认无限期，可选更晚UTC期限。

## 规则模型

续期是本人不可变申请，附着于有效定期MEMBER权益，提交窗口`[expiresAt−30个绝对日,expiresAt)`；须ACTIVE/OPEN、本人当前精确规则ack、statement≤2000码点、无同服冷却及SUBMITTED。初始／续期共用同principal/server最多一个pending（因此每权益最多一份）、生命周期／24hreceipt／queue／ownhistory。仅holder提交撤回，无额外pwd；withdraw24h、reject7d且均不缩短原权益。F精确sourcewaiver覆盖两类，不改原终态。

保V1–V26追加V27；application新增可空不可变renewalEntitlementId，组合FK归属holder/server、提交时有限expiry快照、每权益pending唯一，初始为null。receiptfingerprint区分initial/renewal/originalID-revision/rules/normalizedstatement。POST绑定serverIfMatch及expectedEntitlementRevision；replay重授权但不重新提交续期，pending不改expiry。

审核沿实际scope／platform继承、currentactor-targetSSO/member/suspension、自审reason、appIfMatch和firstterminal，无额外pwd。续期另绑定预览的原权益currentrevision，防directextension/expiryworker后静默操作。原权益仍有效finiteACTIVE则同ID延至strictlater或无限期，原source/application/grant归因不变；finalSQL仍须早于**旧**expiry，跨界rollback重查。原权益自然due/EXPIRED则先物化expiry再建新APPLICATION_APPROVAL权益归属本续期，旧记录不复活；已有其他effective权益阻replacement。immutableoutcome记EXTENDED/REPLACED、original/resultID、结果revision/expiry。review-outcome-entitlement/audit-requiredintent同tx；reject不改权益、不授target资格，terminalwinner不改写重授。

adminremove/surrender在同gate/tx将该exact权益SUBMITTED续期改CLOSED/ENTITLEMENT_ENDED，SYSTEMaudit/intent、无新增cooldown，任何失败双方回滚。demotion既有unconditionalowner关闭所有pending并结束成员权益；自然EXPIRED刻意保待审。directextension本身保pending，但后审须currentrevision；原权益已无限期不能再批准。无ban/visitor/game/lifecycle接口。

## API页面

- 既有GET `/api/v1/servers/{server}/applications/me`增`renewalCandidate:null|{entitlementId,revision,expiresAt,windowOpensAt}`，timevarying no-store非permit，pending/history含两类。
- POST `/api/v1/servers/{server}/entitlements/{entitlement}/renewals` strict`{statement,rulesId,rulesVersion,expectedEntitlementRevision,confirmed:true}`＋serverIfMatch/key，无callerholder/actor。
- 既有detail/preview增稳定`renewal:null|{entitlementId,submittedExpiresAt}`及`renewalOutcome:null|{mode,entitlementId,revision,expiresAt}`。续期preview另提供原权益currentstablefact/version，独立变化因此no-store envelope、不用appstrongETag包整个preview；initialpreview不变。
- 续期POST app`/review`额外必填expectedEntitlementRevision，initial保持四字段strictbody；ownwithdraw/rulesack契约不变。
- `w07-g1`新增`server.whitelist.renew` MEMBERSHIP/SERVER_APPLICATION，保owningrules-window-version-cooldown检查，共36定义、candidate只source。

参与页明确选择初始／续期并检查owncandidate/currentrules/version；action-body-target-rules变清confirm/key。警告pending非延期、reject/withdraw不缩原期限、自然expiry仍结束、remove/surrender关待审。管理显示原权益currentrevision及EXTENDED/REPLACED历史结果，明确note-expiry-confirm，无returnreplay/retry/storage；全textescaped并验375px/24px/reducedmotion/keyboard/landscape及旧回归。

## 验收

真实PG V26upgrade/noseed/ownership/appendonly/deferredoutcome；精确30d-expiry/UTC微秒/intake-rules-member-cooldown/onepending/receiptrace-replay；到期前同IDextend、到期后新IDreplacement保oldsource；directextend-currentversion冲突/nohalfapprove/finaloldexpiry-role-targetSSOdeadline；approve-reject-withdraw firstterminal/no缩期；remove/surrender关exactrenewal及requiredaudit-intent回滚；重叠demotion；cooldownunion-waiver。BFF strictbody-ref/CSRF-Origin/version/privacy/defaultoff；front明确checkedworkflow/conflict无auto replay/escaped-mobile、完整回归/module-POM/ordinary-host-BFF隔离，执行后才计数。完整W07/M2及ban-appeal/visitor/lifecycle-reminder-retention/liveSSO-game仍所属。

## 已执行证据——2026-10-16

- **普通420＋SDK适配105＋BFF113＋host7＝645项**，零失败／错误／跳过；G较F620新增21真实PG领域＋4 BFF/PG。所属server/rules/application/review/governance套件122、entry BFF57通过。V26→V27保既有初始statement／currentdirectsource，仅新增null续期字段，不seed outcome或visitor。exact30d提交、归属／intake/currentack/cooldown/onepending、历史receipt与type区分／并发submit、同IDextend保源归因、自然expiryreplacement／worker版本重查、strictlater/indefinite/selfreason、reject/withdraw不缩期、approve-reject-withdraw firstterminal、remove/surrender关续期无新cooldown、重叠demotion、零行requiredintent／replacement/closure回滚及finalsubmit-review oldexpiry-role-SSO deadline均过。
- V27组合来源FK／immutable提交事实／unique pendingrenewal／appendonlyoutcome及renewal-specificextensionref/deferred完整性已验；EXTENDED须同申请／reviewer／extensionrevision，REPLACED须原自然EXPIRED及新审批来源ID。既有directgrant/extend及历史upgrade回归覆盖，无SSO或生产启动／migration／authority mutation；保V1–V27。
- 完整`build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`以固定`.20261007.1`modulemetadata通过，SDK/BFF亦POM-only过；独立opt-in POM-only BFF `bootJar`通过。ZIP核验ordinary/host/BFF含V27，仅BFF含SDK与治理HTTPcontroller，无测试类；ordinary/host仍SDK-free。
- Node24.19.0/Yarn4.12.0 immutable install、lint/Stylelint/typecheck/staticgenerate及**108unit＋108browser/HTTP**通过；G新增8unit＋8browser，验checkedcurrentcandidate/rules/originalrevision、initial-renewalmode reset、source-window-outcome一致、明确submit-withdraw-review、EXTENDED与REPLACED、originalversionconflict无retry、ownCLOSED历史、escapedstatement及375px／24px大文本／reducedmotion／keyboard／landscape。外参选择已支持的现有Chromium和`--workers=2`，无retry/timeout修改或工作站路径落库。
- 首lint与Nuxtgenerate并行时出现生成Nitro全局类型缺失，生成后串行lint通过，无sourceworkaround。首完整108browser一项在续期动作前页面进入可见性超时，随后focused8及最终full108通过，无产品或testtimeout/retry修改；仅记录本地时序观察，不宣称已诊断生产缺陷。已知upstream Windows file-URL cache-driver warning仍在，实际静态deep-link通过。

下一所属为ban-appeal及application/directgrant/admission完整限制、visitorqualification、serverlifecycle/reminder-retention与registeredgame执行；完整W07/M2及真实SSO/TLS-targethost仍开。
