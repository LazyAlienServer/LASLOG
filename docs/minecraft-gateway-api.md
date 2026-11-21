# Minecraft Gateway API — Field Contract Draft

T17/V49 now implements the separate [human OFFLINE release contract](t17-offline-identity-release-contract.md): GET `/api/v1/me/minecraft/offline-identities/{identityUuid}` for current own ACTIVE OFFLINE detail; POST `/api/v1/me/minecraft/offline-identities/{linkRef}/release` with original `Idempotency-Key` and strict `{confirmed:true,saveHandoverAcknowledged:true,expectedRevision:"0"}`; GET `/api/v1/me/minecraft/offline-unlink-operations/{operationRef}` for the original principal's minimal exact-operation execution/physical result. No ETag/If-Match pseudo-version; stale revision409 VERSION_CONFLICT; foreign/missing/PREMIUM404. Release requires initiating-login recent password and current owner, with 202 while captured commands are pending; neither 200 nor RELEASED means physical closure. Old native/challenge/ALLOW/replay cannot authorize the new link generation. Machine wire is unchanged; PREMIUM unlink/legacy routes remain undecided, not aliases of this API.

2026-11-03 V45/[ADR-0038](adr/0038-discover-gateway-endpoints-and-bind-business-servers.md): the [endpoint contract](gateway-endpoints-contract.md) implements GET/PUT `/api/v1/gateway/endpoints`,platform GET inventory/PUT endpoint binding and name+endpointRevision admission. Normal plugin no longer sends configured business UUID targets;LASLOG resolves the exact authenticated gateway/name binding. Response retains resolved targetServerId and adds targetServerName/endpointRevision. Existing UUID wire is pre-inventory compatibility only. Endpoint changes invalidate replay/queue durable old-target execution;other draft sections retain their explicit status.

W09-H:[physical-close recovery wire](w09-native-closure-recovery-contract.md) implements GET `/api/v1/gateway/native-connections/{handle}/closure`→200/no-store `{nativeHandle,state:PHYSICAL_CLOSED|UNKNOWN,acceptedAt}` under current exact gateway proof. V43 separates independent accepted close from business-END strings;historical replay/read grants no new native authority. ADR-0037 preserves established gameplay during LASLOG outage while new entry/transfers require current authorization;pending execution remains pending.

W09-G:[source-wide status contract](w09-game-reduction-reporting-contract.md) adds existing-source mutation202/X-Game-Execution and current-caller object execution GETs for bans/server/platform/visitor/gateways. These cumulative aggregates include cascades and prior pending work,not single-operation receipts. V42/47;18/184 native active-source matrix and675ordinary/104BFF pass. Machine poll/ACK wire remains W09-F;no human link-release or SSO management endpoint is invented.

Current W09-F:[durable execution protocol](w09-gateway-execution-command-contract.md)/ADR-0036 implements gateway GET execution-commands(long poll),GET command status and POST exact-owner ACK. Admission includes decimal-string executionVersion;owner floors guard delayed ALLOW/permits. Entitlement remove/surrender202/X-Game-Execution and management/holder execution GET separate facts from receipts. V41/catalogue47;672ordinary/95selectedBFF/91plugin/transfer10/96 pass. Historical E below is superseded for this tested seam;other draft APIs remain proposals.

W09-E:[actual positive Paper transfer](w09-positive-paper-transfer-contract.md) verifies delivered admission in the real native/Limbo/client path. No arrival/commit/revocation command API is silently added. A timely old ALLOW delivered after source reduction still reaches Paper in the8/73 measured R11 gap;production commit remains unready.

- Date: 2026-09-29
- Current W09-D: [direct-admission contract](w09-direct-minecraft-admission-contract.md)/ADR-0035 removes independent tickets;confirmed OFFLINE reads now report `offlineSessionReady:true` after current checks. V40/658 ordinary/93 selected BFF/80 plugin and browser-native6/68 direct DENY pass. C/B paragraphs below retain their original false-readiness/pending-only snapshots.
- Status: W09-A service credentials, W09-B login records, W09-C confirmation and W09-D direct per-target admission are implemented under their owning contracts; independent Join Pass is removed by ADR-0035; remaining event/commit/provider fields stay proposals
- Depends on: [gateway rules](minecraft-gateway-contract.md), [authentication takeover](minecraft-authentication-takeover.md), and [ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md)
- Common wire/persistence and service identity follow their owning contracts;the selected credential mechanism is now ADR-0033/W09-A. Unresolved game routing,lifetime,binding and admission fields below remain proposals. Examples use illustrative identifiers only.

