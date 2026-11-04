# LASLOG D1 与 SSO 的接入交接

- 日期：2026-10-02
- 状态：统一 D1 排期已接受；2026-10-08 已固定/编译验证 .20261007.1 开发输入并完成 epoch 消费端本地测试，真实/运行时验收待完成
- 最新决定（2026-10-11）：用户接受刷新结果丢失后受期限约束的远端授权遗留；历史RT补偿记为后续优化，不作为W02/W04接入前置（§3.2）。
- 英文对应：[SSO Integration Handoff](../sso-integration-handoff.md)
- LASLOG 所属契约：[D1 身份/会话/入站](d1-identity-onboarding-contract.md)
- 架构与执行概览：[SSO 架构/后续计划](sso-architecture-and-roadmap.md)

## 1. 职责和交接流程

用户已将 SSO 交给另一 Session。本 LASLOG/Velocity Session 只修改 `LASLOG/` 和 `LASVCPlugin/`；SSO 服务端、starter、参考 BFF、迁移、配置及文档都由 SSO Session 负责。只读检查用于核对接入契约，不代表可以修改或自行启动该应用。

每个需求按以下流程处理：在本文记录 → 用户核验 → 用户转交 SSO Session → 返回支持的版本/契约/测试证据 → LASLOG 验证自身消费端。现有工作区代码和先前测试只属于历史证据，不等于已固定版本的 SDK 交付。回传文档不包含密码、客户端密钥或 Token。

已确认 V1 无 MFA、近期密码认证在发起浏览器/独立登录会话内复用十五分钟。独立 SSO 生命周期事件后置，初期使用认证查询、活动主体刷新和非活动主体对账。用户另接受初期 LASLOG 进程重启丢失本地浏览器登录（ADR-0024），重新顶层 SSO，不继承旧二次认证证据；SSO 自身 JDBC 会话和游戏故障策略分别治理。

[SSO 能力/问题/计划汇总](research/sso-status-and-plan-2026-10-02.md)集中记录最新回传、源码/报告、原 14 项问题和依赖告警。SSO Session 维护自己的状态清单及修复，不从本交接重新创建重复问题编号。

## 2. 已观察到的基线

| 能力 | 已有证据 | 交付状态 |
| --- | --- | --- |
| starter 输入 | `org.las:las-sso-spring-boot-starter:0.1.0-dev.20261007.1`；JAR/ZIP 哈希一致，Gradle 元数据及 POM-only 公开接口编译通过 | 开发输入已固定，不在 LASLOG 运行时 |
| 自有安全链 | 公开 `LasSsoSecurityConfigurer.configure`、可信授权参数定制、成功/会话轮换/销毁接点及可替换错误处理 | 契约已交付，LASLOG 运行时链待接 |
| 安全状态适配 | 公开会话级授权客户端、back-channel会话、replay/process、可靠撤销提交接口 | SPI已交付；LASLOG W02-A/B保管、刷新意图/CAS及回执已验，SDK/HttpSession适配、replay/worker待完 |
| W02-C消费验收 | 暂存initial-client/HttpSession自定义Bean及公开SDK回调通过22真实PG | 普通89＋独立22＝111项零跳过；runtime refresh、持久index/replay/sink/worker及真实浏览器待完 |
| W02-D消费验收 | 公开refresher Bean/filter、真实有限loopback HTTP及V5–V6 intent/CAS新增22 PG | 独立44＋普通89＝133项零跳过；下一持久back-channel index/replay及sink/worker，runtime/真实SSO待完 |
| W02-E消费验收 | V7作用域sid屏障/index＋digest replay租约/回执，实际SDK controller/Bean及本地RS256新增25 PG | 独立69＋普通89＝158项零跳过；下一已知Token sink/worker/保留/清理，然后runtime/真实SSO/浏览器 |
| W02-F消费验收 | V8已知Token公开sink/worker、HMAC去重/原client绑定、有界HTTP/重试/租约/结果/维护新增36 HTTP/PG | 独立105＋普通89＝194项零跳过；暂存runtime调度/打包、前端/client准备及真实SSO/浏览器待完 |
| 刷新结果丢失补偿 | 用户回传`0.1.0-dev.20261009.2`源码/依赖核对：`/oauth2/revoke`不通过已消费前驱RT找到授权 | 用户于2026-10-11后置增强；已接受基线为本地失效、已知Token持久重试、如实记录远端结果（§3.2） |
| 近期密码 | 已交付 prompt/max_age、V14 原子 challenge、固定签名 auth_time，刷新不推进 | SSO 前置已回传，LASLOG 发起会话十五分钟门禁/浏览器验收待做 |
| 资格查询 | 支持含 opaque stateEpoch 的七字段认证查询及预期 epoch 的 SSO 恢复步骤 | LASLOG V3 屏障已本地测试，独立真实客户端/协调恢复/查询预算待完 |

