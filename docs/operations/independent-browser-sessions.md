# Deploying and recovering C2 browser sessions

[中文](../zh-CN/operations/independent-browser-sessions.md) · [Session architecture](../../specs/browser-session.md) · [Release inventory](../releases/0.1.0-c2.4.md)

## Deployment gate

1. Use the matched release inventory. For `0.1.0-c2.4`, use the unchanged `0.1.0-c2.3` OP at V20 and stop the old writer before migrating the LASLOG business database through V88. V86 was the end of the first batch. Do not apply OP migrations to LASLOG or install the reference BFF schema. If upgrading from before C2, V82 starts a fresh formal prefix; never carry forward a shadow ACK or convert an old cookie. An existing formal stream continues with its committed progress.
2. Register exact TLS callback, post-logout and session-required BCL URIs. Set `laslog.bff.enabled` and bind `laslog.formal-stream` to the enrolled exact issuer and recipient (the public client ID); provision its dedicated machine credential separately from `service-access`. Verify the initial epoch, signing/JWKS trust, flow and reconciliation capacity, recovery inputs, UTC and alert delivery before opening ingress. Keep configured BFF/custody/logout requirements; do not print credentials or the complete effective environment.
3. Enable `las.sso.client.session-mode=independent` for **new** logins only. The preferred explicit policy is `las.sso.client.session-idle-lifetime=P14D` and `las.sso.client.session-absolute-lifetime=P30D`; `P90D` absolute is optional after retention, outage exposure and capacity review. Independent defaults are still 2h/24h when omitted; legacy is the default mode and has a 14-day absolute cap. A persistent cookie remains separately opt-in. Record only effective mode, durations and configuration provenance, not secrets. Test restart, late callbacks, revocation, catch-up and restore in isolation; ordinary process restart ends the prior local login and does not require epoch rotation.
4. Before issuing long logins, set the audience's OP `c2_recipients.max_session_absolute_days` (default 14) to cover the RP lifetime. At issuance the immutable retained participation covers original authorization-code expiry plus that maximum plus one hour. The initial signed ID Token's `las_participation_retain_until` is that stored deadline rounded down to UTC seconds; invalid or insufficient coverage refuses login even if policy is later increased. Only the historical 14-day contract allows a missing claim from an older OP. Do not lower the floor for an old SDK that does not check the claim; current reductions do not shorten old participations. The unmatched BCL guard covers 90 days plus one hour independently of current policy; formal event history has a separate 30-day window. Neither ACK nor OAuth token expiry is evidence that a participation can be discarded.
5. Coordinate P1 clients and the strict server, including removing `qq` from invitation redemption requests; avoid leaving stale clients on the incompatible API. Keep new avatar reads closed until both image sizes and the independent suppression replay are verified. Check non-active reconciliation, capacity and lag as well as current game and machine authority.

Healthy revocation propagation is distinct from complete loss of communication. In a full outage an unobserved remote revocation can remain unknown until the remaining idle deadline (without qualifying activity) or remaining original absolute deadline (with activity). Longer sessions trade fewer OIDC trips for that exposure; they do not lengthen password proof or bypass business authorization.

## Recovery and rollback

Same-epoch history gaps require a verified recipient/epoch snapshot manifest, digest, fixed cut and complete pages under the fence. Confirm the snapshot ID and consume and explicitly ACK the verified contiguous suffix. Never treat the baseline ACK as evidence that all past business effects executed.

A different epoch after an OP restore requires a separately reviewed offline rotation, not a retry, a browser/admin action or a reset of one database. Keep ingress shut, stop RP web instances, consumers, workers and other writers, prevent reconnections and disconnect other target DB clients. Use the normal isolated maintenance identity, not an elevated application credential. Independently verify the exact issuer/recipient, externally witnessed old and new epochs, current signing keys (reject retired keys), verified new HEAD floor/tail, backup identity/freshness, reconciled terminal inventory and current independent suppression ledger. Agreement between restored databases or an empty HEAD is not proof of freshness. Retain off-host reviewed evidence, including SHA-256 values for the approved evidence record, backup, new signing public key in DER SubjectPublicKeyInfo and sorted canonical lowercase terminal UUIDs (ASCII LF after each; empty bytes only for a verified empty inventory).

With the old scope already fenced and V85 present, compare all observed old formal and legacy generation, fence, progress and suppression values with the reviewed maintenance record. Run the [offline epoch rotation SQL](../../tools/recovery/rotate-formal-epoch.sql) with those exact reviewed inputs using a secure PostgreSQL service profile. Failure rolls back; if the outcome is unknown, read current state and the immutable retirement audit before attempting anything else. The operation retires the old epoch and ends prior issuer logins and proofs without undoing deletion or copying old progress. A same-epoch recovery in progress is not a rotation candidate. Reconcile legacy authority separately; repeat for every enrolled RP recipient before reopening issuer traffic.

### Offline rotation command

Run from the LASLOG repository root only after the isolation and independent review above. The shell variables represent reviewed metadata, not credentials. Read the existing `formal_streams` and `sso_access_epoch_barrier` rows and the singleton `suppression_checkpoint` under isolation; `legacy_epoch` may be empty only for the unused placeholder. The durable legacy epoch must still match the old formal epoch or be unset; do not reconcile legacy eligibility to the new epoch first.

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

Start fenced with the reviewed epoch and current keys; admissions remain closed. Verify fresh contiguous pages from zero, or an authenticated same-epoch snapshot plus contiguous suffix; require committed current effects and affirmative ACK through the current HEAD (or matching verified zero HEAD). The recovery witness is a lower bound, not authority to bypass catch-up. Independently check deletion suppression, application and legacy eligibility, game authority and old-login rejection before serving. Never edit fences to reopen or restore an older OP or RP database by itself to undo a committed epoch or security effect.

To withdraw the release, stop admitting new independent logins, continue the consumer/BCL and cleanup until safe drain, and end any live login whose revocability cannot be proved. Preserve committed restrictions, deletions, participations, cursor and proofs of execution; do not manufacture refresh tokens or resume old browser state. Prefer compatible forward repair. Local verification is not publication or production authorization.
