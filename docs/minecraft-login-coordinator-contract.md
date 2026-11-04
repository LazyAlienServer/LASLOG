# New Minecraft Login Coordinator — Internal Contract and Implemented Core

[W09-J](w09-configured-plugin-entry-contract.md) now supplies normal configured entry/runtime lifecycle and an isolated exact-P distribution. The existing core is reused;normal startup no longer selects legacy boolean checks. Plugin105 and configured5/64 plus current expiry/transfer/recovery regressions pass. Verified758/Limbo only;modern original UUID provenance,stock provider and production acceptance remain open. Older entry-pending statements below retain dated scope.

[W09-H](w09-native-closure-recovery-contract.md) adds independent minimal observed-close journal/recovery and closure lookup;it never resumes an old coordinator/permit from history. New native/registration/target dispatch checks local capture health;established gameplay is not mass-kicked for LASLOG outage per ADR-0037. Business `/end` cannot stand in for exact physical signal. Plugin100/current four native tasks pass;uncaptured close stays pending,production bootstrap/provider/restore gates remain.

[W09-F](w09-gateway-execution-command-contract.md) adds main bounded independent GatewayExecutionPoller/strict HTTP commands and exact-owner execute. Per-target monotonic floors guard held ALLOW and unused permits;claimed old native transfers/affected active targets terminate the exact channel and wait its physical close future. Independently known unrelated targets survive,regrant never resets floors,unknown owner stays pending,lost secret-free ACK is cached/replayed. Plugin91 and actual10/96 native/Paper matrix pass;production/durable crash/liveness boundaries remain explicit. Older O–E evidence below is historical.

[W09-E](w09-positive-paper-transfer-contract.md) requires explicit native `transferTimeout` distinct from service deadline. Failed/timed-out native completion invalidates the old sequence/fence;claimed unknown commit ends the exact flow instead of racing waiting re-entry against late arrival. Original Limbo exits via public RegisteredServer hook/actual post-connect completion. Three new tests bring plugin83;transfer8/73 verifies positive arrival and **reproduces**,not closes,R11 remote reduction-after-ALLOW.

