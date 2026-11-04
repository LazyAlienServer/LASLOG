# W07-B 服务器参与者预览与本人规则接受

- 日期：2026-10-14
- 状态：成员预览／本人接受本地切片已实现验证；完整qualification／白名单仍所属后续
- 中英对应：[English](../w07-rules-acceptance-contract.md)
- 依据：[W07-A](w07-server-management-contract.md)、[白名单](whitelist-management.md)、[权限矩阵](permission-matrix.md)、[访客授权 hook](w05-visitor-assignment-contract.md)

## 已交本地切片

先交参与者服务器展示／当前纯文本规则，以及本人明确接受精确版本，再接申请／权益操作。既有管理API仍只供管理范围。用户已选currentmember＋独立合资格visitor受众，本切片交currentmember预览／接受；visitor需完整resourceowner后接入，不将其扩大为全部访客。

已确认前置条件继续分开：当前SSO身份／账号资格与发起本地login、已存在且未暂停／未终态LASLOG profile、当前资源生命周期与所属参与者受众。成员未来可对OPEN服申请，访客另须独立有效server.access.qualify；读取或接受规则不授访客分配、成员、管理员、白名单权益或游戏访问。

本切片的SERVER VisitorResourceOwner保持不可用，直至完整已交qualification/content/entitlement收缩hook及相关执行契约存在。不得通过noop cleanup、fixture或任意资源UUID开启；真实server配置不代表visitor/content/game准入。

## 持久化与事务不变量

保V1–V21追加V22，无resource/role/acceptance seed。以真实principal/server/rule revision持久化不可变本人接受，约束server-rule归属，记录原始接受时间与source；只是确认某份精确immutable正文的历史事实，非可复用授权proof。

锁外querySSO，再exact observation/BFF login-epoch/platformgate/currentprincipal及真实server/currentrule。明确confirmed绑定已检查rules ID/version与strong server If-Match；缺失、旧版、跨server、已替换或未发布版本不得当作当前接受。同一当前版本重授权后返回原始接受，不续期、不加重复记录；required SQL后commit前重查全部当前前置。

resource detail仅稳定resourcefacts/strongETag，requestId放header。本人currentacceptance状态单独no-store业务响应，不放共享resourceETag。本人接口不收principal/actor/role/visitor/whitelist声明。历史ack不能重开已结束关系或绕过当前账号、member/visitor、lifecycle、ban、cooldown。

接受成功、必要最小audit及in-appintent同tx，audit无正文／凭据。规则escaped，链接沿W07-A HTTPS；普通本人ack无额外recentpwd。GET/login/密码返回/refresh均不自动接受，也不自动继续申请。

## 已确认决策——2026-10-14

1. 预览受众为currentmember＋独立合资格visitor，仅展示而非申请资格。管理员不能绕过member/visitor参与者受众。
2. 新版规则仅后续申请／续期／成员邀请附加权益确认使用；发布文案本身不删除、暂停或改变已有白名单访问。immutable接受／申请历史保原版本。规则是server编辑文案，非可执行game行为或自动违规检测。

本地仅交currentack事实，无申请准入检查／白名单数据。后续workflow须按确认版本语义叠加所属authority/lifecycle，中英领域／权限／ADR同记录。

## API与页面契约

- GET `/api/v1/servers/available`：本人参与者范围有界100 `{qualificationOwnerAvailable,items:[{serverId,name,revision}]}`；currentmember活动服，visitorowner不可用则明确空列表；unentered/suspended/terminal仍保护接口拒绝。
- GET `/api/v1/servers/{id}/preview`：裸稳定展示/currentrules/link资源、strong serverETag/no-store/requestIdheader，无role/principal/acceptance/permission字段；missing/inaccessible/nonactive404。
- GET `/api/v1/servers/{id}/rule-acceptance`：本人no-store envelope `{serverId,rulesId:null|UUID,rulesVersion,acceptedAt:null|UTC}`。version0/idnull/timenull表示未发布，非自动接受；替换规则返回新reference且无acceptedAt，旧行保immutable。
- POST同ruleacceptance：严格`{rulesId,rulesVersion:十进制字符串,confirmed:true}`＋checkedstrongIfMatch，必须current且actualserver ownership-ID-version匹配。missing428/stale-weak-wildcard412/foreign-replaced409，无principal输入；普通本人ack无recentpwd。

