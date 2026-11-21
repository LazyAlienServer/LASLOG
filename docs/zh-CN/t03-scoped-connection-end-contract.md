# T03——服管条件网关END

2026-11-20已批：同平台单exact网关断开，仅owner执行时玩家仍在exact本服才可动作；理由/明确确认/发起login15分钟密码。别处/未知/过时/替换owner不动作，不bulk/ban/绑定/save/SSO。现已授权隔离backend-delivery-plugin源码修改测试，不是部署权限。[English](../t03-scoped-connection-end-contract.md)。

## 独立协议与人类证明

V68以server.session.end接SCOPED_ASSIGNMENT/SERVER/SERVER_ADMIN，当前serverrole及platform继承。不借gateway credential或V67globalEND。laslog.gateway.scoped-end.enabled另optin，须onboarding/gateway/login真实owner。

GET `/api/v1/servers/{server}/connections/{connection}/end-inspection`须当前scope、exact已确认连接及该服最新保留ALLOW来源，回connectionId/serverId/stateVersion/inspectionRef。inspectionRef复用ProtectedCursor机密AAD绑定purpose/caller/login/process-time/server/connection/version，不泄raw transfer。它不是物理位置证明，plugin需独立真实到达。

POST `.../{connection}/end` strict expectedRevision/inspectionRef/confirmed:true/reason及actor/key，核同login900秒密码、OriginCSRF/currentSSOepoch/profile/role/版本/source。授权截止取原password/SSO/login/role与至多30秒最小值；排PENDING不终态connection/attempt/challenge、不发旧globalcommand。operation/key/audit SERVER_CONNECTION_END_REQUESTED原子，free reason仅privateaudit，不当physical成功。

GET `/api/v1/servers/{server}/connection-end-operations/{operation}`及`.../by-key`须原actor+currentserver权，无新增密码；POST同key重放仍需当前密码且仅回原fact，不二次动作。异body/过期receipt409，不安全/missing404/版本409。结果operationRef/connectionId/serverId/state/outcome/physicalState/repeated明确PENDING/CLAIMED/NO_ACTION/UNCERTAIN/EXECUTED，不泄native/source/reason。

## machine claim与exact native owner

独立`/api/v1/gateway/scoped-end-commands`poll、`/{id}`canonicalGET、`/{id}/claim`、`/{id}/receipt`须currentgateway凭据。旧executionpoll/DTO/action不变，旧消费者不收到未知conditionaltype。新plugin仅LASLOG_SCOPED_END_ENABLED=true启lane；旧/未启插件只保pending到明确stale，不globalfallback。

command pin存储exact native/connection/server及唯一admitted transferId+sequence/floor，不靠ALLOWversion充当arrival。plugin只在已独立核到达后记录incarnation；owner核registeredconn/actualbackend/activebusinessserver/transfer-arrivalseq/version/noinflight或superseding。别处/未知/旧代claim前不动，A→B→A/其他alias也不匹配旧A。

precheck后asyncHTTP claim不阻native；后端重核原caller/login/SSO/profile/server/assignment/epoch、currenttargetlink/floor/最新transfer，一事务PENDING→CLAIMED只给一次票。票最多2秒且不越原/currentpassword/SSO/login/role截止；无锁内HTTP。丢回包/第二claim不再授票。

reply回owner立即再核samebackend/arrivalincarnation/seq/fence/noinflight/期限/exactphysical，才取closefuture并以固定SCOPED_SERVER_CONNECTION_ENDED关client。天然/global先关导致context失效，不产managerpositive；positive须本operation已CLAIMED+plugin这次真实close完成+acceptedexactnativeclosure，独立closure本身不归因服管。closefuture wait有界，timeout诚实UNCERTAIN，不重复claim/action。

plugin保留state至多batch，先canonicalread处理已NOACTION等，再redeliver原receipt，避免STALE/AUTHORITY_LOST冲突无限循环；可能consumed丢reply只读，不自动重claim。OTHER/UNKNOWN/STALE/noauthority与可能partialUNCERTAIN分开。

对已入队的操作，只有经鉴权的规范 GET 返回 HTTP `404`，且错误响应格式有效、错误码为 `RESOURCE_NOT_FOUND`，才释放该操作在插件本地占用的待处理槽位。SERVER 抑制可能使该操作无法再被此接口读到。这只是本地对账，不代表重新领取、执行原生断连、确认回执或证明连接已物理关闭。读取失败时，如遇拒绝、可重试故障、畸形响应或任何其他状态码与错误码组合，均保留待处理项。

## 生命周期与SQL

新operation/key域与旧command分开，guardedSQLcontext只允许owningtransition，撤PUBLIC，claimdeadline/oneshot/closure受限。正常授权用failclosedclock，安全closure仍原lane。

PENDING到authdeadline变NOACTION/STALE，CLAIMED过短票变UNCERTAIN，不伪close。共享boundedretention/startup处理遗弃行；原90天后擦payload及私密caller/login/server/native/transfer关联，保最小actor/operation/key/finalstate而不无限pinraw。key24h擦payload墓碑不复用，audit/private理由UTC两日历年。knownoldrestore不证独立最新或复当前权。

V70 扩展经验证的 SERVER 抑制事务：待领取操作结为不动作，已领取结为不确定，既有终态事实不变。只擦除该根的私有关联与操作／回执载荷，保留 actor/key 不可复用及最小不可变事实。不发出服管 native 动作；原有全局命令及审计生命周期不变。

## 当前验证边界

necessarybackendcompile首lambda多括号红已保修复，后Java21compile过；pluginJava25Kotlin/fixedPprovidercompile过，不改原runtime。首TempBFFlaunchcwd红app/HTTP未到，改后真BFF/PG/Flyway69/machine14checks过：opaqueinspect/currentrole/password、queue不先END、oneshotclaim/noaction保target。D07后来独立sourceclass修有新snapshot，不倒贴旧证据。

TempactualCoordinator owner使用明确channel/backend doubles，非真实nativeclient。samearrivalclose/lostreply过；初始ABA/alias因fixture过早shutdownservice撤为不充分，修后显式A→B→A均CONNECTED，再证旧claim不伤新arrival、OTHER/UNKNOWN不claim、inflightinvalidate及天然close不报managerperformed。首失败保，未放timeout/guard。下节另记真实physical正例；combined retention/restore另owner，无fullsuite/D17/部署。

## 固定provider真实关闭实证

一条实际固定P/原Limbo/固定Paper/Via/protocol758客户端通过：result（本地证据，不随仓库分发）、8项检查（本地证据，不随仓库分发）。真实browser确认、Paper marker/teleport到达、授权serverlist/opaqueinspect、服管命令、同一physicalclient关闭及已claim的EXECUTED回执；同handle出现BACKEND_ARRIVED/physicalclose/acceptednativefact。只证固定实验组合当前同代正例，不是广provider/client矩阵、真native并发ABA负例或当前生产安装。

精确backend classpath scoped-source-runtime manifest `f6096e8c85f862655363119d5f9043c1302892fbf32a567f8a4c3569385dbd35`，plugin `d3338c2d27be977a6bfeea575d40ba8da7f02971be42dd2b7d1b791d6687cd20`，固定proxy `23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`。D07 source关闭，后来NetworkSourceService/Controller/Properties与PreLogin捕获修正不在此运行classpath/artifact，也不改D06 auth/arrival/command路径；不把本轮当新混合候选或D07实际采集验收。老command兼容在独立core BFF已见无旧命令产生；PASS后无新运行，combined67→69恢复另owner，不称D17/latestness。
