# ADR-0026: Use Nuxt static SPA with the Spring BFF

- Date: 2026-10-11
- Status: accepted frontend choice; local foundation verified, real identity integration pending

## Context

V1 needs file-based domain routes, shared layouts and understandable session navigation. The user selected Nuxt for route middleware. The confirmed identity model keeps credentials/OAuth tokens/recent-password evidence in the Spring confidential BFF; static client rendering fits these workflows.

## Decision

Create a new Nuxt/Vue/TypeScript `front-end/` with `ssr:false` and static generation. Named middleware checks session/navigation and blocking dependency states; it is presentation, never business authorization. Spring owns OIDC, HttpSession/Token custody, CSRF, logout and per-request domain gates.

Preserve API/protocol paths, including intermediate authorization redirect. Retain only validated own-session display state; Token/fixture/`businessPermissions` grants no membership/permission. Restore no archive auth/proxy defaults. Pin dependencies/lock and verify compatible Node plus actual proxy/generated artifact. Local HTTP differs from HTTPS Cookie/dedicated registration/real OIDC; approved addresses remain later inputs.

## Consequences

2026-11-01 follow-up: the [workspace UI](../web-security/workspace-ui-contract.md) now uses personal, participant and management file routes with shared cards/navigation. Static hosting must support extensionless `/servers/<UUID>` fallback while preserving API/OIDC precedence and missing-asset404. Normal HTML uses strict-origin-when-cross-origin for same-origin form Origin; Minecraft confirmation keeps no-referrer/fragment cleanup. V44 fixed password returns and route visibility do not change BFF authority or add a production frontend server. Local HTTPS form transport passes; full human password/login acceptance remains separate.

W04-A now supplies the application-owned masked proof and local/global POST controls, verified locally. Fixed SDK `/logged-out` is BFF state callback; display is `/signed-out` SPA. Static edge must preserve the former before fallback. This corrects initial W03 routing, without changing the selected frontend/BFF model. Real origin/client/HTTPS and W04-B assurance remain pending; see W04 runtime contract.

Nuxt routes/middleware require no second production auth server. Static hosting needs BFF route precedence/SPA fallback. CSRF acquisition/rotation and logout controls remain W04: fixed SDK has no bootstrap endpoint. Spring identity/permission model and capability catalog are unchanged. See [W03 contract](../web-security/frontend-foundation-contract.md).
