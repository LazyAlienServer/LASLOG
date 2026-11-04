# SSO 架构与后续交付计划

- 日期：2026-10-08
- 状态：基于已确认契约和回传证据的架构/依赖概览，不是已部署拓扑
- 英文对应：[SSO Architecture and Next Delivery Plan](../sso-architecture-and-roadmap.md)
- 契约来源：[SSO 交接](sso-integration-handoff.md)、[LASLOG D1](d1-identity-onboarding-contract.md)
- 任务/状态来源：[交付计划](v1-design-delivery-plan.md)、[SSO 问题汇总](research/sso-status-and-plan-2026-10-02.md)

## 1. 当前进度

W06-C（2026-10-14）在下文历史调度快照之上加共享release目录/currentplatformsource、own/admin path解释，本地470零skip、401PG+6Linux/front55+54。无newmigration/dependency/role/cache；CANDIDATE非command，actualdomain完整source adapter/lifecycle/liveSSO-TLS-game/host仍gate，见[C](w06-authorization-catalog-contract.md)。

W06-B（2026-10-13）现扩展下文历史A快照，V20持久browser/knownsubject query调度、保留sharedbudget/lease/restart/cooldown及adminaggregate。用户定首100active/1000known/24h inactive；本地449零skip、384PG+6Linux，实际HTTP/PG首次active round16,720ms。须显式配置无production默认；共享授权评估/liveSSO吞吐登记TLS/registeredgame activity物理执行及完整lifecycle仍待，[契约](w06-sso-reconciliation-contract.md)。

最新2026-10-13 W04/W05A–H/[W06-A](w06-sso-security-fence-contract.md)本地BFF/platform/邀请快照加V18–V19 subject/issuer安全失效、新鲜度版本上界分离、initialcallback不复活及独立containercleanup **421零失败/错误/跳过、364PG+6Linux**。前端52+50为此前W05-H证据，无autoentry/seed。actualowner仍absent不可用；query预算调度/domain-game/成员服务器规则/lifecycle/host恢复/SSOclient-TLS/targethost待。下方D1/W02历史slice边界非最新runtime，精确W04–W06契约。

- SSO 已有身份、密码认证/恢复、持久 SSO 会话、生命周期、OIDC、签名密码时间证据、资格查询及退出投递基础。原缺陷单独跟踪，组件存在不代表生产验收。
- 固定 SSO `.20261007.1` 回传服务端 505/starter 193/参考 BFF 37，零失败/错误/跳过并强制 PostgreSQL。LASLOG 已固定源码 a442b0b/JAR/ZIP 哈希，元数据/POM-only 独立编译公开接口，未构建/启动 SSO；原 126/20 问题快照属历史，当前状态由 SSO 自有记录负责。
- LASLOG D1-A 七字段 HTTP 及 V3 epoch/代次/退役屏障已实现，默认关闭，后端 47 项零跳过，其中 D1-A HTTP/PostgreSQL 33 项，另有真实 V2 升级/回滚。无身份、入站、业务放行、主动轮询或游戏执行；恢复仍需本地会话/证据失效及主机/真实接入验收。
- LASLOG W02-A/B已按[安全状态契约](w02-security-state-contract.md)实现内部代次/会话/加密保管、已提交刷新意图/CAS、迟到结果作业及HMAC回执，新增18＋17项，当前后端88项零跳过。starter运行时、HttpSession生命周期、replay/worker、浏览器登录/密码证据及入站仍待完成。用户接受受期限约束的丢失结果远端遗留并后置历史RT补偿；继续D1-B适配/安全作业与查询预算。

## 2. 架构图

下图是目标接入结构。节点文字标状态，箭头标职责/协议方向，不表示所有链路已经运行。starter 是 LASLOG BFF 内部依赖库，不是另一台服务。TLS/保路径代理是拓扑要求，不是已经交付的生产配置。

