# W09-A——网关服务身份与单密钥契约

[W09-G](game-reduction-reporting-contract.md)补scope／revoke202 pending及当前gateway管理execution状态，含REVOKED／已移除target mapping。scope替换保未变mapping，不删后重加；credential revoke仍立即401，不加cleanup认证例外，不将pending game command标applied。实际active scope移除物理终止／撤key pending已验。

- 日期：2026-10-27
- 决定：[ADR-0033](../adr/0033-use-laslog-managed-single-gateway-credentials.md)，用户选择LASLOG签发独立单密钥，更换立即停旧
- 实现：真实PostgreSQL／MyBatis服务身份、凭据管理与HTTP认证已本地交付；V37／`w09-a1`／47定义。登录attempt／游戏connection／玩家browser绑定／admission仍后续批次。

W09-B补充：[真实attempt-native结果-pending连接契约](login-attempt-connection-contract.md)已新增V38 actual HTTP-PG及插件main HTTPadapter-native集成（883 backend-native JUnit／plugin74），下文A计数制品保当期证据；identity binding-browser-pass-admission／生产验收仍后续。

下文的非空范围、创建请求体及打包状态是 W09-A／V37 当期契约。[V45 端点发现与绑定](gateway-endpoints-contract.md)后，注册可从空范围开始，发现后由管理员明确绑定；[W09-J 配置入口](configured-plugin-entry-contract.md)记录正常插件加载方式。

## 归属与凭据生命周期

gateway ID为服务端UUIDv7，与人工SSO subject／Minecraft UUID／physical-native handle不同。每网关显式非空managed gameplay server集合、当前单一credential generation、numeric resource revision及不可恢复撤销。一个server可被多个独立gateway服务；scope不选择生产拓扑或授玩家准入。

凭据为公开gateway引用加32随机字节、URL-safe无padding编码；只存域隔离HMAC-SHA256摘要及外部配置digest-key ID。原文不进row-command-result toString／log／audit／history／幂等存储。仅第一次提交签发／轮换响应带raw值；重放只返原operation metadata、无credential，先重核当前人工权限，不改当前credential／期限／状态。

管理要求当前已入站平台管理员、原browser-login近期密码（既有15分钟证据）、reason-confirm及精确resource version。server管理员／普通member-visitor／recovery-only／service不能管理。创建用actor级幂等key，mutation再按operation-resource区分；复用既有24h receipt约定，过期key拒复用而非另发secret。轮换原子替换唯一digest-generation；撤销不恢复，scope修改同样授权并推进revision。

`platform.gateway.manage`为固定SYSTEM_ROLE／PLATFORM_ADMIN管理路径，不新增可委派role或service-assignment权。list／detail核当前平台权限，mutation另需近期密码。撤销清当前scope并擦digest／key ID；同scope编辑为核version的noop。receipt保原result ID／revision／generation，24h后BUSINESS lane不可逆擦payload fingerprint、保不复用operation tombstone。

## HTTP边界

- Browser：`/api/v1/admin/gateways`、`/{id}`、`/{id}/credentials/rotate`、`/{id}/revoke`、`/{id}/servers`，既有BFF session／CSRF-Origin／当前权限。
- Service：`/api/v1/gateway/**`独立stateless chain，仅一个Bearer Authorization header，不采用browser cookie；HTTPS必需，显式development-only loopback HTTP可选，不信forwarded header自报。
- 首个service endpoint：`GET /api/v1/gateway/service`只返当前gateway安全ID／generation／revision／当前managed server引用，不是准入／probe伪身份或game connection登记。未实现service路径继续拒。
- secret响应no-store，不自动retry／重放secret；安全detail精确numeric revision／ETag，管理重放返metadata、不授fresh ALLOW。

| 方法／路径 | 精确输入／输出 |
| --- | --- |
| `GET /api/v1/admin/gateways` | common envelope安全metadata列表，最多100，无credential／digest |
| `POST /api/v1/admin/gateways` | `{name,serverIds,reason,confirmed}`＋`Idempotency-Key`，200 envelope `{gatewayId,revision,credentialGeneration,credential,repeated}`，仅首次有credential |
| `GET /api/v1/admin/gateways/{id}` | stable bare detail `{gatewayId,name,state,revision,credentialGeneration,serverIds}`，strong ETag／no-store，X-Request-Id留header |
| `POST .../{id}/credentials/rotate` | `{reason,confirmed}`＋精确`If-Match`＋幂等key，issued metadata及仅首次replacement credential |
| `POST .../{id}/revoke` | 同headers／body，只metadata，terminal撤销且无active scope |
| `PUT .../{id}/servers` | `{serverIds,reason,confirmed}`＋精确version／幂等key，只metadata、不发新credential |
| `GET /api/v1/gateway/service` | 唯一`Authorization: Bearer <gatewayId>.<secret>`，200 common envelope `{gatewayId,credentialGeneration,revision,serverIds}`，只返当前ACTIVE／未suppressed目标 |

