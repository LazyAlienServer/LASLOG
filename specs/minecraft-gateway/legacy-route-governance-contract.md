# T17 LEGACY — platform route CLEAR and explicit SWITCH

2026-11-20. Approved scope is legacy route governance, **not administrator management of users' identity bindings**. Current delivered OFFLINE/PREMIUM binding mutations remain current-owner self-service. Separate `(mode,UUID)` identities remain independent. [中文](../zh-CN/minecraft-gateway/legacy-route-governance-contract.md).

## Capability, configuration and public seam

V65/catalog `t17-legacy-a1` implements accepted `minecraft.authentication_route.change` as nondelegable SYSTEM_ROLE/PLATFORM_ADMIN, not scope administrator/gateway authority. Current SSO/login/epoch/profile/member/active administrator and exact Origin/CSRF remain mandatory. CLEAR/SWITCH and original-key replay require the initiating-login15-minute recent password because this shared mutation affects every case variant's legacy path; GET never adds password. This does not rewrite other step-up policies.

Runtime requires both onboarding and gateway-login enabled, including actual OfficialNameProfiles bean. Disabled gateway-login cannot break legitimate BFF startup, expose bypass routes or advertise ownerAvailable=true; explanation returns unavailable for the missing owning service.

- `GET /api/v1/platform/minecraft/legacy-routes/{name}` → `{nameKey,state:"PRESENT"|"ABSENT",mode:"PREMIUM"|"OFFLINE"|null,revision:"<decimal durable head>"}`. ASCII1–16 name normalizes with Locale.ROOT. No owner UUID/name/count disclosure or broad binding inventory.
- `POST .../{name}/commands`, Idempotency-Key8–128, exact body `{action:"CLEAR"|"SWITCH",mode:null|"PREMIUM"|"OFFLINE",expectedRevision:"n",confirmed:true,reason:"...",impactAcknowledged:true,impact:"ALL_CASE_VARIANTS_FUTURE_LEGACY_LOGINS"}`. Reason nonblank/single-line≤512codepoints. CLEAR requires null mode; SWITCH requires explicit mode and existing PRESENT route. CLEAR requires existing route or residual window; no-op absent/empty refuses. Both clear any residual retry window.
- Success200: `{operationRef,nameKey,action,state,mode,revision,changedAt,repeated}`. CLEAR reverts future legacy selection to current authoritative profile lookup; it is not OFFLINE switching. SWITCH explicitly sets selected mode for future legacy attempts only. All success uses requestId/data/no-store, no fake ETag/If-Match.
- `GET /api/v1/me/minecraft/legacy-route-operations/{id}` and `.../by-key` with original Idempotency-Key return original-actor operation fact under **current administrator authority**, repeated=false, no password. POST explicit same key/body returns original fact repeated=true; never reapplies after a later change. No request workflow or automatic dangerous replay.

Invalid input400 INVALID_REQUEST; stale inspected head409 VERSION_CONFLICT; different key payload/expired receipt409 IDEMPOTENCY_CONFLICT; current different-owner conflict409 IDENTITY_UNAVAILABLE with no owner disclosure; unusable operation404; original state mismatch409 STATE_CONFLICT. Unknown/malformed/stale official lookup denies with existing PROFILE_LOOKUP_UNAVAILABLE/state-unavailable behavior, not pending or guessed mode. Current auth/password errors retain owning codes.

## Bounded point-in-time owner conflict check

Before lookup or expensive work, validate request shape and current admin/login/password and check original actor/key receipt in a short transaction. Replay skips external lookup, but never skips current authority/password. A new command performs real OfficialNameProfiles.lookup of normalized target outside all business/login/platform locks. FOUND supplies current official PREMIUM UUID; definitive ABSENT supplies no premium identity; error is never absence. This is current name association, not authentication or historical display-name proof. Official evidence deadline narrows final commit.

Inside the final transaction, repeat current authority/key checks, take exclusive platform gate to serialize current claim/release/registration, then casefold route lock and expected head CAS. One bounded SQL query enumerates every legal ASCII case variant (≤65,536), derives exact standard OFFLINE UUID using Java-compatible MD5/version3/variant bits and C collation, and intersects ACTIVE OFFLINE links. Union the current official PREMIUM UUID's ACTIVE link; more than one distinct current principal refuses. It does not rely on retained gameplay/name history, query users one-by-one, expose owners, create persistent name history or reject longest legal names just for their length. The exclusive gate holds only local bounded SQL/mutation, never remote I/O. Concurrent link states are rechecked under that gate; official lookup remains point-in-time with explicit freshness, not a claim of rename atomicity across external services.

## Durable absence/presence revision and stale proofs

`minecraft_route_heads` survives route deletion; existing present routes initialize from generation. New LEGACY_NAME attempt insertion pins head revision under existing name advisory lock, including absence. UUID_HINT remains unstamped/independent. V65's pre-migration unstamped unconfirmed attempts fail closed, rather than guess which absence generation they observed. Route establishment advances the same head and returns its new generation instead of fixed1; CLEAR/SWITCH advances head and clears residual window atomically. Thus old present→clear→same-mode recreation and old missing→present→clear cannot reuse old attempt proof. No retry writer is enabled.

Outcome's exact historical receipt is not current route authority; new outcome/register/challenge branch checks still require current revision. Successful first binding can establish missing route, pin confirmed_route_generation and clear window under the same lock. No link ownership or save changes occur.

## Preserve already confirmed, not all old proofs

The governance transaction records only exact currently IDENTITY_CONFIRMED LEGACY connections whose stored mode and confirmed_route_generation match the current route. These immutable per-connection preservation refs allow their route check after CLEAR/SWITCH while retaining their original confirmed generation. They do **not** admit pending attempts, allow another handle/reconnect, override another link or skip identity/SSO/epoch/profile/support/ban/current target eligibility. Ordinary later transfers still use existing admission checks. Existing confirmed connections are not kicked and no execution/END job is created. Already delivered ALLOW is not remotely revoked or represented as physical enforcement by route editing.

All stale incomplete login proof is rejected by persistent head comparison; no global bypass of current link or role state. UUID_HINT neither supplies route input nor reads/writes its state. Removing or switching route never unlinks/transfers identities, entitlements, roles, bans, saves or SSO. Different-owner conflicts must be resolved outside this route action, never automatically by binding CRUD.

## Atomic receipts and lifecycle

Required head/route/window/preservation, immutable operation, original actor/key receipt and `MINECRAFT_LEGACY_ROUTE_CHANGED` audit commit together. Audit records specific reason and an operation reference; missing required writes roll back. Operations/audit use two UTC calendar years; Java UTC plusYears(2) matches PostgreSQL explicit UTC calendar check. Receipt payload24hours, then governed BUSINESS erasure with nonreuse key tombstone; operation payload original calendar deadline. Minimum persistent name head and exact connection preservation do not become user/session authority after private-detail purge or restart. Current actor role loss denies later read/replay; historic fact does not restore governance authority.

Only append V65; previous migrations remain unchanged. New owner joins existing BUSINESS catalogue/view for erasure. No general audit/manual purge API, admin binding inventory, user application feature, provider/frontend/SSO change or root policy is introduced.

## Evidence boundary

Local evidence was limited to the temporary BFF/HTTP/PostgreSQL and profile-HTTP fixture, plus direct owning-state V64→V65 upgrade and known-old database restore. The restore checks cover changed heads, preserved/current facts and receipt lifecycle only. They do not certify full startup, independent latestness, paired blob recovery, providers or live SSO.

## Actual local evidence — 2026-11-20

See the [stage implementation record](../implementation/minecraft-gateway/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
