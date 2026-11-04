# Workspace UI reorganization

- Date: 2026-11-01. Implemented local frontend/BFF navigation slice.
- [中文](zh-CN/workspace-ui-contract.md). Architecture remains [ADR-0026](adr/0026-use-nuxt-static-spa-with-spring-bff.md).

2026-11-03 follow-up: [gateway endpoints](gateway-endpoints-contract.md) adds gateway registration and explicit business binding to the previously read-only gateway page. Rotation/revocation forms remain outside this page;the UI snapshot below records its original2026-11-01 scope.

## Navigation and page ownership

The visual reference is `front-end/design/官网v2`: pale purple grid, rounded white cards, purple headings/dividers, floating five-entry navigation and a single-column mobile layout. Existing business components and typed API contracts are reused. Dashboard counters, external login providers and unimplemented content domains are not supplied with demonstration data.

| Route | Current purpose |
| --- | --- |
| `/`, `/login` | Public overview and SSO entry |
| `/workspace` | Own identity/entry summary and task links |
| `/me/profile`, `/me/access`, `/me/security` | Own profile; authorization/source explanation; current session, password verification and logout |
| `/onboarding`, `/notifications`, `/setup` | Invitation acceptance; own inbox/reminder preferences; host-confirmed bootstrap/recovery |
| `/servers`, `/servers/<UUID>` | Explicit participant list and selected rules/own applications, renewals, entitlements and appeals |
| `/server-rules` | Original-reference access to own historical records, including no-longer-listed servers |
| `/manage/servers` | Scoped server management, divided into configuration/administrators, review, entitlements/cooldown, bans/appeals and lifecycle |
| `/admin/invitations`, `/admin/members`, `/admin/administrators`, `/admin/visitor-access` | Current platform governance workflows |
| `/admin/audit`, `/admin/operations`, `/admin/gateways` | Audit/retention export; notification/reconciliation/execution summaries; gateway registration list and execution inspection |

Gateway issuance, rotation, revocation and scope-edit forms remain outside the gateway page. Their backend APIs already exist; this slice adds read-only UI only. Projects, works, announcements, polls and attachments remain separate unimplemented business modules.

## Authorization and interaction

`SessionBoundary` distinguishes anonymous identity from dependency failure. `EntryAccess` reads actual entry state and separates unentered, nonadministrator and unknown states. A token's `businessPermissions`, the navigation item, a server tile and frontend middleware never grant authority. Scoped server managers use actual managed-server responses rather than platform-admin visibility. Each backend operation retains its current identity, scope, version, reason, confirmation, password and audit checks.

Opening a page never redeems an invitation, accepts rules, applies for access, marks notifications read or replays a command. Selecting a participant server reads rules only after that exact UUID appears in the current available list. Historical own access remains available by explicit reference. Switching management sections unmounts the previous operation controls and discards their confirmation. Server selection changes discard inspected versions/drafts. After ban or lifecycle submission, execution references remain available separately from the invalidated edit form; `202 / ENFORCEMENT_PENDING` never means the player has disconnected.

## Return paths and browser forms

Frontend `navigation.ts` and backend `BrowserReturnPaths` allow only explicit local pages. Login additionally permits canonical `/servers/<UUID>` and historical `/server-rules`. Password return paths use a fixed set of 17 pages; participant detail/historical rule returns map to `/servers`. Query strings, fragments, credentials, API commands, external URLs and duplicate `returnTo` parameters are rejected or reduced to the frontend safe default. No operation body is transported through reauthentication.

V44 expands only `local_password_reauthentication_return_path_check`. V1–V43 remain intact; existing transaction, login, state digest and timestamps are preserved. A real PostgreSQL upgrade test starts at V43 with an existing BOUND transaction, migrates, compares the entire row and checks accepted/rejected destinations.

Normal HTML uses `strict-origin-when-cross-origin` in both Nuxt meta and the local HTTPS edge. `/minecraft-confirm` keeps `no-referrer`; challenge fragments are consumed into memory and removed from the address. Client-side navigation restores the normal policy. BFF protocol responses keep their own no-referrer policy. Exact Origin and CSRF checks remain enforced, including rejection of literal `Origin: null`.

The local edge routes API/OIDC and `/logged-out` to Spring before SPA fallback. Extensionless participant deep links may load `200.html`; missing assets return404. This is loopback integration tooling, not a production deployment configuration.

## Executed verification

- Compatible Node24.15.0/Yarn4.12.0: ESLint, Stylelint, typecheck and static generation pass; 166 unit tests and all167 Chromium browser/HTTP tests pass. No project retries, timeout increases or worker-default change; final browser command uses external `--workers=2`.
- Browser coverage includes navigation, entry/admin boundaries, dynamic participant selection, immutable confirmations, new-rule consent reset, escaped gateway metadata, unknown reconciliation state, command/execution separation and existing business regressions.
- Desktop1440, mobile375 and landscape812 screenshots were reviewed; large24px text, reduced motion, skip link and keyboard/native controls pass overflow/usability checks. Screenshots are under ignored `front-end/test-results/`.
- Ordinary backend full build:683 tests, zero failures/skips. Focused password custody/return-path tests:15 (included in683). BFF runtime:32; separately selected entry BFF regression:104,zero failures/errors/skips. These use real isolated PostgreSQL and signed fixture OIDC, not a human SSO password.
- Opt-in BFF JAR built with the pinned externally supplied SDK. Local BFF/HTTPS edge restarted; Flyway reports V43→V44 success. Private keys/configuration retained. Existing browser logins need authentication after the BFF restart.
- `node tools/gateway/check-local-workspace.mjs` passes against real HTTPS3443 without intercepted responses: same-origin top-level reauthentication401, local logout303 and global logout401 all carry the exact HTTPS Origin; missing assets404, dynamic SPA fallback, fragment cleanup, no-referrer restoration and null-Origin403 pass. Anonymous401 is expected and proves no authenticated password completion.

Initial full UI run had three reproducible regressions: two fixtures still expected the old dashboard's post-command unmount despite returning unchanged admin authority, and ban execution was hidden outside lifecycle. Fixtures now model an actual post-command authority change and verify the page becomes inaccessible; execution remains separately visible. One dev-page startup timeout did not recur in focused27 and final167 runs. A first full backend command exceeded its runner deadline during container/pool shutdown; a longer runner deadline completed all683 without product/test timeout changes. Existing shutdown connection warnings and Nuxt Windows cache-driver warning remain observations.

## Remaining live acceptance

The user previously reported successful real login. This slice does not claim a fresh human login→SSO password re-entry→return→authenticated logout/back-channel acceptance. That requires the user's credentials at the HTTPS entry. Host-protected first-admin initialization and Minecraft/provider/production acceptance remain under their owning contracts. Nothing here seeds business authority, edits SSO, commits changes or deploys production.
