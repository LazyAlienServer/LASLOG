# 网关连接端点

日期：2026-11-03。[ADR-0038](../adr/0038-discover-gateway-endpoints-and-bind-business-servers.md)记录已接受的发现与绑定模型；原版 Velocity 与历史原生候选共用此模型。

## 操作流程

1. 在`/manage/servers`建立业务服务器，规则、管理员、白名单及封禁继续独立归属。
2. 在`/admin/gateways`完成近期密码，填写名称／理由／明确确认登记空网关，把仅首次响应交付的凭据保存到代理启动进程的指定环境变量；登记无需服务器UUID。
3. 按[当前插件配置](../../../docs/zh-CN/gateway/register-and-bind.md)填写设置，包括 `endpoint-interval`、预建保护 journal，移除全部旧 `target.*`、`initial-target` 及 `auto-enter`。Velocity 原生路由负责选择初始目标。
4. 启动获准的代理。插件读取 `ProxyServer.allServers`，排除配置的专用等待服，上报游戏端点名称／地址／端口并周期对账，不虚构或自动绑定业务服务器。
5. 读取网关列表、选择网关、加载端点及可绑定业务服，明确把端点绑定到所需业务服。未绑定／absent端点不准入。刷新／重新登录不重放绑定。
6. 验浏览器连接确认及逐目标白名单准入，平台管理员不等白名单。绑定变更可能202／pending，须明确检查网关执行状态和真实玩家连接。

## 身份与归属

`gateway_endpoints`为每个精确`(gateway_id,server_name)`保存稳定端点：UUID、上报host／port、present、单调revision及可空opaque `bound_server`。地址只是受信网关metadata，LASLOG不抓取地址；有界语法支持IPv4／ASCII hostname／无方括号IPv6，不接凭据／path／query，不通过DNS猜身份。

一个业务服可绑定多端点，包括同网关不同名和跨网关端点。只解绑一个端点时，另有绑定仍保scope。scope是绑定的去重并集，包含保留历史绑定的absent端点；absence本身拒端点准入。改名产生新未绑定端点，旧端点absent；同名重现保ID／绑定并推进版本。present只表示最近清单中存在，不代表当前可达／物理live；网关失联不静默清清单或踢既有gameplay。

V45新增端点清单、身份、不可变最小绑定归因及准入端点key；V1–V44不改。永久绑定归因只含actor／opaque ID／前后target／revision／time，自由理由继续用既有平台审计两年保留，不新增永久文本存储。业务删除在根删除前清当前绑定并推进inventory，保留端点发现及最小操作／绑定身份；移除VC目标不删业务规则／白名单、不造物理close回执。

## API与并发

| 路由 | 契约 |
| --- | --- |
| `POST /api/v1/admin/gateways` | `{name,reason,confirmed}`＋Idempotency-Key登记空网关；已有`{serverIds,...}`client保留清单前兼容，旧receipt不重发secret。 |
| `GET /api/v1/gateway/endpoints` | 当前Bearer网关的`{revision,endpoints}`，无他网关selector。 |
| `PUT /api/v1/gateway/endpoints` | `{expectedRevision,endpoints:[{serverName,address,port}]}`完整当前清单，精确版本CAS；旧／迟到清单412，重名／类型错400，不接受binding字段。 |
| `GET /api/v1/admin/gateways/{id}/endpoints` | 当前平台管理员读清单，私有地址不向参与者披露。 |
| `GET /api/v1/admin/servers/{id}/gateway-bindings` | 同网关清单的当前平台管理员权限；只读确切、未受抑制的服务器，不接收查询参数。返回活动网关下前 100 条保留绑定，只含网关引用及名称、端点名称、上报状态和版本；`hasMore` 仅表示授权结果超出此窗口，不返回总数、地址、凭据、实时状态或拒绝范围的数据。 |
| `PUT /api/v1/admin/gateways/{id}/endpoints/{name}/binding` | `{serverId:UUID|null,reason,confirmed}`＋强`If-Match: "vN"`，当前管理员／原login近期密码／真实ACTIVE目标／绑定要求present／必需audit-history／最终版本与写入检查。可解绑absent；旧版本412、缺版本428。 |
| `POST /api/v1/gateway/connections/{id}/admissions` | `{transferId,transferSequence,targetServerName,endpointRevision}`；Bearer推导网关，当前绑定解析业务UUID。响应echo确切name／revision及解析targetServerId和既有decision／floor／deadline。 |

清单、绑定和准入用既有platform gate再gateway／endpoint／native锁序列化，锁内无远程IO。清单变化不改credential generation；绑定同事务推进gateway／inventory／endpoint并派生scope；必需scope／history／audit／write被跳过则回滚。固定服务器管理员不能绑定，发现凭据不能调浏览器管理。不增能力，复用`platform.gateway.manage`，仍`w09-a1`／47。

