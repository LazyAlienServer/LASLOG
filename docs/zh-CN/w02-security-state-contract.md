# W02 安全状态：会话与 Token 保管

- 日期：2026-10-09
- 状态：W02-A–F存储及暂存会话/refresh/back-channel/撤销执行已用fixture验证；runtime调度/打包及真实浏览器/SSO集成仍属W03/W04门槛。

B2026-10-12 V9/login900秒/end-sid-startup删slot243/211PG前端27+17，[契约](w04-password-evidence-contract.md)，W02/A历史。actualclient/TLS/SSO/资格入站epoch待完，V1–V8不改。

最新[W04-A](w04-bff-runtime-contract.md) BFF默认关/chain/CSRF/logout/有限调度/失败已收code保管214/182PG零跳过。W02历史数字保留，普通无SDK，origin/client/SSO/password待完，无migration/RT补偿。
- 英文：[W02 Security State](../w02-security-state-contract.md)
- 所属规则：[D1](d1-identity-onboarding-contract.md)、[ADR-0024](adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)、[持久化](persistence-contract.md)。

## 1. 切片与职责

实现LASLOG内部的受限本地登录元数据、加密初始authorized-client快照及持久撤销意图。不创建资料/角色/邀请/HTTP认证，不启用SSO starter或OIDC链。调用者须已有验证后的issuer/subject/sid；存储fixture不构成认证。

固定 `.20261007.1` SDK公开logout handler依次load授权、remove、结束HTTP Session、submit撤销；sink正常返回只代表接受作业。后续LASLOG repository适配须在remove事务保留撤销材料，关闭remove→submit崩溃窗口。已核对固定制品字节码的调用顺序，不复制隐藏SDK实现。

## 2. 记录与锁顺序

Flyway V4在`laslog`新增`bff_process_generation`、`local_login_sessions`、`session_authorized_clients`和`token_revocation_jobs`。单例进程标记是当前启动代次权威；会话保存随机稳定loginId、generation、已验证issuer/UUID subject/可空sid、HTTP Session ID的SHA-256摘要、调用者提供的idle/absolute期限与ACTIVE/ENDED。ID轮换保留loginId并换摘要，旧handle拒绝。

Client按loginId/registration隔离；W02-A只接受初始加密快照，W02-B增加独立提交intent后的条件刷新替换。撤销记录按source ID区分原始快照与返回的新结果，保留原加密绑定；不保存client secret或目标URL，后续worker从已审核registration取配置。PENDING只代表本地接受，尚无lease/retry/terminal回执；不选择或执行自动清理/保留期限。

锁顺序为进程标记（普通操作共享、启动独占）→会话→所属client/job，等待后重查期限。启动同事务结束旧会话、转存撤销作业、删除可用client，再公布新generation；旧store实例不能继续读写。这是单实例重启政策，不是active-active支持。

## 3. Token 保护

AES-256-GCM使用每次新96-bit随机nonce和128-bit tag；版本化、长度分隔AAD绑定keyId/processGeneration/loginId/registrationId。加密binary快照包括Token类型/正文/签发到期与scope，不作为接口响应或普通日志。绑定交换/篡改/坏payload/缺key统一安全错误。

32-byte key经base64外部配置到`laslog.security-state.token-keys`，`active-key-id`选择新写key；仍有client/job/refresh回执引用时保留旧key。V6从外部key派生独立HMAC，按规范化快照生成回执；DB不保存普通Token摘要。不提供默认key/凭据/机器路径。`laslog.security-state.enabled`默认false；启用内部存储须有效key并在启动轮换代次，不授予路由。key轮换/恢复保管与worker验收仍须W04前完成。

## 4. 结束、故障与恢复

会话结束在DB操作前设置不可逆进程内失效latch，事务标ENDED、幂等复制加密client到job并删除可用client。DB失败保留加密恢复材料，latch阻止本实例重新加载；连通后显式恢复重试这些ID，进程重启则结束上一代次。故障/重启均不恢复登录。

