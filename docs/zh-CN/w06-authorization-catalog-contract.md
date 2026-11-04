# W06-C 共享能力目录、当前权限评估与解释

最新[W07-H](w07-ban-appeal-contract.md)本地已验`w07-h1`/39定义，actualban管理／appealreview scopepath及本人appealbaseline；candidate保currentScope/selfconflict/exactban-appealversion/reason-confirm/operation-specificpwd，非gamegrant。create无额外pwd、lift/ACCEPT要求，旧G及此前证据历史。

最新[W07-G](w07-renewal-contract.md)为`w07-g1`/36定义，新增ownmember `server.whitelist.renew`sourcepath；candidate保原权益sourceRevision/currentrules-window/OPEN-onepending-cooldown/confirm及owningreview-expiryeffect，无identityToken/explanation/pending申请授whitelist/gameadmission。下文F及更早release证据历史。

最新[W07-F](w07-extension-cooldown-contract.md)本地已验`w07-f1`/35定义，加入currentscope／继承权益延长及platformonly exactcooldown结束；extend保version-target/reason-confirm/deadline，cooldown另保原login近期pwd及exactsourceDigest。CANDIDATE仍只source，非可复用admission/gameALLOW，下文E/D/C/B/A为历史release。

当前[W07-D](w07-whitelist-review-contract.md)`w07-d1`/30定义接actualfixedscope/平台继承memberreview；candidate只source非target资格／terminaldecision／game许可，exactappversion/selfreason/currentSSO-roleexpiry/confirm/原子review-entitlement按D，旧C/B/A历史。

当前[W07-C](w07-whitelist-application-contract.md)为`w07-c1`/29定义，actualintake管理/memberapplicationsource/ownhistory-withdraw；CANDIDATE仍sourcepath而保currentrule/intake/onepending/cooldown/ownership/version-confirm-operation，非whitelist/game。下文B/A/C总数历史。

最新[W07-B](w07-rules-acceptance-contract.md)为`w07-b1`/25定义，新增本人ruleack BASELINE/SERVER_PARTICIPANT、当前受众及精确currentrule operationguard；非admin／替人同意／白名单game。下文C/A保历史release证据。

当前release更新：[W07-A](w07-server-management-contract.md)将runtime/client目录升级`w07-a1`/24定义，加入actualserver管理/create/platform-role路径、SYSTEM_ROLE继承与SCOPED_ASSIGNMENT。下文`w06-c1`/19定义为C历史验收，CANDIDATE语义及visitorowner隔离不变。

- 日期：2026-10-14
- 状态：共享目录/platform来源执行检查/path-specific解释及BFF-Nuxt已本地验证；actualresource/full授权接入仍所属
- 英文：[W06-C](../w06-authorization-catalog-contract.md)，依据permission matrix/W05/W06-A-B/ADR0003-0006-0018-0023

## 范围与含义

发布受控immutable定义由实际platform/self enforcement、访客key验证、目录展示与解释共享。首批profile.self.read/update、notification.self.read、authorization.self.explain；platform邀请/visitor-access/member/suspension/admin管理及platform.authorization.explain；7固定visitor能力；planned platform.content.read/project.create成员能力。共19定义，无任意permission/role创建、Recovery Administrator继承。

metadata给出稳定key/source/权威scope/visitorgrantable/delegation/实现path/supportingcapability。self/platform来源已实现，resource key只描述VISITOR_ASSIGNMENT路径；member/owner/scopedrole/platformadmin资源继承须actualdomain完整契约，当前不可用。planned不产生候选authority，production owner仍absent。catalog/Token/frontend/ID不授authority。

公开解释用CANDIDATE/DENIED/UNAVAILABLE：CANDIDATE仅说明evaluatedPath当前候选权限存在，不是完整command准入或可复用ALLOW。remainingchecks保留owning operation validation/currentfacts/confirmation-version-audit/具体动作近期密码。不检查其他browser密码证据、不创建窗口。poll.vote需独立同poll poll.read；server.access.qualify仅资格非whitelist/game。

目录版本`w06-c1`，source分类BASELINE/MEMBERSHIP/SYSTEM_ROLE/SCOPED_ASSIGNMENT/VISITOR_ASSIGNMENT/SERVICE_ASSIGNMENT；首implemented path SELF/PLATFORM_ADMIN/VISITOR、MEMBERSHIP_PENDING不可用。19定义不代表完整V1矩阵已实现；VISITOR拒绝只说明该路径，不代替尚未实现的member/owner/admin其他路径。不改变grant/delegation/inheritance规则。

## API与隐私

- GET `/api/v1/authorization/capabilities`：currenteligible已入站browser，`{catalogVersion,capabilities:[{key,source,scopeType,visitorGrantable,delegable,path,implemented,ownerAvailable,requiredCapabilities,remainingChecks}]}`；固定定义无peruserALLOW。
- POST `/api/v1/me/authorization/explain`：精确`{capability,resourceType,resourceId:null|UUID}`，SELF null为本人profile，PLATFORM必须null；resource传实际ID/type，非client assertion scope。
- POST `/api/v1/admin/authorization/explain`：另known LASLOG principalId；currentordinaryadmin/platform.authorization.explain，无SSO adminsearch/冒用目标login。unknown/crossissuer/unentered404，targetaccount锁外query。成功90d固定audit，无body/resourcecontent/credential。

