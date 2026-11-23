---
status: accepted
---

# Enforce authorization at resource-owning services and fail closed

The service that owns a protected resource makes the final authorization decision using the resource's stored relationships to derive its authoritative scope. Gateway authentication and coarse filtering remain useful, but neither client-declared scope nor a request that passed through the gateway is trusted as final authorization; when current authorization state cannot be resolved after a valid cache expires, protected operations fail closed.

## Considered Options

- Gateway-only authorization was rejected because downstream services possess the resource relationships needed for accurate scope and ownership decisions, and internal requests can bypass or outlive gateway assumptions.
- Trusting client-provided server or project identifiers was rejected because changing those parameters could evaluate authority in a different scope from the target resource.
- Continuing indefinitely with stale or missing authorization data was rejected because availability must not silently become authority.

## Consequences

- The gateway validates SSO identity and may reject obviously unauthorized routes, while each resource-owning service repeats the decisive business authorization check.
- A still-valid authorization cache may be used during a dependency outage; once it expires, protected reads and writes are denied rather than allowed by default.
- Existing Minecraft game connections are not terminated solely because LAS LOG authorization storage is unavailable, but new login, whitelist mutation, and administrative operations pause when they cannot be authorized.
- Batch and nested operations must derive scope from each affected authoritative resource rather than reuse an unchecked client declaration.
