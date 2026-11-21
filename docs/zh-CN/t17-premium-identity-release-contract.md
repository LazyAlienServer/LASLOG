# T17 PREMIUM——当前owner精确解绑

日期：2026-11-19。用户批准“PREMIUM 按建议”：当前owner确认解除已检查PREMIUM UUID/link代次；保同发起login15分钟近期SSO密码。只有一个confirmed，不套OFFLINE存档交接ack、不加额外确认项或MFA。[English](../t17-premium-identity-release-contract.md)。

## 当前权威与wire

复用BASELINE/SELF minecraft.identity_link.self.manage，重新核当前SSO/epoch/local login/platform profile及确切存储owner。POST及每次原key重放都须发起login PasswordEvidenceCustody.withRecent；detail/status/by-key GET不要新密码。保Origin/CSRF、strict JSON、当前权与最终time屏障。这是已定高危解绑，不因本人connection END免密码而取消。

- `GET /api/v1/me/minecraft/premium-identities/{identityUuid}` → 当前本人`{linkRef,mode:"PREMIUM",identityUuid,state:"ACTIVE",revision,linkedAt}`。
- `POST /api/v1/me/minecraft/premium-identities/{linkRef}/release`，一个8–128字符Idempotency-Key，body仅`{confirmed:true,expectedRevision:"<decimal>"}` → `{operationRef,linkRef,mode:"PREMIUM",identityUuid,state:"RELEASED",revision,releasedAt,repeated}`。不接save ack/reason/owner，revision仅加一次，不伪ETag/If-Match。
- `GET /api/v1/me/minecraft/premium-unlink-operations/{operationRef}`及`.../by-key`（一个Idempotency-Key header，无query）→ 原actor专属`{operationRef,linkRef,mode,identityUuid,state,revision,releasedAt,execution:{state,pendingCommands,appliedCommands},physical:{state}}`，不新增密码、不泄后来owner/native。

均requestId/data/no-store。错body/query/key/reference400 INVALID_REQUEST；foreign/missing/OFFLINE404 RESOURCE_NOT_FOUND；旧revision409 VERSION_CONFLICT；原key异link/version或过期已擦409 IDEMPOTENCY_CONFLICT；认证/SSO/password沿原code含403 RECENT_AUTHENTICATION_REQUIRED。重放仅历史代次fact，不碰新link。丢首回包后明确原key GET/同命令重试，不自动重发POST。missing/expired op404，缺必需mapping503。GET不续期或复活披露。

X-Game-Execution为202 ENFORCEMENT_PENDING或200 APPLIED/NOT_REQUIRED。计数是本operation不可变command集合，不是link/subject累计。所有captured exact owner有accepted closure才PHYSICAL_CLOSED，否则UNKNOWN；未捕获owner为NOT_REQUIRED。200/RELEASED/DB END/APPLIED单独都不证明physical。

## 精确代次及原子效果

link_id是不可复用binding代次，management_revision是同link CAS，不是legacy route代次。当前login/recent password→exclusive platform gate→actor/key锁→sorted exact native锁→minecraft-identity:PREMIUM:verifiedUUID，重核ACTIVE linkRef/owner/revision。只选已confirmed且c.link_id为L1、stored principal一致的PREMIUM连接。绝不仅同UUID选其他连接，含unbound pending native。release立即令旧link准入失效；exact captured connection/attempt/challenge权威同事务结束。

现LINK trigger为每exact owner排一条END_CONNECTION。V64只在同事务已存在当前released PREMIUM代次且gateway/native/connection/principal/UUID全匹配的LINK global END时，避免重复CONNECTION trigger排第二条；其他减权、OFFLINE和本人END保原行为。expected_commands为精确owner数，mapping写数须一致；missing/unknown unavailable。command SHARE锁保计数/retention投影不被ACK竞态改变。

operation/map、必需MINECRAFT_PREMIUM_IDENTITY_RELEASED/PREMIUM_UNLINK_CONFIRMED audit、同kind安全通知outbox、key receipt同事务，任一失败全回滚link revision/release和command/authority。不加通用pending-owner attribution fallback，不放宽OFFLINE私有helper。

## 原pending证明与迟到register

