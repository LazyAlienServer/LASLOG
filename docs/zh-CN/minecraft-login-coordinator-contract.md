# Minecraft新登录协调器——内部契约与已实现核心

[W09-J](w09-configured-plugin-entry-contract.md)提供正常配置入口／runtime生命周期及隔离固定P制品，复用既有core，正常启动不再选择旧boolean检查。插件105／配置5／64及当前到期／转服／恢复回归通过。仅验758／Limbo，现代原始UUID来源／标准provider／生产验收仍开放；下文入口待完成说明按当期范围理解。

[W09-H](w09-native-closure-recovery-contract.md)补独立最小已观察close journal／recovery及closure query，不从历史恢复旧coordinator／permit。新native／registration／target dispatch核local capture health；ADR-0037不因LASLOG失联批量踢既有gameplay。business `/end`不能替exact physical signal。插件100／当前四native任务通过，未捕获仍pending，生产bootstrap／provider／restore保边界。

[W09-F](w09-gateway-execution-command-contract.md)新增main独立有界GatewayExecutionPoller／严格HTTP command及确切owner execute。逐目标单调floor挡旧ALLOW／未用permit；已claim旧native转服／affected active须终止确切channel并等physical close future。独立已知无关目标保留、重授不清floor、未知owner仍pending、丢无secret ACK缓存重投。插件91及真实10／96 native-Paper矩阵通过；生产／crash持久／liveness边界明确，下文O–E为历史。

[W09-E](w09-positive-paper-transfer-contract.md)要求native `transferTimeout`与service期限分开且显式提供。native失败／超时撤销旧sequence／fence，已claim且commit未知则结束确切flow，避免waiting与迟到arrival竞争。原件Limbo公共RegisteredServer hook退出／实际post-connect完成。新增3测插件83，transfer8／73验正向到达并**复现而未关闭**R11。

- 日期：2026-10-26
- W09-D更新：main协调器现直接调用`TargetAdmission`，无`prepareAdmission`／JoinPass／preparation期限／发票不确定状态。main `HttpLoginBackend`严格适配实际直接准入；插件80／真实browser-native6／68直接DENY／B10／105通过，正向物理commit／provider仍下一步。
- 状态：主源码及 W09-C 隔离真实 native／Limbo／browser／BFF 确认已验；生产入口、offline session／pass和完整 target／provider验收仍后续
- 依据：[身份规则](identity-and-minecraft-access.md)、[ADR-0020](adr/0020-use-one-authentication-route-per-name.md)、[ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md)
- Wire边界：已交 W09-A／B／C 字段遵从各自[网关API](minecraft-gateway-api.md)契约；其余内部 admission port **不是**新接受endpoint／schema
- 证据：[W08-O §20／W08-P §21](w08-gateway-evidence.md)
- 英文源文档：[Coordinator Contract](../minecraft-login-coordinator-contract.md)

W09-C 集成更新（2026-10-28）：[§4](w09-minecraft-browser-confirmation-contract.md)新增实际挑战映射／严格链接校验及 main 有界 `ConfirmationPoller`，owner线程单次报告、有限等待到期。6个真实 native／Limbo／静态browser／BFF／PG 场景／64条具名检查通过；插件78、前端157unit／5项 browser通过。Admission preparation仍明确不可用；下文B／O／P范围保留当期历史。

W09-B历史更新：[真实HTTP-backend契约](w09-login-attempt-connection-contract.md)新增main `HttpLoginBackend`及独立`NativeConnectionLifecycle`，B当时未改core。独立physical-handle end及10模式真实native清理仍已验，并用当前制品回归；B的pending-only／challenge未实现范围由C扩展，生产／provider／admission验收仍分开。

## 1. 实现与归属

主源码`LASVCPlugin/src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/login/`含：

| 文件／组件 | 已实现责任 |
| --- | --- |
| `RoutingRules` | 对已提供权威事实按UUID hint优先／名字route-window-profile选择，无I/O／写状态 |
| `LoginCoordinator` | 每物理连接异步routing→identity→registration→waiting-confirmation→target生命周期 |
| `LoginContracts` | 显式native channel／waiting／backend／admission／end observation端口及secret脱敏wrapper |
| `ConfirmationPoller` | 显式有界跟踪连接／单在途当前状态读取、owner线程确认通知及关闭／untrack，不代替持续游戏执行 |
| 现有`LasLogAdmissionClient` | 实现`TargetAdmission`，复用有界／引用期限校验JSON传输 |

协调器只生成**operation／transfer关联ID**，attempt／业务connection ID只来自`LoginBackend`并核原请求／native handle／身份。native handle不是Minecraft UUID或人类主体；每channel一次claim及引用身份阻止重启已结束物理对象、按同名UUID挂重连。

