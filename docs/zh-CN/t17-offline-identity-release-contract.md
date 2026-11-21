# T17——本人OFFLINE身份明确释放消费者

- 日期：2026-11-05
- 范围：已接受OFFLINE-only exact-owner释放，backend／UI本地实现，已验真PG／HTTP／generated static及固定实验P／Limbo／protocol758 native。**整体T17仍partial**：PREMIUM解绑、legacy reset／mode／冲突政策及受支持provider／真人／SSO验收仍独立未完。下方带日期前端切片保历史范围。
- [English](../t17-offline-identity-release-contract.md)

当前后续（2026-11-19）：[PREMIUM精确解绑](t17-premium-identity-release-contract.md)独立已批准/实现，一个确认及既有近期密码。本OFFLINE历史切片、save交接双确认、wire/key历史均不变；legacy route管理仍独立。新源码/实证只归PREMIUM合同，不倒贴历史OFFLINE证据。

## 页面与当前授权

`/me/security`保留T16本人身份／账号只读清单，仅OFFLINE行可以选择`OfflineIdentityManagementPanel`。选择，包括重复选择同一UUID，均创建没有详情和确认的新内存panel；PREMIUM无管理按钮。不补名字、不以SSO删除代替、不改浏览器生命周期、不增能力key。最初consumer证据为`t16-a1`／49；后续T02／T14集成与真实T17验收使用`t02-t14-a1`／50，仍复用`minecraft.identity_link.self.manage`。

选择不是授权或释放前检查，必须明确GET `/api/v1/me/minecraft/offline-identities/{identityUuid}`，取得当前本人ACTIVE OFFLINE的`{linkRef,mode,identityUuid,state,revision,linkedAt}`。不得将身份UUID当linkRef或版本，不伪造ETag／If-Match。decoder仅保allowlist字段，错mode／目标／状态／reference／十进制版本／时间均拒。backend当前BFF／SSO epoch／login／platform／owner检查及foreign／PREMIUM／missing通用404为权威，不泄后来owner。

OFFLINE backend接入后能力label区分本人绑定读与需发起login近期密码／存档交接确认的明确释放，不改通用read metadata／key／catalog／remainingchecks。`MINECRAFT_OFFLINE_IDENTITY_RELEASED`仅安全事实通知，不称物理关闭／清档，仍须明确查原operation。post-label lint／style／types、201unit／0fail／skip、24route build及49focusedbrowser／0fail／skip／flaky通过；既有notice隐私／已读case丢raw reason／owner／secret且不发release。该前端历史snapshot freeze8292e14046c2f49400f05f9ca1db2af868b4fee039dc4d9a7bfb86b263e689d8，当时未重跑BFF／PG／native。较早human T17_OFFLINE actual用709724ba8a7d36e697c0f726fccd2e2b27d7c82e4bb704afa3d0c356875a2184；后来独立actual native如下用8292，均不改旧report。

## 存档交接双重明确确认

页面先显示精确OFFLINE UUID，另列本次读到的linkRef／管理版本、绑定本地时间和原UTC。警告说明：后来用新挑战认领者可能取得原背包、末影箱、进度、角色存档。LASLOG不自动清空、隔离、迁移存档，不额外封存角色，不转移LASLOG账号／角色／白名单／按账号封禁；服务器清档须另走服管流程，不是解绑副作用。

两个独立原生checkbox默认未选：接受交接后果；确认只释放已检查的本人OFFLINE绑定。新命令仅内存生成随机key，body严格为：

```http
POST /api/v1/me/minecraft/offline-identities/{linkRef}/release
Idempotency-Key: <new key>
X-CSRF-TOKEN: <fresh existing proof>
Content-Type: application/json

{"confirmed":true,"saveHandoverAcknowledged":true,"expectedRevision":"0"}
```

复用既有CSRF／精确Origin，不加reason、MFA、If-Match或替代密码政策。backend要求发起login内900s近期密码；密码只在SSO输入，返回仍用已接受安全`/me/security`，绝不恢复或重放命令。重读、选择、session失效、提交、失败均清两个确认。

## 原释放回执与首次回复未知

