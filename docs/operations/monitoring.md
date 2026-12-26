# LASLOG Monitoring and Alerting Guide

[Runbook (Chinese)](../zh-CN/operations/runbook.md) · [Troubleshooting (Chinese)](../zh-CN/operations/runbook.md#排查就绪状态和时钟故障) · [Recovery (Chinese)](../zh-CN/operations/recovery.md) · [中文版](../zh-CN/operations/monitoring.md)

**Boundary:** LASLOG exposes only `/actuator/health/liveness` and `/actuator/health/readiness` (no `/actuator/prometheus`, and `readiness` does not latch host clock steps). Host UTC synchronization, disk capacity, external HTTPS/TLS reachability, and alert delivery are operated **outside the application**. Templates live in [`deploy/monitoring/`](../../deploy/monitoring/); **committed templates do not mean a target deployment is installed or verified**.

## If host time is wrong

Check NTP on the application, database, SSO and gateway hosts before opening traffic. Readiness does not attest to clock accuracy. A clock step alone does not restart or lock LASLOG. If UTC is materially wrong, isolate affected traffic and pause affected jobs. Verify synchronization and review any early or delayed expiry and irreversible work before reopening.

Committed revocations, consumed operations and closed records do not reopen. A real restart invalidates the previous generation of local logins and password proofs; it must not discard accepted security work. Stop the old writer before migrating: old binaries cannot publish SSO observations on the new schema. Do not roll back a binary alone or restore old security data to reopen traffic.

## 1. Repository Templates

With LASDeploy, select its monitoring component or export and merge its configuration into an existing monitoring system. Exporting does not install or start services. For standalone setup, copy the templates from the release ZIP's `deploy/monitoring/` into a private operator directory and replace example hostnames, targets and secret-file paths. Never commit production targets or secrets. Scrape through a private network or approved loopback forwarding; do not expose health probes, SSO metrics or management endpoints to the public internet.

| File | Purpose |
| --- | --- |
| [`deploy/monitoring/prometheus.yml.example`](../../deploy/monitoring/prometheus.yml.example) | Prometheus scrape template for LASLOG private probes, host exporters, LAS SSO private metrics, and off-host HTTPS probes |
| [`deploy/monitoring/blackbox.yml.example`](../../deploy/monitoring/blackbox.yml.example) | Blackbox Exporter template for internal HTTP 200 probes (no redirects) and public HTTPS/TLS checks |
| [`deploy/monitoring/alertmanager.yml.example`](../../deploy/monitoring/alertmanager.yml.example) | Alertmanager routing and receiver placeholder (keeps `send_resolved: true`) |
| [`deploy/monitoring/laslog-alerts.yml`](../../deploy/monitoring/laslog-alerts.yml) | Alert rules for LASLOG readiness/liveness and missing samples, host NTP and disk space, external HTTPS/TLS expiry, and LAS SSO target/metric completeness (complements the 7 rules in the SSO repo without duplicating them) |
| [`deploy/monitoring/laslog-alerts.test.yml`](../../deploy/monitoring/laslog-alerts.test.yml) | `promtool test rules` unit test suite |

## 2. Required Coverage

1. **Independent LASLOG Health Probes:** Probe private `readiness` (`readinessState`, `db`, `workStorage`) and `liveness` separately for HTTP `200` via Blackbox Exporter, paired with `absent_over_time` missing-sample alerts. **Never wire `readiness` 503 to an automatic restart** (a real restart ends prior local logins under [ADR-0024](../../specs/zh-CN/adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)).
2. **Host UTC and Storage (Single-Instance V1 Prerequisite):** Run `node_exporter` (Linux, `timex` + `filesystem`) or `windows_exporter` (Windows, `time` + `logical_disk`) on every host running LASLOG, LAS SSO, PostgreSQL, or Velocity. If all four share one host, install one exporter on that host. Alert on lost NTP sync, clock offset exceeding `0.5s` / `2s`, and low free space on database and LASLOG private work storage volumes.
3. **Off-Host Public HTTPS and TLS Checks:** Run Blackbox Exporter or an independent uptime monitor (such as Uptime Kuma) outside the application host to verify public `/login` HTTP `200`, expected body marker, and TLS certificate expiry (`< 14d` warning, `< 7d` critical) with an independent alert path so host power or network loss still notifies on-call operators. Do not treat arbitrary redirected `200` responses as healthy.
4. **LAS SSO Scrape Completeness:** Load the SSO repo's `las-sso-alerts.yml` alongside `LasSsoTargetMissing` (`absent_over_time`) and `LasSsoSnapshotMetricMissing` (`up == 1 unless ...`) so removed targets or dropped metrics cannot fail silently. Multi-instance deployments must assert per stable `instance` label.

## Private file storage and transfers

The protected LASLOG service log emits one `private_content_storage_snapshot` sample per storage maintenance interval (default 15 minutes), not one event per file. Ingest it only through restricted operator log collection. It contains fixed aggregate categories for active and allowed upload, original and derivative downloads; cumulative admitted completions/failures, global/principal rejections, processed bytes and summed elapsed nanoseconds; and derivative worker queue/results. Download bytes count representation bytes read by LASLOG, not bytes confirmed by a browser. Process counters reset at restart. Do not page on isolated per-principal rejections.

The sample includes volume size and available bytes, metadata totals by owner domain and recognized image/other-unclassified category, pending-deletion original bytes/count and derivative files/physical bytes observed in the last completed sweep (unknown until the first full rotation). A sweep is not a quota, a transactional volume inventory, or a substitute for host disk alerts. The typed snapshot contains no principal or file identifiers. Qualified platform administrators can see the current reading in [Files and storage](../community-workspace.md#files-and-storage); collection and alerting remain separate. There is no public telemetry endpoint or time-series store.

## 3. Validation and Release Verification

1. **Static validation on the monitoring host** (replace the sample `/etc` paths with the files you deployed; require exit code `0` before start/reload):
   ```sh
   promtool check config /etc/prometheus/prometheus.yml
   promtool check rules /etc/prometheus/laslog-alerts.yml
   promtool test rules /etc/prometheus/laslog-alerts.test.yml
   amtool check-config /etc/alertmanager/alertmanager.yml
   ```
2. **Baseline check:** Verify `probe_success{job="laslog-readiness"} == 1`, `probe_success{job="laslog-liveness"} == 1`, `node_timex_sync_status == 1` with millisecond-level offset, and fresh LAS SSO scrapes/snapshots on a private Prometheus endpoint.
3. **Live alert drills:** Without shortening `for` durations, verify `pending -> firing -> real operator receipt -> resolved` on an isolated test target, verify `absent_over_time` by removing a test target, and verify LASLOG `readiness` 503 alerts independently without triggering a restart.
4. **Backups and recovery:** Health probes do not verify backups. Perform isolated restore drills according to the [Chinese recovery guide](../zh-CN/operations/recovery.md).