unlink前已验证native身份可迟到register，并原本直连当前新link。精确PREMIUM UUID最新RELEASED.ended_at（包括永久账号终结自动release）通过V64 index供cutoff，在同identity key/platform顺序读取。仅PREMIUM要求stored attempt.issuedAt在register与challenge issue/inspect/confirm时**严格晚于**cutoff；相等微秒或更早409 STATE_CONFLICT，不伪NONE/direct成功，不用旧challenge造L2。这是绝对stored-proof屏障，不是IP/name证明、泛epoch或route写。

因此pre-release attempt/pending challenge须新正常native认证attempt及fresh challenge后才能取得新link。不会只因同UUID被unlink物理END；收到明确conflict后应重新取新证明。release后新attempt/outcome/challenge仍走真实已验证PREMIUM UUID/当前owner确认，可建新link_id，不继承L1 consent/ALLOW/角色。旧consumed确认/ALLOW/release重放/迟到physical不影响L2。UUID_HINT/LEGACY_NAME原分支规则保持，release不建删切legacy route，OFFLINE input/ack/key/history不变。

## 持久化、隐私与生命周期

仅新增V64，V1–63不改。独立premium_unlink_operations存原结果与expected_commands，premium_unlink_operation_commands捕获opaque exact commands且不FK到可purge游戏细节，premium_unlink_receipts为独立actor/key域。绝对2160h/24h与Java秒一致、不受session TZ/DST。实际BUSINESS catalogue/guard擦payload。missing/pending/非APPLIED pin operation超过原90d；0owner或allAPPLIED在原deadline逻辑拒绝、再worker擦。receipt24h独立擦且key墓碑不可复用，pending不续key。最小audit/notification沿原90d。read/replay/lateACK不改期限。

当前account/profile/SSO限制约束read/replay，永久terminalization继续权威。LINK/CONNECTION floor与最小mapping跨root/private cleanup保留，不存秘密或restore后接受旧当前权。V64升级/恢复实证独立于V63历史，不混同。

不转移或改PREMIUM/Mojang凭据、entitlements/roles/bans/saves/SSO/frontend/provider。不把OFFLINE存档交接提示套PREMIUM，不删迁存档。legacy管理、服管END和retry政策仍独立。

## 验证边界

D13使用批准的临时真实BFF/HTTP/PG、fixed snapshot、发起login真实password custody、command/notification/audit rollback与synthetic native输入。无永久新测试、真人SSO/native客户端、全build/D17/部署。实际首失败、hash、清理与窄V64升级/恢复另记，不从源码存在推通过。

## 本地实际证据——2026-11-19

D13报告（本地证据，不随仓库分发）：1271文件固定runtime SHA256 `7a81137ea33e49f37d04c2b4186b3b15e988efd59e2ef609218b0de36d1ac2f4`，V64 `fc67b77fd9e58a63fb2961dce375cc74728794600412438b4e73be667bc4c78a`。必要compile0，修正后真BFF/PG18.4/Flyway64 Public Java0/53检查含setup。首fixture901秒先遇login401已保留；451秒/touch/451秒后真证同login authenticated/recent:false再403，更新密码proof继续。无产品修复/放弱auth。

实际单owner release/current-password/key/CAS/Origin/CSRF、audit/outbox/map故障回滚、durable command恰1无漏CONNECTION、unbound pending不END、旧challenge/late-register409、fresh L2、旧key/closure隔离均过。current-machine accepted synthetic exact fact仅消费L1物理回执、不碰L2，非真人物理关闭。独立6检查production retention尾片验DST/actual APPLIED擦除/missing pin/0owner计数/24h key擦及不可复用，非到期后新HTTP。

V64升级/恢复（本地证据，不随仓库分发）首Java0：非空63→64保旧OFFLINE receipt/command与PREMIUM L1/L2；真实旧dump/新DB restore保**两个production LINK commands与expected2**、真实pending pin/过期key独立擦/不可复用、cutoff及后来L3，无伪closure。仅direct owning persistence/retention，非startup/allowner/blob/latestness/restoredAPPLIED/public多owner或竞态认证。自有子进程已停，helper字节归档核验后清；D13冻结后无生产代码改动，不称全build/D17/native/前端/真人SSO/部署完成。
