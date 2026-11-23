---
status: accepted
---

# Isolate Minecraft binding route writes by login branch

2026-11-20 [V65](../minecraft-gateway/legacy-route-governance-contract.md) adds the explicit human governance exception to ordinary first-binding-only writes: platform CLEAR/explicit SWITCH, durable missing/present revision, old pending-proof refusal and exact confirmed-route preservation. UUID_HINT and binding/eligibility/SSO fences remain unchanged; both actions clear residual window but do not open one. No admin identity-binding CRUD is added.

2026-11-19/V64 [PREMIUM release](../minecraft-gateway/premium-identity-release-contract.md) does not write compatibility routes/windows in either branch. Its exact PREMIUM UUID latest RELEASED cutoff rejects pre-release stored-attempt proof at register/challenge consumption, preserving fresh new-generation binding without reusing prior owner consent. It does not change the branch rules below, OFFLINE behavior or undecided legacy management/retry policies.

On 2026-10-27 the user explicitly accepted ADR-0021's previously proposed state-write policy:

- UUID_HINT binding/current-owner confirmation never creates,overwrites or invalidates compatibility name routes/windows. An opposite compatibility route is not a denial of that branch's identity ownership.
- LEGACY_NAME first binding or explicit confirmation by the current identity owner atomically establishes a missing case-folded name route. An existing route cannot be overwritten. Its generation/mode remains checked before accepting confirmation.
- An identity already linked through UUID_HINT requires current-owner confirmation before a later no-UUID login can establish a missing route. No unlink/rebind or automatic route creation from an old link is required.
- Creating the legacy route invalidates its shared temporary retry window. This does not choose R02/R03 window-opening/reopening signals or administrative reset/switch/live-session policy.

Persistent identity ownership remains `(mode,UUID)` and browser-principal based. Every new offline physical connection still needs owner confirmation;case-sensitive offline UUIDs and backend saves remain independent. No binding grants target admission. See [W09-C](../minecraft-gateway/minecraft-browser-confirmation-contract.md).

Local verification follow-up: confirmed registration/read/replay now rechecks current SSO/link/legacy generation, and final SQL deadline failures roll back the whole registration. Complete ordinary636 and selected BFF93 tests pass with no failures/errors/skips; full native/browser/admission acceptance remains separate.

2026-10-28 runtime follow-up: [W09-C §4](../minecraft-gateway/minecraft-browser-confirmation-contract.md#4-real-native--browser--confirmed-state-loop--2026-10-28) now verifies the actual isolated legacy-OFFLINE native/Limbo/browser/BFF/PG confirmation loop,including current-owner reconnect and close/late/replacement/expiry boundaries:6 scenarios/64 named checks,plugin78 andfrontend157unit/5 browser. This does not extend the accepted policy to retry-window opening,route administration or production/native PREMIUM/provider acceptance; prior full-suite counts above remain dated evidence.
