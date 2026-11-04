# W07-A 受管服务器配置与固定管理员作用域

- 日期：2026-10-14
- 状态：本地切片已实现并验证；完整W07继续推进
- 英文：[W07-A](../w07-server-management-contract.md)，依据白名单/权限矩阵/platformcleanup/W06目录/ADR0001-0003-0006-0023
- 用户确认：名称1–64码点/可选简介500/版本化纯文本规则10000/最多20条label64+HTTPS2048链接；create/admin任免须原login近期密码，普通profile-rules-link编辑不额外要求。

## 范围

真实persisted server锚点、management-only list/detail、profileedit/immutable规则/ordinarylinks、明确固定Server Administrator grant-revoke-expiry及platform降级cleanup。create ACTIVE/PAUSED，无admin-whitelist-credential-game seed；name展示非unique routeidentity。此切片无application/intake-open/archive-delete/gateway/rulesacceptance endpoint，配置非Minecraft provision或game授权；后续lifecycle须完整application-entitlement-game效果才成功。

只读管理范围：currentordinaryplatformadmin有界100全部server，currenteligiblemember+effective Server Administrator仅匹配scope，其他onboarded用户managedlist空，missing/inaccessible detail404。普通member/visitor展示、规则接受/contentadmission归后续，不能由管理读取推导。server visitor owner保持不可用至完整qualification/content/entitlementhook实现。

fixedserverrole不可委派、无platform/project权限。仅ordinaryplatformadmin明确任命known当前eligiblemember、可选绝对UTC/reason-confirm；serveradmin不能自任/任同级，platformfallback故无serverlastadmin要求。ended/expired终态、新grant先对账旧due、不复活。suspension覆盖storedassignment，memberdemotion原子结束；无SSOlifecycle自动转移。

## 持久化、锁与证据

保V1–V20追加V21。server/profile revision/currentrule ref/immutable rules-bodyversion/orderedlinks/serveradminassignment-history/24h create receipt。fingerprint归一name-summary；replay重授权返回同reference，不新增server。UTC24h用绝对24小时SQL interval，非UTC/DST会话仍为24h。首有界切片最多100服务器、每服100条assignment历史，溢出不可用而非截断cleanup/history；无legacydata-permission-proxy seed。

锁外SSOquery→exactactor-target→BFFmarker-sid-login-epoch→可选原loginpwd→platformgate→server/profile/assignment→audit-outbox。首单实例mutation全exclusiveplatformgate，detail/write查当前scope与deadline，高风险targetpin issuer-sub/profile/version。strongETag detail只resourcefacts无varyingrequestId/peruserALLOW；create以外write须If-Match。stale拒、同normalizedprofile/link/rules noop；rolechange/cleanup同时advance serverrevision/platformrevision，收缩先后续请求。

create/ordinary/rolechange两年安全audit+notificationintent同tx，audit不复制rules-profile-linktext，requiredhistory-intent/expiry失败rollback，PENDING非delivered。expiry SYSTEM/nullsubject固定EXPIRATION，行政removal/MEMBERSHIP_REMOVAL不同。registry迁移登记`servers`并提供ownerBean（HTTP默认关闭仍需cleanupowner），missingowner不可空impact；现participant完整覆盖已交serverrole，未来W07关系启前扩展完整effects。无锁内SSO/gateway/OS I/O。

## API

- GET `/api/v1/servers`：本人可管理列表最多100与资源revision，无player/application/networkrecord。
- POST `/api/v1/servers`：`{name,summary:null|string,confirmed:true}`＋Idempotency-Key，ordinaryadmin/recentpwd。
- GET `/api/v1/servers/{id}`：授权管理detail/strongETag/no-store，name-summary-state-PAUSED-currentruleversion/body-links。
- PUT `/api/v1/servers/{id}`：`{name,summary,confirmed:true}`＋If-Match，server.profile.update。
- POST `/api/v1/servers/{id}/rules`：`{text,confirmed:true}`＋If-Match，server.rules.manage/newimmutableversion。
- PUT `/api/v1/servers/{id}/resources`：`{links:[{label,url}],confirmed:true}`＋If-Match，server.resources.manage，HTTPS/no userinfo-control，escapedlink不fetch/embedremote。
- GET `/api/v1/servers/{id}/administrators`：管理scope内minimal assignmentreference/principalId/state/deadline。
- POST `/api/v1/servers/{id}/administrators`：`{principalId,expiresAt:null|UTC,reason,confirmed:true}`＋If-Match，platformonly server.administrator.manage/recentpwd。
- POST `/api/v1/servers/{id}/administrators/{assignmentId}/revoke`：`{reason,confirmed:true}`＋If-Match，同platformgate。

