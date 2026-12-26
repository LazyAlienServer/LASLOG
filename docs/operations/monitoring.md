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
| [`deploy/monitoring/laslog-alerts.yml`](../../deploy/monitoring/laslog-alerts.yml) | Alert rules for LASLOG readiness/liveness, host UTC and disk capacity, off-host HTTPS and TLS expiry, and LAS SSO scrape completeness; complements the SSO rules |
| [`deploy/monitoring/laslog-alerts.test.yml`](../../deploy/monitoring/laslog-alerts.test.yml) | `promtool test rules` unit test suite |

## 2. Required Coverage

1. **Independent LASLOG Health Probes:** Probe private `readiness` (`readinessState`, `db`, `workStorage`) and `liveness` separately for HTTP `200` via Blackbox Exporter, paired with `absent_over_time` missing-sample alerts. **Never wire `readiness` 503 to an automatic restart** (a real restart ends prior local logins under [ADR-0024](../../specs/zh-CN/adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)).
2. **Host UTC and storage:** Run `node_exporter` (`timex` + `filesystem`) or `windows_exporter` (`time` + `logical_disk`) on each host running LASLOG, LAS SSO, PostgreSQL or Velocity; a shared host needs only one exporter. Alerts distinguish scrape failure from a successful scrape missing Linux synchronization or offset, Windows offset, or any usable disk capacity pair (`available`/`free` and positive size on the same mount or volume). They also cover Linux NTP loss, Linux filesystem stat failure, offset over `0.5s`/`2s`, and free space below `15%`/`8%`. Check W32Time synchronization separately; a zero offset alone does not establish synchronization.
3. **Off-host public HTTPS and TLS:** Use off-host Blackbox Exporter or an independent uptime monitor to verify public `/login` HTTP `200`, the expected body marker, and certificate expiry (`< 14d` warning, `< 7d` critical). Keep an independent notification path. The Blackbox rules distinguish failed probes, missing samples for a configured target, and a successful probe without an expiry metric. Do not count arbitrary redirected `200` responses as healthy.
4. **LAS SSO scrape completeness:** Load the SSO repo's `las-sso-alerts.yml` alongside `LasSsoTargetMissing` (`absent_over_time`) and `LasSsoSnapshotMetricMissing` (`up == 1 unless ...`). Check each expected SSO instance independently in multi-instance deployments.

Keep the scrape template's `job` and stable `instance` labels. Verify the exact database data/WAL, backup and LASLOG private storage volumes by Linux `mountpoint` or Windows `volume`, not just the root drive. Check the exported names against the exclusions (Linux pseudo-filesystems and `/boot` submounts; Windows `HarddiskVolume*`). An empty OS job is valid when that OS is not deployed. The rules cannot infer a target deleted from a job with surviving targets or a required mount that stops reporting entirely while another still reports capacity. Compare the private target and volume inventory with the observed labels before opening traffic and after changes; add site-specific absence checks for each expected label when unattended detection is needed.

## Private file storage and transfers

The protected LASLOG service log emits one `private_content_storage_snapshot` sample per storage maintenance interval (default 15 minutes), not one event per file. Ingest it only through restricted operator log collection. It contains fixed aggregate categories for active and allowed upload, original and derivative downloads; cumulative admitted completions/failures, global/principal rejections, processed bytes and summed elapsed nanoseconds; and derivative worker queue/results. Download bytes count representation bytes read by LASLOG, not bytes confirmed by a browser. Process counters reset at restart. Do not page on isolated per-principal rejections.