成功data为`{operationRef,linkRef,mode:"OFFLINE",identityUuid,state:"RELEASED",revision,releasedAt,repeated}`。decoder核对同一已检查identity／link、管理版本恰好+1、时间及replay boolean。沿用`X-Game-Execution`区分202pending和200，但都不证明物理关闭。原回执仅证明原释放事实，不代表后来再次认领后的当前归属。

没有自动POST重试、导航／storage命令编码、localStorage／sessionStorage持久化、猜测operationRef或reload恢复。网络／5xx／畸形成功未知只在组件内存保原linkRef／版本／key。未收到operationRef前，只能明确安全重读当前UUID详情，或**重新勾选两个确认**后同原key重试。重读404不把原命令改成新绑定；retry严格原body／key，在当前授权／近期密码检查下仅返原事实，不能释放／认领后来新绑定。可见“放弃内存原释放命令”只清内存，不声称撤销可能已提交操作。

已知403／404／409拒绝清旧详情和确认；管理版本冲突为409 `VERSION_CONFLICT`，不是412。inspect或operation status遇403清receipt／outcome／原命令／全部确认，但不当logout、不触发session GET。401清panel并请求既有权威当前浏览器session GET，不猜命令成败、不重发。generation及unmount清理阻止离开／重选／session变化后的迟到GET／POST重建状态。变更／未知／拒绝失效兄弟session／identity快照，不卸载发起panel：child在active inventory row之外，保原未知命令或安全原actor回执。释放后本地清active行，不自动GET inventory／status；后续当前link404也不清已知operationRef。明确重读inventory或重选才主动丢弃旧panel。

## 独立operation物理结果

只有已知回执才允许明确GET `/api/v1/me/minecraft/offline-unlink-operations/{operationRef}`。独立typed decoder核对原operation／link／identity／revision／releasedAt，保留两个不同维度：

```json
{"execution":{"state":"APPLIED","pendingCommands":"0","appliedCommands":"1"},"physical":{"state":"UNKNOWN"}}
```

计数仅本operation捕获指令，不是主体累计执行。`APPLIED`不推导物理关闭。`UNKNOWN`仍明确未知；`PHYSICAL_CLOSED`必须backend对所有需关闭exact owner已有接受关闭事实；`NOT_REQUIRED`为backend声明本operation无物理关闭必需指令，不从任一计数推导。FENCED／DB END／入队／HTTP200均不是关闭。重读先清旧物理结果，不可用／畸形／到期不会留绿色旧结果。最小原actor读取不再需近期密码、不泄后来owner；backend90d保留与safety pin不能因status到期擦pending／未ACK工作，404不当cleanup或复用key许可。

`offline-identity-release.ts`不调用累计`fetchGameExecution`，不将scope counters解释为物理证据；仅复用既有execution header传输及安全时间格式／验证helper。

## 证据边界

`tests/fixtures/offline-release.mjs`是cookie隔离的测试fixture，不是runtime owner store。browser负例可拦截API操练消费者状态；生成static smoke走18091与fixture BFF真实隔离HTTP，无业务拦截，但APPLIED／physical UNKNOWN仍是**synthetic fixture事实**，不是backend事务、gateway ACK、native关闭、真人SSO／密码、真实存档交接或完整T17。旧真实T01／T16验收仅覆盖冻结preT17 static快照；本次变更static另manifest。

## 验证记录

隔离`AI-WORKSPACES/backend-t06`固定Node24.15.0／Yarn4.12.0：`yarn lint`（ESLint／stylelint／types）exit0；`yarn test`201通过／0fail／0skip（7新增typed边界）；`yarn build`exit0／24static路由。此前offline＋T16＋authorization组合browser40通过，发生在本次历史403修复前；随后两个定向403场景真实重现旧receipt残留（2failed，预期红），永久用单项table-driven consumer boundary覆盖两条API而不留重复row。修复后新跑`yarn test:browser tests/browser/offline-identity-release.spec.ts --workers=2`16通过／0fail／0skip／0flaky，覆盖inspect／status403清敏感历史且不logout／GETsession、active row清除及current-link404后原operation仍读、无自动inventory／status GET、真实fixture HTTP release202→detail404→operation200／physicalUNKNOWN、late reply、密码／版本／owner拒绝，以及375×812／812×375大字键盘reduced motion。

