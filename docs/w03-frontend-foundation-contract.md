# W03 Frontend Foundation and Registration Preparation

- Date: 2026-10-11
- Status: local Nuxt foundation verified; dedicated registration/public origin and real authentication pending
- Decision: [ADR-0026](adr/0026-use-nuxt-static-spa-with-spring-bff.md)

Latest W04-A update: application-owned CSRF/logout/runtime and finite worker are now locally verified; frontend24unit+13browser/HTTP. **`/logged-out` is the fixed SDK BFF state callback, not SPA; `/signed-out` is SPA.** See [W04-A](w04-bff-runtime-contract.md). W03 counts below remain historical foundation evidence; client/origin and W04-B assurance/live acceptance pending.

## 1. Executed foundation

New `front-end/`: Nuxt4.6.1/Vue3.5.43/router5.4.0/TypeScript5.9.3, `ssr:false`, named middleware/static `.output/public`. Actually used Node24.15.0/Yarn4.12.0; package/lock/Yarn pin dependencies/peer repair. No global Node replacement/SSO change; archive stays reference.

Overview/login/workspace/logged-out show checking/explicit anonymous/validated identity/unavailable; planned areas pending, no fabricated business data/grants. Workspace rechecks BFF on protected navigation; loss removes identity. Browser return/visibility checks, overlapping checks merge, reset refuses old results.

## 2. Fixed SDK and CSRF gate

Read-only delivered `.20261007.1` inspection confirms unwrapped `{authenticated,user}`; anonymous `user:null`, authenticated UUID `sub`/mutable `username`/unused `businessPermissions`. Retain sub/username only. HTTP401/403/503, redirect/HTML/malformed/transport errors are unavailable, never invented anonymous. Current backend permits probes only: unavailable expected before W04.

`requestJson` accepts local `/api/v1/`/`/api/auth/`, same-origin/no-store/eight-second/no-redirect/runtime decoding. Business envelope differs from session/protocol. Surface status/stable business code/request header metadata, not raw error text. Writes require supplied reviewed CSRF proof; no retries or automatic step-up command resumption.

Fixed SDK supplies narrow signed back-channel POST exception, **no CSRF fetch endpoint/browser token transport**. W03 implements proof requirement only; W04 freezes/tests acquisition/session binding/rotation/header-form/Origin/auth errors before logout controls. Login is top-level GET with returns `/` or `/workspace`; query/fragment/protocol/external targets discarded. BFF independently validates/binds targets to login transaction.

## 3. Proxy and static edge

Default `127.0.0.1:3000`→`127.0.0.1:8090`, external `LASLOG_DEV_BFF_TARGET` only HTTPS origin/loopback HTTP. Nitro removes mount prefix: targets restore `/api/`, `/oauth2/authorization/`, `/login/oauth2/`, `/internal/oidc/`. Real HTTP verifies full path/query/body/Cookie/status/Location/no-store/request-ID, including intermediate `/oauth2/authorization/las-sso`.

Preserve Host/add no forwarded trust; this does not resolve public origin. Static output has no production proxy/server: edge sends API/protocol and exact `/logged-out` to Spring **before** SPA fallback, with `/signed-out` SPA. This corrects the initial W03 callback-routing assumption after inspecting SDK state handling. API failure retains HTTP, never `200.html`; actual HTTPS/edge acceptance pending.

## 4. Evidence and limits

Immutable installation/ESLint/Stylelint/strict typecheck/static generation executed. **22unit+9browser/real-loopback HTTP passed, zero failures/skips**: actual Nitro/built deep links, anonymous versus failure, identity-not-authority/loss removal/logout URL non-evidence,375px/landscape/reduced-motion/large-text/keyboard. Desktop/mobile screenshots inspected.

Version-specific Yarn extensions repair published peer gaps using fixed Vite/TS/Vue/compiler; warning-free install. Windows build warns about upstream file-URL cache-driver externalization; generated static loads without page errors. No runtime Nitro artifact accepted. Fixtures verify UI/transport, not real SSO/backend auth/browser CSRF/remote back-channel; W02 remains separate194 backend/SDK scope. Commands in [frontend README](../front-end/README.md); browser fixtures only tests, isolated13000/18090/18091, build/Chromium prerequisite.

## 5. Remaining inputs

User deferred addresses: local foundation proceeds, loopback candidates are not silently registered. [SSO-05](sso-integration-handoff.md#sso-05-dedicated-development-registration--configuration-after-user-review) needs exact approved origin/callback/post-logout/reachable HTTPS back-channel/independent client-id/external secret setting names/scope-audience-query eligibility/deployed provenance. Test issuer `https://lasso.ruomeng.tech` is input, not runtime default/registration proof.

W04 composes owned chain, packaged staged adapters/bounded worker scheduling, CSRF/error/return and fifteen-minute initiating-session password evidence, then actual SSO/two-browser/login/refresh/current-global logout/back-channel/restart/expiry acceptance. W03 partially delivered (local foundation), registration pending; no capability/grant change.
