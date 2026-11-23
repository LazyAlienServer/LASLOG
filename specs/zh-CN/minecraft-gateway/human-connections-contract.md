# T02／T14——人类Minecraft连接只读与grant目的主体选择

- 日期：2026-11-05
- 范围：已接受只读consumer及真实backend SQL／当前授权实现，V48／catalog `t02-t14-a1`／50。历史前端fixture与实际PG／HTTP／generatedstatic验收分别记录，不含T03写。
- [English](../../minecraft-gateway/human-connections-contract.md)

当前后续（2026-11-19）：[T03本人结束](own-minecraft-connection-end-contract.md)依已批准本人无额外近期密码政策新增独立own END API。本T02/T14历史切片及前端仍只读，服管历史关联不授写权限、不增加服管结束路由。

## 当前backend与generatedstatic实际验收

V48／catalog t02-t14-a1／50标准build exit0／925.11秒：普通715＋SDK105＋BFF176＋host12＋实际startup1＝1009，failure/error/skip0，22 actionable中9执行13UP-TO-DATE。owning真PG8覆盖150row分页、stored历史owner、retainedserver关联、roleloss/expiry、archived读／ACTIVEpicker、逻辑90d及terminalname最小披露。原CAS并发fixture在放闸前冻结同一inspected version，不改多source政策，仍测onewinner。

真实verifyHumanBrowserFlow modeT02_T14在static709724ba8a7d36e697c0f726fccd2e2b27d7c82e4bb704afa3d0c356875a2184 exit0／59.20秒、1JUnit零fail/error/skip、22check/22unique/42actual请求、businesswrite空。真BFF/PG/HTTPS/static验own/scoped/foreign、UNKNOWN/CLOSED、cursor/tamper/purpose、选人无自动请求后明确targetGET及当前roleloss。身份/native为testseed，不称真人SSO或nativeonline/物理验收。首driver红是baseline误计先前picker响应，仅等选择control可见修同步，不改产品或timeout。safe报告/hash/cleanup在frontend-t02-t14-actual-evidence，backend完整证据backend-t02-t14-evidence；不含T03/T17生产。


## 真实消费者

`/me/access`新增`MinecraftConnectionPanel`，显示当前caller本人已确认归属的保留连接记录。`ServerManagementPanel`新增已选服务器连接历史分区，backend当前权限允许时含archived管理历史，不开放全局主体／gateway查询。`KnownPrincipalPicker`只接已选ACTIVE服务器的`EntitlementGovernancePanel`直接GRANT分支；选择仅填不可变principalId并清旧target／detail／consent（同ID重选也清），仍须原明确target inspect及提交时检查，分页／选人不自动inspect或grant。

不改T01／T16专属功能文件；shared README／fixture只追加。直接复用T16 opaque cursor／time helper，不新增通用分页UI框架。

## 精确只读API

均为既有envelope、no-store：

| 路由 | 投影 |
| --- | --- |
| `GET /api/v1/me/minecraft/connections?limit=20&cursor=...` | 本人已确认归属保留记录，`{items,nextCursor}` |
| `GET /api/v1/me/minecraft/connections/{connectionId}` | 同一当前谓词的本人row详情 |
| `GET /api/v1/servers/{serverId}/connections?limit=20&cursor=...` | 该服真实保留ALLOW关联，不按gateway scope／endpoint绑定推导 |
| `GET /api/v1/servers/{serverId}/connections/{connectionId}` | 同服谓词详情 |
| `GET /api/v1/servers/{serverId}/entitlements/targets?limit=20&cursor=...` | 现有grant管理目的本地`{principalId,displayName}`分页 |

连接allowlist：connectionId、mode PREMIUM／OFFLINE、minecraftUuid、ASCII1–16 exactName、state IDENTITY_CONFIRMED／ENDED、decimal stateVersion、UTC createdAt／confirmedAt／expiresAt、endedAt nullable、physicalState UNKNOWN／PHYSICAL_CLOSED、physicalClosedAt nullable。scoped额外严格echo已选serverId、lastAllowedAt。动态详情／证据不伪strong ETag、不当写许可。

createdAt／expiresAt非null且expiresAt>createdAt；本slice confirmedAt必非null。ENDED有endedAt，IDENTITY_CONFIRMED为null。expiresAt仅标原待确认截止，**不是game lifetime**。UNKNOWN必须null physicalClosedAt，CLOSED必须timestamp；不额外要求physical close等同领域state END。保留记录、ENDED、stateVersion及lastAllowedAt不证明在线／离线、物理到达或当前所在服；lastAllowedAt明确“最近保留的准入允许时间”，不叫last seen。无物理证据就是UNKNOWN。

self以连接当时记录的confirmed principal归属，不按当前同UUID link倒查。scoped只按所选服实际保留ALLOW，不泄其他服历史、不按gateway scope。既有native ended_at+90d私密retention owner不变，不新设历史政策／并发cap；前端只能消费已授权返回记录，不自行证明backend谓词／retention。

