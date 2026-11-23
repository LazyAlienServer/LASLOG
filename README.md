# LAS LOG

LAS LOG is the platform for SSO-backed membership, Minecraft access management, project collaboration, works, announcements and polls. [简体中文文档](docs/zh-CN/README.md).

- [Backend setup and verification](back-end/laslog-server/README.md): Java 21, PostgreSQL, Flyway and the BFF in one Spring application; the host-maintenance tool is a separate non-Web artifact.
- [Frontend setup and deployment](front-end/README.md): the Nuxt static SPA and its same-origin BFF transport.
- [V1 product documentation](docs/README.md), [domain specifications](specs/README.md), [domain glossary](CONTEXT.md), and [architecture decisions](specs/adr/README.md).
- [V71 backend API](specs/api/README.md) and [operator runbook](docs/operations/runbook.md).

LAS SSO and LASVCPlugin are independently owned components. Enabling features requires explicit application, identity and infrastructure configuration; a local checkout or static API contract does not establish deployment or provider compatibility. The [previous implementation](backup/README.md) is for reference only; no legacy LASLOG business data needs migration.

[License](LICENSE)
