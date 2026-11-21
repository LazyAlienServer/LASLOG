# Minecraft 网关 API——字段契约草案

T17／V49已实现独立[人类OFFLINE释放契约](t17-offline-identity-release-contract.md)：GET `/api/v1/me/minecraft/offline-identities/{identityUuid}`读取当前本人ACTIVE OFFLINE详情；POST `/api/v1/me/minecraft/offline-identities/{linkRef}/release`使用原`Idempotency-Key`及严格`{confirmed:true,saveHandoverAcknowledged:true,expectedRevision:"0"}`；GET `/api/v1/me/minecraft/offline-unlink-operations/{operationRef}`只给原principal最小exact-operation执行／物理结果。不伪ETag／If-Match版本，旧revision409 VERSION_CONFLICT，foreign／missing／PREMIUM404。release核发起login近期密码及当前owner，捕获commands仍pending则202；200或RELEASED均不等物理关闭。旧native／challenge／ALLOW／replay不能给新link代次授权。machine wire不变，PREMIUM解绑／legacy route仍未定，不作为此API别名。

2026-11-03 V45／[ADR-0038](adr/0038-discover-gateway-endpoints-and-bind-business-servers.md)：[端点契约](gateway-endpoints-contract.md)已实现GET／PUT `/api/v1/gateway/endpoints`、平台GET清单／PUT端点绑定及name＋endpointRevision准入。正常插件不再发送配置的业务UUID目标，由LASLOG解析认证gateway／name绑定；响应保解析targetServerId并加targetServerName／endpointRevision。旧UUID wire仅清单前兼容，端点变化失效重放／排旧目标持久执行；其他草案段落保显式状态。

W09-H：[physical-close恢复wire](w09-native-closure-recovery-contract.md)实现当前exact gateway proof下GET `/api/v1/gateway/native-connections/{handle}/closure`→200／no-store `{nativeHandle,state:PHYSICAL_CLOSED|UNKNOWN,acceptedAt}`。V43分独立接受close与business-END reason，历史重投／读取不授native权。ADR-0037失联保既有gameplay，新入服／转服仍当前授权，pending不变成功。

W09-G：[全来源状态契约](w09-game-reduction-reporting-contract.md)补既有来源mutation202／X-Game-Execution及caller保护ban／server／platform／visitor／gateway execution GET。累计汇总含级联／旧pending，不是单次receipt。V42／47、18／184 native active矩阵及普通675／BFF104通过。machine poll／ACK仍W09-F，不造人类link-release或SSO管理endpoint。

当前W09-F：[持久执行协议](w09-gateway-execution-command-contract.md)／ADR-0036实现gateway GET execution-commands长轮询、GET command状态、POST确切owner ACK。准入加十进制字符串executionVersion，owner floor挡迟到ALLOW／permit。权益remove／surrender202／X-Game-Execution及管理／本人execution GET分事实与回执。V41／目录47；普通672／选定BFF95／插件91／转服10／96通过。下文E对该实测边界已替代，其余草案API仍建议。

W09-E：[真实正向Paper转服](w09-positive-paper-transfer-contract.md)验actual native／Limbo／client既有准入响应，不暗加arrival／commit／撤权命令API。来源减少后原及时ALLOW仍可到Paper，8／73矩阵明确标production commit未就绪／R11缺口。

- 日期：2026-09-29
- 当前W09-D：[直接准入契约](w09-direct-minecraft-admission-contract.md)／ADR-0035取消独立票，确认OFFLINE在当前检查后read为`offlineSessionReady:true`。V40／普通658／选定BFF93／插件80及browser-native6／68直接DENY通过，下文C／B的false-readiness／pending-only保当期范围。
- 状态：W09-A service凭据、W09-B登录记录、W09-C确认及W09-D直接逐目标准入已按各自契约实现；ADR-0035取消独立Join Pass，其余event／commit／provider字段仍建议
- 依据：[网关规则](minecraft-gateway-contract.md)、[接管方案](minecraft-authentication-takeover.md)、[ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md)
- 英文源文档：[Gateway API](../minecraft-gateway-api.md)。公共wire／持久及service身份遵从各自owning契约，凭据机制已由ADR-0033／W09-A选择；下文未决game route／lifetime／binding／admission字段仍建议，示例ID仅说明。

### W08-L适配边界——2026-10-25

W09-C 集成（2026-10-28）：[所属§4](w09-minecraft-browser-confirmation-contract.md)已验实际 native／browser／BFF／PG 确认路径，下列已交子集取代下文对应草案字段，不新增 pass／admission API：