固定回传记录服务端 505＋starter 193＋参考 BFF 37＝735 项，零失败/错误/跳过并强制 PostgreSQL。本 Session 只读报告和消费 SDK，未构建/发布/启动 SSO；原 126/20 报告及 2026-10-02 全部问题未关闭结论仅为历史。原问题状态依 SSO 自有当前记录，不能由总测试数推断关闭，不代表生产批准。

固定源码为 `a442b0b1b9c5d7668c6dc214b5e6440ee927f443`，tree `56f696e02361b575d32c75581796867133863c8d`，不随兄弟 HEAD 变化。starter SHA-256：`7f4caa2dfff814499bc628e0654371cfadda6df4474b0b8eb0af1e09409fbe32`；ZIP SHA-256：`9f41ee29b14efae8534ca052678af48d01a27d115cfc9949a9c63669cbe88d1b`。显式消费解包 `sdk/maven`，Catalog/Gradle 生成锁固定 Boot 4.1.1/Security 7.1.1/Framework 7.0.9/Jackson 3.1.7/Tomcat 11.0.26/Log4j 2.25.5。编译/哈希/依赖图探针不激活 OIDC；这是开发文件交付，不是签名托管生产发布。

## 3. 给 SSO Session 的需求

### SSO-01：公开安全链组合方式，LASLOG 运行时接入前需要

提供供应用自有 SecurityFilterChain 使用的公开 API，不依赖隐藏 Filter、反射或复制源码。具体 Java 类名由 SSO Session 提议并记录。

要求：

- 在 LASLOG 安全链组合 PKCE S256、授权客户端刷新/新鲜度、会话登记、普通/全局退出；保留 LASLOG CSRF 和业务默认拒绝。认证不代表成员或管理员。
- 提供受支持的登录/回调完成、HTTP Session ID 轮换及销毁接点。SSO-01 只接线一次，SSO-02 提供被调用的会话/安全状态适配；LASLOG 按 ADR-0024 实现业务重启失效，不要求 starter 写 LASLOG 专有启动代次或第二套生命周期管道。
- 支持应用替换刷新/安全错误写出策略，或明确尚未提交响应时的协议错误契约。LASLOG 不改写已提交的 problem+json。
- 保留参考样例默认行为，未配置 LASLOG 保留探针边界。测试覆盖默认链、自有链、PKCE 和无重复 Filter。

### SSO-02：可替换会话/安全状态扩展，初期单实例范围

提供会话级授权客户端、索引/失效、已验证退出 replay、可靠 Token 撤销重试及刷新协调的公开接口/替换规则。SSO 负责受支持通用 API/默认行为，LASLOG 负责自身存储/事务/Token 保护。初期重启失效旧登录/Token/重认证；持久恢复浏览器登录和多实例共享会话后置。

复用 SSO-01 接点；已有受支持 Spring 扩展能满足时先使用，只对已核实缺口增加库 API。索引/存储适配不是另一条登录链。LASLOG 写自身重启策略及迁移，SSO Session 交可替换契约和兼容行为。

验收要求：

- Token 保存/读取/刷新/删除使用同一本地登录会话/registration 键，不同浏览器不按主体共享。这是既有 B1 修复，不是可选持久增强。
- 支持已验证 issuer/client/subject/sid 索引；初期重启失效或按代次拒绝旧会话/Token/事务/近期证据，持久存储也不得意外恢复登录。后续保持登录才要求按存储标识操作，不只依赖内存 HttpSession。
- 重放区分相同已验证 issuer/jti/内容的重试与冲突内容。失效执行失败不能永久记成成功并吞掉后续重试。
- LASLOG 适配器可以持久接收撤销任务。普通退出先结束本地会话，SSO 暂不可用不恢复会话；记录回调、重试和幂等语义。
- 同一本地会话/registration 串行轮换 RT。JVM 锁仅满足明确的初期单实例/重启失效模型；后续跨实例共享 Token 要分布式协调，两者都不能合并独立会话。
- 测试证明自定义适配器确实被调用，旧内存实现不是强制依赖。LASLOG 自己做真实数据库重启/竞争测试，SSO 无需创建 LASLOG 业务表。

