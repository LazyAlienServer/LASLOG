# W09-D——基于已确认 Minecraft 连接直接准入

[W09-E](w09-positive-paper-transfer-contract.md)补真实隔离Paper／client正向到达及本地native超时保护；持有ALLOW后来源减少再交付复现**未关R11远端commit缺口**。后端当前重放检查不能收回已发字节，D计数为当期证据。

- 决定：[ADR-0035](adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md)，2026-10-28已接受。
- 实现状态：真实main HTTP／MyBatis／PostgreSQL当前策略决定及插件直接HTTP／协调器适配已验；正向物理转服／生产执行仍待完成。
- 持久化：V40；V1–V39不变；已实现能力目录仍`w09-a1`／47。
- 前置：[W09-C](w09-minecraft-browser-confirmation-contract.md)。
- [English](../w09-direct-minecraft-admission-contract.md)。

## 权威与接口

`POST /api/v1/gateway/connections/{connectionId}/admissions` 使用网关 Bearer，`Idempotency-Key` 等于规范 UUID `transferId`。精确 JSON：`{transferId,transferSequence,targetServerId}`。sequence 为正整数且≤2^53−1，拒绝额外身份／主体／pass 字段；ID均为规范UUID。网关 scope 来自后端当前记录。

HTTP200 表示完成策略判定：`{requestId,data:{connectionId,transferId,transferSequence,targetServerId,decisionId,decision,reasonCode,authorizationRevision,issuedAt,expiresAt}}`。decision 为 ALLOW／DENY，ALLOW reason 为null，DENY为受众安全原因。当前权威不可用503；机器归属／scope不足404／403；输入冲突、旧sequence、过时重放409。响应no-store，不含人类账号细节或secret。

有效已确认连接就是认证会话。connection read 的 `offlineSessionReady` 仅在当前已核对、未过期的 OFFLINE `IDENTITY_CONFIRMED` 连接为true，不是可复用ALLOW，也不新增session／票据表。缺少某目标白名单不撤销有效绑定／确认。

## 事务与重放

SSO 查询在owning锁外按已存确认主体进行；进程当前观察／epoch保护包住平台共享gate→当前网关→目标→物理连接→legacy分支／身份。新请求和ALLOW重放均检查账号／资料、确切有效绑定、适用路由代次、当前目标scope／生命周期、封禁和白名单支持。多来源权益及访客资格沿用权威支持投影，继续核原状态与期限。

transfer ID 不可换连接／目标／sequence重用。每连接高sequence拒绝旧请求；相同当前操作仅在有效期内返回原结果／原期限。ALLOW重放另须当前授权快照相同，不在到期／撤权后刷新旧结果；真正新转移使用新ID／sequence重新判定。DENY为不可变拒绝，不因重放变成ALLOW。

`laslog.gateway.admission.enabled` 默认关闭；启用必须显式配置 `decision-validity`（正值且不超过一分钟SSO证据边界）及 `maximum-operations-per-connection`。结果期限再受SSO观察、连接及下一支持期限约束。最终SQL／期限／当前策略检查须回滚未完成或到期决定；不延长登记连接期限。

最小不可变operation键／引用保留防重用；准入详情无自由文字／身份secret／token，沿连接终止后90天受控清理。目标root删除明确清理其决定详情，保留最小key墓碑。必需写删缺失则失败，不全局禁trigger，也不改历史迁移。

## 执行边界

插件确认后直接请求准入，首次和后续换服均如此，不准备／签发／消费pass。仍检查本地目标／sequence／连接／期限及owner线程单次转服permit。B拒绝／不可用保留健康既有A，迟到旧结果不应用到新目标或重连。

本轮交付后端权威决定及适配逻辑。HTTP ALLOW不等于物理到达，也不证明跨系统撤权到commit竞态已解决；生产／新插件入口、持久liveness／arrival／恢复及正向provider commit仍由R07／R11／R12验收。合成身份fixture不成为生产主体或seed。

## 已执行验证——2026-10-28

- 完整普通后端 `build`：**658项**零失败／错误／跳过，包含**新增22项真实HTTP／PostgreSQL准入**，不重复加总。
- 选定`EntryBffIntegrationTest`：**93项**零失败／错误／跳过，含OFFLINE确认后session-ready更新。固定SDK哈希／依赖校验通过，不声称本轮重跑全部SDK／host。
- 插件`build`：**80项**零失败／错误／跳过。协调器已无pass／preparation类、调用和不确定屏障；直接`HttpLoginBackend`严格核引用／类型／期限／revision／重复JSON，并保有界／不跳转／不自动POST重试。新增2项HTTP验无票请求和非法响应；原协调器用例改验离线首次／后续／unknown直接准入。
- 实际P native／Limbo／生成browser／HTTPS-edge／BFF／PG：**6场景／68条具名runtime检查**及browser／DB断言，1项独立JUnit零失败／错误／跳过。4个确认成功场景现实际调用准入接口取得`DENY/WHITELIST_REQUIRED`，留waiting／gameplay TCP0。relay核精确3字段，拒票／自报身份输入。属于真实拒绝，不是正向物理转服。
- W09-B真实native回归：**10模式／105条runtime检查**，另1项JUnit零失败／错误／跳过。旧进程内P fixture的`confirm-denied`另通过18条检查，不声称重跑完整15模式。

准入覆盖：未确认拒绝、OFFLINE／PREMIUM直接策略、独立目标、原key／并发重放、旧sequence／改body、到期不续、多源回退、访客支持期限、ban／archive／scope／owner／native-close／link-release／SSO、严格HTTP含拒`joinPass`、查询异常不伪造deny、真实最终SQL期限等待／必需INSERT回滚、platform-gate来源减少竞态、legacy代次／UUID_HINT隔离、实际V39→V40保留且不seed票／session、90天私有／root清理保key防重用。

初期新增fixture因封禁metadata／self-ban及legacy却携CLIENT来源失败，已按既有约束修测试，未放宽生产政策／约束。原Hikari／Testcontainer关闭期连接警告仍有观察，测试报告均绿。

证据：

- source／XML／static／artifact检查：`back-end/laslog-server/build/gateway-evidence/w09-d-direct-admission-1793191238046204600/evidence.json`。
- 插件：`LASVCPlugin/build/login-core-evidence/direct-admission-1793187657872383300/evidence.json`；plain SHA `be3550fa6e21c129f2f0aa8e5830ce015d12c5ab5aa7bb6fddd1958a36742647`，bundled `adc9dd7c30ca1758cab2d1a1de14d35701586e581a01b8e49a1b4b58c4349936`。
- 真实确认／直接DENY：`LASVCPlugin/build/w09-login/browser-native-95ebf992-fc22-4298-b6e1-fc19538b8ccb/evidence.json`。
- 真实B回归：`LASVCPlugin/build/w09-login/real-native-c8bc8287-77b1-494a-892d-eb6cee97cecd/evidence.json`。
- P窄fixture：`LASVCPlugin/build/w08-probe/native-login-p-run-20975b94-104e-471c-b5ed-e88ee68dc2db/evidence.json`。

插件`build`用Java25；后端`build`用Java21／Docker；`verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow`另显式外部Java25／Node／固定SDK。`config/gateway-admission.yml.example`仅变量名，不暗选生产决定时长。D无前端产品改动／新前端运行，C的157unit／5browser为既有证据。下一正向native／Paper到达及R11物理commit／缩权协议，不再引入票据。
