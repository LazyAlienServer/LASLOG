# T03——明确结束本人一条Minecraft连接

日期：2026-11-19。用户明确批准：“本人不需要，尽量减少需要输入近期密码的情况，只有真正高危操作才需要”。本人精确连接结束**无额外近期密码门槛**，不得随手加二次认证；不取消独立已定解绑、调查及高危治理政策。[English](../t03-own-minecraft-connection-end-contract.md)。

## 当前权威及范围

V63复用既有BASELINE/SELF `session.self.manage`，不增权限键/catalog发布、管理员冒用或公共执行抽象。每次命令/重放均重新核当前SSO决定/epoch、发起local login、可用platform profile及最终time/authority提交屏障。mutation保原精确Origin/CSRF，不索取或伪造密码证据。归属只用所选连接存储的principal_id及confirmed_at，不按名字/UUID/当前link或服务器历史推导。

新命令要求IDENTITY_CONFIRMED、确切native owner未结束、已检查stateVersion和明确确认。expiresAt仍是原pending确认截止，不是gameplay寿命，不以其过去为由拒绝结束已确认连接。只结束所选一条，其他本人/他人连接不变；不改身份绑定、白名单、ban、route、浏览器/SSO会话、save或provider。

**不提供服管end路由。** 历史ALLOW仅授可读关联，不能据此关闭健康其他服；服管current-target保护和诚实无动作结果缺口仍独立待决，不传染到本人global END。

## 精确wire

均requestId/data、no-store，无伪ETag/If-Match。

`POST /api/v1/me/minecraft/connections/{connectionId}/end`

- body仅`{expectedRevision:"<decimal stateVersion>",confirmed:true}`，一个`Idempotency-Key`符合`[A-Za-z0-9._:-]{8,128}`；无query/未知字段。
- 成功data为`{operationRef,connectionId,state:"ENDED",revision,endedAt,repeated}`，revision精确+1。X-Game-Execution为ENFORCEMENT_PENDING/202或APPLIED/200，只针对本操作捕获command；200/ENDED不证明物理关闭。
- 原key/同connection/同expected显式重放在当前caller权限下返回原fact，repeated=true；不自动POST重试。异body或过期/已擦receipt为409 IDEMPOTENCY_CONFLICT。
- 引用/body/key/query错400 INVALID_REQUEST；foreign/missing不可读404 RESOURCE_NOT_FOUND；旧version409 VERSION_CONFLICT；已结束/未确认target的新命令409 STATE_CONFLICT；认证/profile/SSO错误保所属code。必需写/持久化失败503，全事务回滚，不留下部分operation/command/audit/END。

`GET /api/v1/me/minecraft/connection-end-operations/{operationRef}`

`GET /api/v1/me/minecraft/connection-end-operations/by-key`（一个Idempotency-Key header，无query）

均当前原actor专属，返回`{operationRef,connectionId,state:"ENDED",revision,endedAt,execution:{state,pendingCommands,appliedCommands},physical:{state}}`。decimal计数仅本操作不可变command mapping的0/1，不是累计来源/connection counters。execution为ENFORCEMENT_PENDING或APPLIED；physical为UNKNOWN或PHYSICAL_CLOSED，仅accepted exact native close才允许后者。缺必需mapping/command为unavailable，不伪NOT_REQUIRED。未知key404不证明未commit；首回包丢失后可明确按原key读取或相同原命令重试，不改指向后来连接。foreign/expired operation404，过期/已擦by-key409 IDEMPOTENCY_CONFLICT。读取不续期限、不要密码。

不序列化native handle/gateway/credential/challenge/SSO身份或后续owner。

## 原子权威与确切执行

锁序：当前SSO/local login/epoch→exclusive platform gate→原actor/key锁→存储exact native锁→当前本人connection/version。仅结束此connection及其attempt和pending/consumed challenges。既有V41 confirmed→ENDED trigger同事务派生存储gateway/connection/native的global END_CONNECTION并提高执行floor。V63只捕获本事务source CONNECTION、source/connection精确匹配、END_CONNECTION/null target的一条command，要求恰一。operation、mapping、receipt及MINECRAFT_CONNECTION_ENDED/EXPLICIT_OWN_CONNECTION_END audit必需写缺一全回滚。

