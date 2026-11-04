# ADR-0020: Use One Current Authentication Route per Name

- Status: Accepted (product boundary; implementation contracts pending)
- Date: 2026-09-27

## Scope amendment — 2026-09-29

[ADR-0021](0021-prefer-client-uuid-routing-with-name-fallback.md) narrows this decision to connections without a client-declared UUID. UUID-bearing connections select their path first by comparison with official profile data and are not blocked by a contrary name route or retry window. The original decision below records the history of the compatibility flow; its universal one-route wording no longer applies to the UUID branch. Reset versus explicit administrator switching remains under discussion.

## Context

Waiting-topology amendment (2026-09-29): the subsequent user decision allows a configured Paper login backend or, when absent, a LimboAPI virtual environment. References below to retaining Paper describe the original deployment decision, not a current Paper-only product restriction. Both presentations preserve the same authentication and target-admission rules.

Vanilla 1.18.2 login-start packets do not provide a client UUID. A name-profile lookup establishes that a premium account exists, not that the connecting client owns it. LimboAuth selects online/offline handshakes from name-keyed cache, local records, and external lookups; this does not independently identify two same-name clients before authentication.

## Decision

V1 follows a LimboAuth-inspired route-cache -> LAS LOG name-route record -> official profile lookup sequence. A name has one current authentication route. The user accepts dropping automatic same-name premium/offline coexistence: the other mode requires another name or an explicit route change.

Routing is separate from identity and authorization. Premium connections require official session authentication; offline connections use standard exact-name-derived UUIDs and per-connection browser confirmation. UUID links and saves remain separate, and route changes transfer neither. Legacy LimboAuth identities are not imported. The single Velocity address and existing Paper login backend remain in place.

Established premium routes do not automatically downgrade. Unknown-name offline retry uses the confirmed window below; a disconnect alone does not establish a permanent route. Profile-query errors are not absent-profile results. Client UUID comparison and a mandatory mod are not required for 1.18.2 support.

For a name without a route, an absent official profile selects an offline attempt and an existing official profile selects a premium attempt. A bounded offline retry may follow a failed first premium attempt, but it is temporary. The first successful LAS LOG binding atomically establishes the route as `PREMIUM` or `OFFLINE`; disconnects and incomplete flows do not. If offline binding is completed first, it grants no premium identity or data. A later same-name premium use requires a Platform-Administrator-approved route change and a new premium binding flow.

## Consequences and Remaining Design

### Confirmed case-insensitive route key

Normalize names with `Locale.ROOT` lowercase (or a locale-independent equivalent) for route records, route caches, and offline retry windows. All case variants share one route and one window, and an administrator's change affects subsequent connections for every variant. Case changes cannot bypass a premium route. Preserve the exact name for offline UUID calculation: identity links and saves for distinct case-derived UUIDs remain separate. Routing normalization does not convey ownership.

### Confirmed five-minute offline retry window

W09-B: [real attempt/connection service](../w09-login-attempt-connection-contract.md) now reads actual persisted legacy route/window state and rechecks captured generations during outcome/registration. Initially empty read stores have no writer/opening endpoint;native failure/close and committed-lost-reply cleanup never open/extend a window. R02/R03/R06 remain explicit decisions,not effects of the new V38 tables.

