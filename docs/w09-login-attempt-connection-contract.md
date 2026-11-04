# W09-B — Real Login Attempts, Native Results and Pending Connections

Historical W09-B scope: [W09-C](w09-minecraft-browser-confirmation-contract.md) now documents the local V39 identity-confirmation extension and its current SSO/read/replay checks. The pending-only statements and counts below describe B's delivery, not the current confirmation subset.

- Date: 2026-10-27
- Implementation: real main-source HTTP/MyBatis/PostgreSQL service and main plugin HTTP adapter, tested with the exact experimental P native provider
- Schema: V38; capability catalogue remains `w09-a1`/47 (no new human permission)
- Prerequisite: [W09-A service identity](w09-gateway-service-credentials-contract.md)
- Scope: routing attempt → native evidence → pending connection registration → read/end/expiry. Player identity links, browser confirmation, offline passes/sessions, target admission and supported production provider remain subsequent slices.

## 1. Implemented flow and authority

The loaded native adapter uses the real `HttpLoginBackend`, existing `LoginCoordinator`, bounded HTTP transport and W09-A Bearer identity. LASLOG derives gateway ownership from authentication,issues UUIDv7 attempt/connection IDs and stores the exact native physical handle. The physical handle is not a human principal or Minecraft UUID. Same-name/same-offline-UUID reconnects use independent handles/records;no local tracking ID pretends to be a LASLOG-issued connection.

`POST login-attempts` first commits one ROUTING attempt under the exact gateway/physical handle/operation. Profile lookup runs **outside database transactions**;the final decision reauthenticates current credential generation/revision and locks the same physical record. An end received before create commits a terminal handle tombstone;the delayed create cannot reopen it. An end during name lookup similarly fences the final decision.

Routing uses accepted rules:CLIENT UUID→fresh official name profile match selects PREMIUM,mismatch/definitive absence selects OFFLINE;unavailable lookup never falls through to name state. Only actual ABSENT uses current case-folded legacy route,then effective five-minute window,then profile. Unsupported/synthesized/malformed/unknown provenance is422. Original protocols before760 cannot claim CLIENT UUID;protocol764+ cannot claim ABSENT. This is input consistency,not proof that arbitrary translators preserved original fields. Exact case is retained for standard offline UUID computation.

Name route/window **read storage** is present but initially empty. This slice installs no opening/reopening/writing/admin endpoint or automatic fallback policy;R02/R03/R06 remain undecided where previously marked. Reads lock the current name state;native outcome/registration recheck the captured route generation/window and cannot let a late route change authorize an old legacy decision. UUID_HINT never consults/writes opposite legacy state.

## 2. Name-profile client

`OfficialNameProfiles` performs a bounded direct GET against the explicitly configured profile base URI (configuration example uses `https://api.minecraftservices.com/minecraft/profile/lookup/name/`). Request contains the Minecraft name only,never the gateway credential. No application retry/redirect/cache is added. Timeout covers connect/headers/body,16KiB maximum,strict UTF-8/duplicate JSON/trailing tokens;200 must contain a32-hex UUID and valid matching ASCII name.204/404 mean absent;429/other failure,wrong name/shape/oversize/timeout mean503 PROFILE_LOOKUP_UNAVAILABLE.

Profile evidence is routing information,not official session authentication. Native PREMIUM evidence still has to come from the authenticated trusted gateway's successful original session verifier and match the expected UUID where present. Tests use a local profile HTTP fixture;one uncredentialed public Notch lookup confirmed the current URL/shape,but **no valid official-account native login was exercised**.

## 3. Actual service wire

All paths are under `/api/v1/gateway/`,use W09-A machine authentication,current gateway ownership,strict JSON and `Cache-Control:no-store`. Mutations require one `Idempotency-Key` exactly equal to the body `operationId` canonical UUID. `sequence` is an exact JSON integer≤2^53−1;the currently pinned provider emits established RESULT1 and CLOSED1(PENDING)/2(after RESULT). State versions are decimal strings. HTTP success uses the common `{requestId,data}` envelope;errors are audience-safe codes without request bodies/credentials.

