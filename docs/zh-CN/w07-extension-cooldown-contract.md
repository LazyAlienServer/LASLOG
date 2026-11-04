# W07-F 成员权益直接延长与精确冷却治理

[W07-P](w07-business-text-retention-contract.md)治理历史延长／豁免理由：延长按精确来源待办解决+两年，reason可NULL且明确reasonExpired，固定续期默认码保留；豁免沿原两年历史，精确来源digest冷却事实不变。不新增延长豁免或人工文字编辑权限，下文为当时历史证据。

- 日期：2026-10-16
- 状态：本地实现与验收已通过；续期申请生命周期仍是下一所属切片
- [English](../w07-extension-cooldown-contract.md)
- 用户确认：直接延长不额外要求密码；提前结束冷却须发起browser/login近期密码15分钟；有效定期权益允许改为无限期。

## 范围

实际服务器管理员或平台继承可带必填单行理由≤512字符、明确确认和权益strong If-Match延长有效MEMBER权益。只限有期限且当前有效的ACTIVE记录：新到期晚于旧到期，或明确null改为无限期。无限期无须延长；相同／更早时间以及任何终态或已到期记录均拒。原ID/source/application/grant归因不变；独立不可变延长证据记录actor/前后到期/time/revision，原申请批准及授予事实不改。PAUSED申请入口不阻此独立管理操作；不替目标接受规则、不改成员、不解除冷却、不授visitor/gameauthority。

延长如directgrant重查目标当前SSO/member/nonterminal/nonsuspended；actor SSO/login/epoch/scope与target观测在事务前取得。平台exclusivegate、orderedprofiles/server/权益锁、IfMatch、延长/history/audit/requiredintent同tx。最终SQL后仍须早于原到期，不能跨expiry复活；expiryworker/remove/surrender/demotion同gate串行。无自动retry，通知投递不代表操作成功。

仅当前普通可用平台管理员可提前结束同principal/server申请冷却。新key `server.whitelist_cooldown.end`为SYSTEM_ROLE/SERVER_PLATFORM_ADMIN，不授scope/delegable/visitor。须known目标、ACTIVEserver、原login近期密码、理由、明确确认、server IfMatch及精确已检查sources摘要。目前来源WITHDRAWAL24h、REJECTION7d、ADMINISTRATIVE_REMOVAL7d；仅豁免这些exactimmutable sourceID，后续来源即使同timestamp仍生效。不改application/entitlement原结果或endedAt。无有效cooldown、来源变更／过期、digest/version不匹配均拒；不授申请／权益／成员／ban绕过。selftarget同平台条件允许。

## 持久化与API

保V1–V25追加V26。仅允许有证据的ACTIVE→ACTIVE到期延长/revision+1及既有终态转换；deferredextension证据一致、appendonlyhistory、actor/source/scope归属和unique权益revision防半写。独立appendonly cooldownoverride事件／来源表保理由，不入generic audit或通知；既有cooldown查询仅忽略明确waived sourceID，无timewatermark误豁免未来事件。每项mutation的安全audit/站内intent及server/platformrevision同commit；既有finiteexpiry/demotionowner覆盖延长记录。

- GET `/api/v1/servers/{server}/entitlements/{id}/extensions`及本人`/extensions/me`：授权exact记录recent100不可变延长事实，不泄露其他holder历史。
- POST exact权益`/extend`：strict`{expiresAt:null|futureUTC,reason,confirmed:true}`＋entitlementIfMatch，无额外pwd；返回原stable detail的新version/expiry。
- GET `/api/v1/admin/servers/{server}/cooldowns/targets/{principal}`：platformonly no-store envelope内`{principalId,serverId,serverRevision,cooldownUntil,impactDigest,sources}`；来源到期独立于serverrevision，不发resourceETag。sources为exactactive-unwaived`{kind,sourceId,endedAt,cooldownUntil}`最多100，溢出unavailable不截断。POST同时绑定serverRevision为IfMatch及精确来源digest，无cache/ALLOW。
- POST同target`/end`：strict`{reason,confirmed:true,expectedImpactDigest}`＋serverIfMatch＋近期密码，返回非授权`{overrideId,endedSources}`回执；本人申请status重查剩余cooldown及资格。

