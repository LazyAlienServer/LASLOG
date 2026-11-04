# W09-C——Minecraft 身份确认及隔离浏览器／Native 闭环

C当期范围：[W09-D](w09-direct-minecraft-admission-contract.md)／ADR-0035现取消独立Join Pass，确认OFFLINE本身为后端会话，当前read检查后readiness为true，逐目标直接准入。下文false-readiness／下一pass及计数属于C当期交付。

- 日期：2026-10-27
- 状态：后端及隔离 native／Limbo／静态浏览器确认已验证；真实 SSO／正版账号、offline session／pass及目标准入仍待完成
- 持久化：既有 V39 身份绑定、挑战及连接确认；本次加固不新增迁移或能力定义（`w09-a1`／47）
- 政策：[ADR-0034](adr/0034-isolate-minecraft-binding-route-writes-by-login-branch.md)；前置：[W09-B](w09-login-attempt-connection-contract.md)
- [English](../w09-minecraft-browser-confirmation-contract.md)

## 1. 登记与身份权威

登记仍要求已认证网关提交已接受的原始 native 成功结果，且最终 effective 身份完全一致。SSO 查询的人类 subject 来自已存身份绑定及 principal，不接受请求自报账号，也不把 Minecraft UUID 当作人类主体。

| 当前身份／分支 | 登记要求及结果 |
| --- | --- |
| 未绑定 PREMIUM 或 OFFLINE | `BIND_IDENTITY`，`AWAITING_CONFIRMATION` |
| 已绑定 OFFLINE，任一分支 | `CONFIRM_OFFLINE_CONNECTION`，`AWAITING_CONFIRMATION`；每条新物理连接都须当前 owner 确认 |
| 已绑定 PREMIUM，LEGACY_NAME 且未捕获路由 | `CONFIRM_LEGACY_ROUTE_OWNER`，`AWAITING_CONFIRMATION` |
| 已绑定 PREMIUM，UUID_HINT 或已捕获且仍有效路由的 LEGACY_NAME | `NONE`，核对当前 SSO／平台／绑定后原子进入 `IDENTITY_CONFIRMED`，状态版本 `2` |

身份键事务锁使绑定查询与首次认领串行。直接确认要求同一已存 issuer／subject 的当前 ALLOWED 观察、非 terminal 主体、未暂停 LASLOG 资料及确切有效绑定。UUID_HINT 不改相反名字路由或重试窗口。LEGACY_NAME 缺路由须当前 owner 在浏览器明确确认；绑定不能覆盖已有路由。

浏览器确认服务核对当前 SSO 本地登录托管、平台准入及身份 owner。inspect 不绑定或消费；必需的绑定、路由、挑战消费、连接确认、审计和通知写入保持原子。本次沿用既有浏览器实现，补强并验证其登记／读取边界。

## 2. 当前读取、重放及事务期限

登记重放或状态读取返回既有 `IDENTITY_CONFIRMED` 前，先在 owning 事务外取得进程当前 SSO 观察，再由其仓储 freshness／epoch 保护包住平台、网关及 native 检查。只有数据库 ALLOWED 行不能替代丢失的进程计时证据，必须重新查询。查询失败表示不可用，不伪造拒绝或释放身份绑定。

受保护事务核对已确认 principal／link／SSO epoch 及当前 legacy 路由 generation／mode。UUID_HINT 不受兼容路由限制。浏览器确认已经建立路由的 legacy 连接，登记重放使用确认时记录的路由代次，不能因原 attempt 没有路由而误拒已完成确认。

直接确认 SQL 后再次核对 attempt／connection 期限，外层 SSO guard 在整个操作后再核 freshness。SQL 等待跨过 attempt 或 SSO 期限时，登记、operation 记录、attempt 状态转换及确认整笔回滚；确认 UPDATE 被静默跳过也回滚。生命周期时钟在 owning 事务释放锁后持久化观察高水位，覆盖 SSO 观察失败及已回滚的到期检查。绑定统一使用该生命周期时钟，不再单独创建第二个时钟。

