# D0 Engineering Baseline — Proposal

- Date: 2026-10-01
- Status: new-build/archive and fresh-data direction accepted; backend foundation implemented; common/starter/frontend details remain in review
- Decision record: [ADR-0022](adr/0022-build-laslog-v1-as-an-independent-modular-backend.md)
- Plan: [D0–D6](v1-design-delivery-plan.md)

## 1. Verified inputs

- Archived `backup/back-end/backend-user` and `backup/back-end/backend` are independent Java 17/Boot 3.5.11 Maven apps. They combine local credentials, business state and remote infrastructure defaults; neither is the new OIDC relying party.
- The fixed Java 21 SDK is `0.1.0-dev.20261007.1`, with Boot 4.1.1/Security 7.1.1/Jackson 3.1.7/Tomcat 11.0.26. JAR/ZIP hashes and independent module/POM public-API compilation were verified read-only; no hosted production SDK is assumed. The reference BFF is not LASLOG.
- The starter's default filter chain is conditional on no application `SecurityFilterChain`. Defining a LASLOG chain disables that default; PKCE, refresh/session registration, logout and CSRF handling must then be integrated explicitly and tested. Its in-process authorized-client/session/revocation behavior is not restart-safe or multi-instance persistence merely because a business database exists.
- Archived `backup/front-end` is a Nuxt SPA; its proxy strips `/api` and its plugin uses legacy AT/RT/fingerprint refresh. The user requested a new implementation, so this is reference material, not an active frontend to patch in place.

## 2. Recommended application and build boundary

The user selected a new implementation, moving existing frontend/backend directories to `backup/`. `back-end/laslog-server/` now provides a Java 21, Spring Boot 4.1.1, Gradle Wrapper 9.6.1 foundation with aligned dependency locks. It is one independent modular application, not an upgrade of the archived apps. Future BFF/domain wiring remains under D1–D3 contracts.

The application owns BFF sessions, LASLOG business APIs, gateway APIs and background outbox/retention work. Keep package/domain boundaries for platform entry, authorization, managed servers, Minecraft access, projects, works, announcements, polls, notifications and audit. The application layer resolves authoritative scope and invokes domain policy; adapters handle HTTP, database and external services. This is package modularity in one transaction-capable service, not separate microservices or a new multi-project parent for the legacy apps.

Use Spring MVC and Spring Security OIDC support, Jakarta validation, selected plain MyBatis plus focused JdbcClient infrastructure and explicit transactions under ADR-0025. No LASLOG password encoder, login-password table or private replacement of the SSO identity protocol is proposed. Human and gateway security paths have distinct authentication and scope checks; gateway credentials and final filter-chain design belong to D3/D1, not an anonymous allow-all scaffold.

Why this candidate: it reuses the current starter platform without adapting Boot 4 APIs to the legacy Boot 3 apps, and gives binding, audit and authority changes a clear transactional boundary. Starting by splitting the new platform into independently deployed services would add distributed state before the first vertical slice works.

## 3. Persistence and bounded attachments

The foundation uses PostgreSQL 18.4 local Compose, Flyway and plain MyBatis/JDBC in an independent LASLOG database. V1 creates the namespace, V2 observations, V3 epoch/issuer generation barriers, retired epochs and minimal deletion high-watermarks; V4 adds [W02-A internal session/encrypted-client/revocation custody](w02-security-state-contract.md). Real V2-to-V3 and V3-to-V4 upgrades are tested. Business schemas and SDK/runtime security integration remain D1–D3/D5 work; no archived mixed-storage configuration or automatic schema update is copied.

PostgreSQL is a useful candidate because first-binding uniqueness, single-use credentials, expected-version writes and mutation/audit/outbox commits require real constraints and transactions. A cache is a replaceable projection, never a second authorization authority. Redis or a separate service may be introduced later only with a concrete capability and invalidation contract; choosing PostgreSQL alone does not solve gateway revocation acknowledgement.

Bounded content attachments remain V1 scope. A managed file-store interface is proposed: authorized upload/download and metadata are owned by their resource, with a dedicated local volume in development and a production storage choice in D5/D6. No public static attachment directory, arbitrary filesystem path, large-file service or object-storage dependency is enabled by this baseline. Deletion/restore must cover files and rows consistently; the independent deletion-suppression ledger cannot simply be folded into the ordinary business backup.