目录`w07-f1`增加`server.whitelist_entitlement.extend`（SCOPED_ASSIGNMENT/SERVER_ADMIN、无pwd）及`server.whitelist_cooldown.end`（SYSTEM_ROLE/SERVER_PLATFORM_ADMIN、specificpwd），共35定义；candidate仅source，version-target-reason-digest-pwd-finaldeadline仍所属command。

## 页面与验收

延长须exacttarget/detail检查、显示旧expiry及明确无限期选项、reason-confirm/escapedhistory。platformonly冷却控件先查target/server/sources/deadlines/digest再reason-password-confirm，return无autoexecute。target-action-body-version变清confirm，error重查无retry/storage；成功失效依赖的申请／权益快照。native label/375px/24px大文本/reducedmotion/keyboard/landscape同验。

真实PG覆盖V25upgrade保direct+approval归因无seed、strictlater/indefinite/terminal不复活、currenttarget-scope、duplicate-version/expiryworker-remove-demotion竞态、extensionhistory与constraints、required零行audit-intent回滚及final role-SSO-oldexpirydeadline；cooldownunion/exactwaiver/new同time来源/旧终态不改/expiry-digest-CAS/pwdlogin隔离/requiredeffect回滚。BFF strictJSON-UTC-canonicalUUID/CSRF-Origin/defaultoff/privacy/ETag；front明确检查无pwdclaim/replay/conflict、escapedreason-mobile、旧回归及制品隔离。执行后才计数。

F不交renewal申请提交／审核／撤回／30d窗口及到期前后批准分支；其下一冻结契约消费本切片保历史延长基础。ban-appeal/visitor/lifecycle/game/retention/liveSSO仍所属。

## 已执行证据——2026-10-16

- **普通399＋SDK适配105＋BFF109＋host7＝620项**，零失败／错误／跳过。F较E594新增22真实PG领域＋4 BFF/PG。server规则／申请审核／权益治理套件101、entry BFF/PG53全过；V25→V26保既存directsource ID/expiry/归因且无extension/override seed，既有approval升级fixture也原样通过V26。strictlater/indefinite/不可缩短复活、currentScope/platform/memberTarget、并发extendCAS、最新expiryworker、重叠demotion、exactsource cooldownunion-waiver/后续同time事件、来源归属／appendonly/deferredevidence、零行回滚及finalSQL跨role-SSO-oldexpiry-password-sourceexpiry边界通过。
- 完整`build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`以固定`.20261007.1`modulemetadata通过，SDK/BFF亦POM-only通过；独立POM-only opt-in BFF `bootJar`通过。ZIP核验ordinary/host/BFF均含V26，仅BFF含SDK和治理HTTPcontroller，无测试类。ordinary/host仍SDK-free，保V1–V25，无生产启动／migration。
- Node24.19.0/Yarn4.12.0 immutable install、ESLint/Stylelint/typecheck/staticgenerate及**100unit＋100browser/HTTP**通过；F新增8unit＋8browser，验明确extension/indefinite选择／版本、canonicalUTC微秒比较、私有historyescaped、platformonlycooldown/digest/serverrevision、畸形快照／conflict／pwd拒绝／return无replay、ownhistory归属及375px／24px大文本／reducedmotion／keyboard／landscape。最终完整browser外参选择已支持的现有Chromium与`--workers=2`，无retry/timeout修改或工作站路径默认落库。
- 开发中PG拒绝IF内未括号CASE及局部`state`歧义，V26交付前修复并重跑真实migration/domain。deferredconstraint负测改验JDBC rootcause，不要求与autocommit相同wrapper、不加PGdriver编译依赖；临时debug已清。既有upstream Windows Nitro file-URL cache-driver warning仍在，静态deep-linkbrowser通过。

仅本地domain/BFF/UI验收，renewal申请生命周期、registeredgame物理执行、完整visitor-ban/serverlifecycle、retention及真实SSO/TLS-targethost仍开，未关闭完整W07/M2。
