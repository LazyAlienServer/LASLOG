# W09-H — Durable observed native-close recovery

- Date:2026-10-29. Local implementation/verification complete;not a production-provider/restore-latestness release.
- Prerequisites:[W09-F](w09-gateway-execution-command-contract.md),[W09-G](w09-game-reduction-reporting-contract.md).
- V43,unchanged V1–V42 and `w09-a1`/47 capabilities.
- Outage policy:[ADR-0037](adr/0037-preserve-established-gameplay-during-laslog-outages.md),user accepted2026-10-29.
- [中文](zh-CN/w09-native-closure-recovery-contract.md).

Follow-up2026-10-30:[W09-I](w09-natural-expiry-contract.md) verifies scheduled online entitlement/visitor expiry,overlap,outage and bounded backlog using the same physical evidence contract. Its6/89 and current18/184 transfer runs are separate from the dated H evidence below;local latency is not a production SLA.

### Dependency clarification — 2026-10-29

The user requires no additional independent external dependency for the Velocity plugin. The plugin continues to use LASLOG HTTP APIs and its local closure journal;it does not connect to the LASLOG database,the suppression ledger,or a proposed checkpoint store. A separate local journal is a file managed by this plugin,not an additional database/service.

An independent online gateway restore-checkpoint store was discussed but has not been selected or implemented. It is not a newly accepted plugin or release dependency. Whole-database restore latestness still requires evidence outside the restored business snapshot,such as independently retained and verified backup/WAL continuity. Existing isolation and operator verification remain the documented recovery boundary;no automatic rollback detection or completed restore acceptance is claimed. Backend checkpoint options may be reviewed separately without changing the plugin's HTTP integration.

## 1. What is durable,and what is still unknown

Main plugin `NativeClosureJournal` and `DurableNativeClosureLifecycle` persist **already observed exact physical close signals** before sending them to LASLOG. Independent exact channel closeFuture is the primary source;an actual native CLOSED event can also derive the same minimal physical signal. Nothing records a closure simply because a process restarted,a connection is absent locally,a business record ended,or a command was received.

The record contains only the original operation UUID,native handle and capture time. Header binds the gateway UUID and canonical configured backend URI,without Bearer secret,name,IP,Minecraft UUID,human ID or authorization capability. Same native handle deduplicates while pending. A CLOSED fact's derived signal uses a distinct deterministic operation UUID so its later detailed native fact cannot conflict with the signal operation payload.

The full CLOSED outcome/cause detail remains best-effort existing submission;this journal durably owns only the independently truthful minimal physical signal. It is not a general login/admission/challenge outbox and never replays ALLOW,restores an old native consumer,extends a deadline or takes over a new connection. Command ACK cache remains in-memory,but backend reconciliation from independently accepted physical evidence recovers pending physical execution without fabricating ACK. FENCED receipts lost with their process may remain pending without a captured close;that uncertainty is not erased.

## 2. Local storage and bounded recovery

The journal opens on an explicitly provisioned local directory;no ordinary plugin production bootstrap is activated. It uses one exclusive file lock and a fixed-size bounded whole snapshot. Disk capture runs on a dedicated single bounded disk executor,not native owner or general service queue. Write/force completes before independent HTTP begins. A separate bounded network executor covers invocation and response deadlines without blocking capture behind network calls.

Snapshot bytes carry format version,owner binding,bounded records and SHA256 corruption checksum. Writes force a temporary file then require atomic replacement;there is no non-atomic fallback. On open,the authoritative snapshot is fully checked before HTTP/new native registration. An orphan temporary file is discarded only after a valid authoritative snapshot is loaded;an initial temporary-only snapshot,corrupt/truncated authoritative file,wrong gateway/URI,competing writer or unsupported atomic move refuses startup. No automatic prefix repair,retarget,credential substitution or guessed empty state is allowed.