load/ID轮换须当前generation、ACTIVE与准确handle摘要；期限相等即结束并排队。idle/absolute由后续验证登录适配提供，本切片不假定时长。结束不踢Minecraft、不证明OP撤销。HttpSession销毁、back-channel、重认证状态和保护请求接线仍须适配验收。

结束按稳定的服务端loginId/generation处理，即使HTTP Session ID已轮换，不能让已发起退出失效；handle不来自请求正文。保管使用REQUIRES_NEW事务，返回前提交安全作业接受；调用者不能在外层事务先锁这些row，也不把它当领域修改/审计同事务操作。

## 5. 验证门槛

真实PG验证clean/upgrade迁移、浏览器隔离、ID轮换、精确到期、加密存储往返、结束/撤销/移除原子回滚、重复结束、重启不恢复、旧generation拒绝及故障latch恢复。密码学验证AAD/nonce/轮换/篡改/安全错误；SDK bean替换、refresh/logout竞争、replay租约、worker续作和真实浏览器/SSO仍属W02/W04。

## 6. 已执行证据——2026-10-09

`build verifySsoStarterDependency --offline --no-daemon --console=plain -PlasSsoArtifactRepository=file:///absolute/path/to/package/sdk/maven` **71项通过、零失败/错误/跳过**，新报告为06:49 UTC。W02-A新增18项：13项真实PG保管、1项真实PG启用配置/安全及4项crypto/config；完整后端含47项PG、24项JVM/API/安全/HTTP，不包含独立33项选型对照。SDK哈希/依赖图验证通过，未构建/启动SSO。

源码位于`identity/session`及`infrastructure/persistence` Mapper、`mybatis/identity/SessionCustodyMapper.xml`、V4、`SessionCustodyConfiguration`。测试另含initialsave/end竞争、ID轮换后旧handle退出、确认PG锁等待后到期及启动回滚。启用配置时session/entry路由仍401；默认无保管service Bean。这是内部存储验收，不是已运行浏览器登录/退出/远程撤销。

## 7. W02-B内部刷新存储——2026-10-09

V5增加client非负revision、每个loginId/registration只允许一个已提交PENDING intent，并按source区分返回结果的加密撤销记录。V6用外部key派生的HMAC保存`APPLIED`/`QUEUED`结果回执；后续再次刷新也能验证旧attempt的相同结果。`beginRefresh`在网络调用前提交，锁等待后重查刷新凭据与期限；PENDING/UNCERTAIN时禁止正常读取旧快照。`completeRefresh`等待锁后检查代次、会话、期限和预期revision；成功结果同事务替换client并递增版本。退出/重启后的迟到结果或stale CAS结果进入独立的加密待撤销作业，不恢复登录。冲突重复结果不结束健康会话，相同重复结果不再写；远端失败不确定时结束会话并保存原快照撤销意图。

本进程收到远端结果后在**访问DB之前**先把密文暂存于受限内存map。保存/排队失败时失效latch阻断旧登录；`recoverInvalidated`同事务把原快照和新结果分别提交到待撤销作业，只清除已提交的map项。启动将旧未决attempt标UNCERTAIN并结束会话。**远端RT已轮换、但结果尚未到达可持久化点时进程崩溃，V5/V6无法恢复新远端Token。**用户于2026-10-11接受该远端遗留限制（§9）；适配仍须验证本地拒绝、已知Token持久重试和如实记录远端结果，更强OP补偿后置。该存储切片不执行OP调用、worker或replay lease。

使用外部已审核制品库的完整`build verifySsoStarterDependency --offline --no-daemon --console=plain` **88项零失败/错误/跳过**：63项真实PG、25项JVM/API/安全/HTTP。相较历史W02-A 71项新增17项，含V4→V6升级、真实锁等待截止、并发begin/退出、HMAC回执轮换、存储故障、首次读取失败及同进程恢复。隔离SDK哈希/依赖图探针通过，未开放OIDC路由；SDK/HttpSession生命周期、logout replay、远端撤销执行和浏览器验收仍属W02/W04。

## 8. 复验及下一SDK门槛——本地2026-10-10 / UTC 2026-10-09

