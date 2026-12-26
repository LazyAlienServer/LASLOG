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
| [`deploy/monitoring/laslog-alerts.yml`](../../../deploy/monitoring/laslog-alerts.yml) | 正式告警规则：LASLOG `readiness`/`liveness` 与样本缺失、宿主机 NTP 与磁盘、公网 HTTPS/证书、LAS SSO 目标消失与快照指标缺失（与 SSO 仓库既有 7 条规则互补，不重复） |
| [`deploy/monitoring/laslog-alerts.test.yml`](../../../deploy/monitoring/laslog-alerts.test.yml) | `promtool test rules` 规则单元测试 |

## 2. 必须覆盖的四项监控

1. **LASLOG 独立健康探针：** 通过内网 Blackbox Exporter 分别监测 `readiness`（聚合 `readinessState`、`db`、`workStorage`）与 `liveness` 返回 HTTP `200`，并配置 `absent_over_time` 防止探针消失。**不得将 `readiness` 503 自动接入重启脚本**（真实重启会按 [ADR-0024](../../../specs/zh-CN/adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md) 终止旧本地登录）。
2. **宿主机 UTC 与磁盘（单实例 V1 前提）：** 在运行 LASLOG、LAS SSO、PostgreSQL 和 Velocity 的宿主机安装 `node_exporter`（Linux，启用 `timex` 和 `filesystem`）或 `windows_exporter`（Windows，启用 `time` 和 `logical_disk`）。如果四项服务共用一台主机，仅安装一个 exporter 即可。重点告警 NTP 失步、偏差超过 `0.5s` / `2s` 及数据库/私有文件存储卷剩余空间不足。
3. **异机公网 HTTPS 与证书探测：** 在独立于业务宿主机的网络部署 Blackbox Exporter 或独立拨测服务（如 Uptime Kuma），检查公网 `/login` 的 HTTP `200`、预期页面内容和证书剩余有效期（`< 14 天` warning、`< 7 天` critical），并配置独立通知或心跳防业务机断电失联。不要只认任意重定向后的 `200`。
4. **LAS SSO 采集完整性：** 除加载 SSO 仓库自有 `las-sso-alerts.yml` 外，保留 `LasSsoTargetMissing`（`absent_over_time`）与 `LasSsoSnapshotMetricMissing`（`up == 1 unless ...`），避免目标被误删或指标缺失时静默无告警。若扩展为多实例，应按稳定 `instance` 标签逐一校验。

## 主机时间错误时

保持入口隔离，暂停受影响的授权及不可逆清理，检查网站、数据库、身份服务和代理主机的 UTC 同步。时钟跳变本身不会锁住或重启 LASLOG，就绪 200 不代表时钟准确。恢复可信 UTC 后核查提前或延后的到期和实际执行结果，再开放。已提交的撤销、已使用的操作、已关闭记录不会因校时重新开放；不要回档安全数据以恢复流量。

## 私有文件存储与传输

受保护的 LASLOG 服务日志每个存储维护间隔（默认 15 分钟）输出一条 `private_content_storage_snapshot` 汇总，不逐文件记事件。仅通过受限运维日志收集通道采集。固定分类包括当前及最大上传、普通和派生下载并发，累计完成/失败、全局/主体拒绝、应用处理字节和累计耗时（纳秒），以及派生任务队列和结果。下载字节是 LASLOG 读取的表示字节，不证明浏览器收齐；进程重启重置计数。个别主体触发自身限制不应触发全站告警。

快照还包括卷总容量与可用容量、按所属域及已识别图片/其他或未分类分组的原件元数据、待删除原件数量和字节，以及上次完整轮转观察到的派生件数量和物理字节（首次轮转前未知）。轮转结果不是事务级实时清单、配额或主机磁盘监控替代品。快照不含主体或文件标识；当前有资格的平台管理员可在[文件与存储](../community-workspace.md#文件与存储)查看当前读数，运维采集和告警仍独立。没有公开遥测接口或时序库。

## 3. 配置校验与上线验收

1. **在监控主机静态校验**（将示例中的 `/etc` 路径替换为实际部署文件；全部退出码 `0` 后再启动或重载）：
   ```sh
   promtool check config /etc/prometheus/prometheus.yml
   promtool check rules /etc/prometheus/laslog-alerts.yml
   promtool test rules /etc/prometheus/laslog-alerts.test.yml
   amtool check-config /etc/alertmanager/alertmanager.yml
   ```
2. **采集核对：** 在仅限内网访问的 Prometheus 确认 `probe_success{job="laslog-readiness"} == 1`、`probe_success{job="laslog-liveness"} == 1`、宿主机 `node_timex_sync_status == 1` 且偏差在毫秒级，以及 `las-sso` 抓取与快照新鲜度正常。
3. **真实告警与目标消失演练：** 不缩短规则 `for` 延迟，在隔离目标上实测 `pending -> firing -> 值班人实际收到通知 -> resolved`；移除测试目标实测 `absent_over_time` 触发；模拟 LASLOG `readiness` 503 确认独立告警且未触发自动重启。
4. **备份与恢复：** 数据库健康指标不等于可用备份。按[备份和恢复手册](recovery.md)在隔离环境演练实际恢复并记录结果。
