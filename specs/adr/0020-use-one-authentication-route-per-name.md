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

W09-B originally read persisted route/window state only. The [retry-window contract](../minecraft-gateway/legacy-retry-window-contract.md) governs current opening and reopening: only a qualifying, current authenticated first RESULT can open a window. Disconnect, unknown failures, historical replay, old receipts and observation expiry do not open or extend it.

For a name without a route whose first premium attempt fails to complete, allow a five-minute name-keyed offline retry window. The user accepts that another same-name connection may also enter the offline flow during the window; this is not a client-specific or identity-proving ticket. The browser must explicitly display OFFLINE and require affirmative confirmation, never automatic binding. All binding-owner, onboarding, and access checks remain in force.

Expiry without binding restores ordinary routing for subsequent connections. Successful first binding invalidates the window immediately; the authoritative route overrides retry cache state. Established premium routes cannot use this fallback. Failure detection, retrigger limits, and distributed enforcement remain to be specified; this decision neither treats every disconnect as a proven authentication failure nor adopts upstream cache durations.

Durable provider RESULT delivery, restart behavior and actual supported clients require their own acceptance; neither an HTTP receipt nor a local close establishes it.

### Confirmed route-change authority

Only Platform Administrators may switch an existing name's route (`minecraft.authentication_route.change`, global system-role capability). Users may request a change, but have no self-service switch. The administrator records a reason, explains the effect on existing login paths, and creates audit evidence. Scoped administrators and gateways cannot perform this governance action. Binding ownership remains unchanged. This resolves who may execute a switch; it does not finalize request processing, conflicting-owner resolution, initial route creation, or route removal.

This supersedes the expectation that both modes under one name are automatically reachable, not their separate UUID ownership. Initial route creation/removal, administrator-operated requests, conflicting owners, correction and recovery, cache TTL/invalidation, bounded retry parameters, atomic first-binding persistence, and connection-conflict tests remain open. Do not release an unrestricted route-switch API before those rules exist.

No plugin fork or deployment choice is made. Upstream cache defaults and experimental disconnect-based fallback are not adopted wholesale. Runtime compatibility must be tested against pinned deployed versions.
