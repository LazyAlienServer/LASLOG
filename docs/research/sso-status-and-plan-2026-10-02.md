# SSO Capability, Defect and Delivery Summary — 2026-10-02

- Status: read-only SSO source/report review and cross-session planning; not a repair, release or deployment record
- Chinese counterpart: [SSO summary](../zh-CN/research/sso-status-and-plan-2026-10-02.md)
- SSO issue baseline: [status, issues and plan](../../../LASSSO/docs/implementation/status-issues-and-plan-2026-10-02.md)
- Consumer requirements: [SSO handoff](../sso-integration-handoff.md), [LASLOG D1](../d1-identity-onboarding-contract.md)
- Latest architecture/progress overview: [SSO architecture and roadmap](../sso-architecture-and-roadmap.md)

## 1. Current position

**Historical snapshot:** sections below record the 2026-10-02 review, not current issue closure or artifact provenance. On 2026-10-08 LASLOG pinned `0.1.0-dev.20261007.1` (source a442b0b), verified JAR/ZIP hashes and module/POM public-API compilation, and passed 47 consumer tests including the seven-field stateEpoch/V3 barrier. The SSO return records 505/193/37 tests (735, zero skips), not rerun here. Use the [current handoff](../sso-integration-handoff.md) and SSO-owned status record for current contracts/issues; B1 local logout-to-durable-submission reliability and LASLOG runtime/browser/recovery acceptance remain separate. Do not treat the following all-open table, 8cee3ed HEAD or 126/20 report as today's baseline.

SSO's identity, account, session and OIDC foundation exists, including the newly completed password-reauthentication prerequisite. LASLOG has not yet implemented its D1 OIDC/evidence consumption. The original 14 code issues (five P1, seven P2, two P3) and separate dependency advisory remain open. Passing reauthentication tests does not repair those issues.

Observed SSO HEAD is `8cee3ed`; relevant source and migrations also exist as uncommitted worktree changes. User-provided delivery notes and local test reports describe that worktree, not a published SDK version. The SSO session must return identifiable source/artifact provenance before reproducible consumer acceptance.

## 2. Implemented capabilities and limits

| Area | Existing capability | Remaining boundary |
| --- | --- | --- |
| Foundation | Java 21, Boot 4.1, Spring Security Authorization Server 7.1, PostgreSQL, Flyway V1–V14, locked dependencies; server/starter/reference BFF modules | Dependency advisory and production acceptance remain |
| Identity/account | Stable UUID principal/sub, registration, mutable username/profile, password policy/Argon2, ALTCHA | Credentials and lifecycle remain SSO-owned; no business permissions in tokens |
| Recovery | One-time recovery codes, restricted recovery sessions, administrator-assisted recovery, maintenance bootstrap/reset | S1 invalidation and S6 entropy issues remain; QQ provides human contact, not a new authentication protocol |
| SSO sessions | Spring Session JDBC, security metadata, idle/absolute deadlines, remembered login, session lists/revocation | Does not fix business Token ownership or imply persistent BFF support |
| OIDC/tokens | Code + PKCE, discovery/JWKS, audiences, RT rotation/reuse detection, family/security-version checks | BFF multi-session isolation and live end-to-end acceptance pending |
| Password reauthentication | prompt/max_age, SSO password page, browser/request-bound five-minute challenge, V14 atomic consumption, frozen signed auth_time | SSO prerequisite verified; LASLOG fifteen-minute gate still pending |
| Account lifecycle | Freeze/unfreeze, deletion request/cancel/hold/release/execute, terminal identity | S3 concurrency, S4 promotion and S5 tombstone queries remain |
| Administration | One SSO administrator, client configuration/secret rotation, audit/security events | S2 secret rollback race and other open defects |
| Service access | Authenticated first-party query, minimal no-store decision and per-subject monotonic version | A1/A3 unresolved; independent SERVICE_ACCESS_CHANGED deferred |
| Logout | SSO outbox/signing/retry/dead-letter, starter current/global logout, basic validation/replay/session invalidation | B1–B4; consumer revocation retry/index/replay partly process-local |
| Delivery/UI | Local starter publication/source substitution; SSO pages and sample BFF | No hosted immutable release or real LASLOG/browser/production acceptance |

### Password evidence completed on the SSO side

