# W09-F — Durable gateway execution commands

Current follow-up:[W09-G source-wide reporting](game-reduction-reporting-contract.md),V42,extends this F snapshot with guarded cumulative subject/server/visitor/ban/gateway status and18/184 active-source native verification. G's675 ordinary/104 selected BFF/163 frontend unit/40 affected browser pass;F evidence below retains its original scope. Source-wide local reporting/active termination is delivered;proxy crash/latestness/freshness/provider gates remain.

- Decision:[ADR-0036](../adr/0036-deliver-game-reductions-through-durable-gateway-commands.md).
- Status:local implementation/verification completed2026-10-29;production provider/restart/latestness acceptance remains separate.
- Prerequisites: [direct admission](direct-minecraft-admission-contract.md); see [native verification](../../back-end/laslog-server/README.md#native-integration-verification).
- [中文](../zh-CN/minecraft-gateway/gateway-execution-command-contract.md).

## Owning scope and protocol

The initial source owners are last-effective entitlement/visitor-support ending,membership support loss,active server ban,server archive,gateway target-scope removal,identity release and confirmed-connection security ending (including existing SSO/profile/epoch invalidation). Overlapping support that still permits the target does not create a false last-support disconnect. Existing bounded domain expiry workers publish when their stored expiry transition runs;this is not a new whole-platform scheduler/liveness guarantee.

V41 stores a monotonic per-connection execution head and minimal immutable commands. Command targets may be null only for global connection ending. Current admission results/receipts include decimal-string `executionVersion`;new ALLOW/replay and native claims honor the current floor. Targets and human identity derive from stored owned records,not poll or ACK input. The catalogue stays `w09-a1`/47;V1–V40 are unchanged.

The same source is deduplicated only inside its transaction,not forever:restore/regrant then another scope/archive/membership reduction produces a new higher floor. Queueing locks the exact native owner under the caller's existing platform gate,without upgrading shared platform locks. Missing head/command/ACK writes roll back the owning transaction. Root purge captures ALLOW references before deleting decision details;opaque command/source/floor tombstones have no root FK and survive cleanup. Accepted physical CLOSED observations/signals reconcile pending work in their own transaction before ninety-day private observation retention can erase the evidence. Database/security/expiry ENDED alone never triggers that reconciliation.

`GET /api/v1/gateway/execution-commands?waitMillis=<bounded>&limit=<bounded>` uses current gateway Bearer proof. Response200/no-store `{requestId,data:{commands:[{commandId,connectionId,nativeHandle,targetServerId,executionVersion,action,reasonCode,createdAt}]}}`. Action is FENCE_TARGET or END_CONNECTION. Commands remain PENDING until acknowledged,ordered by a durable queue sequence. No transaction/connection is held while waiting;current proof is checked on each short read. Poll wait/check interval/concurrency/batch are explicit enabled configuration,without production defaults.

`POST /api/v1/gateway/execution-commands/{id}/ack` has exact fields `{connectionId,nativeHandle,executionVersion,outcome,activeTargetServerId,activeExecutionVersion,oldTransfersSettled}`. All references/types/floors are validated. FENCED requires settled old work and no active target below the command floor;global END requires PHYSICAL_CLOSED. Physical close additionally needs the backend's accepted exact native close evidence. Same command ACK is idempotent and cannot rewrite a completed result. Wrong gateway/connection/native/version is never accepted. Commands do not require the withdrawn target's current scope to perform cleanup.

`GET /api/v1/gateway/execution-commands/{id}` returns no-store `{requestId,data:{commandId,state,outcome,executionVersion}}` for that current gateway only. A conflicting completed ACK is409;the independently reconciled NATIVE_CLOSED result can acknowledge an already completed physical receipt without rewriting it. ASYNC redispatch reauthenticates the original Bearer because the stateless chain does not persist a security context;it never grants blanket async permission.

Content file-read and JSON-limit filters run on the initial REQUEST and keep their synchronous content handling. Their servlet registrations must be async-compatible so unrelated gateway long polls can enter ASYNC; the gateway Bearer recheck on redispatch remains mandatory.

The gateway uses a separate bounded single-flight poll/ACK worker. Network work never runs on the native owner. It caches completed secret-free receipts until ACK success and retries them on subsequent bounded ticks;this is protocol-level ACK redelivery,not transport/admission/challenge POST retry. Unknown exact local context is not proof of closure. The backend can reconcile already accepted native CLOSED facts with pending commands;otherwise uncertainty stays pending across restart/loss.

## Native execution and domain reporting

On the exact owner,install a target/global floor before replying. Late ALLOW/permit versions below it cannot act. If an old native transfer was already claimed or the affected old target is active,close the exact channel and await its actual close future. Do not ACK physical termination from a dialog,queued task,DB expiry or HTTP native-end attempt alone. Other targets may continue when their current native context is independently known and unaffected.

Entitlement remove/surrender responses distinguish committed relation changes from pending game execution with202/X-Game-Execution and explicit status inspection. Stable entitlement detail bodies/ETags do not vary when an ACK arrives. A disconnected/unreachable gateway keeps pending work rather than allowing new reduced authority or returning a fabricated ENFORCED result. Source restoration creates only fresh admission versions;it does not remove an existing execution floor.

The existing ending response `data` remains the stable entitlement detail. `X-Game-Execution` is ENFORCEMENT_PENDING (202),APPLIED (200),or NOT_REQUIRED (200). Status is sampled in the owning authorized mutation transaction,so a late ACK may make the conservative202 immediately obsolete. `GET /api/v1/servers/{server}/entitlements/{id}/execution` requires current management authority;`.../execution/me` requires the exact current holder. Both return no-store/no-ETag `{requestId,data:{state,pendingCommands,appliedCommands}}`,decimal-string counts,under the current BFF/SSO/login/profile guard. NOT_REQUIRED means no command for this source ending,not proof of a kick or general game eligibility. The frontend shows a separate pending/unknown/applied panel and performs an execution GET only on explicit inspection;it never repeats remove/surrender automatically.

## Verification — 2026-10-29

- Backend full ordinary build:**672 tests**,including36 admission/execution HTTP/PG tests;selected EntryBff:**95**,including remove/surrender202→ACK/status and stable body/ETag cases. All zero failures/errors/skips. Real PostgreSQL18.4 migration and V40→V41 upgrade,no fake command/ACK seeds;source union,ban/archive/scope/member/visitor/link/SSO/suspension/root,concurrent endings,required-write rollback,retention and current poll credential covered.
- Plugin full build:**91 tests**,zero failures/errors/skips;83 prior+6 owner/poller+2 strict execution HTTP regressions. Held old ALLOW/unclaimed permit,claimed superseded transfer,active close-future waiting,unrelated healthy target,exact owner,fresh regrant without floor reset,and cached lost-ACK replay are covered. Plain/bundled artifacts exclude the isolated native adapter/bootstrap/Limbo. Packaging comparison checks current compiled bytes and explicitly normalized Gson relocation only.
- Real transfer matrix:**10 modes/96 named runtime checks**,plus actual Chromium/BFF/PG/Paper/client assertions,one isolated JUnit. Existing7 failure/positive modes plus delayed old ALLOW blocked,active gameplay physically closed,and committed lost-ACK reply replay. Exact P SHA `23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`,original Limbo013034d and pinned Paper/Via unchanged. Independent confirmation6/68 and native login10/105 regressions each pass one JUnit;all zero failures/errors/skips.
- Frontend lint/typecheck/static generation,**160 unit tests** and**16 affected browser tests** pass;pending/applied/unknown status,explicit read without repeated mutation,keyboard375px/landscape/reduced-motion/large-text covered. Existing Nitro/kapt/Testcontainer shutdown warnings are retained observations. One combined test command exceeded the harness deadline after ordinary tests;standalone full selected BFF and three native tasks subsequently passed without product timeout changes.

Native evidence:the stage’s isolated verification record (historical, not distributed with the repository).
Backend capture:`back-end/laslog-server/build/gateway-evidence/w09-f-execution-1793247147216901300/evidence.json`.
Plugin capture:the stage’s isolated verification record (historical, not distributed with the repository).
Plain SHA `a7b4c25352f3592e0028b9e1ffd107b5457a900537190ac56c423e467a92719f`;bundled SHA `4dc497d2834c370bac8b5ec30dc18d29f738ae8c0c59065c32616831cc172922`.
Regression evidence:`browser-native-b2d78fc6-4b5c-4236-964c-d83a7eb4ee7b`,`real-native-5bef9932-de57-4aa2-89b5-3b7552c781ba`.

Reproduce using explicit Java21/Docker plus prepared current plugin/generated frontend/fixed native artifacts:

```powershell
$env:LASLOG_W09_BROWSER_WORKER='<isolated-LASLOG>/tools/gateway/browser-native-worker.mjs'
.\gradlew.bat verifySsoBffRuntime --tests "org.las.log.platform.entry.EntryBffIntegrationTest" verifyGatewayTransferNativeFlow verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativePluginRoot=<isolated-plugin-worktree> -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

For transfer, supply the explicit reviewed proxy/manifest and individually manifested Paper cache inputs described in the Native section of the [OFFLINE release contract](offline-identity-release-contract.md); do not select an adjacent runtime or copy an old run tree.

`config/gateway-execution.yml.example` supplies explicit placeholders with default-disabled activation. Plugin long polling uses a distinct HTTP transport/deadline and independent bounded lane;fixture activation is `las.w09.execution`,not the ordinary plugin entry. The retained W09-E capture remains a historical failing-seam reproduction;the F capture verifies closure of that delivered-owner seam. No command receipt promises that a still-undelivered reduction was already enforced:before delivery it remains pending,and active gameplay may continue until the exact owner installs/executes the command.

Remaining release boundaries include all-source UI/physical acknowledgement integration,real SSO/provider/client combinations,durable proxy capture/restart/latestness,active-game freshness/expiry scheduling and recovery. The tested R11 delayed-ALLOW/active-termination seam is closed only after owner execution/ACK;this is not a blanket production-wide R11 closure. Aggregate `supportedProductionCommitReady` stays false. No ordinary production entry,Join Pass or new identity-token capability is introduced.
