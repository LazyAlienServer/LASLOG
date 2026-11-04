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

2026-10-28: [W09-C §4](../w09-minecraft-browser-confirmation-contract.md#4-real-native--browser--confirmed-state-loop--2026-10-28) adds real legacy-OFFLINE native/Limbo/static-browser/BFF/PG confirmation evidence (6 scenarios/64 named checks). UUID_HINT PREMIUM/translator/provider and target admission acceptance remain separate; no retry-window policy changes follow.

W09-C local follow-up: [confirmation boundary](../w09-minecraft-browser-confirmation-contract.md) verifies UUID_HINT opposite-route/window isolation, existing/missing LEGACY_NAME route behavior, current-owner confirmation and guarded confirmed read/replay with final-SQL deadline rollback. Complete ordinary636 and selected BFF93 pass. This is local PostgreSQL/BFF evidence; full native/browser/admission/provider acceptance remains pending. Older paragraphs below retain their dated scope.

W09-B: [real backend/native integration](../w09-login-attempt-connection-contract.md) implements strict name-profile lookup and actual UUID_HINT/LEGACY server decisions,original-successful-native/final-identity checks and per-handle pending registration. HTTP/PG verifies opposite route/window isolation and expected premium UUID;actual native full path remains direct758 offline against a profile fixture,not valid official-account/translated UUID proof. No route-write/owner-policy acceptance follows;R06 and provider/positive admission remain gates.

W08-O: [§20](../w08-gateway-evidence.md#20-w08-o--main-source-new-login-coordination-core) provides accepted routing algorithms/main-source server-decision orchestration. UUID_HINT ignores opposite name state;unavailable lookup is not absence/LEGACY fallback. Native expected UUID/mode/original-final references are checked without branch-write/ownership authority. Real provenance/profile/service/native adapters and R06 policy remain pending.

W08-P: [§21](../w08-gateway-evidence.md#21-w08-p--real-native-event-and-limbo-wiring-of-the-new-coordinator) connects the core to exact physical native contexts and verifies a direct protocol764 required UUID remains CLIENT routing input. The case ends before handshake completion;normal Limbo is758. No Via/synthesized-UUID provenance,official profile service,real account/binding or production provider is accepted from this fixture.

W08-N: [§19](../w08-gateway-evidence.md#19-w08-n--recent-observation-leases-and-producer-generation-fencing) samples exact native channel identity and binds evidence to producer/generation/stream/handle/observation sequence. Same-name replacement receives a distinct handle/stream;old observations cannot renew it. Recent evidence is not UUID provenance,ownership,binding or branch-write authority;no production displacement policy is accepted.

W08-M: [§18](../w08-gateway-evidence.md#18-w08-m--client-journal-forced-proxy-crash-and-historical-recovery) recovery binds original producer/handle/operation bytes and collector context,not same-name/IP/UUID equality. It creates no association to a reconnect or human principal and cannot prove UUID hint provenance or authorize branch writes. Missing capture stays explicit loss;provider/R02/R03/business gates remain open.

W08-L: [§17](../w08-gateway-evidence.md#17-w08-l--http-fact-bridge-commit-ambiguity-and-read-only-reconciliation) binds fixture receipts to producer/handle/stream/native sequence and exact payload identity,not name/IP/UUID equality. Fresh proxy reconnects use new associations;historical receipts cannot attach to them. This is not UUID provenance,real attempt/connection registration or branch-write/provider policy acceptance.

W08-K: [§16](../w08-gateway-evidence.md#16-w08-k--required-local-consumer-receipts-and-shared-login-barrier) adds local handle/sequence/kind confirmation before native registration,including original Limbo's independent Login chain. The initial missed caller regressed and is retained as red evidence. A receipt does not verify a client UUID hint,bind a human or authorize branch/window writes; provider/R02/R03/business gates remain open.

W08-J: [§15](../w08-gateway-evidence.md#15-w08-j--stop-rejected-native-tracking-before-prelogin) repairs the tested refused-track callback escape while preserving native handle/profile/Player continuity through both original Limbo orderings. Native admission remains distinct from UUID provenance, required-consumer acceptance and branch-write/target authority. No fallback/provider/R02/R03 policy is selected.

W08-I: [§14](../w08-gateway-evidence.md#14-w08-i--observer-exceptions-late-effects-and-native-registry-capacity) confirms that accessor/PreLogin presence can outlive rejected native tracking, and a normal aggregate future can hide listener failure. Neither proves UUID provenance, consumer acceptance or branch-write authority. The tested online129th closure is not exhaustive rejected-offline/crypto-race or provider acceptance.

W08-H: [§13](../w08-gateway-evidence.md#13-w08-h--review-bundle-clean-reconstruction-and-incompatible-input-refusal) verifies a frozen full12-path patch against exact G artifacts/public signatures and refuses incompatible revisions/payloads/dependencies.39 independently rebuilt runtime groups preserve G's routing/identity boundaries; this is no broader UUID provenance, branch-write, provider or R02/R03 policy acceptance.

W08-G: [§12](../w08-gateway-evidence.md#12-w08-g--complete-java-source-build-and-strict-response-experiments) source-built experimental checks refuse wrong-name/invalid200 profiles before verified evidence or mutable profiles. Requested versus official returned names match case-insensitively, but returned exact spelling remains native evidence; offline exact-name UUID rules are unchanged. Invalid secure profiles are rejected before normal PreLogin, with no fake no-UUID attempt. This is not a valid-account/translator/full branch-write acceptance or approval of provider/R02/R03 policy.

W08-F: [§11](../w08-gateway-evidence.md#11-w08-f--bounded-local-delivery-and-native-registration-integrity) now actually refuses adversarial offline UUID/exact-name and fixture-online UUID changes at native registration after Login handlers, while same-field clones remain eligible for a separately refused target. This is an experimental snapshot16 native guard, not full routing/expected-official-UUID/admission verification. Bounded local result/closure completion does not authorize UUID_HINT fallback or alter the proposed write isolation. Provider/full-source/secure-profile/recovery gates remain open.

W08-E: [§10](../w08-gateway-evidence.md#10-w08-e--experimental-native-observation-source-overlay) tests a modified snapshot16 native evidence/handle prototype, not an unmodified official API.31 bare groups and11/27 Limbo ordering cases pass, with immutable original evidence across mutable profiles; the experiment only observes final mismatches, it does not enforce a production integrity gate. Missing shutdown delivery/supported SPI and R02/R03/provider acceptance remain open. No routing, UUID_HINT exclusion or state-write decision changes.

W08-D (2026-10-23): [§9](../w08-gateway-evidence.md#9-w08-d--early-outcome-differential-and-provider-comparison) passes29 cases per pinned bare16/22. Native service/crypto outcomes before Player remain public unknown; client close wins over held200/204 in the fixture. This does not authorize a legacy window for UUID_HINT or unknown outcomes. [The hook/provider comparison](../minecraft-authentication-takeover.md#51-provider-comparison-and-narrow-observation-hook--w08-d-proposal) is proposed, not implemented or accepted; accepted routing and proposed writes remain unchanged.

W08-C (2026-10-23): [§8](../w08-gateway-evidence.md#8-w08-c--conditional-public-profile-to-player-identity-bridge) conditionally connects the original attempt to an exact Player through public profile reference identity, including actual Limbo re-fire and concurrent same-name/same-UUID attempts. Unknown pre-registration clones/expired observations remain unlinked. This is not verified identity, supported immutable handoff, precise early authentication failure or approval of retry-window/write policy. Accepted routing direction and proposed writes remain unchanged.

W08-B2 scoped extension: [§7](../w08-gateway-evidence.md) runs the supplied login plugins on official Paper26.2-92. Three direct clients require actual JoinGame/position, explicit absent/present optional UUID and exact offline UUID; three sequential1.18.2 clients via snapshot16/modern forwarding exercise original DeluxeHub ConnectOther denial/retained waiting/zero forbidden TCP (11 checks per report). This does not validate routing by official-profile comparison or client-side-translator field provenance. An earlier cold-start unmatched keepalive remains unexplained. Full correlation/provider/branch validation stays open, without changing accepted routing direction or proposed writes.

W08-B1 update (2026-10-22): [§5](../w08-gateway-evidence.md) repeats the17 bare-proxy scenarios on official4.1.0-SNAPSHOT build16 matching the user's filename, preserving stable22 as a separate reference. Supplied LimboAPI013034d changes the inbound delegate when it re-fires Profile; small1.18.2 virtual entry/message/release reaches denied Login without backend entry. This does not validate full branch routing/binding or original-evidence-to-Player correlation. The normal21 and six original-Rememberme tests remain permission-free evidence.

Partial runtime evidence (2026-10-21): [W08-A](../w08-gateway-evidence.md) runs fixed Velocity4.1.0 build22 with synthetic packets:758 has no UUID,760 optional omission/presence is preserved,764 required omission/truncation closes before PreLogin. Exact-name offline UUIDs differ by case, and fixture204 cannot be bypassed by a declared UUID. These are17 isolated scenarios plus21 plugin JUnit/zero skips, not live official authentication, translator/retained-plugin compatibility, contrary-route binding/admission or accepted write isolation. Public early-result and Player correlation seams remain open; full ADR runtime validation is not complete.

Test the deployed protocol/translator/plugin combination with: absent UUID; a correct premium UUID against an OFFLINE route and an active window; an unequal UUID against a PREMIUM route; forged premium UUID with failed session verification; arbitrary offline UUID; profile-query outage; optional omission versus malformed required UUID; and browser binding/admission in the presence of an opposite legacy route. Verify UUID-based logins do not mutate fallback state. Neither branch bypasses official verification, browser ownership confirmation, or target-server authorization.

## Sources

The user subsequently reported Velocity **4.1.0**. Its official stable reference build and pinned login packet/handler sources have now been checked; see the [gateway contract version evidence](../minecraft-gateway-contract.md#deployment-version-and-source-verification--2026-09-29). The actual deployed build and translator/plugin behavior remain unverified. The moving-branch links below record the original investigation rather than the sole implementation reference.

- [Velocity login packet decoding](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/protocol/packet/ServerLoginPacket.java)
- [Velocity pre-login event and handshake execution](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java)

These are moving upstream branches; pin deployed versions and source revisions before implementation validation.