复用现machine owner执行/物理ACK，不改协议。owner失联保durable pending/UNKNOWN；DB END/入队甚至APPLIED均不捏造physical。accepted exact native close可在ACK前后对账原command，不影响其他handle/后来重连。ACK仍当前machine与exact command/native/version；本片不改plugin、不冒称native物理验收。

## 生命周期及保留

V1–V62不改。V63新增不可变own operation、actor/key receipt和single exact command mapping，不对可purge connection/native/private detail建FK。receipt payload24h，保key不可复用墓碑；最小operation payload原90天逻辑披露，必需command missing/pending时安全pin。APPLIED后原期限逻辑拒绝早于worker；实际擦除接既有BUSINESS catalogue/guard，audit按原90天。read/replay/restart/迟到close不重置deadline或恢复权威。

operation用绝对2160小时、receipt用24小时，与Java秒一致，不受PG session TZ/DST影响。现SharedRetentionService.runBatch/reconcileStartup真实调用BUSINESS lane；purge_business_text遍历扩展catalogue/view，无kind enum白名单，CONNECTION_END/RECEIPT均真实owner。缺/待定/非APPLIED mapped command使deadline NULL并pin payload；读取缺/未知执行报unavailable。读事务share锁command行，避免ACK完成在逻辑到期判断与投影之间竞态。

terminal account/profile/SSO门槛拒绝后续访问；清理不悄删pending执行。旧restore仍须当前独立suppression/epoch/latestness核验；V63新增恢复影响另待验证，不把旧V62证据改称V63。

## 实证边界

采用已批准D13真PG/HTTP窄fixture及固定source/runtime manifest，实际命令/结果/首失败以execution报告为准。不新增永久测试，不含前端、native启动、真人SSO/账号或生产认证；T02历史读及既有native exact-owner END只按其原边界复用。

## D13实际实证——2026-11-19

固定runtime manifest SHA256为`e06fa349a9846c5befd31aee2ff4c2a45f8e67a65316ce924ccf2b7c0633bbd5`，V63 resource为`0c7cb1be5934382b780e9bd9827100ee32c469011215b7e0ac8b3a973ac2f5f7`。精确报告（本地证据，不随仓库分发）记录真JDK21/FlywayV63/PG18.4/BFF HTTP：Java0／19.97秒／23检查。真证原login前后recent:false、本人精确END202、本人其他及他人连接保留、CSRF/Origin/owner/CAS拒绝、原key/by-key丢回复恢复不重复command、key冲突及必需audit失败全回滚。synthetic current-machine exact native fact仅证closure回执隔离/消费，不是真客户端物理关闭；错误gateway事实保持UNKNOWN。

独立production retention尾片真证DST不影响2160小时、APPLIED原90d payload擦除、missing/真实pending安全pin、24h receipt擦除与key不可复用墓碑。两fixture红（无真实owner的随机command、batch1000越界）原样保留，只修fixture输入，无生产修复、不重Public/DST。显式at_time清理不冒充到期后新HTTP、恢复DB/startup retention、ACK并发或生产latestness。自有进程已停，19成员helper归档逐字节验证后清临时source/classes；V63恢复增量及最终标准build仍开，不称D17/native/前端/真人SSO/部署完成。

V63窄升级/恢复后续：D14/D15报告（本地证据，不随仓库分发），同固定V63首Java0。非空V62 exact-owner行经唯一V63保留；真实旧V63 dump/新DB restore后production owning purge保真实pending执行，独立擦过期24h receipt、拒原key复用，不造closure。仅闭合此pending分支升级/恢复增量，非全startup/suppression/blob/latestness或restored-APPLIED/到期后HTTP验收。D13后无生产代码改动。
