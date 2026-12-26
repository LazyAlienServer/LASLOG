# LASLOG 监控与告警指南

[运行手册](runbook.md) · [故障排查](runbook.md#排查就绪状态和时钟故障) · [备份和恢复](recovery.md) · [English](../../operations/monitoring.md)

**边界说明：** LASLOG 应用自身仅公开 `/actuator/health/liveness` 和 `/actuator/health/readiness`（不暴露 `/actuator/prometheus`，且 `readiness` 不含宿主机时钟锁）。主机 UTC 同步、磁盘容量、公网 HTTPS/证书可达性及告警通知均由**进程外监控**承担。仓库模板在 [`deploy/monitoring/`](../../../deploy/monitoring/)，**模板存在不代表目标环境已安装或已验收**。

## 1. 仓库模板清单

使用 LASDeploy 时可选择监控组件；已有监控系统可选「更多工具 · 导出监控配置」并合并现有规则。导出不会安装或启动服务。独立部署可用发行 ZIP 中的 `deploy/monitoring/`，把模板复制到私有运维目录，按监控主机的实际配置替换域名、目标和秘密文件路径。下列链接指向对应模板；不要提交实际秘密、证书或生产目标。只通过私有网络或明确授权的本机转发采集，不能把健康探针、SSO 指标或管理界面暴露到公网。

| 文件 | 作用 |
| --- | --- |
| [`deploy/monitoring/prometheus.yml.example`](../../../deploy/monitoring/prometheus.yml.example) | Prometheus 采集模板：LASLOG 私有健康探针、宿主机 exporter、LAS SSO 私有指标及异机外部 HTTPS 探针 |
| [`deploy/monitoring/blackbox.yml.example`](../../../deploy/monitoring/blackbox.yml.example) | Blackbox Exporter 模板：内网 200 健康探针（不跟随重定向）与公网 HTTPS/TLS 探针 |
| [`deploy/monitoring/alertmanager.yml.example`](../../../deploy/monitoring/alertmanager.yml.example) | Alertmanager 路由与收件渠道占位模板（保留 `send_resolved: true`） |
| [`deploy/monitoring/laslog-alerts.yml`](../../../deploy/monitoring/laslog-alerts.yml) | LASLOG 就绪/存活、宿主机 UTC 与磁盘容量、异机 HTTPS 与证书有效期、LAS SSO 采集完整性告警，与 SSO 自有规则互补 |
| [`deploy/monitoring/laslog-alerts.test.yml`](../../../deploy/monitoring/laslog-alerts.test.yml) | `promtool test rules` 规则单元测试 |

## 2. 必须覆盖的四项监控

1. **LASLOG 独立健康探针：** 通过内网 Blackbox Exporter 分别监测 `readiness`（聚合 `readinessState`、`db`、`workStorage`）与 `liveness` 返回 HTTP `200`，并配置 `absent_over_time` 防止探针消失。**不得将 `readiness` 503 自动接入重启脚本**（真实重启会按 [ADR-0024](../../../specs/zh-CN/adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md) 终止旧本地登录）。
2. **宿主机 UTC 与磁盘：** 在运行 LASLOG、LAS SSO、PostgreSQL 或 Velocity 的每台主机使用 `node_exporter`（`timex`、`filesystem`）或 `windows_exporter`（`time`、`logical_disk`）；共用主机只需一个 exporter。规则区分抓取失败和抓取成功但缺少 Linux 同步状态或偏差、Windows 偏差、或任何有效磁盘容量对（同一挂载/卷的可用或剩余字节与正数总容量），也告警 Linux NTP 失步、Linux 文件系统统计失败、偏差超过 `0.5s`/`2s`、剩余空间低于 `15%`/`8%`。另核对 W32Time 同步状态；偏差为零不能单独证明同步。
3. **异机公网 HTTPS 与证书探测：** 使用异机 Blackbox Exporter 或独立拨测，检查公网 `/login` 的 HTTP `200`、预期内容和证书剩余有效期（`< 14 天` warning、`< 7 天` critical），保留独立通知路径。Blackbox 规则区分探测失败、已配置目标的样本缺失、以及探测成功但缺少证书有效期指标。不要只认任意重定向后的 `200`。
4. **LAS SSO 采集完整性：** 同时加载 SSO 仓库自有 `las-sso-alerts.yml`，保留 `LasSsoTargetMissing`（`absent_over_time`）和 `LasSsoSnapshotMetricMissing`（`up == 1 unless ...`）。多实例部署须逐个核对预期的 SSO 实例。

保留采集模板的 `job` 和稳定 `instance` 标签。按 Linux 的 `mountpoint` 或 Windows 的 `volume` 核对实际数据库数据/WAL 目录、备份和 LASLOG 私有文件卷，不能只看根盘。对照实际导出名称检查过滤项（Linux 虚拟文件系统和 `/boot` 子挂载；Windows `HarddiskVolume*`）。未部署的操作系统没有采集任务是正常的。如果某个目标被从配置移除而同组仍有目标，或某个必需的挂载完全停止上报而其他卷仍提供容量数据，规则无法推断缺失。上线前及配置变更后在内网比对预期目标、卷与实际标签；需要无人值守检测时，针对每个预期标签补充站点级缺失规则。

## 主机时间错误时

保持入口隔离，暂停受影响的授权及不可逆清理，检查网站、数据库、身份服务和代理主机的 UTC 同步。时钟跳变本身不会锁住或重启 LASLOG，就绪 200 不代表时钟准确。恢复可信 UTC 后核查提前或延后的到期和实际执行结果，再开放。已提交的撤销、已使用的操作、已关闭记录不会因校时重新开放；不要回档安全数据以恢复流量。

## 私有文件存储与传输

受保护的 LASLOG 服务日志每个存储维护间隔（默认 15 分钟）输出一条 `private_content_storage_snapshot` 汇总，不逐文件记事件。仅通过受限运维日志收集通道采集。固定分类包括当前及最大上传、普通和派生下载并发，累计完成/失败、全局/主体拒绝、应用处理字节和累计耗时（纳秒），以及派生任务队列和结果。下载字节是 LASLOG 读取的表示字节，不证明浏览器收齐；进程重启重置计数。个别主体触发自身限制不应触发全站告警。

快照还包括卷总容量与可用容量、按所属域及已识别图片/其他或未分类分组的原件元数据、待删除原件数量和字节，以及上次完整轮转观察到的派生件数量和物理字节（首次轮转前未知）。轮转结果不是事务级实时清单、配额或主机磁盘监控替代品。快照不含主体或文件标识；当前有资格的平台管理员可在[文件与存储](../community-workspace.md#文件与存储)查看当前读数，运维采集和告警仍独立。没有公开遥测接口或时序库。

- **存储不可用或样本缺失：** 核对 `readiness`、最近 `private_content_storage_snapshot` 的时间，以及受限服务日志中的 `Work maintenance pending; required state unavailable`。判断新鲜度时计入实际维护间隔、任务耗时和采集延迟；缺失不等于用量为零。遇到 `ready=false` 或无用量读数，核对 PostgreSQL、预期挂载、可用容量、LASLOG 服务账号权限及配置的存储标识。标识或完整性不确定时保持受影响写入隔离，不新建替代存储、不手工删除文件、不绕过就绪检查。
- **存储无进展：** 对比同一进程代次的多次新样本。检查持续传输饱和是否伴随全局拒绝或失败增长，以及派生任务长期排队却未完成或跳过。待删除数量/字节持续不降或增长时，对照多轮清理检查挂载、权限和数据库写入。队列持平不一定停滞（新增可能抵消完成）；旧轮转总数不是清理计数。恢复后确认新样本和积压消退，不能把重启归零视为恢复。

## 站内消息投递

当前有资格的平台管理员可打开「运行与审计 → 消息投递」（`/admin/delivery`），这里只核对投递分组，不查看收件人的信箱。对比同一实例的新读数：最近批次时间和结果、成功/失败数、最早待投递时间，以及按来源和故障码分组的延迟与下次重试。无待处理消息且最近空批次正常完成属于健康空闲；仅有延迟项可能仍在退避。已到重试时间的消息跨多个实际工作周期仍待处理，且最早积压持续变旧或无成功投递时，核对 `Notification delivery tick unavailable`、数据库和最近批次结果。部分失败不代表其他组无进展；批次时间新鲜也不代表投递成功。`Project task reminder tick unavailable` 属于提醒生成故障，投递积压为空不能排除它。

排除原因后让有界工作线程自行重试，核对到期积压和最老条目的年龄下降或恢复基线。不要重放原业务命令或改写/删除 Outbox 行来强行投递。写入站内信箱不证明用户已读，也不证明外部告警已送达。只使用受限服务日志和现有授权页面核查；不增设 Prometheus 序列或公开路由。

### 小规模隔离容量演练

以下是示例夹具规模和验收条件，不是生产容量或 SLA。只用一次性数据库和存储根目录，不接入现有站点或外部账号。

- **站内投递：** 分两轮，每轮提交 12 条意图（6 个事件 × 2 个收件人），两个工作线程每次最多各取 4 条。锁住一行，让两个线程处理互不重叠的批次，再释放锁，不重启。每轮待投递数应为 `12 → 4 → 1 → 0 → 0`，总计 24 条不同的「事件、收件人」回执。核对退避中的条目仍待处理，到时只投递一次。空闲时新空批次正常完成、无最早待投递时间，既有回执 ID 和保留起点不变。
- **存储：** 用 257 个单字节原件跨过启动核验的 256 对象批次边界，确认最后一个对象损坏时完整核验不就绪。以测试输入模拟 4 KiB 保留量和 1 KiB 请求：低于恰好可容纳的容量时拒绝；已有预留时拒绝竞争请求，释放后可用。读取持有期间不得删除该文件，释放后可以删除，活动许可和预留字节须归零。不要填满宿主机磁盘或修改真实配额。
- **内存：** 预热 256 次许可循环后，再做 4 轮、每轮 1,024 次上传/下载许可循环，在空闲时记录 JVM 堆用量。此小规模示例中，较预热后样本增长超过 4 MiB 时调查。这是复核阈值，不是容量通过门槛、RSS 测量、持续 I/O 基准或无泄漏证明。

一次在 Windows、Java 21 和 PostgreSQL 18.4 上的本地演练中，两轮分别用约 46 和 51 毫秒排空至可验证的健康空闲，不计准备数据与启动时间。一次投递确认写入失败后，三条意图仍待处理且没有写入信箱；另一次重试检查中，延迟意图到期才投递，修复时保留原回执。多批次清单和容量检查通过，四个堆样本均未超过预热后基线。这些结果不证明目标环境容量或告警收件。

## 3. 配置校验与上线验收

1. **在监控主机静态校验**（将示例中的 `/etc` 路径替换为实际部署文件；全部退出码 `0` 后再启动或重载）：
   ```sh
   promtool check config /etc/prometheus/prometheus.yml
   promtool check rules /etc/prometheus/laslog-alerts.yml
   promtool test rules /etc/prometheus/laslog-alerts.test.yml
   amtool check-config /etc/alertmanager/alertmanager.yml
   ```
2. **采集核对：** 在内网 Prometheus 确认两个 LASLOG `probe_success` 均为 `1`，Linux 上报 `node_timex_sync_status == 1`、各主机 UTC 偏差小，且预期卷有有效容量对。确认 HTTPS 同时有 `probe_success == 1` 和证书有效期，LAS SSO 抓取和快照新鲜。单独核对受限文件存储和消息投递读数。
3. **上线前告警演练：** 不缩短规则 `for`，在隔离目标验证健康抓取但缺少采集器指标、单个 HTTPS 探测失败或缺失而其他目标健康、以及就绪 `503` 不触发自动重启。通过真实收件渠道验证 `pending → firing → 值班人实际收到通知 → resolved`。`promtool` 测试只验证规则求值，不证明收到通知或目标环境已覆盖。
4. **备份与恢复：** 数据库健康指标不等于可用备份。按[备份和恢复手册](recovery.md)在隔离环境演练实际恢复并记录结果。