| Method/path | Exact request and response |
| --- | --- |
| `POST login-attempts` | `{operationId,gatewayConnectionId,hello:{exactName,clientProtocol,effectiveProtocol,uuidSource,declaredUuid}}`;201 `{operationId,gatewayConnectionId,attemptId,exactName,routingMethod,selectedMode,expectedPremiumUuid,decisionReason,issuedAt,expiresAt}` |
| `POST login-attempts/{attemptId}/outcome` | `{operationId,identity:{nativeHandle,sequence,mode,uuid,exactName}}` for established RESULT only;200 `{operationId,attemptId,nativeHandle,nativeSequence}` |
| `POST connections` | `{operationId,attemptId,original:<identity>,effective:{uuid,exactName,mode}}`;201/Location `{operationId,attemptId,nativeHandle,connectionId,mode,effectiveUuid,confirmationRequirement,stateVersion}` |
| `GET connections/{id}` | `X-Operation-Id` UUID;200 `{operationId,connectionId,nativeHandle,stateVersion,state,offlineSessionReady:false,expiresAt}` |
| `POST connections/{id}/end` | `{operationId,nativeHandle,reason}`;200 `{operationId,nativeHandle,connectionId,state:"ENDED"}` |
| `POST native-connections/{handle}/end` | `{operationId,reason,sequence,kind,outcome,closeCause}` with explicit null optional fields;200 `{operationId,nativeHandle,connectionId?,state:"ENDED"}`;available without an attempt/Player/reply |

The native-end endpoint separates a physical-channel close signal (`sequence/kind/outcome/closeCause:null`) from captured native RESULT-failure/CLOSED observations. Failure codes preserve actual session-unconfirmed,transport,service,rate-limit,invalid-response,crypto/protocol and local-policy outcomes. A pre-PreLogin failure creates no invented successful attempt. Physical end never becomes synthetic authentication failure or retry-window eligibility. Historical fact receipt is not liveness.

Current registration returns `BIND_IDENTITY` / `AWAITING_CONFIRMATION` only,for both modes:identity-link storage is not implemented yet and no previous legacy link is imported. It cannot return NONE,confirm a human,grant offline session/pass or ALLOW a target. The ordinary plugin entry remains inactive;the isolated bootstrap displays an actual Limbo waiting-status message **without a fake browser link**. `issueChallenge` and `prepareAdmission` explicitly fail as not implemented.

## 4. State, idempotency and closing races

Attempts:ROUTING→DECIDED→ESTABLISHED→REGISTERED,or any live state→ENDED. Pending connections:AWAITING_CONFIRMATION→ENDED only. The database protects original hello/decided evidence/final identity,immutable native observations,nonextendable deadlines and terminal native handles. Every owning operation rechecks W09-A proof inside the platform shared-gate/gateway lock transaction,then locks operation/native/name state in the fixed order. No profile HTTP runs under those locks.

Exact create/registration retry uses the original ID/deadline. Conflicting same key/body/physical reference refuses409. Outcome replay acknowledges the original accepted fact even after initial expiry or physical close,but never reopens/registers a connection. Registration replay after close/expiry refuses. Minimal operation tombstones prevent reusing an old create/registration key under a fresh physical handle after detailed records are purged. New reconnect→new handle→new server IDs.

The adapter's actual Netty close future immediately calls core `close` **and independently submits an idempotent native-handle end**. It does not need to know a late attempt/connection ID. A committed registration with a lost HTTP response is therefore still ended by physical handle;late replies cannot attach to reconnect. The HTTP client validates operation/attempt/handle/sequence/mode/UUID references and exact types,limits responses to64KiB and never follows credential redirects or adds POST retries. Transport loss remains unconfirmed;local native terminal-disposition receipts do not claim remote ACK.

Client submission memory/queues are bounded but not a durable outbox. If native-end submission fails or the proxy crashes before reporting it,the backend's finite attempt/pending-connection deadline ends registration authority. That expiry is not evidence the physical socket closed,and no CLOSED fact is fabricated. Durable capture/retry/process generation/current gameplay liveness remain later R07/R10/R11/R12 work;this pending-only slice does not kick established gameplay because a lease expired.

