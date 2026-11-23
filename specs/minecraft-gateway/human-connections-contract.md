# T02 / T14 — Human Minecraft Connection Reads and Grant-Purpose Principal Selection

- Date: 2026-11-05
- Scope: accepted read-only consumer plus real backend SQL/current-authority implementation, V48/catalog `t02-t14-a1`/50. Historical frontend fixtures below are separate from actual PG/HTTP/generated-static acceptance. T03 writes are not included.
- [中文](../zh-CN/minecraft-gateway/human-connections-contract.md)

Current follow-up (2026-11-19): [T03 self-only ending](own-minecraft-connection-end-contract.md) adds a separate explicit own END API under the approved no-extra-password policy. This T02/T14 snapshot and frontend remain read-only; server history is not write authority and no manager ending route is added.

## Actual current backend and generated-static acceptance

V48/catalog `t02-t14-a1`/50 standard build exited0/925.11s:715 normal+105 SDK+176 BFF+12 host+1 actual startup=1009 tests,zero failure/error/skip,22 actionable9executed/13UP-TO-DATE. Owning real-PG8 covers150-row keyset,stored historical ownership,retained server association,role loss/expiry,archived read/ACTIVE picker,logical90d and terminal-name minimization. Existing CAS concurrency fixture now freezes one inspected version before both contenders start, preserving one-winner semantics without changing multiple-source grant policy.

Explicit real `verifyHumanBrowserFlow` modeT02_T14 on static SHA256709724ba8a7d36e697c0f726fccd2e2b27d7c82e4bb704afa3d0c356875a2184 exited0/59.20s,1JUnit/0failure/error/skip,22 driver checks22unique/42actual requests and no business writes. Real BFF/PostgreSQL/HTTPS/static UI proves own/scoped/foreign boundaries,physical UNKNOWN/CLOSED separation,protected continuation/tamper/wrong-purpose,grant-purpose selection with no automatic request then explicit target GET and current role loss. Identity/native facts are test-only seeded; real SSO/native online/physical effects are not asserted. First driver failure measured a preceding picker response as selection activity; waiting for the visible selection control fixes only the test synchronization, no product/timeout change. Exact safe reports/source hashes/cleanup are at AI-WORKSPACES/frontend-t02-t14-actual-evidence; backend full reports/commands at backend-t02-t14-evidence. T03/T17 production is not included.


## Concrete consumers

`/me/access` adds `MinecraftConnectionPanel` for current caller's own confirmed connection records. `ServerManagementPanel` adds a selected-server connection-history section, including archived-server management history when current backend authority permits it. No global subject/gateway lookup is exposed. `KnownPrincipalPicker` is consumed only by the selected ACTIVE server's direct-GRANT branch in `EntitlementGovernancePanel`. It reads purpose-scoped local principals; selection fills immutable principalId and clears old target/detail/consent, including same-ID reselection. Existing explicit target inspection and submit authority checks remain mandatory; selection/pagination never grants or automatically inspects a target.

No T01/T16 dedicated functionality file is changed. Shared README and fixture dispatch only append these slices. T16's existing opaque cursor/time helper is reused without creating a pagination framework.

## Exact read API

All success bodies use the existing envelope; all reads are no-store:

| Route | Projection |
| --- | --- |
| `GET /api/v1/me/minecraft/connections?limit=20&cursor=...` | Own confirmed-attributed retained rows, `{items,nextCursor}` |
| `GET /api/v1/me/minecraft/connections/{connectionId}` | One own row under the same current predicate |
| `GET /api/v1/servers/{serverId}/connections?limit=20&cursor=...` | Selected-server rows associated by retained actual ALLOW history, not gateway scope/endpoint binding |
| `GET /api/v1/servers/{serverId}/connections/{connectionId}` | Same selected-server predicate/detail |
| `GET /api/v1/servers/{serverId}/entitlements/targets?limit=20&cursor=...` | Actual grant-management-purpose local `{principalId,displayName}` picker page |

