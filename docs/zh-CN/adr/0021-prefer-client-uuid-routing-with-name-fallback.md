# ADR-0021：优先按客户端 UUID 分流，缺失时按名字兼容

- 状态：分流方向已接受；状态写入策略已由 ADR-0034 接受；完整运行验收待完成
- 日期：2026-09-29
- 英文源文档：[ADR-0021](../../adr/0021-prefer-client-uuid-routing-with-name-fallback.md)
- 部分替代：[ADR-0020](0020-use-one-authentication-route-per-name.md) 的路由优先级和名字路由限制范围

## 背景

持久 OFFLINE 名字路由可能使同名正版玩家一直没有机会接受官方认证。部分协议在选择握手模式前提供 UUID，原版 1.18.2 不提供。用户要求先按客户端 UUID 分流，只有未提供 UUID 才沿用此前按名字的流程。

当前 Velocity 上游解析实现从 1.19.1 附近的协议读取可选 UUID，1.20.2 起为必填，并在选择握手前传给 `PreLoginEvent`。这只是源码依据，不是实际部署 JAR、启动器、安全资料检查或协议转换器的验收。应按实际字段判断，不按后端版本或 UUID 的版本号猜测；转换器生成的 UUID 不能直接当作原客户端声明。

## 分流决定

1. 存在实际、格式正确的客户端声明 UUID 时，通过有效官方资料缓存或官方接口取得名字资料，按 UUID 数值比较，不比较字符串格式：
   - 官方资料存在且 UUID 相同：要求官方会话认证。
   - 官方资料存在但 UUID 不同：走离线路径。
   - 官方明确查无资料：走离线路径。
   - 无有效结果且查询异常：返回可重试的暂时不可用，不改用名字路由，不把异常当成不存在。
2. 只有 UUID 缺失时使用 ADR-0020 兼容流程：当前名字路由 → 无路由时有效的 5 分钟窗口 → 官方名字查询。大小写归一、网页确认确定路由及管理员修改权限在此分支继续适用。
3. 名字路由和窗口不能覆盖 UUID 分支。正确正版 UUID 即使遇到 OFFLINE 路由或离线窗口，也要求官方认证；声明不匹配时，即使兼容路由为 PREMIUM，也可选择独立的离线身份。

声明值是不可信的分流提示，不是身份证明。伪造相同正版 UUID 仍必须通过官方认证；认证所得正版 UUID 必须与官方匹配分流所用 UUID 一致，证据矛盾时拒绝并刷新，不能改绑为另一身份。离线最终 UUID 始终由网关按精确名字计算，不采用客户端声明值；当前绑定者网页确认及业务准入仍必须执行。

UUID 分支的正版认证失败结束本次连接，不落入无 UUID 分支，也不创建或使用其离线窗口。协议必填字段格式错误不能视为缺失；真正省略可选字段才进入兼容流程，且不能由此获得未经官方认证的正版权限。

## 状态隔离——已由 ADR-0034 接受

- 网关/服务端记录 `routing_method = UUID_HINT | LEGACY_NAME`，从尝试传到连接和挑战；浏览器或重连不能改写旧记录。
- `UUID_HINT` 的绑定和准入按已验证身份、绑定及当前业务状态执行，不能因相反的兼容路由返回 `ROUTE_CHANGED`；不创建或覆盖兼容路由，也不创建、消耗、延长其窗口。
- `LEGACY_NAME` 保留路由代次和原子确认。首次成功网页绑定/当前绑定者确认确定路径。已通过 UUID 分支绑定的身份以后也可使用兼容流程，由当前绑定者确认，无须解绑重绑，也不从旧绑定默默推导路由。
- [ADR-0034](0034-isolate-minecraft-binding-route-writes-by-login-branch.md)记录该写入隔离政策已接受，目的是避免新版客户端反复改变旧版所需路由；其代价是同一已绑定身份后来首次使用 1.18.2 时，仍可能需要一次兼容路由建立确认。

## 影响

提供可区分 UUID 提示的同名身份可以选择不同路径，但不承诺同时在线，也不解决后端忽略大小写的名字冲突。无 UUID 客户端仍有一条名字路由的限制；正版启动器若提交错误 UUID，仍可能被分到离线，不能宣传为绝对准确的正版识别。

