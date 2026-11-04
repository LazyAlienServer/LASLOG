# SSO 已有能力、问题与交付计划汇总 — 2026-10-02

- 状态：只读核对 SSO 源码/报告及跨 Session 规划，不代表代码修复、发布或部署
- 英文对应：[SSO Capability, Defect and Delivery Summary](../../research/sso-status-and-plan-2026-10-02.md)
- 问题源：[SSO 状态与问题清单](../../../../LASSSO/docs/implementation/status-issues-and-plan-2026-10-02.md)
- 接入需求：[SSO 交接](../sso-integration-handoff.md)、[LASLOG D1](../d1-identity-onboarding-contract.md)
- 最新架构/进度概览：[SSO 架构与后续计划](../sso-architecture-and-roadmap.md)

## 1. 当前结论

**历史快照：**下文记录 2026-10-02 审查，不是当前问题/制品状态。2026-10-08 LASLOG 已固定 `0.1.0-dev.20261007.1`（源码 a442b0b），核验 JAR/ZIP 哈希及元数据/POM 公开接口编译，七字段 stateEpoch/V3 屏障消费端后端 47 项通过。SSO 回传 505/193/37＝735 项零跳过，本 Session 未重跑。当前契约/问题依[最新交接](../sso-integration-handoff.md)及 SSO 自有记录；B1 本地退出到持久提交可靠性、LASLOG 运行时/浏览器/恢复验收仍独立。不可用下文全未关闭表、8cee3ed HEAD 或 126/20 报告当当前基线。

SSO 的身份、账号、会话和 OIDC 基础能力已经存在，新增密码重认证前置能力也已完成。LASLOG D1 的 OIDC/证据消费尚未实现。原 14 项代码问题（五项 P1、七项 P2、两项 P3）及独立依赖告警仍未关闭；重认证测试通过不修复这些问题。

当前观察的 SSO HEAD 为 `8cee3ed`，相关源码/迁移还包含未提交工作区修改。用户回传及现有测试报告对应该工作区，不是固定版本 SDK；可复现接入验收前仍需 SSO Session 回传源码/制品来源。

## 2. 已有内容及边界

| 领域 | 已实现内容 | 仍有的限制 |
| --- | --- | --- |
| 工程 | Java 21、Boot 4.1、Spring Security Authorization Server 7.1、PostgreSQL、Flyway V1–V14、依赖锁，服务端/starter/参考 BFF | 依赖告警和生产验收未完成 |
| 身份/账号 | UUID 主体/sub、注册、可变用户名/资料、密码规则/Argon2、ALTCHA | 凭据/生命周期仍由 SSO 拥有，Token 不带业务权限 |
| 恢复 | 一次性恢复码、受限恢复会话、管理员人工恢复、主机 bootstrap/reset | S1 恢复会话失效及 S6 熵问题仍在；QQ 是人工联系渠道 |
| SSO 会话 | Spring Session JDBC、安全元数据、闲置/绝对期限、记住登录、查看/撤销会话 | 不代表 BFF Token 所有权正确或业务会话持久能力已验收 |
| OIDC/Token | Code + PKCE、Discovery/JWKS、audience、RT 轮换/复用检测、family/安全版本 | BFF 多浏览器隔离和真实端到端待验 |
| 密码重认证 | prompt/max_age、SSO 密码页、浏览器/请求绑定五分钟事务、V14 原子消费、固定签名 auth_time | SSO 前置能力已验证，LASLOG 十五分钟门禁待做 |
| 生命周期 | 冻结/解冻、注销申请/取消/暂缓/释放/执行、终态主体 | S3 锁序、S4 晋升、S5 墓碑查询待修 |
| 管理 | 唯一 SSO 管理员、客户端配置/密钥轮换、审计/安全事件 | S2 旧密钥并发回写及其他问题 |
| 资格查询 | 第一方认证、最小 no-store 响应、主体单调版本 | A1/A3 未关闭；独立 SERVICE_ACCESS_CHANGED 延期 |
| 退出 | SSO outbox/签名/重试/死信，starter 普通/全局退出、基础验证/重放/失效 | B1–B4，业务撤销重试/索引/replay 部分在内存 |
| 交付/UI | starter 本地发布/源码消费，SSO 页面及样例 BFF | 无托管不可变发布，未验真实 LASLOG/浏览器/生产 |

### 本次完成的 SSO 密码证据