W08-O: [§20](../w08-gateway-evidence.md#20-w08-o--main-source-new-login-coordination-core) selects from already-effective windows/current name routes,not opening/reopening or administration. Exact accepted native replay reuses original acknowledgement without extending an attempt/window or kicking established gameplay after initial attempt expiry. R02/R03/write policies remain separate.

W08-P: [§21](../w08-gateway-evidence.md#21-w08-p--real-native-event-and-limbo-wiring-of-the-new-coordinator) verifies native/physical-close/Limbo wiring with explicit in-process service ports (15/210). Pre-Player close and key rejection create no fabricated route/window signal or attempt. R02/R03/R06 writing/reopening decisions are unchanged.

W08-N: [§19](../w08-gateway-evidence.md#19-w08-n--recent-observation-leases-and-producer-generation-fencing) evidence expiry,producer retirement and collector boot loss are observation-state changes,not credential rejection or a native close reason. They never select R02/R03 opening/reopening or extend the confirmed five-minute shared-name window.

W08-M: [§18](../w08-gateway-evidence.md#18-w08-m--client-journal-forced-proxy-crash-and-historical-recovery) historical journal recovery preserves original operations and never invents a missing CLOSED. Neither a recovered receipt nor process death opens/reopens or extends the five-minute window;R02/R03 remain separate product choices,not storage-repair side effects.

W08-L: [§17](../w08-gateway-evidence.md#17-w08-l--http-fact-bridge-commit-ambiguity-and-read-only-reconciliation) distinguishes recorded native history from locally acknowledged/current connection state. Lost responses,receipt reconciliation,missing CLOSED or consumer faults supply no R02/R03 opening/reopening signal;the confirmed shared five-minute rule and original auth evidence remain unchanged.

W08-K: [§16](../w08-gateway-evidence.md#16-w08-k--required-local-consumer-receipts-and-shared-login-barrier) local receipt success/failure concerns native observation processing and registration ordering. It neither changes an immutable auth outcome nor selects a retry-window predicate/reopening rule. R02/R03 and five-minute/shared-name semantics remain separate; a consumer fault is not credential failure.

W08-J: [§15](../w08-gateway-evidence.md#15-w08-j--stop-rejected-native-tracking-before-prelogin) stops capacity/unhealthy native refusals before PreLogin in tested online/offline paths. Their PENDING/OBSERVER_UNAVAILABLE closure is local unavailability, not official authentication failure or an R02/R03 opening/reopening signal. No five-minute/shared-name rule changes.

W08-I: [§14](../w08-gateway-evidence.md#14-w08-i--observer-exceptions-late-effects-and-native-registry-capacity) shows listener exceptions/late effects and capacity-refused PreLogin are observer/admission boundaries, not official negative authentication. Neither normal future completion nor these local failures select an opening/reopening rule; R02/R03 and the confirmed five-minute/shared-name scope remain unchanged.

W08-H: [§13](../w08-gateway-evidence.md#13-w08-h--review-bundle-clean-reconstruction-and-incompatible-input-refusal) independently reconstructs the reviewed G experiment and refuses incompatible inputs. Neither package integrity nor synthetic native facts choose R02's opening predicate or R03's reopening behavior. The confirmed five-minute/shared-name boundary is unchanged; no route/window writer is activated.

W08-G: [§12](../w08-gateway-evidence.md#12-w08-g--complete-java-source-build-and-strict-response-experiments) rejects malformed/wrong-name synthetic session200 responses and observes invalid secure-profile/read-timeout facts in a source-built experiment. These are validation/unavailability/closure facts, not fallback eligibility. The original five-minute rule and unresolved R02/R03 predicates/reopening remain unchanged; no unknown or response error is silently relabeled to open a window.

W08-F boundary: [§11](../w08-gateway-evidence.md#11-w08-f--bounded-local-delivery-and-native-registration-integrity) tests controlled local shutdown/result processing and final identity refusal, including explicit timeout/overflow uncertainty. Local handler completion or a failure latch supplies no window-opening authority. R02/R03 stay separate; no five-minute/reopening/route-lifecycle policy changes.

W08-E boundary: [§10](../w08-gateway-evidence.md#10-w08-e--experimental-native-observation-source-overlay) experimentally separates native HTTP/crypto facts from closure on a modified snapshot16 proxy. It still cannot infer a client's reason for leaving before encryption response, and shutdown delivery is incomplete. No native outcome or handle is a window-opening decision; R02/R03 remain unaccepted and this confirmed five-minute policy is unchanged.

For a name without a route whose first premium attempt fails to complete, allow a five-minute name-keyed offline retry window. The user accepts that another same-name connection may also enter the offline flow during the window; this is not a client-specific or identity-proving ticket. The browser must explicitly display OFFLINE and require affirmative confirmation, never automatic binding. All binding-owner, onboarding, and access checks remain in force.

Expiry without binding restores ordinary routing for subsequent connections. Successful first binding invalidates the window immediately; the authoritative route overrides retry cache state. Established premium routes cannot use this fallback. Failure detection, retrigger limits, and distributed enforcement remain to be specified; this decision neither treats every disconnect as a proven authentication failure nor adopts upstream cache durations.

W08-D evidence clarification (2026-10-23): [§9](../w08-gateway-evidence.md#9-w08-d--early-outcome-differential-and-provider-comparison) verifies that HTTP204, dependency/transport/crypto failure and client closure are not distinguishable through the pinned public pre-Player lifecycle. Even a proposed precise native hook cannot infer why a client aborts before submitting an encryption response. Choosing unknown unfinished closure versus an explicit204-only trigger, and R03 reopening/deduplication rules, remains a product decision. Neither the five-minute duration nor established-route/UUID_HINT exclusions change; D opens no window and accepts no fork/provider.

### Confirmed route-change authority

Only Platform Administrators may switch an existing name's route (`minecraft.authentication_route.change`, global system-role capability). Users may request a change, but have no self-service switch. The administrator records a reason, explains the effect on existing login paths, and creates audit evidence. Scoped administrators and gateways cannot perform this governance action. Binding ownership remains unchanged. This resolves who may execute a switch; it does not finalize request processing, conflicting-owner resolution, initial route creation, or route removal.

This supersedes the expectation that both modes under one name are automatically reachable, not their separate UUID ownership. Initial route creation/removal, administrator-operated requests, conflicting owners, correction and recovery, cache TTL/invalidation, bounded retry parameters, atomic first-binding persistence, and connection-conflict tests remain open. Do not release an unrestricted route-switch API before those rules exist.

No plugin fork or deployment choice is made. Upstream cache defaults and experimental disconnect-based fallback are not adopted wholesale. Runtime compatibility must be tested against pinned deployed versions.