native／waiting effect及state transition都在确切channel owner executor；service／HTTP方法调用在独立注入executor，期限覆盖排队／调用／返回stage，含尚未返回future就阻塞的方法。queued工作开始前核local ended，若executor在native owner执行则拒。runtime必须给独立有界、非阻塞排队或拒绝型executor，关服前保留cleanup可用；core不抢占已阻塞方法或选择生产pool政策。service／waiting／capacity及browser origin显式构造，不抄旧默认；timeout不证明远端回滚，adapter仍须有界传输／持久提交／对账。

## 2. 选择规则与服务端权威

`RoutingRules.select`实现：

- 原始client UUID存在：经验证official profile匹配→PREMIUM，不同或明确不存在→OFFLINE，lookup不可用不能走名字route／window。
- UUID缺失：匹配current name route优先，再有效共享window，最后profile found／absent／unavailable；已有PREMIUM不降级。
- unknown／synthesized／malformed来源在routing I/O前拒，不变ABSENT。
- route／window locale-independent小写，offline UUID保精确case。

caller须提供当前名字合法且新鲜的lookup／cache事实；纯函数不query、不建开重开window／route、不决定R02／R03／R06写政策。`begin`从backend取得服务端attempt决定，核引用、branch、expected premium UUID及deadline，local选择不授身份目标。

## 3. 主生命周期与native事件时序

```text
ROUTING -> HANDSHAKE -> REGISTERING
                              |-> WAITING_CONFIRMATION -> IDENTITY_CONFIRMED
                              |-> IDENTITY_CONFIRMED
任一live phase --------------------------------------> ENDED
```

建议adapter时序，仍须受支持native／waiting契约：

1. **PreLogin：**保确切物理channel／原始来源，await `begin`再执行模式；尊重前置拒绝／不支持输入，不拿client UUID当身份。
2. **成功native RESULT：**trusted fact adapter调用`recordNativeIdentity`，核模式／名字UUID并异步record outcome；consumer完成只等该receipt，**不等Login／Player登记**。相同fact在首次attempt过期后仍共享原stage，不重交／续期／误踢既有gameplay；矛盾证据结束local flow，已结束／重连仍不能用旧context。
3. **最终身份／Login：**`finishIdentity`可先于outcome回包，异步等独立evidence stage，再核最终UUID／精确名／mode，请求服务端connection并核reply。OFFLINE不能NONE跳确认。重复同final profile返**当前view**而非缓存旧waiting状态。
4. **原生正式登记：**native framework/provider执行自己的receipt／identity／live commit，与业务connection登记分开，channel准确报告`isRegistered`。
5. **等待展示：**原生已登记后对pending流程调用`presentWaiting`，等waiting adapter真实进入再请求显示challenge。不能在原生登记前的LoginEvent里等待Paper；若默认初始连接需PostLogin完成才能开始，也不能让PostLogin task反过来等该连接。真实adapter须协调初始选择／arrival并拥有virtual-Limbo接入，避免循环等待。
6. **网页确认：**只有已认证backend read能改IDENTITY_CONFIRMED，不接受本地browser bool。核关联version：旧read不回退、同version矛盾拒、confirmed不反转awaiting、ENDED阻晚成功，返回ended view保新terminal version。
7. **目标请求：**对实际受控server key调用`requestTarget`，每新意图新seq／transfer，不缓存跨目标allow，未知／waiting target不走game路径。
8. **关闭／关服：**owner executor停止前调用`close`；`shutdown`立即fence新start／commit并结束当前channel。native pre-Player close／capture／expiry仍由adapter交付，core不是自主物理live监控器。

当前core经报告已正式登记的adapter展示waiting；early Limbo queue须审定provider bridge，不代表全部virtual等待已接。任何pending service stage不能等待自己正在gate的native commit。

## 4. Waiting、challenge投递与确认

`LoginWaiting`显式PAPER／LIMBO，Paper key与gameplay map不重合。entry／status／presentation须保确切channel及实际等待限制。配置waiting不可用使该entry失败，不静默gameplay或换拓扑。

challenge只带connection／operation／replace引用，不传人／mode／UUID。reply核connection／purpose／mode／原精确名，link仅配置first-party origin，过期／错origin不展示。snapshot只留metadata，`ConfirmationLink`／challenge toString脱敏，不记raw secret到transport／journal／audit／幂等响应。ADR-0035移除JoinPass／preparation类型。