| 实际 method／path | 请求及响应 `data` |
| --- | --- |
| `POST /api/v1/gateway/connections/{id}/challenges` | gateway Bearer／当前归属；`Idempotency-Key` 等于 `{operationId,replaceChallengeId:null或UUID}` 的 operation。201 `{operationId,connectionId,challengeId,purpose,mode,exactName,expiresAt,confirmationUrl,secretDelivery}`。仅 `FIRST_DELIVERY` 带 URL，fragment token 绑定 challenge ID；原 key 重放为 null URL／`ALREADY_DELIVERED`。 |
| `POST /api/v1/minecraft/challenges/inspect` | 当前 BFF cookie／Origin／CSRF；`{token}` → `{challengeId,purpose,mode,exactName,expiresAt,bindingStatus,routeEffect}`，不绑定或消费。 |
| `POST /api/v1/minecraft/challenges/confirm` | 相同浏览器检查；`{token,confirmed:true}` → `{challengeId,bindingStatus,connectionState:"IDENTITY_CONFIRMED",linkId,repeated}`。主体来自本地 SSO 托管，不由游戏或浏览器字段指定。 |

6个隔离场景／64条具名检查及 browser／DB 断言通过。既有 GET connection state 为机器确认观察，仍 `offlineSessionReady:false`，无 target ALLOW。插件78／前端157unit／5项生成页面 browser通过；真实 SSO／provider／Paper及生产验收分开。

W09-C 本地更新（2026-10-27）：[确认契约](w09-minecraft-browser-confirmation-contract.md)扩展实际登记／读取边界，支持 `CONFIRM_OFFLINE_CONNECTION`、`CONFIRM_LEGACY_ROUTE_OWNER` 及已绑定 PREMIUM 的 `NONE`／`IDENTITY_CONFIRMED`。读取／重放检查当前 SSO／绑定／路由，`offlineSessionReady` 仍 false。完整普通636／选定 BFF93通过；下文 B 为历史，不接受其余 pass／admission 草案字段。

W09-B更新（2026-10-27）：[已实现attempt-connection契约](w09-login-attempt-connection-contract.md)对**已交子集**取代§§2–3，精确echo operation／native handle／sequence并严格逐record归属-state。真实接口已建attempt／记成功outcome／登记读取结束pending connection，且无reply前也可physical-handle end；browser challenge-pass-admission仍无，登记仅BIND_IDENTITY／AWAITING_CONFIRMATION。883 backend-native JUnit／plugin74／真实backend-native10模式105runtime断言通过。下文更大outcome-events-retryWindow草案不暗转已接受：native failure走明确native-end，无window writer。当前精确JSON／V38见owning文档。

W09-A补充（2026-10-27）：[服务凭据契约](w09-gateway-service-credentials-contract.md)／[ADR-0033](adr/0033-use-laslog-managed-single-gateway-credentials.md)已交付真实`GET /api/v1/gateway/service`及平台专用`/api/v1/admin/gateways` create-detail-scope-rotate-revoke HTTP，V37持久／current-generation与target-scope／secret单次交付；860 JVM-SDK-BFF-host通过。只交付选定单key机制／local service边界，下文建议login-attempt-outcome-connections-challenge-admission仍待实现，插件backend port及逐记录归属仍须接，不将fixture ID冒充真实登记。

O补充：[§20](w08-gateway-evidence.md)实现[内部协调器](minecraft-login-coordinator-contract.md)，typed backend-native-waiting端口及现有JSONclient。operation-session-version字段须审wire映射，不新增`prepareAdmission` endpoint或冻结缺失字段；真实attempt-connection-challenge-browser-pass-service仍待完。

P补充：[§21](w08-gateway-evidence.md)在独立provider fixture把未改core接上真实native事件／物理close及原件Limbo，15模式／210断言通过。`fixture-attempt-*`／`fixture-connection-*`是进程内port回复，不是LASLOG生产ID或已实现HTTP route。真实service认证／current pass-session／browser／durable unknown-end仍须映射；负向target不接受native ALLOW／commit。

N补充：[§19](w08-gateway-evidence.md)仅新增`/__w08_n` recent observation／generation夹具，历史receipt不续观察；recent不等于物理live或游戏权，过期时本地channel可仍active。当前service／producer fence、生产lease重新建立及heartbeat字段仍须审，不新增`/api/v1`或接受接管政策。

M补充：[§18](w08-gateway-evidence.md)验证所测强杀proxy后恢复prepared fixture操作，含已真实capture CLOSED。默认只读／显式原key历史重交不能创建native／connection权；不新增生产endpoint／recovery动作或retention政策，consumer上游loss及真实association／service／live仍开。

