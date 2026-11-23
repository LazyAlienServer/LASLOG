# LASLOG architecture

[简体中文](../zh-CN/engineering/v1-technical-implementation.md) · [Product documentation](../../docs/README.md) · [Architecture decisions](../adr/)

LASLOG V1 is an independent modular Java application with one static Nuxt SPA; it is not a replacement for LAS SSO or an authentication plugin for Velocity. This page describes the boundaries in the checkout, not a deployment or migration plan.

```mermaid
flowchart LR
    Browser --> Edge[Same-origin HTTPS edge]
    Edge --> Web[Nuxt static files]
    Edge --> App[LASLOG: Spring BFF and domain APIs]
    Browser --> SSO[Independent LAS SSO]
    App <-->|OIDC and service access| SSO
    App --> Db[(Business PostgreSQL / Flyway)]
    App --> Store[(Private attachment volume)]
    App --> Ledger[(Independent suppression ledger DB)]
    Player --> VC[Velocity and LASVCPlugin]
    VC -->|Dedicated authenticated machine API| App
    VC --> Wait[Restricted waiting]
    VC --> Game[Managed gameplay backends]
```

| Boundary | Responsibility |
| --- | --- |
| LAS SSO | Credentials, authentication, password evidence and authoritative account state; the stable human key is verified `(issuer, sub)`, not username or Minecraft UUID. |
| Browser and [BFF](../web-security/bff-runtime-contract.md) | Same-origin static UI plus confidential Spring runtime. SDK tokens stay server-side. OIDC redirects/callbacks and signed back-channel logout reach the BFF, not the SPA fallback. Restart ends old local logins; high-risk commands use 15-minute password evidence from the initiating login, without V1 MFA or automatic command replay. |
| LASLOG domain services | Own onboarding, business authority, audit, projects, content and game-access decisions. Public access is deny-by-default outside declared handlers; a session, SSO role or capability explanation is not a grant. Writes use the owning service's current authority, version/deadline and transactional side-effect checks. |
| [Persistence](persistence-contract.md) | PostgreSQL, immutable applied Flyway migrations, explicit SQL via plain MyBatis (existing focused JDBC integrations remain). Shared state changes use the owning transaction; [works](../collaboration/work-management.md) and other content have separate version/storage contracts. |
| LASVCPlugin and [gateway](../../docs/integration/gateway-api.md) | Native lifecycle and exact-target enforcement at one Velocity entry. A client UUID hint selects routing, not identity. Per-target admission uses current authority after confirmation; there is no independent Join Pass. LASLOG outage preserves established healthy gameplay and refuses new dependent entry/transfers. |
| [Operations and recovery](../../docs/operations/recovery.md) | A single private-storage writer, paired business DB and whole blob store, and separately managed suppression ledger. A restored backup is not proof of latestness. Host bootstrap/recovery runs via an independent non-Web tool, not a second website. |

For actual artifacts and configuration see the [backend guide](../../back-end/laslog-server/README.md) and [frontend guide](../../front-end/README.md). For permitted behavior and interfaces see [scope](v1-scope.md), the [permission matrix](../platform/permission-matrix.md), and the [V71 API](../api/README.md).
