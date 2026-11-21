# Identity and Minecraft Access

2026-11-19/V64: [PREMIUM exact-owner unlink](t17-premium-identity-release-contract.md) releases only the inspected link generation with current originating-login900s password and one confirmation; no OFFLINE save-handover item. Only exact attached owners are queued for END; unbound same-UUID pending connections are not disconnected. Pre-release attempt proof cannot attach to a new owner through late registration or old challenge; a new authenticated attempt/fresh challenge is required. Release leaves legacy routes, roles/entitlements/bans/saves and SSO unchanged. Existing OFFLINE contract remains independent.

[W09-H](w09-native-closure-recovery-contract.md)/ADR-0037 defines LASLOG outage availability:keep previously admitted established gameplay,refuse new entry and transfers requiring current authority,retain pending restrictions until communication/execution resumes. Restart/absent owner/business-END reason is never physical evidence;only durably captured exact close can be replayed. Recovery cannot confirm a replacement connection or reuse the old browser confirmation. V43/47,no token permission changes.

[W09-F](w09-gateway-execution-command-contract.md)/ADR-0036 delivers exact connection/native/target reductions through durable commands,monotonic admission versions,owner fences and physical receipts. Link/SSO/suspension connection endings queue global END;target reductions preserve independent support/unrelated healthy targets. No identity-token authority,Join Pass or new principal. Tested held old ALLOW/active termination/lost ACK pass;undelivered work stays pending,production freshness/restart/provider acceptance is separate.

[W09-E](w09-positive-paper-transfer-contract.md) verifies isolated confirmed OFFLINE→real ALLOW→native/Limbo→Paper/client arrival with exact UUID,not live official/SSO or broad production-provider acceptance. Source reduction after issuance still permits a timely old reply to arrive without an execution fence;R11 remains open despite backend replay refusal.

[W09-D](w09-direct-minecraft-admission-contract.md)/ADR-0035 supersedes the C-era pass/session-readiness split:confirmed OFFLINE connections are the server-managed session and directly request current target admission,no independent ticket. V40/ordinary658/selected BFF93/plugin80 and real browser-native6/68 direct DENY pass. Physical positive arrival/commit and production lifecycle enforcement remain separate.