- 先验证客户端、精确回调、scope、PKCE、参数，再要求密码。`prompt=login`/`max_age=0` 强制验证，正数按实际密码时间，证据不足的 `prompt=none` 返回 `login_required`，不打开 UI。
- `/oauth2/reauthenticate` 仅在 SSO 验证当前密码/凭据，带 CSRF、同源及用户/IP 限流；成功轮换 HTTP Session ID，保留 sid，错误密码不推进证据。
- 五分钟 challenge 绑定浏览器、主体/sid 和原授权参数；JDBC 保存关联，PostgreSQL V14 原子完成/消费。它与十五分钟业务复用窗口不同。
- 初始 Authorization 固定真实密码时间，签名 ID Token auth_time 返回快照；刷新、后续/其他会话认证不升级旧 family，缺少证据不补造时间。

## 3. 已验证证据

| 证据 | 结果 | 不代表什么 |
| --- | --- | --- |
| 已有服务端完整报告 | `LASSSO/las-sso-server/build/reports/tests/test/index.html`：126 项、零失败/跳过 | 原问题已修、上线或 LASLOG 已接入 |
| OidcPasswordReauthenticationIntegrationTest XML | 10 项、零错误/失败/跳过；PostgreSQL/MockMvc，签名 Code/Token/刷新、错误密码/参数、CSRF/Origin、到期/绑定/限流 | 真实浏览器或生产代理 |
| JdbcSessionPersistenceTest XML | 2 项、零错误/失败/跳过，JDBC 会话存储及 challenge 重载/竞争消费 | 已部署多实例演练 |
| 容器日志 | PostgreSQL 18.4 Testcontainers 实际启动，上述报告约为 2026-10-02 03:02–03:03（Asia/Shanghai） | 用户已有数据库或生产验证 |
| Starter 报告 | 保留原 20 项通过，重认证交付沿用 up-to-date 结果 | 新执行 20 项或 B1 修复 |
| JS 语法 | 本轮 `node --check "src/main/resources/static/assets/passport-ui.js"` 通过 | UI 行为、可访问性、E2E |

原审查的服务端 115 项＋starter 20 项仍是历史证据，不与新 126 相加宣称新一轮数量。本次整理没有重跑 Gradle；回传未提供原命令全部参数，不补造。未宣称提交、发布制品或部署。

## 4. 仍需修复的问题（沿用原编号）

| 编号 | 优先级 | 缺陷/影响 | 证据及后续验收 |
| --- | --- | --- | --- |
| A1 | P1 | 编码内部路径跳过第一方 Basic Filter，普通 Cookie 用户可查资格 | 原 MockMvc/DB 已复现；源码仍原 URI。与 MVC 统一匹配并在授权层限定服务主体，补真实 HTTP |
| A2 | P1 | 编码登录路径绕过 IP 风控 | 原已复现，账号锁仍在；验规范化登录/IP/CAPTCHA 且不破坏 CSRF |
| A3 | P2 | 内部 Basic 在昂贵哈希前无限流 | 原 25 次错误 Secret 都是 401，未测 DoS 容量；补 client/IP 前置限流 |
| S1 | P1 | 改密/晋升后旧恢复会话仍能改新密码 | 原 DB 已复现，前提持有有效恢复令牌；同事务失效/版本绑定，补并发消费 |
| S2 | P1 | 编辑客户端可在轮换后写回旧 Secret | 静态交错，现整对象保存仍在；统一锁/版本，受控 DB 竞争 |
| S3 | P2 | 注销取消与暂缓/释放/清理锁序倒置 | 静态事务证据；待受控死锁/竞争测试 |
| S4 | P2 | 晋升注销受限账号后，注销与强制改密互堵 | 已确定先由用户取消 PENDING/HELD（SSO ADR-0002）；实现及并发/流程待验 |
| S5 | P2 | 凭据 INNER JOIN 使已删除墓碑详情误为不存在，可能影响管理页 | 静态删除/查询/UI；修无凭据处理，补墓碑页/列表 |
| S6 | P3 | 恢复/人工恢复码只有 60 bit，不足规范 80 bit | 32 字符集×12 随机字符；不宣称可实际暴力破解。提高新码熵，明确旧码兼容 |
| B1 | P1 | Token 按用户保存、锁按会话；跨浏览器覆盖/RT 复用/误撤销/借用新鲜度 | 静态源码/框架证据，未真实双浏览器复现；保存/读取/锁/退出同会话所有权 |
| B2 | P2 | 成功回调后才登记 sid，下次请求前可能漏退出 | 静态回调流程；成功登录时登记，补立即撤销 |
| B3 | P2 | 退出投递/撤销队列把 3xx 当成功 | 静态 HTTP 处理；登录跳转不是确认，验成功状态与重试 |
| B4 | P2 | Logout Token 缺强制 iat、短寿命、event 值结构、第一方 sid | 前提合法签名，不是未签名伪造；补负面 claim/到期/replay |
| B5 | P3 | 没保存校验后 returnTo，登录成功强制回根页 | 静态契约不一致；站内返回地址绑定登录事务，拒开放跳转 |