## 4. SSO starter dependency delivery

An **explicit opt-in Gradle composite probe** now exists: `verifySsoStarterDependency -PlasSsoSourceBuild=../../../LASSSO/las-sso-server`, substituting only the library. It is not a runtime dependency. Source mode follows SSO-owned locks and does not overwrite LASLOG's artifact-probe locks. Do not include the server as a LASLOG app module or copy its source.

The LASLOG artifact probe now pins `.20261007.1` in the version catalog and checks its reviewed JAR hash; `lasSsoArtifactRepository` selects the extracted `sdk/maven` externally. Both module metadata and `lasSsoPomOnly=true` compile public SDK APIs and verify application/probe dependency alignment, using Gradle-generated locks. No SSO source build/publish was used for this verification. Hosted credentials/provisioning remain D6; missing explicit input fails instead of using a random JAR or implicit Maven Local.

D1 owns the combined security chain: explicit PKCE, session-owned Token refresh/registration, logout, CSRF and entry gates. ADR-0024 confirms initial single-instance business restart ends local login and password evidence; optional persistent login comes later. Reliable revocation/replay work, durable observations and correct uptime session indexes still need contracts/adapters. Starter defaults do not close B1 or these requirements. SSO service-access decisions and one-minute observations remain separate from AT freshness.

## 5. Frontend and path boundary

Nuxt consumes A CSRF/logout/B recent-password/POST reauth, Spring opt-in BFF/V9/900s verified. Actual client/TLS/SSO pending; browser noOAuth/password/client-secret/fingerprint authority, logged-out BFF/signed-outSPA. [B](w04-password-evidence-contract.md), archive defaults never restored.

Proposed paths: `/api/v1/**` for new business/gateway APIs; retain `/api/auth/**` for the starter's browser entry/session/logout contract; forward `/oauth2/**`, `/login/oauth2/**`, `/logged-out` and the registered back-channel path to the BFF as required. OIDC protocol endpoints and redirects do not use the JSON business envelope.

A V1 proxy must **preserve these paths**, not apply the legacy prefix-stripping rule globally. Use an explicit V1 configuration/profile and update frontend API/session code when implementing D1. Merely setting the existing `API_BASE_URL` will not preserve `/api/v1` or create callback routing. Register exact public frontend-origin callback/logout URIs, validate forwarded host/protocol from trusted proxy configuration, and do not expose an unprotected second backend origin as an authorization shortcut.

## 6. Legacy boundary and data decision

Whole previous `front-end/` and `back-end/` directories are preserved in `backup/`, including ignored local files. They are not current app paths and must not be started with remote defaults. The new foundation uses its own datasource, volume, loopback ports and session-cookie name.

Already confirmed: old LimboAuth credentials, sessions and UUID remapping do not establish new binding/ownership. Backend game saves are not automatically cleared or migrated. Old LASLOG username, local UUID, permission arrays or whitelist arrays also cannot be mechanically converted into a verified SSO principal relationship.

**Confirmed:** the user states there is no legacy LASLOG business data to migrate. V1 starts fresh with SSO/invitations and explicit grants; no user/password/session/permission/whitelist/content/history import is planned. Source archive is preserved, not deleted. This statement does not authorize touching Minecraft game saves, SSO accounts or proxy deployments.

## 7. D0 completion evidence

- New implementation/archive and no-data-migration directions are confirmed in ADR-0022; the Java/Boot/Gradle/PostgreSQL foundation is now implemented.
- Review the [common API proposal](common-api-contract.md) and [isolated environment proposal](d0-development-environment.md), including numeric limits, concurrency, replay and route preservation.
- Specify reproducible starter delivery for local and CI builds; publication changes are separate code work.
- The scaffold has isolated inputs, namespace migration and fail-closed security tests. Build/package and real PostgreSQL verification are recorded in the project README; it still exposes no login/onboarding/gateway business endpoint.
- ADR-0023 closes the no-MFA factor choice. Password-freshness integration, lifecycle handling, gateway retry and domain schemas still retain their D1–D3 gates; the foundation implements none of them implicitly.