名字路由管理只作用于兼容分流，不是全协议封禁或强制模式。清理与直接切换的产品取舍、活动连接和路由移除仍属独立待决事项。本决定不改变暂停、封禁、白名单、账号状态和绑定归属对两条分支的约束。

## 验收

2026-10-28：[W09-C §4](../w09-minecraft-browser-confirmation-contract.md)新增真实 legacy-OFFLINE native／Limbo／静态browser／BFF／PG确认（6场景／64条具名检查）。UUID_HINT PREMIUM／转换器／provider及目标准入验收仍分开，不改变重试窗口政策。

W09-C 本地加固：[确认边界](../w09-minecraft-browser-confirmation-contract.md)已验 UUID_HINT 相反路由／窗口隔离、LEGACY_NAME 已有／缺失路由、当前 owner 确认，以及当前保护的确认读取／重放和最终 SQL 到期回滚。完整普通636及选定 BFF93通过，属于本地 PostgreSQL／BFF 证据；完整 native／浏览器／准入／provider 验收仍后续。下文旧段落保留当期范围。

W09-B：[真实backend-native集成](../w09-login-attempt-connection-contract.md)已做严格name-profile lookup及actual UUID_HINT-LEGACY server decision、original成功native／final身份检查及逐handle pending登记。HTTP-PG验相反route-window隔离及expected premium UUID，actual native完整路径仍direct758 offline／profile fixture，不证明有效正版账号或translated UUID。未接受route-write-owner政策，R06-provider／正向admission仍门槛。

W08-O：[§20](../w08-gateway-evidence.md)提供已接受分流算法／主源码server-decision协调，UUID_HINT忽略相反name状态，lookup不可用不当Absent／LEGACY兜底。核native expected UUID／mode／original-final引用，不授分支写归属；真实provenance-profile-service-native适配及R06仍待完。

W08-P：[§21](../w08-gateway-evidence.md)把core接确切物理native context，验direct protocol764 required UUID仍是CLIENT routing输入；该例握手完成前结束，正常Limbo为758。不从fixture接受Via／synthesized UUID来源、official profile service／真实账号绑定或生产provider。

W08-N：[§19](../w08-gateway-evidence.md)采样确切native channel，以producer／generation／stream／handle／观察seq关联；同名替换新handle／stream，旧观察不能续它。recent不是UUID来源／归属／绑定／分支写权，不接受生产挤占政策。

W08-M：[§18](../w08-gateway-evidence.md)恢复绑定原producer／handle／operation字节及collector上下文，不按同名／IP／UUID相等；不挂重连或人类主体、不证明UUID hint或授权分支写。缺capture仍明确loss，提供者／R02／R03／业务门槛保留。

W08-L：[§17](../w08-gateway-evidence.md)按producer／handle／stream／native seq及精确payload身份绑定fixture receipt，不按名字／IP／UUID相等。新proxy重连用新关联，历史receipt不能挂接；不代表UUID来源、真实attempt／connection登记或分支写／提供者政策接受。

W08-K：[§16](../w08-gateway-evidence.md)在native登记前增加local handle／sequence／kind确认，覆盖原Limbo独立Login链；初始漏caller的回归保为red。receipt不证明client UUID hint、不绑定人或授权分支／窗口写，提供者／R02／R03／业务门槛仍开。

W08-J：[§15](../w08-gateway-evidence.md)修复已测track拒绝仍callback问题，并保原Limbo两顺序native handle／profile／Player连续性。native admission仍与UUID来源、必需consumer接受、分支写／目标权分开，不选择fallback／提供者／R02／R03政策。

W08-I：[§14](../w08-gateway-evidence.md)确认native track拒绝后仍可见accessor／PreLogin，aggregate future正常也可掩盖listener失败；均不证明UUID来源／consumer接受或分支写权。online第129连接关闭不代表全部被拒offline／crypto race或提供者接受。

W08-H：[§13](../w08-gateway-evidence.md)核冻结完整12路径patch与G精确制品／公开签名，拒不兼容revision／payload／依赖；独立重编runtime39组保G分流／身份边界，不扩大UUID来源／分支写验收，不接受提供者或R02／R03政策。