Connection row allowlist: `connectionId`, `mode` PREMIUM/OFFLINE, `minecraftUuid`, `exactName` ASCII1–16 Minecraft name, `state` IDENTITY_CONFIRMED/ENDED, decimal-string `stateVersion`, UTC `createdAt`, `confirmedAt`, `expiresAt`, nullable `endedAt`, `physicalState` UNKNOWN/PHYSICAL_CLOSED, nullable `physicalClosedAt`. Scoped rows additionally echo exact selected `serverId` and `lastAllowedAt`. Dynamic detail/status is not given a fake strong ETag or treated as a write precondition.

`createdAt`/`expiresAt` are non-null with expiresAt>createdAt; this slice requires non-null confirmedAt. ENDED has endedAt, IDENTITY_CONFIRMED has null endedAt. `expiresAt` is labelled the original pending-confirmation deadline, **not gameplay lifetime**. Physical UNKNOWN requires null physicalClosedAt, PHYSICAL_CLOSED requires timestamp; no inference that closure must coincide with a particular stored state. A retained record, ENDED, stateVersion or lastAllowedAt never proves online/offline, arrival or current target. The UI explicitly calls lastAllowedAt “latest retained admission allow”, not “last seen”. No accepted physical evidence means UNKNOWN.

Self attribution uses the connection's recorded confirmed principal, not a current same-UUID binding. Scoped association uses actual retained ALLOW rows for this server, not another server's history or gateway scope. The established private-retention owner remains native ended_at+90 days; no new human history policy or concurrency cap. The frontend only renders authorized returned records and cannot independently prove backend predicates/retention.

The picker exposes only principalId and nullable canonical local displayName (existing profile normalization, at most64 Unicode code points, trimmed single-line/no controls). It has no SSO username/issuer/subject/bio/MC UUID/account/session/permission enrichment. Null names display the UUID, HTML-looking names remain escaped text. It includes eligible known local candidates under the existing grant-management authority, not merely principals already holding entitlement; actual target eligibility is still determined by separate owner inspection. No arbitrary cross-SSO search/filter capability is introduced.

## Shared continuation and errors

Limit default20/range1–100, frontend fixed20. Connections sort createdAt DESC/connectionId DESC; picker principalId ASC. Backend filters authorization/retention before keyset limit+1 and signs/protects the cursor using the same T16/T02/T14 mechanism. Cursor binds purpose/endpoint/caller/current login/scope/filter/order/limit/process/time generation and original five-minute absolute deadline, not extended by continuation; not a snapshot or authority. Public cursor is1–2048 ASCII `[A-Za-z0-9_-]`, never decoded by frontend. Next replaces the page; explicit first-page read restarts. No totalCount, page numbers or silent recent100-as-complete claim.

Cursor malformed/tampered/wrong context/expired400 INVALID_REQUEST; invalid limit422 VALIDATION_FAILED;401 auth expired;403 caller restriction; absent/unreadable server or cross-owner/server detail404 RESOURCE_NOT_FOUND; unknown dependencies503 existing state-unavailable codes. The UI clears list/detail and prior target inspection on read refusal, distinguishes unknown from empty, and never automatically restarts or POSTs. Changing page/server/section or session state drops old selection; generation checks discard late old-scope replies.

## Backend owning predicates and release

Actual query joins the exact native tombstone and independent physical-closure ledger. It requires stored principal_id and confirmed_at with IDENTITY_CONFIRMED/ENDED; logical visibility ends when native ended_at+90days<=now, before cleanup. The private cutoff is carried only internally to the final shared-time reservation; it is not serialized. Self filters stored confirmed principal, never a later same-UUID link owner. Scoped filters EXISTS retained actual ALLOW for the selected server and aggregates only that server's issued_at; permanent operation keys/gateway scopes/endpoints do not supply disclosure association. No native/gateway/owner identifier is serialized, and closure ledger evidence is independent of record END.

