# W05-A Platform Entry and Basic Invitations — Local Delivery

- Date: 2026-10-12
- Status: basic entry/invitation persistence, opt-in BFF routes and Nuxt flows verified locally; W05 is not complete
- Depends on: [onboarding rules](platform-onboarding.md), [D1](d1-identity-onboarding-contract.md), [W04-A](w04-bff-runtime-contract.md), [W04-B](w04-password-evidence-contract.md), [permission matrix](permission-matrix.md)

## 1. Delivered scope and activation

W05-A establishes immutable principal anchors, entry profiles and visitor/member relationships **only through explicit invitation redemption**. Login/callback/own-state/invitation inspection/UUID knowledge creates no business profile/member/admin. [W05-F](w05-profile-contract.md) now provides own displayName/bio; SSO username remains separate mutable session presentation.

This slice supports two invitation configurations:

- `MEMBER_INVITATION`: single recipient, capacity one; explicit acceptance creates or promotes the same principal to member with valid QQ. An existing member consumes no place and is not forced to provide QQ again.
- `BASIC_VISITOR`: bounded visitor link with **no additional resource capabilities**. First entry creates visitor; existing visitor/member relationship is preserved. This is a basic-visitor preset snapshot, not a new role or arbitrary permission source.

Only a currently eligible, nonsuspended active member with an active Platform Administrator assignment may issue, read management metadata or revoke invitations. This uses the existing `platform.invitation.manage` capability. Recovery authority, server/project administrators and identity/Token claims cannot issue them. Invitation redemption creates no administrator. There is no runtime administrator seed, default credential, manual-role tool or fixture grant.

The new domain service/routes require explicit `LASLOG_ONBOARDING_ENABLED=true` / `laslog.onboarding.enabled=true`, **the opt-in BFF artifact**, enabled BFF, valid external custody keys and a configured SSO service-access query for exactly the same issuer. Missing gates fail startup rather than selecting a permissive fallback. Both onboarding and BFF still default false; the ordinary backend artifact remains probe-only. Configuration names are in `back-end/laslog-server/config/bff.yml.example`, without sample client/issuer/secret values.

## 2. Account observation, login and domain transaction

Every entry/invitation service operation first obtains current D1-A authoritative service-access observation outside DB locks. The owning transaction then locks the issuer epoch barrier and the **exact complete observation** with `FOR SHARE`, checks the process's UTC/monotonic freshness, and commits independently of any caller transaction before returning. It rejects a changed/conflicting observation, blocked/new epoch, expired query-start60s deadline or uncertainty before and after domain work.

Inside that transaction, `SessionTokenCustody.withCurrentLogin` joins the same DataSource transaction and pins process marker→sid guard→stable login, identity and authoritative idle/absolute deadlines. Domain ordering follows **SSO epoch→observation→BFF marker→sid→login→platform shared authority gate→invitation→principal→profile/redemption/audit/outbox**. Issuance instead takes its actor/key advisory lock after the platform gate; future platform reductions must take the gate's exclusive lock before changing authority. No remote I/O occurs while these locks are held. The service uses authoritative reads, not frontend authority or a TTL role cache.

With onboarding enabled, verified initial/reauth callback pins `local_login_sessions.service_access_epoch` to the current accepted epoch before reporting success. Current authenticated session/password-status/initiation routes check the same account gate. An old login cannot adopt a different epoch after recovery: it ends and requires a new login. Domain calls also check this binding. Logout/CSRF bootstrap remains available during query outage.

Validated SSO DENIED ends the affected current local browser/custody through the runtime boundary and returns403 `SSO_ACCESS_DENIED`; it never creates a profile or consumes invitation capacity. Network/credential/payload/barrier failures return503 `SSO_STATE_UNAVAILABLE`, not synthetic denial or allowance. They block protected operations without ending an otherwise usable session solely for availability failure. LASLOG platform suspension separately rejects redemption/management.

This supplies request-time/callback protection, not completed inactive/active polling, permanent account-data cleanup, host epoch recovery, all-session issuer invalidation or the idle-game one-minute physical bound. Those remain W06/domain/game acceptance. D1-A query and back-channel have distinct scopes; no game disconnection is implemented here.

## 3. API contract

These are LASLOG JSON business APIs using `{requestId,data}`, safe errors and no-store; auth/OIDC responses retain their own shapes. All require current verified browser identity. POSTs require exact Origin and masked session CSRF, including inspect because the bearer is in JSON rather than the URL. Unknown mutation fields are rejected.

