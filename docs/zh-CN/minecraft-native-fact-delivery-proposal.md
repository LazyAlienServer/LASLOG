# Minecraft原生事实投递——适配器建议

当前W09-H：[已观察关闭恢复](w09-native-closure-recovery-contract.md)仅实现真实gateway HTTP／PG上最小exact physical-close force捕获／重投、V43独立物理证据、三次实际proxy强杀及outage继续在线。完整RESULT／CLOSED detail持久、provider capture-before-loss及restore latestness仍分开。ADR-0037失联保既有gameplay／拒新入服转服；下文L–N按当期fixture范围理解。

- 日期：2026-10-25
- 状态：基于W08-K／L的可审建议，**不是已实现LASLOG API或已接受service认证方案**
- 证据：[W08 §16–17](w08-gateway-evidence.md)
- 关联：[网关API草案](minecraft-gateway-api.md)、[网关规则](minecraft-gateway-contract.md)、[接管§5.1](minecraft-authentication-takeover.md)
- 英文源文档：[Native Fact Delivery](../minecraft-native-fact-delivery-proposal.md)

### W08-M实验补充

[W08 §18](w08-gateway-evidence.md)在未改K／L输入上新增scratch append-only client journal及独立历史恢复进程；11模式／103断言含五次真实强杀proxy。已准备operation原key／bytes跨所测进程终止保留，默认只读，显式原操作重交不恢复native权。已捕获／准备的CLOSED可恢复，未送到consumer的close仍观察丢失。只缩小L纯内存缺口，不选择生产outbox／repair政策／credential rotation／retention或断电latestness保证；下述建议要求仍为门槛，不静默接受M默认。

## 1. 分开的身份与确认

| 身份／事实 | 归属和含义 | 不能替代 |
| --- | --- | --- |
| Native handle＋sequence | proxy进程，真实连接不可变RESULT／CLOSED | 人类主体、service凭据或业务连接 |
| Producer instance ID | 新proxy进程代次，重连仍有不同native handle | 持久网关身份或重启恢复证明 |
| 已认证gateway身份 | LASLOG service认证，拥有获准scope／operation | body传gatewayId或管理员／browser token |
| 原生观察流 | 可选collector／服务端native证据关联，可涵盖普通attempt之前失败 | 分流attempt、已登记LASLOG活动连接或游戏session |
| Login attempt ID | LASLOG分流决定／证据关联，有有限有效期 | 已验证身份或目标准入 |
| LASLOG登记connection ID | 按归属契约由服务端签发，关联握手后证据 | native tracking UUID、collector stream ID或任意重连 |
| K local receipt | 配置consumer声明已处理精确handle／seq／kind | 服务端持久commit、当前绑定或游戏权 |
| 历史服务端receipt | 已认证service可观察某次提交 | 当前live、有效attempt、window、绑定或准入 |

W08-L的`nativeStreamId`、fixture principal及`/__w08_l`路径是**测试词汇**，不是`/api/v1/gateway`新增接口。生产是否独立建stream或把等价provenance嵌入attempt仍待定。早期secure-profile拒绝可有native事实却没有合法PreLogin／普通attempt，不能为容纳日志而伪造attempt。

## 2. 提交建议

未来真实写操作发送前，adapter须具备受支持service身份及相应服务端归属关联。为同一次操作保不可变operation ID和序列化／摘要，timeout不能把同一写改成新ID。生产canonicalization／hash算法、存储、保留及认证轮换仍须归属契约。

精确fact receipt至少绑定已认证owner的operation、producer代次、native handle、association ID、native seq／kind与不可变payload身份；K local receipt完成前须核引用。单独`200`、合法JSON或另一operation receipt不足。服务端时间／状态决定新鲜度，gateway时钟不能延attempt／window／challenge／pass期限。

顺序区分一个RESULT与独立CLOSED；CLOSED保原已接受outcome／UUID／精确名／online mode，无result的PENDING close不是负凭据证据。重复GET／通知不增native result。同名／case／UUID重连用不同handle／association；获当前授权的精确旧operation replay只返原receipt，不撤销后来close或延任何deadline。

**重放前鉴权**，含当前service状态及association归属。同键冲突拒绝，跨gateway／target不能继承他方receipt。生产须定义事务／锁／唯一约束及鉴权到commit竞争，不能只靠HTTP入口precheck。L只证明所测fixture行为，不证明最终生产竞争。

## 3. 不确定提交不是负结果

| Adapter观察 | 可能服务端状态 | 本地处理 |
| --- | --- | --- |
| 精确、及时、获认证receipt | 操作已记录 | 只完成匹配且仍有效local消费stage，native commit仍核health／identity／live |
| socket关闭／timeout／local future取消 | 未处理、部分处理或已commit | 未确认，拒受影响的新login／登记，保歧义；取消不是远端回滚 |
| 错／malformed／超大receipt或redirect | 未提交或已提交 | 不记local成功，不带凭据跟随redirect |
| 明确401／403 | 当前请求未获授权，旧操作可能存在 | 不取得新effect／receipt权，不自动换凭据或降级 |
| native timeout／close后才返精确receipt | 历史操作可能已commit | 仅更新该已结束stage的诊断认知，不清K故障锁／重开login |
| receipt read找到原operation | 观察到历史commit | 对账历史，不完成早已失败native stage，不复活connection／attempt |
| receipt read404 | 本次获授权read未观察到 | 不证明从未commit，不静默新建替代operation |
| read不可用／forbidden | commit仍未知 | 保不确定，不捏造拒绝、成功或live |