Capacity/byte/disk failure latches local health and refuses new native login/registration/target dispatch. Already established unrelated gameplay is not mass-disconnected because of capture/network trouble. Health checks never acquire a disk-held monitor on the native owner. A hung disk worker retains its file lock until process exit rather than pretending clean shutdown. A fact queued but not yet force-captured can still be lost on abrupt death;this is explicitly outside recovered evidence.

Deployment supplies all bounds explicitly through the constructor:maximum retained records,bytes,recovery horizon,tick interval,request timeout and batch. Current types bound records1–100000,bytes1KiB–16MiB,horizon(0,90days],positive interval/timeout,batch≤record capacity. The isolated fixture uses64 records/64KiB/12h/100ms/1200ms/8;these are test inputs,not production defaults. Unconfirmed records past the horizon or with future capture time remain on disk and latch new-work health;they are not silently deleted or labelled accepted. A successful exact receipt or independently verified physical-closure GET permits local removal through another forced atomic snapshot.

The path must be provisioned with protected ownership/permissions and stable local storage by deployment. This implementation checks final path/snapshot/lock symlinks and uses NOFOLLOW opens;it does not attest all parent ACLs,network filesystems,hardlink/malicious same-user tampering,power-loss directory durability,valid-prefix rollback,backup latestness or whole-host restoration. It is verified process-crash persistence,not an encrypted signed forensic ledger.

## 3. Backend physical evidence and replay

V43 adds immutable minimal `gateway_physical_closures(gateway_id,native_handle,accepted_at)`,no root/private-detail FK. Only retained actual CLOSED facts are backfilled;legacy `end_reason=NATIVE_CHANNEL_CLOSED` alone is **not** promoted because pre-H business-end requests could carry that string. V1–V42 remain unchanged and no missing native fact is invented by migration.

`GET /api/v1/gateway/native-connections/{handle}/closure` uses current gateway Bearer proof/owning short transaction,no target scope requirement,200/no-store `{requestId,data:{nativeHandle,state,acceptedAt}}`. State is PHYSICAL_CLOSED with original acceptedAt,or UNKNOWN/null. Another gateway sees UNKNOWN for that opaque handle,not someone else's accepted fact. A database ENDED or local missing context never returns PHYSICAL_CLOSED.

The independent native-end endpoint's signal-only NATIVE_CHANNEL_CLOSED,or a validated actual CLOSED fact,records physical evidence before ending business/native rows. Required post-write presence rolls back skipped capture. Physical ledger insertion reconciles exact pending commands even when an earlier security/business end already terminalized the connection. Ordinary connection `/end` with the same reason is normalized to CONNECTION_END_REPORTED and supplies no physical evidence. Native RESULT failures cannot masquerade as physical signals by choosing that reason.

Recovery first queries exact accepted physical evidence. If present it removes its local pending record;this also repairs an accepted POST with lost response beyond the expiring24h operation receipt. UNKNOWN is not proof of noncommit,but resubmission uses the original immutable operation/key and exact minimal payload,so a racing original acceptance is idempotent. Current401/403/network/unavailable stays unconfirmed with no new authority or automatic key replacement. If the original receipt has expired without independently accepted evidence,the operation may remain conflict/pending until the configured horizon;recovery never mints a replacement operation to bypass it.

The physical ledger survives90d detailed connection/observation retention. It proves only accepted historical close of an exact opaque handle;not present liveness,game eligibility,account identity or restore latestness. Old pre-V43 completed command outcomes are not rewritten;new acceptance no longer trusts legacy reason-only rows.

## 4. User-selected outage policy

ADR-0037 preserves established gameplay during LASLOG unavailability. New entry and new transfers still need current authorization and fail closed;no outage-derived ban or synthetic DENIED is invented. Pending restrictions can remain physically unenforced until communication resumes. A delivered valid command still fences/closes as required. This policy explicitly accepts **no finite physical-revocation deadline during an outage**.

