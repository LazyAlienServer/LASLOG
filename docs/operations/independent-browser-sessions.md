# Deploying and recovering independent browser sessions

[中文](../zh-CN/operations/independent-browser-sessions.md) · [Session architecture](../../specs/browser-session.md) · [Release inventory](../releases/0.1.0-rc.1.md) · [RC1 configuration migration](#migrating-rc1-sso-configuration)

## Preparing a new Linux website

For a bundle that includes `deploy/website.py`, verify the ZIP and image against trusted release checksums. For manual setup as a non-root deployment user, extract the bundle into `<new-root>/release`; the user-owned `0700` `<new-root>` must contain nothing else. The portable LASDeploy wizard handles extraction itself and keeps an independent `runtime` for host commands; do not remove it. For manual configuration, use `release/deploy/configure.toml` to supply a flat JSON object on stdin, with actual booleans and integers rather than strings. Provide file paths, not credentials. Omit inactive fields and optional fields you do not set.

```sh
python3 -E -s -B /absolute/new-root/release/deploy/website.py check \
  --image "$IMAGE_ARCHIVE" --image-id "$IMAGE_ID" --image-sha256 "$IMAGE_SHA256" < "$ANSWERS_JSON"
```

Use an absolute image archive path, its `sha256:` image ID, and the archive's 64-character lowercase SHA-256. Replace `check` with `prepare` to generate the local operator commands and configuration. Neither command connects to PostgreSQL, imports the image, publishes the site, or starts services. For a new ledger, initialize it separately; if `ledger_owner` was supplied, use the generated `./install-ledger --confirm clean-install`. With the ledger ready, run `./prepare-site`, `./load-image`, `./publish-static`, `./start`, and `./health` from the new root. Run the Python entry point with `doctor`, `--image-id`, and `--image-sha256` (no stdin or `--image`) to check the prepared installation. Review Nginx and the HTTPS login flow before opening access.

## Staging an upgrade of an existing website

Use the new bundle's `website.py` with the same image arguments, replacing `check` with `migrate --previous-root /absolute/old-root`. The old root is the private deployment directory containing `website.json` and the initialized `config/`, not its `release/` subdirectory. Run as the original deployment user. Keep the existing site, database, ledger, storage and Minecraft settings; omit `ledger_owner` and the private-file answers (`handoff`, `service_file`, `tls_key`). Set `web_root` to an absent path with an existing parent, separate from the old public directory.

Migration verifies the old managed settings and storage identity, preserves the existing keys and writes only to the new root. It does not connect to databases, import an image, publish files or control services. If the checks reject the old configuration, review the deployment rather than recreating the config or ledger. Do not run `prepare-site` or initialize a ledger for an upgrade candidate. Follow the deployment gate before switching traffic or starting the new service against shared data.

## Deployment gate

1. Verify the deployed artifacts against their own checksums. The [RC1 release inventory](../releases/0.1.0-rc.1.md) records the matching OP and pinned SDK `0.1.0-rc.3`, OP database V20 and LASLOG database V88. Verify Flyway history and stop old writers before upgrading. If V79/V80 contain experimental activity migrations instead of people and invitation bundles, stop and preserve the database. Do not use `repair`, rewrite checksums or install OP or reference BFF migrations here. V82 initializes revocation progress only when upgrading from before independent browser sessions. Never import an old shadow ACK or convert an old cookie. Preserve committed progress on an existing revocation subscription.
2. Register exact TLS callback, post-logout and session-required Back-Channel Logout (BCL) URIs. Use the [external SSO template](../../back-end/laslog-server/config/bff.yml.example). `laslog.sso.enabled=true` enables independent browser sessions and starts session revocation sync automatically. The sync uses `laslog.sso.issuer` as the issuer and `laslog.sso.client-id` as the registered recipient. Under `laslog.sso.revocation-sync`, set the dedicated `client-id` and `client-secret` and the verified `security-epoch` supplied with the registration. Do not reuse browser OAuth or `service-access` credentials or guess the epoch. Missing or mismatched required settings prevent startup. Keep `laslog.sso.http-timeout` for the authorization code exchange and enable `laslog.sso.security-state.enabled`, `laslog.sso.backchannel.enabled` and `laslog.sso.revocation.enabled`. Keep BCL replay retention (at least three minutes) and the known-token revocation worker settings. LASLOG does not keep OAuth access or refresh tokens for continued use. Verify signing/JWKS trust, revocation sync and reconciliation coverage and capacity, recovery inputs, UTC and alert delivery before opening ingress.
3. The template sets `laslog.sso.session.idle-timeout` to `P14D` and `laslog.sso.session.absolute-timeout` to `P30D`, overridable with `LASLOG_SSO_SESSION_IDLE_TIMEOUT` and `LASLOG_SSO_SESSION_ABSOLUTE_TIMEOUT`. `P90D` absolute is optional after retention, outage exposure and capacity review. If the properties are omitted, the SDK defaults to two hours idle and 24 hours absolute. The login page preselects persistence; users may clear it. `persist=true` requests a persistent cookie and cannot extend either server deadline. Record only durations and configuration provenance, not secrets or the complete effective environment. In isolation, check that missing or mismatched revocation sync settings and a `legacy` SDK session-mode selector prevent startup. Verify committed progress and affirmative ACK (or matching verified zero HEAD), restart, late callbacks, revocation, catch-up and restore. Keep login-bound password proof and current machine/game checks in the verification. Ordinary process restart ends the prior local login and does not require epoch rotation.
4. Before issuing long logins, set the audience's OP `c2_recipients.max_session_absolute_days` (default 14) to cover the RP lifetime. At issuance the immutable retained participation covers original authorization-code expiry plus that maximum plus one hour. The initial signed ID Token's `las_participation_retain_until` is that stored deadline rounded down to UTC seconds; invalid or insufficient coverage refuses login even if policy is later increased. Only the historical 14-day contract allows a missing claim from an older OP. Do not lower the floor for an old SDK that does not check the claim; current reductions do not shorten old participations. The unmatched BCL guard covers 90 days plus one hour independently of current policy; revocation event history has a separate 30-day window. Neither ACK nor OAuth token expiry is evidence that a participation can be discarded.
5. Switch the web client and server together. Invitation redemption rejects `qq` even when null. Check independent suppression replay, both avatar sizes, reconciliation capacity and lag for inactive accounts, and current game and machine authority. See the [recovery procedure (Chinese)](../zh-CN/operations/recovery.md#人员资料与邀请权益).

Healthy revocation propagation is distinct from complete loss of communication. In a full outage an unobserved remote revocation can remain unknown until the remaining idle deadline (without qualifying activity) or remaining original absolute deadline (with activity). Longer sessions trade fewer OIDC trips for that exposure; they do not lengthen password proof or bypass business authorization.

### Migrating RC1 SSO configuration

Move the external YAML and update environment variables together. The current application does not accept the old keys as aliases.

| RC1 YAML | Current YAML |
| --- | --- |
| `laslog.bff.*` | `laslog.sso.*` (same names for browser login settings) |
| `las.sso.client.session-idle-lifetime`, `las.sso.client.session-absolute-lifetime` | `laslog.sso.session.idle-timeout`, `laslog.sso.session.absolute-timeout` |
| `laslog.formal-stream.*` | `laslog.sso.revocation-sync.*`: `machine-id` → `client-id`, `machine-secret` → `client-secret`, `baseline-epoch` → `security-epoch`; `timeout`, `poll-interval`, `page-size` and `pages-per-poll` keep their names. Remove `enabled`, `issuer` and `recipient`; setting them under `revocation-sync` is also rejected. |
| `laslog.sso-access.*`, `laslog.sso-reconciliation.*`, `laslog.sso-backchannel.*`, `laslog.sso-revocation.*`, `laslog.security-state.*` | `laslog.sso.access.*`, `laslog.sso.reconciliation.*`, `laslog.sso.backchannel.*`, `laslog.sso.revocation.*`, `laslog.sso.security-state.*` respectively. Keep their separate `enabled` settings. |
| `las.sso.client.session-mode` | Remove it entirely. There is no operator-selectable SDK session mode. |

For the template, change `LASLOG_BFF_*` to `LASLOG_SSO_*`, except `LASLOG_BFF_IDLE_LIFETIME` and `LASLOG_BFF_ABSOLUTE_LIFETIME`, which become `LASLOG_SSO_SESSION_IDLE_TIMEOUT` and `LASLOG_SSO_SESSION_ABSOLUTE_TIMEOUT`. Change `LASLOG_FORMAL_STREAM_*` to `LASLOG_SSO_REVOCATION_SYNC_*` with the field changes above. Change `LASLOG_BACKCHANNEL_*`, `LASLOG_REVOCATION_*` and `LASLOG_CUSTODY_*` to `LASLOG_SSO_BACKCHANNEL_*`, `LASLOG_SSO_REVOCATION_*` and `LASLOG_SSO_SECURITY_STATE_*` respectively. Existing `LASLOG_SSO_*` variables keep their names.

Keep the **same registered issuer and recipient**: preserve `laslog.sso.issuer` and the browser `laslog.sso.client-id` so the sync automatically selects the same registration. Keep the verified epoch and committed checkpoints. Do not re-enroll the recipient, reset the cursor or rotate the epoch just to change configuration names.

### Before opening the people directory

In the business database, allow up to 320 KiB per standard PNG plus 24 KiB per thumbnail (about 336 MiB per 1,000 pairs, excluding PostgreSQL overhead, WAL and backups). The 2 MiB upload limit is not the stored size. With old writers stopped and suppression replay complete, enable the bounded avatar worker (`laslog.profile.avatar.backfill-enabled=true`). Keep the worker enabled on normal starts: it opens reads for each process, even if the constraint is already in place. Verify directory, detail and both image sizes separately from readiness. Finalizing the thumbnail constraint requires the appropriate table alteration privilege, not superuser access. For a restored, already finalized database, enable `laslog.profile.avatar.reverify=true` with the worker. Do not substitute the standard image for a missing thumbnail.

On a backup restore only, use `laslog.onboarding.restored-backup=true` to close unverifiable pending bundles before automatic activation resumes. Remove it from normal startup after verification. Restart alone invalidates the previous generation of browser logins; it does not require an epoch rotation.

## Recovery and rollback

Same-epoch history gaps require a verified recipient/epoch snapshot manifest, digest, fixed cut and complete pages under the fence. Confirm the snapshot ID and consume and explicitly ACK the verified contiguous suffix. Never treat the baseline ACK as evidence that all past business effects executed.

A different epoch after an OP restore requires a separately reviewed offline rotation, not a retry, a browser/admin action or a reset of one database. Keep ingress shut, stop RP web instances, consumers, workers and other writers, prevent reconnections and disconnect other target DB clients. Use the normal isolated maintenance identity, not an elevated application credential. Independently verify the exact issuer/recipient, externally witnessed old and new epochs, current signing keys (reject retired keys), verified new HEAD floor/tail, backup identity/freshness, reconciled terminal inventory and current independent suppression ledger. Agreement between restored databases or an empty HEAD is not proof of freshness. Retain off-host reviewed evidence, including SHA-256 values for the approved evidence record, backup, new signing public key in DER SubjectPublicKeyInfo and sorted canonical lowercase terminal UUIDs (ASCII LF after each; empty bytes only for a verified empty inventory).

With the old scope already fenced and V85 present, compare all observed revocation sync and `service-access` barrier generations, fence, progress and suppression values with the reviewed maintenance record. Run the [offline epoch rotation SQL](../../tools/recovery/rotate-formal-epoch.sql) with those exact reviewed inputs using a secure PostgreSQL service profile. Failure rolls back; if the outcome is unknown, read current state and the immutable retirement audit before attempting anything else. The operation retires the old epoch and ends prior issuer logins and proofs without undoing deletion or copying old progress. A same-epoch recovery in progress is not a rotation candidate. Reconcile current `service-access` eligibility separately; repeat for every enrolled RP recipient before reopening issuer traffic.

### Offline rotation command

Run from the LASLOG repository root only after the isolation and independent review above. The shell variables represent reviewed metadata, not credentials. Read the existing `formal_streams` and `sso_access_epoch_barrier` rows and the singleton `suppression_checkpoint` under isolation. The SQL's `legacy_*` arguments are historical names for the `service-access` eligibility barrier, not a browser session mode. `legacy_epoch` may be empty only for the unused placeholder; otherwise it must still match the old revocation sync epoch. Do not reconcile eligibility to the new epoch first.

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
