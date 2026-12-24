# W07-A 受管服务器配置与固定管理员作用域

- 日期：2026-10-14
- 状态：本地切片已实现并验证；完整W07继续推进
- 依据：白名单/权限矩阵/platformcleanup/W06目录/ADR0001-0003-0006-0023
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

## 服务器空间与展示（V91）

- V91 仅在服务器根记录追加可空公开地址覆盖与有序展示字段，已有服务器默认继承、字段为空；不推断或回填地址，不增权限键，不改创建幂等回执。归档沿用普通配置限制，永久删除随根记录移除。
- `GET /api/v1/servers/{id}/presentation` 使用和 `/preview` 相同的活动服、成员或独立合资格访客读权与最终复核。标准业务信封返回名称、简介、受理状态、资源链接、有序展示字段和 `connectionAddress`。覆盖优先，随后配置的 `laslog.server.default-connection-address`，都没有则为 `null`。不读取网关内部端点、不做 DNS 或网络查询。此响应 `no-store` 且没有 ETag；规则预览及管理详情维持强 ETag，不含随环境改变的生效默认值。
- `PUT /api/v1/servers/{id}/presentation` 完整替换 `{connectionAddressOverride,displayFields:[{label,value}],confirmed:true}`。`null` 表示继承，显式空字符串或无效地址拒绝；地址为 ASCII 主机名、IPv4 或带方括号的 IPv6，可带有效端口，不接受 URL。最多六条纯文本字段，名称 1–64、内容 1–256 Unicode 码点；首尾空白归一后名称不分大小写唯一，并保留提交顺序。
- 写入沿用 `server.profile.update`、当前授权、来源和服务器锁顺序、`If-Match`、明确确认和配置审计通知，无额外近期密码。缺失版本 428、弱标记或旧版本 412。相同规范值及顺序无变更；实际变更原子递增服务器版本并写 `SERVER_PROFILE_CHANGED`，审计不复制展示文本或地址。管理详情及配置更新返回独立的 `presentation`（原始覆盖值和字段，不含生效默认）。
- 概览调用公告和投票所属服务，分别在现有列表加 `scopeKind=SERVER&scopeId={id}&view=SERVER_OVERVIEW`，不带归档、分页或游标参数。按本域权限返回最多三条已发布公告或生效开放投票；无续页，完整浏览沿用原分页。活动、规则、权益和申诉保持各自权限与命令；页面不会组合出新的命令资格。

## 已执行证据——2026-10-14

已执行验证与局限见[阶段实现记录](../implementation/servers/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