The real outage case blocks proxy→LASLOG traffic while a previously admitted Paper player remains usable,commits an actual restriction through an independent fixture control,verifies pending/no physical ACK and refusal of a new native login,then restores traffic and observes actual physical closure/accepted evidence. Existing core regression verifies unavailable B transfer preserves established A. This slice does not claim long-duration load/natural-expiry scheduling bounds or all provider combinations.

## 5. Executed verification

- Plugin full build **100 tests**,zero failures/errors/skips:prior91+8 journal/recovery tests+1 strict physical-closure HTTP test. Covers reopen/exact operations,wrong endpoint/gateway,exclusive writer,corrupt/truncated file,capacity latch,retained expiry/future records,network capture lane and lost-reply read reconciliation. Normal/plain and bundled artifacts exclude isolated native/Limbo/bootstrap;compiled class/Gson relocation comparison passes.
- Backend full ordinary **678 tests**,selected EntryBff **104**,zero failures/errors/skips. Three new HTTP/PG cases cover business END versus physical evidence,post-END reconciliation/receipt expiry/91d private purge/current cross-owner privacy and actual V42→V43 migration refusing legacy reason-only backfill.
- `verifyGatewayClosureRecovery`:one isolated JUnit,**4 modes/38 named runtime checks**,three actual forced proxy kills,real browser/BFF/PostgreSQL/native/Limbo/Paper/client. Cases captured-unsent,committed-lost-reply,uncaptured-close,outage-active. Same-name replacement has a different native handle,remains active/unconfirmed until its own browser consent,and is never ended by old replay. Uncaptured close remains pending after restart. Forced kills are not reported as graceful delivery drain.
- Current artifact regressions:transfer **18/184**,confirmation **6/68**,native login **10/105**,each one isolated JUnit zero failures/errors/skips. Fixed experimental P SHA23f613db... and original Limbo013034d unchanged,no reference patch/new reflection. Frontend product code unchanged;G163unit/40 affected browser are prior evidence,not new H runs.

First real crash run retained an actual red:ordinary business end with NATIVE_CHANNEL_CLOSED could falsely settle physical execution before independent capture. H separates that endpoint and removes reason-only evidence triggers/backfill. Red capture `closure-recovery-897c0d11-6c4f-403f-927f-fb35d08a1f71`;final tests require pending before replay. Existing kapt/Testcontainer shutdown warnings retained,no timeout/policy relaxation.

Final recovery:`LASVCPlugin/build/w09-login/closure-recovery-34a8e630-bde1-41b7-b917-0f9f5f2f8b1d/evidence.json`.
Capture:`back-end/laslog-server/build/gateway-evidence/w09-h-closure-1793275243246453800/evidence.json`.
Plugin capture:`LASVCPlugin/build/login-core-evidence/durable-native-closure-final-1793274449854254800/evidence.json`.
Plain SHA `38f94ce02618f49fc4627990571cb144ef888d8dbeaf4064ec862c2a87fea422`;bundled SHA `b53ea35237b36d2697bc11be53402922fb703f848b577475e89b9fcdc29a3be2`.
Regression reports:`paper-transfer-121993bd-afc7-41ff-90a3-5970175ce1b6`,`browser-native-b0de6377-4c60-4692-853e-c3885c292396`,`real-native-1a49873f-19af-4799-801c-3db368316c05`.

From backend Java21/Docker,prepared current plugin/generated frontend/fixed provider inputs:

```powershell
.\gradlew.bat verifyGatewayClosureRecovery verifyGatewayTransferNativeFlow verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

Isolated bootstrap opt-in `las.w09.durableClosures` provisions only its disposable fixture directory;production directory/constructor bounds must be supplied explicitly by a future reviewed bootstrap. No ordinary entry is enabled,no live SSO startup/build or deployment/commit is performed. Remaining work:restore latestness,provider-supported capture-before-loss/full physical coverage,active online/natural-expiry scheduling under ADR-0037,real-account/client combinations and production activation. Aggregate supportedProductionCommitReady stays false.