The sample includes volume size and available bytes, metadata totals by owner domain and recognized image/other-unclassified category, pending-deletion original bytes/count and derivative files/physical bytes observed in the last completed sweep (unknown until the first full rotation). A sweep is not a quota, a transactional volume inventory, or a substitute for host disk alerts. The typed snapshot contains no principal or file identifiers. Qualified platform administrators can see the current reading in [Files and storage](../community-workspace.md#files-and-storage); collection and alerting remain separate. There is no public telemetry endpoint or time-series store.

- **Storage unavailable or samples missing:** Check `readiness`, the timestamp of the last `private_content_storage_snapshot`, and `Work maintenance pending; required state unavailable` in the restricted service log. Allow for the configured interval, task duration and collection delay. A missing sample is not zero usage. For `ready=false` or missing usage, verify PostgreSQL, the expected mount and free capacity, permissions for the LASLOG service account, and the configured store identity. Keep affected writes isolated if storage identity or integrity is uncertain. Do not create a replacement store, delete files by hand or bypass readiness.
- **Storage not making progress:** Compare multiple fresh samples from the same process generation. Check sustained transfer saturation with global rejections or rising failures, and a persistently nonempty derivative queue with no completed/skipped work. Investigate pending-deletion count/bytes that persist or grow over multiple cleanup runs; check mount/permissions and database writes. A flat queue alone is not evidence of a stall (arrivals may replace completions), and stale sweep totals are not cleanup counters. Confirm recovery with fresh samples and work draining, not merely a reset to zero.

## Inbox delivery

Qualified platform administrators can open **Operations and audit → Inbox delivery** (`/admin/delivery`); this inspects delivery groups, not recipients' inboxes. Compare fresh readings for the same instance: last local batch time/outcome, successes/failures, age of pending work, and delayed work/next retry grouped by source and failure code. A fresh empty batch with no pending work is healthy idle. Pending work that is only delayed may be in backoff. If work due for delivery stays pending across multiple expected worker ticks and the oldest pending work keeps aging or no successes are recorded, check `Notification delivery tick unavailable`, database availability and the last batch outcome. A partial failure can coexist with progress in other groups; a recent batch time alone does not prove progress. `Project task reminder tick unavailable` is a separate reminder-creation symptom; an empty inbox backlog cannot rule it out.

After correcting the cause, let the bounded worker retry; verify due backlog and its oldest age decline or return to baseline. Do not replay the originating business command or rewrite/delete Outbox rows to force delivery. Durable inbox delivery does not prove the user read it, nor external alert receipt. Use the restricted service log and existing authorized diagnostic views only; these checks do not add Prometheus series or a public route.

### Small isolated capacity rehearsal

These are example fixture sizes and acceptance checks, not production limits or an SLA. Use a disposable database and storage root, not an existing site, and run without external accounts.

- **Inbox:** Run two waves of 12 committed intents (6 events × 2 recipients), with two workers limited to 4 intents per call. Hold one row while the workers drain disjoint windows; release it without restarting. Expect pending counts `12 → 4 → 1 → 0 → 0` per wave and 24 unique `(event, recipient)` receipts overall. Check that retryable rows stay pending until eligible and are then delivered once. At idle, a fresh successful empty run has no oldest-pending time and does not change existing receipt IDs or retention anchors.
- **Storage:** Verify 257 one-byte originals across the 256-object startup batch boundary and check that a corrupt last object prevents readiness in full verification. Use a test-only free-space reading for a 4 KiB reserve and 1 KiB requests: reject below the exact fit, block a competing reservation, then admit it when the held reservation releases. A pinned read must survive attempted deletion; after release, deletion must succeed and active permits and reserved bytes must return to zero. Never fill a host disk or change a real quota.
- **Memory:** After 256 warm-up permit cycles, record used JVM heap at idle across four windows of 1,024 upload/download permit cycles each. Investigate a rise over 4 MiB from the warmed sample in this small profile. This is a review threshold, not a pass/fail capacity limit, RSS measurement, sustained I/O benchmark, or proof of no leaks.

In one local rehearsal on Windows with Java 21 and PostgreSQL 18.4, the two waves reached verified idle in about 46 and 51 ms, excluding seed and startup time. A failed acknowledgement left all three intents pending with no inbox writes; a separate retry test kept the delayed intent pending until eligible and preserved the original receipt on repair. The multibatch inventory and capacity checks passed, and none of the four heap samples rose above the warmed baseline. These results do not establish target-environment capacity or alert receipt.

## 3. Validation and Release Verification

1. **Static validation on the monitoring host** (replace the sample `/etc` paths with the files you deployed; require exit code `0` before start/reload):
   ```sh
   promtool check config /etc/prometheus/prometheus.yml
   promtool check rules /etc/prometheus/laslog-alerts.yml
   promtool test rules /etc/prometheus/laslog-alerts.test.yml
   amtool check-config /etc/alertmanager/alertmanager.yml
   ```
2. **Baseline check:** On private Prometheus, verify both LASLOG `probe_success` series are `1`, Linux reports `node_timex_sync_status == 1`, UTC offsets are small, and the expected volumes have valid capacity pairs. Verify HTTPS returns both `probe_success == 1` and expiry and LAS SSO scrapes/snapshots are fresh. Review the protected file and inbox readings separately.
3. **Alert drills before opening traffic:** Without shortening `for` durations, use isolated targets to verify missing collector data on a healthy scrape, a failed or missing HTTPS probe beside a healthy sibling, and readiness `503` without automatic restart. Verify `pending → firing → real operator receipt → resolved` via the actual receiver. `promtool` rule tests exercise evaluation only; they do not establish receipt or target-environment coverage.
4. **Backups and recovery:** Health probes do not verify backups. Perform isolated restore drills according to the [Chinese recovery guide](../zh-CN/operations/recovery.md).
