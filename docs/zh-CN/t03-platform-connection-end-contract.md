# T03——平台精确网关连接查询与END

2026-11-20。用户批准平台管理员跨服/网关inspect并明确结束一条exact网关连接，理由及发起login15分钟近期SSO密码；V67仅实现平台子片。最新用户明确：“服管也是直接踢出网关，和平台管理员一样，只是只能管理本服的人”。这取代此前保VC/holding推荐；服管效果现为条件满足才结束exact网关连接，**未实现**，不授plugin编辑或其他操作。[English](../t03-platform-connection-end-contract.md)。

## 机制与独立权限

V67/catalog t03-platform-a1新增不可委派SYSTEM_ROLE/PLATFORM_ADMIN platform.minecraft_connection.manage，不借platform.gateway.manage/机器Bearer/server历史或冒用target。每次前后核当前caller SSO/epoch/local login/member/profile/有效admin。POST/原key重放都同发起LASLOG login900秒密码，GET/status不加；保Origin/CSRF。V63本人END免额外密码不变。

须onboarding/gateway/gateway-execution都启用，目录ownerAvailable跟真实bean，缺先决为unavailable而非空控件API；正常未启BFF不多强制依赖。

复用原machine durable lane不改wire：同事务结束存储confirmed连接，V41 CONNECTION trigger为stored gateway/native排global END_CONNECTION，owner长轮询/floor拒旧执行并实际close，后端仅有独立accepted closure才接受PHYSICAL_CLOSED。效果是结束proxy/VC，而非只离开Paper；不shell /kick、不按名字/UUID找target，不改target资格。

## 精确有界API

- `GET /api/v1/platform/gateways/{gateway}/minecraft/connections?limit=20&cursor=...` → items/nextCursor，limit1–100、createdAt DESC/connectionId DESC，现ProtectedCursor绑定PLATFORM_GATEWAY_CONNECTIONS/caller/login/process-time/selectedgateway/limit-order及原300秒。错重复query拒，不fetchall/count。
- `GET .../{connection}`仅exact selectedgateway一行。allowlist为gatewayId/connectionId/mode/minecraftUuid/exactName/state/stateVersion/createdAt/confirmedAt/expiresAt/endedAt/physicalState/physicalClosedAt；stored confirmed IDENTITY_CONFIRMED/ENDED且native ended+90天逻辑隐私先filter。不泄IP/source/native/principal/SSO/bearer/challenge/secret。保留记录不代表online或currenttarget，expiresAt仅pending确认期限非gameplay寿命。
- `POST .../{connection}/end` 一个8–128字符Idempotency-Key，body仅`{expectedRevision:"stateVersion",confirmed:true,reason:"单行≤512码点"}`。须exactgateway confirmed、stored native未结束。wronggateway/missing404；旧版409 VERSION_CONFLICT；新key操作已终态/非confirmed409 STATE_CONFLICT；错body/query/key/ref400，无bulk/任意nameUUID。
- 成功`{operationRef,gatewayId,connectionId,state:"ENDED",revision,endedAt,repeated}`，X-Game-Execution202 ENFORCEMENT_PENDING或200 APPLIED；revision精确+1，不伪ETag；operation/map/audit/receipt/END必需写原子。
- `GET /api/v1/me/minecraft/platform-connection-end-operations/{operationRef}`及`.../by-key`（一个keyheader/noquery）仅原actor且当前仍admin，返回原fact加execution(state/pendingCommands/appliedCommands)、physical(state)。GET不要密码；role/SSO/profile失权旧receipt同拒，另一admin猜op也不授读。

原POST key绑定gateway/connection/expected/reason摘要，同原命令显式重放仍核admin/password，只回原operation、不排新command或改指向。异body或receipt过期擦除409 IDEMPOTENCY_CONFLICT；未知by-key404不证明没commit，不自动重POST。缺必需map/command503，不假NOT_REQUIRED。恰一不可变映射计数0/1，accepted exact closure前physical UNKNOWN，不从200/DB END/APPLIED推物理。

## 原子、隐私、生命周期

