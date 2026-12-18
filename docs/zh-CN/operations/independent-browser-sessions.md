# 独立浏览器会话：部署与恢复

[English](../../operations/independent-browser-sessions.md) · [会话与权限规则](../../../specs/zh-CN/web-security/independent-browser-session-contract.md) · [版本配对](../../releases/0.1.0-rc.1.md) · [RC1 配置迁移](#从-rc1-迁移-sso-配置)

**设置 `laslog.sso.enabled=true` 即启用独立浏览器会话和会话撤销同步。** 不配置 SDK 会话模式。有效登录在身份服务短暂失联时仍可办理普通业务。新登录、近期密码验证，以及要求当前 SSO 资格的治理和游戏操作仍各有前提。

先区分三件事：登录页默认勾选保持登录，用户可取消；这只影响 Cookie 的持久化；LASLOG 进程重启一定结束上一代登录，但无需换代；只有身份服务（OP）恢复导致撤销同步的安全代次失效时，才考虑离线轮换 `epoch`。

## 准备 Linux 新站

对于包含 `deploy/website.py` 的发行包，先按可信发布摘要核对 ZIP 和镜像。使用非 root 部署账号，将发行包解压到 `<新根目录>/release`；新根目录须由该账号持有、权限为 `0700`，手动解压时只包含 `release`。使用 LASDeploy 便携向导时由工具负责解压，并保留独立的 `runtime` 供本机命令使用，不要删除。手动配置时按 `release/deploy/configure.toml` 从标准输入提供扁平 JSON 对象，使用原生布尔值和整数而非字符串。只填写文件路径，不填写凭据；省略未启用或未设置的可选字段。

```sh
python3 -E -s -B /absolute/new-root/release/deploy/website.py check \
  --image "$IMAGE_ARCHIVE" --image-id "$IMAGE_ID" --image-sha256 "$IMAGE_SHA256" < "$ANSWERS_JSON"
```

镜像归档须使用绝对路径；镜像 ID 带 `sha256:` 前缀，归档 SHA-256 为 64 位小写十六进制。将 `check` 换为 `prepare` 即可生成本机操作入口和配置。两者均不连接 PostgreSQL、不导入镜像、不发布网页、不启动服务。新台账须另行初始化；填写了 `ledger_owner` 时，可执行生成的 `./install-ledger --confirm clean-install`。台账就绪后，从新根目录依次执行 `./prepare-site`、`./load-image`、`./publish-static`、`./start` 和 `./health`。用同一 Python 入口加 `doctor`、`--image-id` 和 `--image-sha256` 核对已部署站点，不传入标准输入或 `--image`。对外开放前，另行检查 Nginx 和 HTTPS 登录流程。

## 为现有网站准备升级候选

使用新发行包的 `website.py`，镜像参数不变，将 `check` 换成 `migrate --previous-root /absolute/old-root`。原根目录是包含 `website.json` 和已初始化 `config/` 的私有部署目录，不是其中的 `release/` 子目录。请使用原部署账号。沿用原站点、数据库、台账、作品卷和 Minecraft 设置；省略 `ledger_owner` 和私有文件字段（`handoff`、`service_file`、`tls_key`）。`web_root` 须指定与原公开目录分离、尚不存在且父目录已存在的新路径。

迁移会核对原托管配置和作品卷标识，保留现有密钥，只写入新根目录；不会连接数据库、导入镜像、发布网页或控制服务。若校验拒绝原配置，请人工核对部署，不要重建配置或台账。不要对升级候选执行 `prepare-site` 或初始化台账。切换流量或启动访问共享数据的新服务前，请遵循下方部署闸门。

托管配置 v2 将站点参数和密钥保留在 JAR 外。网站从当前发行包加载登录、对账和重试参数；仅启用网关的站点加载 Minecraft 时限和并发参数。加载参数本身不会开启功能。不要手改生成的文件。**有配置描述**的 v1 站点可以迁移；原有固定参数须与交付值一致，有差异先核对，不能直接丢弃。没有配置描述的版本（包括 0.1.0-rc.2）仍须使用原安装工具。

切换后核对健康容器的镜像、账号、实际配置挂载和作品卷，再检查公网 HTTPS 入口和登录。若由 LASDeploy 准备升级，检查通过后执行 `lasdeploy confirm-update laslog --output /绝对路径/升级目录 --confirm switched`。这仅更新本机版本登记，不操作服务。保留候选原位置，它现在是安装目录。

## 部署闸门

### 1. 核对制品和数据库

- 核对部署制品自身的摘要。[RC1 发布清单](../../releases/0.1.0-rc.1.md)记录的配套基线为：OP 和固定 SDK `0.1.0-rc.3`，OP 库 V20，业务库 V88。先核对目标库的 Flyway 历史并停止旧写入者。若 V79/V80 是早期统计实验而非人员目录和邀请权益，停止升级并保留现场，不得修订校验和或执行 `repair`。不要将 OP 或参考 BFF 的迁移用于 LASLOG。
- 只有从尚不支持独立浏览器会话的版本升级时，LASLOG V82 才初始化撤销同步进度。不可使用旧影子消费者的 ACK，也不可转换旧 Cookie。已有撤销同步须保留已提交进度。
- 同批切换前端和后端。旧客户端若仍在兑换时提交 `qq`（即使为 `null`），严格后端会拒绝请求。开放前按[恢复手册](recovery.md#人员资料与邀请权益)核对独立抑制重放、两种头像规格及对账任务。

### 2. 配置身份来源和会话撤销同步

登记精确的 TLS 回调、退出后地址和要求会话标识的后通道退出（BCL）地址。参考 [SSO 外部配置样例](../../../back-end/laslog-server/config/bff.yml.example)，启用 `laslog.sso.enabled`、`laslog.sso.security-state.enabled`、`laslog.sso.backchannel.enabled` 和 `laslog.sso.revocation.enabled`。保留授权码 HTTP 超时 `laslog.sso.http-timeout`、BCL 防重放回执保留期限（至少 3 分钟）及已知令牌撤销作业配置。LASLOG 不保管供持续使用的访问／刷新令牌，也不发起刷新。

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

一起更新外置 YAML 和环境变量。当前应用不兼容旧键。

| RC1 YAML | 当前 YAML |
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
5. **执行。** 在仓库根目录按[离线命令及确切参数](../../operations/independent-browser-sessions.md#offline-rotation-command)运行[换代 SQL](../../../tools/recovery/rotate-formal-epoch.sql)。通过安全的 PostgreSQL service profile 提供维护凭据，不能写入命令行。失败整笔回滚；结果未知先看当前状态与不可变退役审计，禁止盲重试。
6. **追赶。** 提交会退役旧代次，结束该发行方的旧登录与证明，不清除删除、不复制旧游标。保持隔离，用已核验的新代次和密钥启动。新范围从零开始，验证连续页面，或验证新代次快照和连续后缀。确认安全效果已提交、当前 HEAD 已正向 ACK，或已验证一致的零 HEAD。见证只提供下界，不能跳过追赶。
7. **重开。** 独立核对删除抑制、业务资格、`service-access` 资格对账、游戏安全和旧登录拒绝。不得手改屏障标志，也不得单独回滚 OP 或 RP 数据库去撤销已经提交的安全效果或换代。

### 暂停或撤回发布

先阻止建立新登录，继续撤销同步、后通道退出和清理直到安全排空。结束无法证明仍可撤销的存活登录。保留已确认的收紧、删除、参与记录、游标及执行证明。不要切回旧登录模式、补造刷新令牌或恢复旧浏览器状态。优先采用兼容的前向修复。隔离验证不授予发布或生产操作权限。