本地`AI-WORKSPACES/frontend-t17-offline-evidence/`保可读HTML／JSON、精确命令／退出码／时间、红证据、request attachment、截图及独立source／static manifest。mobile警告／双确认可见换行正常，APPLIED与physicalUNKNOWN独立；13000／18090／18091前后均空。该前端历史切片未跑backend／PG／native／operator／SSO／commit／部署；既有Windows Nitro cache-driver file-URL warning保留，后续backend／native证据另列如下。

## 后端事务与保留——V49

当前本人详情`{linkRef,mode:"OFFLINE",identityUuid,state:"ACTIVE",revision,linkedAt}`；release返回`{operationRef,linkRef,mode:"OFFLINE",identityUuid,state:"RELEASED",revision,releasedAt,repeated}`，明确same-key／body重放只给原事实。standard requestId／data／no-store，无ETag／If-Match。POST严格`{confirmed:true,saveHandoverAcknowledged:true,expectedRevision:"0"}`加一个8–128字符Idempotency-Key。错body／未知field／query／reference400；foreign／missing／PREMIUM404；旧revision409 VERSION_CONFLICT；原key异body或expired／erased receipt409 IDEMPOTENCY_CONFLICT。每次POST／replay核当前login／SSO／epoch／platform／owner及发起login900秒密码，GET详情／原principal status不增密码门槛。

Operation GET为`{operationRef,linkRef,mode,identityUuid,state,revision,releasedAt,execution:{state,pendingCommands,appliedCommands},physical:{state}}`，十进制字符串count只属本次不可变捕获command集合。RELEASED／HTTP200／APPLIED／FENCED／DB END均不是PHYSICAL_CLOSED；无required-close才NOT_REQUIRED，否则全部确切owner具accepted closure才PHYSICAL_CLOSED，unknown明确保留。捕获command缺失为unavailable不猜clean，只原请求principal读最小结果，不泄后来owner／native，不授admin冒查。

顺序：currentSSO／login／recent-password→platform exclusive authority→sorted exact-native locks→sorted legacy-name／identity keys→当前不可变link代次。terminal CAS恰好推进独立management revision一次；相关connection／challenge／attempt／admission authority失效与exact-owner commands、operation／mapping、必需audit／notification／receipt同事务，缺写整体回滚。私有queue归因helper不能用旧release ref对later claimant排指令。`MINECRAFT_OFFLINE_IDENTITY_RELEASED`记录存档交接确认／安全通知，不伪物理close／reset；永久SSO释放沿既有lifecycle，不要求已删除账号主动提交。

Actor/key receipt payload限24h并留不可复用tombstone；最小本人operation逻辑披露90d，任一捕获command缺失／pending保安全pin，既有business-text负责不可逆清除。到期404不等成功；replay／login／新claimant／旧callback不延原期限或授归属。不迁移、删除、转让save／role／whitelist／ban。

## Native输入与隔离复现

Backend用Java21／Docker；plugin／P provider用Java25；固定static／Chromium用Node24.15.0。全部显式native Gradle任务仅执行时要求`-PlaslogNativePluginRoot=<isolated-plugin-worktree>`，普通build／probe／host／task realization不要求。Browser明确`LASLOG_W09_BROWSER_WORKER`而不猜兄弟目录。transfer核P SHA256 `23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`、manifest `287d7400c24e61bd6c1428a7cc1538639cf40eaac6550525eb29a4b707d42078`、marker及ABI；这是reviewed binary执行，**不是**source重建、repin已知generator差异、标准／现代provider批准或production验收。

逐项提供Paper26.2-92 SHA256 `059d00bbce0fa1707739618b3276f5c80b9655dc0f964306fa799a9c7cb01cc2`、原Limbo `1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18`及固定Via。`LASLOG_W09_PAPER_CACHE_MANIFEST`仅列bootstrap明确声明的public library／version／download文件，每source复制前核hash、destination复制后复核。实测manifest SHA256 `89cc4dcd64942696253704f2eae27ff877c0e0eb07c0f9ca0f7748a0408a4daa`共105项，随bootstrap声明保于`AI-WORKSPACES/paper-public-cache-readonly-evidence/`。无first-old-runtime glob／copytree、world／config／private导入或native源码重建；VersionFetcher／network异常、keepalive mismatch及native错误仍严格失败，未改cold／handoff时序或product timeout。