```mermaid
flowchart TB
    Browser["用户浏览器<br/>各站点独立 Cookie，不保存可复用 OAuth Token"]

    subgraph SSO["LAS SSO：独立身份应用"]
        Passport["登录 / 注册 / 恢复 / 密码页<br/>已有实现，原缺陷仍跟踪"]
        OIDC["OIDC 授权服务器<br/>Code + PKCE / 签名 auth_time / RT 轮换"]
        Security["身份与会话安全<br/>账号生命周期 / 凭据 / JDBC 会话"]
        Eligibility["第一方七字段 service-access 查询<br/>开发支持契约已回传，LASLOG 真实验收待完"]
        Logout["Back-channel Logout outbox / 投递<br/>已有实现，LASLOG 接收集成待完"]
        SsoDb[("SSO PostgreSQL<br/>账号 / 凭据 / 会话 / 授权 / 审计")]
        Signing["持久签名密钥<br/>SSO 受限部署 Secret"]
        Passport --> Security
        OIDC --> Security
        Security --> SsoDb
        OIDC --> SsoDb
        Signing --> OIDC
        Eligibility --> SsoDb
        Logout --> SsoDb
        Signing --> Logout
    end

    subgraph LOG["LASLOG：独立业务应用"]
        Front["前端 / 保路径代理<br/>计划中"]
        BFF["机密 BFF + 内嵌 SSO starter<br/>SSO-01/02/03/05/06 运行时接入待完成"]
        Access["D1-A epoch 查询与恢复屏障<br/>已实现、默认关闭，真实验收待完成"]
        LocalSecurity["D1-B 本地安全状态<br/>W02-A/B保管及刷新存储已实现；SDK / replay / worker待完"]
        Policy["LASLOG 入站与资源授权<br/>邀请 / 角色 / 绑定 / 白名单 / 封禁：待实现"]
        LogDb[("LASLOG PostgreSQL<br/>V3观测/屏障及V4–V6内部保管已实现，业务表待完")]
        Front --> BFF
        BFF --> Access
        BFF --> LocalSecurity
        BFF --> Policy
        Access --> LogDb
        LocalSecurity --> LogDb
        Policy -.-> LogDb
    end

    Browser -->|"本地业务会话 / CSRF"| Front
    Browser -->|"顶层登录 / 密码重新认证"| Passport
    Browser -->|"已验证授权请求"| OIDC
    OIDC -->|"经浏览器将 Code + state 返回精确 BFF 回调"| Browser
    BFF -->|"服务端兑换 Code / 刷新 / 撤销"| OIDC
    OIDC -->|"Token 仅存 BFF，ID Token 带身份与 auth_time"| BFF
    Access -->|"独立第一方 Basic / 同 epoch 版本 / 本地代次"| Eligibility
    Logout -->|"HTTPS 签名 Logout Token，不是账号状态事件"| BFF

    Gateway["LASVCPlugin / Velocity<br/>LASLOG 网关接入：D3 待完成"]
    Gateway -.->|"独立服务身份 / 逐目标准入"| Policy
    Policy -.->|"准入决定 / 明确断开指令"| Gateway
```

### 职责与信任边界

| 边界 | 负责方 | 不变量 |
| --- | --- | --- |
| 密码、恢复码、账号生命周期 | SSO | LASLOG 不收集/验证 SSO 密码，不访问 SSO 数据库 |
| 人的身份 | SSO 签发，LASLOG 核验 | 不可变 issuer/subject，不用用户名或 Minecraft UUID 替代 |
| 业务浏览器会话及 Token 所有权 | LASLOG BFF，使用受支持 starter | 一个本地登录会话拥有 Token/刷新/退出，不同浏览器不共享 |
| 近期密码证据 | SSO 验证/签名，LASLOG 关联/判定 | 十五分钟仅发起本地会话复用，不刷新续期，不自动重放命令 |
| 第一方账号资格 | SSO 决定，LASLOG 查询/观察 | ALLOWED 不授成员/角色/白名单，业务权限另判 |
| 角色、入站、游戏绑定、白名单/封禁 | LASLOG | 身份 claim 和测试响应不提供业务权限 |
| 活动游戏连接及实际转服 | Velocity | 网关服务身份不是人类会话，每个游戏目标都需 LASLOG 准入 |
| 数据库与签名密钥 | 各应用分别持有 | 独立数据库，仅 SSO 持有签名私钥，BFF 经可信 Discovery/JWKS 验证 |

其他业务系统可作为独立依赖方，使用自己的 client、会话和授权；参考 BFF 是样例，不是 LASLOG，也不是全站共享 BFF。

## 3. 关键链路

1. **普通登录：**浏览器进入 LASLOG，BFF 建 state/nonce/PKCE 事务，顶层跳到 SSO；SSO 经精确回调返回 code，BFF 服务端兑换/验证，识别不可变主体并查询资格。登录不自动建立访客/成员/管理员，入站仍走邀请/初始化。
2. **高风险操作：**本地证据不足则建立会话绑定重认证事务，跳 SSO 强制密码验证。核验签名 auth_time 及同一本地主体/会话关联，十五分钟内复用、到期失效；用户明确再次提交，并重查权限/资源状态。这不是 MFA。
3. **账号资格：**D1-A 存同 epoch 版本上界/冲突并关联每次查询的持久本地代次。陌生 epoch 阻断 issuer，预期代次/独立核验 epoch 的显式新鲜屏障拒绝旧/退役响应并允许恢复低版本。缺失/过期/不可用不放行；D1 调度/D3 游戏满足一分钟，无活动主体查询终态；PRINCIPAL_NOT_FOUND 不单独授权不可逆删除。
4. **退出/安全撤销：**普通应用退出仅结束当前本地浏览器，并可靠提交 Token 撤销；全局/安全操作撤销 SSO 状态、投递签名 back-channel。接收方验证/重放控制并失效对应会话/证据，资格查询不替代会话撤销。
5. **业务重启：**ADR-0024 使旧 LASLOG 登录、未完成回调、近期证据不可用；新的顶层 SSO 普通登录可复用有效主会话。观测、审计和已确认撤销作业保留，SSO JDBC 与 Minecraft 故障策略分别治理。

