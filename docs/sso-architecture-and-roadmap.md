# SSO Architecture and Next Delivery Plan

- Date: 2026-10-08
- Status: architecture/dependency overview based on confirmed contracts and reported implementation evidence; not a deployed topology
- Chinese counterpart: [SSO architecture and plan](zh-CN/sso-architecture-and-roadmap.md)
- Contract source: [SSO handoff](sso-integration-handoff.md), [LASLOG D1](d1-identity-onboarding-contract.md)
- Task/status source: [delivery plan](v1-design-delivery-plan.md), [SSO issue summary](research/sso-status-and-plan-2026-10-02.md)

## 1. Current position

W06-C (2026-10-14) adds shared release catalog/current platform sources and path-specific own/admin explanations to the historical scheduling snapshot below.470 local tests/zero skips,401PG+6Linux;frontend55+54, no new migration/dependency/role/cache. CANDIDATE is not command admission; actual domain adapters/full source evaluation/lifecycle/live SSO-TLS/game/host remain gates. See [C](w06-authorization-catalog-contract.md).

W06-B (2026-10-13) now extends the historical A snapshot below with V20 durable browser/known-subject query scheduling, reserved shared budgets/leases/restart/cooldown and admin aggregates. User-confirmed first100 active/1000 known/24h inactive; local449/zero skips,384PG+6Linux, real HTTP/PG first active round16,720ms. Explicit settings are required, no production defaults. Shared authorization evaluation, live SSO throughput/registration/TLS, registered game activity/physical execution and whole lifecycle remain open; [contract](w06-sso-reconciliation-contract.md).

Latest2026-10-13 W04/W05-A–H/[W06-A](w06-sso-security-fence-contract.md): local BFF/platform/invitation snapshots plus V18–V19 subject/issuer security invalidation, freshness/watermark separation, initial-callback nonrevival and independent container cleanup **421 zero failures/errors/skips,364PG+6Linux**. Frontend52+50 is prior W05-H evidence. No automatic entry/seed authority. Actual resource owners remain absent/unavailable; query budgets/scheduling, domain-game/member server rules/lifecycle/host restore/SSO-client-TLS/targethost acceptance remain open. Historical D1/W02 slice-time boundaries below are not current runtime status; exact evidence lives in W04–W06 contracts.

- SSO already owns identity, password authentication/recovery, persistent SSO sessions, account lifecycle, OIDC, signed password-time evidence, service-access query and logout delivery infrastructure. Original defects are tracked separately; a component existing is not production acceptance.
- SSO's fixed `.20261007.1` return records 505 server/193 starter/37 sample BFF tests, zero failures/errors/skips with required PostgreSQL. LASLOG pinned source a442b0b/JAR/ZIP hashes and independently compiled public APIs using module metadata/POM-only consumption; no SSO build/start here. The old 126/20 issue snapshot is historical; current closures stay in the SSO-owned record.
- LASLOG D1-A seven-field HTTP consumer and V3 epoch/generation/retired-epoch barrier are implemented, default-disabled and locally tested: 47 backend tests, zero skips, including 33 D1-A HTTP/PostgreSQL cases and real V2 upgrade/rollback. No identity/onboarding/business permit, active polling or game enforcement. Recovery still needs local session/evidence invalidation and host/live acceptance.
- LASLOG W02-A/B implement internal generation/session/encrypted custody, committed refresh intent/CAS, late-result jobs and keyed receipts under the [security-state contract](w02-security-state-contract.md): 18 + 17 added cases, current backend 88 tests/zero skips. Runtime starter, HttpSession lifecycle, replay/worker, browser login/password evidence and entry remain pending. The user accepted bounded lost-result remote residue and deferred historical RT compensation; continue D1-B adapters/security work and query budgets.

## 2. Architecture

The diagram shows the target integration. Node labels describe status; arrows describe responsibilities and protocol direction, not a claim that each link is running. The starter is a library inside the LASLOG BFF, not another deployed server. TLS/path-preserving routing is a topology requirement, not a production configuration already delivered.