[原生事实投递建议](minecraft-native-fact-delivery-proposal.md)及[证据§17](w08-gateway-evidence.md)区分K local receipt／collector观察stream／login attempt／真实LASLOG登记connection。现有outcome／events草案尚未冻结native handle-seq ACK、service配置或持久提交恢复。L只实现`/__w08_l` loopback夹具，不是本文endpoint。commit丢响应仍local未确认，诊断receipt read／late ACK不复活失败native连接；缺CLOSED不证明live。最终字段schema／retention／恢复须保这些边界。

### 实现记录——2026-10-01

LASVCPlugin 已有独立的准入 HTTP 客户端，实现本草案的 JSON 请求/响应、引用/期限检查和有限传输。代理监听仍使用旧布尔 PlayerAuthURL，但已异步化，检查实际目标并保护连接/转服竞争。LAS LOG 登记及网页确认接口尚未实现，因此 JSON 客户端未接到活动连接，不把本地追踪 ID 伪装为后端已登记连接。17 项 HTTP/事件/并发测试和插件打包通过，实际代理与后端端到端仍待联调。

## 1. 公共字段与权限边界

- 服务路径 `/api/v1/gateway`，浏览器路径 `/api/v1/minecraft`。使用 HTTPS 和独立网关服务鉴权；`gatewayId` 从认证推导，不由请求体选择。
- 每次检查尝试/连接归属及受管服务器范围。网关报告实际网络证据，浏览器不能报告官方认证或指定他人身份；绑定主体来自当前 LAS LOG 会话。
- JSON；不透明、不可复用 ID；RFC 3339 UTC 时间；UUID 用标准带连字符形式，比较解析后的数值。保留 `exactName`，服务端按与区域无关规则派生小写 `nameKey`。
- 成功格式建议 `{"requestId":"req-example","data":{}}`；错误为 `{"requestId":"req-example","error":{"code":"CONNECTION_ENDED","message":"连接已结束"}}`。不泄露秘密和其他绑定者资料。
- 写操作要求限定主体和操作的 `Idempotency-Key`；同键不同内容返回 `409 IDEMPOTENCY_CONFLICT`。重放前仍鉴权，只确认原操作，不能恢复绑定、连接或延长期限。幂等保留时长待定。
- 含秘密响应使用 `Cache-Control: no-store`；令牌/正文不进入通用日志、追踪、分析或普通幂等响应存储。

## 2. 登录尝试与证据

### `POST /gateway/login-attempts`

必填 `gatewayConnectionId`（网关内每条实际连接新建）、`exactName`、`clientProtocol`、`effectiveProtocol`、`uuidSource`；`declaredUuid` 可选。

`uuidSource` 为 `CLIENT`、`ABSENT`、`SYNTHESIZED`、`UNKNOWN`，由可信网关适配器报告。CLIENT 要求原始字段存在且 UUID 可解析；ABSENT 要求协议允许并实际省略。必填格式错误不是缺失。来源合成/未知返回 `422 UUID_SOURCE_UNSUPPORTED`，直到适配器能确认原始字段，不静默分流。

`201` 返回 `attemptId`、`gatewayConnectionId`、`routingMethod`、`selectedMode`、`decisionReason`、`issuedAt`、`expiresAt`。UUID_HINT 附 `profileEvidenceId`，选 PREMIUM 时附 `expectedPremiumUuid`；LEGACY_NAME 附 `routeGeneration`，使用窗口时附 `retryWindowId`。尝试有效期有限，具体值待定。

原因码候选：`UUID_PROFILE_MATCH`、`UUID_PROFILE_MISMATCH`、`PROFILE_ABSENT`、`LEGACY_ROUTE`、`LEGACY_RETRY_WINDOW`、`LEGACY_PROFILE_PRESENT`。官方查询失败且无可用资料返回 `503 PROFILE_LOOKUP_UNAVAILABLE`，不能用旧路由代替 UUID 分支查询。响应只指示握手，不授予游戏访问；重试不延长原期限。

### `POST /gateway/login-attempts/{attemptId}/outcome`

字段：`eventId`、`outcome`、`observedAt`；`PREMIUM_AUTHENTICATED` 附官方 `verifiedProfile`（`uuid`、`exactName`）。结果枚举：`PREMIUM_AUTHENTICATED`、`OFFLINE_PROFILE_READY`、`AUTH_REJECTED`、`INCOMPLETE_UNKNOWN`、`DEPENDENCY_UNAVAILABLE`、`ADMINISTRATIVE_REJECTION`、`DISCONNECTED`。服务端接收时间及状态控制期限，网关时间不能延长它。

