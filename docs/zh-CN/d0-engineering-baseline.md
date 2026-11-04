# D0 工程基线——提案

- 日期：2026-10-01
- 状态：新建/归档及新数据方向已确认，后端基础已实现；公共/starter/前端细节仍评审中
- 决策记录：[ADR-0022](adr/0022-build-laslog-v1-as-an-independent-modular-backend.md)
- 计划：[D0–D6](v1-design-delivery-plan.md)
- 英文源文档：[Engineering Baseline](../d0-engineering-baseline.md)

## 1. 已核实依据

- `backup/back-end/backend-user` 与 `backup/back-end/backend` 是归档的独立 Java 17/Boot 3.5.11 Maven 应用，包含本地密码及远程默认，不是新版 OIDC 依赖方。
- 固定 Java 21 SDK 为 `0.1.0-dev.20261007.1`，基线 Boot 4.1.1/Security 7.1.1/Jackson 3.1.7/Tomcat 11.0.26；只读核验 JAR/ZIP 哈希及独立元数据/POM 公开接口编译，不假定托管生产 SDK。样例 BFF 不是 LASLOG。
- starter 默认安全过滤链只在应用未定义 `SecurityFilterChain` 时生效；LASLOG 自定义链后必须显式接入并测试 PKCE、刷新/会话登记、退出和 CSRF。进程内授权客户端/会话索引/撤销状态不会因为增加业务数据库自动变成重启安全或多实例持久化。
- `backup/front-end` 是旧 Nuxt SPA，剥 `/api`、使用 AT/RT/指纹刷新；用户要求重新建设，它是参考归档，不再是就地改造的活动前端。

## 2. 推荐工程与构建边界

用户选择新建，并将现有前后端移到 backup。`back-end/laslog-server/` 现有 Java 21/Boot 4.1.1/Gradle Wrapper 9.6.1 和对齐依赖锁基础，独立单应用按领域分包，不升级旧工程。后续 BFF/业务仍遵守 D1–D3 契约。

同一应用承载 BFF 会话、业务/网关 API、outbox/保留任务。平台入站、授权、服务器、Minecraft、项目、作品、公告、投票、通知、审计按领域隔离；应用层推导权威范围并调用领域策略，HTTP/数据库/外部服务通过适配器接入。这是可在单个数据库事务内协调的分包结构，不是微服务，也不把旧 Maven 应用纳入新父工程。

采用Spring MVC/Security OIDC、Jakarta Validation、ADR-0025已选普通MyBatis及小型JdbcClient基础查询、显式事务。LASLOG不建立新密码表/密码认证/私有SSO替代协议，浏览器和网关分别鉴权检查scope；链/凭据在D1/D3明确，不用匿名放行空壳代替。

理由：直接复用 starter 技术基线，避免把 Boot 4 接口适配到旧 Boot 3；绑定、审计和授权变更有明确事务边界。首条链路前先拆多个独立服务会增加分布式状态复杂度。

## 3. 持久化与有限附件

基础采用PostgreSQL 18.4 Compose、Flyway、普通MyBatis/JDBC及独立数据库；V1命名空间、V2观测、V3 epoch/issuer代次屏障/退役epoch/最小删除上界，V4新增[W02-A内部会话/加密client/撤销保管](w02-security-state-contract.md)。真实V2→V3、V3→V4升级已验；业务schema和SDK/runtime安全仍属D1–D3/D5，不复制归档混合配置或自动改表。

首次绑定唯一性、单次凭证、版本写入、业务/审计/outbox 同提交适合用真实关系约束和事务保证。缓存是可替换投影，不是另一套授权权威；Redis 等只有出现具体需求和失效契约时再引入。只选 PostgreSQL 不等于网关撤销确认已经解决。

