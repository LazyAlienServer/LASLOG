# Deploying and recovering independent browser sessions

[中文](../zh-CN/operations/independent-browser-sessions.md) · [0.2.0-rc.2 candidate guide](../releases/0.2.0-rc.2.md#english) · [Runbook (Chinese)](../zh-CN/operations/runbook.md) · [Session architecture](../../specs/browser-session.md) · [Legacy 0.1.0-rc.1 configuration migration](#migrating-rc1-sso-configuration)

## Preparing a new Linux website

This section is for the **bundled managed container installer without LASDeploy**. Use it only with the matching verified ZIP, image archive and image ID. Verify them as described in the [candidate guide](../releases/0.2.0-rc.2.md#english). Without a matching image use the [standalone host JAR](../zh-CN/operations/runbook.md#独立新装). As the non-root deployment user, extract to `<new-root>/release`; the user-owned `0700` root must contain only `release` at this point. Prepare the [databases, volume, certificates and registration](../zh-CN/operations/runbook.md#1-核验制品准备数据库和登录登记) first. For an older bundle use its own instructions.

Save the following as `/srv/las-private/inputs/website-answers.json` outside the installation root with mode `0600`. Replace the example names, paths, UUID and owner with real values. Use bare hostnames, not URLs, and supply paths, never credentials:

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

See `release/deploy/configure.toml` for the fields. Omit `ledger_owner` if the ledger already exists. `site` defaults to `las` and determines the Compose project name. `idle_days` and `absolute_days` default to `14` and `30`; match the handoff. `minecraft.enabled` and its dependent `minecraft.activity` default to `false`. Use actual JSON booleans and integers, not strings. Only with the gateway enabled, set `minecraft.waiting_server` to use a registered waiting server; otherwise use Limbo with its required plugin.

Start in the verified download directory and change to the new installation root:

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

`check` writes nothing; `prepare` generates operator commands. Neither connects to databases or starts services. Follow the [managed-container steps](../zh-CN/operations/runbook.md#托管容器): `./install-ledger --confirm clean-install` **only** for a confirmed blank ledger with a configured owner; then `./prepare-site && ./load-image && ./publish-static`. Before `./start && ./health`, keep encrypted off-host copies of configuration, secrets and storage/ledger identities. Verify the running container and static files with `"${website[@]}" doctor "${image_args[@]}"` (no stdin or `--image`). Review [HTTPS and login checks](../zh-CN/operations/runbook.md#接入-https-并验证) and [first administrator activation](../zh-CN/operations/runbook.md#首位管理员与受限恢复) before opening traffic. Do not rerun installation for a normal start.

Managed startup requires a Linux non-root deployment account with authorized access to the local Docker socket and a daemon without UID/GID remapping. A preflight refusal does not attempt startup. Once the Compose startup phase begins, an error or interruption does not establish that the container is stopped, even if health was reported. Keep ingress closed and [inspect or stop only the matching project](../zh-CN/operations/runbook.md#托管容器); never reinitialize to retry.

### Optional: provision empty databases for a new site only

If authorized to create databases and dedicated roles on existing PostgreSQL 18.4 primaries, use the bundled helper or follow [manual database setup](../zh-CN/operations/recovery.md#显式新装). Provisioning creates two empty databases and four new roles. It neither installs the ledger schema nor starts the application. **Do not use it for an existing site, upgrade, rollback or recovery.**

Independently verify each database cluster's `system_identifier`, numeric loopback endpoint and maintenance database. One cluster uses the same literal host and port and the same ID for both profiles. Two clusters need distinct endpoints and independently verified IDs; two endpoints with the same ID could be clones. Outside the extracted bundle and site root, create a `0600` service file with exactly `[laslog_business_provision]` and `[laslog_ledger_provision]`. Each has only `host`, `port`, `dbname` (an existing maintenance database), `user` and `passfile`. Use a separate `0600` passfile with one exact match per service. Use stock PostgreSQL 18.4 `psql` and SCRAM authentication.

Each operator login needs `CREATEDB`, `CREATEROLE` and permission to read `pg_control_system()`; it need not be a superuser. It owns the databases it creates and retains only the standard creator membership, without inheriting or assuming a new role. The automated path requires management connections without statement logging, SQL sampling, debug trees or preloaded instrumentation. The helper must already be able to inspect PostgreSQL's protected logging settings (for a non-superuser, effective `pg_read_all_settings`). The stock `psql` password command keeps plaintext out of SQL; the credential transaction requires an existing `log_min_error_statement=panic` or permission already available to set it for that transaction only. The tool does not change global settings, audit policy or grants. Use manual provisioning if prerequisites are not met; do not broaden access or disable auditing to use the helper. The separate ledger installer explicitly assumes the `NOLOGIN` owner without inheriting it. Only the two runtime logins enter application configuration.

The helper refuses any target cluster with a connectable database granting `CONNECT` to `PUBLIC`, including default grants on `postgres` or `template1`. It does not change those databases, their owners or privileges, or rely on login rules to hide access. Keep the existing policy and use the manual route if this condition is not met. Review and delivery recheck that the new identities own no other databases and cannot connect to other connectable databases.

From the extracted release root, set `PSQL` to the canonical absolute executable, `ADMIN_SERVICE` to the protected service file and `DB_OUTPUT` to a new durable directory under an operator-owned `0700` parent, outside Git, the bundle, installation, public, works and temporary directories. `BUSINESS_CLUSTER` and `LEDGER_CLUSTER` are the independently witnessed identifiers.

Automatic provisioning requires Linux atomic no-replace rename. `plan` checks system support without writing files. Before creating a role or database, the helper publishes its first private progress file on the actual durable filesystem using the same mechanism as the handoff. Use manual provisioning if that filesystem does not support it.

```bash
inputs=(--psql "$PSQL" --admin-service-file "$ADMIN_SERVICE" --output "$DB_OUTPUT")
targets=(--business-system-id "$BUSINESS_CLUSTER" --ledger-system-id "$LEDGER_CLUSTER")
python3 -B deploy/database/provision.py plan "${inputs[@]}" "${targets[@]}"
# Independently verify the maintenance endpoints, databases, roles, privilege scope and output directory before confirming.
python3 -B deploy/database/provision.py apply "${inputs[@]}" "${targets[@]}" --confirm create-new-site
```

`plan --help` and `apply --help` list optional names for the new databases and roles; use the same values for both commands. After success, use `psql`, `service_file`, `ledger_id` and `ledger_owner` from the private `provisioned.json` in the new-site answers. Separately confirm `install-ledger --confirm clean-install` and let the first application startup run Flyway. Do not publish the provisioning directory or copy operator credentials.

For an interactive terminal, `wizard` can use the same preselected `DB_OUTPUT`, or ask for it if `--output` is omitted. Set `RESULT` to a nonexistent absolute filename under a separate operator-owned `0700` directory that also supports Linux atomic no-replace rename. The wizard uses the same validation and confirmation, with a private copy of the four handoff fields for the caller. The durable directory must not overlap the result directory.

```bash
python3 -B deploy/database/provision.py wizard --result "$RESULT" --output "$DB_OUTPUT"
```

After interruption or partial failure, retain the private directory and actual database state. Do not run `apply` again, drop objects or change passwords. Read-only `review` checks current identities against recorded checkpoints and lists the remaining stages; it never adopts a name collision, unexplained partial object or unknown commit. Review the evidence and copy only the value after `PROVISION_REVIEW=` to the `PROVISION_REVIEW` variable for this one resume:

```bash
python3 -B deploy/database/provision.py review "${inputs[@]}"
python3 -B deploy/database/provision.py resume "${inputs[@]}" --review "$PROVISION_REVIEW" --confirm resume-new-site
```

If the databases are complete and only the durable handoff is missing, `resume` rechecks and publishes just that file, with `0600` permissions and no replacement. If the wizard's separate result was not delivered but the durable receipt exists, keep it and use its four fields in the manual handoff. If the evidence is inconclusive, keep the targets isolated and investigate; never edit a checkpoint to force continuation.

## Staging an upgrade of an existing website

For a site on published `0.2.0-rc.1` (V105) or `0.1.0-rc.4` (V88), use this tool only with unchanged managed settings, a configuration descriptor, the original deployment account and the same-build target image. Use the `/release` layout and verified image arguments above. Pass the old installation root containing `website.json`, initialized `config/` and `release/` as `--previous-root`, not its `release/` subdirectory. Keep the site's bindings, database, ledger, storage, session settings and Minecraft configuration. Without these managed prerequisites, use the [manual upgrade](../zh-CN/operations/runbook.md#升级已有站点).

Give the complete nonsecret inputs in a separate external `0600` answers file. The example retains a nondefault site with Minecraft, activity and a registered waiting server. Replace the identifiers, domains, periods, paths and UUID with the old site's values; choose a different, nonexistent `web_root` with an existing parent. Omit the gateway's dependent fields if disabled; omit the waiting server when using Limbo. Do not supply `ledger_owner`, `handoff`, `service_file` or `tls_key`.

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

Migration verifies the old settings and storage identity, preserves the keys and writes only to the new root. Configuration formats 1 and 2 are not database or release versions: only unchanged delivered settings are eligible. The command does not connect to databases, import an image, publish files or start services. If the managed checks fail, review the settings and use the manual route rather than rewriting managed files or initializing a new ledger. Legacy LASLOG `0.1.0-rc.1` and `0.1.0-rc.2` do not have a configuration descriptor; they must first reach the published 0.1.0-rc.4 V88 following its [pinned guide](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/zh-CN/operations/runbook.md#升级已有站点).

Do not run `prepare-site` or initialize a ledger for an upgrade. Stop and fence writers, preserve the paired business database and private volume, and independently verify the latest ledger before following the [candidate upgrade path](../releases/0.2.0-rc.2.md#english). Complete official RC1 V105 does not run any offline hops; official RC4 V88 must finish the [four offline hops](project-governance-impact.md#packaged-offline-upgrade-from-rc4-v88) before starting. After switching, check the healthy container's image, account, actual configuration mounts and storage with `doctor`, then check public HTTPS, login and revocation. Keep the prepared root in place.

## Deployment gate

1. Verify the [0.2.0-rc.2 candidate artifacts](../releases/0.2.0-rc.2.md#english) and follow the matching upgrade path if the site already exists. LAS SSO and the embedded SDK stay at `0.1.0-rc.3` (SSO database V20). Keep writers stopped; verify the paired backup, complete business history and latest ledger replay. Do not use `repair`, change checksums or install SSO or reference BFF migrations. Preserve revocation epoch, existing progress and keys; do not import a shadow ACK or convert old cookies.
2. Ask the LAS SSO administrator to approve and read back three separate registrations:
   - **Browser login** (first-party confidential client, `client_secret_basic`, scopes `openid,profile`): exact callback `https://community.example.org/login/oauth2/code/las-sso`, post-logout `https://community.example.org/logged-out`, and session-required Back-Channel Logout (BCL) `https://community.example.org/internal/oidc/backchannel-logout`. Replace the example domain with the real website domain.
   - **Eligibility queries** (`service-access`): dedicated credentials, approved HTTPS query base and the same issuer. Login alone does not grant community access.
   - **Session revocation sync**: separate machine credentials and independently verified `security-epoch`; the recipient is the browser client ID. Do not reuse credentials or guess the epoch.

   For managed setup, choose 「应用登记与接入文件」 in LASDeploy RC1 (「应用接入」 in grouped menus), then 「用已安装的助手导出 LASLOG 私有交接」. Export `laslog-sso.json` from the actual registration [readbacks](https://github.com/LazyAlienServer/LASDeploy/blob/lasdeploy-v0.1.0-rc.1/README.md#a--身份服务). Transfer it as a protected `0600` file, never use a registration plan or generic OIDC export, and never send the issuer's signing private key. For manual configuration, use the [external SSO template](../../back-end/laslog-server/config/bff.yml.example). `laslog.sso.enabled=true` also starts sync automatically. Under `laslog.sso.revocation-sync` supply the dedicated `client-id`, `client-secret` and verified `security-epoch`. Missing or mismatched required settings prevent startup. Keep the code-exchange timeout, enable `laslog.sso.security-state.enabled`, `laslog.sso.backchannel.enabled` and `laslog.sso.revocation.enabled`, and keep BCL replay retention of at least three minutes and the known-token revocation settings. LASLOG does not keep OAuth access or refresh tokens for continued use. Verify issuer signing/JWKS trust, sync and reconciliation coverage and capacity, recovery inputs, UTC and alert delivery.
3. The template sets `laslog.sso.session.idle-timeout` to `P14D` and `laslog.sso.session.absolute-timeout` to `P30D`, overridable with `LASLOG_SSO_SESSION_IDLE_TIMEOUT` and `LASLOG_SSO_SESSION_ABSOLUTE_TIMEOUT`. `P90D` absolute is optional after retention, outage exposure and capacity review. If the properties are omitted, the SDK defaults to two hours idle and 24 hours absolute. The login page preselects persistence; users may clear it. `persist=true` requests a persistent cookie and cannot extend either server deadline. Record only durations and configuration provenance, not secrets or the complete effective environment. In isolation, check that missing or mismatched revocation sync settings and a `legacy` SDK session-mode selector prevent startup. Verify committed progress and affirmative ACK (or matching verified zero HEAD), restart, late callbacks, revocation, catch-up and restore. Keep login-bound password proof and current machine/game checks in the verification. Ordinary process restart ends the prior local login and does not require epoch rotation.
4. Before issuing long logins, set the audience's OP `c2_recipients.max_session_absolute_days` (default 14) to cover the RP lifetime. At issuance the immutable retained participation covers original authorization-code expiry plus that maximum plus one hour. The initial signed ID Token's `las_participation_retain_until` is that stored deadline rounded down to UTC seconds; invalid or insufficient coverage refuses login even if policy is later increased. Only the historical 14-day contract allows a missing claim from an older OP. Do not lower the floor for an old SDK that does not check the claim; current reductions do not shorten old participations. The unmatched BCL guard covers 90 days plus one hour independently of current policy; revocation event history has a separate 30-day window. Neither ACK nor OAuth token expiry is evidence that a participation can be discarded.
5. Switch the web client and server together. Invitation redemption rejects `qq` even when null. Check independent suppression replay, both avatar sizes, reconciliation capacity and lag for inactive accounts, and current game and machine authority. See the [recovery procedure (Chinese)](../zh-CN/operations/recovery.md#人员资料与邀请权益).

Healthy revocation propagation is distinct from complete loss of communication. In a full outage an unobserved remote revocation can remain unknown until the remaining idle deadline (without qualifying activity) or remaining original absolute deadline (with activity). Longer sessions trade fewer OIDC trips for that exposure; they do not lengthen password proof or bypass business authorization.

### Migrating RC1 SSO configuration

These keys are from legacy LASLOG `0.1.0-rc.1`, not the `0.2.0` series. Follow the [published 0.1.0-rc.4 upgrade guide](https://github.com/LazyAlienServer/LASLOG/blob/v0.1.0-rc.4/docs/releases/0.1.0-rc.4.md#已有站点) to reach V88 first. Move external YAML and environment variables together; the newer software does not read the old keys as aliases.

| 0.1.0-rc.1 YAML | Newer YAML |
| --- | --- |
| `laslog.bff.*` | `laslog.sso.*` (same names for browser login settings) |
| `las.sso.client.session-idle-lifetime`, `las.sso.client.session-absolute-lifetime` | `laslog.sso.session.idle-timeout`, `laslog.sso.session.absolute-timeout` |
| `laslog.formal-stream.*` | `laslog.sso.revocation-sync.*`: `machine-id` → `client-id`, `machine-secret` → `client-secret`, `baseline-epoch` → `security-epoch`; `timeout`, `poll-interval`, `page-size` and `pages-per-poll` keep their names. Remove `enabled`, `issuer` and `recipient`; setting them under `revocation-sync` is also rejected. |
| `laslog.sso-access.*`, `laslog.sso-reconciliation.*`, `laslog.sso-backchannel.*`, `laslog.sso-revocation.*`, `laslog.security-state.*` | `laslog.sso.access.*`, `laslog.sso.reconciliation.*`, `laslog.sso.backchannel.*`, `laslog.sso.revocation.*`, `laslog.sso.security-state.*` respectively. Keep their separate `enabled` settings. |
| `las.sso.client.session-mode` | Remove it entirely. There is no operator-selectable SDK session mode. |

For the template, change `LASLOG_BFF_*` to `LASLOG_SSO_*`, except `LASLOG_BFF_IDLE_LIFETIME` and `LASLOG_BFF_ABSOLUTE_LIFETIME`, which become `LASLOG_SSO_SESSION_IDLE_TIMEOUT` and `LASLOG_SSO_SESSION_ABSOLUTE_TIMEOUT`. Change `LASLOG_FORMAL_STREAM_*` to `LASLOG_SSO_REVOCATION_SYNC_*` with the field changes above. Change `LASLOG_BACKCHANNEL_*`, `LASLOG_REVOCATION_*` and `LASLOG_CUSTODY_*` to `LASLOG_SSO_BACKCHANNEL_*`, `LASLOG_SSO_REVOCATION_*` and `LASLOG_SSO_SECURITY_STATE_*` respectively. Existing `LASLOG_SSO_*` variables keep their names.

Keep the **same registered issuer and recipient**: preserve `laslog.sso.issuer` and the browser `laslog.sso.client-id` so the sync automatically selects the same registration. Keep the verified epoch and committed checkpoints. Do not re-enroll the recipient, reset the cursor or rotate the epoch just to change configuration names.

### Before opening the people directory

Automatic avatar maintenance introduced in LASLOG `0.1.0-rc.4` remains enabled with onboarding. After independent suppression replay, the application fills missing 64×64 thumbnails, verifies both sizes and enforces the non-null constraint. Subsequent starts check the constraint without rescanning images. When restoring a finalized database, set `laslog.profile.avatar.reverify=true` for the recovery start and remove it after verification.

Wait for `Avatar reads ready`, then check the directory, person details and both avatar sizes with an authorized account. Until then these reads, your own thumbnail and work/named-ballot avatars can return `503 AUTHORIZATION_STATE_UNAVAILABLE` even when site readiness is up. Editing your own profile and reading your own standard image still use ordinary permissions. For `SQLSTATE 42501`, check table ownership and alteration rights on `laslog.profile_avatars`, not superuser access. For `invalid stored image`, investigate the damaged image; do not bypass validation or fall back to the standard image. The job retries automatically.

**Published RC3 only:** generated configurations do not start the job. Use the [manual host JAR path](../zh-CN/operations/recovery.md#人员资料与邀请权益) and keep `laslog.profile.avatar.backfill-enabled=true` in a separate protected configuration on every start. Do not edit installer-owned files or reinitialize a site. Remove the obsolete switch when upgrading; `false` does not disable automatic maintenance.

In the business database, allow up to 320 KiB per standard PNG plus 24 KiB per thumbnail (about 336 MiB per 1,000 pairs, excluding PostgreSQL overhead, WAL and backups). The 2 MiB upload limit is not the stored size.

On a backup restore only, use `laslog.onboarding.restored-backup=true` to close unverifiable pending bundles before automatic activation resumes. Remove it from normal startup after verification. Restart alone invalidates the previous generation of browser logins; it does not require an epoch rotation.

## Recovery and rollback

Same-epoch history gaps require a verified recipient/epoch snapshot manifest, digest, fixed cut and complete pages under the fence. Confirm the snapshot ID and consume and explicitly ACK the verified contiguous suffix. Never treat the baseline ACK as evidence that all past business effects executed.

A different epoch after an OP restore requires a separately reviewed offline rotation, not a retry, a browser/admin action or a reset of one database. Keep ingress shut, stop RP web instances, consumers, workers and other writers, prevent reconnections and disconnect other target DB clients. Use the normal isolated maintenance identity, not an elevated application credential. Independently verify the exact issuer/recipient, externally witnessed old and new epochs, current signing keys (reject retired keys), verified new HEAD floor/tail, backup identity/freshness, reconciled terminal inventory and current independent suppression ledger. Agreement between restored databases or an empty HEAD is not proof of freshness. Retain off-host reviewed evidence, including SHA-256 values for the approved evidence record, backup, new signing public key in DER SubjectPublicKeyInfo and sorted canonical lowercase terminal UUIDs (ASCII LF after each; empty bytes only for a verified empty inventory).

With the old scope already fenced and V85 present, compare all observed revocation sync and `service-access` barrier generations, fence, progress and suppression values with the reviewed maintenance record. Run the [offline epoch rotation SQL](../../tools/recovery/rotate-formal-epoch.sql) with those exact reviewed inputs using a secure PostgreSQL service profile. Failure rolls back; if the outcome is unknown, read current state and the immutable retirement audit before attempting anything else. The operation retires the old epoch and ends prior issuer logins and proofs without undoing deletion or copying old progress. A same-epoch recovery in progress is not a rotation candidate. Reconcile current `service-access` eligibility separately; repeat for every enrolled RP recipient before reopening issuer traffic.

### Offline rotation command

For an extracted release, use the [packaged offline rotation command](../zh-CN/operations/recovery.md#解压包内的恢复入口) with its reviewed JSON evidence file (no credentials in that file). The equivalent SQL below runs from the LASLOG repository root only after isolation and independent review. Read the existing `formal_streams` and `sso_access_epoch_barrier` rows and the singleton `suppression_checkpoint` under isolation. The `legacy_*` names refer to the `service-access` eligibility barrier, not a browser session mode. `legacy_epoch` may be empty only for the unused placeholder; otherwise it must still match the old revocation sync epoch. Do not reconcile eligibility to the new epoch first.

```sh
psql -X -w 'service=isolated_laslog_recovery' \
  -v confirmation=OFFLINE-Reconciled-Formal-Epoch \
  -v issuer="$ISSUER" -v recipient="$RECIPIENT" \
  -v old_epoch="$OLD_EPOCH" -v old_generation="$OLD_GENERATION" -v old_fence="$OLD_FENCE" \
  -v old_applied="$OLD_APPLIED" -v old_acknowledged="$OLD_ACKNOWLEDGED" \
  -v old_oldest="$OLD_OLDEST" -v old_through="$OLD_THROUGH" \
  -v legacy_epoch="$LEGACY_EPOCH" -v legacy_generation="$LEGACY_GENERATION" \
  -v new_epoch="$NEW_EPOCH" -v new_oldest="$NEW_OLDEST" -v new_through="$NEW_THROUGH" \
  -v signing_key_sha256="$SIGNING_KEY_SHA256" -v backup_sha256="$BACKUP_SHA256" \
  -v terminal_inventory_sha256="$TERMINAL_INVENTORY_SHA256" -v evidence_sha256="$EVIDENCE_SHA256" \
  -v ledger_id="$LEDGER_ID" -v ledger_through="$LEDGER_THROUGH" \
  -f tools/recovery/rotate-formal-epoch.sql
```

### Reopening and rollback

Start fenced with the reviewed epoch and current keys; admissions remain closed. Verify fresh contiguous pages from zero, or an authenticated same-epoch snapshot plus contiguous suffix; require committed current effects and affirmative ACK through the current HEAD (or matching verified zero HEAD). The recovery witness is a lower bound, not authority to bypass catch-up. Independently check deletion suppression, application and `service-access` eligibility, game authority and old-login rejection before serving. Never edit fences to reopen or restore an older OP or RP database by itself to undo a committed epoch or security effect.

To withdraw the release, stop admitting new logins, continue session revocation sync, Back-Channel Logout and cleanup until safe drain, and end any live login whose revocability cannot be proved. Preserve committed restrictions, deletions, participations, cursor and proofs of execution. Do not switch back to a legacy login mode, manufacture refresh tokens or resume old browser state. Prefer compatible forward repair. Local verification is not publication or production authorization.

### Isolated local environments

Use a separately registered HTTPS identity provider that supports session revocation sync, and supply the dedicated credentials and verified epoch. The [legacy configuration generator](../../tools/gateway/prepare-local-sso.py), [legacy launcher](../../tools/gateway/start-local-services.py), and [fixed HTTP-OP probe](../../tools/gateway/check-local-sso.mjs) are historical tools for the earlier login system. The two Python tools require `--legacy-op` and use the backend's private `build/local-sso-legacy/` directory. Do not copy their generated configuration or use them to verify independent browser sessions. An externally configured loopback HTTPS edge can still serve generated static files and proxy to an approved LASLOG instance.