可信 SSO 限制终止已确认连接记录；可逆限制保留有效身份绑定。结束／过期连接不能靠重放恢复确认。`IDENTITY_CONFIRMED` 与离线会话就绪、目标服准入分开，`offlineSessionReady` 仍为 false。

## 3. 验证

使用 Java 21 及 Docker 真实 PostgreSQL 验证：

- 登录／绑定专项 **43 项**：绑定集成 21 项（本次新增 10 项）、真实 HTTP／登录集成 20 项、时钟 2 项，零失败／错误／跳过。
- 完整普通后端 `build`：**636 项**，零失败／错误／跳过，并构建普通制品。
- `verifySsoBffRuntime --tests "org.las.log.platform.entry.EntryBffIntegrationTest"`：**93 项**，零失败／错误／跳过，固定 SDK 摘要与依赖校验通过；包含浏览器确认 HTTP 及已认证机器读取确认结果。

43 项已含于 636，不另加总。93 项是选定 BFF 集成类，不是重跑全部 SDK／BFF／host／native 测试。构建成功完成，保留观察到的容器退出期连接警告。

```powershell
.\gradlew.bat test --tests "org.las.log.gateway.login.*" --tests "org.las.log.gateway.binding.*" --offline --no-daemon --console=plain
.\gradlew.bat build verifySsoBffRuntime --tests "org.las.log.platform.entry.EntryBffIntegrationTest" --offline --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

2026-10-27 后端加固证据位于 `back-end/laslog-server/build/test-results/test/`、`build/reports/tests/test/` 及 `build/test-results/verifySsoBffRuntime/`。这些计数是既有证据，不是下节重跑结果。R02／R03 窗口开启／重开、运行期限、provider／恢复验收继续单独推进。

## 4. 真实 Native → 浏览器 → 确认状态闭环——2026-10-28

主源码 `HttpLoginBackend.issueChallenge` 已消费真实已认证挑战接口，校验 operation／connection 引用、challenge ID、purpose／mode／name、期限、首次交付与只含 metadata 的重放，以及精确 HTTPS `/minecraft-confirm#token=<challengeId>.<secret>` 格式；协调器另外固定核对配置的确认 origin。secret 仅用于展示，在 snapshot／日志中脱敏，不自动重试 POST。

主源码 `ConfirmationPoller` 限制跟踪连接总数，每条物理连接最多一个在途读取；读取沿用协调器的有界 service executor，native 效果明确调度到该连接 owner。临时查询失败保留等待，不伪造确认；配置的有限确认等待期限到达后结束连接。已关闭／被替换 context 不接受迟到确认。确认状态只报告一次便退出此确认监视器，不等于持续游戏／生命周期执行。

独立 `RealLoginFlow` bootstrap 把这些主类接到精确 P native adapter 和原件 Limbo。仅在 native 正式登记后展示 **LASLOG 真实返回的可点击挑战链接**。隔离环境中的 `/laslog-link retry` 显式重交同一 operation，取得 metadata 而不重放 secret；`/laslog-link replace` 明确创建新挑战。这些 bootstrap／聊天钩子不在普通插件制品中，也未启用生产入口。

`/minecraft-confirm` 为实际生成的 Nuxt 页面，经隔离 HTTPS edge 访问真实 BFF。打开／inspect 不绑定，确认须当前浏览器托管登录、生产 Origin／CSRF 检查及明确勾选／操作。仅测试源码中的登录接口把明确的合成 OIDC 主体放入真实本地托管并准备隔离资料；不执行实际 OIDC 登录，也不进入运行制品。

真实多连接运行暴露了页面缺陷：已成功确认的标签页再次打开新 fragment 时不重建页面，保留旧成功状态。修复前两个浏览器回归用例均复现。页面现在接收后续 hash 变化、立即从地址／历史移除 fragment、清空旧成功／同意／inspect 状态，并使旧请求代次失效。迟到 inspect 不能填入替换后的链接；初始会话加载期间收到的新链接也不被原链接覆盖。

### 已执行验收

