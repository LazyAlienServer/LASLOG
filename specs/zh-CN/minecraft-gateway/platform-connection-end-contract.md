# T03——平台精确网关连接查询与END

2026-11-20。用户批准平台管理员跨服／网关 inspect 并明确结束一条确切网关连接，须提供理由及发起登录的 15 分钟近期 SSO 密码；V67 仅实现平台子片。用户随后明确：“服管也是直接踢出网关，和平台管理员一样，只是只能管理本服的人”。这取代此前保 VC／holding 建议：服管仅在条件满足时结束确切网关连接，V67 未实现此路径，V68 的独立实现见末节；不授权修改插件或执行其他操作。

## 机制与独立权限

V67/catalog t03-platform-a1新增不可委派SYSTEM_ROLE/PLATFORM_ADMIN platform.minecraft_connection.manage，不借platform.gateway.manage/机器Bearer/server历史或冒用target。每次前后核当前caller SSO/epoch/local login/member/profile/有效admin。POST/原key重放都同发起LASLOG login900秒密码，GET/status不加；保Origin/CSRF。V63本人END免额外密码不变。

须onboarding/gateway/gateway-execution都启用，目录ownerAvailable跟真实bean，缺先决为unavailable而非空控件API；正常未启BFF不多强制依赖。

复用原machine durable lane不改wire：同事务结束存储confirmed连接，V41 CONNECTION trigger为stored gateway/native排global END_CONNECTION，owner长轮询/floor拒旧执行并实际close，后端仅有独立accepted closure才接受PHYSICAL_CLOSED。效果是结束proxy/VC，而非只离开Paper；不shell /kick、不按名字/UUID找target，不改target资格。

## 精确有界API

- `GET /api/v1/platform/gateways/{gateway}/minecraft/connections?limit=20&cursor=...` → items/nextCursor，limit1–100、createdAt DESC/connectionId DESC，现ProtectedCursor绑定PLATFORM_GATEWAY_CONNECTIONS/caller/login/process-time/selectedgateway/limit-order及原300秒。错重复query拒，不fetchall/count。
- `GET .../{connection}`仅exact selectedgateway一行。allowlist为gatewayId/connectionId/mode/minecraftUuid/exactName/state/stateVersion/createdAt/confirmedAt/expiresAt/endedAt/physicalState/physicalClosedAt；stored confirmed IDENTITY_CONFIRMED/ENDED且native ended+90天逻辑隐私先filter。不泄IP/source/native/principal/SSO/bearer/challenge/secret。保留记录不代表online或currenttarget，expiresAt仅pending确认期限非gameplay寿命。
- `POST .../{connection}/end` 一个8–128字符Idempotency-Key，body仅`{expectedRevision:"stateVersion",confirmed:true,reason:"单行≤512码点"}`。须exactgateway confirmed、stored native未结束。wronggateway/missing404；旧版409 VERSION_CONFLICT；新key操作已终态/非confirmed409 STATE_CONFLICT；错body/query/key/ref400，无bulk/任意nameUUID。
- 成功`{operationRef,gatewayId,connectionId,state:"ENDED",revision,endedAt,repeated}`，X-Game-Execution202 ENFORCEMENT_PENDING或200 APPLIED；revision精确+1，不伪ETag；operation/map/audit/receipt/END必需写原子。
- `GET /api/v1/me/minecraft/platform-connection-end-operations/{operationRef}` 及 `.../by-key`（一个 key 请求头、无查询参数）仅向仍有管理员权限的原 actor 返回 `{operationRef,gatewayId,connectionId,state,revision,endedAt,execution:{state,pendingCommands,appliedCommands},physical:{state}}`。读取不加密码；角色、SSO 或资料失权时旧回执也拒绝，其他管理员猜中 operation 仍不可读。

原POST key绑定gateway/connection/expected/reason摘要，同原命令显式重放仍核admin/password，只回原operation、不排新command或改指向。异body或receipt过期擦除409 IDEMPOTENCY_CONFLICT；未知by-key404不证明没commit，不自动重POST。缺必需map/command503，不假NOT_REQUIRED。恰一不可变映射计数0/1，accepted exact closure前physical UNKNOWN，不从200/DB END/APPLIED推物理。

## 原子、隐私、生命周期

SSO/login/password→exclusive platform gate→actor/key锁→exact stored native锁→当前confirmed/version。只结束此connection/attempt/challenges，不动同gateway其他人/其他gateway/后来重连。capture本事务exact gateway/connection/source CONNECTION的恰一global END，不用累计counter。

必需audit PLATFORM_MINECRAFT_CONNECTION_ENDED记真实admin actor/request及private free reason，原protected audit lane保UTC两日历年；reason不发gateway/client response/op payload/log。machine reason固定SERVER_CONNECTION_ENDED。不自增通知政策。

只追加V67独立platform operation/key/map及selectedgateway index，V1–66/本人flow不改。op最小gateway/conn/rev/time原90天2160h，missing/pending安全pin；APPLIED原期限逻辑拒绝早于worker。key24h BUSINESS擦payload，actor/key墓碑不复用。exact map不FK到可purge游戏细节，跨root/private清理保pending；command SHARE锁稳定retention/投影。receipt/restore不复当前权，knownold不证明独立最新。

owner失联/noACK诚实pending/UNKNOWN，不物理承诺。网络调查、服管holding、bulk、gateway凭据/其他session/SSO/frontend/provider/真人均不在本片。

## 验证边界

Fast独占临时真BFF/PG/custody/machine HTTP及fixedsource/runtime窗口，首错/hash/结果另记，不永久新featuretest/fullbuild/D17。V67仅在public验证后做有意义窄66→67/knownold恢复，不重旧宽suite或宣称全平台恢复。

## 实际本地证据——2026-11-20

已执行验证与局限见[阶段实现记录](../implementation/minecraft-gateway/history-through-v70.md)。此节保留标题供已引用的历史资料定位。

## 独立的服管政策与实现

同平台单exact连接END、明确理由/确认/当前发起login≤15m密码，另须当前managed-server权限及**owner执行时**exact连接仍在exact本服的证明。已在别处、当前位置未知、transfer/命令过时或native/connection已替换重连均不动作；迟到不得踢新transfer/重连。pending/已证no-action/acceptedphysical分开，不推bulk/ban/绑定/资格/save/SSO或holding/自动return政策。

V67 当期缺少条件式 scope-checked exact END 协议；全局 `END_CONNECTION` 或当期 `FENCE_TARGET` 不能替代。V67 先终结数据库连接再发全局命令，只适用于已批准的平台范围；服管不能在 owner 当前服检查仍可能拒绝前无条件 END 连接、attempt、challenge 或排不受范围限制的关闭。V67 当期的 `GatewayExecutionService.Command/Ack` 与 `LoginCoordinator.execute:370–389` 没有如实表示条件不动作的结果，`FENCE_TARGET` 对未知或空映射可关闭，历史 ALLOW 也不是当前位置。owner 须绑定确切 native、连接、当前目标及转移代次，拒绝迟到或已过时工作，再分别报告执行关闭、不动作或未知；物理关闭仍须已接受的确切证据。

V68 已实现独立[服管合同](scoped-connection-end-contract.md)：单独授权、一次性 native claim 以及诚实的不动作／不确定回执。上一段说明原 V67 通道不能复用；既发 V67 归档不改。固定实验 native 实证不授部署权。