清单存在后拒旧UUID准入。升级保已有scope且不猜端点绑定，首次明确端点绑定按端点绑定建立scope并集；inventory模式拒手工scope编辑。仅为已有隔离client前向兼容，不是正常插件另一运行模式。

当前上限：每gateway保留100个端点名、每清单100项、64字符ASCII目标名、255字符host及有效TCP端口；有界严格service JSON拒重复／未知字段。移除的身份仍占100上限，无静默清理／重用。`endpoint-interval`显式100ms–5min，原provider最大128跟踪连接及所有transport／journal上限不变。

## 执行与真实转服

端点准入在原不可变transfer旁保存确切endpoint ID／name／revision。重放重核当前端点、业务策略、owner／floor和原deadline；地址／存在性／改绑不能把旧结果变新准入。端点变化给旧业务target及确切connection／native owner排既有FENCE_TARGET。多端点可同target，协调器将解析业务target与VC名分记以处理floor／ACK。未知held归属保守关闭，不伪造clean fence。

插件准入前读／对账端点，另有轮询使已知旧permit失效；实际native claim前核精确name／address／port、当前清单／端点快照、native owner、transfer sequence、expiry及execution floor。发准入前在native owner记录解析业务target，使持有B决定时可fence B并保独立已知A连接；不在native owner线程阻塞网络／DB。远端绑定commit可能先于指令送达，仍诚实202／pending，不是分布式事务或未送达已执行证明。ADR-0037保失联既有gameplay、拒新当前授权工作；成功GET／poll不等身份或可复用game授权。

游戏准入针对 `ServerPreConnectEvent` 结束后的最终注册端点；原生改写 A→B 后不得以 A 的决定连接 B。未绑定或拒绝的 B 不应打开该后端连接，也不影响已建立且健康的 A。

## 验证与运行边界

最终本地证据：普通后端完整build686项、选定EntryBff107项、插件完整build109项、正常入口native1个JUnit（7场景／104条具名检查），均零error／失败／跳过。前端lint／Stylelint／typecheck／静态生成、166单测及完整171浏览器／HTTP通过，最后登记幂等修改后4项网关浏览器再次通过；已看375px／24px／reduced-motion／键盘截图。普通／native插件及固定SDK的opt-in BFF已重建。source／artifact／XML／secret扫描capture为`back-end/laslog-server/build/gateway-evidence/endpoint-discovery-1793721488687649300/evidence.json`；当前native报告阶段隔离验证记录（历史档案，不随仓分发），native-P插件SHA256为`8b6029b575030ffe32df82112f2e0d6786cc1aa5165a1a0b0d65c7d565303786`。

保留开发失败：Docker不可用造成DB跳过不计验证，启Docker后补跑；初始清单等待错误要求未变化也PUT，随后又早于实际发现完成；fixture目标名冲突且把诊断replay计作新玩家操作，均修fixture断言不放宽真实端点／native检查。V44升级fixture的`application_intake`列名修正；同build并发一方强制编译造成另一方缺class，顺序补跑通过。既有PaperVersionFetcher外部超时与另一次真实冷Paper／Via unmatched-keepalive断开保留失败（`paper-transfer-6d056cc4...`、`paper-transfer-ad40e20b...`），之后严格完整七场景通过，未忽略错误／加超时／修改Paper-Via行为，不宣称修复历史keepalive兼容问题。另修旧通知宽泛文本selector及异步请求计数过早断言，保精确item状态与最终请求完成。

真实PG覆盖仅发现／未绑定拒绝、inventory CAS／同清单幂等、坏名／重名、同名重现、端点版本准入／重放、旧UUID绕过拒绝、多端点派生scope、改绑不移动白名单、必需history回滚及V44→V45保凭据／业务scope不造端点。HTTP／BFF保Origin／CSRF／当前admin／password／version；浏览器覆盖明确绑定、pending独立检查、密码拒绝无重放、secret首次交付不storage及375px／24px文本。

历史正常入口 native 七场景：手动正向、自动正向、无白名单、在线权益撤销、游戏后端不可达、在线端点解绑、持有 ALLOW 时解绑；这是 P／Limbo／Paper／758 与 test-only 身份的固定记录，不是候选结果。候选以外部等候后原生选服及 Limbo 原生初始恢复替换旧的手动／自动入口场景，保留在线解绑物理关闭＋ACK 及 held 解绑拒重放、无 native permit／Paper 到达的要求。

目标本地BFF／proxy加载迁移和制品后UI才可使用；构建和fixture测试未对操作员数据库应用V45。最终检查时旧本地BFF／edge／SSO均未监听，本轮未重启操作员服务。SSO由所属操作员启动后，再以保留外部配置启动新BFF应用V45及HTTPS edge。保留`build/local-sso`私有配置／key，勿clean。本轮不修改／构建／启动SSO，不部署生产、不seed凭据、不Git commit。