Implementation update (2026-10-28): [W09-C §4](w09-minecraft-browser-confirmation-contract.md#4-real-native--browser--confirmed-state-loop--2026-10-28) now verifies the isolated actual native/Limbo → generated browser → real BFF/PG confirmation loop in6 scenarios/64 named checks. Current SSO/link/route guards remain, and OFFLINE still requires its owner on every new connection. Plugin78 and frontend157unit/5 browser pass; prior backend636/BFF93 are dated evidence. Offline session/pass, per-target admission/positive transfer and full live-account/provider acceptance remain next.

## Responsibility Boundary

- SSO owns registration, credentials, password authentication, sessions at SSO and authoritative global account lifecycle. LASLOG V1 does not require MFA; existing step-up gates require recent SSO password-authentication evidence as decided in [ADR-0023](adr/0023-use-password-reauthentication-without-mfa-in-v1.md).
- LAS LOG identifies a person by SSO `(issuer, sub)` and owns the LAS LOG profile, platform relationship, business roles, Minecraft identity links, whitelist entitlements, bans, and access decisions.
- SSO tokens prove identity only. LAS LOG never treats token roles, permissions, Minecraft UUIDs, QQ identifiers, project data, whitelist state, or bans as business authority.
- LAS LOG does not read or write the SSO database. Integration uses supported OIDC and controlled service APIs.

## LAS LOG Session Boundary

W05-A enabled onboarding now binds callback/current protected browser routes to the service-access epoch and rechecks exact observation/login/domain state for basic entry/invitations. Current271/237PG/front30+22. Confirmed denial ends the affected browser; query failure blocks503 without synthetic denial, no game termination. Issuer-wide recovery/periodic propagation and actualSSO remain separate; [contract](w05-entry-invitation-contract.md).

B2026-10-12 login/forcedpwd900s/refresh-negative/end-sid-restart243/211PG/frontend27+17, no profile-role-game/epoch authority. ActualSSO/client/TLS/eligibility/owning-command pending,[contract](w04-password-evidence-contract.md), W02 historical.

- The LAS LOG backend acts as its own confidential relying party and establishes its own host-scoped secure session after SSO authentication.
- Initial single-instance business-process restart ends old local browser login and step-up evidence under ADR-0024; a new top-level SSO flow establishes a new local session. SSO's own session persistence and Minecraft outage policy are separate; no authority changes from browser re-login.
- Browser code does not store reusable SSO or LAS LOG bearer tokens in local storage.
- LAS LOG self-service may display and end LAS LOG sessions and Minecraft connections, but it does not manage SSO sessions.
- Back-channel logout ends relevant relying-party sessions but does not replace authoritative account-state synchronization.
- Existing step-up operations may reuse verified recent SSO password authentication within 15 minutes in the current session. Independent browser or login sessions of the same principal do not share that window; token refresh does not restart it. Evidence delivery and invalidation remain D1 integration work under ADR-0023.

Implementation boundary (2026-10-09): [W02-A/B](w02-security-state-contract.md) supplies internal generation-bound session metadata, encrypted custody, atomic revocation intent, committed refresh intent/CAS and result receipts; the current backend has 88 tests with zero skips. It does not authenticate a browser, grant self-service, populate password evidence or enforce game disconnection. SDK/HttpSession lifecycle, replay/worker and real OIDC acceptance remain pending. On 2026-10-11 the user accepted bounded lost-result remote residue and deferred historical RT compensation; local login refusal still applies.

## Minecraft Identity Separation and Legacy Cutover

- A Minecraft identity is identified by its mode and UUID: `(PREMIUM, verified premium UUID)` or `(OFFLINE, standard name-derived offline UUID)`. A premium and an offline player named `Steve` are separate identities; matching names never establish shared ownership.
- Each identity is bound independently and may belong to the same or different LAS LOG principals. Binding one does not claim the other. Whitelist entitlements and account-level restrictions still belong to the LAS LOG principal, not the display name or a merged game identity.
- V1 does not migrate legacy LimboAuth identities into LAS LOG: local registrations, credentials, remembered login sessions, and legacy UUID remapping do not establish new binding ownership or authentication. Each identity entering the new system completes the applicable first-binding flow; an existing local registration reserves nothing in LAS LOG.
- Premium connections retain their officially verified UUID, and offline connections retain their standard exact-name-derived UUID. Do not rewrite one to the other's UUID to preserve a same-name character or silently convert an existing offline link into a premium link.
- No game saves are copied, merged, or reassigned between these identities as part of cutover. This is not a clean-slate or deletion instruction: existing backend data under the same actual UUID may still be loaded, including by a newly confirmed binding owner. Erasing or isolating existing saves requires a separate explicit decision; the already confirmed unlink/rebinding save-handover policy remains unchanged.
- Identity separation does not promise simultaneous same-name connections. [ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md) selects a UUID-aware path when the client supplies that field. Only connections without it use the one-current-name-route compatibility flow in [ADR-0020](adr/0020-use-one-authentication-route-per-name.md). Neither branch merges identity ownership or saves.

## V1 UUID-First Authentication Routing

- Inspect the actual login-start client UUID before consulting a name route. Its presence is a routing hint, not proof of ownership. Vanilla 1.18.2 has no such field; backend version alone cannot determine availability. Protocol-translator provenance and actual deployed API behavior require verification.
- When the UUID is present, resolve the official name profile through a valid official-profile cache or lookup. A matching UUID requires official session authentication; a differing UUID or a definitively absent profile selects offline mode. Compare UUID values, not formatting or UUID version numbers. Unavailable lookup without a usable result returns a retryable error, not a fallback to name routing.
- A name route or five-minute window never overrides this branch. A premium client with the correct UUID can therefore request official authentication even when the compatibility route is OFFLINE. An unequal UUID can select the separate offline identity despite a PREMIUM compatibility route. This is not an exception to bans, account state, ownership, or server qualification.
- Official authentication must still succeed and supply the expected premium UUID; disagreement with the routing evidence rejects the attempt and requires refreshed evidence. Offline mode always computes the standard UUID from the exact name, ignoring the declaration as a final identity value. Unbound identities require browser binding, and every offline connection requires current-owner browser confirmation.
- A failed UUID-selected premium authentication ends that attempt without creating or entering the compatibility retry window. Malformed required UUID fields are rejected rather than treated as omitted. Only an actually missing field uses the compatibility branch below.
- Proposed state isolation: UUID-aware binding and admission do not consult a contrary compatibility route as a restriction and do not create or overwrite its route/window state. Persist the server-selected branch on attempts, connections, and challenges. If the same linked identity later connects without a UUID and no compatibility route exists, its current owner confirms in the browser to establish that route. This write-policy proposal is detailed in ADR-0021 and the gateway contract.

## V1 Name-Based Compatibility Routing (No Client UUID)

- Name-route records, route caches, and five-minute offline retry windows share a case-insensitive key produced by lowercasing the presented name with `Locale.ROOT` (or its locale-independent equivalent). `Steve` and `steve` therefore share one route and one retry window. An administrator's route change affects subsequent connections using every case variant; changing case cannot bypass an established premium route.
- This normalization applies only to routing. Preserve the exact presented name when computing an offline UUID; case variants remain independently bound Minecraft identities with separate saves. A shared route grants no ownership of another case variant.

- This branch supports vanilla 1.18.2 and other connections actually omitting the UUID; it requires no client mod. Its route/window restrictions apply only to this branch, not UUID-aware connections.
- Follow the sequence: valid route cache, current LAS LOG name-route record, then official name-profile lookup when no record exists. A known official profile selects an official authentication attempt; a confirmed absent profile selects offline authentication. Lookup errors, timeouts, and rate limits without usable state produce a retryable unavailable response rather than an absent-profile result.
- A route record selects a handshake only. It is not an identity link, ownership claim, whitelist entitlement, or proof of authentication. Do not import legacy LimboAuth password records to establish it. Cache entries must reflect current route records rather than override them.
- A premium route requires successful official session authentication and retains the resulting premium UUID. An offline route uses the gateway-computed standard exact-name offline UUID and requires browser confirmation by the current binding owner on every new connection.
- For no-UUID clients, V1 does not promise automatic same-name premium/offline coexistence. The mode not currently selected requires another name or administrator handling of the compatibility route. Such handling never transfers links, authority, or saves, and does not authenticate an existing connection retroactively. UUID-aware connections follow their own selection above.
- Administration of an established compatibility route is limited to Platform Administrators, with reason, explanation of impact, and audit. Users may request action but cannot execute it; scoped administrators and gateway service principals have no human governance authority. Existing identity links remain independent. Reset versus explicit mode change, request workflow, and conflicting-owner handling remain under discussion. This administration is not a global mode restriction on UUID-aware connections.
- An established premium route never automatically downgrades after failure. For a name without a route whose first premium attempt fails to complete, V1 permits a five-minute, name-keyed offline retry window. It is not bound to a proven client or person: another same-name connection may also take the offline path during that window. This shared-routing consequence is accepted; neither IP nor an unverified client UUID proves that a reconnect is the original client.
- The window allows only an offline attempt. The browser page must explicitly identify the attempt as OFFLINE and require affirmative confirmation; it must not bind automatically. Existing identity ownership, platform onboarding, browser authentication, and target-server admission checks still apply. No premium identity or data is granted by the window.
- If no binding completes before the window expires, subsequent connections resume ordinary route selection. Successful first binding establishes the authoritative route, immediately invalidates the temporary window, and takes precedence over cached retry state. Disconnects alone never establish a permanent route. Exact failure detection, retrigger rules, and enforcement across gateways remain implementation-design items; profile-query errors remain distinct from absent profiles.
- For a name without a LAS LOG route, a confirmed absent official profile selects the offline attempt, while a confirmed official profile selects the premium attempt. If the first premium attempt fails, a bounded retry may allow the same name to try the offline route. This retry is temporary and does not itself create a route record.
- In this compatibility branch, the first successful LAS LOG browser-confirmed binding establishes the name's route as `PREMIUM` or `OFFLINE`. For an already linked identity, the proposed extension requires confirmation by its current owner, without unlinking/rebinding, before establishing a missing route. Disconnect, timeout, or incomplete confirmation establishes nothing. Once established, the route is administered only through the Platform Administrator process above.
- If offline binding wins after a premium lookup in this branch, it grants no premium identity or data. A later same-name premium connection without a UUID needs administrator handling of the compatibility route. A UUID-aware connection does not: it follows official-profile comparison and must then pass official authentication and its own binding/access checks.
- This adopts a routing design, not a decision to deploy or fork LimboAuth. The single Velocity entry remains required; the later waiting-backend decision supports configured Paper or virtual Limbo as specified below. Cache lifetimes, record creation/change/removal, and runtime verification require implementation contracts.

## Premium Minecraft Identity Binding

- Velocity performs official Minecraft session authentication for a premium connection. A username/profile lookup, a skin, or a client-supplied UUID does not establish ownership; only a successfully authenticated connection supplies a verified premium UUID.
- LAS LOG accepts that authentication result only from an authenticated, authorized gateway service principal. Browsers cannot select a trusted login mode or supply their own verified UUID.
- Authentication failure or an unavailable authentication service never grants the premium UUID's existing identity link or authority. If an attempt proceeds through an offline-mode flow on the same gateway entry, it requires its own LAS LOG authentication and cannot inherit premium identity.
- The game gateway uses the verified premium UUID to request a short-lived Minecraft Binding Challenge from LAS LOG.
- The gateway sends the resulting marked link to that active player connection.
- The player opens the link, authenticates through SSO, and confirms binding in LAS LOG.
- LAS LOG binds the UUID to the authenticated authorization principal only after validating the challenge, its server and connection context, expiration, and single-use state.
- Later premium logins are evaluated from the presented server and UUID against the current LAS LOG identity link and server-access state.
- Rebinding requires unlinking the UUID and completing a new challenge while authenticated as the new LAS LOG principal. Username is never the identity key.

## V1 Minecraft Login and Waiting Environment

- V1 exposes one player-facing connection address shared by premium and offline players. Every player connection enters Velocity (VC) first; both the Paper login server and gameplay servers are backends behind VC. Separate premium/offline addresses or ports and direct player access to Paper are not V1 alternatives.
- Waiting is configurable: use the registered, restricted Paper login server when one is configured; otherwise use a LimboAPI virtual waiting environment inside the proxy. This supersedes the earlier mandatory-Paper topology. Both adapters use the same connection-bound browser confirmation and gameplay-admission rules. An invalid/unavailable configured Paper server is not an absent configuration and must not silently admit the player to gameplay.
- Official Minecraft session authentication occurs during the gateway handshake before the browser waiting phase. Neither Paper nor virtual Limbo can retroactively establish premium authentication for an offline connection. A virtual world is not a registered backend server and needs its own waiting adapter.
- A verified premium connection with an existing identity link and a current target-server allow decision may enter gameplay directly when its selected routing branch is satisfied. Under [ADR-0034](adr/0034-isolate-minecraft-binding-route-writes-by-login-branch.md), a no-UUID connection with no route first requires owner browser confirmation to establish it. Unbound premium connections and new offline connections enter the restricted login server for a clickable chat link.
- The gateway initiates the LAS LOG challenge and sends its link while the connection remains active. The flow does not rely on a clickable disconnect message.
- Browser confirmation establishes an available premium or offline identity link, or verifies the existing offline binding owner for this connection. Before transferring the still-connected player, Velocity obtains a fresh LAS LOG access decision for the target server; confirmation alone does not grant entry.
- Players without target-server qualification may remain in the login server to see a minimal explanation and the applicable application entry point. Existing account restrictions and platform invitation requirements still apply.
- A binding or offline-authentication link is not a platform invitation. A player with no LAS LOG profile must separately complete invitation-only onboarding before confirming the challenge.
- The gateway checks every path into a gameplay server, including commands, portals, plugin-requested transfers, and fallback routing. The login server exposes only the restricted waiting and authentication functions; presence there grants no ordinary platform or server-content access.
- Backend login and gameplay servers accept connections only from authorized proxies and use authenticated player-information forwarding where supported by the selected server stack.
- Disconnecting invalidates that connection's pending challenges and admission authority. A reconnect starts a new connection and cannot reuse the old confirmation or decisions.

## Offline Minecraft Access

- V1 preserves the standard offline UUID calculated by the server/proxy from the exact username: `UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(UTF_8))`. It does not replace this with a UUID derived from the LAS LOG account. Changing the name, including its case, changes this calculation's input; an existing link is not silently renamed or transferred.
- First use of an unbound offline identity requires an active gateway challenge and explicit browser confirmation by an onboarded LAS LOG principal. Successful confirmation establishes a persistent Offline Minecraft Identity Link owned by that principal; merely connecting or receiving a link reserves nothing.
- An offline UUID has at most one active owner across LAS LOG's managed servers. Concurrent first-binding attempts are atomic: only one principal can claim it, and another principal cannot overwrite that link. Retrying an already completed confirmation does not create another owner.
- Every new offline gateway connection requires browser confirmation by the currently bound principal, even when the UUID is already linked. Being bound or possessing a whitelist alone never skips this confirmation. Another LAS LOG principal is denied even if they have their own target-server entitlement; the response does not reveal the owner's private account details.
- Under [ADR-0035](adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md), the confirmed connection is the server-managed offline session. The gateway directly requests the actual target's current admission, without a separate Join Pass. Initial binding/confirmation grants no entitlement or target permission.
- Every target-server decision rechecks that the same identity link is still current and owned by the confirming principal. Unlinking and relinking cannot make old challenges, decisions, or sessions valid again, even when the new owner is the former owner.
- Every target-server admission receives a fresh authoritative decision. Moving between backend servers does not reuse a decision for another server.
- The authenticated offline access session survives backend-server changes within the same gateway connection. Changing servers therefore does not itself require another browser confirmation; reconnecting does.
- One principal may own multiple offline identity links and authorize multiple concurrent offline connections. Each connection is independently identified, authorized, recorded, and terminable; this does not promise that one Minecraft UUID can occupy multiple simultaneous backend player slots.
- IP address and random browser-session signals may support anomaly detection but never prove device identity or silently become authorization rules.

## Offline Names and Case Variants

- For a connection established in offline mode, binding lookup uses its actual `(OFFLINE, UUID)` identity. A different name or case that produces a different UUID is a separate Minecraft identity; LAS LOG does not reserve all case variants of a name for one owner or require the spelling of another linked identity.
- For example, `Steve` and `steve` produce different offline UUIDs and may be bound independently to the same or different LAS LOG principals. If the presented UUID is unbound, the user completes the first-binding browser flow without releasing the other UUID. If it is already bound, only that UUID's current owner may confirm the connection.
- A new Minecraft identity does not require a new LAS LOG account and does not bypass invitation-only platform onboarding. No prior binding or game saves migrate based on a similar name. Admission continues to use the authenticating LAS LOG principal's current whitelist, restrictions, and account state.
- Independent bindings do not guarantee simultaneous connections: the current Velocity connection registry compares online names case-insensitively when existing-player kicking is disabled. Such a connection conflict must not be interpreted as ownership of the other UUID; an affected player may need to wait until the conflicting connection ends before reaching the login server.

## Offline Identity Unlink and Rebinding

Implementation (2026-11-05/V49): the [OFFLINE-only exact-owner contract](t17-offline-identity-release-contract.md) now supplies actual own inspection, initiating-login recent-password/two-acknowledgement release, immutable operation outcome, durable exact-owner execution and explicit physical status. Local PG/browser/fixed-P native evidence includes new real challenge/new owner generation and rejection of the old release/physical callback against that claimant. Release invalidates authority transactionally; disconnection is asynchronous and remains pending/UNKNOWN until accepted physical evidence. No save file is read, erased or transferred by this operation. PREMIUM unlink and legacy route administration remain separate unimplemented policy work.

- While an offline identity is bound, another principal cannot claim it, and expiry or removal of server qualification does not release it. Ordinary release is performed by the current owner through the existing step-up-authenticated self-service unlink flow.
- Unlinking immediately invalidates outstanding challenges, admission authority and active offline access sessions, and atomically queues exact-owner disconnection. Physical effect remains pending/UNKNOWN until accepted closure evidence; no unbounded outage is reported as closed. A new owner completes a new active-connection challenge/browser confirmation and cannot inherit former entitlements, bans, roles or authorization.
- Existing SSO lifecycle rules continue to apply: deactivation and deletion-pending preserve the link while denying access; permanent account deletion removes the principal's active identity links. Applying the permanent-deletion observation also invalidates affected challenges, admission authority, and sessions; none can be reused by a later binding owner.
- Both voluntary unlinking and automatic release after permanent SSO account deletion release the offline character for another principal to claim and retain its existing backend UUID and gameplay data. A later owner may take over the retained inventory, ender chest, progress, and character data keyed by that UUID. V1 does not automatically clear, isolate, or migrate these saves in either case, and permanent SSO deletion introduces no additional character hold or administrator-release step.
- Before voluntary unlinking, the page identifies the offline character and explicitly warns that another user can bind it and obtain its existing game data. The current owner must acknowledge that consequence as well as complete the existing step-up authentication; LAS LOG records the acknowledgement with the unlink audit.
- LAS LOG's existing non-blocking account-deletion impact view explains that permanent SSO deletion releases offline identities without deleting their game saves and that a later binding owner may receive those saves. An unavailable notice does not block SSO deletion, and automatic release does not require the deleted user to complete the voluntary-unlink confirmation flow.
- This character handover transfers no LAS LOG account, platform or administrative roles, whitelist entitlement, or account-scoped ban. The new owner must authenticate and independently satisfy the target server's current admission rules.
- Any desired save reset is a separate action under the server's own management process, not a side effect of LAS LOG unlinking or permanent SSO account deletion. Retaining backend offline-character saves does not retain the deleted LAS LOG account profile or personal works; their existing deletion rules still apply.
- This replaces the earlier temporary-pass-only offline model; see [ADR-0019](adr/0019-bind-offline-identities-and-authenticate-every-connection.md).

## Minecraft Access Decision

For a normal admitted connection, LAS LOG evaluates current identity and account state, target managed server, effective whitelist entitlement, applicable server ban, visitor support assignment where required, and other active restrictions. The gateway receives a short-lived decision and reason suitable for enforcement but never receives broader user or authorization data than needed.

For a Platform Visitor, an effective `server.access.qualify` assignment is a prerequisite for applying for or retaining a whitelist entitlement. It is not itself an entitlement and does not permit entry. The effective entry condition remains:

```text
verified linked premium identity or offline session confirmed by its current binding owner
+ SSO and LAS LOG access allowed
+ effective server qualification
+ no applicable server ban
+ visitor support assignment when the principal is a visitor
= allow
```

## Gateway Service Principals

- [ADR-0038](adr/0038-discover-gateway-endpoints-and-bind-business-servers.md)/[endpoint contract](gateway-endpoints-contract.md): Velocity reports owned name/address/port endpoints;platform administrators bind these to existing business servers. Scope derives from bindings,while every player still requires current identity/whitelist/ban/target checks. Discovery is not admission;renaming never transfers business history automatically.

- [W09-B](w09-login-attempt-connection-contract.md) now implements gateway-owned attempts/native evidence/pending connection registration/read/end with actual server-issued IDs. Physical-handle tombstones fence observed close-before-create and lost-registration replies;pending registration remains BIND_IDENTITY/AWAITING_CONFIRMATION and grants no link,offline session or target. The native integration uses the real backend but synthetic direct clients/profile fixture;actual browser binding/admission follows.
- [ADR-0033](adr/0033-use-laslog-managed-single-gateway-credentials.md)/[W09-A](w09-gateway-service-credentials-contract.md) implements LASLOG-issued per-gateway random Bearer credentials with only a separate keyed verification digest stored. Rotation atomically replaces the only credential;revocation is terminal. Platform-only management mutations require initiating-login recent password/reason/confirmation/version;service authentication never supplies human authority or player admission. The first real service endpoint reports its own current identity/scopes;game attempts/connections/binding/admission remain subsequent work.
- Every gateway authenticates through a dedicated non-human Service Principal limited to its managed server.
- Gateway capabilities are limited to creating binding challenges, requesting access decisions, reporting connection lifecycle and permitted source signals, and executing disconnect instructions for connections owned by that gateway.
- Gateway credentials are never shared with human accounts, browser clients, or another integration.
- Platform Administration creates managed servers, appoints Server Administrators, and rotates gateway credentials. Server Administrators cannot delegate their role or rotate service credentials.

## Sessions, Disconnects, and Audit

- LAS LOG records every binding challenge, first claim, ownership conflict, unlink/rebinding, offline browser confirmation, access decision, resulting connection, and known disconnect independently.
- Users may inspect and end their own Minecraft connections.
- A Server Administrator may inspect and end connections only for their server and must record a reason for administrative termination.
- Platform Administrators may act across servers subject to audit and restricted evidence rules.
- Full IP addresses are access-restricted and retained for at most 30 days. Ordinary access records and minimized source signals are retained for 90 days. Under the 2026-11-18 V1 scope decision, there is no security-incident promotion or manual retention extension; investigation does not renew those deadlines. See [ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md).
- LAS LOG imposes no fixed per-account concurrent-connection limit in V1. Abnormal concurrency produces rate limits, user notifications, or administrator alerts rather than an automatic ban.

## SSO Account-State Propagation

- SSO is authoritative for whether a principal may use first-party services.
- Initial SSO lifecycle integration is query-only: LAS LOG applies service-access observations idempotently and in version order and queries the authoritative endpoint when an observation is absent or expired. Independent durable lifecycle notifications are deferred to a later phase; Back-channel Logout is not a substitute.
- A running LAS LOG service enforces an SSO denial within at most one minute. Once observed, LAS LOG invalidates local sessions and authorization caches and disconnects affected Minecraft sessions. Deferring events does not relax that requirement: the initial query-only integration must refresh active principals periodically, including those with idle Minecraft connections. The refresh/latency contract remains pending; a query endpoint alone does not fulfill it.
- A service outage does not extend expired identity state. Protected operations fail closed when current state cannot be confirmed, while already established Minecraft connections are not disconnected solely because LAS LOG storage is temporarily unavailable.
- Deactivation and deletion-pending are reversible restrictions and preserve LAS LOG relationships. Permanent SSO deletion terminalizes the LAS LOG principal and applies the deletion and attribution rules defined by each business domain.

## Still Open

The [design/delivery plan](v1-design-delivery-plan.md) places assurance/SSO questions in D1, authorization foundations in D2, and routing/binding/transfer questions in D3, with closure evidence before the affected implementation. Later E2E/release acceptance verifies those choices; it does not postpone deciding them.

- Routing implementation: UUID-field provenance with protocol translation, launcher behavior and official-profile freshness; branch-isolated route/window writes and binding transactions; compatibility-route creation/removal, reset versus explicit switching, administrator requests and conflicting owners, cache invalidation, and retry failure signals. Administration remains Platform-Administrator-only. Runtime validation is pending; a second address or direct Paper entry is not a workaround.
- Runtime handling and acceptance tests for premium/offline and case-variant name conflicts in the proxy and backend plugins, especially plugins keyed by case-insensitive names, plus same-UUID concurrent-connection arbitration that cannot let an unverified claimant displace an authenticated player. Same-name premium/offline separation, independent binding of different offline UUIDs, and no legacy identity migration are confirmed; these compatibility details must not silently merge identities or migrate their data.
- Concrete OIDC callback, session-cookie, query freshness/active refresh/reconciliation, gateway, and disconnect API contracts. Independent lifecycle-state events are deferred; inactive-principal deletion reconciliation still needs a query-based contract.
- Persistence schemas, cryptographic credential storage, rate-limit values, timeout values not already fixed by business rules, and acceptance tests.

## Implementation References

- [Velocity player API](https://jd.papermc.io/velocity/3.4.0/com/velocitypowered/api/proxy/Player.html): per-connection official authentication status and disconnect behavior.
- [Velocity pre-login results](https://jd.papermc.io/velocity/3.4.0/com/velocitypowered/api/event/connection/PreLoginEvent.PreLoginComponentResult.html): per-connection online/offline mode selection, which is distinct from successful authentication.
- [Velocity backend security](https://docs.papermc.io/velocity/security/) and [player-information forwarding](https://docs.papermc.io/velocity/player-information-forwarding/).
- [Velocity offline game profile implementation](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/api/src/main/java/com/velocitypowered/api/util/GameProfile.java): the default offline profile derives its UUID from the username; it does not identify a LAS LOG principal.
- [Velocity offline UUID calculation](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/api/src/main/java/com/velocitypowered/api/util/UuidUtils.java): the exact, case-sensitive name-derived UUID calculation retained by V1.
- [Velocity connection registry](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/VelocityServer.java): case-insensitive online-name conflict checks are a connection constraint, distinct from LAS LOG binding ownership.