W08-G：[§12](../w08-gateway-evidence.md)源码实验在verified证据或可变profile前拒wrong-name／invalid200。请求与官方返回名字忽略大小写匹配，返回精确拼写仍native证据；offline精确名UUID不变。invalid secure-profile在正常PreLogin前拒，不造无UUID attempt。非有效账号／translator／完整分支写验收，不批准提供者／R02／R03政策。

W08-F：[§11](../w08-gateway-evidence.md)现真实在Login监听之后native登记拒绝离线UUID／精确名及夹具online UUID改写，同字段clone可到独立拒绝目标。仅实验snapshot16 guard，非完整分流／预期官方UUID／准入验证。本地有界结果／close完成不授UUID_HINT fallback或改建议写隔离，提供者／完整源码／secure-profile／恢复仍开。

W08-E：[§10](../w08-gateway-evidence.md)验已改snapshot16 native证据／handle原型，非未改官方API。裸31组和Limbo两顺序各11／27通过，原证据跨可变profile不变；只观测最终矛盾，不是生产完整性强制。关服交付／受支持SPI和R02／R03／提供者仍开，不改分流、UUID_HINT排除或状态写入决定。

W08-D（2026-10-23）：[§9](../w08-gateway-evidence.md)固定裸16／22各29案例通过。Player前native服务／crypto结果仍public unknown，夹具客户端关闭先于hold200／204。不能因此给UUID_HINT或unknown授权兼容窗口。[hook／提供者比较](../minecraft-authentication-takeover.md)仍为建议，未实现／接受，原分流及建议写入策略不变。

W08-C（2026-10-23）：[§8](../w08-gateway-evidence.md)有条件地按public profile引用identity连接原attempt与确切Player，包含真实Limbo重发及同名同UUID并发。首次关联前未知clone／到期观察仍未关联。不是已验证身份、受支持不可变交接、精确早期认证失败，也不批准重试窗口／写入政策；已接受分流方向和建议写入策略均不变。

W08-B2限定扩展：[§7](../w08-gateway-evidence.md)原登录插件＋官方Paper26.2-92，三直连要求实际JoinGame位置、显式可选UUID有无及精确离线UUID；三连续1.18.2经snapshot16／modern forwarding执行原DeluxeHub ConnectOther拒绝留等待、禁止TCP零，每报告十一检查。未验官方profile比较路由或客户端转换字段来源；早期冷启动keepalive无匹配仍未解释，完整关联／提供者／分支验证仍开，不改已接受方向或建议写入策略。

W08-B1更新（2026-10-22）：[§5](../w08-gateway-evidence.md)在匹配用户文件名的官方4.1.0-SNAPSHOT build16复验同17裸代理场景，稳定22保独立参考；实际LimboAPI013034d重发Profile换inbound delegate，小1.18.2虚拟进入提示释放后到Login拒绝、无后端。不验完整分支绑定准入或原证据→Player关联；普通21及原Rememberme六测试仍非权限证据。

部分实机证据（2026-10-21）：[W08-A](../w08-gateway-evidence.md)固定Velocity4.1.0 build22合成包：758无UUID，760保可选省略／携带，764必填缺失／截断在PreLogin前关闭；精确名离线UUID区分大小写，声明UUID不能绕过fixture204。17项隔离场景＋21插件JUnit零跳过，不代表真实官方认证、转换器／保留插件兼容、相反route绑定准入或接受写隔离。public早期结果及Player关联接缝仍开，ADR完整实机验收未完。

固定实际协议/转换器/插件组合，覆盖：无 UUID；正确正版 UUID 遇到 OFFLINE 路由或窗口；不匹配 UUID 遇到 PREMIUM 路由；伪造正版 UUID 但会话验证失败；任意离线 UUID；官方查询故障；可选省略与必填错误；存在相反旧路由时的网页绑定和准入。验证 UUID 分支不改变兼容状态，且不绕过官方验证、网页归属确认和目标服授权。

用户后续报告代理为 **Velocity 4.1.0**，已核对其官方稳定参考构建及固定修订的登录包/握手代码，详见[网关契约版本记录](../minecraft-gateway-contract.md#部署版本与源码核对2026-09-29)。实际部署 build、转换器及其他插件行为尚未验收。原始调研的可变分支链接见英文源文档，后续验证以固定版本资料为基础。