安全/凭据/退出可靠性问题和熵缺口，与 S3/S4/S5/B5 的并发/生命周期/体验问题分别描述，不把所有问题都称为已利用漏洞。14 项均未关闭，本次静态复核不代表逐项重新复现原报告。

**独立依赖告警 D1：**CVE-2026-47877 影响默认 consent 页，当前锁定 Spring Security 7.1.0 仍在受影响范围。[官方公告](https://spring.io/security/cve-2026-47877/)给出公开修复 7.1.1。原本地 XSS 探针失败不否定告警；升级/兼容测试及完整扫描仍待安排，不自动加入已批准五项 P1。此告警编号与 LASLOG D1 阶段区分。

## 5. 已确认规则

- V1 无 MFA；近期密码十五分钟，仅发起浏览器/独立登录会话复用，刷新不续期，不自动重放操作。
- 晋升前用户主动取消有效 PENDING/HELD，不隐式取消，拒绝不改角色/凭据。
- 人工恢复通过现有 QQ 群联系并记录核验结果，不新增 QQ 认证或身份库。
- 独立状态事件延期；初期查询/版本/过期/重启、活动刷新及无活动主体删除对账，保留 LASLOG 一分钟拒绝要求。
- 初期 LASLOG 业务重启结束本地登录/近期证据（ADR-0024），重新顶层 SSO 可复用有效主会话普通登录。保持业务登录/多实例后置，可靠安全作业独立持久。

## 6. 执行顺序与职责

| 顺序 | 工作 | 负责方/状态 |
| --- | --- | --- |
| 1 | A1 → A2 → S1 → S2 → B1，专项回归再全量 | 既有已批准五项 P1，SSO Session 执行 |
| 2 | A3、S3/S4/S5、B2/B3/B4、依赖告警处置 | 建议后续修复批次，未新增实施批准 |
| 3 | 会话级 Token/锁/退出、重启失效、可靠撤销扩展；S6/B5 | SSO 交公开扩展/版本，LASLOG 写自身适配 |
| 4 | LASLOG 资格观测及 auth_time/十五分钟消费、初始化/入站 | LASLOG D1，等待契约/版本回传；不自动 JIT 入站 |
| 5 | 真浏览器/代理/BFF、制品来源、Secret/部署/备份恢复验收 | 联合验收，单测通过不部署 |
| 后续 | 独立 SERVICE_ACCESS_CHANGED、可选跨重启登录/多实例/其他适配 | 已延期或单独定范围 |

还需要：自有安全链公开接点、会话级 Token、可靠撤销/replay 扩展、资格 reason/版本/恢复/吞吐契约和可辨识制品。SSO 回传实际命令/计数/源码/版本，LASLOG 验自身消费；具体需求与回传格式见[交接文档](../sso-integration-handoff.md)。

最新 LASLOG 进度：D1-A 内部查询/观测原语及 V2 已实现、默认关闭，后端回传 36 项通过/零跳过，含 23 项 HTTP/PostgreSQL D1-A 测试。真实 SSO-04、活动/非活动调度、OIDC/入站/密码消费、业务/游戏执行仍待完成。下一独立工作为 D1-B 与查询预算，上述早期测试规划不要求重建 D1-A。

### 2026-10-02 交接重合检查

SSO-01～06 已纳入[统一 D1 计划](../v1-design-delivery-plan.md)，任务位置/依赖由该表跟踪，本汇总不再另建实施顺序。共享登录/回调接点合并 SSO-01/02，SSO-03 复用已完成服务端，SSO-04 复用已有查询；SSO-05 明确实际独立登记，SSO-06 同次标识库和服务端输入。托管发布、跨重启保持登录、多实例和独立事件后置；漏洞修复沿用原编号/状态，不因排期而重复或关闭。