### SSO-03：受支持的密码证据契约，核验并保留已有能力

服务端密码页、V14 challenge、固定签名 auth_time 已有回传实现/测试证据，不作为新功能重做。剩余工作是可辨识版本/契约确认、必要的客户端公开扩展，以及 LASLOG 消费验收。

确认交付版支持经过验证的 prompt=login、max_age=0、正数 max_age、prompt=none 错误，密码只在 SSO 输入。说明支持的授权请求方法、错误及 claim 语义。

- 签名 ID Token auth_time 来自真实密码验证，按授权固定，刷新不推进；签发时间或另一会话的密码验证不替代它。
- 确认重新认证及 HTTP Session ID 轮换时 subject/sid 语义；不能替别的浏览器或不同原授权请求完成认证。缺失/未来证据拒绝新鲜度要求，不补造。
- 密码页保留 CSRF、同源、限流、单次和到期保护。回传 Code/PKCE、非法参数、错密码、到期、重放和 JDBC/重启验证。
- 核验 SSO-01 共享公开 resolver/回调接点，或文档化标准 Spring 接点，足以添加 prompt/max_age 与本地一次性关联；不为 SSO-03 单独建立回调实现。普通登录/刷新不更新同主体全部本地会话的高风险证据。

SSO Session 不实现 LASLOG 十五分钟业务门槛、主机确认、初始化/恢复权限或业务命令再次提交；这些由 LASLOG 负责。

### SSO-04：固定认证的服务准入查询，先核验已有接口，有明确缺口才扩展

当前已观察请求：

```http
GET /internal/v1/principals/{subject}/service-access
Authorization: Basic <独立第一方客户端凭据>
```

交付响应精确包含 issuer、UUID subject、decision（ALLOWED/DENIED）、reason、非空 opaque stateEpoch、整数 stateVersion、UTC changedAt，返回 no-store；不使用人类 bearer token。版本仅在 `(issuer, subject, stateEpoch)` 内排序，新恢复 epoch 可有低版本，未知主体也带 epoch；全局 epoch 缺失返回 503。消费端须关联本地请求代次、阻断陌生 epoch、经新鲜屏障确立独立核验的恢复 epoch 并拒绝退役响应，不能按 epoch/UUID/时间排序。

请确认：

- 字段类型、可空性、reason 集合、错误语义固定。当前 reason 包括 ACTIVE、PRINCIPAL_NOT_FOUND、ACCOUNT_DELETED、ACCOUNT_FROZEN、DELETION_PENDING、DELETION_HELD、PASSWORD_CHANGE_REQUIRED、CREDENTIALS_DISABLED、ACCOUNT_STATE_INVALID。
- 影响决定的账号/凭据/删除变更在同事务提升版本，低版本不代表更晚的允许。说明恢复数据库/security epoch 行为，防止 LASLOG 将恢复后的拒绝误作旧响应丢弃。
- 可逆拒绝和永久删除有权威区别。主体缺失/未知应拒绝，但不能单独作为 LASLOG 不可逆清理业务数据的依据；说明终态身份/删除证据保留。
- 如何授权独立 LASLOG 第一方客户端查询，以及禁用/轮换密钥的失败语义。凭据错误、网络故障或非法响应属于依赖故障，不伪造账号拒绝。
- 回传生命周期、凭据/删除版本和接口鉴权测试，说明支持的吞吐限制，供 LASLOG 规划活动刷新和非活动对账。本次不强制批量接口/事件流；单个查询接口不自动保证一分钟传播。