POST沿Origin/freshCSRF，无mutation/autoretry。结果`{catalogVersion,capability,evaluatedPath,decision,reason,sources,scopeType,scopeId,dependencies:[{kind,revision}],recheckAt,remainingChecks}`。revision精确decimalstring，recheckAt不晚于锁定SSO/调用者login/supportdeadline，不延长grant。source仅类别，不给assignmentID/role-auditreason/SSOepoch-version/别人private text-session-password。

resource拒绝将missing/inaccessible/closed/unmatched统一RESOURCE_ACCESS_NOT_ESTABLISHED，不给私有scope/resourceversion。owner缺失UNAVAILABLE非假DENIED/CANDIDATE。candidate时actualowner导scope/lifecycle/admission并pinversion，broad由childstorage/direct精确resource。overlap是union、保indefinite/later support。解释仅时点display，执行须owningtx重授权。

dependency kind为PLATFORM/PROFILE，positivevisitor另RESOURCE/SCOPE；poll.vote独立read另SUPPORT_RESOURCE/SUPPORT_SCOPE。denied/unavailable只platform/profileversion、nullscope。前端拒unknown/duplicate/wrongsource定义、delegation/visitorgrant声明、漏executionchecks、ALLOWED/allowed、错误source/scope、不安全integer及拒绝时private resourceversion。recheckAt到期提示失效，须明确新查询。

## 事务与接入

锁外SSOquery→exactobservations→发起BFFmarker-sid-login-epoch→sharedplatformgate→有序caller/targetprofile SHARE→actualresource/assignment→可选最小解释audit。工作后重查identity/SSO/login/resource/support，无锁内remote/脱离cacheddecision。platform/profileversion来自实际PG；业务服务继续target-impact-lastusable-password-confirm-version-audit-outbox，并共享发布capability/sourcepolicy。访客执行与解释共用resource-admission-effectivesupport谓词。

实际共用sourcepolicy的服务为邀请admin检查、ownprofile read/update、notification owner检查、visitor管理admin检查。VisitorCapability初始化校验7key/scope与共享定义一致，assignment/invite验证不能静默与目录分叉。其余治理/recovery保留已有完整owningchecks，不用一项泛化policy替换具体业务规则。

无需migration/seed，复用V1–V20/mappers/facts。route沿显式onboarding/BFF，普通产物仍拒绝。无新role-definition/assignment/domainresource/通用member-admin resource evaluator/cache/持久decisionreceipt/gameACK。

## 页面与验收

workspace明确load目录/本人解释，普通admin可明确known target。draft/target/capability/resource变清结果；failure/sessionend/unmount拒lateoutput。planned/unavailable如实展示、candidate与完整执行分清，无autoexecute-reauth-retry-storage。375px大文本reference/dependency换行，沿现style/label/status/error/keyboard。

验catalog/source/scope/unknownkey、实际platform enforcement、无fixture-identity-Recovery授予/selfowner/admin othertarget权限隐私、missing-resource/admission/poll依赖、expiry-overlap-reduction、真实version/freshness锁等后检查、audit rollback/textprivacy；BFF strictJSON-Origin-CSRF-defaultdeny与front DTO/noALLOW/draft invalidation/fault/mobile。actualdomain/scopedroles/eligibility/memberbaseline/liveSSO-TLS-game/完整lifecycle仍所属gate。

## 已执行证据——2026-10-14

**普通276＋SDK105＋BFF82＋host7＝470项，零失败/错误/跳过，其中401项PostgreSQL、6项Linux原生。** C较B449新增4catalog-source JVM、12PG解释/policy、5BFF PG。完整普通/host/SDK/BFF、POM-only SDK/BFF与opt-in BFF bootJar过，固定SDK/hash/version/lock不变；无migration/schema-data-role seed，已应用V1–V20不改。

PG验目录无seed/private text、realadmin-member/selfowner、own-othercaller/known-target/audit retention、targetdeny保inspectorlogin、missing-closed-unmatched同拒绝、真实childscope、poll独立read及完整proofversion、overlaplater/revoke-expiry、missingowner/qualification非game、platformgate减权锁等、profilerowwait跨SSOfreshness、required audit failure rollback。BFF验exactJSON/拒coercion/CSRF-Origin/onboarding-defaultdeny/currentordinaryadmin、otherprivate-session evidence不泄露、resource unavailable/pwdgate保留、suspendedrequester拒。

前端lint/Stylelint/typecheck/static generation与**55unit＋54browser/HTTP**过；新3DTO/4browser覆盖exactmetadata/noALLOW/不漏checks/安全version/无拒绝privatefacts、明确readonly/no businessexecution、target-draft变清结果、dependencyfail/no retry及375px/24px文本/reducedmotion/keyboard details。沿已有semantic tokens/control，无新externalfont-asset/runtime依赖。Nuxt Windows cache-driver warning为原staticgeneration观察，实际built loading过。

复现Java21/Docker build/hostToolJar/verifyHostTool/verifySsoSessionAdapters/verifySsoBffRuntime、POM-only SDK/BFF及独立opt-in bootJar；front README适用。下一所属为真实server/resource授权及operation契约；通用跨域member-owner-scopedrole-service evaluator/revisioncache/full lifecycle/liveSSO-TLS-game仍待，不称完整W06/M1/live。
