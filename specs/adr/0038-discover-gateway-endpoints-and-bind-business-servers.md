---
status: accepted
---

# Discover gateway connection endpoints and bind business servers

Date: 2026-11-03. The user requested that Velocity's registered targets be discovered automatically and that LASLOG business servers bind to those endpoints. This amends ADR-0033's manually maintained target-scope workflow; gateway credential ownership remains unchanged.

## Decision

- An endpoint is identified by `(gateway ID, exact Velocity server name)`, with a stable LASLOG endpoint ID. Velocity owns the address/port and reports its complete bounded inventory using its independent gateway credential. Discovery does not create a managed business server, whitelist or player admission.
- Platform administrators bind an inspected endpoint to one existing ACTIVE business server, or unbind it, with current SSO/login, initiating-login recent password, reason, confirmation and endpoint version. One endpoint has at most one current business binding; one business server can have many endpoints across gateways. Gateway server scope is derived from business bindings after entering endpoint-managed operation.
- The normal plugin no longer accepts `target.<name>=<UUID>`. It reads registered Velocity targets and requests admission by server name plus inspected endpoint revision. LASLOG derives the gateway from authentication and resolves the business target inside its owning transaction.
- Removing or changing an endpoint preserves business history. Removing a target marks it absent; returning with the same exact name preserves endpoint identity/binding but advances its revision. Renaming produces an independent, initially unbound endpoint; no IP-based merging or binding transfer is inferred.
- Binding/address/presence changes invalidate old endpoint admissions and queue existing durable target-execution commands for affected confirmed connections. An API commit remains pending until native execution is acknowledged. Local native permit checks also reject changed address/inventory snapshots. ADR-0037 outage behavior remains unchanged.
- Existing V44 scope/credential data is preserved without guessing endpoint names. Legacy UUID admission is accepted only before a gateway has an endpoint inventory, for the existing isolated clients; it cannot bypass a discovered endpoint's binding. Manual scope mutation is refused once inventory-managed operation begins.

## Consequences

The operator configures actual target addresses only in Velocity, registers an empty gateway once, starts the plugin, and binds discovered endpoints in LASLOG. No plugin-side business UUID copying is needed. Binding does not launch a Minecraft process or independently prove that its reported address is reachable or points to the intended world. The gateway remains the trusted native execution owner. Revocation/rotation are still separate first-response-only credential operations; no new service, direct plugin database dependency or production provider acceptance is introduced.

Implementation, limits and verification: [endpoint contract](../minecraft-gateway/gateway-endpoints-contract.md).