V22只immutable接受storage/ownershipreference，不登记domain/role。新`server.rules.self.accept` BASELINE/SERVER_PARTICIPANT表示本人在当前参与者受众同意，非server管理／白名单game准入。`w07-b1`25定义、CANDIDATE保CURRENT_RULES_VERSION/confirm-operationguard，不允许platformadmin替人同意；endpoint/explanation共享participantpolicy。安全SERVER_RULES_ACCEPTED inbox及两年成功audit必需同tx；失败mutation90d证据无规则正文。

`/server-rules`独立静态页，工作台入口；read不接受，checkbox/submit绑定已查rulesID-version-ETag。preview与ownstatus版本不同拒绝，读取后发布则submit冲突须freshinspect。已接受显示originaltime而无新submit；selection/session/end/error清checkedfact/confirmation，无storage/retry/autoapplication。escaped正文、HTTPS/noopener-noreferrer。仅login固定返回新增`/server-rules`，无需新passwordreturnslot或evidencewindow。

## 验收

真实PG V21升级无seed、ownership/append-only/uniqueack、当前本人受众及跨人／跨服负例、strictcurrentversion/CAS/noop、接受与发布／platform收缩竞态、最终SQL后SSO-resource期限、requiredaudit-intent回滚及历史不复活。BFF canonicalreferences/types/Origin-CSRF/strongETag及无actor输入；前端实际参与者页／escaped正文／currentversion确认／draft失效／无autoretry-storage／375px大文本keyboard，随后全既有回归与隔离制品。

## 已执行证据——2026-10-14

**普通316＋SDK105＋BFF91＋host7＝519项，零失败／错误／跳过，其中450项PostgreSQL、6项Linux原生。** B较A497新增18真实PG规则／参与者与4BFF PG。currentmember预览区分管理、visitorowner不可用、GET不accept、本人无pwd/currentbody明确确认、原始时间幂等、perprincipalprivacy/stableETag、replacementhistory、crossserver ownership/append-only/unique、malformed/stale/weak/wildcard、unentered/suspension/terminal/SSOoutage、当前member-lifecycle覆盖历史、required audit/零行intent回滚、sameversion并发、真实gatewait发布／member收缩、discovery后lockedpresentation、最终notification跨SSOfreshness回滚、path解释与V21升级无seed均过。旧回归包含V22FK reset及25定义release断言。

普通build、hosttools、module-metadata/POM-only SDK-BFF及独立opt-in BFF bootJar通过；已验ordinary/host无participantcontroller/BFF/SDK，BFF含reviewed固定starter/controller，相关制品皆含V22/corestorage。SDK/hash/version/lock不变，保已应用V1–V21与现交V22；无SSO编辑构建启动／生产grant／livegame操作。

前端**70unit＋70browser/HTTP**及lint/Stylelint/typecheck/static过。B较A64+64新增5participantDTO-transport与1consentsource DTO unit、6browserflow。explicitread/noautoaccept、精确rules-version-ETag-proof、conflict/noretry、escaped/safelinks、unpublished/alreadyaccepted、unavailablevisitor/mismatchedread拒、selection清confirmation/fixedloginreturn、无storage、375px/24px/reducedmotion/keyboard/landscape、生成后`/server-rules`静态深链接均过。browser全量用外参`--workers=2`，无配置retry／timeout放宽，A时序观察保历史。真实SSO-TLS、visitorownerhook/qualification、application-entitlement/cooldown-ban/lifecycle/gameACK及retention不由此关闭。