```mermaid
flowchart TB
    Browser["User browser<br/>Separate host-scoped Cookies; no reusable OAuth Tokens"]

    subgraph SSO["LAS SSO: independent identity application"]
        Passport["Login / registration / recovery / password page<br/>Implemented; original defects tracked"]
        OIDC["OIDC authorization server<br/>Code + PKCE / signed auth_time / RT rotation"]
        Security["Identity and session security<br/>Account lifecycle / credentials / JDBC sessions"]
        Eligibility["First-party seven-field service-access query<br/>Supported development contract; live LASLOG acceptance pending"]
        Logout["Back-channel Logout outbox / delivery<br/>Implemented; LASLOG receiver integration pending"]
        SsoDb[("SSO PostgreSQL<br/>Accounts / credentials / sessions / authorizations / audit")]
        Signing["Persistent signing key<br/>Restricted SSO deployment secret"]
        Passport --> Security
        OIDC --> Security
        Security --> SsoDb
        OIDC --> SsoDb
        Signing --> OIDC
        Eligibility --> SsoDb
        Logout --> SsoDb
        Signing --> Logout
    end

    subgraph LOG["LASLOG: independent business application"]
        Front["Frontend / path-preserving proxy<br/>Planned"]
        BFF["Confidential BFF + embedded SSO starter<br/>SSO-01/02/03/05/06 runtime integration pending"]
        Access["D1-A epoch-scoped query / recovery barrier<br/>Implemented, default-disabled; live acceptance pending"]
        LocalSecurity["D1-B local security state<br/>W02-A/B custody and refresh storage implemented; SDK / replay / worker pending"]
        Policy["LASLOG entry and resource authorization<br/>Invitations / roles / links / whitelist / bans: pending"]
        LogDb[("LASLOG PostgreSQL<br/>V3 observations / barriers and V4–V6 internal custody exist; business tables pending")]
        Front --> BFF
        BFF --> Access
        BFF --> LocalSecurity
        BFF --> Policy
        Access --> LogDb
        LocalSecurity --> LogDb
        Policy -.-> LogDb
    end

    Browser -->|"Own business session / CSRF"| Front
    Browser -->|"Top-level login / password reauthentication"| Passport
    Browser -->|"Validated authorization request"| OIDC
    OIDC -->|"Browser redirects Code + state to exact BFF callback"| Browser
    BFF -->|"Server-side Code exchange / refresh / revocation"| OIDC
    OIDC -->|"Tokens remain at BFF; ID Token carries identity and auth_time"| BFF
    Access -->|"Dedicated first-party Basic / same-epoch version / local generation"| Eligibility
    Logout -->|"HTTPS signed Logout Token; not an account-state event"| BFF

    Gateway["LASVCPlugin / Velocity<br/>LASLOG gateway integration: D3 pending"]
    Gateway -.->|"Dedicated service identity / per-target admission"| Policy
    Policy -.->|"Decision / explicit disconnect instruction"| Gateway
```

### Ownership and trust boundaries

| Boundary | Owner | Invariant |
| --- | --- | --- |
| Passwords, recovery codes, account lifecycle | SSO | LASLOG never collects or validates the SSO password or accesses the SSO database |
| Human identity | SSO issues, LASLOG verifies | Immutable issuer/subject, never username or Minecraft UUID |
| Business browser session and Token ownership | LASLOG BFF, using supported starter contracts | One local login session owns its Tokens/refresh/exit; independent browsers do not share them |
| Recent password evidence | SSO verifies/signs; LASLOG correlates/enforces | Fifteen-minute reuse only in the initiating local session; no refresh extension or automatic command replay |
| First-party account eligibility | SSO decides; LASLOG queries/observes | ALLOWED supplies no membership/role/whitelist; current business authorization is separate |
| Roles, onboarding, Minecraft links, whitelist and bans | LASLOG | Identity claims and a test fixture never grant business authority |
| Live Minecraft connections and actual transfers | Velocity | Gateway service identity is not a human session; every gameplay target requires LASLOG admission |
| Databases and signing key | Each owning application | Separate databases; only SSO holds its signing private key, BFF verifies using trusted discovery/JWKS |

Other business systems can be separate relying parties with their own client IDs, sessions and authorization. The reference BFF demonstrates integration and is not LASLOG or a shared central BFF.

## 3. Critical flows

1. **Ordinary login:** browser enters LASLOG login, the BFF creates state/nonce/PKCE correlation and redirects to SSO. SSO returns an authorization code to the exact callback. The BFF exchanges/verifies server-side, resolves immutable identity and queries account eligibility. Login alone creates neither a visitor/member nor an administrator; entry still follows invitation/bootstrap rules.
2. **High-risk operation:** with no valid local evidence, create a session-bound reauthentication transaction and redirect to SSO with forced password authentication. Verify the correlated signed ID Token auth_time against the same local identity/session. Reuse for fifteen minutes, then expire. The user explicitly resubmits; authorization/resource state are rechecked. This is not MFA.
3. **Account eligibility:** D1-A persists same-epoch version high-watermarks/conflicts and correlates each query with a durable local generation. Unexpected epochs block the issuer; an explicit fresh barrier with expected generation/independently verified epoch rejects old/retired responses while allowing lower restored versions. Missing, expired or unavailable state cannot grant access. D1 schedules/D3 gameplay must satisfy the one-minute bound; inactive queries discover terminal deletion. PRINCIPAL_NOT_FOUND alone never authorizes irreversible deletion.
4. **Logout/security revocation:** current application logout ends only that local browser session and durably queues applicable Token revocation. Global/security actions revoke SSO state and deliver signed back-channel logout. The receiver validates/replays safely and invalidates matching local sessions/evidence. Account eligibility queries do not replace session revocation.
5. **Business restart:** under ADR-0024, old LASLOG browser login, unfinished callbacks and recent-password evidence are unusable. A new top-level SSO flow can reuse a still-valid SSO master session for ordinary login. Durable observations, audit and accepted revocation work remain; SSO JDBC persistence and Minecraft outage behavior are independent.