- Validate client/redirect/scopes/PKCE/parameters before password interaction. `prompt=login` or `max_age=0` forces verification; positive age uses actual password time; insufficient `prompt=none` returns `login_required` without UI.
- `/oauth2/reauthenticate` checks current credentials at SSO with CSRF, same-origin and user/IP limits. Success rotates HTTP Session ID but retains SSO sid; wrong passwords do not advance evidence.
- Five-minute challenge binds browser, subject/sid and original authorization parameters. JDBC preserves correlation; PostgreSQL V14 atomically completes/consumes it. It is distinct from the fifteen-minute business reuse window.
- Initial Authorization snapshots the password time for signed ID Token auth_time. Refresh and later/other-session password checks never upgrade an old authorization family. Missing evidence is not invented.

## 3. Verification evidence

| Evidence | Result | What it does not prove |
| --- | --- | --- |
| Existing server report | 126 tests, zero failures/skips in `LASSSO/las-sso-server/build/reports/tests/test/index.html` | Original issues closed, deployment or LASLOG integration |
| OidcPasswordReauthenticationIntegrationTest XML | 10 tests, zero errors/failures/skips; PostgreSQL/MockMvc, signed Code exchange/refresh, errors, CSRF/Origin, age/expiry/binding/rate limits | Real browser or production proxy behavior |
| JdbcSessionPersistenceTest XML | 2 tests, zero errors/failures/skips; JDBC session storage, challenge reload and competing consumption | Deployed multi-instance validation |
| Container logs | PostgreSQL 18.4 Testcontainers started; these reports dated around 2026-10-02 03:02–03:03 Asia/Shanghai | Existing user database or production validation |
| Starter report | Earlier 20 passing tests retained; reauthentication delivery reused up-to-date task result | A new starter test execution or B1 repair |
| JavaScript syntax | `node --check "src/main/resources/static/assets/passport-ui.js"` passed during this document review | UI behavior/accessibility/E2E |

The earlier issue review's 115 server + 20 starter results remain historical evidence. Do not combine those with the new 126 as a new execution total. This summary did not rerun Gradle. The delivery notes do not supply a full original Gradle invocation; do not invent one. No commit, artifact publication or deployment is claimed.

## 4. Open issues, preserving original IDs

| ID | Priority | Defect/impact | Evidence and next acceptance |
| --- | --- | --- | --- |
| A1 | P1 | Encoded internal URI bypasses first-party Basic filter, permitting ordinary Cookie-authenticated access | Original MockMvc/PostgreSQL reproduction; source still uses raw URI. Match MVC normalization and require service authority in authorization; test real HTTP too |
| A2 | P1 | Encoded login URI bypasses IP risk matching | Original reproduction; account lock remains. Test normalized login/CAPTCHA/IP gates without breaking CSRF |
| A3 | P2 | Internal Basic verification lacks pre-hash client/IP rate limits | Original 25 wrong-secret requests all 401; no measured DoS capacity. Test limits before expensive hashing |
| S1 | P1 | Old recovery sessions survive password change/admin promotion and can reset newer credentials | Original PostgreSQL reproduction requires a valid recovery token. Atomically revoke/bind to credentials; test concurrent completion |
| S2 | P1 | Client edit can restore stale secret after concurrent rotation | Static interleaving; current whole-object save remains. Use consistent locking/versioning and controlled PostgreSQL race |
| S3 | P2 | Deletion cancellation versus hold/release/cleanup has inverted lock order | Static transaction evidence; controlled deadlock/race tests pending |
| S4 | P2 | Promotion of deletion-restricted user creates mutually blocking gates | Rule settled: owner cancels PENDING/HELD first (SSO ADR-0002). Code and concurrency/flow acceptance pending |
| S5 | P2 | Credential INNER JOIN makes deleted tombstone appear absent, possibly breaking admin UI | Static delete/query/UI path. Handle missing credentials and test tombstone page/list |
| S6 | P3 | Recovery/admin recovery credential has only 60-bit entropy instead of at least 80 | 12 random characters from a 32-character alphabet; no practical brute-force claim. Increase new entropy and define existing-code compatibility |
| B1 | P1 | Token repository owned by user but refresh locks owned by Session; cross-browser overwrite/reuse/revocation/freshness | Static source/framework evidence, not live two-browser reproduction. Repository/locks/save/load/logout must share session ownership |
| B2 | P2 | sid registration after successful callback filter can miss logout before next request | Static callback flow. Register as part of successful login and test immediate revocation |
| B3 | P2 | Logout delivery/revocation queue may treat 3xx as success | Static HTTP handling. A login redirect is not an acknowledged operation; test intended success statuses and retry |
| B4 | P2 | Logout Token missing mandatory iat, bounded lifetime, event-value and first-party sid checks | Requires a valid signature; not unsigned forgery. Negative claim/expiry/replay tests |
| B5 | P3 | Validated returnTo not retained; successful login forced to root | Static contract mismatch. Transaction-bound safe return target, rejecting open redirects |