| Method/path | Input | Result / gate |
| --- | --- | --- |
| GET `/api/v1/entry-state` | Current session only | `{relationship:UNENTERED|VISITOR|MEMBER,principalId,administrator,revision}`; unentered uses null ID/revision, false administrator |
| POST `/api/v1/invitations/inspect` | `{token}` | Own-account safe invitation reference/kind/state/deadline/remaining/alreadyRedeemed/alreadyMember and `qqRequired` when new QQ input is needed. No target identity or QQ. |
| POST `/api/v1/invitations/redeem` | `{token,confirmed:true,qq?}` (and server consents when applicable) | `qq` is a 5–12 ASCII-digit string with a nonzero first digit and is accepted only on member invitations. `{invitationId,relationship,redeemedAt,repeated}` plus any entitlement references; original receipt on replay, existing-member no-op has null redeemedAt. |
| POST `/api/v1/admin/invitations` | `{kind,targetPrincipalId?,maxRedemptions?,lifetimeDays?}` + `Idempotency-Key` | Administrator-only `{invitationId,expiresAt,token,repeated}`; defaults capacity1/lifetime7days |
| GET `/api/v1/admin/invitations/{id}` | Invitation reference | Administrator-only safe metadata, including effective terminal state, no raw secret |
| POST `/api/v1/admin/invitations/{id}/revoke` | No payload | Administrator-only204; already-revoked repeat succeeds; existing entry/redemption remains |

Lifetime is1–30 whole days, default7; maximum redemption count1–1000 is the explicit W05-A operational bound, not unlimited shared links. Member and targeted invitations require capacity one. Targeting accepts only an already existing, nonterminal LASLOG profile reference, which the service maps to immutable issuer/subject; unentered SSO accounts need untargeted invitations. There is no SSO administrator search/proxy or username/QQ/Minecraft targeting.

`targetPrincipalId` is available in the API; the current minimal issuance UI creates untargeted invitations only. [W05-H](w05-scoped-invitation-contract.md) now adds bounded `grants` and explicit confirmation for SCOPED_VISITOR only, plus immutable grant metadata on inspect/detail; member/basic cannot carry visitor grants. Member-attached server entitlements, rule acceptance and editable invitation configuration remain unavailable. Invitation configuration is immutable from creation in this first slice, satisfying the required post-first-redemption immutability; pre-first-redemption editing remains later UX/API work.

State is stored ACTIVE/EXHAUSTED/REVOKED, with EXPIRED derived at `now>=expiresAt` for an active invitation. Expiration/exhaustion/revocation prevents new redemption. Validated prior redeemer may retrieve the historical receipt without consuming or renewing anything, after current account/suspension/target checks. Historical result does not restore later removed membership or permission. Existing member no-op does not create a redemption receipt. Inspect never redeems and is not a capacity reservation; redeem rechecks all facts under locks.

Stable safe errors include INVITATION_UNAVAILABLE404 for missing/bad bearer/target mismatch/revoked/exhausted, INVITATION_EXPIRED410 for a correctly scoped active expired invitation, IDEMPOTENCY_CONFLICT409, PLATFORM_ACCESS_SUSPENDED403, SSO_ACCESS_DENIED403, SSO_STATE_UNAVAILABLE503 and AUTHORIZATION_STATE_UNAVAILABLE503. No inaccessible target identity/raw remote errors are returned. An ID or administrator display flag supplies no server authorization.

## 4. Bearer/idempotency and atomic effects

The invitation bearer is `<invitation UUID>.<256-bit random base64url secret>`. The DB stores key ID plus a domain-separated HMAC-SHA256 digest, never the bearer or ordinary secret hash. Old external custody keys remain necessary while issued invitations refer to them; missing keys fail unavailable. New persistent business/invitation/audit IDs use RFC9562 UUIDv7 with random bits; SSO, Minecraft and existing security IDs keep their semantics. IDs are opaque, not authorization or a security time source.

Issuance receipts serialize by current administrator and operation key. The reviewed24h replay horizon binds kind/target/capacity/lifetime fingerprint. Replays first reauthorize the actor, then return safe invitation metadata with **token:null**; raw bearer is first delivery only and is never recovered from receipt storage. Conflicting or expired keys reject; retained expired keys cannot accidentally create a second invitation. If the first response is lost, the actor can inspect/revoke its reference and explicitly create a new request. The current UI keeps the same key for manual same-operation retry and has an explicit new-issuance action. No automatic mutation retry.

Redemption locks invitation then principal, validates target/account/platform state/expiry/capacity, inserts missing profile or promotes visitor, inserts unique invitation/principal receipt and increments capacity. Relation, capacity, successful audit and notification intent commit together; failure rolls all of them back. A repeated actor cannot consume twice, and final-place distinct-principal races admit at most one. Revoke serializes with redemption and prevents subsequent admissions, leaving committed relations/receipts intact.

QQ provided for a real member transition, or reuse of an already stored valid QQ, is checked inside the same redemption transaction. Missing or invalid required QQ means no membership, entitlement or capacity change. The entry UI asks only when inspection reports `qqRequired`; no QQ appears in inspection, receipt, audit, invitation credentials or notifications. See the [profile contract](w05-profile-contract.md) for legacy-member prompts and privately editing contact.

Management/success evidence has a two-calendar-year retention deadline; failed/denied/unavailable service operations have90days. Platform audit is append-only (DB UPDATE/DELETE trigger), records stable identity/action/target/request ID/time/reason/before-after relationship and no bearer/credential/network body. Controlled retention deletion, incident holds, admin audit views and independent bootstrap/recovery OS evidence are not provided by this table. The future retention owner needs an explicit governed purge mechanism; the trigger is not permanent-retention policy.