Every page/detail reuses current SSO→login/epoch→platform/profile→actual ServerAuthority owner and final checks. New server.session.read is implemented SCOPED_ASSIGNMENT/SERVER/SERVER_ADMIN and resolves through inspect semantics (including archived current-manager history); its resource owner is available to explanation, not merely an authenticated BFF matcher. Role expiry is a final deadline; role loss rejects old continuation. Picker resolves the existing GRANT purpose on an ACTIVE server; same-issuer profile JOIN provides local known targets, terminal names are null and selecting a candidate grants nothing.

ProtectedCursor is the existing T16 implementation, not a second framework; exact purpose/caller/login/server-or-self/filter/order/limit/process/time-generation AAD is confidential authenticated and continuation retains original300s expiry. limit+1 follows filtered SQL and stable tuple ordering. All five routes are GET-only, standard requestId/no-store/noETag; strict duplicate/unknown query and malformed cursor400, valid numeric limit outside1–100422. V48 only indexes confirmed-owner keyset, retained-server-ALLOW association and same-issuer principal order; no data or prior migration is rewritten.

Real PostgreSQL tests exercise150 rows as100+50 with no duplicate IDs/real continuation, caller/purpose mismatch, crosssubject/server ownership, ENDED+UNKNOWN versus independent PHYSICAL_CLOSED, archived read versus ACTIVE-only picker, role loss, logical90day boundary before physical row cleanup, and release/reclaim of a UUID without historical owner transfer. The catalog50 strict frontend decoder/fixtures are clean-cut over without alias; fresh201unit/lint/static24routes at SHA256709724ba8a7d36e697c0f726fccd2e2b27d7c82e4bb704afa3d0c356875a2184 precede actual driver acceptance.


## Privacy and non-goals

The typed decoders retain only allowlisted human fields. No device/IP/raw or masked source, native handle, challenge/token/URL, credential, cookie/SSO sid, gateway identifier/address, route/window/operation IDs, private owner identity, SSO profile or cross-server enrichment enters DOM/storage/navigation. Own and scope are separate routes, not client authority claims. Backend must integrate actual `session.self.manage` and `server.session.read` catalog/source/current owner checks before exposure; navigation is not permission.

This slice is pure GET: **no disconnect/end/unlink/ban/whitelist/SSO command** and no recent-password requirement added to reads. T03 must separately freeze exact physical impact/password/reason/version/idempotency/receipts before a write UI is implemented. Historical association with serverB must not be used to terminate unrelated healthy serverA.

## Frontend evidence and remaining backend work

Pinned Node24.15.0/Yarn4.12.0: **191 units** (186 retained prior suite +5 new decoder boundary cases), lint/Stylelint/typecheck and24-route static generation pass. **41 affected browser tests** pass:12 connection/picker cases plus29 existing entitlement/server/workspace cases, zero final failure/error/skip/retry. New cases cover ENDED+UNKNOWN, unsafe machine extras removed, pending deadline wording, scope-swapped detail,404/403 and503, explicit successful continuation, tampered cursor/no auto restart, late server switch, archived history, selection/reselection clearing consent with no auto inspect/grant, nullable/escaped names, picker role loss and375px/large-text/reduced-motion/keyboard/landscape.

Generated `/me/access` and `/manage/servers` were exercised through actual isolated HTTP/static fixtures without browser API interception. The smoke reads self/detail/scoped history and purpose picker, then invokes only the existing explicit target GET; **all observed business requests are GET**, no page errors. Mobile/static screenshots were observed. Initial missing-utility red suites remain evidence; no real backend/cursor signing/cross-subject SQL or native claim is made by frontend fixtures. Backend owner appends actual API/PG/current-authority/cursor/retention evidence after implementation; shared status/matrix/catalog/migrations are coordinated there. Known Windows Nitro cache-driver externalization warning remains unchanged.