### W08-L adapter boundary — 2026-10-25

W09-C integration (2026-10-28): [owning §4](w09-minecraft-browser-confirmation-contract.md#4-real-native--browser--confirmed-state-loop--2026-10-28) verifies the actual native/browser/BFF/PG confirmation path. The following delivered subset supersedes the corresponding draft fields below; no pass/admission API is added:

| Actual method/path | Request and response `data` |
| --- | --- |
| `POST /api/v1/gateway/connections/{id}/challenges` | Gateway Bearer/current ownership; `Idempotency-Key` equals `{operationId,replaceChallengeId:null|UUID}`'s operation.201 `{operationId,connectionId,challengeId,purpose,mode,exactName,expiresAt,confirmationUrl,secretDelivery}`. URL only on `FIRST_DELIVERY`,fragment token bound to challenge ID; exact replay returns null URL/`ALREADY_DELIVERED`. |
| `POST /api/v1/minecraft/challenges/inspect` | Current BFF cookie/Origin/CSRF; `{token}` → `{challengeId,purpose,mode,exactName,expiresAt,bindingStatus,routeEffect}`. No binding or consumption. |
| `POST /api/v1/minecraft/challenges/confirm` | Same browser gates; `{token,confirmed:true}` → `{challengeId,bindingStatus,connectionState:"IDENTITY_CONFIRMED",linkId,repeated}`. Principal comes from local SSO custody,not game/browser input fields. |

Six isolated scenarios/64 named checks plus browser/DB assertions pass. The existing GET connection state remains the machine confirmation observation; `offlineSessionReady:false`,no target ALLOW. Current plugin78/frontend157unit/5 generated-page browser pass; real SSO/provider/Paper and production acceptance remain separate.

W09-C local update (2026-10-27): [confirmation contract](w09-minecraft-browser-confirmation-contract.md) extends the actual registration/read boundary with `CONFIRM_OFFLINE_CONNECTION`, `CONFIRM_LEGACY_ROUTE_OWNER` and linked PREMIUM `NONE`/`IDENTITY_CONFIRMED`. Reads/replays validate current SSO/link/route state; `offlineSessionReady` remains false. Complete ordinary636/selected BFF93 pass. The B snapshot below remains historical; this does not adopt the remaining draft pass/admission fields.

W09-B update (2026-10-27): [implemented attempt/connection contract](w09-login-attempt-connection-contract.md) supersedes §§2–3 **for the delivered subset**,with exact operation/native-handle/sequence echoes and strict owned-record state. Actual endpoints now create attempts,record established outcomes,register/read/end pending connections and end by physical handle even before a reply exists. Browser challenge/pass/admission remain absent;registration only returns BIND_IDENTITY/AWAITING_CONFIRMATION.883 backend/native JUnit cases,74 plugin tests and10 real-backend/native modes/105 runtime assertions pass. The larger draft outcome/events/retryWindow fields below are not silently promoted:failed native facts use the explicit native-end contract,no window writer is installed. See the owning document for exact current JSON and V38 persistence.

W09-A follow-up (2026-10-27): [service credential contract](w09-gateway-service-credentials-contract.md)/[ADR-0033](adr/0033-use-laslog-managed-single-gateway-credentials.md) delivers actual `GET /api/v1/gateway/service` and platform-only `/api/v1/admin/gateways` create/detail/scope/rotate/revoke HTTP APIs with V37 persistence,current-generation/target-scope checks and single-delivery secrets.860 JVM/SDK/BFF/host tests pass. This closes the selected single-key mechanism/local service boundary,not the proposed login-attempt/outcome/connections/challenge/admission routes below. The plugin's real backend port and per-record ownership still need those implementations;no fixture connection ID is promoted to real registration.

O follow-up: [§20](w08-gateway-evidence.md#20-w08-o--main-source-new-login-coordination-core) implements an [internal coordinator](minecraft-login-coordinator-contract.md) with typed backend/native/waiting ports and the existing JSON admission client. Internal operation/session/version fields require reviewed wire mapping;they do not add a `prepareAdmission` endpoint or freeze missing reply fields. Real attempt/connection/challenge/browser/pass/service implementations remain pending.

P follow-up: [§21](w08-gateway-evidence.md#21-w08-p--real-native-event-and-limbo-wiring-of-the-new-coordinator) connects that unchanged core to actual native events/physical close and original Limbo in a separate provider fixture (15 modes/210 assertions). `fixture-attempt-*`/`fixture-connection-*` are in-process port replies,not LASLOG-issued production IDs or implemented HTTP routes. Real service authentication/current pass-session/browser/durable unknown-end mapping remains required;negative target tests do not accept native ALLOW/commit.

N follow-up: [§19](w08-gateway-evidence.md#19-w08-n--recent-observation-leases-and-producer-generation-fencing) adds only `/__w08_n` recent-observation/generation fixtures. Historical native receipts do not renew those records;recent evidence is not physical liveness or gameplay authority,and expiry can coexist with a local active channel. Current-service/producer fencing,production lease re-establishment and heartbeat fields remain to be reviewed;no new `/api/v1` endpoint or accepted takeover policy is implied.

M follow-up: [§18](w08-gateway-evidence.md#18-w08-m--client-journal-forced-proxy-crash-and-historical-recovery) proves selected forced-proxy-kill recovery of prepared fixture operations,including an actually captured CLOSED. Default read-only and explicit original-key historical resubmission cannot create native/connection authority. This adds no production endpoint,recovery action or retention policy;consumer-upstream loss and real association/service/liveness contracts remain open.

[Native fact delivery proposal](minecraft-native-fact-delivery-proposal.md) and [evidence §17](w08-gateway-evidence.md#17-w08-l--http-fact-bridge-commit-ambiguity-and-read-only-reconciliation) separate K local receipts,collector observation streams,login attempts and real registered LASLOG connections. The existing outcome/events draft does not yet freeze native handle/sequence acknowledgements,service provisioning or durable submission recovery. L implements only `/__w08_l` loopback fixture routes,not these endpoints. A committed operation with a lost reply remains locally unconfirmed;diagnostic receipt reads and late ACKs never revive a failed native connection. Missing CLOSED cannot prove liveness. Preserve these boundaries when reviewing final field/schema/retention and recovery contracts.

### Implementation evidence — 2026-10-01

LASVCPlugin now contains a standalone admission HTTP client implementing this draft request/response shape, with reference/expiry checks and bounded transport. The actual proxy listener still uses the existing boolean PlayerAuthURL, now asynchronously with selected-target and connection/transfer race protection. The JSON client is not wired to live connections because LAS LOG registration and identity-confirmation endpoints are not implemented. No invented local ID is treated as a registered LAS LOG connection. 17 HTTP/event/concurrency tests and plugin packaging passed; a live proxy/LAS LOG end-to-end run remains pending.

## 1. Wire conventions and authority

- Base paths are `/api/v1/gateway` for service calls and `/api/v1/minecraft` for browser confirmation. Use HTTPS and the gateway's dedicated authenticated service identity. Resolve `gatewayId` from authentication, never from a user-supplied body.
- All calls are authorized for the recorded attempt/connection and configured managed-server scope. A gateway reports observed network evidence; browsers cannot report official authentication or impersonate a principal. The binding principal comes from the current LAS LOG browser session.
- Use JSON, opaque non-reusable IDs, RFC 3339 UTC timestamps, and canonical hyphenated UUID strings. Preserve `exactName`; derive `nameKey` server-side with locale-independent lowercase. UUID comparisons use parsed values.
- Proposed success shape is `{"requestId":"req-example","data":{}}`. Error shape is `{"requestId":"req-example","error":{"code":"CONNECTION_ENDED","message":"This connection has ended."}}`. Neither shape embeds credentials or private account details in errors.
- Mutations require `Idempotency-Key`, scoped to service/browser principal and operation. Same key plus different body is `409 IDEMPOTENCY_CONFLICT`. Authorize before replay. A replay acknowledges the original operation, not a new right to connect, revive a link, or extend a deadline. Idempotency-record retention remains to be selected.
- Secret-bearing responses use `Cache-Control: no-store`. Exclude bodies/tokens from access logs, traces, analytics and generic idempotency-response storage.

## 2. Login attempts and evidence

### `POST /gateway/login-attempts`

Required fields: `gatewayConnectionId` (fresh per actual client connection, scoped to gateway), `exactName`, `clientProtocol`, `effectiveProtocol`, and `uuidSource`. Optional: `declaredUuid`.

`uuidSource` is `CLIENT`, `ABSENT`, `SYNTHESIZED`, or `UNKNOWN`, reported by the trusted gateway adapter. `CLIENT` requires an original client field and parsed UUID. `ABSENT` requires actual omission in a protocol allowing it. A required-field parse error is not `ABSENT`. Synthesized/unknown provenance returns `422 UUID_SOURCE_UNSUPPORTED` until an adapter can establish the original field; never silently choose a branch.

Return `201` with `attemptId`, `gatewayConnectionId`, `routingMethod`, `selectedMode`, `decisionReason`, `issuedAt`, and `expiresAt`. `UUID_HINT` includes `profileEvidenceId` and an `expectedPremiumUuid` only when selecting PREMIUM; `LEGACY_NAME` includes `routeGeneration` and, if used, `retryWindowId`. Attempt-decision validity is finite but its duration is still an implementation parameter.

`decisionReason` candidates: `UUID_PROFILE_MATCH`, `UUID_PROFILE_MISMATCH`, `PROFILE_ABSENT`, `LEGACY_ROUTE`, `LEGACY_RETRY_WINDOW`, `LEGACY_PROFILE_PRESENT`. Official profile lookup errors without usable state return `503 PROFILE_LOOKUP_UNAVAILABLE`; an old name route cannot replace the UUID branch's lookup.

The response instructs the handshake; it never grants a gameplay admission. Retransmission with the same key preserves its original deadline.

### `POST /gateway/login-attempts/{attemptId}/outcome`

Fields: `eventId`, `outcome`, `observedAt`, and optional `verifiedProfile` (`uuid`, `exactName`) for `PREMIUM_AUTHENTICATED`. Outcome values: `PREMIUM_AUTHENTICATED`, `OFFLINE_PROFILE_READY`, `AUTH_REJECTED`, `INCOMPLETE_UNKNOWN`, `DEPENDENCY_UNAVAILABLE`, `ADMINISTRATIVE_REJECTION`, `DISCONNECTED`. Server reception time and attempt state govern freshness; gateway timestamps cannot extend it.

Successful mode/evidence must agree with the original decision. Preserve original official evidence separately from a later mutable player profile. Terminal evidence cannot be rewritten by an older event. `INCOMPLETE_UNKNOWN` is not relabeled as a failed official verification.

Return an acknowledgement and `retryWindow` as absent or `{windowId, expiresAt}`. Only the still-to-be-validated LEGACY_NAME outcome predicate may open a window, after atomically rechecking that no route has since been established. UUID_HINT outcomes never alter fallback state. Duplicate events do not extend five minutes.

## 3. Live connection registration and state

### `POST /gateway/connections`

Fields: `attemptId`, `gatewayConnectionId`, `onlineMode`, `originalProfile` (`uuid`, `exactName`), and `effectiveProfile` with the same shape. Bind these to the attempt; the gateway cannot select another principal or change `routingMethod`.

Require successful mode establishment. PREMIUM must use validated official evidence; UUID_HINT premium results must match its expected UUID. OFFLINE must equal the server-recomputed UUID from the precise login name. An unauthorized final profile/name rewrite returns `409 IDENTITY_EVIDENCE_MISMATCH`.

Return `201` with `connectionId`, `routingMethod`, `mode`, `effectiveUuid`, and `confirmationRequirement`: `BIND_IDENTITY`, `CONFIRM_OFFLINE_CONNECTION`, `CONFIRM_LEGACY_ROUTE_OWNER`, or `NONE`. `NONE` does not mean the target server is allowed. Exact reconnects always obtain a new connection identity; retrying the original registration does not.

### `GET /gateway/connections/{connectionId}`

Return `stateVersion`, `state` (`AWAITING_CONFIRMATION`, `IDENTITY_CONFIRMED`, `ENDED`), `confirmationRequirement`, `activeBackendId` if known, and current minimal identity/link references needed by the gateway. No unrelated profile or permission list. `IDENTITY_CONFIRMED` permits requesting admission, not bypassing it. Polling or a notification hint can trigger this read; the exact delivery channel is open.

## 4. Browser challenges

### `POST /gateway/connections/{connectionId}/challenges`

No caller-supplied principal, mode or UUID. Optional `replaceChallengeId` explicitly replaces the pending challenge for this connection; replacement is rate-limited and invalidates the old credential.

Return `201` with `challengeId`, `purpose`, `mode`, `exactName`, `expiresAt` and `confirmationUrl` containing the opaque single-use credential. Purpose is server-derived: `BIND_IDENTITY`, `CONFIRM_OFFLINE_CONNECTION`, or `CONFIRM_LEGACY_ROUTE_OWNER`. Challenge lifetime is five minutes; this is distinct from the fallback window and does not set the total waiting-environment timeout.

Proposed one-time delivery: the first response carries the secret URL; an idempotent replay returns metadata with `secretDelivery: ALREADY_DELIVERED` and omits the URL. If delivery was lost, issue an explicit replacement with a new key rather than returning a stored plaintext secret. Replacement frequency and total waiting-session bounds remain open.

### `POST /minecraft/challenges/inspect`

Body: `{token}`. Resolve safe confirmation-page fields without consuming it: challenge ID, exact observed name, mode, purpose and expiration. Minimize pre-login detail; do not identify another bound owner. A GET/opened link or an SSO redirect must not itself bind the identity. Browser secret transport/referrer protections follow the gateway/session contract.

### `POST /minecraft/challenges/confirm`

Body: `{token, confirmed: true}`; requires current LAS LOG browser session, CSRF protection, onboarding, and fresh account eligibility. The user confirms the displayed mode/name. An OFFLINE page explicitly says so.

Atomically validate connection/challenge/link/branch and create a missing link or confirm its current owner. UUID_HINT ignores an opposite compatibility route; LEGACY_NAME also checks its route generation and establishes a missing route under the proposed owner-confirmation policy. Consume the challenge and record audit. Return `bindingStatus: CREATED | EXISTING_OWNER_CONFIRMED`, `connectionState: IDENTITY_CONFIRMED`, and opaque references, not a game admission or an OAuth token. Lack of whitelist must not undo a valid binding.

## 5. Direct per-target admission — W09-D / ADR-0035

The former `/join-passes` issuance/replacement/consumption proposal is removed. The confirmed connection itself is the server-managed offline session; there is no pass secret or separate session table. See [W09-D](w09-direct-minecraft-admission-contract.md) for implementation, explicit configuration and acceptance boundaries.

### `POST /api/v1/gateway/connections/{connectionId}/admissions`

Every actual gameplay transfer calls this operation, including first entry, commands, portals, plugin redirects, kick fallback and retries. Body:

```json
{
  "transferId": "transfer-example",
  "transferSequence": 7,
  "targetServerId": "server-example"
}
```

`targetServerId` comes from the plugin's controlled RegisteredServer mapping. The authenticated gateway must be entitled to ask about that target. Mode, UUID and human principal are derived from the registered connection, not accepted as alternate identities in this body. `transferSequence` is monotonically increasing for this connection; stale/concurrent operations cannot overwrite a later choice. Same transport retry uses the same key/ID/sequence; a genuinely new transfer uses a new operation.

PREMIUM needs its current official link and confirmed branch. OFFLINE uses the current owner's browser-confirmed connection directly. Later backend switches retain that connection authentication without a new browser confirmation, but always request a fresh target-specific decision. Unlink/relink, disconnection and security revocation invalidate the old session. `offlineSessionReady` is true only for a currently verified OFFLINE confirmed connection; it is never a target ALLOW.

LAS LOG checks current link/owner, SSO observation, platform restriction, server lifecycle, whitelist entitlement, server ban and visitor support. Return HTTP `200` for a completed policy evaluation, with either:

```json
{
  "requestId": "req-example",
  "data": {
    "decision": "ALLOW",
    "decisionId": "decision-example",
    "connectionId": "connection-example",
    "transferId": "transfer-example",
    "transferSequence": 7,
    "targetServerId": "server-example",
    "reasonCode": null,
    "authorizationRevision": "revision-example",
    "issuedAt": "2026-09-29T04:00:00Z",
    "expiresAt": "2026-09-29T04:00:05Z"
  }
}
```

The five-second difference is illustrative, not an approved decision TTL. W09-D requires an explicit positive decision-validity no greater than the one-minute SSO evidence bound, and further caps each result by its SSO/connection/support deadlines. IDs are canonical UUIDs;sequence is an exact positive integer≤2^53−1. `Idempotency-Key` equals transferId. A `DENY` uses the same references/metadata with a safe reason (`WHITELIST_REQUIRED`, `SERVER_BANNED`, `VISITOR_ACCESS_ENDED`, `SERVER_INACTIVE`, `IDENTITY_CONFIRMATION_REQUIRED`). Missing machine scope is403; unknown/ended connection is404/409; stale sequence or conflicting input is409. An unmapped local target is refused before service I/O. Unavailable authority is503,never ALLOW.

On ALLOW, recheck that the local connection and latest transfer still match, the final target has not changed, the deadline has not passed and no newer invalidation has been observed. Apply once to this transfer only. A later redirect requires a new request. Expired/revoked/changed-authority replay returns `409 ADMISSION_NO_LONGER_VALID`, not a refreshed ALLOW. Lost HTTP results never prove physical arrival. Final arrival reporting is not a replacement for pre-transfer enforcement.

Revocation propagation and the gap between decision and connection commit need a separate version/acknowledgement contract before production. An HTTP response alone is not a promise that cross-system revocation races have been solved. If B denies an A-to-B transfer, stay on A when its connection is healthy and independently authorized; otherwise use only the configured restricted waiting environment or end the connection. A dependency outage does not by itself revoke A's established session.

## 6. Connection events

### `POST /gateway/connections/{connectionId}/events`

Fields: `eventId`, `sequence`, `type`, `observedAt`, optional `transferId`, `decisionId`, `backendId`, and safe `reasonCode`. Types: `WAITING_ENTERED`, `BACKEND_CONNECTED`, `TRANSFER_FAILED`, `HEARTBEAT`, `DISCONNECTED`. Waiting events explicitly identify PAPER or LIMBO instead of pretending virtual Limbo is a RegisteredServer.

Deduplicate before applying ordered state changes. A terminal disconnect is never reversed by a delayed heartbeat/arrival; reopening requires a new connection ID. Return `acceptedSequence` and `connectionState`. Heartbeat freshness, reliable outbox delivery and retention remain to be finalized; a temporary outage alone does not instruct the plugin to terminate established gameplay.

## 7. Waiting presentation and unfinished contracts

The [design plan](v1-design-delivery-plan.md) schedules common wire/idempotency conventions in D0, SSO assurance/state in D1, authorization versioning in D2, and the remaining service/routing/lifetime/commit decisions in D3. Freeze the relevant contract before wiring its real endpoint; D4/D6 validate delivery, not initial policy selection.

Paper and Limbo share all APIs and ownership checks; the waiting adapter only displays links and retains/releases the physical or virtual waiting environment. A successful TaskEvent continuation or virtual-world exit is not target-server authorization. No password is sent to the gateway or synchronized with LimboAuth.

An explicit configured Paper server selects Paper; an absent server selects virtual Limbo under the proposed AUTO configuration. Unreachable configured Paper is an error, not implicit permission to enter gameplay or silently change topology. Limbo startup fails clearly if its required compatible dependency is absent.

W09-A–D deliver common service identity/login/challenge/direct-admission fields under owning contracts. ADR-0035 removes pass reissue/TTL;decision validity is explicit configuration. Still open:physical commit/revocation,precise retry-window trigger/reopening,route administration,full waiting/reload/heartbeat/recovery and production/latestness/provider/client/live-account acceptance. The administrator `/changes` draft is not frozen.
