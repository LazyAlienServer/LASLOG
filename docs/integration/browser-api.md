# Integrate a browser client with LASLOG

[简体中文](../zh-CN/integration/browser-api.md) · [Operate the backend](../operations/runbook.md)

**Who:** Maintainers of the Nuxt SPA or another approved first-party client. **Before you start:** Arrange an authorized HTTPS origin and an isolated configured BFF. A frontend utility, source route, or successful anonymous call does not prove that a page is shipped or that the signed-in user can act.

## Connect the browser

1. Use same-origin credentials. Keep browser navigation and form POSTs on their declared paths; do not send OIDC callbacks to the SPA fallback. A secure host-only browser session is not a service Bearer token. Never handle OAuth secrets in client code.
2. Fetch `GET /api/auth/session`. Anonymous can legitimately return 200; inspect the body. For each unsafe browser JSON request use both the current cookie and masked proof from `GET /api/auth/csrf` under the returned `headerName` (currently `X-CSRF-TOKEN`); `_csrf` is for forms. The browser supplies the exact Origin; do not spoof it. Discard pre-login proof when the login rotates.
3. Use the response contract for the exact method: ordinary JSON business success uses `{requestId,data}`, strong-ETag envelopes omit body `requestId`, and some responses (gateway detail and the three auth bootstrap bodies) are unwrapped. Correlate with `X-Request-Id`. Never put contact details, full source addresses, session credentials, challenge fragments or secrets in logs, URLs or storage.
4. Inspect the resource before a versioned mutation. Preserve opaque cursors, original filters and page size, decimal-string revisions, and the exact strong tag when required. A missing precondition is 428, a stale tag 412, and a stale body-only revision can be 409. Recent password means actual SSO evidence from the initiating LASLOG login, at most 15 minutes from authentication. It does not grant authority. Own connection END has no extra password; platform/scoped END, identity release and gateway credential changes use their declared step-up.
5. Confirm and submit once. On an unknown outcome, use only the owning route’s authorized exact result or advertised `/by-key` lookup with the original key. Do not automatically replay after CSRF, authorization, version or password failures. A new key is a new operation, not a retry; a one-time secret is not replayed. For pending game actions, use [connection status guidance](../gateway/manage-game-connections.md): even an HTTP 200 can remain pending.

**Success:** The configured origin receives allowed responses in their expected shapes, and this caller can inspect only owned or currently authorized state. **If it fails:** Branch on HTTP status and public `error.code`; resolve 401/login, 403/authority or origin/proof, 412/reinspect, 503/dependency separately. Do not parse message text, work around 404 disclosure boundaries, or broaden the caller’s access to make a test pass.

## Handle non-JSON operations

| Kind | What to do |
| --- | --- |
| Seven auth routes (login, OAuth redirect/callback, logged-out, local/global logout and password reauthentication) | Use browser navigation or the declared form, not fetch expecting JSON. |
| Thirteen attachment routes | Upload raw `application/octet-stream`, not multipart/base64 JSON; download only as an authorized client. See [works](../collaboration/publish-works.md), [announcements](../collaboration/publish-announcements.md) and [polls](../collaboration/run-polls.md). Transport is inventory-only. |
| Private profile PNGs | The three avatar transfers are an OpenAPI binary addendum. Upload raw octets, read private PNG, and use the common profile tag for edits. See [profile tasks](../account/profile-and-notifications.md). |
| Audit CSV | Use the one explicit authorized export, which can return JSON errors. Do not cache or turn it into an investigation export. |
| Machine API and internal endpoints | Twenty gateway paths use their own credentials and HTTP long-poll rather than SSE; signed logout and the two health probes are internal/probe transport. See [gateway integration](gateway-api.md) or the [runbook](../operations/runbook.md). |

## Validate and generate TypeScript declarations

From the repository root in an isolated checkout, with Node 22.12+, npm 10+ and Python:

~~~sh
npm --prefix tools/api-contract ci --ignore-scripts --no-audit --no-fund
npm --prefix tools/api-contract run check
npm --prefix tools/api-contract run types -- /path/to/new/laslog-v71.d.ts
~~~

The last path must not already exist. The check verifies source inventory freshness, OpenAPI 3.1 validity, exact eligible operation coverage and type generation, not runtime data, permissions or deployment. The [API workflow](../../.github/workflows/api-contract.yml) runs it for relevant source and contract paths; the repo neither ships declarations nor hosts Swagger UI.

## Related specifications

- [V71 HTTP contracts](../../specs/api/README.md), [OpenAPI](../../specs/api/openapi-v71.json) and [full route inventory](../../specs/api/controller-routes-v71.json)
- [Common browser and machine API conventions](../../specs/api/common-api-contract.md)
- [BFF routes and CSRF](../../specs/web-security/bff-runtime-contract.md#3-routes-and-csrf), [recent-password evidence](../../specs/web-security/password-evidence-contract.md), [profile privacy](../../specs/platform/profile-contract.md), [audit rules](../../specs/platform/retention-audit-export-contract.md)