Java21、Docker及外部已审核制品库下，完整build/probe命令加入`--rerun-tasks`：**44秒BUILD SUCCESSFUL，10个任务全部执行**。17:10–17:11 UTC的10份新XML再次合计**88项零失败/错误/跳过**，含63项真实PG；上文W02-A/71项历史证据单独保留。

固定制品检查已识别公开refresh SPI及refresher/manager条件替换；实际Bean调用、HttpSession生命周期、完整client元数据及适配竞争测试仍未实现。[SSO-02记录](sso-integration-handoff.md#32-sso-02验收细化刷新结果丢失)说明所核对`.2`服务端缺少历史前驱RT撤销路径，以及用户随后后置该优化的决定；runtime尚未实现，但不再依赖该增强。

## 9. 回传OP补偿缺口——2026-10-10

用户回传SSO `0.1.0-dev.20261009.2`的只读源码/依赖核对（源码`297cdfc0dcf06a9db421064d5328b7bb71f07859`）。A→B轮换后，`/oauth2/revoke`的当前Token查询找不到已消费A，HTTP 200可能仍让B可用。RT历史支持刷新重用检测，但未接入这条撤销路径。这把原来契约未知状态更新为**能力缺失已确认**，不代表修复交付。LASLOG SDK仍固定`.20261007.1`；88项结果验内部存储，不验缺失的OP补偿。

**已接受基线——2026-10-11：**刷新不确定时结束本地登录；已知Token/已接受撤销作业持久保存并可重试。持久保管前丢失的后继允许远端遗留至既有到期或其他受支持撤销。所核对family期限为首次授权起14天，不因故障延长，接入时验证实际受支持期限。历史RT family补偿记为后续优化，不作为W02/W04/V1门槛或OAuth合规要求。

后续worker/回执须区分作业接受、已知Token协议请求完成与远端family结果。RFC7009 HTTP 200可结束已知Token请求，但不证明未知后继清理；按明确保留政策记录UNCERTAIN远端结果，不形成无限补偿重试循环。不在`/oauth2/token`故意重用A：初次刷新未提交时可能签发另一后继，重用处置是另一种安全动作。本地拒绝及重启结束登录仍须成立。

继续基于固定公开接口开发SDK/HttpSession适配、持久logout replay与队列/worker；适配测试证明已接受基线，不验证后置family清理保证。候选补偿方案与以后专项验收保留在交接，当前不安排该优化实现或专项测试。

## 10. W02-C暂存授权客户端与HttpSession适配——2026-10-11

`src/ssoAdapters/java/org/las/log/identity/session/sdk`实现公开`LasSsoAuthorizedClientRepository`及公开SDK生命周期listener包装。`verifySsoSessionAdapters`基于固定`.20261007.1`制品编译/测试这些暂存源码，与普通`build`独立，不在基础Boot JAR/runtime中；暂存配置须显式idle/absolute时长及opt-in。没有新增生产chain/放行或OP调用，fixture OIDC Authentication不验证真实身份。

适配限制registration/issuer/UUID subject/sid，并将不可恢复的易失handle绑定实际HttpSession对象，不同浏览器不共享client。必要`OAuth2AuthorizedClient`字段往返：principal UUID、配置registration、Bearer AT/RT值/时间/scope。owner/type元数据用加密payload v2，无owner的v1及其HMAC回执仍可读，但不作为已认证SDK client；ID Token/SecurityContext仍由易失Spring Session持有，不在该快照。不需迁移，V1–V6未改。

SDK成功回调在Spring保存client后先unregister再登记索引，轮换也移除旧索引，所以索引移除不等于结束保管。LASLOG生命周期包装先轮换稳定handle再执行SDK reindex，真实销毁时结束保管，attribute unbinding补充销毁路径。initial save只对相同内容幂等，不同替换在已提交refresh适配完成前拒绝；remove结束本地会话，并在SDK sink执行前提交加密撤销意图。DB失败保留拒绝latch及已知恢复材料；初次establish/client同事务提交，已收到材料在首次DB访问前加密暂存，`recoverInvalidated`把失败建立保存为ENDED＋撤销作业，不生成ACTIVE。后续save/read失败同样保留收到的材料至修复，持久保管前崩溃仍适用已接受遗留限制。

touch在PG锁内核对owner/当前代次/既有期限后只推进idle、不超过原absolute；精确idle/absolute到期拒绝，启动拒绝旧binding/代次，复制binding不能授权另一HttpSession。测试调用实际auto-configuration选中的repository/listener/SDK logout Bean及公开success/rotation/logout回调，覆盖同进程initial结果恢复、回滚、并发save/logout及加密元数据不泄露。

初始保存要求既有授权流程HttpSession，退出后迟到save不能制造新Session/登录；真实state/nonce/PKCE回调及back-channel迟到登记屏障仍需W04/下一index集成。

证据：普通后端`build` **89项通过**（63真实PG、26 JVM/API/安全/HTTP），独立SDK任务 **22项真实PG集成通过**，全部**零失败/错误/跳过**。合计已执行范围**111项，其中85真实PG**；22项不计入单独`build`。元数据和POM-only模式实际执行适配测试，SDK哈希/依赖对齐通过；Boot JAR检查排除暂存适配/测试及SSO starter。命令（Java21/Docker、外部提供已审核仓库）：

```powershell
.\gradlew.bat build verifySsoSessionAdapters --offline --no-daemon --console=plain -PlasSsoArtifactRepository=file:///absolute/path/to/package/sdk/maven
.\gradlew.bat verifySsoSessionAdapters --offline --no-daemon --console=plain -PlasSsoPomOnly=true -PlasSsoArtifactRepository=file:///absolute/path/to/package/sdk/maven
```

W02-C完成时下一项是公开refresh适配，下文W02-D已提供暂存切片；余下持久back-channel replay/index及已知Token撤销sink/worker/租约/保留。该隔离测试使用SDK默认index/replay和fixture sink，不提供上述保证；真实回调验证、浏览器/重启验收及runtime打包仍属W02/W04。未构建/启动SSO。

## 11. W02-D暂存公开SDK HTTP刷新——2026-10-11

暂存`laslog.sso-refresh.enabled=true`时，`CustodyAuthorizedClientRefresher`替换公开`LasSsoAuthorizedClientRefresher` Bean，使用公开Spring `OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest>` SPI及LASLOG有限传输，不用SDK隐藏/默认refresher。测试实际auto-configuration选中的Bean及公开SDK刷新filter；暂存源码仍不在普通runtime/Boot JAR，不增加生产路由或真实SSO验收，不修改V1–V6或依赖锁。

该单registration repository按稳定`(processGeneration, loginId)`拥有flight，不按subject或可变HTTP Session ID合并。同登录并发等待一个进程内flight，ID轮换也保持合并，不同浏览器各自执行。新鲜AT不刷新，缺失/过期RT不发请求；HTTP前`beginRefresh`提交V5 intent，intent中的previous快照才是发出的权威凭据。HTTP不持DB/session锁，退出/轮换/启动可继续；返回后按V6回执及当前代次/版本/期限决定，退出/stale CAS/到期/旧代次把已知迟到结果排队而不重开登录。存储故障在DB前暂存收到的结果，同进程修复保留两份快照。

传输支持已审核机密`client_secret_basic`登记、POST form编码、固定token endpoint及HTTPS（开发仅loopback HTTP）；不跟随redirect，不应用层重试RT。须显式`laslog.sso-refresh.timeout`，支持100 ms–30 s，限制连接和完整响应体，包括header后停滞；flight跟随者等待也有该预算。响应限制128 KiB，严格拒绝重复/尾随JSON、错误类型/expiry/Bearer或scope扩大。响应省略RT保留旧凭据/期限，轮换RT保留已知期限；未知RT expiry保持未知，不捏造14天期限。`expires_in`保守从请求前起算，响应延迟不延长；返回ID Token/附加claim不更新Authentication、sid或密码证据，真实OIDC处理仍属W04。

远端`invalid_grant`映射固定无cause的终态OAuth错误；超时/网络/provider/storage/坏响应为固定依赖错误。已提交刷新不确定时结束本地登录、标UNCERTAIN并保留已知撤销作业，不重试轮换凭据。公开SDK filter测试显示终态API响应401、依赖失败503，不放行保护操作，成功刷新重读新鲜已提交client后才继续。这是SDK协议响应，不是最终LASLOG错误writer集成；历史RT补偿不实现，也不重新作为门槛。

证据：新增**22项loopback HTTP/真实PG刷新测试**，加历史W02-C22项，`verifySsoSessionAdapters`共**44项独立SDK/PG通过**；普通`build`仍**89项**（63 PG＋26其他），合计**133项零失败/错误/跳过，其中107真实PG**。元数据及POM-only模式都实际执行44项，固定SDK哈希/对齐通过。覆盖提交意图后发送/无idle DB事务、实际flight等待/ID轮换、独立浏览器、SDK成功/错误filter、HTTP等待期间退出/重启、响应到期、stale CAS、intent/save/首次DB读取失败与同进程恢复、慢body/redirect/超大/重复/坏Token响应、RT/scope回退及auth_time/session期限不更新。

命令仍用§10的`build verifySsoSessionAdapters`及POM-only任务、外部已审核仓库。W02-D验收时基础测试为up-to-date，新SDK报告执行44项；下文W02-E随后已提供持久back-channel会话索引/迟到登记屏障及replay/租约，当前下一已知Token撤销sink/worker/重试/保留/清理。真实SSO/浏览器及W04 chain/错误/配置验收仍待完。

## 12. W02-E持久back-channel sid屏障与replay——2026-10-11

V7为`local_login_sessions`追加`sso_registration_id`及活动sid查询索引，新建`oidc_session_logout_guards`和`oidc_logout_replay`。V6既有client/密文升级保留，旧无registration记录保持null并由正常启动失效，不从归档/默认身份补造。旧迁移/锁/依赖不变；暂存公开`LasSsoBackChannelSessionStore`及`LasSsoLogoutReplayStore`替换现接持久化，普通runtime仍不含暂存适配/starter，也不新增协议放行。

**所有权与原子失效。**稳定本地login元数据作为`(issuer, registrationId, sid)`持久索引，在初始client接受时写入，不只等SDK成功回调。initial接受/load/touch/轮换/refresh-begin/完成先锁sid guard再检查会话。已验证sid失效在DB前设置进程内拒绝latch，同事务提交持久guard、结束匹配ACTIVE行、接受已知加密撤销作业并移除可用client。固定第一方SDK controller要求sid，可空subject不把sid信号扩大为主体/全局退出；其他sid/client/issuer隔离。SDK unregister仍只是索引操作，不能在成功/轮换reindex时删除稳定保管。

锁顺序：process marker→作用域sid guard→按稳定UUID顺序login行→client/intent/job。启动独占process marker，结束旧登录、不恢复浏览器；普通本地end/repair在不再获取guard时可直接锁login。guard和replay回执跨重启保留。暂存repository维护进程内HttpSession句柄，在DB事务后实际失效，并可重试容器失败；已无效容器可视为完成，仍ACTIVE的容器失败抛错、不产生成功replay回执。持久失败仍拒绝/结束本地会话，相同已验证投递可重试持久失效；guard拒绝的已知initial结果仍由显式同进程恢复保留。

**投递租约与回执。**key为`(issuer, registrationId, jti)`，存SDK提供的已验证Token SHA-256 Base64URL摘要，不保存原JWT/Cookie/凭据/远端目标。`process`先提交READY→RUNNING随机租约，claim事务外执行SDK Runnable，再以相同未过期租约条件写SUCCEEDED。相同成功投递返回SUCCESS、不重执行；内容冲突CONFLICT；未到期执行IN_PROGRESS。失败释放到READY、保留digest；崩溃/回执提交失败在租约过期后重试，旧/过期owner不能确认新执行。失效/作业与回执为独立提交事务，崩溃可重执行幂等本地动作，不复活登录；`accept`单独调用拒绝，不伪造执行回执。SUCCESS指持久本地失效＋已知作业接受＋必要物理会话结束，不等于OP撤销成功。

**显式时间/保留输入。**暂存opt-in要求`laslog.sso-backchannel.enabled`、`lease`、`replay-retention`、`sid-retention`，测试时长不成为隐式runtime默认。lease支持1s–5m；replay保留至少3m（固定SDK Token最大年龄2m＋skew1m）、大于lease且覆盖本地absolute lifetime；sid保留覆盖本地absolute加该3m回调/Token余量。锁等待后重查到期，固定controller在调用适配前验证投递。guard逻辑到期允许真正新登录，不恢复ENDED记录。暂未实现自动删除guard/replay，retain-until标最小期限，清理/容量及未决安全作业保留仍归下一worker/运维切片。不改变业务权限或后置历史RT补偿决定。

**证据。**新增25真实PG，`verifySsoSessionAdapters`现**69项**（C22＋D22＋E25）；普通`build`仍**89项**（63PG＋26其他），合计**158项零失败/错误/跳过，其中132真实PG**。V7/mapper改动后基础与独立suite同次重新执行；SDK元数据及POM-only模式实际通过。覆盖实际Bean/SDK controller、本地RSA/RS256验签后才持久执行及篡改/nonce拒绝、重复/冲突/失败投递、独立实例/并发、真实锁等待到期/迟到初始接受、sid/client/issuer隔离、ID轮换/reindex、撤销后refresh、容器失败、本地成功后回执提交失败、lease崩溃/接管/旧owner拒绝、重启屏障/回执及clean/V6升级。多数controller fixture stub decoder以隔离状态，RS256用生成测试key，不代表真实SSO/JWKS/浏览器验收。

复现沿用§10的`build verifySsoSessionAdapters`与`-PlasSsoPomOnly=true`。W02-E完成时下一已知Token sink/worker/维护，下文W02-F现已提供暂存切片；W03 origin/client准备后，runtime OIDC/CSRF窄例外路由、真实SSO投递、JWKS连续性、调度及浏览器仍归W04，未构建/启动SSO或撤销真实Token。

## 13. W02-F已知Token撤销执行与有界维护——2026-10-11

V8在login元数据追加`sso_client_id`并新建`token_revocation_tasks`；既有加密来源job增加执行task关联、导入重试元数据和终态回执字段，升级保留原作业。SDK repository在接受时记录原registration/issuer/client身份，不用当前配置补造旧未知client ID；未知来源保留密文/PENDING及`CONFIG_UNAVAILABLE`和下一导入时间。暂存`CustodyRevocationTaskSink`替换固定SDK公开sink，正常返回只代表task提交接受，不代表远端成功；既有logout来源意图仍先于SDK sink提交，保住已知持久材料的remove→submit窗口。

**导入与去重。**有界tick导入一个来源快照，有RT选RT，否则AT，与固定SDK退出一致。SDK提交/来源汇入`(registrationId,issuer,clientId,tokenHint,keyedTokenDigest)`，HMAC独立派生、不保存普通Token hash。短registration/context advisory锁及唯一约束串行重复接受；声明的单实例密钥切换可通过旧key匹配保留回执，不支持key ring不一致的active-active。task秘密由AES-GCM绑定taskId/registration/encryption generation，发送前重查HMAC context。task不存client secret或目标URL，执行从当前已审核registration取，须匹配原issuer/client。导入配置/key失败只延后该来源、保留材料，不阻塞其他ready task；DB接受失败回滚来源关联/task创建。

**执行与结果。**`FOR UPDATE SKIP LOCKED`领取、提交随机lease并递增尝试次数，再于DB/session事务外HTTP。`ACKNOWLEDGED`指完整RFC7009 HTTP200，含未知/已无效Token语义，不证明未知后继family已撤销；成功事务立即擦除task密文。独立有界维护把回执/擦除传播给来源job，传播失败时已ACK task不回退，来源修复可重试而不再HTTP。其余为PENDING重试/指数backoff上限，或固定code的FAILED终态回执。HTTP408/429/5xx/redirect及网络/配置/key失败按显式次数预算重试，其余非200终止。task行锁取得后重查lease owner/到期，旧/过期worker不能确认被接管工作；崩溃领取消耗预算、可标`ATTEMPTS_EXHAUSTED`。远端成功而本地结果失败时lease后可能再次执行，属于RFC7009至少一次，不宣称网络exactly-once。

暂存worker公开显式`runOne`，不提供scheduler或生产endpoint。配置要求`laslog.sso-revocation.enabled`、`timeout`（100ms–30s）、`lease`（1s–5m且大于timeout＋1s）、`max-attempts`（1–100）、`backoff`、`max-backoff`、`receipt-retention`、`failed-secret-retention`、`cleanup-batch`（1–1000），参数必填，测试时长不作runtime默认。Basic/form POST只用已审核HTTPS（隔离开发loopback HTTP），不redirect，丢弃响应限制16KiB且完整body超时；执行前重查registration，同client身份的secret轮换可用当前配置，身份/endpoint变更或缺失不会向另一client发送Token。

**保留与清理。**FAILED材料密文保留至配置secret期限后擦除，终态digest/result回执保留至receipt期限（不短于secret期限），该窗口内普通重复提交幂等。各表清理受batch限制，先独占process marker再guard/source锁；接受/导入持共享marker，结果更新之后不获取source/guard锁。维护修复终态来源回执、擦除到期失败材料、删除过期无材料source/task回执；PENDING/RUNNING及未导入来源保留。SUCCEEDED replay仅最小`retain_until`到期后删除，READY/RUNNING即使较旧也保留；非null已过期sid guard仅无匹配ACTIVE login时删除，与接受/撤销串行。空闲tick也维护回执/崩溃耗尽task。尚未自动删除本地session/refresh-intent/result-receipt历史，也没有管理死信重执行工具，保留/运维政策仍有后续。历史RT补偿仍后置，HTTP200不把UNCERTAIN刷新事实升级为family清理成功。

**证据。**新增36真实HTTP/PG，`verifySsoSessionAdapters`共**105项**（C22＋D22＋E25＋F36）；普通`build`仍**89项**（63PG＋26其他），合计**194项零失败/错误/跳过，其中168真实PG**。V8/来源client/mapper变更后基础及独立suite重新执行，SDK元数据/POM-only模式均实际通过。覆盖实际SDK sink/退出来源合并、keyed/并发/context隔离去重、RT/AT选择、重启导入、并行worker及已确认来源并发导入无死锁、lease崩溃/接管/预算耗尽/真实锁等待到期、重试/终态/网络/body/redirect、失败task/source回执提交、安全导入失败保留、旧key连续性、HMAC context篡改、精确秘密/回执清理及batch、失败replay/活动guard保留、clean/V7升级。暂存类/starter不在Boot JAR，V8/核心mapper/存储已打包，未撤销真实SSO Token/授权。

用户提供`https://lasso.ruomeng.tech/`供后续联调；2026-10-11只读公开Discovery GET成功，issuer为`https://lasso.ruomeng.tech`（无尾`/`），支持Code/refresh、S256、RS256及`/oauth2/revoke`。只验证端点可用，不证明部署版本身份/client资格或真实OIDC/退出验收；精确client/origin/back-channel准备见双语SSO-05交接。下一W03前端/origin/client准备，再W04 runtime chain/回调/证据及有界worker调度/配置/真实浏览器验收，W02暂存验证不代表部署。
## W07-O 历史保留后续

[W07-O](w07-retention-audit-export-contract.md) V35按用户90天清旧终态login／refresh历史，独占process marker且与平台gate分lane；当前代次内存恢复／ACTIVE／待定刷新／client密码slot／撤销来源／恢复引用保护，接受回执自身至少90天。原W02秘密回执replay-guard策略及历史RT后置不变。当前822 JVM／SDK／BFF／host及145unit+145browser含依赖／marker等待／恢复回归；此前历史清理待完为历史，不把删除当远端family成功。