W06-B消费准备（2026-10-13）：用户定首100active/1000known及24小时inactive发现。本地V20调度/sharedquota/cooldown/lease/knownsubject来源449项零skip；100/1000实际HTTP/PG首次active round16,720ms。fixture预算active/inactive/foreground qps8/1/3、总HTTP并发16、完整querytimeout2秒，非批准production默认或SSO容量宣称。启用deployedSSO独立queryregistration前，请回传支持的吞吐/并发/429 Retry-After行为；不要求新增batch/event/unknownusersearch，本session未改/启动SSO。[W06-B](w06-sso-reconciliation-contract.md)记精确前提及remaining real/game验收。

### SSO-05：独立开发客户端登记，用户核验后配置

#### 本地真人登录阻塞——2026-10-31，仅完成诊断

用户启动`http://127.0.0.1:9000`的SSO，并为HTTPS3443登记独立FIRST_PARTY客户端`laslog-local-integration`。service-access认证及浏览器授权发起通过，真人新callback失败401。exception-only JVM采集定位`[invalid_id_token] ... Signing keys unavailable`；实际JWKS GET返回200／`application/json;charset=ISO-8859-1`，LASLOG有界JWKS client在验签前拒绝该charset。412字节ASCII正文为有效public-key JSON；同字节经实际client重放，原响应头拒绝，UTF-8或无charset接受。[双语诊断及命令](local-real-sso-validation.md#已确认回调失败原因2026-10-31仅诊断未修复)。

在既有接入项内提出：请SSO owner确认响应生成路径，并回传真实JWKS route的标准兼容JSON／JWK content type及编码证据，不改变身份／签名政策、不交付秘密。LASLOG另负责评审consumer兼容性及key-unavailable误标invalid-identity的错误分类。此次未改SSO代码／配置／启动，未修consumer runtime，不宣称端到端登录成功。用户先前要求先诊断不修，继续保留该边界。

W05-A localquery/current60s精确观测/basicentry/admininvite授权271/237PG/frontend30+22；启onboarding须approvedmatchingissuer querycredentials，callback pinserviceepoch/oldlogin不接recoveredepoch。无SSOadminsearch/unknownlookup，clientquery登记/actualHTTPS-SSO待完，[契约](w05-entry-invitation-contract.md)。Hostbootstrap恢复为LASLOG下一切片，非SSO实施请求。

B2026-10-12 local prompt/maxAge/publicSDK/login-iss-sub-sid/strict900秒/原client额外撤销243/211PG、前端27+17。部署acr urn:las:loa:1/amr pwd/integer frozen auth_time/stable sid再真双browser/wrongpwd/TLS/JWKS/restart。同SDK无SSO改、地址后置；[B](w04-password-evidence-contract.md)非登记/password页验收。

提供独立 LASLOG V1 confidential client 的登记步骤，与 8088 参考 BFF 区分。以下地址在公共源定案前是候选：

W03 Nuxt静态基础（ADR-0026）已验22单元＋9浏览器/HTTP。用户后置地址，未登记，3000为本地UI/传输，不批准Cookie/OIDC。待完清单（无秘密）：

- [ ] 批准HTTPS origin/精确callback/post-logout，一致hostname。
- [ ] SSO可达HTTPS back-channel/路由/可达证据。
- [ ] 独立client-id/外部secret配置名/Basic-Code-refresh-S256/scopes-audience-query资格。
- [ ] 部署SSO来源/版本/claims/auth_time/logout，SDK保持`.20261007.1`。
- [ ] 实际LASLOG public-origin/edge/TLS/直连政策/真实浏览器；W04-A已本地提供固定origin回调/自有CSRF获取轮换Origin/error，SDK无bootstrap。

中间`/oauth2/authorization/las-sso`也须保留，API/协议优先于SPA，见[W03](w03-frontend-foundation-contract.md)。

W04-A本地214/182PG、前端24+13含失败已收code保管。**post-logout仍logged-out BFF state→303 signed-out SPA**，协议优先fallback/展示不作OP callback。client/HTTPS/user后置地址待完，无SSO登记/启动/带凭据操作，[W04-A](w04-bff-runtime-contract.md)区分fixture/live。

- 回调：`http://127.0.0.1:3000/login/oauth2/code/las-sso`
- 退出返回：`http://127.0.0.1:3000/logged-out`
- back-channel：经评审可达、以 `/internal/oidc/backchannel-logout` 结尾的 LASLOG 地址，登记前双方确认可达性。

记录 client-id、openid/profile、resource audience、PKCE S256、查询准入资格、退出行为及 Secret 配置名称。秘密值通过部署配置交付，不写本文。生产地址属于 D6，不照抄 loopback。

#### 用户部署测试SSO——2026-10-11

用户提供`https://lasso.ruomeng.tech/`测试部署，只读GET [`/.well-known/openid-configuration`](https://lasso.ruomeng.tech/.well-known/openid-configuration)成功。精确issuer为**`https://lasso.ruomeng.tech`**，无尾部`/`；token/revoke为`/oauth2/token`、`/oauth2/revoke`，JWKS `/oauth2/jwks`，logout `/connect/logout`，公布Code、refresh、PKCE S256、RS256及Basic client认证。`scopes_supported`当前只有`openid`，profile及独立service-access查询资格需受支持登记确认，不从Discovery假设；此GET不能标识部署源码/版本或LASLOG client。

该站适合W04真实登录/刷新/密码/退出/back-channel验收，W02-F传输/竞争/故障仍用隔离loopback HTTP/PG。这里未执行真实账号/Token撤销、带凭据查询、管理登记或SSO重启。联调前回传部署版本/源码/claim契约、独立LASLOG client-id/secret配置名（秘密外部）、精确认可的浏览器origin/callback/post-logout及query资格、服务器可达HTTPS back-channel。公网SSO无法访问本工作站loopback，W03需选择可达测试端点/隧道/已部署后端及准确hostname/path；当前3000 origin仍候选。该host是联调输入，不是硬编码runtime默认或生产切换决定。

### SSO-06：可辨识的制品交付，可复现接入前需要

回传 starter 坐标/版本、源码 revision 或明确工作区来源、Java/Boot 基线、锁文件、公开 API 变化和消费方式。开发接入可使用经核验本地制品；托管不可变正式发布仍属 D6/发布工作。机器仓库路径、代理端口及凭据不进源码。

现有源码/本地发布探测是 D0 证据，不重复实现发布能力。SSO-06 标识含 SSO-01/02 扩展的实际 starter 版本，并独立标识提供 SSO-03/04 的服务端来源/契约，不把服务端功能打包进库。支持行为和组件来源同次回传，避免 SSO-03 确认与 SSO-06 版本标识循环等待；库更新后需新输入/验证，托管发布不是 D1 开发前置。

### 3.1 重合检查与合并安排 — 2026-10-02

用户要求先对照再排期。六项均已纳入[统一 D1 计划](v1-design-delivery-plan.md)；这里接受的是计划安排，不代表 SSO 交付或生产验收通过。

| 需求 | 与已有内容的重合 | 合并后的工作、归属与门槛 |
| --- | --- | --- |
| SSO-01 | D1 自有安全链、B2 成功回调登记、B5 返回目标 | SSO 交受支持组合/接点，修复沿用原编号；LASLOG D1-C 接一条链、安全回跳及测试，不再写第二套回调 |
| SSO-02 | D1 会话/Token/replay/撤销适配、B1–B4、ADR-0024 | SSO 交可替换契约/原修复；LASLOG D1-B 写存储/安全作业，D1-C 写重启/运行期行为；跨重启保登录/多实例后置 |
| SSO-03 | 已完成 SSO 密码证据、ADR-0023、D1 第 7 节 | 复用已交付服务端，SSO-06 确认版本，接点复用 SSO-01；只有 LASLOG D1-C 消费/关联证据并判十五分钟 |
| SSO-04 | 已有资格查询、A1/A3、R09 | SSO 核验鉴权/版本/恢复/删除/吞吐契约；LASLOG D1-A 写观测/对账，D3 接活动游戏刷新；不重建查询端点或新增事件流 |
| SSO-05 | D0 候选源/独立客户端登记 | LASLOG D1-C 先明确可达源/代理路由，SSO 再登记/配置客户端；3000 仍是候选，非固定生产/开发输入 |
| SSO-06 | D0 composite/本地制品已验证、D6 托管发布 | SSO 标识交付，LASLOG 在 D1 运行时验收前固定/解析/验证；不重复实现发布，不以托管仓库阻塞开发 |

已消除的歧义：生命周期/客户端接点只实现一次；SSO 能力与 LASLOG 策略/存储分开；持久安全作业不等于保留浏览器登录。主计划中的托管制品门槛已归 D6。字段/恢复/吞吐、回调源及 Java 接口细节仍列为明确验收依赖，不补造实现。

### 3.2 SSO-02验收细化：刷新结果丢失

固定`.20261007.1`制品检查确认公开`LasSsoAuthorizedClientRefresher.refresh(Authentication, HttpServletRequest, HttpServletResponse)`，该Bean与`OAuth2AuthorizedClientManager`均可条件替换。默认单飞refresher委托manager，filter随后重新加载repository并检查AT新鲜度。这些是LASLOG意图/CAS的受支持接点，不是持久刷新回执或实际适配验收；不复制隐藏实现。

W02-B可在同进程存储故障中保留已收到的结果，但无法恢复远端轮换后、进入本地持久保管前丢失的后继Token。最初问题是能否撤销保留的前驱RT来补偿丢失结果；下述用户回传已确认：所核对`.2`服务端**尚未实现这条可选路径**。用户已接受当前限制并后置更强远端补偿，不再作为当前SSO-02交付前置。

#### 已接受基线与后置决定——2026-10-11

用户明确接受：**历史RT补偿记录为后续优化，现在不做**。刷新不确定时结束本地登录并禁止旧授权复用；已知Token及已接受撤销作业持久保存、故障后重试。若后继Token在进入持久保管前完全丢失，接受远端授权保留至既有到期或其他受支持撤销动作。所核对family有首次授权起算的14天绝对期限，不从故障重新起算，按受支持服务端实际期限执行；不恢复LASLOG登录、业务权限或近期密码证据。

worker回执区分已知Token的RFC7009请求完成与未知后继family已撤销的证明。按该契约HTTP 200可结束已知Token协议任务，同时按安全作业保留规则记录远端family结果不确定；不为追求后置保证而无限重试成功协议响应，不虚报family清理完成，也不在`/oauth2/token`故意重用前驱。

这是项目可靠性取舍。[RFC7009 §2.1–2.2](https://www.rfc-editor.org/rfc/rfc7009.html#section-2.1)允许服务器自行规定级联撤销，并对无效Token返回200，没有强制通过已消费前驱撤销后继；[RFC9700 §4.14.2](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.14.2)描述轮换/重用检测，不规定该客户端崩溃补偿保证。缺少可选路径本身不等于违反规范，也不阻断运行时刷新；SDK适配、本地故障处理、持久作业及真实验收仍须完成。

#### 回传结论——2026-10-10

回传对应**`0.1.0-dev.20261009.2`**，源码`297cdfc0dcf06a9db421064d5328b7bb71f07859` / tree `a7b9bc6493083d1959d079158391ab6e77b45d59`。LASLOG只读核对[发行manifest](../../../LASSSO/release/0.1.0-dev.20261009.2/provenance/release-manifest.json)及所列依赖证据以标识该回传；打包Spring Security Authorization Server为7.1.1。本结论**不升级**LASLOG已固定的`.20261007.1` SDK。SSO核对没有修改、实际撤销或执行新的专项测试，LASLOG也未执行这些专项测试。

- A→B轮换后，当前Authorization保存B。标准撤销provider调用`findByToken(A, null)`，当前Token查询已找不到A，不执行撤销，但端点仍可能返回HTTP 200。`SecurityAwareAuthorizationService.findByToken`只给显式`id_token`增加历史回查，不覆盖旧RT或null类型查询。因此**通过这条路径撤销已消费A不会撤销B**。
- RT的HMAC历史已关联A与family/Authorization，但当前用于刷新重用检测。既有`AuthorizationPersistenceTest.refreshTokenRotatesAndReuseRevokesTheWholeFamily`断言：在`/oauth2/token`重用已轮换A会删除Authorization、将family历史标REVOKED、产生CRITICAL的`REFRESH_TOKEN_REUSE_DETECTED`事件与back-channel作业、返回`invalid_grant`，之后B刷新拒绝。这是已有重用处置证据，不是历史RT撤销证据。
- **不将故意刷新重用作为常规补偿。**若第一次刷新未提交，A仍CURRENT，再请求可能签发新后继；重用处置会创建安全事件，`invalid_grant`本身也不能说明具体撤销状态。
- family/Authorization删除不是账户级全局撤销。Back-channel通知使用`client_id + sid`而不是family ID，可能失效多个匹配业务登录；缺sid时按client/subject回退。授权删除范围与通知/本地失效范围须分别说明和验证。
- 回传的保留规则保护CURRENT/ROTATED历史；family从首次授权起有14天绝对期限。历史清理要求REVOKED、父Authorization不存在、Token expiry与revoked_at均超过配置保留期（默认30天）。transient pepper更换影响历史识别。这些是所核对SSO边界，不是LASLOG保留默认值，也不保证跨任意密钥变化仍能查前驱。

回传提供并已只读检查的源码引用：[授权查询](../../../LASSSO/las-sso-server/src/main/java/org/las/sso/oidc/SecurityAwareAuthorizationService.java)、[既有重用测试](../../../LASSSO/las-sso-server/src/test/java/org/las/sso/persistence/AuthorizationPersistenceTest.java)、[历史清理](../../../LASSSO/las-sso-server/src/main/java/org/las/sso/maintenance/RuntimeHistoryCleanup.java)。工作区链接可随代码变化，上述发行来源标识所核对的`.2`输入。

#### 后续优化：候选方案与验收证据

以后安排该优化时：

1. 定义受支持的丢失结果补偿契约。在**现有`/oauth2/revoke`**增加认证client归属校验与历史RT原子family撤销是候选；由SSO方定义与并发轮换的锁顺序、CURRENT/ROTATED处理、历史/pepper边界、失败语义及通知范围。不假定必须新增端点或SDK API；该候选不是已实现保证。
2. 提供真实PG证据：A→B后仅凭A撤销使B再刷新拒绝；重复补偿幂等；错误client、其他client/浏览器family隔离；补偿与在途刷新竞争不留可用后继；清理/pepper边界及sid/subject通知范围明确。另验首次刷新未提交、A仍CURRENT的情况。说明残余AT有效性/其他影响及不可避免的执行窗口。
3. 回传精确受支持版本/来源/文档、测试命令/数量/跳过。LASLOG固定并验证变更输入后才声明更强保证；这些专项测试属于后置优化，不作为当前W02/W04完成条件。

继续按已接受基线开发LASLOG会话/刷新适配、logout replay和持久队列/worker。旧A的HTTP 200不证明后继family清理，但已接受的残余结果不阻断接入；当前不安排历史RT补偿实现或专项测试。

状态：**后续优化，用户于2026-10-11接受当前限制；不是W02/W04或V1发布前置**。实际适配/运行时验收仍按自身要求完成，SDK仍固定`.20261007.1`。

## 4. 回传格式和 LASLOG 验收

请另一 Session 回传：

1. 每个需求编号对应“已实现、已有且验证、待完成、不支持”，缺口及处理建议。
2. 公开 Java/HTTP/claim 契约、迁移/兼容及原问题编号关闭证据；最新密码重认证交付不代表既有 P1 已修。
3. 精确制品版本/源码来源及 LASLOG 获取方式。
4. 精确测试命令、执行/通过/失败/跳过数量、Docker 数据库证据；区分 JVM/MockMvc 与真实浏览器/部署结果。
5. 登记/配置步骤、仍需用户决定的事项，不包含秘密。

用户核验后，LASLOG 固定输入并验证自有安全链、会话隔离/重启、刷新竞争、签名退出/重放、查询排序和本地十五分钟边界。SSO 交付不自动关闭 D1。

## 5. 本 Session 现在可以推进的工作

最新W02-F（2026-10-11）：36新增已知Token HTTP/PG验公开sink/来源去重、原client绑定、lease/重试/终态/错误/秘密/清理边界，独立105＋普通89＝194项零跳过（168PG），新build及元数据/POM通过。测试SSO Discovery可达已记SSO-05；下一W03前端/origin/client准备，再W04显式runtime chain/worker调度及真实SSO/浏览器验收。历史RT补偿后置，session/refresh历史保留及运维死信工具仍有后续。

历史W02-E（2026-10-11）：持久sid屏障/会话所有权及replay租约/回执通过25新增PG，独立69＋普通89＝158项零跳过，含本地RS256/篡改及V6升级；上文W02-F现提供暂存已知Token sink/worker/维护，当前下一W03 origin/前端/client再W04 runtime/浏览器。不宣称真实SSO/JWKS/浏览器或协议路由，历史RT补偿仍后置。

历史W02-D（2026-10-11）：暂存HTTP refresh将固定公开SDK/Spring SPI接到V5–V6，22真实HTTP/PG验intent/CAS/flight/故障边界，独立44＋普通89＝133项零跳过；上文W02-E现提供持久sid屏障/index/replay，当前下一撤销sink/worker/保留/清理。Runtime仍未启用，未构建/启动SSO或实施补偿优化。

历史W02-C（2026-10-11）：暂存initial-client/HttpSession repository/listener以实际选中的SDK Bean及22真实PG通过，普通build89、合计111零跳过；上文W02-D已提供后续V5–V6公开HTTP refresh切片，当前下一步持久index/replay/sink/worker。代码不在基础runtime，历史RT补偿仍后置；下文W02-A/B数字属于历史证据。

W02-A/B更新（2026-10-09）：[内部安全状态保管](w02-security-state-contract.md)实现V4–V6/普通MyBatis加密保管、结束/移除/撤销意图原子性、启动代次、已提交刷新意图/CAS、迟到结果作业、HMAC回执及故障恢复；相较历史W02-A 71项新增17项，当前后端88项零跳过。固定SDK字节码确认remove先于远端sink提交，但SDK repository/HttpSession适配或远端worker尚未连接。按§3.2已接受丢失结果基线继续这些适配/replay/worker，历史RT补偿后置。

D1-A 状态（2026-10-08）：七字段解析、V3 issuer/本地代次屏障、退役 epoch 及最小删除上界已实现，后端 47 项零失败/错误/跳过，其中 D1-A HTTP/PostgreSQL 33 项，另有 V2→V3 升级/回滚证据。显式新鲜协调要求预期本地代次及独立核验的新 epoch，旧/退役响应不能切换或污染。默认关闭，不认证/放行业务；真实 SSO/客户端、主机协调恢复、会话/Token/回调/近期证据失效、活动/非活动调度、领域删除/审计/备份抑制及游戏执行待完成。SSO-01/02/03/04/06 开发契约/输入已回传，SSO-05 精确登记未定；下一独立切片为 D1-B。

1. **D1-A：服务准入消费与观测。** 按 SSO-04 已观察字段形成解析/错误映射草案，写有限超时查询/持久版本观测，用 loopback HTTP/DB 验迟到/冲突/过期/重启；真实接入前按回传支持的查询/版本/恢复契约校准。设计活动/非活动对账，实际网关调度/执行放 D3。本地开发不需真实 SSO 凭据或新增生产放行。
2. **D1-B：本地会话与持久安全作业规格/适配。** 将已验会话级Token保护及V5–V6刷新意图/CAS存储接入公开SDK生命周期、logout replay和可靠撤销outbox，保留观测/审计；按§3.2已接受基线验证本地拒绝、已知Token重试及远端不确定结果记录。跨重启保持登录可选后置，不复制隐藏行为。
3. **D1-C：OIDC 与近期密码接入。** 可先并行明确候选源/保路径代理和 SSO-05 输入；运行时接入需要 SSO-01/02/03/06 经核验交付、SSO-05 实际登记，以及保护访问所需 SSO-04 验收。只接一条登录/回调/退出链和本地密码证据，验隔离、重启/旧回调、安全返回和十五分钟。未配置保留基础边界。
4. **D1-D：初始化/恢复和邀请。** 定字段/Schema/页面契约，实现主机确认初始化、受限恢复、邀请、资料、访客/成员关系；真实 DB 验单次、容量、竞争。登录不自动入站或授角色。
5. **D2，再到 D3/D4。** 先服务器/白名单/封禁授权，再网关登记/绑定/准入和 VCPlugin 接入。插件可提前收集固定版本隔离握手证据；真实 JSON 准入要求 LASLOG 签发连接 ID 和服务凭据。最后做网页/游戏首条链路 E2E。

D0 游标/幂等持久在首个相关领域需要时交付契约和测试，本次排期不代表完成。D5、D6 仍属完整 V1。

主计划只跟踪一组 D1-A～D；SSO 修复可与 LASLOG 本地测试/规格并行，原编号修复证据满足对应交接前置，不创建第二份漏洞修复任务。SSO-03 服务端证据只是部分完成，不算 D1-C 完成；接受本次排期不扩展另一 Session 的已批准修复批次，也不授权部署。