The five-minute SSO password challenge, fifteen-minute business password window, fifteen-minute AT/failed-logout fallback, and one-minute account observation are distinct clocks. A renewed Token cannot renew password evidence. Original B1 must be fixed to preserve Token/session isolation and the logout fallback bound.

## 4. Next delivery plan

These rows are an execution view of existing SSO-01–06 and D1-A–D, not a second backlog. Each owner retains its own code and acceptance evidence; SSO changes are delivered by the separate session.

| Order / stream | Work and deliverable | Dependency / exit condition |
| --- | --- | --- |
| SSO current issue stream | Use the SSO-owned latest original-ID closure/remaining-scope record, not the historical all-open sequence | Development return received; production acceptance and local-logout-to-durable-submission reliability remain separate |
| Now: LASLOG D1-B and query budgets | Continue after verified W02-A/B storage: accepted local refusal/known-token retry baseline, replay, worker/retention and SDK/HttpSession lifecycle; define active/inactive query load and retry budgets | W02-A/B add 18 + 17 cases in backend88/zero skips, default-disabled. Historical RT compensation is deferred; remaining adapter/runtime acceptance is separate; unavailable query state is not denial |
| SSO contract/SDK delivery received | SSO-01/02 public chain/lifecycle/storage SPI, SSO-03 auth_time and SSO-04 epoch/auth/lifecycle contract are identified in .20261007.1 | Public compile/hash/graph checks pass; consumer runtime/recovery/capacity proof and relevant remaining defects are not implied |
| Parallel registration preparation | LASLOG finalizes reachable public origin/path-preserving routes; SSO-05 registers an independent client with precise callback/logout/back-channel, scopes/audience and explicit Secret configuration | 3000/8090 remain candidates for browser origin/integration, not authorized clients by default. No sample secret reuse; no registration until reachability is reviewed |
| Identifiable joint return verified | SSO-06 .20261007.1 source a442b0b and reviewed SDK/ZIP hashes, module/POM probes and aligned locks | Starter remains outside runtime; no sibling source build. Hosted production delivery is D6 |
| LASLOG D1-B adapters / D1-A live acceptance | Connect approved public adapters; accept actual SSO-04 against strict local query parsing/version storage; implement reviewed query/recovery contracts | Relevant SSO contract/defect gaps resolved, actual input pinned. Test database work/restart/replay/races; no business permit from fixture ALLOW |
| LASLOG D1-C browser slice | Opt-in login/session/refresh/current/global logout and correlated auth_time consumption, fifteen-minute expiry, safe return, old-Cookie/callback rejection | SSO-01/02/03/05/06 and protected-use SSO-04 acceptance. Real browser cases cover independent sessions, expiry, wrong identity, restart, revocation and dependency outage |
| LASLOG D1-D entry slice | Host-confirmed bootstrap/constrained recovery and invitation/profile/visitor/member transactions/page states | D1-A/B/C integrated; database tests for single use/capacity/target/concurrency. Login alone cannot create business authority |
| D2 → D3/D4 | Server whitelist/ban authorization, then real gateway registration/binding/per-target transfer/explicit disconnect and browser/game E2E | SSO throughput/query schedules validated; actual registered connections, both waiting adapters and target-denial races. No state-event dependency in initial delivery |
| Release / later | Relevant remaining security fixes and dependency advisory assessment, fixed artifact/configuration, TLS/keys/Secret/log/backup/restore evidence; later independent state events, optional preserved login/multi-instance | Full release acceptance is separate. Recommended non-P1 work needs its own scope; no new MFA/email requirement |

### What to resolve in the next independent LASLOG task

1. Connect the verified stable login ownership key to actual HttpSession ID rotation/lifecycle while keeping it invalid at business restart; keep issuer/subject/sid/registration associations explicit.
2. Connect V5–V6 custody to SDK refresh/revocation/replay adapters, success receipt atomicity, cleanup/retry/retention and durable submission-failure behavior under the accepted local-refusal/known-token-retry baseline. Browser login loss does not permit losing accepted security work; historical RT compensation remains a later optimization.
3. Define query cadence/concurrency/timeouts/retry ceilings for active and inactive principals using SSO-04 limits. Scheduling plus query latency must meet the existing one-minute bound for active game principals; no new illustrative interval is silently accepted.
4. Prepare exact origin/routes and the SSO-01–06 return checklist. The backend and proxy need not inherit archived path stripping, tokens or credentials.

## 5. Acceptance and deferred work

The first usable browser chain is SSO authentication → fresh account query → explicit LASLOG entry → ordinary authorization → session-bound high-risk evidence. Real game entry then depends on D2/D3 and cannot be counted from browser-only tests.

Keep separate completion states: contract reviewed, implemented, fixture-tested, returned supported version, live consumer accepted and deployed. The original five P1 fixes are approved SSO work; later fixes/SDK deliveries are planned dependencies, not automatic code approval from this architecture overview.

Explicitly later: independent SERVICE_ACCESS_CHANGED events, optional cross-restart business login retention and multi-instance shared sessions. V1 does not add MFA or verified email. Hosting a release repository is not a prerequisite for local integration.