## 5. Expiry, clock and retention

Enabled login requires explicit profile timeout/validity,attempt validity,pending-connection validity,profile concurrency/open-connection bounds and maintenance interval/batch. No operational lifetime is silently selected from test values. `config/gateway-login.yml.example` supplies names and the official URI,not production TTL defaults. A dedicated one-thread fixed-delay maintenance lane does bounded expiry/retention independently of token/reconciliation jobs. Reads enforce logical pending expiry before returning state.

Production clock checks wall/monotonic consistency and latches refusal on rewind/drift. A database high-watermark is committed in short transactions before work and after owning transactions release their locks,including an expiry error that rolled back its domain mutation;restored/lower workstation time cannot silently extend a previously observed deadline. This local ledger is not proof of whole-database backup latestness or coordinated clock/restore recovery.

Detailed attempt/name/profile/native-observation/pending-connection records are retained until90 days after terminal registration end,then deleted only through a private per-transaction/native-handle retention context with final-count/deadline checks. Minimal non-reusable native/operation tombstones and receipt outcome references remain;24h receipt fingerprints are irreversibly erased through the existing BUSINESS text mechanism/owning bounded maintenance. Late native facts after the90-day detail deadline may acknowledge terminal disposition but cannot reinsert expired private evidence. No raw IP,credential,official session URL/hash/key or human identity is stored in these game records.

## 6. Verification and remaining acceptance

Backend owning coverage:20 real HTTP/PostgreSQL cases plus2 clock cases,including V37→V38 preservation/no seed,current machine ownership/rotation,UUID-vs-legacy priority,unavailable/invalid profile handling,concurrent exact operations,close-before-create/during lookup,outcome replay after close,final identity mutation,legacy-generation change,final SQL deadline,required end-count rollback,90-day purge/key nonreuse and clock rewind. A separate native integration test launches actual P proxy/original Limbo/main coordinator/main HTTP adapter against the same real backend/PostgreSQL,with10 boundary modes and direct database checks per physical handle.

Final acceptance: **615 normal +105 SDK adapters +155 BFF +7 host +1 separate native integration test =883**,zero failures/errors/skips. The separate native test contains **10 modes/105 runtime assertions** plus owning PostgreSQL checks,not105 additional JUnit tests. Plugin tests are separately **74** (prior67+7 HTTP adapter tests),zero failures/errors/skips. Existing P in-process-fixture regression also reran15 modes/210 assertions;it is not the real-backend count. No frontend code changed in B;A's154unit/5 affected browser results remain prior evidence.

| Real native mode | Boundary and owning DB result |
| --- | --- |
| `normal` | Actual native RESULT→real outcome ACK→business registration→native registration→wire JoinGame/Limbo waiting status;real connection ends on close |
| `close-before-attempt` | Relay holds request before application;physical end commits first;delayed attempt refuses,no attempt/connection row |
| `close-routing` | Real attempt/decision committed but response held;physical handle ends before reply,no registration |
| `close-outcome` | Real RESULT committed but ACK held;independent physical end fences it,no connection |
| `close-registration` | Real registration committed but reply held;unknown returned ID still cleaned by physical handle |
| `tamper` | Actual final Player UUID rewritten by adversarial test listener;no business/native registration |
| `reconnect` | Old registration held/ended,new same-name/same-offline-UUID connection reaches waiting under a different handle/connection ID;late old reply never adopts it |
| `profile-unavailable` | Real name client receives503 fixture result;no native established result or connection |
| `lost-outcome-reply` | Actual backend outcome commit then relay drops HTTP response;native flow closes,old attempt terminal/no connection |
| `lost-registration-reply` | Actual connection commit then response lost;plugin never learns the connection ID,but independent physical-handle end terminates its stored connection |