首次unknown投递保原operation；显式`retryChallengeDelivery`重用原key，metadata-only不恢复明文URL；`replaceChallenge`才新key＋已知old challenge ID。旧成功失败callback不能覆盖新replacement／confirmed。backend仍负责固定五分钟／单消费、当前人类SSO资格／入站／归属，core不实现浏览器endpoint。

等待limit在相关操作中用注入clock核验；runtime driver须schedule／reconcile expiry及已接受物理结束动作，core不自行选择生产等待时长／自动踢人。

## 5. 每目标准入与commit guard

按ADR-0035／W09-D直接调用`TargetAdmission.check`，带已登记connection ID、新transfer ID／sequence和实际target。移除`prepareAdmission`／JoinPass及原初始pass不确定屏障。新offline在当前owner网页确认前保持blocked；确认连接就是后端会话。

首次及后续目标都取得当前新决定，同一物理连接不再网页prompt。unknown响应不授访问，明确新转移用新ID／sequence重新判定，无票据恢复或自动POST重试。断线／relink／安全失效不把旧权威附到新连接。

ALLOW须opaque非空decision ID及未来expiry，旧空`Allowed()`不授权。permit精确target／单用／owner，在**实际adapter claim**核active context／最新intent／local fence／confirmed／decision deadline。新意图含未知目标、close／shutdown／失效使旧permit无效。未claim成功或错target结束local；检测不等整个进程沙箱。

runtime须独占最终target／redirects，在native critical boundary立刻`permit.claim(actualTarget)`。跨系统未知缩权及claim后传输不确定仍属R11，内存permit不是signed服务票据或进程沙箱。

B DENY／不可用不踢实际managed A、不自动试其他gameplay；无gamebackend时进restricted waiting展示reason。已知arrival清waiting-entry，后来返回真实重进；后续目标都fresh直接admission。

## 6. Close、迟到登记与未知工作

local close立即fence context，pending stage不复活。close／timeout后reply不adopt或挂重连；只对匹配原registration请求的reply，用稳定end operation结束返还connection。native disconnect失败仍尝试已知remote end，未知失败ACK显式保留。

`EndStatus`分local-only／registration-unconfirmed／end-acknowledged／end-unconfirmed。`EndObserver`是nonblocking／thread-safe本地观察，不是持久投递。backend／transport须持久拥有未知登记／end任务，跨owner shutdown／crash恢复。迟到attempt、未用pass-challenge、错引用reply仍须权威expiry／reconciliation，core不造ID或宣称远端回滚。

## 7. 证据与接线门槛

`LoginCoordinatorTest`34＋`RoutingRulesTest`7＝41新增，插件完整test67通过／零失败错误跳过。真实单线程owner、有界service executor、可控future／同步阻塞方法／clock及一次现有JSONclient实际loopback HTTP准入，不是真实SSO／browser／native-waiting／backend验收。四项转换red＋一项过期精确重放red及最终源码XML／artifacthash保[W08-O §20](w08-gateway-evidence.md)。

W08-P在普通source set之外新增`src/w08LoginAdapter/.../NativeLoginAdapter.java`；完整源码K派生仅公开最早确切物理owner访问，bridge无反射接PreLogin／必需RESULT／Login／PostLogin／物理close／所选target。实际close立即fence，不等RESULT队列；有界context到CLOSED消费才释放，若delivery丢失可保留槽位，不静默无限扩表。身份提交失败只作terminal local disposition，不冒充backend接受。独立fixture在native正式登记后进入原件Limbo，避免PostLogin／default-target循环。15真实代理模式／210断言含wire实际JoinGame及challenge消息、迟到清理／重连隔离、确认后目标拒绝仍保waiting；gameplay TCP全0。普通build-test为UP-TO-DATE、沿用O的67结果，新打包检查确认49未改当前core class且无P泄漏。

P的backend明确是进程内测试port，不是真实`LoginBackend` HTTP／service／持久或browser consent。direct-client protocol764来源只测到握手前，正常Limbo为758，不代表Via／现代waiting矩阵。负向target不验native ALLOW／实际到达、竞争同目标请求、最终redirect或claim后缩权。未启普通入口。DTO关联／session／version须映射受支持service契约，不冻结wire schema／凭据配置。Paper／完整等待限制及expiry driver、R02／R03／R06、R07期限、R10身份、R11实际commit、R12持久及provider／client碰撞仍有门槛，不启W09真实绑定准入。目录V36／`w07-p1`／46，SSO／生产未动。

最终P adapter在异步owner dispatch前先捕获target并拒绝，失败／拒执行不能保原allowed。原Limbo可独立有早期protocol／profile工作，只保证core waiting-port effect在登记后。最终矩阵及源码hash见§21。