- Date: 2026-10-26
- W09-D update: main coordinator now directly calls `TargetAdmission`,without `prepareAdmission`/JoinPass/preparation deadline or issuance-ambiguity state. Main `HttpLoginBackend` implements strict actual direct admission. Plugin80/real browser-native6/68 direct DENY/B10/105 pass;positive physical commit/provider remains next.
- Status: main core and W09-C isolated real native/Limbo/browser/BFF confirmation tested; production entry,offline session/pass and complete target/provider acceptance remain pending
- Sources: [identity rules](identity-and-minecraft-access.md), [ADR-0020](adr/0020-use-one-authentication-route-per-name.md), [ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md)
- Wire boundary: delivered W09-A/B/C fields follow their owning [gateway API](minecraft-gateway-api.md) contracts; remaining internal admission ports are **not** new accepted endpoints or schemas
- Evidence: [W08-O §20](w08-gateway-evidence.md#20-w08-o--main-source-new-login-coordination-core), [W08-P §21](w08-gateway-evidence.md#21-w08-p--real-native-event-and-limbo-wiring-of-the-new-coordinator)

W09-C integration update (2026-10-28): [§4](w09-minecraft-browser-confirmation-contract.md#4-real-native--browser--confirmed-state-loop--2026-10-28) adds actual challenge mapping/strict link validation and main bounded `ConfirmationPoller`,with owner-thread once-only notification and finite waiting expiry. Six real native/Limbo/static-browser/BFF/PG scenarios/64 named checks pass;plugin78 andfrontend157unit/5 browser pass. Admission preparation remains explicitly unavailable. Older B/O/P statements below retain their dated scope.

Historical W09-B update: [actual HTTP/backend contract](w09-login-attempt-connection-contract.md) supplies main `HttpLoginBackend` and separate `NativeConnectionLifecycle`;B did not change core source. Independent physical-handle end and10-mode real-native cleanup remain verified,including a current-artifact regression. B's pending-only registration/challenge-unavailable scope is superseded by C;production/provider/admission acceptance remains separate.

## 1. Implementation and ownership

Main source package `LASVCPlugin/src/main/kotlin/com/LZAlien/lASVCPlugin/gateway/login/` now contains:

| File/component | Implemented responsibility |
| --- | --- |
| `RoutingRules` | Accepted UUID-hint-first/name-route/window/profile selection using supplied authoritative facts;no I/O or state writes |
| `LoginCoordinator` | Asynchronous per-physical-connection routing→identity→registration→waiting/confirmation→target-decision lifecycle |
| `LoginContracts` | Explicit native channel,waiting,backend,admission and end-observation ports;redacted secret wrappers |
| `ConfirmationPoller` | Explicitly bounded tracked connections/single-flight current-state reads,owner-thread confirmation notification and shutdown/untracking;not ongoing gameplay enforcement |
| Existing `LasLogAdmissionClient` | Implements `TargetAdmission`;its existing bounded/reference/expiry-checked JSON transport is reused |

The coordinator generates **operation/transfer correlation IDs only**. Attempt and business connection IDs come exclusively from `LoginBackend` replies and are checked against the original request/native handle/identity. Native handle is not a Minecraft UUID or human principal. A once-per-channel claim and reference identity prevent restarting an ended physical object or attaching a reconnect by equal name/UUID.

Each native/waiting effect and state transition uses that exact channel's owner executor. Service/HTTP adapter invocation runs on a separately injected service executor:the timeout covers queueing,method invocation and its returned stage,including a method that blocks before returning. Queued work checks local termination before starting;an executor that runs it on the native owner is refused. Runtime construction must supply a dedicated bounded,nonblocking/rejecting service executor and keep it alive for cleanup before shutdown;the core does not preempt an already blocking service method or create a production pool policy. Configurable service/waiting/capacity limits and browser confirmation origin are mandatory inputs,with no copied defaults. Timeout does not prove remote rollback;adapters still own bounded transport,durable submission and reconciliation.

## 2. Selection rules versus server authority

`RoutingRules.select` implements:

- Original client UUID present:matching validated official profile selects PREMIUM;unequal or definitively absent profile selects OFFLINE;unavailable lookup cannot fall through to a name route/window.
- UUID absent:current matching name route dominates,then a still-effective shared window,then profile found/absent/unavailable. A stored PREMIUM route never automatically downgrades.
- Unknown/synthesized/malformed provenance is rejected before routing I/O;it never becomes ABSENT.
- Route/window keys use locale-independent lowercase;offline UUID calculation preserves exact name/case.

The caller must provide validated,current lookup/cache facts for the actual name;this pure function does not fetch official data,open/reopen windows,establish routes or decide unresolved R02/R03/R06 write policy. `LoginCoordinator.begin` consumes a server-established attempt decision via `LoginBackend`,validating its references,branch,expected premium UUID and deadline. No local selector result grants an identity or target.

## 3. Main lifecycle and native event timing

Core phases are:

```text
ROUTING -> HANDSHAKE -> REGISTERING
                              |-> WAITING_CONFIRMATION -> IDENTITY_CONFIRMED
                              |-> IDENTITY_CONFIRMED
any live phase ---------------------------------------> ENDED
```

Recommended adapter sequence,subject to the supported native/waiting contract:

1. **PreLogin:** retain the exact physical channel and original field provenance;await `begin`,then execute the returned native handshake mode. Reject existing denials/unsupported inputs;do not infer identity from the client UUID.
2. **Established native RESULT:** call `recordNativeIdentity` from the trusted native fact adapter. It validates mode/name/UUID against the decision and asynchronously records the outcome. The consumer's completion depends on that outcome receipt,**not** Login/Player registration. Exact duplicate established facts share the existing receipt even after the initial attempt expires,without another submission/deadline extension or kicking established gameplay;contradictory evidence ends the local flow. Ended/reconnected channels still cannot use the old context.
3. **Final identity/Login:** call `finishIdentity`;it may arrive before the outcome response and waits on the independent evidence stage. It checks final UUID/exact name/mode,requests the server-owned connection and validates the reply. OFFLINE cannot receive NONE to skip current-owner confirmation. A repeated equal final profile returns the **current view**,not an old cached waiting result.
4. **Native formal registration:** the native framework/provider completes its own commit and receipt/identity/liveness checks. This is distinct from business connection registration. The channel must report `isRegistered` accurately.
5. **Waiting presentation:** after native registration,request `presentWaiting` for a pending-confirmation flow. It waits for the configured waiting adapter to be entered,then requests and displays the challenge. It must not wait for Paper entry **inside LoginEvent** before native registration. Likewise,do not return a PostLogin task waiting for the default initial connection if that connection itself starts only after PostLogin completes. The real adapter must coordinate initial selection/arrival without this cycle and own the supported virtual-Limbo integration.
6. **Browser confirmation:** only an authenticated backend read can update the core to IDENTITY_CONFIRMED;the core never accepts a local browser boolean as ownership. State references/version are checked:older reads cannot regress state,same-version contradictory state is refused,confirmed cannot become awaiting,and ENDED prevents late success. A newer terminal version is retained in the returned ended view.
7. **Target request:** use `requestTarget` for the actual controlled server key. Every new intent gets a new sequence/transfer operation;no admission is cached between targets. Unknown/waiting targets never enter the gameplay path.
8. **Actual close/shutdown:** deliver `close` before stopping owner executors;`shutdown` fences new starts/commits and ends each current channel. Native pre-Player close/capture/expiry delivery is still the adapter's responsibility;the core is not an autonomous physical-liveness monitor.

The implemented core currently presents through an adapter that reports native formal registration. Early Limbo queue/presentation requires a reviewed provider bridge,not a claim that all virtual waiting is already wired. No pending backend service stage should wait on the native commit it is gating.

## 4. Waiting, challenge delivery and confirmation

`LoginWaiting` is explicit PAPER/LIMBO configuration. The Paper waiting key must be disjoint from gameplay target mappings. Adapter entry/status/presentation effects must preserve exact channel identity and actual waiting restrictions. A configured unavailable waiting environment fails that entry;the core does not silently fall through to gameplay or another topology.

Challenge requests carry only connection/operation/replacement references,not a caller-selected human/mode/UUID. Replies match connection,purpose,mode and exact established name. Links use the injected first-party origin;expired/wrong-origin secrets are not displayed. Snapshots retain metadata only;`ConfirmationLink`/challenge `toString` redact secrets. Adapters exclude raw secrets from transport/journal/audit/idempotency response storage. ADR-0035 removes JoinPass/preparation types.

Unknown first challenge delivery retains the original operation. `retryChallengeDelivery` explicitly reuses that operation;metadata-only replay is never turned into a stored plaintext URL. `replaceChallenge` explicitly uses a new key plus the known old challenge ID. Old success/failure callbacks cannot overwrite newer replacement or confirmed state. The backend still owns the accepted five-minute challenge lifetime,single-use consumption,current human/SSO eligibility,onboarding and ownership rules;the coordinator does not implement browser endpoints.

Waiting limits are enforced on relevant operations with the injected clock. The runtime driver must schedule/reconcile expiry and the accepted physical-end behavior;the core does not invent a production waiting duration or automatic kick policy.

## 5. Per-target admission and commit guard

Under ADR-0035/W09-D the coordinator directly calls `TargetAdmission.check` with recorded connection ID,new transfer ID/sequence and actual target. `prepareAdmission`,JoinPass and the former initial-pass uncertainty barrier are removed. A new offline connection remains blocked until current-owner browser confirmation;the confirmed connection is the server-managed session.

Each target,including first entry and later switches,gets a fresh current decision without another browser prompt within the same physical connection. An unknown response grants nothing;an explicit new transfer uses a new ID/sequence and evaluation,no ticket recovery or automatic POST retry. Disconnect/relink/security invalidation cannot attach old authority to a new connection.

An ALLOW requires a nonempty opaque decision ID and future expiry;empty legacy `Allowed()` cannot authorize the new flow. A permit is exact-target,single-use,owner-thread-only and rechecks active context/latest intent/local invalidation fence/confirmed phase/decision deadline at **actual adapter claim**. New intents,unknown targets,close,shutdown or invalidation make old permits unusable. Success without claim or a wrong-target move ends the local flow;detection is not a whole-process sandbox.

The runtime adapter must own the final selected target/all redirects and call `permit.claim(actualTarget)` immediately at its native critical boundary. Cross-system/unobserved revocation races and post-claim transport uncertainty still require R11;the in-memory permit is not a signed server ticket or whole-process sandbox.

DENY/unavailability on B does not disconnect an actual existing managed A or automatically try another gameplay target. Without gameplay,the core enters restricted waiting and presents the reason. After known arrival,it clears waiting-entry state so a later return reacquires waiting. Every later target performs fresh direct admission.

## 6. Close, late registration and unknown work

Local close immediately fences the context;pending stages cannot revive it. Server registration arriving after close/timeout is not adopted or attached to a reconnect. Only a reply matching the original registration request can produce a stable end operation for that returned connection. Native disconnect failure still attempts known remote end;unknown/failed end acknowledgement is explicit.

`EndStatus` distinguishes local-only,registration-unconfirmed,end-acknowledged and end-unconfirmed. `EndObserver` is nonblocking/thread-safe local observation;it is not durable submission. The backend/transport implementation must durably own unknown registration/end work and survive owner-executor shutdown/process crash. Late attempt records,unused passes/challenges and invalid/mismatched server replies need their own authoritative expiry/reconciliation;the core does not fabricate an ID or claim remote rollback.

## 7. Evidence and integration gate

`LoginCoordinatorTest`34 + `RoutingRulesTest`7 =41 new tests;full plugin test task67 passed/0 failures/errors/skips. Tests use actual single-thread owner executors,bounded service executors,controlled service futures/a synchronously blocking method,clock boundaries and one real loopback HTTP admission call through `LasLogAdmissionClient`. They are not real SSO/browser/native/waiting/backend acceptance. Four actual red transition regressions plus one expired-exact-replay red and final source/XML/artifact hashes are retained in [W08-O §20](w08-gateway-evidence.md#20-w08-o--main-source-new-login-coordination-core).

W08-P adds `src/w08LoginAdapter/.../NativeLoginAdapter.java` outside normal source sets. A full-source K derivative exposes exact early physical-owner access;the bridge supplies PreLogin/required RESULT/Login/PostLogin/physical-close/selected-target wiring without reflection. Actual close fences immediately rather than waiting behind RESULT delivery. Bounded contexts survive only until CLOSED consumption;dropped delivery can retain a slot rather than silently reallocating unlimited state. Failed identity submission is terminal local disposition,not backend acceptance. The separate fixture enters original Limbo after native registration without a PostLogin/default-target wait cycle.15 real-proxy modes/210 assertions include actual wire JoinGame/challenge receipt,late cleanup/reconnect isolation and confirmed-but-denied waiting retention;all gameplay TCP0. Ordinary build/test tasks were UP-TO-DATE with O's67 results retained;fresh packaging verification confirms49 unchanged current core classes and no P leakage.

The P backend is explicitly in-process test ports,not real `LoginBackend` HTTP/service/persistence or browser consent. Direct-client protocol764 UUID provenance is tested only before handshake completion;normal Limbo is758,not a Via/modern-waiting matrix. Native ALLOW/actual target arrival,competing same-target requests,final redirects and post-claim revocation are not validated by the negative transfer tests. No ordinary entry is activated. Internal DTO correlation/session/version fields require mapping to a supported service contract;they do not freeze wire schemas or service credential provisioning. Paper/full waiting restrictions/expiry driver,R02/R03/R06 policies,R07 lifetimes,R10 service identity,R11 actual commit,R12 persistence and provider/client/collision gates remain. W09 real connection/binding/admission is not activated. Catalogue remains V36/`w07-p1`/46;SSO/production untouched.

The final P adapter denies a captured target before asynchronous owner dispatch;failure/rejection cannot retain its initial allowed result. Original Limbo may perform early protocol/profile work independently;only the coordinator's waiting-port effects are guaranteed post-registration. The final matrix and source hashes are in §21.
