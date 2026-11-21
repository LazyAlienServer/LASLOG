# W04-B Initiating-Session Password Evidence — Local Acceptance

T07 (2026-11-05) supersedes independent clock-guard/restart assumptions for this consumer: one shared authority, unchanged thresholds, readiness fault, original proof deadlines/final commit barrier and controlled restart-only recovery; known safety work/high-water remain. See [shared time contract](session-e-time-authority-contract.md) / [ADR-0039](adr/0039-share-time-faults-and-recover-only-by-restart.md). No T08 automatic recovery or permission/session-duration change.


- Date: 2026-10-12
- Status: local persistence/public-SDK/protocol/frontend slice verified; actual dedicated SSO/TLS acceptance pending
- Depends on: [W04-A BFF](w04-bff-runtime-contract.md), [D1 identity](d1-identity-onboarding-contract.md), ADR-0023/0024, pinned SDK `0.1.0-dev.20261007.1`

## 1. One browser login, one current transaction

`POST /api/auth/reauthenticate` requires current BFF identity, exact configured Origin and fresh masked HttpSession CSRF proof. It accepts only fixed local `returnTo` `/`, `/workspace` or `/servers` (the latter appended by [W07-A](w07-server-management-contract.md)/V21); no account selector, password, subject, action payload or automatic command continuation. It creates one server-owned five-minute transaction against the existing stable loginId/process generation, replaces that login's previous transaction/evidence and303 redirects to `/oauth2/authorization/las-sso`.

The fixed public SDK configurer's authorization customizer attaches a local transaction ID and adds **`prompt=login,max_age=0`**. SDK/Spring retain their own fresh state/nonce/PKCE request repository, expiration and one-use protocol processing; LASLOG neither copies nor accesses package-private SDK filters/attributes. State binding is added in LASLOG's durable slot; only its digest persists. The original HttpSession and OAuth2AuthenticationToken are captured server-side. A copied slot in another HttpSession, an old/replaced/expired/in-flight callback, an ended login or an unexpected authenticated ordinary callback is refused before credential exchange.

One HttpSession owns one current request; successful Session ID rotation keeps the stable local login. Restart ends all previous-generation local login and its unfinished OAuth/evidence. This is initial single-instance behavior, not distributed/cross-restart retained browser login.

## 2. Verify before consuming assurance

The existing bounded Code HTTP/public Spring authentication provider verifies signature/RS256, issuer/audience/time/nonce/PKCE. LASLOG's public `OAuth2LoginAuthenticationFilter` result converter receives the **already verified** OIDC user and compares exact issuer/sub/sid to the initiating identity. It then checks raw signed claim types to avoid general claim coercion: integer nonnegative auth_time, string sub/sid, `acr=urn:las:loa:1`, string-array amr containing pwd. Missing/malformed/string/fraction/future/old auth_time or wrong factor grants no evidence. Those factor claims alone still do not establish recency: the correlated forced-password transaction and exact time checks are required.

`auth_time` must be at or after the transaction's initiation second (NumericDate has whole-second resolution), not in the future, and usable only while **`auth_time <= now < auth_time +900seconds`**. The transaction also must remain before its exact five-minute deadline. Check after marker/sid/login locks and after persistence work; no generic JWT skew, token issue time, response latency, idle touch or refresh extends the fifteen-minute deadline. UTC/monotonic timing conservatively uses the later time for expiry; backward wall time or >1s divergence latches assurance refusal until process restart. Future signed time is checked against current wall time, without tolerance.

After Spring's successful Session ID/CSRF rotation and SDK session reindex, LASLOG atomically marks the current bound transaction CONSUMED and stores only auth_time/its exact deadline. Repeated or competing consumption cannot succeed twice. The converter preserves the original Authentication, and an application wrapper of the public authorized-client repository keeps the original encrypted authorized client unchanged. New reauthentication authorization tokens go through W04-A known-token result custody/revocation, not replacement or browser storage. Successful evidence does not depend on eventual OP revocation ACK; known result submission remains durable/retryable as W02/W04-A specify.

Wrong nonce/invalid password evidence leaves no new assurance; when the initiating login remains usable, its original identity/tokens are retained. A verified different subject or sid ends the initiating login and its old evidence rather than switching accounts. Logout or sid invalidation during the HTTP exchange cannot repopulate evidence or create another local login; received new credentials are queued. Storage/time failures grant nothing; invalidated custody's refusal latch remains effective even if a failed deletion leaves an old DB row temporarily present.

## 3. V9 persistence and lock boundary

New Flyway **V9** adds `laslog.local_password_reauthentication`, a single bounded slot per local login:

- login_id/process_generation, random transaction_id, PREPARED/BOUND/CONSUMED/FAILED;
- allowlisted return_path, created_at/expires_at (exact300seconds), high-entropy OAuth state digest;
- auth_time/evidence_expires_at only in CONSUMED (exact900seconds).

No password, raw OAuth state/nonce/PKCE, ID Token, client credential, command body or business permission is stored in this table. Expected identity is the existing authoritative login row. Plain MyBatis mapper participates in `SessionTokenCustody.withActiveLogin`: **marker→sid guard→login→password slot**. Slot operations serialize on the login lock, share restart/expiry/logout barriers and never hold DB locks during remote HTTP. Callback paths use only short HttpSession monitors; the token exchange has no session lock. Token refresh retains its existing W02 locking and does not write assurance.