有限附件仍纳入 V1。建议受控文件存储接口：上传/下载受所属资源权限约束，开发用独立卷，生产存储在 D5/D6 决定。不能开放公共静态附件目录、任意文件路径、大文件服务或默认对象存储依赖。删除/恢复需同时对齐文件和数据库；独立删除抑制台账不能被普通业务备份覆盖。

## 4. SSO starter 依赖交付

现有显式 `verifySsoStarterDependency -PlasSsoSourceBuild=../../../LASSSO/las-sso-server` composite 探测仅替换库，不加入运行时。源码模式采用 SSO 自有锁，不改 LASLOG 制品探测锁；不把 SSO 服务纳入应用或复制源码。

LASLOG 制品探针已在 Catalog 固定 `.20261007.1` 并核验已评审 JAR 哈希；外部 `lasSsoArtifactRepository` 指向解包 `sdk/maven`。元数据和 `lasSsoPomOnly=true` 均编译公开 SDK 接口、验证应用/探针依赖图，采用 Gradle 生成锁。本次未构建/发布 SSO；托管凭据/配置归 D6，缺输入失败，不使用随机 JAR 或隐式 Maven Local。

D1 明确组合链：PKCE、会话级 Token 刷新/登记、退出、CSRF、业务准入。ADR-0024 已确认初期单实例重启结束本地登录/近期证据，可选持久登录后置；可靠撤销/replay、持久观测及正确运行期索引仍须契约/适配。starter 默认不关闭 B1 或这些需求，SSO 一分钟观测独立于 AT freshness。

## 5. 前端与路径边界

Nuxt现A CSRF/logout/B近期密码POST reauth，Spring opt-in/V9/900秒已验，actual client/TLS/SSO待完，无browserOAuth/password/secret/指纹授权，logged-out BFF/signed-outSPA，[B](w04-password-evidence-contract.md)，归档不恢复。

建议新版业务/网关 `/api/v1/**`，starter 浏览器入口保留 `/api/auth/**`；`/oauth2/**`、`/login/oauth2/**`、`/logged-out` 和登记的 back-channel 路径按需转发 BFF。OIDC 协议响应/跳转不使用业务 JSON 包装。

V1 代理必须**保留路径**，不能全局套旧剥前缀规则。D1 实现时用明确 V1 配置并替换前端会话逻辑；只改原 `API_BASE_URL` 不能保留 `/api/v1` 或建立回调路由。SSO 登记前端公共源的精确回调/退出 URI，可信代理配置控制转发的 host/protocol，不能再暴露无保护的后端源绕过授权。

## 6. 旧工程与数据选择

旧 front-end/back-end 整目录保存到 backup，包括本地忽略文件，不再从旧路径运行；新基础独立数据源/卷/回环端口/Cookie，不运行旧远程默认。

已确认：旧 LimboAuth 密码/会话/UUID 映射不构成新绑定；存档不自动清理/搬运。旧 LASLOG 用户名、本地 UUID、权限数组、白名单数组也不能机械转换为已验证 SSO 主体关系。

**已确认：**用户说明目前没有旧 LASLOG 业务数据，V1 从新数据开始，通过 SSO/邀请/显式授予建立关系，不做旧用户/密码/会话/权限/白名单/内容/历史导入。源码归档保留，不删除；不涉及清理游戏存档、SSO 或代理部署。

## 7. D0 完成条件

- 新建/归档和无迁移在 ADR-0022 已确认，Java/Boot/Gradle/PostgreSQL 基础已实现。
- 评审[公共 API 提案](common-api-contract.md)和[隔离环境方案](d0-development-environment.md)，包含数值范围、并发、重放和路径。
- 明确本地及 CI starter 交付方式，发布配置另属代码工作。
- 空壳有隔离输入、schema 迁移、默认拒绝测试，构建/真实 PostgreSQL 验证见项目 README；尚不提供登录、入站或网关业务。
- ADR-0023 已确定不要求 MFA；密码新鲜度接入、账号联动、网关重试、各域数据仍按 D1–D3 完成，基础不会自动实现。