五分钟 SSO 密码 challenge、十五分钟业务密码窗口、十五分钟 AT/退出失败兜底、一分钟资格观察是独立时钟；新 Token 不刷新密码证据。原 B1 须修复才能可靠保证 Token/会话隔离及退出兜底上界。

## 4. 后续交付计划

下表是既有 SSO-01～06 和 D1-A～D 的执行视图，不另建重复任务。各方保留自身代码及验收证据，SSO 修改由独立 Session 交付。

| 顺序／工作流 | 工作与产物 | 依赖／完成条件 |
| --- | --- | --- |
| SSO 当前问题流 | 按 SSO 自有最新原编号关闭/剩余范围记录，不用历史全未关闭顺序 | 开发回传已收到，生产验收及本地退出到持久提交可靠性另行完成 |
| 现在：LASLOG D1-B 与查询预算 | 已验W02-A/B存储后按已接受本地拒绝/已知Token重试基线继续replay、worker/保留、SDK/HttpSession生命周期；活动/非活动负载与重试预算 | W02-A/B新增18＋17项，后端88项零跳过、默认关闭；历史RT补偿后置，余下适配/runtime验收独立，不把查询不可用当拒绝 |
| SSO 契约/SDK 已收到 | .20261007.1 标识 SSO-01/02 公开链/生命周期/存储 SPI、SSO-03 auth_time、SSO-04 epoch/鉴权/生命周期 | 公开编译/哈希/图验证通过，不自动验收消费端运行时/恢复/容量或相关剩余缺陷 |
| 并行登记准备 | LASLOG 定公共源/保路径路由，SSO-05 登独立 client，精确 callback/logout/back-channel、scope/audience、Secret 配置 | 3000/8090 仍是源/接入候选，非自动登记；不复用样例秘密，先确认可达性 |
| 固定联合回传已验 | SSO-06 .20261007.1、a442b0b 源码、SDK/ZIP 哈希、元数据/POM 探针及对齐锁 | 库不在运行时，未构建兄弟源码；托管生产交付 D6 |
| LASLOG D1-B 适配／D1-A 真实验收 | 接公开适配，按实际 SSO-04 验严格字段/版本；实现已评审查询/恢复契约 | 相关外部契约/缺陷闭合，固定输入，验 DB 安全作业/重启/replay/竞争；模拟 ALLOW 不给业务权 |
| LASLOG D1-C 浏览器切片 | opt-in 登录/会话/刷新/普通及全局退出，关联 auth_time/十五分钟、安全回跳、旧 Cookie/回调拒绝 | SSO-01/02/03/05/06 与保护使用的 SSO-04；真实浏览器验独立会话、到期、错主体、重启、撤销/故障 |
| LASLOG D1-D 入站切片 | 主机确认初始化/受限恢复、邀请/资料/访客/成员事务与页面 | D1-A/B/C 联通，DB 验单次/容量/目标/并发；登录不建业务权 |
| D2 → D3/D4 | 白名单/封禁授权，真实网关登记/绑定/逐目标转服/明确断开及网页游戏 E2E | SSO 查询吞吐/调度已验，真实连接、两等待适配、目标拒绝竞态；初期不依赖状态事件 |
| 发布／后续 | 相关其他安全修复与依赖告警、固定版本/配置、TLS/密钥/Secret/日志/备份恢复；后续独立事件/可选持久登录/多实例 | 上线验收独立，非 P1 建议单独定范围；不新增 MFA/邮箱前置 |

### 下一项 LASLOG 独立工作要解决什么

1. 将已验稳定本地登录所有权键接入实际HttpSession ID轮换/生命周期：运行期保持关联，业务重启失效；显式关联issuer/subject/sid/registration。
2. 将V5–V6保管接入SDK refresh/撤销/replay适配、成功回执原子性、清理/重试/保留及可靠提交失败行为，按已接受本地拒绝/已知Token重试基线处理；丢登录不授权丢安全作业，历史RT补偿后置。
3. 按 SSO-04 上限定活动/非活动查询频率、并发、超时、重试上限；调度＋查询延迟满足活动游戏的一分钟要求，不把示例间隔悄悄定成政策。
4. 准备精确源/路由和 SSO-01～06 回传清单，不沿用归档剥路径、Token 或凭据。

## 5. 验收与延期

第一条可用浏览器链路是：SSO 认证 → 当前资格查询 → 明确 LASLOG 入站 → 普通业务授权 → 会话绑定高风险证据。真实游戏准入还依赖 D2/D3，不能算在仅浏览器测试中。

分别记录契约评审、实现、本地测试、受支持版本回传、真实消费验收、部署。五项 P1 是已批准 SSO 工作；其他修复/SDK 交付是计划依赖，架构图本身不自动批准代码实现。

明确后置：独立 SERVICE_ACCESS_CHANGED、可选跨重启业务登录/多实例共享会话。V1 不加 MFA 或已验证邮箱，开发接入不等待托管制品库。