```powershell
$env:LASLOG_W09_BROWSER_WORKER='<isolated-LASLOG>/tools/gateway/browser-native-worker.mjs'
$env:LASLOG_W09_REVIEWED_PROXY='<individually-provisioned-reviewed-P.jar>'
$env:LASLOG_W09_REVIEWED_PROXY_MANIFEST='<reviewed-P-manifest.json>'
$env:LASLOG_W09_PAPER_CACHE_MANIFEST='<public-bootstrap-cache-manifest.json>'
$env:LASLOG_W09_PAPER_CACHE_MANIFEST_SHA256='<sha256-of-reviewed-cache-manifest>'
# 隔离LASLOG/back-end/laslog-server；预先备当前nativeProviderPJar／Paper observer／static：
.\gradlew.bat verifyOfflineReleaseNativeFlow --offline --no-daemon --console=plain -PlaslogNativePluginRoot=<isolated-plugin-worktree> -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<node24.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

独立选port并核实际listener，deny受保护9000／8090／3443／54329–30／25565–67及frontend13000／18090／18091，只停自有children／containers。后来转服须独立Paper2：同Paper两个alias真实导致duplicate-login拒绝，不为造绿改变产品规则。

## 真实backend／browser／native证据——2026-11-05

V49／catalog`t02-t14-a1`／50下actual T17_OFFLINE人类driver：1JUnit／31runtime checks（29unique）／44HTTP含9release POST，failure／error／skip均0，67.07秒。真custody／CSRF／HTTPS／UI验generic404、独立login密码拒绝、旧revision、commit后丢回复／明确原key重试／pending／privacy。该次static`709724ba8a7d36e697c0f726fccd2e2b27d7c82e4bb704afa3d0c356875a2184`，不含native；后来201unit／49focusedbrowser／build label验证用`8292e14046c2f49400f05f9ca1db2af868b4fee039dc4d9a7bfb86b263e689d8`，不改旧actual记录。

独立actual native用8292及正常`-native-p-all.jar`，无RealLoginFlow bootstrap：最终`paper-transfer-81ddff85-18d2-41ee-8bc4-2d0bdba92e97/evidence.json`，active21／held23具名runtime checks，1JUnit／0failure／error／skip，149.91秒（2executed／6UP-TO-DATE）。证明release202→selected callback／accepted physicalclose→operationPHYSICAL_CLOSED／pending0；无关active link／client保留且经当前admission转独立Paper2；oldchallenge／ALLOW拒且不续deadline；真正新native challenge创建新link代次并到Paper；旧release／physical callback重放不伤后来confirmed／usable claimant。held实际409 CONNECTION_ENDED，验safe terminal domain拒绝，不固化偶然guard顺序。log／inputs／source manifest见`AI-WORKSPACES/backend-t17-offline-evidence/`。

保留三次harness红：正常plugin PRE无fixture-only name致IndexError（改用实际顺序handle集合差）；game／game2误指同Paper致duplicate-login（独立Paper2，不改产品）；已END旧ALLOW实际CONNECTION_ENDED却错期待ADMISSION_NO_LONGER_VALID（改consumer断言）。后来绿不倒改旧红。真PG fresh-challenge／claim-release并发另证；synthetic OIDC／profile／password不是liveSSO／正版账号／save文件／production验收。整体T17仍partial，T04 cold keepalive、T05 supported provider、T21same-state current-auth仍开放。

最终标准backend `build`保留原中断后完成：exit0／1242.86秒，22actionable（7executed／15UP-TO-DATE），普通728＋SDK105＋BFF176＋host12＋真实startup1＝1022JUnit，failure／error／skip均0；不传native属性也正常。重启后须解析同locked公开坐标metadata，无SDK／version／lock变化。package evidence verifier exit0，验1021非startup测试、app／host同111gateway-core classes且仅app有SDK；startup另1不是漏测。原`^C`／offline metadata红／native旧红全保，Hikari／Testcontainers shutdown closed／refused connection／CDS warning不屏蔽。report／command／cleanup见`AI-WORKSPACES/backend-t17-offline-evidence/`；最终自有验证process matches空，仅两原受保护PG container仍在。无SSO／operator／commit／部署操作。


