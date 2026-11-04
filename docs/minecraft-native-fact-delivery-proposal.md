# Native Minecraft Fact Delivery — Adapter Proposal

Current W09-H:[observed close recovery](w09-native-closure-recovery-contract.md) implements only minimal exact physical-close forced capture/replay against real gateway HTTP/PG,V43 independent closure evidence,three actual proxy kills plus outage continuation. Full native RESULT/CLOSED-detail durability/provider capture-before-loss and restore latestness are still separate. ADR-0037 preserves established gameplay on LASLOG unavailability/refuses new entry-transfers;historical L–N claims below retain their dated fixture scope.

- Date: 2026-10-25
- Status: reviewable proposal informed by W08-K/L; **not an implemented LASLOG API or accepted service-authentication scheme**
- Evidence: [W08 §16–17](w08-gateway-evidence.md#17-w08-l--http-fact-bridge-commit-ambiguity-and-read-only-reconciliation)
- Related: [gateway API draft](minecraft-gateway-api.md), [gateway rules](minecraft-gateway-contract.md), [takeover §5.1](minecraft-authentication-takeover.md#51-provider-comparison-and-narrow-observation-hook--w08-d-proposal)

### W08-M experimental follow-up

[W08 §18](w08-gateway-evidence.md#18-w08-m--client-journal-forced-proxy-crash-and-historical-recovery) adds a scratch append-only client journal and independent historical recovery process on unchanged K/L inputs.11 modes/103 assertions include five real forced proxy kills. Exact prepared operation keys/bytes survive tested process death;read-only recovery is default and explicit original-operation resubmission never restores native authority. A captured/prepared CLOSED can be recovered,but a close never delivered to the consumer remains observation loss. This narrows L's in-memory-only implementation gap without selecting a production outbox,repair policy,credential rotation,retention or power-loss/latestness guarantee. The proposed requirements below remain the production gate,not silently accepted M defaults.

## 1. Distinct identities and acknowledgements

| Identity / fact | Owner and meaning | Never substitutes for |
| --- | --- | --- |
| Native handle + sequence | Proxy process; actual connection's immutable RESULT/CLOSED facts | A human principal, service credential or business connection |
| Producer instance ID | Fresh proxy-process generation; reconnects still have distinct native handles | A persisted gateway identity or restart recovery proof |
| Authenticated gateway identity | LASLOG service authentication; owns allowed scopes/operations | A body-supplied gateway ID or administrator/browser token |
| Native observation stream | Optional collector/server-side association for native evidence, including failures before a normal attempt | A routing attempt, registered live LASLOG connection or gameplay session |
| Login attempt ID | LASLOG routing decision/evidence association with finite validity | A successfully verified identity or target authorization |
| Registered LASLOG connection ID | Server-issued post-handshake/evidence association under the owning contract | Native tracking UUID, collector stream ID or an arbitrary reconnect |
| K local receipt | Configured local consumer declares exact handle/sequence/kind processing | Durable server commit, current binding or gameplay permission |
| Historical server receipt | An authenticated service can observe a specific committed operation | Current liveness, valid attempt, retry window, binding or admission |

W08-L's `nativeStreamId`, fixture principals and `/__w08_l` paths are **test vocabulary**, not additions to `/api/v1/gateway`. Whether production needs a separate stream resource or embeds equivalent provenance in attempts is unresolved. Early secure-profile rejection may have native facts without any valid PreLogin/normal attempt; registration must not manufacture such an attempt merely to accommodate logging.

## 2. Submission proposal

Before sending a future real operation, the adapter must have a supported service identity and the corresponding server-owned association. It must preserve an immutable operation ID and serialization/digest for that operation; a timeout must not create a new ID for the same write. The final production canonicalization/hash algorithm, storage, retention and authentication rotation still need an owning contract.

An exact fact receipt should bind, at minimum, the authenticated owner's operation, producer generation, native handle, association ID, native sequence/kind and immutable payload identity. References are validated before K's local receipt can be completed. `200`, a valid JSON body or an unrelated operation receipt is insufficient. Server timestamps/state govern freshness; gateway clocks never extend attempt/window/challenge/pass validity.

Ordering distinguishes one RESULT from an independent CLOSED. CLOSED preserves the previously accepted original outcome/UUID/exact name/online mode; a PENDING close with no result is not negative credential evidence. Repeated GETs/notifications cannot become additional native results. Same-name/case/UUID reconnects use different handles/associations. An old operation's exact authorized replay returns its original receipt without undoing later closure or extending any deadline.

Authorize **before replay**, including current service status and association ownership. A key conflict refuses the operation; cross-gateway/target references never inherit another caller's receipt. The production contract must define transaction/locking/uniqueness and the authorization-to-commit race, not rely solely on an HTTP handler precheck. L proves selected fixture behavior, not that final production race.

## 3. Ambiguous submission is not a negative result

| Adapter observation | Possible server state | Local treatment |
| --- | --- | --- |
| Exact in-time authenticated receipt | Operation recorded | Complete only the matching still-valid local consumer stage; native commit still checks health/identity/liveness |
| Socket close, timeout or cancelled local future | No receipt, partial handling or already committed | Unconfirmed; refuse the affected new login/registration, retain ambiguity; cancellation is not remote rollback |
| Wrong/malformed/oversized receipt or redirect | No commit or an already committed write | No local success; do not follow redirects carrying credentials |
| Explicit401/403 | Current request not authorized; an older operation may exist | No new effect/receipt authority; no automatic credential substitution or downgrade |
| Later exact receipt after native timeout/closure | Historical operation may be committed | Diagnostic knowledge only for that ended local stage; never reset K's failure latch/reopen login |
| Receipt read finds original operation | Historical commit observed | Reconcile history; do not complete a previously failed native stage or revive connection/attempt |
| Receipt read404 | Not observed by that authorized read | Not proof the write never committed; do not silently issue a replacement operation |
| Receipt read unavailable/forbidden | Commit status remains uncertain | Preserve uncertainty, not fabricated rejection, success or liveness |

An implementation may later define bounded recovery/retry with the original key and exact bytes. It must distinguish explicit recovery from a genuinely new connection/operation. No automatic replay/retry policy, repair button, fault reset or credential rotation is accepted by L.

M tests an explicitly invoked **historical fixture** resubmission after an authenticated404,using the unchanged prepared operation rather than treating404 as proof of absence. Collector idempotency makes any racing original write the same operation. No such recovery policy is accepted for a real attempt/connection;current authorization still precedes submission and an old native stage stays ended.

## 4. Loss, closure and recovery

N follow-up: [W08 §19](w08-gateway-evidence.md#19-w08-n--recent-observation-leases-and-producer-generation-fencing) tests a separate recent-observation lane and producer expected-generation CAS on actual held K connections.10 modes/63 assertions show historical fact/receipt replay cannot renew deadlines,expired/closed/retired/collector-boot-lost evidence cannot reopen,and old in-flight observations are fenced after replacement. Local owner-loop probes can still observe an active channel after remote evidence expiry;therefore neither recent evidence nor expiry is instantaneous physical truth. N's lease durations,irreversible evidence expiry and one-selected-producer rule are experimental,not accepted failover/disconnect/re-establishment policy. Native capture-before-consumer and actual business commit/liveness remain separate gates.

A collector can have a committed RESULT without CLOSED even after the proxy physically ends the connection: native failure can drop later close facts, an HTTP result may be lost, or the process can crash. Therefore a nonterminal observation stream is **not proof of a live game connection**. Production connection leases/heartbeats, process-generation fencing, lost-close handling, stale/unknown diagnostics and retention must be specified separately. Never invent an exact close reason from a missing receipt or process restart.

L's server-side SQLite/WAL fixture survives its own process restart after a committed operation; this is **not** PostgreSQL implementation, power-loss/restore/latestness evidence or a durable proxy outbox. L's Java adapter keeps a bounded in-memory operation inventory. A proxy crash loses that inventory and may leave an orphaned server record; the graceful same-name restart control only proves a fresh producer/handle/stream, not recovery of unsent facts.

M's separate journal now forces CAPTURE,immutable OPERATION and submission-state frames in an exclusive file before selected I/O/ack boundaries,and a fresh JVM can read/resubmit known historical operations after a forced proxy kill. Complete-frame corruption and competing writers are rejected;explicit prefix-only tail repair is tested. It does not recover a fact never captured or an operation not prepared,prove complete-valid-prefix latestness,or replace a production protected/encrypted/retained/compacted outbox with finite retry budgets. The consumer journal sits after K's dispatcher:K may drop CLOSED before the adapter ever sees it. No file record fabricates that missing native fact or a live lease.

Before a real adapter is enabled, decide and verify:

1. Who durably owns operation identity, body fingerprint, submission state and deadlines before network I/O; which minimal data can be retained and for how long.
2. How a new producer generation fences old association/lease authority and reconciles orphaned records without using names/IPs/UUID equality as connection identity.
3. How ambiguous accepted operations, missing close facts, duplicate/reordered receipts and restore/restart interact with terminal state and browser/game security.
4. Which recovery operations are idempotent, finite and authorized; no retry may mint a new right or extend the original time budget.
5. How all previously established gameplay sessions remain governed by their own current authorization/revocation contract rather than a global observation-outage policy borrowed from the experimental latch.

## 5. W08-L evidence and limits

The separate loopback collector uses dedicated **ephemeral fixture credentials** mapped to two fixture principals, scratch SQLite transactions/WAL, exact-byte SHA-256 fingerprints, strict request keys and RESULT/CLOSED monotonicity. The K Java consumer waits for registration and exact fact acknowledgement before producing its local receipt. It has finite request/body limits, no redirects and no application mutation retries. Read-only reconciliation runs only after a fixture control signal and cannot complete submission futures.

The ten accepted scenarios cover normal RESULT+CLOSED, exact/concurrent replay and conflicts, cross-gateway/current-revocation refusal, gaps/cross-handle references, immutable evidence/terminal state, commit-then-drop response at registration and fact submission, late valid response, invalid/oversized acknowledgement, redirect trap, revoked caller and fresh proxy restart. The two commit-drop scenarios really restart the collector process and read retained records afterward. The report is [W08 §17](w08-gateway-evidence.md#17-w08-l--http-fact-bridge-commit-ambiguity-and-read-only-reconciliation).

This is evidence for the **separation of commit knowledge and native authority**, not final service semantics. The fixture does not implement TLS/mTLS/OAuth provisioning, credential rotation, target scopes, PostgreSQL races, durable client submission/closure recovery, exhaustive response schema/duplicate-field handling, production load/backpressure or accepted receipt retention. Its SQLite tables, namespace, TTL controls and principal map must not be copied as V1 defaults.

## 6. Integration gates and next work

Relevant D3 gates remain: **R10** service identity/provisioning/revocation/scopes, **R07** deadlines/liveness/retention, **R11** current reductions versus actual transfer commit, **R12** persistent operation/association constraints, and **R13/R14** supported provider/plugin/collision behavior. **R02/R03** remain independent routing-window decisions; local delivery failure, historic receipt or unknown closure chooses none of them. Browser binding still requires current human session/eligibility/consent and its own server-owned challenge.

Next implementation requires the reviewed mapping from native evidence to the real attempt/connection model, an explicit durable submission/recovery owner, a selected service-authentication contract and real database concurrency tests. W09 real routing/binding/admission is not enabled by this proposal. SSO owns identity/credentials; no business permissions are added to identity tokens or inferred from a Minecraft UUID. Catalogue remains V36/`w07-p1`/46.
