# T17 PREMIUM — exact current-owner unlink

Date: 2026-11-19. User approved “PREMIUM 按建议”: current owner explicitly confirms unlink of the inspected PREMIUM UUID/link generation; existing same initiating-login15-minute recent SSO password applies. One `confirmed` input only: no OFFLINE save-handover acknowledgement, extra confirmation item or new MFA gate. [中文](../zh-CN/minecraft-gateway/premium-identity-release-contract.md).

## Current authority and wire

Existing BASELINE/SELF `minecraft.identity_link.self.manage`, current SSO/epoch/local login/platform profile and exact stored owner are rechecked. POST and every original-key replay require the originating login's `PasswordEvidenceCustody.withRecent`; detail/status/by-key GET do not. Existing Origin/CSRF, strict JSON, current authority and final time barriers apply. This remains a high-risk identity unlink; the separately accepted self-connection END exemption does not remove its password gate.

- `GET /api/v1/me/minecraft/premium-identities/{identityUuid}` → `{linkRef,mode:"PREMIUM",identityUuid,state:"ACTIVE",revision,linkedAt}` for the current own link.
- `POST /api/v1/me/minecraft/premium-identities/{linkRef}/release`, one8–128-character Idempotency-Key, body exactly `{confirmed:true,expectedRevision:"<decimal>"}` → `{operationRef,linkRef,mode:"PREMIUM",identityUuid,state:"RELEASED",revision,releasedAt,repeated}`. No save-handover field, reason or caller-selected owner. Version advances exactly once; stateful detail has no fabricated ETag/If-Match.
- `GET /api/v1/me/minecraft/premium-unlink-operations/{operationRef}` and `.../by-key` (one Idempotency-Key header, no query) → original-actor-only `{operationRef,linkRef,mode,identityUuid,state,revision,releasedAt,execution:{state,pendingCommands,appliedCommands},physical:{state}}`. No renewed password, no later owner/native disclosure.

Standard requestId/data/no-store. Wrong body/query/key/reference400 INVALID_REQUEST; foreign/missing/OFFLINE404 RESOURCE_NOT_FOUND; stale revision409 VERSION_CONFLICT; original key different link/version or expired/erased payload409 IDEMPOTENCY_CONFLICT; current login/SSO/password restriction uses existing errors including403 RECENT_AUTHENTICATION_REQUIRED. Key replay returns only original generation's release fact, never acts on a new link. Lost first response can be resolved by explicit original-key GET/retry; no automatic POST resubmission. Missing/expired operation404, unavailable required mapping503. GET cannot revive old disclosure or extend retention.

X-Game-Execution uses202 ENFORCEMENT_PENDING or200 APPLIED/NOT_REQUIRED. Counts belong to the operation's immutable command set, not cumulative link/subject counters. Physical is UNKNOWN until accepted exact-owner closure for every captured command; no captured owners gives NOT_REQUIRED. Neither HTTP200, link RELEASED, DB connection END nor command APPLIED alone means physical closed.

## Exact generation and atomic effects

`link_id` is the nonreusable binding generation; management_revision is same-link CAS, not legacy route generation. Under current login/recent password → exclusive platform gate → actor/key lock → sorted exact native locks → `minecraft-identity:PREMIUM:<verified UUID>` lock, recheck current ACTIVE linkRef/owner/revision. Select only confirmed PREMIUM connections already attached to that exact link_id and stored principal. Never select another connection merely by same UUID, including unbound pending native connections. Immediate link release denies old link-based admission; captured connection/attempt/challenge authority ends in the same transaction.

Existing LINK trigger queues one END_CONNECTION per exact affected native owner. V64 narrowly avoids its otherwise duplicate CONNECTION-trigger command **only** when the same transaction already contains LINK global END for the current released PREMIUM link and exact stored gateway/native/connection/principal/UUID. Every other reduction, OFFLINE behavior and ordinary self END remain unchanged. Expected command count is captured owner count; actual map writes must match, missing/unknown command is unavailable. Command-row SHARE locks stabilize count/retention projections against ACK completion.

Operation, mappings, required `MINECRAFT_PREMIUM_IDENTITY_RELEASED` / PREMIUM_UNLINK_CONFIRMED audit, safe same-kind notification outbox and key receipt all commit together. Any required write failure rolls back link revision/release and execution/authority effects. No generic pending-owner attribution fallback is added, and the OFFLINE private helper is not relaxed.

## Original pending proof and late registration

A native identity already verified before unlink could otherwise arrive late at `register` and attach directly to whichever active link now exists. V64's exact PREMIUM UUID released-history index supplies the latest authoritative RELEASED.ended_at, including terminal account release, under the same owning identity key/platform ordering. For PREMIUM only, stored attempt.issuedAt must be **strictly after** that cutoff at register and challenge issue/inspect/confirm. Equal-microsecond or older input fails409 STATE_CONFLICT; it cannot produce a phantom NONE/direct success or turn an old challenge into L2 authority. This is a narrow absolute stored-proof boundary, not an IP/name identity guess, general epoch framework or route write.

Consequently a pre-release attempt/pending challenge requires a newly authenticated native attempt and fresh normal challenge before acquiring the new link. It is not physically disconnected by unlink merely for sharing a UUID; browser/native flow receives explicit conflict and must begin fresh proof. Fresh post-release attempt/outcome/challenge uses the existing verified PREMIUM UUID and current owner confirmation, can claim a new link_id and does not inherit L1 consent, admission or roles. Old consumed confirmation/ALLOW/release replay and late physical callbacks cannot act on L2. UUID_HINT and LEGACY_NAME keep existing branch rules; release does not create/delete/switch legacy routes. OFFLINE input/acknowledgements/keys/history are unchanged.

## Persistence, privacy and lifecycle

Only append V64; V1–V63 unchanged. Dedicated premium_unlink_operations stores immutable original result plus expected_commands; premium_unlink_operation_commands captures exact opaque commands without FK to purgeable game details; premium_unlink_receipts has separate original-actor/key namespace. Absolute2160hours operation and24hours receipt match Java seconds regardless of session TZ/DST. Existing BUSINESS catalogue/guards own payload erasure. Missing/pending/non-APPLIED command pins operation beyond original90d; zero-owner or all-APPLIED operation is logically hidden at the original deadline before cleanup. Receipt24h erasure leaves nonreuse tombstone even while operation pending. Minimum audit and notification retain their existing90d lifecycle. No disclosure/replay/late ACK resets deadlines.

Current account/profile/SSO restrictions remain mandatory for reads/replays; irreversible terminalization remains authoritative. LINK/CONNECTION floors and minimal mappings survive root/private cleanup, without retaining source secrets or accepting stale current authority after restore. V64-specific migration/restore assertions are separate from older V63 evidence.

Unlink does not transfer or alter PREMIUM/Mojang credentials, entitlements, roles, bans, saves, SSO accounts or frontend/provider behavior. No OFFLINE save-handover warning is implied for PREMIUM, and no game-save deletion/migration is performed. Legacy management, server-manager END and retry-window policies remain separate.

## Verification boundary

D13 uses the approved temporary real BFF/HTTP/PG seam, exact snapshot, current originating-login password custody, real command/notification/audit rollback and synthetic native inputs. No permanent tests, real SSO/native client, full build, D17 or deployment. Actual first failures, hashes, cleanup and focused V64 upgrade/restore follow-up are recorded separately and are not inferred from source existence.

## Actual local evidence — 2026-11-19

See the [stage implementation record](../implementation/minecraft-gateway/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
