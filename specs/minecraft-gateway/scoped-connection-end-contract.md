# T03 — conditional scoped-manager gateway END

2026-11-20 approved effect: manager may end one exact gateway connection **only while that exact player is still on the managed gameplay server when executed**, same reason/confirmation/initiating-login15m password as platform action. Elsewhere/unknown/superseded/no owner means no action. No bulk/ban/identity/save/SSO behavior. Plugin modification/testing is now explicitly authorized in isolated `backend-delivery-plugin`; this is not deployment permission. [中文](../zh-CN/minecraft-gateway/scoped-connection-end-contract.md).

## Separate lane and human proof

V68 uses `server.session.end`, nondelegable SCOPED_ASSIGNMENT/SERVER/SERVER_ADMIN with current role and platform inheritance. It does not reuse gateway credential governance or V67 global END. Feature opt-in `laslog.gateway.scoped-end.enabled` requires actual onboarding/gateway/login ownership. Existing current server read remains separately available; no global directory.

`GET /api/v1/servers/{server}/connections/{connection}/end-inspection` requires current server END authority and confirmed exact stored target plus latest retained ALLOW source to this server. `{connectionId,serverId,stateVersion,inspectionRef}` contains an opaque confidential authenticated existing ProtectedCursor proof bound to purpose/caller/login/process/time/server/connection/version, not a raw transfer ID. It is **not proof of current physical location**; the plugin alone independently verifies actual arrival. Stale/nonmatching admission source is refused.

`POST .../{connection}/end` strict `{expectedRevision,inspectionRef,confirmed:true,reason}` and actor/key uses same-login≤15m password, Origin/CSRF, current SSO/epoch/profile/role/version and exact source. It captures actor/profile/server/assignment source and original authorization deadline capped by password/SSO/login/role and at most30s delivery freshness, queues PENDING **without** ENDing connection/attempt/challenge or emitting old global command. Operation/key/audit `SERVER_CONNECTION_END_REQUESTED` atomic; private reason only audit, fixed native reason only. No physical promise from acceptance.

`GET /api/v1/servers/{server}/connection-end-operations/{operation}` and `.../by-key` require original actor plus current server authority, not renewed password. Explicit original-key POST replay still requires current original-login password and returns original fact, never another action. Different payload/expired receipt409; unsafe/missing target404/versions409. Current human result `{operationRef,connectionId,serverId,state,outcome,physicalState,repeated}` separates PENDING, CLAIMED, NO_ACTION, UNCERTAIN and EXECUTED. Free names/reasons/native references are never returned or logged.

## Machine claim and native owner

Independent strict `/api/v1/gateway/scoped-end-commands` poll, `/{id}` canonical GET, `/{id}/claim`, `/{id}/receipt` use current authenticated gateway. Old execution-command poll/DTO/actions remain unchanged, so old consumers do not receive unknown conditional work or accidentally close it. Isolated plugin enables the new lane only via explicit `LASLOG_SCOPED_END_ENABLED=true`; disabled/old plugin leaves work pending until bounded stale outcome, never global fallback.

Each command pins stored exact native handle/connection/server, unique admitted transferId+sequence and execution floor, not ALLOW version alone. Plugin stores transfer incarnation only after existing independently verified actual arrival. On exact owner it verifies registered connection, actual current backend, active business server, matching transfer/arrival sequence/version, no superseding/in-flight transfer. Other/unknown/stale returns no action before claim. A→B→A or another alias does not match old A incarnation.

Owner precheck starts asynchronous HTTP claim without blocking native thread. Backend rechecks current source authority, original login/SSO/profile/server/assignment/epoch, target current link/floor and exact latest transfer. One transaction consumes PENDING→CLAIMED; response ticket at most2s and never beyond original/current password, SSO/login/role deadlines. No HTTP while holding native or platform lock. Second claim never returns another allowed ticket, even if first reply lost.

After response, native owner immediately rechecks actual backend, same arrived incarnation, transfer sequence/fence/no in-flight work, ticket deadline and exact physical context. Only then registers its close future and disconnects the exact client using fixed `SCOPED_SERVER_CONNECTION_ENDED`. Lost claim response does not act. Natural/global close before final check does not produce manager-positive receipt. Successful receipt requires this operation CLAIMED plus plugin's positive completion and accepted exact native closure; unrelated closure alone is not manager causality. Physical-close wait timeout is bounded and remains UNCERTAIN; no repeated claim/action.

Bounded plugin retained state at most configured batch. Canonical read-only reconciliation resolves already-refused/completed outcomes before receipt redelivery, avoiding STALE-vs-AUTHORITY_LOST loops. No-action OTHER/UNKNOWN/STALE and authority refusal differ from possibly-consumed/lost claim UNCERTAIN. Receipt replay cannot create physical work.

For an already-enqueued operation, only its authenticated canonical GET returning HTTP `404` with a valid API error envelope whose code is `RESOURCE_NOT_FOUND` releases that operation's local pending slot. SERVER suppression can make the canonical record unavailable in this way. This is local reconciliation, not a repeated claim, native disconnect, receipt acknowledgement or proof of physical closure. Denial, retryable failure, malformed response, and any other status/code combination keep the operation pending on a failed read.

## Lifecycle / SQL boundaries

New immutable operation/key tables are separate from old commands. Conditional transitions require owning SQL context; PUBLIC execution is revoked, one-shot claim/deadline bounds and exact accepted closure are guarded. Current action runtime uses normal fail-closed clocks; safety evidence remains in original native closure lane.

Expired PENDING becomes NO_ACTION/STALE, expired CLAIMED becomes UNCERTAIN, never fabricated close. Shared bounded retention/startup lane visits abandoned operations. At original90d, payload and private actor-login/server/native/transfer correlations are erased; minimum original actor/operation/key and final state are retained without indefinite private pin. Receipt24h payload erasure leaves nonreuse tombstone. Required audit/private reason retains two UTC calendar years. Old known DB restore is not independent freshness/current authority proof.

V70 extends the verified SERVER suppression transaction: pending scoped actions settle as no action, claimed actions as uncertain, and existing terminal facts remain unchanged. Only that root's private links and operation/receipt bodies are erased; actor/key nonreuse and minimal immutable operation facts survive. No scoped native action is issued; existing global command and audit lifecycles are unchanged.

## Verification status

Actual necessary Java21 backend compile first caught a scoped lambda parenthesis syntax error, preserved then fixed. Plugin Java25 Kotlin/fixed-P-provider compilation passed; exact fixed P/OriginalLimbo inputs verified, no original runtime copied. First temporary BFF/PG launcher cwd failure preserved, app/HTTP NOT_REACHED. Corrected real BFF/Flyway69/PG/machine run passed14 checks including opaque inspect/current authority/password, no unconditional END, one-shot claim and no-action preserving target. Source-specific D07 fix later has its own snapshot, not retroactively attributed.

Temporary actual coordinator owner tests use declared channel/backend doubles, **not physical native clients**. Same-arrival close and lost reply passed; initial ABA/alias outputs used a prematurely stopped temporary service executor and are not accepted as real transfer proof. Corrected tail explicitly asserted completed A→B→A then stale claim preservation, OTHER/UNKNOWN no claim, in-flight invalidation and independent natural closure not manager-performed. Raw failures retained, no product timeout/guard relaxed. Physical positive is recorded separately below; combined retention/restore remains separately owned. No full suite/D17/deployment claim.

## Actual fixed-provider close witness

See the [stage implementation record](../implementation/minecraft-gateway/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