SSO/login/password→exclusive platform gate→actor/key锁→exact stored native锁→当前confirmed/version。只结束此connection/attempt/challenges，不动同gateway其他人/其他gateway/后来重连。capture本事务exact gateway/connection/source CONNECTION的恰一global END，不用累计counter。

必需audit PLATFORM_MINECRAFT_CONNECTION_ENDED记真实admin actor/request及private free reason，原protected audit lane保UTC两日历年；reason不发gateway/client response/op payload/log。machine reason固定SERVER_CONNECTION_ENDED。不自增通知政策。

只追加V67独立platform operation/key/map及selectedgateway index，V1–66/本人flow不改。op最小gateway/conn/rev/time原90天2160h，missing/pending安全pin；APPLIED原期限逻辑拒绝早于worker。key24h BUSINESS擦payload，actor/key墓碑不复用。exact map不FK到可purge游戏细节，跨root/private清理保pending；command SHARE锁稳定retention/投影。receipt/restore不复当前权，knownold不证明独立最新。

owner失联/noACK诚实pending/UNKNOWN，不物理承诺。网络调查、服管holding、bulk、gateway凭据/其他session/SSO/frontend/provider/真人均不在本片。

## 验证边界

Fast独占临时真BFF/PG/custody/machine HTTP及fixedsource/runtime窗口，首错/hash/结果另记，不永久新featuretest/fullbuild/D17。V67仅在public验证后做有意义窄66→67/knownold恢复，不重旧宽suite或宣称全平台恢复。

## 实际本地证据——2026-11-20

D13报告（本地证据，不随仓库分发）：必要compile0，1299文件runtime manifest `75ad4c3ae1c70553c587859809f9923e33e88dfcfc166916003fa471cb6e437f`，V67 `57e7b6621714f887ee02ec370c21c25352775949a1e1de457e9ec27b69739ef0`。首真BFF/PG18.4/Flyway67 Public Java0/42检查约25.50秒、无失败重跑：跨subject有界selectedgateway读、current platform/有效proof非admin/serverrole/service拒、同login密码含独立过期、OriginCSRF/CAS/keyreason、audit/map回滚、恰一command保其他连接、operation/bykey pendingUNKNOWN→accepted synthetic机器fact物理回执及roleloss均过。非真人physical；不冒称自由reason逐字段/两年audit擦/全部malformed-race-cursor寿命已新验。

新4项direct retention证actual APPLIED原2160h payload擦、missingcommand pin、receipt24h/key23505。sole66→67升级knownold恢复（本地证据，不随仓库分发）首Java0约10.1秒，保existing exact owner，再真dump新DBrestore原actor与target分离op/map/receipt并owningpurge证realpending pin/key独立擦及不可复用/固定reason/不造closure。仅direct持久，非全startup/suppression/latestness或恢复后human授权。自有进程停、helper归档重开hash后清，freeze后无production变更，不称D17/服管/plugin/frontend/SSO/部署。

## 独立的服管政策与实现

同平台单exact连接END、明确理由/确认/当前发起login≤15m密码，另须当前managed-server权限及**owner执行时**exact连接仍在exact本服的证明。已在别处、当前位置未知、transfer/命令过时或native/connection已替换重连均不动作；迟到不得踢新transfer/重连。pending/已证no-action/acceptedphysical分开，不推bulk/ban/绑定/资格/save/SSO或holding/自动return政策。

缺的是条件scope-checked exact END协议，不是global END_CONNECTION或现FENCE_TARGET。V67先终态DB连接再发global command只适合已批平台scope；服管不能在owner当前server检查可能拒绝前无条件END connection/attempt/challenge或排无scope全局close。现GatewayExecutionService.Command/Ack与LoginCoordinator.execute:370–389无诚实条件no-action结果，FENCE_TARGET对未知/空映射可close，历史ALLOW不是当前位置。owner须绑定exact native/connection/currenttarget/transfer代次、拒迟到过时，再分别回执行close/noaction/unknown，不伪physicalACK；关闭仍accepted exact evidence。

V68 已实现独立[服管合同](t03-scoped-connection-end-contract.md)：单独授权、一次性 native claim 以及诚实的不动作／不确定回执。上一段说明原 V67 通道不能复用；既发 V67 归档不改。固定实验 native 实证不授部署权。
