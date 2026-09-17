---
status: accepted
---

# Keep LAS LOG business authorization out of SSO tokens

SSO-issued tokens prove authenticated identity but do not carry or grant LAS LOG business roles, permissions, ownership, server authority, project authority, bans, or whitelist status. LAS LOG owns and evaluates those mutable facts so that authorization reductions are not delayed until an older identity token expires and SSO remains independent of LAS LOG's business model.

## Considered Options

- Embedding LAS LOG roles and permissions in SSO tokens was rejected because a valid older token could retain stale authority, token claims would couple SSO releases to LAS LOG's evolving role model, and project-scoped assignments could make tokens large and difficult to invalidate.

## Consequences

- LAS LOG validates the SSO token's signature, issuer, audience, lifetime, and stable subject before resolving local authorization state.
- Authentication-related claims may be carried when needed, but no LAS LOG endpoint treats token role or permission claims as business authority.
- LAS LOG authorization caching follows the reduction and invalidation guarantees recorded in ADR-0006.
