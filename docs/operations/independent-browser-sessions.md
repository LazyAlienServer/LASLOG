# Deploying and recovering C2 browser sessions

[中文](../zh-CN/operations/independent-browser-sessions.md) · [Session architecture](../../specs/browser-session.md) · [Release inventory](../releases/0.1.0-c2.4.md)

## Deployment gate

1. Verify the LASLOG `0.1.0-c2.5` candidate against its own checksums. The [C2.4 prerequisites](../releases/0.1.0-c2.4.md) still apply: OP and pinned SDK `0.1.0-c2.3`, OP database V20, LASLOG database V88. Verify Flyway history and stop old writers before upgrading. V71 names the HTTP inventory. If V79/V80 contain experimental activity migrations instead of people and invitation bundles, stop and preserve the database. Do not use `repair`, rewrite checksums or install OP or reference BFF migrations here. V82 starts a fresh formal prefix only on a pre-C2 upgrade. Never import a shadow ACK or convert an old cookie. Keep committed progress on an existing formal stream.
2. Register exact TLS callback, post-logout and session-required BCL URIs. Use the [external BFF template](../../back-end/laslog-server/config/bff.yml.example). Enabling `laslog.bff.enabled` uses C2 only. Omit `las.sso.client.session-mode`; configuring `legacy` prevents startup. Set `laslog.formal-stream.enabled=true` with an issuer and recipient that exactly match the BFF issuer and public client ID. Obtain its dedicated `machine-id`, `machine-secret`, and verified `baseline-epoch` from the formal enrollment. Do not reuse OAuth or `service-access` credentials or guess the epoch. Missing or mismatched required settings prevent startup. Keep `laslog.bff.http-timeout` for Code, security-state, BCL enablement and replay retention, and known-result revocation settings; LASLOG does not keep OAuth access or refresh tokens for continued use. Verify signing/JWKS trust, flow and reconciliation capacity, recovery inputs, UTC and alert delivery before opening ingress.
3. The template uses `las.sso.client.session-idle-lifetime=P14D` and `las.sso.client.session-absolute-lifetime=P30D` unless overridden through `LASLOG_BFF_IDLE_LIFETIME` and `LASLOG_BFF_ABSOLUTE_LIFETIME` respectively; `P90D` absolute is optional after retention, outage exposure and capacity review. The SDK defaults to 2h/24h when the lifetime properties are omitted. The login page preselects persistence; users may clear it. The client requests a persistent cookie with `persist=true`. It cannot extend either server deadline. Record only durations and configuration provenance, not secrets or the complete effective environment. In isolation verify startup rejection for missing/mismatched formal inputs or a legacy selector, then verify committed progress and affirmative ACK (or matching verified zero HEAD), restart, late callbacks, revocation, catch-up and restore. Keep login-bound password proof and current machine/game checks in the verification. Ordinary process restart ends the prior local login and does not require epoch rotation.
4. Before issuing long logins, set the audience's OP `c2_recipients.max_session_absolute_days` (default 14) to cover the RP lifetime. At issuance the immutable retained participation covers original authorization-code expiry plus that maximum plus one hour. The initial signed ID Token's `las_participation_retain_until` is that stored deadline rounded down to UTC seconds; invalid or insufficient coverage refuses login even if policy is later increased. Only the historical 14-day contract allows a missing claim from an older OP. Do not lower the floor for an old SDK that does not check the claim; current reductions do not shorten old participations. The unmatched BCL guard covers 90 days plus one hour independently of current policy; formal event history has a separate 30-day window. Neither ACK nor OAuth token expiry is evidence that a participation can be discarded.
5. Switch the web client and server together. Invitation redemption rejects `qq` even when null. Check independent suppression replay, both avatar sizes, reconciliation capacity and lag for inactive accounts, and current game and machine authority. See the [recovery procedure (Chinese)](../zh-CN/operations/recovery.md#阶段一人员资料与邀请权益).

Healthy revocation propagation is distinct from complete loss of communication. In a full outage an unobserved remote revocation can remain unknown until the remaining idle deadline (without qualifying activity) or remaining original absolute deadline (with activity). Longer sessions trade fewer OIDC trips for that exposure; they do not lengthen password proof or bypass business authorization.

### Before opening the people directory

In the business database, allow up to 320 KiB per standard PNG plus 24 KiB per thumbnail (about 336 MiB per 1,000 pairs, excluding PostgreSQL overhead, WAL and backups). The 2 MiB upload limit is not the stored size. With old writers stopped and suppression replay complete, enable the bounded avatar worker (`laslog.profile.avatar.backfill-enabled=true`). Keep the worker enabled on normal starts: it opens reads for each process, even if the constraint is already in place. Verify directory, detail and both image sizes separately from readiness. Finalizing the thumbnail constraint requires the appropriate table alteration privilege, not superuser access. For a restored, already finalized database, enable `laslog.profile.avatar.reverify=true` with the worker. Do not substitute the standard image for a missing thumbnail.

On a backup restore only, use `laslog.onboarding.restored-backup=true` to close unverifiable pending bundles before automatic activation resumes. Remove it from normal startup after verification. Restart alone invalidates the previous generation of browser logins; it does not require an epoch rotation.

## Recovery and rollback

Same-epoch history gaps require a verified recipient/epoch snapshot manifest, digest, fixed cut and complete pages under the fence. Confirm the snapshot ID and consume and explicitly ACK the verified contiguous suffix. Never treat the baseline ACK as evidence that all past business effects executed.

A different epoch after an OP restore requires a separately reviewed offline rotation, not a retry, a browser/admin action or a reset of one database. Keep ingress shut, stop RP web instances, consumers, workers and other writers, prevent reconnections and disconnect other target DB clients. Use the normal isolated maintenance identity, not an elevated application credential. Independently verify the exact issuer/recipient, externally witnessed old and new epochs, current signing keys (reject retired keys), verified new HEAD floor/tail, backup identity/freshness, reconciled terminal inventory and current independent suppression ledger. Agreement between restored databases or an empty HEAD is not proof of freshness. Retain off-host reviewed evidence, including SHA-256 values for the approved evidence record, backup, new signing public key in DER SubjectPublicKeyInfo and sorted canonical lowercase terminal UUIDs (ASCII LF after each; empty bytes only for a verified empty inventory).

With the old scope already fenced and V85 present, compare all observed formal stream and `service-access` barrier generations, fence, progress and suppression values with the reviewed maintenance record. Run the [offline epoch rotation SQL](../../tools/recovery/rotate-formal-epoch.sql) with those exact reviewed inputs using a secure PostgreSQL service profile. Failure rolls back; if the outcome is unknown, read current state and the immutable retirement audit before attempting anything else. The operation retires the old epoch and ends prior issuer logins and proofs without undoing deletion or copying old progress. A same-epoch recovery in progress is not a rotation candidate. Reconcile current `service-access` eligibility separately; repeat for every enrolled RP recipient before reopening issuer traffic.

### Offline rotation command

Run from the LASLOG repository root only after the isolation and independent review above. The shell variables represent reviewed metadata, not credentials. Read the existing `formal_streams` and `sso_access_epoch_barrier` rows and the singleton `suppression_checkpoint` under isolation. The SQL's `legacy_*` arguments are historical names for the `service-access` eligibility barrier, not a browser session mode. `legacy_epoch` may be empty only for the unused placeholder; otherwise it must still match the old formal epoch. Do not reconcile eligibility to the new epoch first.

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

To withdraw the release, stop admitting new logins, continue the consumer/BCL and cleanup until safe drain, and end any live login whose revocability cannot be proved. Preserve committed restrictions, deletions, participations, cursor and proofs of execution. Do not switch back to a legacy login mode, manufacture refresh tokens or resume old browser state. Prefer compatible forward repair. Local verification is not publication or production authorization.

### Isolated local environments

Use a separately enrolled C2 OP with HTTPS and explicitly supplied formal stream inputs. The [legacy configuration generator](../../tools/gateway/prepare-local-sso.py), [legacy launcher](../../tools/gateway/start-local-services.py), and [fixed HTTP-OP probe](../../tools/gateway/check-local-sso.mjs) are historical pre-C2 tools. The two Python tools require `--legacy-op` and use the backend's private `build/local-sso-legacy/` directory. Do not copy their generated configuration or treat their results as C2 verification. An externally configured loopback HTTPS edge can still serve generated static files and proxy to an approved LASLOG instance.
