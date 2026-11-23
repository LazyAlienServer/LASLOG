# Stage implementation and verification — web-security

[简体中文](../../zh-CN/implementation/web-security/history-through-v70.md) · [Implementation records](../README.md)

These stage-specific findings are not current policy. Provenance is the tracked pre-restructure documentation in V71 baseline `17f0e19` (original `docs/` paths and their `zh-CN/` counterparts). This record does not redistribute logs, private fixtures, configuration or build artifacts.

## V4–V44: BFF, password proof and workspace

2026-10-09–11-01: Historical custody/adapter and browser tests verified generation-bound sessions, reuse/expiry of password evidence only in its originating login, CSRF/Origin and static workspace routing. A published stage workspace run reported 166 unit and 167 browser tests, independent of the V71 standard backend suite. Do not treat the historical opt-in BFF artifact as the current distribution or fixture browser runs as current provider acceptance.

[Current owning contract](../../web-security/workspace-ui-contract.md)
