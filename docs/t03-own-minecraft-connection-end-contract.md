# T03 — Explicit ending of one own Minecraft connection

Date: 2026-11-19. Approved self-only policy: “本人不需要，尽量减少需要输入近期密码的情况，只有真正高危操作才需要” — no extra recent-password gate for ending one's own exact connection. Do not casually add password reauthentication; this does not remove independently accepted high-risk unlink, investigation or governance gates. [中文](zh-CN/t03-own-minecraft-connection-end-contract.md).

## Authority and scope

V63 extends existing BASELINE/SELF `session.self.manage`, without a capability/catalog release, administrator impersonation or new global execution abstraction. Every call/replay rechecks current SSO decision/epoch, current originating local login and usable platform profile, plus final time/authority reservation. Mutations retain existing exact Origin/CSRF enforcement. No password evidence is requested or fabricated. Only stored `principal_id` plus `confirmed_at` attribute one selected connection; same-name/UUID/current-link ownership or server history cannot substitute.

A new command requires IDENTITY_CONFIRMED, exact native owner not already ended, inspected `stateVersion`, and explicit confirmation. `expiresAt` remains the original pending-confirmation deadline, not gameplay lifetime and not an extra confirmed-connection rejection rule. Other own connections and other principals remain unchanged. Identity links, whitelist, bans, routes, browser/SSO sessions, saves and provider code are not changed.

**No server-manager end route is provided.** Server historical ALLOW grants read association only, never write authority to close healthy other-server connections. Manager current-target conditional execution and honest no-action results remain missing and separately gated; this does not block self global END.

## Wire

All responses use requestId/data and no-store; no fake ETag/If-Match.

`POST /api/v1/me/minecraft/connections/{connectionId}/end`

- Exactly `{expectedRevision:"<decimal stateVersion>",confirmed:true}`; one `Idempotency-Key` matching `[A-Za-z0-9._:-]{8,128}`; no query/unknown fields.
- Successful data: `{operationRef,connectionId,state:"ENDED",revision,endedAt,repeated}`. Revision is exact prior+1. `X-Game-Execution` is ENFORCEMENT_PENDING/202 or APPLIED/200 for the captured command only; neither HTTP200 nor ENDED proves physical closure.
- Explicit same-key/same-connection/same-expected-version replay returns original fact under current caller authority, with repeated=true. No automatic POST replay. Same key with different input or expired/erased receipt is409 IDEMPOTENCY_CONFLICT.
- Invalid reference/body/key/query400 INVALID_REQUEST; unreadable/foreign/missing404 RESOURCE_NOT_FOUND; inspected version mismatch409 VERSION_CONFLICT; ended/nonconfirmed/new-command target409 STATE_CONFLICT. Current login/profile/SSO errors retain owning status codes. Persistence/required-write failure503 rolls back the operation, command, state change and audit.

`GET /api/v1/me/minecraft/connection-end-operations/{operationRef}`

`GET /api/v1/me/minecraft/connection-end-operations/by-key` (one Idempotency-Key header, no query)

Both return current original-actor-only `{operationRef,connectionId,state:"ENDED",revision,endedAt,execution:{state,pendingCommands,appliedCommands},physical:{state}}`. Decimal counts are exactly0/1 for this immutable command mapping, not cumulative source/connection counters. Execution state is ENFORCEMENT_PENDING or APPLIED; physical is UNKNOWN or PHYSICAL_CLOSED, only accepted exact-native closure permits the latter. Missing required mapping/command is unavailable, never NOT_REQUIRED. Missing unknown key404 does not prove no commit; after a lost first reply callers may explicitly read by original key or retry identical original command, never retarget a later connection. Foreign/expired operation404; expired/erased by-key409 IDEMPOTENCY_CONFLICT. Reads do not renew retention or require password.

No native handle/gateway/credential/challenge/SSO identity or later owner is serialized.

## Atomic ownership and exact execution

Order: current SSO/local login/epoch → exclusive platform authority gate → original actor/key lock → exact stored native lock → current stored own connection/version. Successful mutation ends only that connection, its attempt and pending/consumed challenges. Existing V41 confirmed→ENDED trigger atomically queues global END_CONNECTION for the stored gateway/connection/native owner, advancing the execution floor. V63 captures exactly one command from the same transaction, source CONNECTION and exact source/connection ID, action END_CONNECTION with null target. Required capture, operation, receipt and `MINECRAFT_CONNECTION_ENDED`/EXPLICIT_OWN_CONNECTION_END audit writes are checked; any missing write rolls back.

