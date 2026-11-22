# V71 browser API consumer guide

[简体中文](openapi-v70.zh-CN.md) · [Backend delivery index](README.md) · [OpenAPI 3.1 JSON](openapi-v71.json) · [Full V71 route index](controller-routes-v71.json)

Use static OpenAPI for browser JSON and the profile image addendum; use the source and domain contracts for behavior. `x-source` identifies the implementation and `x-required-properties` feature gates, not grants. V62's index and V63–V70 artifacts and evidence retain their historical scope.

## Frontend consumption

The table lists frontend callers; it does not establish a shipped UI or V71 verification for every operation.

| Current JSON consumer | Utilities (under `front-end/app/utils/`, `.ts` omitted) |
| --- | --- |
| BFF bootstrap and own security | `session`, `csrf`, `recent-password`, `browser-sessions`, `minecraft-identities` |
| Entry, platform authority and recovery | `entry`, `authorization`, `administrators`, `platform-access`, `visitor-assignments`, `profile`, `notifications`, `notification-preferences`, `recovery`, `operations`, `audit-retention` (JSON status only) |
| Server, qualification and bans | `servers`, `server-lifecycle`, `server-rules`, `server-deletion`, `whitelist-applications`, `whitelist-review`, `entitlement-governance`, `entitlement-support`, `extension-cooldown`, `known-principals`, `bans` |
| Project membership and governance | `projects`, `project-history`, `project-invitations`, `project-owners`, `project-roles`, `project-settings` |
| Minecraft and gateway | `minecraft-confirmation`, `minecraft-connections`, `offline-identity-release`, `gateways`, `game-execution` (all scope branches) |

`api.ts` handles same-origin JSON and raw avatar upload with a JSON receipt; `profile.ts` reads private PNGs. Only the profile binary addendum is represented in OpenAPI; login/password forms and audit CSV remain index-only. The authorization explanation catalog did not change in V71 and does not grant browser authority. An older decoder or fixture is not the wire contract.

## Wire rules that affect clients

- Use browser same-origin credentials with the managed `__Host-laslog_session` cookie (Secure, HttpOnly, SameSite=Lax, Path `/`, no Domain). For unsafe JSON methods send **both** the cookie and the masked proof from `GET /api/auth/csrf` under the returned `headerName` (currently `X-CSRF-TOKEN`; `_csrf` is for form submission). The server also requires exactly one configured `Origin` and rejects cross-site fetch metadata. The browser normally supplies `Origin`; do not try to set it in JavaScript. Fetch proof in the same login; proof obtained before login rotation does not authorize a later command. The unauthenticated bootstrap reads are not business permission checks; anonymous session read can return `200` normally.
- Ordinary business JSON wraps `data` with a body `requestId`; strong-ETag business envelopes omit body `requestId`. Use `X-Request-Id` to correlate. Some inspected representations (for example, gateway detail), and the three `/api/auth/*` bootstrap bodies, are unwrapped. Follow each route's documented envelope, nullable fields, headers and statuses. Branch on both HTTP status and the public `error.code`; do not parse message text.
- Keep decimal-string revisions as text. Use an exact strong `If-Match` from the owning inspection where declared. Missing/stale HTTP preconditions are `428`/`412`; a stale body-only revision can be `409`. Preserve the original `Idempotency-Key` only for explicit reconciliation of the same command or an advertised `/by-key` lookup. Scope, purpose, expiry, and current authority are rechecked. A mismatched or expired key is not permission to retry with a different key, and secrets from one-time issuance are not replayable. Protected cursors must be sent unchanged with the original filter and page size.
- Recent password means SSO password evidence in the **same initiating LAS LOG login**, at most 15 minutes from the authentication instant. Another browser login's proof, an ordinary sign-in claim, a status check or an old receipt does not satisfy this check. It does not grant business authority. Own connection END needs no extra password, unlike platform and scoped END; PREMIUM/OFFLINE release, legacy governance and gateway credential changes use their declared step-up. OFFLINE release also requires explicit save-handover acknowledgement; PREMIUM does not.
- Own and platform END and identity releases can return `202` with `X-Game-Execution: ENFORCEMENT_PENDING`; some operations, notably conditional server scoped END, return **200** even when pending. Read the exact operation state/physical evidence. Logical `ENDED`, accepted/queued, `APPLIED`, `NO_ACTION`, `UNCERTAIN` and `PHYSICAL_CLOSED` are not interchangeable. A missed deadline or unavailable owner is not a promise of eventual physical closure by a fixed time. See [own END](../t03-own-minecraft-connection-end-contract.md), [platform END](../t03-platform-connection-end-contract.md), [scoped END](../t03-scoped-connection-end-contract.md), and [network source](../minecraft-network-source-contract.md).
- V70 extends the verified SERVER suppression transaction: pending scoped actions settle as no action, claimed actions as uncertain, and existing terminal facts remain unchanged. Only that root's private links and operation/receipt bodies are erased; actor/key nonreuse and minimal immutable operation facts survive. No scoped native action is issued; existing global command and audit lifecycles are unchanged.
- A scoped source response contains only IPv4 `/24` or IPv6 `/48`, provenance and original age/expiry (up to 90 days). Only the explicitly audited, recent-password platform investigation can disclose a full address, for up to 30 days from original age. Do not store, log, export or put it in a URL. Source does not authorize admission or prove identity, device, or current player location. Source reporting is optional; the isolated DIRECT evidence does not certify production forwarded trust.
- V71 [profiles](../w05-profile-contract.md) use a shared strong ETag for own text, contact and avatar edits. The visitor's other-principal view omits both text keys; presentation never includes QQ. QQ appears only in own profile or explicit audited member-authority contact lookup with originating-login recent password. Never put it in URLs, logs or browser storage. Avatar uploads are raw octet-stream; successful image reads are private PNG.

