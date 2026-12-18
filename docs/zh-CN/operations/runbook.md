# 部署与运行 LASLOG

适用 [LASLOG 0.1.0-rc.3](../../releases/0.1.0-rc.3.md)。以下 Bash 命令从**发行 ZIP 解压根目录**执行。使用专用 Linux 主机、单个写实例、本机 Nginx 和本机回环数据库端点。SSO、LASLOG、游戏代理可以分机，代理只连接 LASLOG 的 HTTPS 入口。只公开 `web-dist/`。

## 启动前先确定场景

| 场景 | 起点 | 什么时候不能继续 |
| --- | --- | --- |
| 空白站点 | [配置应用](#配置应用) → [首位管理员](#首位管理员与受限恢复) | 缺少独立删除台账、私有存储或 SSO 登记 |
| 已有站点升级 | [核对制品和迁移](independent-browser-sessions.md#1-核对制品和数据库) → 验证备份 → 停旧写入者 | 迁移历史不符、未验证恢复或无法同批切换网页与后端 |
| 数据库或存储回档 | 先隔离入口，按[配对备份与恢复](recovery.md#核对配对备份并恢复)操作 | 无法确认删除记录、会话撤销进度或网关状态仍是最新的 |
| 管理员无法登录 | 先查账号资格和资料，再判断是否满足[受限恢复](#首位管理员与受限恢复) | 未知状态不能当作无人可管理，也不要重新初始化 |

## 配置应用

### 1. 核验制品，准备数据库和登录登记

使用 Python 3.11+、Java 21 和 PostgreSQL 18.4。先在独立可信渠道核对 ZIP 的 SHA-256，再干净解压，运行 `python3 -B deploy/laslog.py verify`。核对 `provenance/release.json` 的源码、版本和测试范围，不要混用批次。

按[数据库安装与预检](recovery.md#配置独立台账)准备业务库和独立删除台账。**只有新站**执行台账 `install`，业务库由应用首次启动迁移。先保持停写，记下 `$SERVICE_FILE` 和台账 `$LEDGER_ID`。自动配置要求两个运行角色各自用独立 `passfile`，每个文件仅一条精确 `主机:端口:库名:用户名:密码` 记录，不用通配符。安装账号及其密码不交给应用。

按[身份服务接入](independent-browser-sessions.md#2-配置身份来源和会话撤销同步)完成登记，核对[会话保留期限](independent-browser-sessions.md#3-先确认-op-能覆盖期限再放行新登录)。`$HANDOFF` 是私密的 `laslog-sso.json`：由 SSO 负责人用实际读回的**登录、资格查询、会话撤销同步**三套凭据和独立核验的安全代次生成，不是登记计划。没有交接文件或使用自定义配置时，改按[配置参考](configuration.md)手动合并 `config/bff.yml.example`、`config/server-deletion.yml.example` 并单独准备主机配置，不运行下述托管配置命令。

### 2. 生成或核对站点配置

使用非 root 部署账号。路径均为仓库和解压目录外的绝对路径，不用符号链接、空格或共享盘。私有目录 `0700`、文件 `0600`，由该账号持有。`$SITE` 是配置目录，其父目录也须私有。`$STORE` 为另一个已存在的作品卷目录。新站要求 `$SITE` 尚不存在、卷为空。

```bash
set -euo pipefail
umask 077
PSQL=$(realpath "$(command -v psql)")
site_args=(--config "$SITE" --storage "$STORE" --handoff "$HANDOFF"
           --service-file "$SERVICE_FILE" --psql "$PSQL" --ledger-id "$LEDGER_ID")
```

**仅新站**执行：

```bash
python3 -B deploy/laslog.py init --confirm new-site "${site_args[@]}"
python3 -B deploy/laslog.py preflight --mode first-start "${site_args[@]}"
```

生成的 `application.yml` 和 `host-tool.yml` 使用 YAML 兼容的 JSON 写法，已开启登录、资格查询和入站。首次启动前加密保全配置、令牌密钥、台账及存储 UUID。不要用 `init` 修复失败的启动。网关及活动统计默认关闭；启用另按下文操作。对时、备份和[监控告警](monitoring.md)须单独验收。

**已有站点**先隔离入口，验证配对备份，停旧写入者，按[升级预检](recovery.md#只读升级预检)核对迁移历史。RC1 按[配置迁移](independent-browser-sessions.md#从-rc1-迁移-sso-配置)迁移，保留原密钥、卷标记、登记、代次和游标。仅符合上述托管配置的站点再运行：

```bash
python3 -B deploy/laslog.py preflight --mode upgrade "${site_args[@]}"
```

它只读核对 V88 历史、台账重放位置、卷和登录范围，并比对两份配置；不证明密钥历史正确或线上授权有效。自定义配置须人工逐项核对，不能通过重建配置、删除卷标记或重置游标绕过失败。

### 3. 只选一种方式启动

**主机 JAR**（独立终端）：

```bash
java -jar backend/laslog-server-0.1.0-rc.3.jar --spring.config.additional-location="file:$SITE/application.yml"
```

**或 Docker Compose v2**：在解压根目录使用已核验的同批镜像，或按以下示例从已验 JAR 构建。镜像需要受信任的更新源，使用前审查扫描结果。示例使用 Linux 主机网络；不要与不受信任的本机进程或容器共享回环信任边界。只挂载应用配置及作品卷，不挂载主机工具配置。

```bash
docker build -f deploy/Dockerfile --build-arg JAR_SHA256="$(sha256sum backend/laslog-server-0.1.0-rc.3.jar | cut -d' ' -f1)" -t laslog:0.1.0-rc.3 .
LASLOG_IMAGE=$(docker image inspect --format '{{.Id}}' laslog:0.1.0-rc.3)
export LASLOG_IMAGE LASLOG_UID="$(id -u)" LASLOG_GID="$(id -g)" LASLOG_CONFIG_DIR="$SITE" LASLOG_STORAGE="$STORE"
docker compose --env-file /dev/null -p laslog -f deploy/compose.yml up -d --wait
```

在主机另开终端运行 `python3 -B deploy/laslog.py health`，要求存活与就绪均为 `UP`。切换后端和同批网页前保持入口受限。按 `deploy/nginx.conf.example` 替换域名、证书及静态根路径，检查 `nginx -t` 后再加载。示例只适用标准 HTTPS 443、单层反代，覆盖外部转发头。错误 Host 应为 421，公网 `/actuator/` 应为 404。

同一 HTTPS 来源下，**先转发后端路径，再做网页回退**：

| 入口 | 交给谁 |
| --- | --- |
| `/api/`、`/oauth2/authorization/`、`/login/oauth2/`、`/internal/oidc/` 前缀和精确路径 `/logged-out` | 原路径交给后端；只放行登记所需的内部通知入口，不暴露整个 `/internal/` |
| `/login`、`/signed-out`、`/setup` 及普通网页 | 静态根 `web-dist/`，支持页面直达和刷新 |

在受限入口打开 `/login`，从 SSO 返回后检查当前账号和 `/onboarding`。**成功标志：**登录返回同一站点；未加入的账号得到入站提示而非管理员权限。若接口返回网页或不断跳转，先查转发、来源和回调地址，不要重放旧回调。这样验证的是登录，不是人员目录、游戏或生产放行。

## 首位管理员与受限恢复

**首次建站**只适用于从未初始化且没有管理员记录的站点。SSO 管理员没有自动授权。网站先完成迁移。使用授权的交互控制台，把同批 `host-tool.yml` 安全交给操作员，存入操作员持有的独立 `0700` 目录 `$HOST_SITE`，文件权限 `0600`。按[主机配置模板](../../../back-end/laslog-server/config/host-tool.yml.example)预配 `LASLOG_HOST_AUDIT_PATH`（规范绝对路径，root 持有的仅追加常规文件，`0600` 或 `root:laslog-recovery` 的 `0660`）。工具本身不迁移数据库。

1. 拟任管理员在 `/setup` 核对登录账号，先完成近期密码验证，保留这个浏览器登录。
2. 操作员在**单独的主机终端**设置配置文件位置，签发一次性领取凭据：

   ```sh
   export LASLOG_HOST_AUDIT_PATH
   python3 -B deploy/laslog.py host --config "$HOST_SITE" bootstrap
   ```

3. 操作员记下 `Claim reference`，通过受保护渠道交付 `One-delivery claim`。浏览器在 `/setup` 绑定后应显示「等待主机确认」。**不要**把领取凭据写入命令、URL、聊天或日志。
4. 在同一主机终端输入**领取引用**，再核对签发方和拟任管理员的主体。只有一致时才在工具提示下输入核实过的主体 UUID。两处编号用途不同。

   ```sh
   read -r claim_id
   python3 -B deploy/laslog.py host --config "$HOST_SITE" confirm "$claim_id"
   ```

5. 浏览器重新读取状态，看到「主机已确认，等待你激活」后明确激活。刷新入站状态，去 `/me/profile` 补齐资料，再到 `/admin/administrators` 核对任命。只有完成激活才授予权限。

**失败时：**签发起十分钟内必须完成绑定、确认和激活。未绑定先回到浏览器；过期须重新签发并绑定。主体不符立即停止。回复丢失先读取原状态，不重复授予。审计不可写时先修复主机条件。

**已有站点**只有在已确认没有可用管理员时，才按[受限恢复契约](../../../specs/zh-CN/platform/host-recovery-contract.md)把 `bootstrap` 换为 `recovery`。激活只给原登录一小时的受限窗口；每次操作仍须网页准备、主机 `confirm-operation` 确认操作引用、网页明确执行。缺资料先补齐，资格查询不可用先修复查询。

## 隔离浏览器和 SSO 设置

本地联调也需要独立登记的 HTTPS 身份服务。源码里的[回环边缘工具](../../../tools/gateway/local-https-edge.mjs)只供隔离验收，[匿名探测](../../../tools/gateway/check-local-workspace.mjs)不验证真人登录或撤销同步。旧版 HTTP 登录工具不适用于本版。不要将它们生成的配置复制给当前应用。

## 启用 Minecraft 活动统计

1. 先[登记并绑定网关](../gateway/register-and-bind.md)，验明上报、直接准入和到服。只在已批准的站点启用 `laslog.activity.enabled=true` 后重启。默认关闭，插件不另配采集凭据。
2. 让合资格成员到[活动页](../servers/minecraft-activity.md)核对人数和本人时长。超过三倍心跳间隔未更新的目标不能显示为完整观测；未知不等于零。时间参数见[配置参考](configuration.md)，修改后不重算历史。
3. 暂停采集时关闭上述开关并重启，不回滚安全状态。统计失败、关闭或恢复均不决定入服权限。

## 排查就绪、状态和时钟故障

| 现象 | 先查什么 | 不能据此认定 |
| --- | --- | --- |
| 存活正常、就绪失败 | 业务库、迁移、台账、私有卷路径、UUID 和写锁。保持隔离，不靠扩大权限或清空台账重试 | 能登录或可以开放流量 |
| 能登录但无法使用社区 | 入站开关、资格查询、本人资料和当前权限。拒绝、不可用和空列表要分开 | SSO 账号有问题或需要重建管理员 |
| 后台任务异常 | 由获授权管理员在[执行与运行状态](../administration/platform-governance.md)查对账、通知和保留任务。只记录请求 ID、错误码和时刻 | 401、403、503 代表空队列 |
| 玩家仍在原服 | 核对[目标连接与执行回执](../gateway/manage-game-connections.md)。失联时保留既有健康连接，拒绝新的依赖性准入和转服 | 已排队、已记录结束或状态未知等于实际断开 |
| 主机时间失准 | 即使就绪为 200 也应按预案隔离，暂停相关授权和不可逆清理，确认可信 UTC 及已提交影响后再开放 | 校时能撤销已提交操作；重启会恢复旧登录 |

遇到结果不明、删除信息复活或旧进程仍在写入，先停流量并保全证据。按[恢复手册](recovery.md)及[会话恢复](independent-browser-sessions.md#恢复与回退)处理，不能单独换回旧 JAR 或回档旧库。