| 场景 | 验证结果 |
| --- | --- |
| `first-binding` | native wire 收到真实链接；生成页面打开／检查不绑定，明确确认提交，游戏读取并显示当前确认结果 |
| `existing-owner` | 同身份新离线连接仍须确认；其他浏览器 owner 被拒，当前 owner 成功 |
| `close-challenge` | 挑战回复被持有期间物理结束先提交；迟到链接不展示 |
| `late-confirmed-read` | 浏览器已提交但机器确认读取被持有；关闭／重连不能把旧结果挂到新 handle，新连接须重新确认 |
| `lost-challenge-reply` | 首次挑战提交后丢回复；显式原 key 重试取得同 ID 且无 secret，明确替换后新链接可用 |
| `expired-challenge` | 隔离后端时钟推进到五分钟边界；真实浏览器确认被拒，不提交身份确认 |

最终 `verifyGatewayBrowserNativeFlow`：**1 项独立 JUnit、6 场景、64 条具名 runtime 检查**，另有真实浏览器断言及 PostgreSQL 逐 handle／结束／无权益检查，JUnit 零失败／错误／跳过。所有场景 gameplay TCP0，无 proxy 错误、无虚假 native-end ACK，native delivery healthy／drained 且无丢失；runner／edge／browser／proxy 均退出自有进程。SSO 身份及 native OFFLINE／profile 不存在输入仍是明确 fixture，实际业务 HTTP／状态／事务未被 stub。

其他当前验证：**插件78项**零失败／错误／跳过（原74＋3项轮询＋1项严格挑战响应）；**前端157项 unit、5项生成页面 Chromium**，lint／Stylelint／类型／静态构建通过。5项 browser 含两个 fragment 红→绿回归。此前 W09-B 真实 native 用当前主制品重跑 **10模式／105 runtime 检查**，另为1项 JUnit。上文普通后端636／BFF93不另算本次执行。

证据：

- 浏览器／native：`LASVCPlugin/build/w09-login/browser-native-b5b4aed7-541f-49a8-89cc-c91e029a3e64/evidence.json`。
- source／XML／静态摘要／secret 排除捕获：`back-end/laslog-server/build/gateway-evidence/w09-c-browser-native-1793161916082079300/evidence.json`。
- 当前插件封装：`LASVCPlugin/build/login-core-evidence/browser-confirmation-final-1793161773692359200/evidence.json`；plain SHA `1b15615a4b47359a069c1e098098bcaa8b8507f8abe6d5641ba3944467944dba`，bundled SHA `be603107b2bc2a17ac1b0bc8681e2b1015559769b745dba174efd8d75dc04e73`。
- W09-B 回归：`LASVCPlugin/build/w09-login/real-native-7f2033e0-7c65-418b-b3c7-75f3932f4229/evidence.json`。

先构建当前插件和生成前端，再复现：

```powershell
# LASLOG/front-end，使用兼容 Node 进程
corepack yarn build
corepack yarn playwright test --config playwright.minecraft.config.ts --workers=1
# LASLOG/back-end/laslog-server，Java21／Docker及外部 Java25、Node
.\gradlew.bat verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

新增显式任务在 Docker 不可用时失败，并每次执行，不复用旧 skip。初期仅 fixture 的失败（BFF worker interval 超出已接受范围、缺 forced-host 映射、browser worker 退出未完全释放连接、遗漏 owner-thread 观察字段）均已修正，未放宽生产限制或断言。真实 fragment 失败保留在 `browser-native-46bac6ae-5091-462c-9850-4ef60a6146b0`；更早启动／metadata 证据保留在 `browser-native-f18778a5-3724-4679-b993-80238a593d35` 和 `browser-native-c6355f1e-99c5-4edd-9995-4026f92fe677`。

下一：offline session／pass 签发消费、当前逐目标服准入和正向 native 转服，再做更广 Paper／客户端／provider 及真实 SSO 验收。身份确认仍不授目标访问。本轮未增加迁移／权限目录，未改动或构建启动 SSO，也未启生产。