证据必须与原决策模式一致，原始官方资料与后续可变玩家资料分开保存；终态不能被旧事件覆盖，未知中断不伪装成官方凭据错误。

返回确认及可空 `retryWindow: {windowId, expiresAt}`。只有待验证的 LEGACY_NAME 结果条件可开窗口，且要原子重查尚无路由及代次。UUID_HINT 不改兼容状态，重复事件不延长 5 分钟。

## 3. 活动连接登记与状态

### `POST /gateway/connections`

字段：`attemptId`、`gatewayConnectionId`、`onlineMode`、`originalProfile` 与 `effectiveProfile`，两种资料均含 `uuid`、`exactName`。绑定原尝试，网关不能改分支或替人选主体。

要求对应握手已成立。PREMIUM 使用官方证据，UUID_HINT 正版结果须与预期 UUID 一致；OFFLINE 必须等于服务端按精确登录名复算的 UUID。未授权改写最终资料返回 `409 IDENTITY_EVIDENCE_MISMATCH`。

`201` 返回 `connectionId`、`routingMethod`、`mode`、`effectiveUuid`、`confirmationRequirement`：`BIND_IDENTITY`、`CONFIRM_OFFLINE_CONNECTION`、`CONFIRM_LEGACY_ROUTE_OWNER` 或 `NONE`。NONE 不是入服允许。实际重连必得新连接 ID，原登记的网络重试则不新建。

### `GET /gateway/connections/{connectionId}`

返回 `stateVersion`、`state`（`AWAITING_CONFIRMATION`、`IDENTITY_CONFIRMED`、`ENDED`）、`confirmationRequirement`、已知 `activeBackendId` 及网关必要的最小身份/绑定引用，不返回其他资料或全量权限。IDENTITY_CONFIRMED 只允许继续请求准入。轮询或通知提示均可触发读取，投递通道待定。

## 4. 网页挑战

### `POST /gateway/connections/{connectionId}/challenges`

不接受调用方指定主体、模式或 UUID。可选 `replaceChallengeId` 明确替换本连接待处理挑战；限流并立即使旧凭证失效。

`201` 返回 `challengeId`、`purpose`、`mode`、`exactName`、`expiresAt`、含不透明单次凭证的 `confirmationUrl`。purpose 由服务端决定，为 `BIND_IDENTITY`、`CONFIRM_OFFLINE_CONNECTION` 或 `CONFIRM_LEGACY_ROUTE_OWNER`。挑战有效 5 分钟，不等于重试窗口，也不自动决定整个等待环境的停留上限。

秘密单次交付建议：首次响应带 URL；幂等重试只返回元数据及 `secretDelivery: ALREADY_DELIVERED`，省略 URL。交付丢失时用新键明确替换，不存明文供普通重放。替换频率与总等待上限待定。

### `POST /minecraft/challenges/inspect`

请求 `{token}`，不消耗凭证，返回确认页所需挑战 ID、精确名字、模式、用途、到期时间；未登录时最小化显示，不暴露其他绑定者。打开链接或 SSO 回跳不能自动绑定。秘密传递和 referrer 防护依公共会话契约。

### `POST /minecraft/challenges/confirm`

请求 `{token, confirmed: true}`，要求当前 LAS LOG 会话、CSRF、入站资格与足够新鲜的账号准入；用户明确确认显示的模式/名字，OFFLINE 必须明示。

原子检查连接/挑战/绑定/分支，建立缺失绑定或确认当前绑定者。UUID_HINT 不受相反兼容路由限制；LEGACY_NAME 还检查代次，按建议的绑定者确认策略建立缺失路由。消费挑战并审计，返回 `bindingStatus: CREATED | EXISTING_OWNER_CONFIRMED`、`connectionState: IDENTITY_CONFIRMED` 和不透明引用，不返回入服许可或 OAuth Token。无白名单不能回滚有效绑定。

## 5. 直接逐目标准入——W09-D／ADR-0035

原 `/join-passes` 签发／替换／消费方案已取消。已确认连接就是后端管理的离线会话，不存在pass secret或独立session表。实现、显式配置及验收边界见[W09-D](w09-direct-minecraft-admission-contract.md)。

### `POST /api/v1/gateway/connections/{connectionId}/admissions`

每次实际正式服转移均调用，包括首次进入、命令、传送门、插件重定向、kick fallback 和新重试。请求：

```json
{
  "transferId": "transfer-example",
  "transferSequence": 7,
  "targetServerId": "server-example"
}
```

