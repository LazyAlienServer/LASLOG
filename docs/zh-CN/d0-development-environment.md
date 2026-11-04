# D0 隔离开发环境——提案

- 日期：2026-10-01
- 状态：foundation/Nuxt/A–B密码证据本地已验，actual client/HTTPS/SSO/入站门槛待完
- 依据：[工程提案](d0-engineering-baseline.md)
- 英文源文档：[Development Environment](../d0-development-environment.md)

## 服务边界与候选地址

| 服务 | 开发地址建议 | 隔离 |
| --- | --- | --- |
| SSO | `http://127.0.0.1:9000` | 独立现有应用；数据库仍 `127.0.0.1:54329/las_sso` |
| 用户部署测试SSO | `https://lasso.ruomeng.tech` | 2026-10-11只读验证公开Discovery；独立client/部署版本及精确LASLOG origin/callback/back-channel待定 |
| LASLOG V1 后端 | `http://127.0.0.1:8090` | 基础已实现，BFF/业务待接，独立数据源 |
| Nuxt 公共开发源 | `http://127.0.0.1:3000` | 同源转发新版 API/OIDC，保留路径 |
| LASLOG PostgreSQL | `127.0.0.1:54330/laslog` | 独立 18.4 Compose 已提供，本地绑定、角色/卷分离 |
| 附件 | 独立开发卷 | 不在前端 public 或游戏存档目录 |
| 插件测试 | 随机本地 HTTP 端口 | 现有测试不依赖在线代理或远程白名单 |

8090/54330基础配置，3000为Nuxt本地UI/传输；用户后置SSO origin，HTTP非Secure Cookie/OIDC验收。8081/8082归档，8088不改，一致hostname/HTTP限回环，[W03](w03-frontend-foundation-contract.md)22单元＋9浏览器/HTTP/静态证据。

测试SSO公布Code/refresh、S256、RS256及撤销，精确issuer无尾`/`，scope只公布`openid`；适合后续W04验收，不代替独立登记或成为默认endpoint。Back-channel测试需远端服务器可达LASLOG HTTPS接收地址，不能调用工作站`127.0.0.1:8090`，见[SSO-05交接](sso-integration-handoff.md#用户部署测试sso2026-10-11)。当前worker测试用loopback HTTP/PG，未执行真实远端撤销。

## 配置要求

W05-A须optional onboarding gate＋matchingissuer service-access，local271/237PG/frontend30+22为fixture，无生产adminseed；普通/defaults探针。[基础契约](w05-entry-invitation-contract.md)，下一host bootstrap恢复。

B V9/login900秒/POST reauth/GET own243/211PG前端27+17，同外部default-off/no newsecret。actualpassword页/client/TLS待完，[B](w04-password-evidence-contract.md)，下文A历史。

W04-A -PlasSsoBffRuntime=true独立-bff.jar/gradle-bff.lockfile，runtime仍false、完整外参/Secure hostCookie/具体W02必需。config/bff.yml.example仅名，受控外部copy由Spring额外配置提供，不套不Secure local。logged-out BFF state/signed-out SPA。[W04](w04-bff-runtime-contract.md)214后端/182PG及前端24+13，非browserTLS/部署SSO。

- 基础已有 local 数据源、隔离测试配置，非本地数据库参数必须提供；D1 再加公共源、issuer/client 凭据和会话安全输入。不回退归档远程地址或 SSO 样例密钥。
- LASLOG 使用独立数据库角色/卷和附件；不查 SSO 表，不导入旧凭据，不与样例 BFF 共用客户端密钥，不迁移旧主机。
- 登记独立 V1 开发客户端：当前 local `laslog-bff` 是 8088 样例，8090/3000 未自动获准。公共回调建议 `http://127.0.0.1:3000/login/oauth2/code/las-sso`，退出 `http://127.0.0.1:3000/logged-out`，D1 登记精确 URI 及可达 back-channel。
- 新前端保留API/auth/中间授权/回调/back-channel，Nitro剥前缀由target补回/HTTP已验。归档参考，静态部署BFF先于SPA，无生产proxy嵌入。
- 新旧 Cookie 名称/范围分离，只信任已知代理转发头；浏览器不能提交 issuer、已验证主体或管理角色代替 BFF 身份。

## 启动与后续集成顺序

1. 在 SSO 工程按 README 启动 Compose 和 local SSO；测试容器数据库不使用 Compose 数据库。
2. 在 back-end/laslog-server 启动独立 Compose 数据库，核对 54330/laslog。附件仍待实现，不宣称已有附件服务。
3. 启动 8090 基础并查 readiness，仅开放探针；D1 再加入已评审 BFF/安全/会话和可复现 starter，不默认开启登录。
4. front-end用兼容Node（已验24.15.0）/Yarn4.12.0，immutable/dev/lint/test/build，再Chromium/test:browser验UI/传输。client/HTTPS/CSRF/login/logout W03/W04，不猜SDK端点。
5. D1–D3 接口存在后才配置隔离网关真实登记连接与服务主体；不用伪造本地 ID 让模拟 ALLOW 看似真实。

现有 back-end/laslog-server 命令：`docker compose up -d`、`.\gradlew.bat bootRun --args="--spring.profiles.active=local"`、`.\gradlew.bat build --no-daemon --console=plain`、`.\gradlew.bat :test --tests "org.las.log.FoundationDatabaseIntegrationTest"`。构建/真实容器迁移/readiness 结果见 README；尚无浏览器登录接口或流程。

## 测试与构建边界

D1-A 本地验证不需要启动 SSO：HTTP/PostgreSQL fixture 验七字段查询、V3 epoch 屏障及真实 V2 升级。只在显式 `LASLOG_SSO_ACCESS_ENABLED`、issuer/query-base/client 配置后启用，默认 false 不建消费服务 Bean 或放行；重启保留 epoch/版本/屏障但重新查询。后端 47 项通过、零跳过；固定 `.20261007.1` 公开 SDK/哈希/对齐探针使用外部文件库，不构建/启动兄弟 SSO。真实 SSO/客户端/恢复/会话接线及主动轮询仍待完成。

- PostgreSQL Testcontainers 验证唯一、锁、凭证、版本/幂等和首次绑定竞争，不用 H2/Map 替代。无 Docker 可跑纯 JVM，但明确跳过数，数据验收需 Docker。
- BFF/starter 集成验证 PKCE、会话/退出及应用自有过滤链；重启后 Cookie 存在不证明授权客户端/新鲜度有效。
- 不继承旧远程测试配置，HTTP/会话/网关使用回环服务和隔离账号。
- 旧工具backup参考，新Nuxt命令见front-end/README，插件Java25仍LASVCPlugin，Java21非父构建。
- Gradle home/代理使用会话设置，不提交机器路径；CI 使用 Wrapper、Catalog/锁、固定制品，不靠缓存兄弟 JAR。

## 完成条件

Compose/profile/Wrapper/锁、迁移/安全/公共字段有真实 PostgreSQL 证据；源码/本地制品消费通过，未激活运行时。游标/幂等持久与生产制品仍待处理，D1 完成身份/会话/密码新鲜度，D3 网关；ADR-0023 已取消 V1 MFA，环境不决定生产拓扑、RPO/RTO 或凭证 TTL。