Issuer and accepting principal receive committed notification-outbox intents, deduplicated per event/recipient. **PENDING is not delivered notification.** Delivery retry/in-app notification view and operational backlog are follow-ups; no email channel is introduced. A later delivery outage cannot undo committed entry, while failure to commit the necessary intent is a transaction failure.

## 5. Nuxt flows

Workspace displays checked unentered/visitor/member/admin relationship separately from SSO identity; failed entry query is unavailable, not invented unentered or administrator. The service-derived administrator flag controls presentation only, with authorization rechecked on every endpoint. SDK `businessPermissions` stays discarded.

User pastes bearer into a nonpersistent input, inspects via POST, sees current SSO account/type/deadline/capacity and explicitly confirms acceptance. Account-switch guidance points to ending the current browser session and signing in correctly; no auto-redemption/login GET, query-string bearer, localStorage/sessionStorage token or automatic high-risk retry. Changing input clears inspection; failed/conflicting redemption requires a new inspection; committed result clears bearer and rechecks entry. Unmounted/ended sessions cannot apply late entry results.

Minimal admin UI issues member/basic links with exact finite values, displays secret once without persistent storage, queries by nonsecret reference and explicitly confirms revoke. Replayed issue clears secret presentation. Role/fault reductions clear displayed admin state; this UI is not an authorization cache.

## 6. Executed evidence — 2026-10-12

**122 normal backend +105 SDK adapters +44 BFF runtime =271 tests, zero failures/errors/skips;237 real PostgreSQL cases.** W05-A adds20PG entry/capacity/receipt/locking/rollback/upgrade/audit cases,6PG BFF route/account/epoch cases and2default-disabled policy checks to historical W04-B243. Module-metadata ordinary build/SDK/BFF tests and POM-only ordinary suites/BFF build all executed. The SDK/hash/version graph is unchanged; no new runtime dependency.

Meaningful cases cover no automatic profile/admin, member/visitor/promotion, repeat/nonrenewal/member no-op, known-target privacy, admin-only/replay-after-role-loss, first-secret delivery/concurrent idempotency, final place/same-actor concurrency, exact expiry after lock waits, expired SSO evidence rolling back completed domain work, denial/outage/suspension, audit/outbox rollback, exclusive authority barrier, old-key verification, DB append-only audit and real V9→V10 upgrade with no seeded profile/admin. BFF cases exercise real custody/SDK success and MockMvc envelope/strict JSON/CSRF/Origin/status/account denial/session expiry binding and outage logout; their identity/query fixtures are tests only, not real OIDC/query registration or bootstrap.

Frontend lint/type/static generation and **30 unit +22 browser/HTTP cases** pass, zero failures/skips; invitation inspection/no-auto-redeem/current-account confirmation/DTO validation/nonpersistent bearer/single command on expiry/safe replayed secret/revoke confirmation/mobile large text are included. Static artifact remains separate from the production BFF edge.

Reproduce the existing backend `build verifySsoSessionAdapters verifySsoBffRuntime` commands with Java21/Docker/reviewed external artifact repository, POM-only variant, and opt-in `-PlasSsoBffRuntime=true` build; frontend README commands apply. SDK/runtime tasks remain independent of plain `build`. JAR verification and final reports are recorded in the backend README. No remote SSO build/startup/registration/admin/credentialed call or production migration was run.

## 7. Remaining W05 / real acceptance

**W05-B supplies the local host-confirmed flow** under its [separate contract](w05-host-recovery-contract.md): V11 ten-minute claim, original-session password, explicit host identity and LASLOG+OS receipt before browser activation, permanent bootstrap closure and one-hour constrained recovery. One artifact selects Windows/Linux, with Linux native isolation tests passed; Windows/target-host protected-log/retention and real SSO acceptance remain open. No production first administrator was run. Test-only inserts are never an initialization path.

[C](w05-administrator-governance-contract.md)/[D](w05-notification-contract.md)/[E](w05-access-governance-contract.md)/[F](w05-profile-contract.md)/[G individual assignments](w05-visitor-assignment-contract.md)/[H invitation snapshots](w05-scoped-invitation-contract.md) are local deliveries. H adds scoped invitations; member/basic still carry no visitor capability. Actual owners/attachedserverqualification/full domaincleanup remain owning gates. G/H cannot grant made-up UUIDs; basicvisitor is not server/project governance. Richnotify/retention/lifecycle/recovery/polling/suppression remain; receipt never revives demotion/admin. Historical A API/evidence above is extended by H's current contract and combined totals.

Actual public HTTPS origin, dedicated OIDC/query client eligibility, deployed SSO version and reachable back-channel remain user-deferred [SSO-05](sso-integration-handoff.md) inputs. This local slice neither completes W05/M1 nor authorizes deployment or fixture-derived business permissions. No V1 MFA or deferred historical-RT compensation was added.