targetServerId 来自受控 RegisteredServer 映射，服务主体须有该目标范围权限。模式、UUID、主体从已登记连接推导，不能在正文改身份。transferSequence 在该连接单调增加，旧/并发操作不能覆盖后续目标。同一次网络重试使用相同键、ID、序号，真正新转服创建新操作。

正版要求当前官方绑定及已确认分支；离线直接使用当前owner网页确认的连接。后续换服保留该连接认证、不再网页确认，但每个目标请求新准入；解绑再绑、断线及安全撤销使旧会话失效。`offlineSessionReady`仅在当前核对有效的OFFLINE确认连接为true，绝不是target ALLOW。

LAS LOG 检查当前绑定/归属、SSO 观测、平台限制、服务器生命周期、白名单、封禁、访客支持。策略正常完成后 HTTP `200` 返回 ALLOW 或 DENY。例如：

```json
{
  "requestId": "req-example",
  "data": {
    "decision": "ALLOW",
    "decisionId": "decision-example",
    "connectionId": "connection-example",
    "transferId": "transfer-example",
    "transferSequence": 7,
    "targetServerId": "server-example",
    "reasonCode": null,
    "authorizationRevision": "revision-example",
    "issuedAt": "2026-09-29T04:00:00Z",
    "expiresAt": "2026-09-29T04:00:05Z"
  }
}
```

示例相差5秒不是生产TTL。W09-D要求显式正值decision-validity且不超过一分钟SSO证据边界，并按SSO／连接／支持期限缩短。ID为规范UUID，sequence为正整数≤2^53−1，Idempotency-Key等于transferId。DENY携带相同引用／metadata和安全reason（`WHITELIST_REQUIRED`、`SERVER_BANNED`、`VISITOR_ACCESS_ENDED`、`SERVER_INACTIVE`、`IDENTITY_CONFIRMATION_REQUIRED`）。机器scope不足403，未知／结束连接404／409，旧sequence或输入冲突409；本地未知target在service I/O前拒绝。权威不可用503，绝不ALLOW。

收到ALLOW后重查本地连接、最新转移、最终目标、期限及已知失效事件，仅本次单用。后续redirect须新请求；过期／撤权／授权快照改变的重放返回`409 ADMISSION_NO_LONGER_VALID`，不刷新ALLOW。HTTP丢回复不证明物理到达，arrival报告不替代转服前执行。

决定到实际转服提交之间的撤销传播/竞争仍需版本及确认契约，不能凭 HTTP 响应宣称已解决分布式立即撤销。A 转 B 被拒绝时，A 连接健康且仍独立有权则留在 A；否则只去已配置的受限等待环境或断开。依赖故障本身不撤销 A 的既有会话。

## 6. 连接事件

### `POST /gateway/connections/{connectionId}/events`

字段 `eventId`、`sequence`、`type`、`observedAt`，可选 `transferId`、`decisionId`、`backendId`、安全 reasonCode。类型 `WAITING_ENTERED`、`BACKEND_CONNECTED`、`TRANSFER_FAILED`、`HEARTBEAT`、`DISCONNECTED`；等待事件明确 PAPER/LIMBO，虚拟 Limbo 不伪装成 RegisteredServer。

先去重再有序应用。终结断线不能被迟到心跳/到达恢复，再连必须新 ID。返回 `acceptedSequence` 和 `connectionState`。心跳期限、可靠 outbox 和保留待定，暂时故障本身不要求踢出现有游戏会话。

## 7. 等待展示与未定契约

[设计计划](v1-design-delivery-plan.md) 将公共字段/幂等放入 D0，SSO 强度/状态放入 D1，授权版本放入 D2，服务/路由/期限/提交竞争放入 D3。真实接口接入前先确定对应契约；D4/D6 验证交付，不是到那时才决定策略。

Paper 和 Limbo 共用接口及归属检查，适配器仅展示链接并保持/释放物理或虚拟等待环境。TaskEvent 继续或退出虚拟世界不等于目标服允许；不向网关发送密码，不同步 LimboAuth 密码。

建议 AUTO 配置下，明确配置 Paper 则使用 Paper，未配置才用虚拟 Limbo。已配置但不可达属于故障，不默默放入正式服或改变拓扑；虚拟模式缺兼容 LimboAPI 应明确启动失败。

W09-A–D按所属契约交付service身份／登录／挑战／直接准入。ADR-0035取消pass重发TTL，决定有效期显式配置。物理commit／撤权、窗口精确触发重开、route管理、完整waiting／reload／heartbeat／恢复及生产latestness／provider／client／真实账号验收仍待完，管理员`/changes`未冻结。
