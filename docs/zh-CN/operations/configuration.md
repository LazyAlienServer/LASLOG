# LASLOG 后端配置参考

适用于 [LASLOG `0.2.0-rc.1` 候选](../../releases/0.2.0-rc.1.md)。按[部署与运行手册](runbook.md)选择制品和拓扑；会话期限、登记及换代见[独立浏览器会话](independent-browser-sessions.md)，备份及重放见[恢复手册](recovery.md)。旧 LASLOG `0.1.0-rc.1` 不读取新版会话配置键，使用[旧版同标签模板](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.1/docs/releases/0.1.0-rc.1.md)。Velocity 插件使用自己的配置，不使用 SSO 凭据。

| 配置来源 | 如何使用 |
| --- | --- |
| LASDeploy 或 `deploy/website.py` | 填站点问卷；模板默认值见 [独立容器建站](independent-browser-sessions.md#准备-linux-新站)。生成的文件不要手改：网站读取当前发行 JAR 的 `laslog-site.yml`，网关开启时才另加载 `laslog-minecraft.yml`。导入这些文件本身不开启功能。 |
| `deploy/laslog.py init` | 主机 JAR 新装也可用实际交接生成配置，沿用同一站点运行参数，不使用容器问卷。只有全新站点可用。 |
| 手动外部 YAML | 按下文把随包 `config/` 的同版样例合并到外部配置，或用于核对旧站设置。样例不是省略配置时的默认值。 |

## 手动配置

1. 把所需样例的段合并到受保护的 `application.yml`（`0600`），不要直接拼接重复的 `laslog:` 或 `server:` 映射。填[业务库及作品卷](#业务数据库与私有存储)、[浏览器和资格](#浏览器入口与身份服务)、[入站](#平台入站与资格查询)、[独立台账](#删除台账与恢复开关)。按[身份登记](independent-browser-sessions.md#2-配置身份来源和会话撤销同步)填真实数据，保留三个独立账号；生产凭据不写入仓库、命令、日志或公开网页目录。新站为卷预分配并独立保全 UUID；升级沿用原设置和标记，不能生成新 UUID。开启头像读取和核对资料须按[人员资料与邀请权益](recovery.md#人员资料与邀请权益)单独验收。
2. 明确启用需要的功能；模板中的 `enabled: true` 不是应用默认。`${变量}` 无回退值，须填写实际值或由受保护的服务环境提供；`${变量:值}` 才有模板回退值。完整属性名由组前缀和字段名以 `.` 拼接；下表写明的应用默认仅在省略属性时使用，范围不是生产建议。先保持网关、活动统计等非必要功能关闭。
3. 本机 Nginx 用包内模板时保持后端只绑定 `127.0.0.1:8090`。只有可信本机反代能接触后端且反代覆盖外部转发头时，可将下列设置合并到 `server:`，与托管配置一致。不同拓扑不能照搬。启动时用 `SPRING_CONFIG_ADDITIONAL_LOCATION` 或运行手册的 JAR 参数指向外置文件。

   ```yaml
   server:
     address: 127.0.0.1
     port: 8090
     forward-headers-strategy: native
     tomcat:
       remoteip:
         internal-proxies: '127[.]0[.]0[.]1'
         protocol-header: X-Forwarded-Proto
   ```

4. 主机工具另存 `host-tool.yml`，使用与网站相同的业务库和令牌密钥，启用资格查询，保持会话保管关闭。只启动匹配的主机工具，不用网站 JAR 代替。

## 业务数据库与私有存储

见[随包应用默认配置](../../../back-end/laslog-server/laslog-core/src/main/resources/application.yml)。

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `spring.datasource.url`、`spring.datasource.username`、`spring.datasource.password` | 应用和主机工具都需要。分别为 PostgreSQL 业务库 JDBC 地址、账号和口令；无默认，随包配置从 `LASLOG_DB_URL`、`LASLOG_DB_USER`、`LASLOG_DB_PASSWORD` 读取。JDBC 形式如 `jdbc:postgresql://db.example.com:5432/laslog`。 |
| `spring.flyway.enabled`、`spring.flyway.locations` | 应用默认运行 `classpath:db/migration` 下的业务库迁移；主机工具不迁移。不要把身份服务或独立删除台账迁移接到这里。 |
| `server.address`、`server.port` | Web 应用监听地址和端口；随包默认 `127.0.0.1`、`8090` 可经 `LASLOG_BIND_ADDRESS`、`LASLOG_PORT` 改写，但托管外部配置显式固定回环和端口。不是对外的浏览器来源。 |
| `laslog.work.storage.root`、`laslog.work.storage.id` | 开放平台业务需要。分别为已存在的绝对私有目录和与卷标记、业务库一致的 UUID，从 `LASLOG_WORK_STORAGE_ROOT`、`LASLOG_WORK_STORAGE_ID` 读取；默认均未设置。不使用源码、静态输出或构建目录，且只允许一个写入者。 |

## 浏览器入口与身份服务

使用 [SSO 外部配置模板 `bff.yml.example`](../../../back-end/laslog-server/config/bff.yml.example)。浏览器登录由应用内的 BFF 处理。`laslog.sso.enabled=true` 会同时启动独立浏览器会话和会话撤销同步；还须显式启用安全状态、后通道退出与已知令牌撤销作业。

### 登录期限

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `laslog.sso.session.idle-timeout` | 可省略。两次有效浏览器认证访问之间允许的空闲时间。省略属性默认 `2h`；模板读取 `LASLOG_SSO_SESSION_IDLE_TIMEOUT`，未设置该变量时用 `P14D`。 |
| `laslog.sso.session.absolute-timeout` | 可省略。一次登录的最终时限，活动不会使它延后。省略属性默认 `24h`；模板读取 `LASLOG_SSO_SESSION_ABSOLUTE_TIMEOUT`，未设置该变量时用 `P30D`。 |

保留模板且不设变量时用模板值，不是应用省略属性时的默认期限。放行前先确认[身份服务对该客户端的保留期限](independent-browser-sessions.md#3-先确认-op-能覆盖期限再放行新登录)足够。LASLOG 不提供可选的 SDK 会话模式。

### 浏览器入口与跳转

前缀 `laslog.sso`。

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `enabled` | 是否开放浏览器登录；默认 `false`，随包配置可由 `LASLOG_SSO_ENABLED` 覆盖，外部浏览器模板为 `true`。 |
| `public-origin` | 开启时必填。浏览器唯一 HTTPS 来源，无路径、尾部 `/`、查询或片段，如 `https://log.example.com`；用于登录回调、退出回调和 Minecraft 确认链接。模板读取 `LASLOG_SSO_PUBLIC_ORIGIN`。 |
| `issuer` | 开启时必填。经登记的确切 HTTPS SSO 签发方，不带尾部 `/`；撤销同步直接使用此值，平台入站的资格查询也须与之精确匹配。 |
| `client-id`、`client-secret` | 开启时必填。前者是浏览器 BFF 登记的客户端标识（非秘密），后者是仅由服务端保管的 OAuth 口令。用专用第一方机密客户端登记和 `client_secret_basic`。 |
| `authorization-uri`、`token-uri`、`jwk-set-uri` | 开启时必填。分别用于引导登录、交换授权码、取验签公钥。按登记填写，同发行方 HTTPS 来源。 |
| `end-session-uri`、`revocation-uri` | 开启时必填。分别为身份服务退出入口和已知令牌撤销入口，同发行方 HTTPS 来源。 |
| `scopes` | 开启时必填。必须含 `openid`，只可另含 `profile`；登记使用 `openid,profile`。 |
| `http-timeout` | 开启时必填。授权码 HTTP 超时，`100ms`–`30s`。 |
| `logout-state-ttl` | 开启时必填。退出回调状态有效期，`1s`–`5m`。 |
| `worker-interval`、`worker-batch` | 开启时必填。后台维护运行间隔 `1s`–`5m`，每批处理上限 `1`–`100`；具体任务可使用更低上限。 |
| `default-return-uri`、`logout-success-uri`、`auth-failure-uri` | 可选。分别用于登录后的默认落点、退出成功、认证失败；前两项默认 `/workspace`、`/signed-out`，失败落点默认未设（直接返回 JSON 错误）。只能使用应用允许的本地页面路径，不填完整 URL 或保留接口路径。 |

浏览器模板的 `server.forward-headers-strategy` 与随包默认均为 `none`，不会自动信任转发头。若在外部终止 TLS，另行审查反代信任边界，不接受公网请求自报的转发信息。`server.servlet.session.cookie` 下的 `name`、`path`、`http-only`、`secure`、`same-site` 用于会话 Cookie；模板与随包默认均为 `__Host-laslog_session`、`/`、`true`、`true`、`lax`，部署保持这些值。

### 安全状态、退出与令牌撤销

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `laslog.sso.security-state.enabled` | BFF 必须为 `true`，应用默认 `false`；独立主机工具模板为 `false`，不启动会话保管。 |
| `laslog.sso.security-state.active-key-id`、`laslog.sso.security-state.token-keys` | BFF 和主机工具必填。前者选定当前密钥 ID，须存在于后者的映射；`token-keys.current` 是样例条目，每个值为 Base64 编码的 32 字节密钥。两端配置相同的当前及仍需保留的旧密钥。模板分别用 `LASLOG_SSO_SECURITY_STATE_ACTIVE_KEY_ID` 与 `LASLOG_SSO_SECURITY_STATE_CURRENT_KEY`。 |
| `laslog.sso.backchannel.enabled`、`laslog.sso.backchannel.replay-retention` | BFF 必须显式启用后通道退出，缺省不启用；防重放回执保留时长必填，至少 `3m`。 |
| `laslog.sso.revocation.enabled`、`laslog.sso.revocation.timeout`、`laslog.sso.revocation.lease` | BFF 必须显式启用已知 OAuth 令牌的撤销作业，缺省不启用。启用时必填请求超时 `100ms`–`30s`（模板变量 `LASLOG_SSO_REVOCATION_HTTP_TIMEOUT`）、作业租约 `1s`–`5m`，且租约须大于超时加 `1s`。这不是会话撤销同步超时。 |
| `laslog.sso.revocation.max-attempts`、`laslog.sso.revocation.backoff`、`laslog.sso.revocation.max-backoff` | 启用时必填。每项尝试上限 `1`–`100`；重试退避须为正且不大于退避上限。 |
| `laslog.sso.revocation.receipt-retention`、`laslog.sso.revocation.failed-secret-retention`、`laslog.sso.revocation.cleanup-batch` | 启用时必填。分别为回执保留时长（正值）、失败后保留秘密的时长（可为零，不超过回执保留期）和每批清理上限 `1`–`1000`。 |

### 会话撤销同步

前缀 `laslog.sso.revocation-sync`。同步随 `laslog.sso.enabled` 启用，从 `laslog.sso.issuer` 和浏览器的 `laslog.sso.client-id` 取得发行方与受众；不要在同步段另设 `enabled`、`issuer` 或 `recipient`。专用机器身份由身份服务登记方提供，不能复用浏览器、资格查询或网关凭据。

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `client-id`、`client-secret` | 浏览器登录开启时必填。接收撤销事件的专用机器账号与口令，模板读取 `LASLOG_SSO_REVOCATION_SYNC_CLIENT_ID`、`LASLOG_SSO_REVOCATION_SYNC_CLIENT_SECRET`。 |
| `security-epoch` | 浏览器登录开启时必填。经独立核验的起始代次，模板读取 `LASLOG_SSO_REVOCATION_SYNC_SECURITY_EPOCH`；不能猜测，也不能靠改这一项采用新代次。 |
| `timeout`、`poll-interval` | 可选。请求超时默认 `3s`（`100ms`–`10s`），轮询间隔默认 `15s`（`1s`–`5m`）。模板分别用 `LASLOG_SSO_REVOCATION_SYNC_TIMEOUT`、`LASLOG_SSO_REVOCATION_SYNC_POLL_INTERVAL`。 |
| `page-size`、`pages-per-poll` | 可选。每页条数默认 `64`（`1`–`200`），每轮最多读取 `4` 页（`1`–`8`）。模板分别用 `LASLOG_SSO_REVOCATION_SYNC_PAGE_SIZE`、`LASLOG_SSO_REVOCATION_SYNC_PAGES_PER_POLL`。 |

## 平台入站、资格与到期处理

### 平台入站与资格查询

`laslog.onboarding.enabled` 默认 `false`。设为 `true` 才开放平台入站和受其保护的业务功能，需要已启用的 BFF、同发行方的资格查询、独立删除台账及私有存储。资格查询也用于主机工具和 Minecraft 直接准入。使用[浏览器入口模板](../../../back-end/laslog-server/config/bff.yml.example)或[主机工具模板](../../../back-end/laslog-server/config/host-tool.yml.example)内的 `laslog.sso.access` 段。资格查询的 `issuer` 是独立设置，开启平台入站时须和浏览器 `issuer` 一致。

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `laslog.sso.access.enabled` | 默认 `false`，需要查询时设为 `true`；主机工具模板已启用。 |
| `laslog.sso.access.issuer` | 开启查询时必填。被查询账号的发行方；两份模板都用 `LASLOG_SSO_ISSUER`，浏览器模板也用它填 `laslog.sso.issuer`。 |
| `laslog.sso.access.query-base-uri` | 开启查询时必填。身份服务查询根地址，应用自行拼接 `service-access` 路径；填获准的 HTTPS 地址。校验仅为回环允许 HTTP，不用于正式部署。 |
| `laslog.sso.access.client-id`、`laslog.sso.access.client-secret` | 开启查询时必填。身份服务专用查询客户端的 Basic 账号和口令，不是浏览器 OAuth 或撤销同步凭据。 |
| `laslog.sso.access.timeout` | 查询超时，允许 `100ms`–`10s`；未覆盖属性时默认 `PT2S`。加载模板且保留 `${LASLOG_SSO_ACCESS_TIMEOUT}` 时须提供该变量。 |

### 后台资格对账

前缀 `laslog.sso.reconciliation`，在[浏览器入口模板](../../../back-end/laslog-server/config/bff.yml.example)中。`enabled` 默认 `false`；设为 `true` 需已开启 BFF、平台入站及同发行方资格查询。其余参数启用后必须明确填写，无隐含生产值。预算由应用校验，不代表已实测容量；详见[资格对账规则](../../../specs/zh-CN/web-security/sso-reconciliation-contract.md)。

| 参数 | 用途和约束 |
| --- | --- |
| `max-active`、`max-known` | 活跃与已知主体的预算基数，当前必须分别填 `100`、`1000`。 |
| `active-interval`、`inactive-interval`、`tick-interval` | 活跃、非活跃主体的对账间隔分别至少 `1s`、`1h`；调度间隔 `100ms`–`5s`。合成总预算分别不得超过 `60s`、`24h`。 |
| `active-workers`、`inactive-workers` | 两类后台工作并发分别为 `1`–`32` 和 `1`–`4`。 |
| `active-queries-per-second`、`inactive-queries-per-second`、`foreground-queries-per-second` | 分别限制活跃、非活跃和前台查询速率，每项 `1`–`100` 次/秒。 |
| `max-query-concurrency` | 查询总并发上限，须大于两类后台并发之和以给前台留余量，最多 `64`。 |
| `application-reserve`、`margin` | 分别为每次查询预留的应用开销（`1ms`–`10s`）与整轮额外预算（正值）。 |
| `lease`、`backoff`、`max-backoff` | 任务租约须大于查询超时、应用预留和调度间隔之和且最多 `1m`；初始退避至少为调度间隔，最大退避不小于初始退避且最多 `1m`。 |

### 权益与访客到期

[到期任务模板](../../../back-end/laslog-server/config/access-expiry.yml.example)只覆盖已启用平台入站时的两项任务，不启用新功能，也不是处理时效承诺。各项可独立省略。

| 参数 | 用途及默认值 |
| --- | --- |
| `laslog.access-expiry.entitlement.interval`、`laslog.access-expiry.visitor.interval` | 分别为白名单权益、访客分配的到期任务间隔；各为 `100ms`–`5m`，分别默认沿用 `laslog.sso.worker-interval`。 |
| `laslog.access-expiry.entitlement.batch`、`laslog.access-expiry.visitor.batch` | 两项任务各自每批处理上限 `1`–`100`，分别默认沿用 `laslog.sso.worker-batch`（最多 `100`）。 |

## 独立删除台账与主机工具

### 删除台账与恢复开关

[独立台账模板](../../../back-end/laslog-server/config/server-deletion.yml.example)中的台账字段在开启平台入站时全部必填，无默认值。台账与业务库分开保全、不能一起回档。空白库按[运行手册](runbook.md)安装；已有台账的权限、备份和失败处理见[备份和恢复](recovery.md)。

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `laslog.server-deletion.enabled` | 缺省不启用；平台入站要求显式设为 `true` 并成功重放台账，不能关闭它来放行业务。 |
| `laslog.server-deletion.ledger.id`、`laslog.server-deletion.ledger.url` | 分别为已建台账的 UUID 和独立数据库的 JDBC 地址。 |
| `laslog.server-deletion.ledger.username`、`laslog.server-deletion.ledger.password` | 独立台账最小权限连接账号和口令，不使用业务库账号。 |
| `laslog.server-deletion.ledger.timeout-seconds` | 台账连接及操作的有限超时，`1`–`30` 整秒。 |
| `laslog.onboarding.restored-backup` | 默认 `false`；从业务备份恢复时设为 `true`，重放后关闭无法证实有效的待激活邀请并清除临时同意，不用于普通重启。 |
| `laslog.profile.avatar.reverify` | 默认 `false`。启用平台业务后自动维护头像；恢复已完成迁移的业务库时设 `true` 重新核图，验收后移除。旧版 `0.1.0-rc.3` 仍需单独启用任务，见[人员资料与邀请权益](recovery.md#人员资料与邀请权益)。 |

### 首位管理员与受限恢复工具

单独使用非 Web 主机工具和[主机工具模板](../../../back-end/laslog-server/config/host-tool.yml.example)，不加载浏览器模板。工具不迁移、不启动会话保管；它连接已迁移的目标业务库，并检查 V11 已应用。操作流程见[首位管理员与受限恢复](runbook.md#首位管理员与受限恢复)。

| 参数或外部前置 | 要求和用途 |
| --- | --- |
| `laslog.host-tool.enabled` | 默认 `false`，仅主机工具配置显式设 `true`。另需 `laslog.sso.access.enabled=true` 及其查询设置；`laslog.sso.security-state.enabled=false`，但仍需与 BFF 相同的 `active-key-id` 和 `token-keys`。 |
| `LASLOG_HOST_AUDIT_PATH` | Linux 必填环境变量，无默认。使用预配的规范绝对路径（仅字母、数字、点、下划线、连字符、斜杠），如 `/var/log/laslog/recovery.log`。root 所有、单链接、无额外 ACL 的常规文件，仅追加（`chattr +a`），权限为 root 的 `0600` 或 `root:laslog-recovery` 的 `0660`。所有父目录须 root 所有、不可被组或其他用户写入且无符号链接。需要支持仅追加的文件系统、procfs 及主机原生审计工具；不可写、不可读回或历史不完整就停止，不以普通文件替代。 |
| `LASLOG-Recovery` | Windows 须预配受保护的同名事件日志，不是配置键。工具按实际操作系统选用适配器，不用构建开关或 profile。完整前置见[主机审计要求](../../../specs/zh-CN/platform/host-recovery-contract.md#4-主机工具与双审计)。 |

`deploy/laslog.py host` 不传递任意外部模板变量。若选择由授权主机工具的专用环境提供变量，从解压根目录直接调用同批主机工具（使用运行手册设置的 `$HOST_SITE` 和 `LASLOG_HOST_AUDIT_PATH`）：

```bash
export SPRING_CONFIG_ADDITIONAL_LOCATION="file:$HOST_SITE/host-tool.yml"
java -jar backend/laslog-server-0.2.0-rc.1-host-tool.jar issue BOOTSTRAP
# 后续操作需引用而非领取秘密，例如：
# java -jar backend/laslog-server-0.2.0-rc.1-host-tool.jar confirm "$claim_id"
```

已有站点只在满足受限恢复条件后使用 `issue RECOVERY`，不能执行 `issue BOOTSTRAP`。不得为便于运行而复制或打印整个服务环境。

## Minecraft 网关与活动统计

这里只配置 LASLOG。网关对 Velocity 插件提供服务身份及准入等接口；浏览器管理需要 BFF 和平台入站。按[登记网关并绑定端点](../gateway/register-and-bind.md)核对插件版本、凭据交付与实际端点，不以打开后端开关替代登记。

### 网关身份与登录

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `laslog.gateway.enabled` | 网关服务入口，默认 `false`；[网关模板](../../../back-end/laslog-server/config/gateway.yml.example)为 `true`。 |
| `laslog.gateway.active-digest-key-id`、`laslog.gateway.digest-keys` | 开启网关时必填。用于签发和校验服务凭据摘要；当前 ID 须与映射键一致。模板条目是 `laslog.gateway.digest-keys.gateway-v1`，值为独立随机的 32 字节密钥经 Base64 编码，并非给插件的服务凭据。 |
| `laslog.gateway.development-loopback-http` | 默认 `false`，模板相同；仅显式开启的开发回环可用 HTTP，正常网关使用 HTTPS。 |

[网关登录模板](../../../back-end/laslog-server/config/gateway-login.yml.example)使用 `laslog.gateway.login` 前缀。`enabled` 默认为 `false`、模板为 `true`，需要已启用的网关服务身份；下列策略开启时必填（回环例外项除外），没有应用默认值。

| 参数 | 用途与约束 |
| --- | --- |
| `profile-base-uri` | 正版账号名称查询的 HTTPS 根路径，以 `/` 结尾；模板为 `https://api.minecraftservices.com/minecraft/profile/lookup/name/`。 |
| `profile-timeout`、`profile-validity` | 资料查询超时 `100ms`–`10s`，以及查询结果有效期（正值）。 |
| `attempt-validity`、`pending-connection-validity` | 登录尝试、待确认连接的有效期；均为正值，尝试期限不得超过资料结果有效期。 |
| `maximum-profile-concurrency`、`maximum-open-connections` | 分别限制资料查询并发（`1`–`64`）和每个网关的打开连接（`1`–`10000`）。 |
| `maintenance-interval`、`maintenance-batch` | 登录状态维护间隔 `100ms`–`1h`、每批处理上限 `1`–`100`。 |
| `development-loopback-profile-http` | 仅开发回环可用 HTTP 的例外开关；默认 `false`，模板相同。 |

### 浏览器确认与直接准入

- `laslog.gateway.binding.enabled`：默认 `false`。设为 `true` 需开启网关登录与服务身份，并设置 `laslog.sso.public-origin`；浏览器确认还需 BFF 和平台入站。确认链接不另配后端来源，插件 `confirmation-origin` 仍须与该 HTTPS 来源一致。
- `laslog.gateway.binding.active-digest-key-id`、`laslog.gateway.binding.digest-keys`：绑定启用时必填。确认挑战的摘要密钥映射使用独立 Base64 32 字节密钥，当前 ID 须在映射中，例如 ID `binding-v1` 对应 `digest-keys.binding-v1`。
- `laslog.gateway.binding.minimum-replacement-interval`、`laslog.gateway.binding.maximum-challenges-per-connection`：绑定启用时必填，分别限制替换挑战的最短间隔（至少 `1ms`）和每个连接的挑战次数（`1`–`100`）。无默认值，例如 `1s`、`10` 仅示意格式。

[直接准入模板](../../../back-end/laslog-server/config/gateway-admission.yml.example)使用 `laslog.gateway.admission` 前缀。`enabled` 默认 `false`；开启需网关身份、登录、绑定和当前 SSO 资格查询，并按已存确认及所选端点判定。`decision-validity`（准入判定有效期，`1ms`–`1m`）和 `maximum-operations-per-connection`（每连接准入操作上限，`1`–`10000`）启用时必填，无默认值。

### 游戏处置与限定范围断开

见[执行模板](../../../back-end/laslog-server/config/gateway-execution.yml.example)。下列执行参数以前缀 `laslog.gateway.execution` 配置。`enabled` 默认 `false`；启用执行接口须有网关服务身份，配套运行需要网关登录、带 `executionVersion` 的准入以及能执行并回报的插件。

| 参数 | 启用后必填，无默认值 |
| --- | --- |
| `maximum-wait`、`check-interval` | 命令长轮询的最长等待时间 `1ms`–`20s`，以及查询待执行命令的间隔（至少 `1ms` 且不超过最长等待）。 |
| `maximum-concurrent-polls`、`maximum-batch` | 并发轮询上限 `1`–`64`，每次返回命令上限 `1`–`100`。 |

`laslog.gateway.scoped-end.enabled` 是独立的限定范围 END 开关，默认 `false`，不由 `execution.enabled` 开启。需要 BFF、平台入站、资格查询、网关服务身份与登录，以及匹配的原生提供方和插件端独立启用（`LASLOG_SCOPED_END_ENABLED=true`）。仅用于获准且匹配的原生环境，**不用于官方 Velocity 拓扑**；不支持时不能用全局 END 替代。

### 可选网络来源记录

见[网络来源模板](../../../back-end/laslog-server/config/minecraft-source.yml.example)，前缀 `laslog.gateway.source`。只用于来源证据，不用于身份认证或准入。官方 Velocity 拓扑保持关闭。

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `enabled` | 默认 `false`，模板也关闭。开启需 BFF、平台入站、资格查询、网关服务身份与登录，以及能够证明来源的匹配提供方。 |
| `active-key-id`、`keys` | 开启时必填，用于保护来源记录的独立密钥。当前 ID 须匹配映射，`keys.current` 是模板条目，值为 Base64 编码的 32 字节密钥。 |
| `authorities` | 开启时必填；模板 `{}` 不可用于开启。以确切网关 UUID 为键，每项配置 `authority-id`（批准的非秘密来源标识）、`provenance`（`DIRECT` 或 `TRUSTED_PROXY`）、`socket-peers`（直连留空列表；可信代理必填确切的数字 IP 对端列表，不用网段）。 |

模板末尾的 `LASLOG_SOURCE_PROVENANCE`、`LASLOG_SOURCE_AUTHORITY`、`LASLOG_SOURCE_PROXY_PEERS` 属于匹配提供方，分别声明来源模式、同一来源标识和代理对端；不是 LASLOG YAML 属性。未配置或无法证明来源时不应上报，不改变准入结果。

### 可选活动统计

这些设置在[随包应用配置](../../../back-end/laslog-server/laslog-core/src/main/resources/application.yml)中，无额外模板。开启与停用步骤见[运行手册](runbook.md#启用-minecraft-活动统计)。

| 参数 | 何时需要、用途及默认值 |
| --- | --- |
| `laslog.activity.enabled` | 默认 `false`（`LASLOG_ACTIVITY_ENABLED`）。采集仅在网关身份、登录、绑定和直接准入均开启时启用；页面另外需要 BFF、平台入站与当前业务权限。 |
| `laslog.activity.heartbeat-seconds` | 可选，插件使用后端给出的心跳间隔；默认 `60`，允许 `30`–`60` 整秒（`LASLOG_ACTIVITY_HEARTBEAT_SECONDS`）。 |
| `laslog.activity.sample-minutes` | 可选，历史采样的时间桶宽度；默认 `5`，允许 `1`、`5`、`10`、`15` 分钟（`LASLOG_ACTIVITY_SAMPLE_MINUTES`）。调整后重启，历史不重算。 |
