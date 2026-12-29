# 独立浏览器会话：部署与恢复

[English](../../operations/independent-browser-sessions.md) · [0.2.0-rc.2 候选指南](../../releases/0.2.0-rc.2.md) · [运行手册](runbook.md) · [会话与权限规则](../../../specs/zh-CN/web-security/independent-browser-session-contract.md) · [旧版 0.1.0-rc.1 配置迁移](#从-rc1-迁移-sso-配置)

**设置 `laslog.sso.enabled=true` 即启用独立浏览器会话和会话撤销同步。** 不配置 SDK 会话模式。有效登录在身份服务短暂失联时仍可办理普通业务。新登录、近期密码验证，以及要求当前 SSO 资格的治理和游戏操作仍各有前提。

先区分三件事：登录页默认勾选保持登录，用户可取消；这只影响 Cookie 的持久化；LASLOG 进程重启一定结束上一代登录，但无需换代；只有身份服务（OP）恢复导致撤销同步的安全代次失效时，才考虑离线轮换 `epoch`。

## 准备 Linux 新站

本节使用**包内托管容器工具，不用 LASDeploy**。须有同批完整 ZIP、镜像归档和镜像 ID，按[候选指南](../../releases/0.2.0-rc.2.md)核验；缺少配套镜像改用[主机 JAR](runbook.md#独立新装)。以非 root 部署账号把 ZIP 解压到 `<新根目录>/release`。新根目录须由部署账号持有、权限为 `0700`，且此时只含 `release`。先准备[数据库和路径](runbook.md#1-核验制品准备数据库和登录登记)。旧版包使用其同版说明。

按 `release/deploy/configure.toml` 在安装根目录外保存 `0600` 的 JSON 答案文件（下例 `/srv/las-private/inputs/website-answers.json`）。两域名不带协议、端口或路径。只引用私有文件，不把凭据写到答案文件中。示例中替换域名、路径、UUID 和所有者：

```json
{
  "issuer": "sso.laslog.test",
  "domain": "community.laslog.test",
  "handoff": "/srv/las-private/inputs/laslog-sso.json",
  "service_file": "/srv/las-private/inputs/pg_service.conf",
  "psql": "/usr/lib/postgresql/18/bin/psql",
  "ledger_id": "12345678-1234-4234-8234-123456789abc",
  "ledger_owner": "laslog_ledger_owner",
  "storage": "/srv/las-private/works",
  "web_root": "/srv/las-public/laslog-0.2.0-rc.2",
  "tls_cert": "/srv/las-private/tls/fullchain.pem",
  "tls_key": "/srv/las-private/tls/privkey.pem"
}
```

`ledger_owner` 仅供全新空台账；已安装的台账省略。站点标识 `site` 默认 `las`，用于 Compose 项目名；`idle_days`／`absolute_days` 默认 `14`／`30`，须与交接值一致。`minecraft.enabled` 和依赖它的 `minecraft.activity` 默认 `false`；需要时填原生布尔值，数字用原生整数。仅启用网关时可填 `minecraft.waiting_server`，省略则使用 Limbo（另需配套插件）。

在已核验的下载目录设置绝对路径（若换终端，保留这些变量），然后进入安装根目录：

```bash
set -euo pipefail
IMAGE_ARCHIVE="$PWD/laslog-0.2.0-rc.2.tar.gz"
IMAGE_ID=$(cat laslog-0.2.0-rc.2.image-id)
IMAGE_SHA256=$(sha256sum "$IMAGE_ARCHIVE" | cut -d' ' -f1)
ANSWERS_JSON=/srv/las-private/inputs/website-answers.json
cd /srv/las-private/laslog-0.2.0-rc.2
website=(python3 -E -s -B "$PWD/release/deploy/website.py")
image_args=(--image-id "$IMAGE_ID" --image-sha256 "$IMAGE_SHA256")
"${website[@]}" check --image "$IMAGE_ARCHIVE" "${image_args[@]}" < "$ANSWERS_JSON"
"${website[@]}" prepare --image "$IMAGE_ARCHIVE" "${image_args[@]}" < "$ANSWERS_JSON"
```

`check` 不写配置；`prepare` 生成本机操作入口。两者都不连接数据库、不导入镜像、不发布网页或启动服务。生成后按[托管容器的安装顺序](runbook.md#托管容器)处理台账、配置、备份和启动。托管启动需要 Linux 非 root 部署账号、有权访问本机 Docker 套接字，且守护进程不重映射 UID/GID。启动后在同一终端运行 `"${website[@]}" doctor "${image_args[@]}"`，不传输入文件或 `--image`。再按运行手册核对 HTTPS、登录、退出和撤销。

### 可选：只为新站预配空数据库

已有 PostgreSQL 18.4 主库、且已获准新建独立数据库角色时，可选用随包预配命令；也可继续[手动建库](recovery.md#显式新装)。预配只建立两个空库和四个新角色；不安装台账表、不启动应用。**已有站点、升级、回档及恢复不得使用。**

操作员预先独立核实两个集群的 `system_identifier`、数字回环端点和管理目标库。单集群用相同字面主机和端口、同一个集群 ID；双集群用不同端点和独立集群 ID。同 ID 的不同端点可能是克隆，不会自动当成同一集群。在解压目录和网站安装根之外提供 `0600` 的管理 service 文件，**仅有** `[laslog_business_provision]`、`[laslog_ledger_provision]` 两段，每段仅 `host`、`port`、`dbname`（已有管理库）、`user`、`passfile`；各用一份精确匹配的外置 `0600` 口令文件。使用 PostgreSQL 18.4 原版 `psql` 和 SCRAM 认证。

管理登录须能读 `pg_control_system()` 并具备 `CREATEDB`、`CREATEROLE`，不要求超级用户；它持有本次新建数据库，使用 PostgreSQL 默认的创建者管理权限（不继承、不可切换到新角色）。自动化仅适用于管理连接不记录 SQL 文本、SQL 采样或调试树且无预加载观测钩子的环境。工具须能读取 PostgreSQL 受保护的日志设置（非超级用户仅在现有 `pg_read_all_settings` 权限可用时通过）。口令用 `psql` 原生密码命令，密码事务要求已有 `log_min_error_statement=panic` 或已获准仅为该事务设置它。工具不改全局配置、审计或授权；前提不具备时改走手工，不为使用工具而扩大权限或关闭日志。独立台账安装登录显式 `SET ROLE`，不继承 `NOLOGIN` 所有者；应用只用业务和台账运行登录。

目标集群只要有可连接的库向 `PUBLIC` 授予 `CONNECT`（包括 `postgres`、`template1` 的默认授权），自动预配就会拒绝。工具不改已有库、所有者或授权，不用登录规则代替权限核对；不满足时保留现有策略，改用手工。复核与交付会再次核对新身份未持有其他库，也不能连接其他可连接数据库。

从同批 ZIP 解压根定义实参：`PSQL` 是规范绝对路径，`ADMIN_SERVICE` 是上述私有文件，`DB_OUTPUT` 是尚不存在的外部持久目录（父目录归当前账号独占 `0700`；不能在 Git、发行包、安装根、公开根、作品卷或临时目录内），两项 `*_CLUSTER` 是独立保全的标识。

自动预配需要 Linux 原子不覆盖重命名。`plan` 只读检查系统能力，不创建文件；新建角色或数据库前，工具在实际持久文件系统上以和交付回执相同的机制发布首个私有进度文件。不支持时改走手工。

```bash
inputs=(--psql "$PSQL" --admin-service-file "$ADMIN_SERVICE" --output "$DB_OUTPUT")
targets=(--business-system-id "$BUSINESS_CLUSTER" --ledger-system-id "$LEDGER_CLUSTER")
python3 -B deploy/database/provision.py plan "${inputs[@]}" "${targets[@]}"
# 逐项核对输出的管理端点、库、角色、计划权限和持久位置后，另行明确确认：
python3 -B deploy/database/provision.py apply "${inputs[@]}" "${targets[@]}" --confirm create-new-site
```

可用 `plan --help` 和 `apply --help` 查看可选的新库名/角色名；两次保持一致。成功时用持久目录内私有 `provisioned.json` 的 `psql`、`service_file`、`ledger_id`、`ledger_owner` 填首次建站答案，仍须单独确认 `install-ledger --confirm clean-install`，Flyway 仍由首次应用启动执行。不要复制运维凭据或公开持久目录。

也可在真正的终端中调用 `wizard`。可直接提供同一个 `DB_OUTPUT`，省略 `--output` 时向导才询问。`RESULT` 填另一个当前账号独占 `0700` 目录下尚不存在的绝对文件路径；该目录也须支持 Linux 原子不覆盖重命名，与持久目录不得交叠。确认和校验不变；成功时向调用方单独交付同样的四个私有字段。

```bash
python3 -B deploy/database/provision.py wizard --result "$RESULT" --output "$DB_OUTPUT"
```

若中断或部分失败，保留私有目录和两库的实际状态，不重跑 `apply`、不删库、不改密码。下列 `review` 只读核对身份证据、已确认步骤并列出剩余步骤；同名冲突、对象残缺或未知提交不自动接管。确认状态与授权后，只将本次 `PROVISION_REVIEW=` 后的值赋给 `PROVISION_REVIEW`，用于本次续办：

```bash
python3 -B deploy/database/provision.py review "${inputs[@]}"
python3 -B deploy/database/provision.py resume "${inputs[@]}" --review "$PROVISION_REVIEW" --confirm resume-new-site
```

若数据库已完成、仅缺持久交接文件，`resume` 复核后只补交付，以 `0600` 原子发布，不覆盖已有文件。若向导未能返回单独回执、但持久回执已存在，保留它并使用其中四个字段手工交接。不能证明部分执行结果时保持隔离并人工核查；不要编辑进度记录让命令通过。

## 为现有网站准备升级候选

适用于已发布 `0.2.0-rc.1`（V105）或 `0.1.0-rc.4`（V88），且有配置描述、原托管设置未改动、原部署账号和同批目标镜像可用的站点。沿用上节 `/release` 布局与已核验的镜像参数，在新根目录准备。`--previous-root` 传含 `website.json`、已初始化的 `config/` 和 `release/` 的原安装根目录，不传其 `release/` 子目录。沿用原站绑定，不为升级修改会话期限、数据库、台账、作品卷或 Minecraft 设置。不满足托管前提则走[手工升级](runbook.md#升级已有站点)。

在外部 `0600` 答案文件中填写完整的非秘密输入。以下示例保留一个启用了网关、活动和专用等候服的非默认站点；把标识、域名、期限、路径和 UUID 换成原站值，只为 `web_root` 选择分离的新路径（父目录已存在）。不启用网关时省略其子项；使用 Limbo 时省略等候服。不要填 `ledger_owner`、`handoff`、`service_file` 或 `tls_key`。

<!-- laslog-migration-answers -->
```json
{
  "site": "community",
  "issuer": "sso.laslog.test",
  "domain": "community.laslog.test",
  "idle_days": 7,
  "absolute_days": 21,
  "minecraft.enabled": true,
  "minecraft.activity": true,
  "minecraft.waiting_server": "lobby",
  "psql": "/usr/lib/postgresql/18/bin/psql",
  "ledger_id": "12345678-1234-4234-8234-123456789abc",
  "storage": "/srv/las-private/works",
  "tls_cert": "/srv/las-private/tls/fullchain.pem",
  "web_root": "/srv/las-public/community-next"
}
```

```bash
"${website[@]}" migrate --previous-root /absolute/old-root --image "$IMAGE_ARCHIVE" "${image_args[@]}" < "$MIGRATION_ANSWERS_JSON"
```

迁移核对原设置及卷标识、保留密钥，只写入新根目录，不连数据库、不导入镜像、不发布网页或启动服务。配置格式 1/2 不是数据库或发行版本；仅原设定与交付一致时才可迁移。校验拒绝请审阅设置并走手动路径，不改写托管文件、不初始化台账。旧版 LASLOG `0.1.0-rc.1`、`0.1.0-rc.2` 没有配置描述，先按[已发布 0.1.0-rc.4 同版手册](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/zh-CN/operations/runbook.md#升级已有站点)升级至正式 V88。

不要对升级候选执行 `prepare-site` 或初始化台账。先隔离停写、备份配对业务库与私有卷，独立核验最新台账；按[候选升级路径](../../releases/0.2.0-rc.2.md#升级已有站点)检查已完成的正式 RC1 V105，不重复分段；正式 RC4 V88 则必须完成[离线四段](project-governance-impact.md#从-rc4-v88-离线分段升级)才启动。切换后用 `doctor` 核对健康容器的镜像、账号、配置挂载与作品卷，再验证公网 HTTPS、登录和撤销。保留准备好的根目录原位置。

## 部署闸门

### 1. 核对制品和数据库

- 核对 [0.2.0-rc.2 候选制品](../../releases/0.2.0-rc.2.md)；已有站点按来源版本选路径并保持停写，确认配对备份、业务历史及最新台账重放。LAS SSO 与包内 SDK 均保持 `0.1.0-rc.3`（身份服务库 V20）；不要使用身份服务或参考 BFF 的迁移。
- 只有从尚不支持独立浏览器会话的版本升级时，LASLOG V82 才初始化撤销同步进度。不可使用旧影子消费者的 ACK，也不可转换旧 Cookie。已有撤销同步须保留已提交进度。
- 同批切换前端和后端。开放前按[恢复手册](recovery.md#人员资料与邀请权益)核对独立台账重放、自动头像维护、人员功能及对账任务。

### 2. 配置身份来源和会话撤销同步

请 **LAS SSO `0.1.0-rc.3` 的管理员**在身份服务上登记三套专用身份，独立审批准入并读回实际记录。网站域名以下以 `community.example.org` 为例：

| 登记 | 应核对什么 |
| --- | --- |
| 网站登录（第一方机密 Web 客户端，`client_secret_basic`，`openid,profile`） | 登录回调 `https://community.example.org/login/oauth2/code/las-sso`；退出后回调 `https://community.example.org/logged-out`；要求会话标识的退出通知 `https://community.example.org/internal/oidc/backchannel-logout`。 |
| 资格查询 `service-access` | 专用查询身份、批准的 HTTPS 根地址、同一发行方。登录成功不代表社区资格有效。 |
| 会话撤销同步 | 专用机器身份与已核验的当前 `security-epoch`，登记受众是上方登录客户端 ID。不能复用任何其他口令。 |

使用 LASDeploy 时，请身份服务管理员选择「应用登记与接入文件」（分组菜单为「应用接入」），再选「用已安装的助手导出 LASLOG 私有交接」。按 [LASDeploy RC1 手册](https://github.com/LazyAlienServer/LASDeploy/blob/lasdeploy-v0.1.0-rc.1/README.md#a--身份服务)用实际登记结果生成 `laslog-sso.json`，以私有 `0600` 文件交给网站运维。不传签名私钥，不用计划文件或通用 OIDC 配置代替；独立安装可使用同样的交接或手动配置。先确认下节的会话期限与保留期相符。

手动配置见 [SSO 外部配置样例](../../../back-end/laslog-server/config/bff.yml.example)；须启用 `laslog.sso.enabled`、`laslog.sso.security-state.enabled`、`laslog.sso.backchannel.enabled` 和 `laslog.sso.revocation.enabled`。设置授权码请求超时；退出通知回执至少留 3 分钟，还必须配置已知令牌撤销作业。LASLOG 不持有供持续使用的访问／刷新令牌，也不发起刷新。

会话撤销同步随浏览器登录启用，自动使用 `laslog.sso.issuer` 作为发行方、`laslog.sso.client-id` 作为已登记受众。在 `laslog.sso.revocation-sync` 下填写登记方提供的专用 `client-id`、`client-secret` 和经核验的 `security-epoch`。不复用浏览器 OAuth 或 `service-access` 凭据，不猜代次。缺少或不匹配的必需配置会使应用拒绝启动。开放入口前，核实签名、JWKS 信任、宿主机 UTC、告警、独立恢复输入，以及撤销同步和非活跃账号对账的覆盖、积压和容量。

### 3. 先确认 OP 能覆盖期限，再放行新登录

| 情况 | 空闲期限 | 绝对期限 |
| --- | --- | --- |
| 省略期限 | 2 小时 | 24 小时 |
| 推荐显式值 | `P14D` | `P30D` |
| 另行评估保留、失联风险及容量后 | 单独配置 | 可选 `P90D` |

先核对 OP 对应受众的 `c2_recipients.max_session_absolute_days`（默认 14），再设置 LASLOG 的 `laslog.sso.session.idle-timeout` 和 `laslog.sso.session.absolute-timeout`。模板显式给出推荐值；省略属性才使用 SDK 的 2 小时／24 小时。不要转换旧 Cookie。

模板中的 `LASLOG_SSO_SESSION_IDLE_TIMEOUT` 和 `LASLOG_SSO_SESSION_ABSOLUTE_TIMEOUT` 可分别覆盖 `P14D` 与 `P30D`。使用 30 天绝对期限时，OP 不能仍只承诺 14 天。已签发登录不会因提高设置而自动延期。

初登 ID Token 的签名声明 `las_participation_retain_until` 必须覆盖所选绝对期限。只在历史 14 天契约允许的范围内兼容旧 OP 缺少声明。承诺不足或非法时拒绝登录，**不能在拒绝后靠延长配置补签原记录**。

- 参与记录在发码时固定，截止为原授权码到期时间加当时的受众天数再加一小时，签名时间向下取整到 UTC 秒。后续策略调整不改变旧记录。仍有不能核验声明的旧 SDK 时，不能调低该受众的历史下界。
- 无匹配登录的 BCL 屏障覆盖 90 天加一小时，不按当前策略缩短。撤销事件历史窗口另为 30 天。收到 ACK 或 OAuth 凭据过期都不是清理参与记录的依据。

### 4. 开放前验证

在隔离环境验证缺失／错配的撤销同步配置及`legacy` SDK 会话模式 都会拒绝启动，核对持久进度和明确 ACK（或已核验的一致零 HEAD）、重启、迟到回调、精确撤销、追赶及恢复。核对当前机器身份、游戏资格及发起登录内近期密码证明。配置记录只写两项生效期限及其来源，不导出秘密或整个生效环境。

完全失联时，远端已撤销但尚未送达的登录可能持续到剩余空闲时间用完；若一直有活动，最长到原绝对期限。更长的期限减少登录往返，也扩大这个窗口，不会延长近期密码证明或绕过业务授权。

## 从 RC1 迁移 SSO 配置

这里指旧版 LASLOG `0.1.0-rc.1`，不是 `0.2.0` 系列。先按[已发布 0.1.0-rc.4 的升级说明](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/releases/0.1.0-rc.4.md#已有站点)升至 V88。一起更新外置 YAML 和环境变量；新版不读取旧键。

| 0.1.0-rc.1 YAML | 新版 YAML |
| --- | --- |
| `laslog.bff.*` | `laslog.sso.*`（浏览器登录配置的字段名不变） |
| `las.sso.client.session-idle-lifetime`、`las.sso.client.session-absolute-lifetime` | `laslog.sso.session.idle-timeout`、`laslog.sso.session.absolute-timeout` |
| `laslog.formal-stream.*` | `laslog.sso.revocation-sync.*`：`machine-id` → `client-id`，`machine-secret` → `client-secret`，`baseline-epoch` → `security-epoch`；`timeout`、`poll-interval`、`page-size`、`pages-per-poll` 不改名。删除 `enabled`、`issuer`、`recipient`，在 `revocation-sync` 下设置这三项也会被拒绝。 |
| `laslog.sso-access.*`、`laslog.sso-reconciliation.*`、`laslog.sso-backchannel.*`、`laslog.sso-revocation.*`、`laslog.security-state.*` | 依次迁至 `laslog.sso.access.*`、`laslog.sso.reconciliation.*`、`laslog.sso.backchannel.*`、`laslog.sso.revocation.*`、`laslog.sso.security-state.*`，保留各自 `enabled` 开关。 |
| `las.sso.client.session-mode` | 整项删除，不提供 SDK 会话模式配置。 |

样例中的 `LASLOG_BFF_*` 改为 `LASLOG_SSO_*`，其中 `LASLOG_BFF_IDLE_LIFETIME`、`LASLOG_BFF_ABSOLUTE_LIFETIME` 分别改为 `LASLOG_SSO_SESSION_IDLE_TIMEOUT`、`LASLOG_SSO_SESSION_ABSOLUTE_TIMEOUT`。`LASLOG_FORMAL_STREAM_*` 改为 `LASLOG_SSO_REVOCATION_SYNC_*`，字段同上表。`LASLOG_BACKCHANNEL_*`、`LASLOG_REVOCATION_*`、`LASLOG_CUSTODY_*` 分别改为 `LASLOG_SSO_BACKCHANNEL_*`、`LASLOG_SSO_REVOCATION_*`、`LASLOG_SSO_SECURITY_STATE_*`。已有的 `LASLOG_SSO_*` 不改名。

沿用**同一已登记的发行方与受众**：保留 `laslog.sso.issuer` 和浏览器的 `laslog.sso.client-id`，撤销同步会自动匹配同一登记。保留已核验的代次和已提交的检查点。不要因配置改名而重新登记受众、重置游标或轮换代次。

## 恢复与回退

### 同一代次缺失历史

保留屏障，核对受众、代次、快照清单摘要、固定切点和完整分页。确认快照 ID 后，追赶后续连续记录并明确 ACK。确认基线不表示过去所有业务效果都已执行。该恢复尚在进行时不能轮换代次。

### OP 恢复后需要离线轮换

这不是普通重试、网页管理操作或单库恢复。每个已登记的依赖方（RP）受众都须在发行方恢复开放前分别处理。

1. **隔离。** 保持入口关闭。停止所有 LASLOG Web 实例、消费者、作业和直接写入者，阻止重连并断开其他目标库客户端。使用正常的隔离维护身份，不给应用提权。
2. **取得独立见证。** 核实精确发行方和受众、新旧代次、当前签名密钥、可信新 HEAD 下界及尾部、备份身份和新鲜度、对齐后的可信终态名单及独立删除抑制台账。拒绝退役密钥。两个回档系统吻合或 HEAD 为空都不能证明新鲜。
3. **保存审批证据。** 在仓库外保留审批记录、备份、新公钥 DER SubjectPublicKeyInfo、排序后的规范小写终态 UUID 名单及其 SHA-256。名单每行以 ASCII LF 结束，只有经过核实的空名单才使用空字节序列。
4. **核对旧状态。** V85 已应用且旧范围已封闭后，从隔离库读取原撤销同步和 `service-access` 资格屏障的代次、全部进度及抑制检查点，逐项比对独立评审结果。SQL 的 `legacy_*` 参数指资格屏障的历史命名，与浏览器登录模式无关。已有资格屏障代次必须仍匹配原撤销同步的代次；仅未使用的占位可传空值。不要先把资格对账到新代次。
5. **执行。** 在发行 ZIP 解压根目录使用[包内离线换代命令](recovery.md#解压包内的恢复入口)（源码维护另见[确切 SQL 参数](../../operations/independent-browser-sessions.md#offline-rotation-command)）。通过受保护的 PostgreSQL 服务配置提供维护凭据，不写入命令行。失败整笔回滚；结果未知先看当前状态与退役审计，禁止盲重试。
6. **追赶。** 提交会退役旧代次，结束该发行方的旧登录与证明，不清除删除、不复制旧游标。保持隔离，用已核验的新代次和密钥启动。新范围从零开始，验证连续页面，或验证新代次快照和连续后缀。确认安全效果已提交、当前 HEAD 已正向 ACK，或已验证一致的零 HEAD。见证只提供下界，不能跳过追赶。
7. **重开。** 独立核对删除抑制、业务资格、`service-access` 资格对账、游戏安全和旧登录拒绝。不得手改屏障标志，也不得单独回滚 OP 或 RP 数据库去撤销已经提交的安全效果或换代。

### 暂停或撤回发布

先阻止建立新登录，继续撤销同步、后通道退出和清理直到安全排空。结束无法证明仍可撤销的存活登录。保留已确认的收紧、删除、参与记录、游标及执行证明。不要切回旧登录模式、补造刷新令牌或恢复旧浏览器状态。优先采用兼容的前向修复。隔离验证不授予发布或生产操作权限。
