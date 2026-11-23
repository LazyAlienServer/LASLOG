# LAS LOG Web — Workspace UI

Nuxt 4 / Vue 3 / TypeScript static SPA (`ssr: false`). Spring is the confidential BFF; OAuth tokens, passwords and client secrets are never stored in the browser. See the [workspace contract](../specs/web-security/workspace-ui-contract.md), [V71 browser API guide](../docs/integration/browser-api.md) and [中文文档](../docs/zh-CN/README.md).

## Run and verify

Use **Node 24.15.0** (verified and recorded in `.node-version`), or another version satisfying `package.json` engines; workstation Node 22.19.0 is too old. Yarn 4.12.0 is pinned through `packageManager`. Ensure Yarn's own process and its children use the selected Node; a launcher tied to an older installation can defeat a temporary PATH switch.

From `front-end/`:

```powershell
corepack yarn install --immutable
corepack yarn dev
corepack yarn lint
corepack yarn test
corepack yarn build
corepack yarn playwright install chromium
corepack yarn test:browser
corepack yarn playwright test --config playwright.minecraft.config.ts --workers=1
```

`dev` binds `127.0.0.1:3000`, proxying to `http://127.0.0.1:8090`. External `LASLOG_DEV_BFF_TARGET` accepts an HTTPS origin or loopback HTTP origin without credentials/path/query. It is development upstream configuration, not the public OIDC origin. Build outputs `.output/public`, with no production Nuxt BFF/proxy. Browser tests need a built artifact and isolated ports13000/18090/18091. Optional `PLAYWRIGHT_CHROMIUM_EXECUTABLE` selects an externally supplied browser; no machine path is committed.

The focused `playwright.minecraft.config.ts` serves the actual generated artifact on18091 using the selected Node process;its five UI contracts intercept API responses explicitly. The separate backend `verifyGatewayBrowserNativeFlow` task uses the same generated page against actual business HTTP/PG and Chromium through its own isolated HTTPS edge;it does not intercept business responses. Build the static artifact before either test.

## Routes and browser state

- `/`: public overview and current session.
- `/login`: session check and top-level `/api/auth/login?returnTo=...`, only after explicit anonymous.
- `/workspace`: own summary and task links; anonymous navigates to login, failures show blocking retry. Identity is separate from membership/permission.
- `/me/profile`, `/me/access`, `/me/security`: personal profile, own access explanation and session/password/logout.
- `/profiles/<UUID>`: known-target, session-private profile presentation; link possession is not authority.
- `/onboarding`, `/notifications`, `/setup`: invitation acceptance, own inbox/preferences and host-confirmed setup/recovery.
- `/servers`, `/servers/<UUID>`: participant list and selected rules/own access workflows.
- `/manage/servers`: scoped configuration, review, entitlements/cooldown, bans/appeals and lifecycle/deletion sections.
- `/admin/*`: platform governance, audit, operations, gateway registration and endpoint binding; actual controls depend on current authority.
- `/server-rules`: participant rules/own initial-renewal applications/entitlements/bans/appeals with explicit submission/withdrawal and immutable outcomes; records never supply gameplay ALLOW.
- `/signed-out`: server recheck; URL arrival alone proves no logout.
- `/logged-out`: BFF global-logout state callback, routed to Spring before SPA fallback.
- `/minecraft-confirm`: reads the challenge into page memory, clears the fragment from browser history, and requires inspection and explicit confirmation in the current browser session.

Pinned SDK unwrapped `{authenticated,user}` has UUID `sub` and mutable `username`; `businessPermissions` is discarded. HTTP401/403/503, HTML, malformed identity/network failure never become synthetic anonymous/login. Concurrent checks merge, reset rejects stale responses; protected navigation/browser return/visibility recheck.

Typed JSON transport uses same-origin/no-store/eight-second/no-redirect/runtime decoding; business envelopes differ from auth. W04-A adds LASLOG-owned GET `/api/auth/csrf` (masked session-bound X-CSRF-TOKEN/_csrf proof), fetched afresh before logout. Local/global logout use top-level POST forms; global requires confirmation, failures send no command, proofs/tokens are not persisted and writes never auto-retry. Fixed SDK has no bootstrap endpoint; this is the application-owned contract, not a guessed SDK feature.

## Proxy and static deployment

Nitro mounted `devProxy` removes the prefix. `config/proxy.ts` restores it in target bases `/api/`, `/oauth2/authorization/`, `/login/oauth2/`, `/internal/oidc/`. Tests verify API/auth/callback/back-channel paths/query/body/cookies/status/Location/request-ID/no-store. Intermediate `/oauth2/authorization/las-sso` must reach BFF too. Dev proxy keeps Host and adds no forwarded trust; W04 defines public origin/trusted edge.

Static deployment sends BFF prefixes and exact `/logged-out` to Spring before SPA fallback; `/signed-out` stays SPA. A dev-only middleware preserves the exact root callback because a mounted Nitro proxy adds an unwanted trailing slash. API/protocol failures never become `200.html`. Review HTTPS/Secure host Cookie/callback/logout/reachable back-channel at the edge; local HTTP UI/transport is not browser authentication acceptance.

Normal pages and the edge use `strict-origin-when-cross-origin` to preserve same-origin top-level form Origin. `/minecraft-confirm` uses `no-referrer` and clears fragment credentials. Extensionless dynamic routes need SPA fallback; missing assets remain404. Login/password destinations follow explicit frontend/backend allowlists, never query/fragment/command continuation. See the current workspace contract for V44 and executed live-edge checks.

The [profile contract](../specs/platform/profile-contract.md) keeps text, image and QQ edits separate in component memory under one strong tag. Another principal's profile never discloses QQ; a visitor's view also omits text. Explicit contact lookup needs the declared member authority, reason, confirmation and initiating-login recent password. Never store contact data or challenges in browser storage. Password return or a version conflict does not replay a command; re-read and explicitly confirm before submitting again.

On Windows, static generation can emit an upstream Nitro file-URL cache driver warning; verify generated pages rather than treating the warning as proof of success or failure. Do not deploy a Nitro runtime as a substitute for the reviewed static edge configuration.