JSON shape严格，不接受额外actor／gateway／permission claim、数值字符串布尔强转或UUID简写；revision／generation为十进制string。mutation须confirmed true、纯文本reason≤512码点，name≤64；scope为1–100个不同actual ACTIVE server并排序。当前管理最多存／列100个gateway身份（含terminal），是实现容量，不是每人游戏并发限制。缺／weak／stale版本428／412，冲突过期key409，无效credential401、scope拒403、权威不可用503。有效key仍不能调用未实现service路径。

## 事务、范围与既有生命周期

人工管理沿用SSO observation→custody marker-session-password→platform gate→gateway row→排序server row；service为platform shared gate→gateway share lock→current server share lock。锁内无远端I/O；轮换撤销scope修改用exclusive authority／gateway锁，成功后旧proof不能再开始新owning operation。必需SQL／audit后再核current；单filter认证不授权后续mutation。

scope核实际未suppressed server，旧mapping不能绕archive或独立删除抑制。root purge通过显式manifest删gateway-server mapping，保gateway及其他server范围。gateway不拥有人类membership责任；创建管理员角色变化不把人工主体转移冒充到service。

root purge删除mapping时还将相关active gateway revision推进一次，management ETag／captured proof不能在representation改变后静默沿用；重复root purge不继续推进。scope替换／撤销核最终精确stored set，含trigger悄悄skip DELETE也必须拒，不能提交旧scope或假撤销。

## 配置与打包

`laslog.gateway.enabled`默认false；启用必须显式独立digest key ring及active ID，见`back-end/laslog-server/config/gateway.yml.example`。摘要密钥外部保管备份，不是gateway credential或SSO client secret。切active digest ID只影响新签gateway credential；当前记录仍引用的验证key须保留到对应gateway显式轮换，不表示同时接受两份gateway credential。

现行人工管理由标准应用内的 BFF 提供，须配置 C2 正式流及网关／入站；独立主机工具仍不含 SDK 或浏览器 API。网关默认关闭，不授服务访问。现行操作见[网关登记与绑定](../../../docs/zh-CN/gateway/register-and-bind.md)。

service chain同时显式null security-context repository及`NullAuthenticatedSessionStrategy`。只设STATELESS仍会让默认session-ID-change策略在有效service认证时更换携带的人工session ID。最小真实BFF／PG回归先红：HTTP session ID被换，后续CSRF503；显式noop策略修复，验证拒绝／成功service调用均保人工session ID／attribute／principal及后续CSRF。browser CSRF-Origin仍在独立BFF chain，未改SSO源码／交付物。

## 验证——2026-10-27

此节的制品、构建开关、验证命令和工具调用仅用于复现当期记录，不能用于当前 BFF。当前可执行应用和验证入口见[后端指南](../../../back-end/laslog-server/README.md)。

最终后端**593普通＋105 SDK adapters＋155 BFF runtime＋7 host＝860**，零失败／错误／skip。新gateway owning suite19真实PG／security-chain测试；EntryBffIntegrationTest91含4新增governance-service-session隔离。覆盖并发create／rotate、CAS／当前密码SSO平台、跨gateway target scope、撤销轮换后旧proof、in-flight本地事务先于rotation串行、最终SQL rollback、audit／scope必需计数、24h fingerprint擦除／tombstone、root-purge revision／不复活、实际V36→V37升级保audit且不seed身份凭据。人工／SSO明确本地fixture，不是真实SSO认证。

前端154 unit／ESLint-Stylelint-types／static生成及5个受影响authorization browser通过，先前完整148 browser为历史证据、不称本轮重跑。工作站Yarn shim最初调22.19，最终显式选兼容Node24.15.0；首次browser缺固定可执行文件，安装后通过，未改package／test政策。既有Hikari-Testcontainer收尾及Nitro file-URL警告仍观察，不屏蔽／不称生产修复。

普通／host／独立BFF JAR含相同14 gateway core class及当前V37，仅BFF含人工controller和SSO SDK。`tools/gateway/verify_service_credentials.py`在`back-end/laslog-server/build/gateway-evidence/w09-a-1793076887562284400/evidence.json`保source／XML／artifact hash。具Java21／Docker及已审外部SDK Maven后：

```powershell
.\gradlew.bat build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime --offline --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
.\gradlew.bat bootJar --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
python ../../tools/gateway/verify_service_credentials.py
```

本轮执行module metadata消费，旧POM-only SDK证据不冒充新W09结果。真实TLS／credential部署、load-rate、轮换分发、backup-restore latestness及多进程运维仍待验；未签生产key、未部署或操作SSO。

本地事务fence不解决R11远端decision-nativecommit。未知登记／end持久归属、profile lookup／retry-route政策、browser binding-pass-session、service负载限制、正向native transfer、provider-Paper／生产部署仍后续工作。