## Index-only operations and why

Use the [V71 index](controller-routes-v71.json) to distinguish method, path, `channel` and `transport`. The avatar upload and PNG reads are a binary addendum, not JSON. The following existing categories remain outside OpenAPI rather than generic unknown JSON responses:

| Count | Boundary | Owning protocol |
| ---: | --- | --- |
| 7 | Browser login/logout/reauthenticate navigations or forms: `GET /api/auth/login`, `GET /oauth2/authorization/las-sso`, `GET /login/oauth2/code/las-sso`, `GET /logged-out`, `POST /api/auth/logout`, `POST /api/auth/logout/global`, `POST /api/auth/reauthenticate` | [BFF/OIDC and CSRF](../w04-bff-runtime-contract.md#3-routes-and-csrf), [password evidence](../w04-password-evidence-contract.md) |
| 13 | Attachment wire operations: `POST` ordinary and platform intervention `/files` for announcements/polls/works (six); `GET` and `HEAD` ordinary `/files/{file}/content` for all three (six); `POST /api/v1/platform/announcements/{id}/investigations/files/{file}/content` (one) | [Announcement](../announcement-management.md), [poll](../poll-management.md), [work](../work-management.md), [file transports](existing-api-consumer-guide.md#streamfile-and-receipt-exceptions). Uploads accept raw `application/octet-stream`, not multipart or base64 JSON. Metadata reads and JSON-only commands remain typed. |
| 1 | `POST /api/v1/admin/audit/export` returns CSV on success (errors can be JSON) | [Retention and audit export](../w07-retention-audit-export-contract.md) |
| 20 | All machine `/api/v1/gateway/**` operations, including attempt/source reporting, command claim/receipt, native closure, and bounded HTTP long-poll (not SSE) | [Gateway API](../minecraft-gateway-api.md), [execution protocol](../w09-gateway-execution-command-contract.md), [scoped END](../t03-scoped-connection-end-contract.md), [source reporting](../minecraft-network-source-contract.md). Dedicated current service Bearer, not browser cookie or CSRF. |
| 3 | Internal signed OIDC back-channel logout and the two readiness/liveness probes | [BFF/OIDC and CSRF](../w04-bff-runtime-contract.md#3-routes-and-csrf), [operations runbook](operations-runbook.md) |

## Validate or generate local TypeScript declarations

From the integration worktree root, with Node 22.12+ and Python available:

```sh
npm --prefix tools/api-contract ci --ignore-scripts --no-audit --no-fund
npm --prefix tools/api-contract run check
npm --prefix tools/api-contract run types -- /path/to/new/laslog-v71.d.ts
```

The type command expects a new `.d.ts` path rather than overwriting an existing file. The `check` command verifies source index freshness, OpenAPI 3.1 validity, exact positive browser JSON route coverage and TypeScript declaration generation. The [docs-only CI workflow](../../.github/workflows/api-contract.yml) runs that check on relevant changes. This repository does not ship generated declarations, Swagger UI, embedded servers, or public OpenAPI/Swagger endpoints. Type checking does not configure browser transport, validate arbitrary runtime responses, grant authority, or certify runtime deployment.