picker只principalId及nullable canonical local displayName（原profile规范、最多64 Unicode码点、trim单行无control）；无SSO username／issuer／subject／bio／MC UUID／account／session／permission。null展示UUID，HTML样名字escaped。候选沿原grant管理authority，不限定已持权益者以免阻首次grant；真实target资格仍由独立domain inspect决定。无任意跨SSO搜索／filter能力。

## 共用分页与错误

limit默认20／1–100，前端固定20。连接createdAt DESC／connectionId DESC，picker principalId ASC。backend先auth／retention再keyset limit+1，与T16／T02／T14同一受保护cursor机制，绑定purpose／endpoint／caller／current login／scope／filter／order／limit／process／time generation及原issued+5m期限，续页不延长，不是snapshot或authority。public cursor为1–2048 ASCII `[A-Za-z0-9_-]`，前端不解码。Next替换本页，明确重读第一页restart；不加totalCount／page number／recent100冒充完整。

cursor错格式／篡改／错context／过期400 INVALID_REQUEST，limit越界422 VALIDATION_FAILED，401认证，403 caller限制，不可读server／跨owner／跨server detail统一404，未知依赖503。拒绝清list／detail／旧target inspection，不把未知当空、不自动restart／POST。翻页／换server／section／session清旧selection，generation丢迟到旧scope响应。

## 真实backend所属谓词与目录接入

SQL exact native tombstone JOIN加独立closure ledger，要求stored principal_id／confirmed_at与IDENTITY_CONFIRMED／ENDED；native ended_at+90天逻辑到期先filter，不等worker。private cutoff仅内部传最终time reservation，不序列化。self不随新UUID link owner转历史；scope仅selected server保留actualALLOW EXISTS与其MAX issuedAt，不借operationkey／gateway scope／endpoint。不因END／记录保留推在线。

每页／detail沿当前SSO→login/epoch→platform/profile→ServerAuthority所属owner前后检查。server.session.read为SCOPED_ASSIGNMENT/SERVER/SERVER_ADMIN，resolve接inspect含ARCHIVED currentmanager，explanation真owner available；role expiry传最终deadline，失权旧cursor拒。picker仍ACTIVE GRANT purpose、同issuer knownprofile，terminalname null，选人不grant。

复用T16唯一ProtectedCursor，原始300s期限、purpose/caller/login/scope/filter/order/limit/process-time绑定与保密，无新框架；auth／retention SQL后keyset limit+1。5路由仅GET、requestId／no-store／无ETag；strict重复未知query/cursor400、有效整数越1–100为422。V48只indexes，不改data／旧migration。

真PG150rows100+50／无重复、caller-purpose错用、跨subject/server、ENDED+UNKNOWN／独立CLOSED、archived读但picker拒、roleloss、90d未清前逻辑期、release-reclaim不转历史均已验。catalog50 strict前端201unit/lint/static24routes在709724ba8a7d36e697c0f726fccd2e2b27d7c82e4bb704afa3d0c356875a2184已绿，actualdriver另记录。


## 隐私与非目标

typed decoder仅保human allowlist，不把device／IP原始或masked source／native handle／challenge／token／URL／credential／cookie／SSO sid／gateway标识地址／route／window／operation ID／private owner／SSO profile／跨服enrichment放入DOM／storage／navigation。self及scope分route，不接受client authority claim。backend须先完整接session.self.manage／server.session.read及catalog／source／owning当前检查，导航不授权。

纯GET，**没有disconnect／end／unlink／ban／白名单／SSO命令**，read不额外加近期密码。T03须另冻exact physical impact／password／reason／version／key／receipt才写UI；历史B关联不能用于踢无关健康A。

## 前端证据及后端边界

固定Node24.15.0／Yarn4.12.0：**191单测**（原186＋5 decoder边界）、lint／Stylelint／类型、24路由静态生成通过。**41相关browser**（12新连接／picker＋29原权益／server／workspace）最终零failure／error／skip／retry。覆盖ENDED＋UNKNOWN、丢机器extras、pending期限文案、scope swap、404／403／503、明确成功续页、tamper不自动restart、迟到换服、archived历史、选择／重选清consent而不自动inspect／grant、nullable／escaped name、picker失权、375px大字／reduced-motion／键盘／横屏。

生成`/me/access`及`/manage/servers`经实际隔离HTTP／static fixture、无browser API interception，读取self／detail／scope历史／purpose picker，再仅原明确target GET；**所观测business请求全为GET**，无page error，mobile／static截图已观察。最初缺utility红suite保留；不将fixture当backend／cursor签名／跨主体SQL／native证据。backend实现后追加实际API／PG／current authority／cursor／retention验收；shared status／matrix／catalog／migration由owner统筹。既有Windows Nitro cache-driver warning保留未变。