Every mode exits own processes,has gameplay TCP0,no proxy errors,healthy/drained local native delivery,no unexplained fact loss and no falsely acknowledged native-end request. The relay changes delivery timing only;it forwards the actual authenticated application requests and preserves only safe method/path/status evidence,never credentials/bodies. Final real native aggregate:`LASVCPlugin/build/w09-login/real-native-7c9a942a-d97a-49ce-8743-574a4441bb73/evidence.json`. Final backend source/XML/artifact/native-report capture:`back-end/laslog-server/build/gateway-evidence/w09-b-1793093435955377700/evidence.json`;plugin capture:`LASVCPlugin/build/login-core-evidence/real-http-backend-1793091050533235400/evidence.json`. P fixture rerun:`native-login-p-run-5bdb5e1e-a216-4dcc-909f-ee622d603545`.

Final exclusion-tool recheck after explicitly adding the W09 bootstrap namespace also passes at `LASVCPlugin/build/login-core-evidence/final-real-http-backend-1793094160284101500/evidence.json`,with identical74 results/artifact hashes (not another test execution). Python compilation/scoped whitespace-conflict/source checks and frozen H17-payload verification pass;original upstream baseline stays clean. Final own-runtime process inspection finds no native/real-backend test process left running;existing work/unrelated processes remain preserved.

| Artifact | SHA-256 |
| --- | --- |
| Ordinary LASLOG Boot JAR |`0ced708e5fa8098a602a71e41e7301620e75dd32bbe85a355d6e36759e0b5c19`|
| Host tool JAR |`dcb9ee21d59def65ac0b33f189dea67873ecbf3cfd2c4338347488adce36e2b3`|
| Separate BFF JAR |`8fd2c7bcb9a8a11b3c38ab89b8e0da84a4a39cc63addb05415459cfc2b018e30`|
| Plugin plain JAR |`d01637b28802cf612cd147a0488f249828b0082918309fdd8f4348a7cce2b952`|
| Plugin bundled JAR |`85bcca66346e4c9c4947b76199703a25b815ceca876c4509aeb3047eeb0f27c1`|

The three LASLOG artifacts contain45 identical current gateway-core classes/current V38;only BFF contains the human-management controller/SDK,and no native fixture/test bootstrap is packaged. Plugin contains55 login core/HTTP classes:plain matches compiled bytes,53 bundled bytes match and the2 HTTP/Gson classes are compared after exact configured namespace,constant-pool and instruction-PC/ldc-width normalization. The bundled bytes themselves execute in the real native integration. No general stale-class hash exception is used;ordinary plugin metadata/entry stays unchanged and excludes native/Limbo/bootstrap fixtures.

Retained failures:the first HTTP/PG run had11/12 failures from one missing NULL column in the explicit attempt INSERT;fixed mapper now maps all24 columns. The P protocol764 regression recorded two gate callbacks despite one future because scheduler cancellation could race;an atomic once-claim fixes the fixture without weakening its exact-one assertion. Final native RESULT1 validation made the old malformed-sequence expectation400 rather than409;the updated test separately asserts valid-shape changed UUID under the same key remains409. Initial packaging comparison incorrectly expected Gson-relocated class bytes to be identical;explicit instruction/signature comparison handles Shadow's actual constant-pool/ldc rewrites while preserving runtime verification. Existing Hikari/Testcontainer shutdown and kapt warnings are retained observations,not suppressed or reported as production fixes.

From `LASVCPlugin/`,build current main client with Java25 and optionally rerun P fixtures. From `LASLOG/back-end/laslog-server/`,use Java21/Docker,reviewed SDK repository and an externally supplied Java25 path for the isolated proxy:

```powershell
.\gradlew.bat build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
.\gradlew.bat bootJar --offline --no-daemon --console=plain -PlasSsoBffRuntime=true -PlasSsoArtifactRepository=<reviewed-sdk-maven>
python ../../tools/gateway/verify_service_credentials.py --login
```

These tests are synthetic game clients and explicit loopback profile/credential fixtures,not valid Mojang-account/SSO/browser consent or production acceptance. P remains exact experimental snapshot16-derived ABI;positive gameplay transfer,Paper,client translators,collision/revocation/durable recovery,route-write/opening policy and real identity binding remain gates. W09-A capability catalogue stays47;V1–V37 and SSO inputs are preserved. No ordinary new entry,production credentials/configuration/deployment or SSO build/startup was activated.