Owner execution/physical ACK uses the existing machine protocol unchanged. Loss of gateway/owner leaves durable PENDING and physical UNKNOWN; DB END, queueing and even APPLIED never synthesize physical proof. Accepted exact native close can reconcile pending command before or after ACK, without affecting another handle or a later reconnect. Acknowledgements recheck current machine and exact command/native/version. No plugin code or physical-effect certification is added by this backend slice.

## Retention and lifecycle

V1–V62 bytes remain unchanged. V63 adds immutable own operation, original-actor/key receipt, and single exact command mapping. Mapping and opaque command refs have no FK to purgeable game connection/native/private details. Receipt payload lasts24h with nonreuse tombstone; minimum own operation payload has90d original logical disclosure, pinned while its required command is missing/pending. Applied expiry is rejected before worker cleanup; actual erasure joins the existing BUSINESS text catalogue/guards. Required security audit keeps its existing90d policy. Reads/replays/restart/late closure never reset original deadlines or restore authority.

Retention uses absolute2160-hour operation and24-hour receipt intervals matching Java seconds, independent of PostgreSQL session timezone/DST. Existing `SharedRetentionService.runBatch/reconcileStartup` invokes the BUSINESS lane; `purge_business_text` enumerates the extended catalogue/view rather than an enum whitelist, so CONNECTION_END and RECEIPT are real erasure owners. Missing/pending/non-APPLIED mapped commands keep the operation deadline NULL and payload pinned; reads reject missing/unknown execution as unavailable. A command-row share lock stabilizes operation retention and projection against concurrent ACK completion for that read transaction.

Existing account terminal-state/profile/SSO gates deny later reads/actions; deletion/retention does not silently erase pending enforcement. Restored old state still needs the independent current suppression/epoch/latestness checks; V63-specific restore impact remains separately open and older V62 restore evidence is not relabelled.

## Evidence boundary

Implementation is subject to the owned D13 real PG/HTTP fixture and fixed source/runtime manifest; the execution report will state fresh commands/results/first failures. No permanent test, frontend UI, native launch, real SSO/account mutation or production acceptance is implied. Existing T02 read history and previous native exact-owner END evidence are reused only within their documented boundary.

## Actual D13 evidence — 2026-11-19

The fixed runtime manifest SHA256 is `e06fa349a9846c5befd31aee2ff4c2a45f8e67a65316ce924ccf2b7c0633bbd5`; V63 resource SHA256 is `0c7cb1be5934382b780e9bd9827100ee32c469011215b7e0ac8b3a973ac2f5f7`. Exact verdict (local evidence, not in this checkout) records the real JDK21/FlywayV63/PG18.4/BFF HTTP run: Java exit0/19.97s,23 checks. It proves originating-login recent:false before/after exact own202 END, other own/foreign connections unchanged, CSRF/Origin/ownership/CAS rejection, same-key/by-key recovery without duplicate command, conflicting key denial and required-audit failure rollback. Synthetic current-machine exact native facts prove closure-receipt isolation/consumption, not actual player physical close; wrong gateway's fact leaves UNKNOWN.

The separate real production-retention tail proves DST-independent2160hours, APPLIED original90d payload erasure, missing/real-pending safety pins,24h receipt erasure and nonreusable key tombstone. Two fixture failures (impossible random-owner command and out-of-range batch1000) are preserved; only fixture inputs were corrected, no production change and no repeated public/DST suite. Direct at_time retention is not new post-cutoff HTTP, restored DB/startup-retention, concurrent ACK or production latestness evidence. Owned processes stopped;19 helper archive members were byte-verified before temporary source/classes cleanup. V63 restore delta and final standard build remain open; no D17/native/frontend/real-SSO/deployment claim.

Narrow V63 migration/restore follow-up: D14/D15 verdict (local evidence, not in this checkout), first Java0 on the same frozen V63. Nonempty V62 exact-owner rows survive sole V63; real old V63 dump/newDB restore plus production owning purge preserves real pending enforcement, separately erases expired24h receipt, rejects original-key reuse and invents no closure. This closes only that pending-branch migration/restore delta, not full startup/suppression/blob/latestness or restored-APPLIED/public post-cutoff acceptance. No production code changed after D13.
