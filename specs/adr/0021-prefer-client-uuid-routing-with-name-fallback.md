# ADR-0021: Prefer Client UUID Routing with Name-Based Fallback

- Status: Accepted routing direction; state-write policy accepted by ADR-0034; complete runtime acceptance pending
- Date: 2026-09-29
- Partially supersedes: [ADR-0020](0020-use-one-authentication-route-per-name.md), for routing precedence and the scope of name-route restrictions

## Context

A persistent OFFLINE name route can prevent a same-name premium player from ever being offered official authentication. Some client protocols supply a UUID before the online/offline handshake choice; vanilla 1.18.2 does not. The user requests UUID-based selection first, using the earlier name-based flow only when the client supplies no UUID.

Current upstream Velocity packet decoding reads an optional UUID from 1.19.1-era protocols and a required UUID from 1.20.2 onward, and passes the value to `PreLoginEvent` before handshake selection. This is source evidence, not validation of the deployed JAR, launchers, secure-profile checks, or protocol translators. Select by the actual observed field, not backend server version or UUID version number. A translator-generated UUID is not automatically an original client declaration.

## Routing decision

1. If an actual, well-formed client-declared UUID is available, resolve the official name profile using a valid official-profile cache or the official endpoint. Compare UUID values, not formatting.
   - Official profile exists and UUIDs match: require official session authentication.
   - Official profile exists but UUIDs differ: select offline mode.
   - Official profile is definitively absent: select offline mode.
   - Lookup is unavailable and no valid profile result exists: return retryable unavailability. Do not substitute name-route state or treat an error as absence.
2. Only when the UUID is absent use ADR-0020's compatibility flow: current name route, otherwise an active five-minute retry window, otherwise official name lookup. Its case-insensitive route key, browser-confirmed route establishment, and administrator-only modification remain applicable to this branch.
3. Name routes and retry windows do not override UUID-based selection. In particular, a correct premium UUID still requests official authentication despite a stored OFFLINE route or active offline retry window. An unequal UUID can select a distinct offline identity even when the compatibility route is PREMIUM.

The declaration is an untrusted routing hint, never identity proof. A forged matching premium UUID still must pass official authentication. The authenticated premium UUID must agree with the UUID used for the official-match decision; inconsistent evidence is rejected and refreshed, not rebound to another identity. Offline mode always uses the gateway's standard exact-name-derived UUID, never the declared UUID. Browser confirmation by the current bound principal and all business access checks remain mandatory.

A failed UUID-selected premium attempt ends that connection; it does not fall through to the no-UUID branch or open/consume its retry window. Malformed required fields are protocol errors, not missing UUIDs. A genuinely absent optional field uses the compatibility branch, which provides no premium authority without official authentication.

## State isolation — accepted by ADR-0034

- Record server-established `routing_method = UUID_HINT | LEGACY_NAME` on the attempt and propagate it to the connection/challenge. A browser or reconnect cannot rewrite it.
- For `UUID_HINT`, binding and admission use the authenticated identity/link and current business state; an opposite compatibility route is not `ROUTE_CHANGED`. These attempts neither create/overwrite compatibility routes nor create, consume, or extend legacy retry windows.
- For `LEGACY_NAME`, retain transactional route-generation checks and first successful browser-confirmed binding/owner confirmation establishing the route. An identity linked through the UUID branch may later use this flow; require its current owner to confirm, not unlink/rebind or silently seed a route from an old link.
- [ADR-0034](0034-isolate-minecraft-binding-route-writes-by-login-branch.md) records acceptance of this write-isolation policy. It avoids modern clients repeatedly changing the route needed by older clients. A first later 1.18.2 connection may need its own route-establishment confirmation despite an existing identity link.

## Consequences

Same-name independent identities may now select different paths when their clients provide distinguishable UUID hints. This does not promise simultaneous same-name connections, nor solve case-insensitive backend plugin conflicts. Clients supplying no UUID retain the earlier one-route limitation. A premium launcher supplying an incorrect UUID may still be routed offline; do not advertise infallible premium detection.

Name-route administration affects compatibility routing, not a global ban or compulsory mode for every protocol. The separate discussion of reset versus explicit mode change, live connections, and route removal remains unresolved here. Suspension, bans, whitelist rules, account state, and binding ownership still apply to both branches.

## Validation

2026-10-28: [W09-C §4](../minecraft-gateway/minecraft-browser-confirmation-contract.md#4-real-native--browser--confirmed-state-loop--2026-10-28) adds real legacy-OFFLINE native/Limbo/static-browser/BFF/PG confirmation evidence (6 scenarios/64 named checks). UUID_HINT PREMIUM/translator/provider and target admission acceptance remain separate; no retry-window policy changes follow.

W09-C local follow-up: [confirmation boundary](../minecraft-gateway/minecraft-browser-confirmation-contract.md) verifies UUID_HINT opposite-route/window isolation, existing/missing LEGACY_NAME route behavior, current-owner confirmation and guarded confirmed read/replay with final-SQL deadline rollback. Complete ordinary636 and selected BFF93 pass. This is local PostgreSQL/BFF evidence; full native/browser/admission/provider acceptance remains pending. Older paragraphs below retain their dated scope.

W09-B: [real backend/native integration](../minecraft-gateway/login-attempt-connection-contract.md) implements strict name-profile lookup and actual UUID_HINT/LEGACY server decisions,original-successful-native/final-identity checks and per-handle pending registration. HTTP/PG verifies opposite route/window isolation and expected premium UUID;actual native full path remains direct758 offline against a profile fixture,not valid official-account/translated UUID proof. No route-write/owner-policy acceptance follows;R06 and provider/positive admission remain gates.

W08 direct-client experiments distinguish 758 (no UUID), 760 (optional omission) and 764 (required UUID); a missing or malformed required field is not downgraded to name routing. Protocol 764 evidence before handshake completion proves only a client routing input. The fixed P/Limbo configuration remains verified only for 758, not translated or stock-provider provenance; see the [provider contract](../minecraft-gateway/configured-plugin-entry-contract.md).

Test the deployed protocol/translator/plugin combination with: absent UUID; a correct premium UUID against an OFFLINE route and an active window; an unequal UUID against a PREMIUM route; forged premium UUID with failed session verification; arbitrary offline UUID; profile-query outage; optional omission versus malformed required UUID; and browser binding/admission in the presence of an opposite legacy route. Verify UUID-based logins do not mutate fallback state. Neither branch bypasses official verification, browser ownership confirmation, or target-server authorization.

## Sources

The previously inspected Velocity 4.1.0 reference is not certification of the deployed build, translators or plugins. The moving upstream links below are references; verify the exact reviewed version.

- [Velocity login packet decoding](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/protocol/packet/ServerLoginPacket.java)
- [Velocity pre-login event and handshake execution](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java)

These are moving upstream branches; pin deployed versions and source revisions before implementation validation.