Security/credential/exit-reliability defects and entropy gaps are distinguished from S3/S4/S5/B5's concurrency/lifecycle/UX failures. All 14 remain open; source reinspection is not a new reproduction of each original report.

**Separate dependency advisory D1:** CVE-2026-47877 affects the default consent page in Spring Security 7.1.0, still locked here. The [official advisory](https://spring.io/security/cve-2026-47877/) identifies 7.1.1 as the public fix. The original local XSS probe did not reproduce injection; that does not negate the advisory. Upgrade/compatibility tests and a full scan remain planned, outside the approved five-P1 scope. Distinguish this advisory ID from LASLOG delivery stage D1.

## 5. Confirmed decisions

- No V1 MFA; password evidence is reusable for fifteen minutes only in the initiating browser/login session. No Token refresh extends it, no automatic command replay.
- SSO administrator promotion requires prior owner cancellation of effective PENDING/HELD deletion; no implicit cancellation, no credential/role mutation on rejection.
- Administrator-assisted recovery contacts the person through existing QQ groups and records human verification under the current procedure; no QQ login or new identity store.
- Independent service-access events are deferred. Initial integration uses versioned authenticated queries, expiry/restart handling, active-principal refresh and inactive-principal deletion reconciliation. The LASLOG one-minute denial requirement remains.
- Initial LASLOG business restart ends local browser login and password evidence (ADR-0024); new top-level SSO can reuse the SSO master session for ordinary login. Cross-restart login preservation/multi-instance come later. Durable accepted security work remains separate.

## 6. Work sequence and ownership

| Sequence | Work | Owner/status |
| --- | --- | --- |
| 1 | A1 → A2 → S1 → S2 → B1, focused regression then full suite | Existing approved five-P1 repair plan; SSO session |
| 2 | A3, S3/S4/S5, B2/B3/B4; dependency advisory assessment/fix | Recommended next repair batch, not newly approved implementation |
| 3 | Initial session-owned Token/lock/logout integration, restart invalidation, reliable revocation adapters; S6 and B5 | Public starter extension/delivery from SSO session; consumer adapters from LASLOG |
| 4 | LASLOG service-access observations and correlated auth_time/15-minute consumption, bootstrap/onboarding | LASLOG D1, pending contract/version return; no automatic JIT entry |
| 5 | Real browser/proxy/BFF acceptance, artifact provenance, Secret/deployment/backup/recovery verification | Joint acceptance; passing unit tests do not deploy |
| Later | Independent SERVICE_ACCESS_CHANGED, optional login preservation/multi-instance/other adapters | Deferred or separately scoped |

Open consumer dependencies: public application-owned security-chain hooks; session-owned Token behavior; reliable revocation/replay integration; stable query reason/version/restore semantics and throughput; an identifiable starter delivery. SSO must return exact commands/counts/source/version; LASLOG verifies its own consumer. The [handoff](../sso-integration-handoff.md) owns these requests and expected evidence.

Latest LASLOG progress: D1-A's internal query/observation primitive and V2 repository are implemented and default-disabled, with a reported 36-test backend build including 23 D1-A HTTP/PostgreSQL tests (zero skips). Live SSO-04, active/inactive scheduling, OIDC/entry/evidence consumption and domain/game enforcement remain pending. Next independent work is D1-B and query budgets; the earlier fixture-planning view above is not a request to rebuild D1-A.

### 2026-10-02 handoff overlap review

SSO-01 through SSO-06 are included in the [consolidated D1 schedule](../v1-design-delivery-plan.md); task placement/dependencies are tracked there, not as another implementation sequence in this summary. Shared login/callback hooks are consolidated under SSO-01/02, SSO-03 reuses the completed server prerequisite, and SSO-04 reuses the existing query. SSO-05 covers actual dedicated registration; SSO-06 identifies library and server inputs together. Initial hosted publication, cross-restart retained login, multi-instance and lifecycle events remain later work. Original defect repairs retain their IDs/status and are not duplicated or closed by this scheduling review.