以后可以另定有界恢复／同原key与精确字节的retry，但须与真正新连接／operation分开。L不接受自动replay／retry政策、repair按钮、fault reset或凭据轮换。

M只在**历史夹具**中测试：获认证404后显式重交不变prepared operation，不把404当不存在证明；collector幂等使竞争中的旧写仍为同一操作。未接受真实attempt／connection恢复政策，提交前仍核当前授权，旧native stage始终结束。

## 4. 丢失、关闭与恢复

N补充：[W08 §19](w08-gateway-evidence.md)在实际held K连接上独立验recent observation与producer expected-generation CAS，10模式／63断言表明历史fact／receipt replay不能续deadline，过期／closed／retired／collector boot丢失证据不重开，替换后旧in-flight观察被fence。本地owner loop在远端证据过期后仍可见active channel，因此recent或expiry都不是瞬时物理真相。N时长／证据过期不可逆／单selected producer只属实验，不接受failover／踢人／重新建立政策；consumer前native capture及真实业务commit／live仍分开待完。

即使proxy已物理关连接，collector仍可能有RESULT却缺CLOSED：native failure可drop后来close、HTTP结果可丢失、进程可崩溃。因此非terminal观察流**不证明游戏连接仍live**。生产connection lease／heartbeat、进程代次fence、丢close处理、stale／unknown诊断及retention须另定。不能从缺receipt／重启捏造精确close原因。

L服务端SQLite／WAL夹具在commit后进程重启仍保数据，**不是**PostgreSQL实现、断电／restore／latestness证据或proxy持久outbox。Java adapter只有有界内存operation清单，proxy crash会丢该清单并可能遗留服务端孤立记录；正常同名restart仅证明新producer／handle／stream，不是恢复未发事实。

M独立journal现于所测I/O／ACK边界前force CAPTURE／不可变OPERATION／state frame，并有独占文件锁，强杀后新JVM可read／重交已知历史操作。完整frame损坏／并行writer拒绝，显式prefix-only尾修复已测；不恢复未捕获事实／未准备操作、不证明完整合法prefix最新性，也不替代生产受保护／加密／保留压缩及有限retry预算outbox。consumer journal位于K dispatcher之后，K可在adapter看到前drop CLOSED；文件不能伪造缺失native fact或live lease。

真实adapter启用前须决定并验证：

1. 网络I/O前谁持久拥有operation身份、body fingerprint、submission state与deadline；最小可保数据及期限。
2. 新producer如何fence旧association／lease权，如何对账孤立记录；不能按名字／IP／UUID相等当连接身份。
3. 模糊接受、丢close、重复乱序回执及restore／restart如何作用terminal／browser-game安全。
4. 哪些恢复操作有界、幂等且获授权；retry不能创建新权或延原时间预算。
5. 已建立游戏session仍由自身当前授权／撤销契约约束，不能把实验global latch下的观察故障政策直接套入生产。

## 5. W08-L证据与限制

独立loopback collector使用**临时fixture凭据**映射两个fixture principal、scratch SQLite事务／WAL、精确字节SHA-256、严格请求键及RESULT／CLOSED单调状态。K Java consumer等登记及精确fact ACK后才给local receipt，有限请求／body上界、不redirect、不作application mutation retry。只读reconciliation只在fixture控制后运行，不能完成submission future。

十接受场景覆盖正常RESULT＋CLOSED、精确／并发重放及冲突、跨gateway／当前revocation、gap／跨handle引用、证据不可变／terminal、登记及fact commit后丢响应、迟到valid响应、无效／超大ACK、redirect trap、revoked caller及新proxy restart。两commit-drop确实重启collector并read保留记录，报告见[W08 §17](w08-gateway-evidence.md)。

证明的是**commit认知与native权分离**，不是最终service语义。未实现TLS／mTLS／OAuth配置、credential rotation、target scope、PostgreSQL race、持久client提交／close恢复、完整响应schema／duplicate字段处理、生产load／backpressure或已接受receipt retention。SQLite表、namespace、TTL控制、principal map不能抄成V1默认。

## 6. 接线门槛与后续

D3相关门槛仍包括：**R10** service身份／配置撤销scope、**R07** deadline／live／retention、**R11** 当前缩权对实际transfer commit、**R12** 持久operation／association约束、**R13／R14** 提供者插件／碰撞行为。**R02／R03**是独立window政策，本地投递失败、历史receipt或unknown close都不替用户决定。浏览器绑定仍要求当前人类session／eligibility／consent及服务端challenge。

下一实现须先审native evidence到真实attempt／connection模型的映射、显式持久提交恢复owner、选定service认证契约及真实DB并发测试。本建议不启W09分流／绑定／准入；SSO拥有身份凭据，不向identity token加入业务权限，也不以Minecraft UUID当人类主体。目录仍V36／`w07-p1`／46。