`SessionTokenCustody.finish` deletes the slot in the same transaction as local end/known-token jobs/client removal. Local/global logout, destruction, authoritative idle/absolute expiry, scoped sid invalidation and startup generation replacement remove usability; accepted and pending slots are both covered. Active expiry is enforced at use, not by cleanup timing. The table holds at most one slot per login; session-history retention/purge is still separate operations work. Existing applied V1–V8 are unchanged. Real V8 upgrade creates an empty slot table, never inventing evidence for existing login.

## 4. Routes, frontend and future command gate

| Route | Handling |
| --- | --- |
| POST `/api/auth/reauthenticate` | Auth + Origin + CSRF; allowlisted return; prepare transaction,303 intermediate authorization |
| GET `/api/auth/recent-password` | Authenticated own login only, no-store unwrapped `{recent,authTime,expiresAt}`; false uses null times |
| Existing authorization/callback | Same fixed registration/callback, fresh SDK protocol transaction, local forced-password correlation |

These routes are packaged in the default same-process application under T06 but require explicitly enabled, completely configured BFF runtime; `laslog.bff.enabled` still defaults false. The former probe-only ordinary artifact/separate-BFF build split is superseded, not a route-activation shortcut. GET status reports this browser's assurance, not SSO eligibility/member/admin permission. Internal `requireRecent` rejects absent/expired/unusable evidence; each owning high-risk command must recheck it with current authorization/resource state before execution. W04-B alone enables no domain command, administrator bootstrap/recovery or lifecycle policy.

Nuxt workspace has a recent-password panel with checking/not-recent/recent/unavailable states. Each initiation obtains fresh proof then submits a top-level same-origin POST; password entry remains at SSO. Return rechecks server state and explicitly asks the user to resubmit the operation. Display expiry never prolongs server authority; no password form, persisted token/evidence, fixture-derived authority, automatic command replay or MFA gate. A failed state/proof request is unavailable, never proof of recency.

## 5. Executed evidence — 2026-10-12

**102 normal backend +105 SDK adapters +36 BFF runtime =243 tests, zero failures/errors/skips;211 real PostgreSQL cases.** W04-B adds13 PG custody cases and16 actual protocol/PG/Tomcat cases to historical W04-A214. Both module metadata/POM-only consumption and opt-in BFF build pass, fixed SDK hash unchanged. JAR inspection confirms V9/owned persistence in normal artifact, protocol/reauth classes/starter only in -bff, and no test fixtures in either.

Custody cases cover two-browser/stable-login isolation, exact900s/five-minute lock-wait expiry, digest/no secret persistence, ID rotation/old digest, replacement/failure, concurrent consumption, absent/future/old/mismatched data, transactional end/sid/startup deletion, constraint rollback/time latch, end-failure latch/repair, refresh/idle non-extension and real V8→V9 upgrade. Runtime cases use local RS256/JWKS/HTTP and actual public SDK/Spring callbacks for ordinary-login-negative, forced prompt/max_age/PKCE, preserved client/login, other browser, missing/string/future claims/factor, subject/sid/nonce mismatch, callback replacement/replay/concurrency/expiry, logout/back-channel races, Origin/CSRF/return and actual Tomcat Session ID/Cookie rotation. The Java Tomcat fixture manually carries Secure Cookie over loopback HTTP; it is not browser HTTPS/deployed SSO password-page acceptance.

Frontend lint/type/static build, **27 unit +17 browser/HTTP** pass, zero failures/skips; strict evidence DTO, fresh-CSRF top-level POST, failure-no-submission, explicit resubmission/no auto-run and small-screen/large-text/reduced-motion/keyboard password-panel use. Browser fixtures do not authenticate a human or prove backend authority.

Current reproduction uses the [T06 commands](w04-bff-runtime-contract.md#4-jobs-and-verified-scope) with Java21/Docker and the reviewed external SDK repository, plus frontend README commands. Standard `build`/`check` now include `verifySsoSessionAdapters`, `verifySsoBffRuntime`, `verifyHostTool` and `verifyApplicationDistribution`; default `bootJar` creates the unclassified application JAR. Historical execution on2026-10-12 included the BFF module-metadata build and `bootJar verifySsoBffRuntime -PlasSsoBffRuntime=true -PlasSsoPomOnly=true`, with the pinned Security BOM matching that dated BFF lock and no dependency upgrade. That property/separate lock/optional-build-coverage mode is superseded, not a current command. No SSO build/startup/admin/credentialed test-site call was performed for this evidence.

## 6. Remaining real acceptance and next work

SSO-05 still needs approved exact HTTPS origin/client/scopes/query eligibility/reachable back-channel and deployed contract. Real two-browser password reentry/wrong password/old/future/mismatched claims/refresh/JWKS/restart/session expiry at the reviewed edge remains a W04 integration gate. Local fixture evidence does not close it or M1.

Next local batch is W05 entry/invitation/bootstrap/recovery with current service-access/authority integration and reuse of this internal assurance gate; lifecycle/epoch/periodic propagation belongs W06. W05 cannot grant entry/admin from an identity/assurance fixture. Host confirmation/audit/last-admin invariants still apply. Historical RT compensation remains deferred, no MFA added.