strictJSON/UUID-UTC/types/Origin-freshCSRF，无client scope/actor/admin/credential声明。scope取actualstorage/assignment。目录升级`w07-a1`加5implemented serverkey/domain source evaluator；管理可SYSTEM_ROLE继承或SCOPED_ASSIGNMENT，不需visitorgrant。解释仍currentpath-source非command，planned/membercontent/visitor/game路径继续所属。

list/create/administrator使用标准business envelope；strongETag detail及profile/rules/resources更新返回裸`Detail`资源，varyingrequestId仅header。missingIfMatch428、stale/weak/wildcard412，path canonicalUUID及strictbody拒shortreference/coercion。通知kind SERVER_CONFIGURATION_CHANGED、SERVER_ADMINISTRATOR_CHANGED，recipientinbox仅安全kind/time。

## 页面验收

明确list-select-detail/version编辑；create/role须confirm/pwd，普通edit明确confirm+checkedETag。draft/action/target/version变清confirmation，冲突未知须重新inspect/noautoretry。profile/rules Vueescaped，HTTPSlink noopener/noreferrer，无UUID玩家target或旧gatewayconfig。intake-whitelist-game/archive-delete未可用明确说明；375px大文本/reducedmotion/keyboard。

`/servers`独立静态管理页，工作台有入口。login/recentpwd返回白名单与V21 custody约束仅新增此固定localroute；密码返回不执行pendingcommand。sessionend/unmount清draft/checkedauthority，未知结果在明确重查或draft变更前保同一内存createkey；无持久browserdraft/credential/permissioncache。

验PG create-keyrace-upgrade-noseed、scopedinheritance/crossserver/member-suspend-SSO-pwd-expiry、immutablerules/CAS-duplicate-types-noop、link/auditprivacy、history-outboxrollback、锁等deadline、concurrentgrant-revoke-expiry、完整demotionimpact-cleanup/目录scope；BFF strict/CSRF-Origin-ETag，front escapedrender/draftconflict-noauto/mobile。realSSO-TLS/playerqualification-whitelist-rulesacceptance-contentadmission/lifecycle/gameACK/retention仍所属。

## 已执行证据——2026-10-14

**普通298＋SDK105＋BFF87＋host7＝497项，零失败／错误／跳过，其中428项PostgreSQL、6项Linux原生。** A较C470新增22真实PG领域与5BFF PG。create/key竞态及replay重授权、精确scope/继承/不可委派、Unicode/link界限及privacy、immutable规则/noop/CAS、暂停恢复、terminalexpiry/regrant、有界expiry/history-intent回滚、多服demotion/postcondition/真实platformrevision、真实gate及最终notification等锁deadline、role读取后list/detail期限、canonicalroutes/Origin-CSRF-IfMatch、V20升级无seed/DST24h均过。旧V13→V14无domain测试明确target14；生产V21保required `servers`登记。旧回归纳入新FK清理fixture，全执行。

module-metadata/POM-only SDK-BFF、独立opt-in BFF bootJar及ordinary/host/BFF制品隔离过，同一固定SDK/hash/version/lock。未编辑构建启动SSO或生产mutation。V1–V20未改，现交付V21亦须保留。

前端lint/Stylelint/typecheck/static及**64unit＋64browser/HTTP**通过；A新增8server DTO-transport unit、1继承source DTO、9serverpage browser、1server解释browser。规则escaped/safeHTTPS、明确checkedETag/confirm/draft变更、pwd拒绝返回无replay、同key手动create、rolegrant-revoke、冲突noautoretry、未知ETag、scopedcontrols及375px/24px/reducedmotion/keyboard/landscape已验。证据仅本地配置角色，不代表完整W07/M2或真实SSO-game验收。

browser运行记录：首次10worker完整64项通过；加入生成后`/servers`深链接断言的随后完整复验有4项既有entry/session可见性等待超时，其中一份失败snapshot已含预期状态。最终完整`yarn test:browser --workers=2`为64/64通过，含生成后静态深链接。此次复验未改product、加testretry/断言timeout或持久工作站并发配置；是测试时序观察，不宣称生产bug修复。
