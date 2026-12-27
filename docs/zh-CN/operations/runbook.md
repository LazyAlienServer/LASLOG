# 部署与运行 LASLOG

适用 [LASLOG 0.1.0-rc.4](../../releases/0.1.0-rc.4.md)；不是生产放行。需要 Linux、Java 21（包括主机工具）、Python 3.11+、PostgreSQL 18.4 及同版 `psql`、本机 Nginx。SSO、网站和游戏代理可分机；仅运行一个网站写实例，数据库走本机回环端点，代理只访问网站 HTTPS。

## 启动前先确定场景

| 我要做什么 | 从哪里开始 |
| --- | --- |
| 用 LASDeploy 建空白站 | [准备身份、数据库、作品卷和证书](#1-核验制品准备数据库和登录登记) → [向导配置](#lasdeploy-新装) |
| 不用 LASDeploy 建空白站 | [同样的前置准备](#1-核验制品准备数据库和登录登记) → [独立新装](#独立新装) |
| 更新已有站点，包括 RC1/RC2 | [升级已有站点](#升级已有站点)，不重新初始化 |
| 启停、检查或排查 | [启停与验证](#3-只选一种方式启动) · [排查](#排查就绪状态和时钟故障) · [监控](monitoring.md) |
| 备份、回档或管理员无法登录 | [备份和恢复](recovery.md#核对配对备份并恢复) · [管理员初始化与受限恢复](#首位管理员与受限恢复) |

## 配置应用

### 1. 核验制品，准备数据库和登录登记

1. 使用同批的完整 ZIP 和网页。独立安装按[发行说明](../../releases/0.1.0-rc.4.md)核验外部摘要、解压和核验文件；托管容器还需配套镜像归档与镜像 ID、Docker Compose v2。缺文件或摘要不符即停止。下面凡提到 `release/`，指安装根目录下的发行 ZIP 解压目录。
2. 确定网站和 LAS SSO 的不同 HTTPS 域名；两者都要有匹配的完整证书链和私钥。网站浏览器必须能访问两者，网站服务器也必须信任并能访问身份服务。先让身份服务管理员完成[登录、资格查询、撤销同步的登记](independent-browser-sessions.md#2-配置身份来源和会话撤销同步)，确认[登记能覆盖网站会话期限](independent-browser-sessions.md#3-先确认-op-能覆盖期限再放行新登录)，取得私有 `laslog-sso.json`，不是登记计划。私钥与交接文件分别保管。
3. 基础设施操作员按[数据库准备](recovery.md#配置独立台账)预建两个专用空库和最小权限账号；在解压目录外配置服务文件和独立 `passfile`，记录台账 UUID。**仅空白新站**随后安装台账；应用首次启动才迁移业务库。不要给应用台账安装账号。
4. 在网站主机上使用专用非 root 部署账号。预建独立的空作品卷（`0700`，归部署账号）；另选一个**尚不存在**的静态根，父目录已存在，且 Nginx 工作进程可遍历。不要将静态根、私有配置、作品卷或证书密钥交叉放置。输入绝对路径，不用符号链接、空格或共享可写目录。私有输入按 `0600` 保管。

### 2. 生成或核对站点配置

RC4 自动补齐并核验头像。首次迁移时业务库身份必须有权修改 `laslog.profile_avatars` 表结构；放行前按[人员资料与邀请权益](recovery.md#人员资料与邀请权益)验证目录、详情和两种头像。

#### LASDeploy 新装

1. 在网站主机运行 LASDeploy。工具 0.1.0-rc.1 直接在主菜单选「下载并配置组件」「导入离线发行包」或「使用已有制品配置」，再选 **LASLOG**。若菜单已分组，先进入「安装与配置」。分机时在各主机选同一个包含本版的组合标签，也可导入同一个经独立摘要核验的离线包。具体工具入口和组合见[发行说明](../../releases/0.1.0-rc.4.md)。
2. 按向导提供两域名、交接文件、数据库服务文件、`psql`、台账 UUID、作品卷、静态根、证书链和私钥。仅确定两库为空时填写预建的台账所有者；高级会话天数必须匹配交接文件。Minecraft 网关和活动统计按需选择，默认关闭。生成完成后保留安装目录（含 `runtime/`），不再执行其他安装器。
3. 从生成的**安装根目录**按下列「托管容器」命令操作。独立安装使用 RC4 网站工具时，生成的也是同一组命令。

#### 独立新装

- **托管容器：**不装 LASDeploy，按[独立容器建站](independent-browser-sessions.md#准备-linux-新站)直接运行包内 `release/deploy/website.py` 生成入口。不要再运行 `laslog.py init`。
- **主机 JAR：**在发行 ZIP 的 `release/` 根目录设置下列实参，按[初始化空台账](recovery.md#显式新装)执行一次 `install`，然后生成配置。将示例路径与 UUID 换为实际值；配置目录本身不得存在，其父目录必须已存在且由部署账号独占（`0700`）。

  ```bash
  set -euo pipefail
  umask 077
  SITE=/srv/las-private/website/config
  STORE=/srv/las-private/works
  HANDOFF=/srv/las-private/inputs/laslog-sso.json
  SERVICE_FILE=/srv/las-private/inputs/pg_service.conf
  LEDGER_ID='替换为已独立保全的台账 UUID'
  PSQL=$(realpath "$(command -v psql)")
  ```

  台账报告 `LEDGER_FORMAT=3 LEDGER_HEAD=0 BUSINESS=EMPTY` 后，在同一终端继续：

  有标准交接且使用生成配置时，运行：

  ```bash
  site_args=(--config "$SITE" --storage "$STORE" --handoff "$HANDOFF"
             --service-file "$SERVICE_FILE" --psql "$PSQL" --ledger-id "$LEDGER_ID")
  python3 -B deploy/laslog.py init --confirm new-site "${site_args[@]}"
  python3 -B deploy/laslog.py preflight --mode first-start "${site_args[@]}"
  ```

  生成的 `application.yml` 和 `host-tool.yml` 分别给 Web 和授权主机工具，不交叉加载。继续使用 RC3 包时先看[旧版限制](recovery.md#人员资料与邀请权益)。

  没有标准交接或需要自定义设置时，**改做这一步，不运行上述两条命令**：在同一数据库准备流程后按[手动配置参考](configuration.md#手动配置)在 `$SITE` 准备两份外部 YAML，以[数据库只读预检](recovery.md#只读升级预检)核对实际目标。也可以将尚未启动的生成配置保留为私有原件，复制到独立的私有配置目录并审阅后使用；启动时把 `$SITE` 指向实际使用的外部配置。托管模式不能验证自定义配置，不用 `init` 修复启动失败。

### 3. 只选一种方式启动

#### 托管容器

从生成的**安装根目录**执行，任一步失败就停止。须获准访问本机 Docker 套接字；使用未重映射 UID/GID 的 Docker 守护进程，以专用非 root UID 绑定私有文件，不与不受信任的本机进程或容器共享回环。

仅全新空台账且已配置台账所有者时，先执行 `./install-ledger --confirm clean-install`；已按同一 UUID 安装则跳过这条。确认台账就绪后再运行：

```bash
./prepare-site && ./load-image && ./publish-static
```

仅首次生成应用配置；失败时先看是哪一步失败，不删除已生成配置或卷标记，也不要重复发布成功的静态目录。

首次启动前，在异机加密备份配置、密钥、卷及台账标识。再执行 `./start && ./health`。LASDeploy 生成的站点用同一工具及同一制品目录运行 `doctor laslog --root "$PWD"`；独立容器站点见[包内 doctor](independent-browser-sessions.md#准备-linux-新站)。健康检查应为 `liveness: UP` 和 `readiness: UP`；`doctor` 另查镜像、账号、实际挂载和网页文件，不会验证线上登录。

停止前先在边缘隔离流量，并等待请求及后台写入收敛。托管站点没有生成 `stop` 命令；用原部署账号进入该站点的安装根目录，以生成的环境和项目名只停网站容器。下例 `site=las` 是默认值，若改过站点标识，用 `website.json` 的 `site`；启用网关时追加同一个 Compose 文件。日常启用用 `./start`，勿重跑安装：

```bash
site=las
compose_args=(--env-file "$PWD/compose.env" -p "laslog-$site" -f "$PWD/release/deploy/compose.yml")
if [ -f "$PWD/compose.minecraft.yml" ]; then
  compose_args+=(-f "$PWD/compose.minecraft.yml")
fi
env -i PATH="$PATH" HOME="$HOME" docker --host unix:///var/run/docker.sock compose "${compose_args[@]}" stop laslog
```

#### 主机 JAR

在新版 `release/` 解压根目录运行。**新装**沿用上文的 `SITE`，首次启动前异机加密保全配置、密钥、卷及台账标识。**升级**先完成[停写、备份和预检](#升级已有站点)，将 `SITE` 设为已核对的外部配置目录，不能执行新装命令。单独终端前台运行，长期运行时在服务管理器中以同一专用账号和绝对路径启动，只保留一个实例。

```bash
java -jar backend/laslog-server-0.1.0-rc.4.jar --spring.config.additional-location="file:$SITE/application.yml"
```

另在网站主机的解压根目录执行 `python3 -B deploy/laslog.py health`。先隔离流量，再在前台按 Ctrl+C 或让服务管理器正常停止进程。业务写入完全结束后才备份、换版或启动另一个实例。重启会结束上一代浏览器登录，需要重新登录，但**无需轮换撤销代次**。

#### 接入 HTTPS 并验证

托管容器审阅安装根目录生成的 `nginx.conf`；JAR 路线从解压根目录把同批 `web-dist/` 的**内容**发布到前面选的新静态根，不放宽私有安装目录权限。确认静态根可遍历、父目录允许部署账号创建该目录，再替换 `deploy/nginx.conf.example` 的域名、证书路径和静态根：

```bash
WEB_ROOT=/srv/las-public/laslog-rc4
(umask 022; mkdir -- "$WEB_ROOT" && cp -R -- web-dist/. "$WEB_ROOT/" && chmod -R a+rX -- "$WEB_ROOT")
```

Nginx 管理员把配置纳入 `http` 块，确保工作进程可读静态文件、主进程可读证书和私钥（不放宽私钥权限）。在网站主机执行 `sudo nginx -t`，成功后用服务管理器重载（systemd 示例：`sudo systemctl reload nginx`）。模板只用于 HTTPS 443、单层本机反代，覆盖客户端转发头。只公开网页文件，不公开整个包、配置或作品卷。

| 请求 | 验证结果 |
| --- | --- |
| 正确域名的 `/login`、`/signed-out`、`/setup` 及普通网页 | 静态页面可直达、可刷新；`/_nuxt/` 缺失资源不回退到 HTML |
| `/api` 及 `/api/`、`/oauth2/authorization/`、`/login/oauth2/`、精确 `/logged-out` | 原路径转给后端，不返回网页 |
| `/internal/oidc/backchannel-logout` | 仅 POST 转发给后端；其他方法拒绝，其他 `/internal/` 路径不公开 |
| 公网 `/actuator/`、错误 Host | 分别为 404、421（错误 Host 测试仍使用正确的 TLS 域名） |

先限制访问范围，允许获准测试浏览器与身份服务的退出通知。打开 HTTPS `/login`，登录后核对正确账号与站点来源；未加入的账号在 `/onboarding` 获得入站提示，不是管理员。验证退出回跳、旧登录失效、SSO 端撤销送达和资格明确拒绝；同步有进度时要确认提交并获 SSO 确认，无事件则核验一致的零进度。若接口返回 HTML、循环跳转或旧登录仍有效，保持隔离，查路由、证书、登记和同步，不重放回调。新站接着[初始化首位管理员](#首位管理员与受限恢复)，再用授权账号核对资料、目录、头像以及[监控告警](monitoring.md)。仅健康或登录成功不等于上线验收。

## 升级已有站点

**不执行 `install-ledger`、`prepare-site`、`laslog.py init` 或 `bootstrap`。** 保留原发行材料、配置、令牌及网关密钥、站点登记、卷标记、台账 UUID、撤销代次及已提交进度。升级准备不会停服或备份业务数据。

LASDeploy 0.1.0-rc.1 的准备和确认操作在主菜单；若菜单已分组，先进入「检查与更新」。

1. **选准备方法。** 有配置描述的 v1/v2 托管站点，可在 LASDeploy 选「准备版本更新或复用已有代理」，或用[包内工具](independent-browser-sessions.md#为现有网站准备升级候选)准备新候选。原固定值改过、候选检查拒绝时，先审差异，不丢弃旧配置。已发布 RC1、RC2 **没有配置描述**：保留原安装位置和工具，在新位置准备新版同批网页与应用，手动迁移原外部配置；RC1 还须[迁移 SSO 键](independent-browser-sessions.md#从-rc1-迁移-sso-配置)。自定义配置按[配置参考](configuration.md)核对，不以新版托管默认值覆盖原设置。
2. **隔离、停写、备份。** 关闭正常流量，停止旧 Web、后台作业与其他写入者并阻断重连。保全配对业务库和整个作品卷及独立台账最新证据；确认隔离恢复已演练。按[只读升级预检](recovery.md#只读升级预检)核对正式迁移历史及台账格式 3；实验 V79/V80、缺失或不匹配历史必须停止，不能 `repair` 或 `baseline`。托管启动另要求原卷、台账重放位置及未冻结的登录登记匹配，不重置游标以绕过失败。

   手动升级时，在新版 ZIP 解压根目录打开 Bash，替换下列示例为已有站点的真实路径与台账 UUID。预检只读，不使用 `first-start`。必须看到 `PREFLIGHT_OK`，并按上一步核实版本、台账和重放位置。

   ```bash
   SITE=/srv/las-private/website/upgrade-config
   SERVICE_FILE=/srv/las-private/inputs/pg_service.conf
   LEDGER_ID='替换为原站点独立保全的台账 UUID'
   PSQL=$(realpath "$(command -v psql)")
   python3 -B deploy/database/laslog_db.py preflight --psql "$PSQL" --service-file "$SERVICE_FILE" --ledger-id "$LEDGER_ID"
   ```

3. **V105 候选必须离线分段。** 从正式 RC4 V88 按[配套步骤](project-governance-impact.md#从-rc4-v88-离线分段升级)执行 V93、经精确复核的 V94、V102、V103 独立预检与 V105。在隔离目标演练并完成所有阶段前，不启动候选应用。已发布 V88 等旧制品依相应发行文档，不使用 V105 命令。
4. **切换并验收。** 托管候选从其根目录运行 `./load-image && ./publish-static && ./start && ./health`；手动候选在同一终端用上述 `SITE` 按[主机 JAR](#主机-jar)启动。若从托管转为手动，保留旧文件，只复制受保护的应用及主机设置；启用过网关的还须保留原网关设置和独立密钥，并加载其配套外部配置，不可漏掉原安装的附加配置。保持隔离，核对台账重放、撤销进度和[资料及邀请切换](recovery.md#人员资料与邀请权益)，再切换同批网页并做[完整 HTTPS 验证](#接入-https-并验证)。旧网页发送的 `qq` 即使为 `null` 也会被拒绝。LASDeploy 候选在 `doctor` 和线上效果均通过后，通过「确认已切换的网站或代理插件」登记，指定含 `prepared.json` 的目录。确认不会切换服务，候选就是新安装目录，不能移动。
5. **失败保持隔离。** 仅在确认新版本没有改动数据库、卷、撤销进度或其他已提交安全状态，且旧版仍兼容时，才按已审切换方案恢复旧程序和同批网页；无法确认视为已改变。已发生不兼容变化时优先前向修复；需要恢复时，按[配对备份并恢复](recovery.md#核对配对备份并恢复)使用新的隔离目标，不仅回退 JAR，不用单库回档撤销安全效果。

## 首位管理员与受限恢复

**首次建站**只允许从未初始化且没有管理员记录的站点。SSO 管理员不会自动成为网站管理员。应用必须已完成迁移。基础设施人员先按[主机审计前置条件](configuration.md#首位管理员与受限恢复工具)准备真实交互控制台及受保护的审计文件；操作员必须是获准的 root 或 `laslog-recovery` 成员，部署账号不会自动获准。把同批 `host-tool.yml` 安全交给操作员，文件 `0600`，保存在该操作员独占的 `0700` 目录。使用和应用一致的业务库、资格查询和密钥；不要载入整份网站配置。

1. **浏览器：**拟任管理员登录后打开 `/setup`，核对当前 SSO 账号，完成近期密码验证并保留原浏览器登录。
2. **网站主机：**授权操作员从自己可读的已核验解压根目录执行。若无法遍历部署账号的私有安装目录，为操作员另备同版本、已核验的副本，不放宽原目录权限。替换下方路径。`deploy/laslog.py host` 只传递有限环境变量，`host-tool.yml` 必须使用实际配置值；若手动模板保留外部变量，按[手动主机工具](configuration.md#首位管理员与受限恢复工具)直接调用 JAR。

   ```bash
   HOST_SITE=/srv/las-recovery/config
   export LASLOG_HOST_AUDIT_PATH=/var/log/laslog/recovery.log
   python3 -B deploy/laslog.py host --config "$HOST_SITE" bootstrap
   ```

3. **浏览器：**操作员保留 `Claim reference`，仅通过受保护渠道交付 `One-delivery claim`。在「主机领取凭据」输入后勾选确认，点击「绑定主机凭据」，应显示「等待主机确认」。不要把领取凭据写入命令、URL、聊天或日志。
4. **网站主机：**粘贴非秘密的**领取引用**，检查工具显示的发行方和绑定的主体。仅在与单独核验的预定账号一致时，按工具提示输入该主体 UUID，不是领取引用：

   ```bash
   read -r -p '领取引用（非秘密）：' claim_id
   python3 -B deploy/laslog.py host --config "$HOST_SITE" confirm "$claim_id"
   ```

5. **浏览器：**用领取引用点「检查主机确认状态」。看到「主机已确认，等待你激活」后勾选确认，点「明确激活主机确认」。刷新入站状态，到 `/me/profile` 补齐资料，再到 `/admin/administrators` 核对。绑定与主机确认都不授予权限，关闭提示本身也不证明授予。

**失败时：**签发后十分钟内须完成绑定、主机确认与激活。未绑定先回浏览器；过期须重新签发并绑定。主体不符立即停止；签发秘密丢失不能重取，须关闭原领取（`host --config "$HOST_SITE" close "$claim_id"`，调用前缀同上）或等到期。其余结果不明时先读取原状态，不重复授予。审计不可写时先修复主机条件，不跳过主机确认。

**已有站点**不要用初始化解锁。缺资料请先补齐；查询不可用先修复，不能把不确定当作无人可管理。只有已初始化且明确无可用管理员，才按[受限恢复要求](../../../specs/zh-CN/platform/host-recovery-contract.md)把签发动作改为 `recovery`。激活只给同一浏览器登录一小时；动作仍须该登录的十五分钟内密码证明，重新验证不延长一小时。可查看管理员、暂停不可用管理员、将本人建立为唯一的新正式管理员并结束恢复，或仅关闭恢复；不授予普通治理权限。修改须填写理由，在网页点「准备恢复操作」→ 主机 `confirm-operation` 核对**操作引用**及动作、主体、目标和理由 → 浏览器刷新并点「执行已确认恢复操作」。若已有管理员恢复可用，不再建立新管理员。

## 隔离浏览器和 SSO 设置

本地联调也需要独立登记的 HTTPS 身份服务。源码里的[回环边缘工具](../../../tools/gateway/local-https-edge.mjs)只供隔离验收，[匿名探测](../../../tools/gateway/check-local-workspace.mjs)不验证真人登录或撤销同步。旧版 HTTP 登录工具不适用于本版。不要将它们生成的配置复制给当前应用。

## 启用 Minecraft 活动统计

1. 先[登记并绑定网关](../gateway/register-and-bind.md)，验明上报、直接准入和到服。只在已批准的站点启用 `laslog.activity.enabled=true` 后重启。默认关闭，插件不另配采集凭据。
2. 让合资格成员到[活动页](../servers/minecraft-activity.md)核对人数和本人时长。超过三倍心跳间隔未更新的目标不能显示为完整观测；未知不等于零。时间参数见[配置参考](configuration.md)，修改后不重算历史。
3. 暂停采集时关闭上述开关并重启，不回滚安全状态。统计失败、关闭或恢复均不决定入服权限。

<a id="排查就绪状态和时钟故障"></a>

## 排查就绪、状态和时钟故障

| 现象 | 先查什么 | 不能据此认定 |
| --- | --- | --- |
| 存活正常、就绪失败 | 业务库、迁移、台账、私有卷路径、UUID 和写锁。保持隔离，不靠扩大权限或清空台账重试 | 能登录或可以开放流量 |
| 镜像或网页检查失败 | 核对是否同批、是否启动了旧容器、静态根是否是本次发布且 Nginx 有遍历权限。不要覆盖现存目录或改校验值 | 需要重新初始化 |
| HTTPS 登录失败或撤销未确认 | 核对证书、回调地址、三个独立登记和会话覆盖；已有站点遇到代次不同先查[会话恢复](independent-browser-sessions.md#恢复与回退) | 换域名、重置游标或延长期限可以修好原登录 |
| 能登录但无法使用社区 | 入站开关、资格查询、本人资料和当前权限。拒绝、不可用和空列表要分开 | SSO 账号有问题或需要重建管理员 |
| 后台任务异常 | 由获授权管理员在[执行与运行状态](../administration/platform-governance.md)查对账、通知和保留任务。只记录请求 ID、错误码和时刻 | 401、403、503 代表空队列 |
| 玩家仍在原服 | 核对[目标连接与执行回执](../gateway/manage-game-connections.md)。失联时保留既有健康连接，拒绝新的依赖性准入和转服 | 已排队、已记录结束或状态未知等于实际断开 |
| 主机时间失准 | 即使就绪为 200 也应按预案隔离，暂停相关授权和不可逆清理，确认可信 UTC 及已提交影响后再开放 | 校时能撤销已提交操作；重启会恢复旧登录 |

遇到结果不明、删除信息复活或旧进程仍在写入，先停流量并保全证据。按[恢复手册](recovery.md)及[会话恢复](independent-browser-sessions.md#恢复与回退)处理，不能单独换回旧 JAR 或回档旧库。
