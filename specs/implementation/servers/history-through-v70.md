# Stage implementation and verification — servers

[简体中文](../../zh-CN/implementation/servers/history-through-v70.md) · [Implementation records](../README.md)

These stage-specific findings are not current policy. Provenance is the tracked pre-restructure documentation in V71 baseline `17f0e19` (original `docs/` paths and their `zh-CN/` counterparts). This record does not redistribute logs, private fixtures, configuration or build artifacts.

## V21–V34: managed servers, rules, member and visitor support, ban and root deletion

2026-10-14–21: Stage-local real PostgreSQL suites covered rules versioning, grant and renewal concurrency, review authority, independent sources, ban and appeal, archive and permanent deletion. The V34 regression recorded 798 JVM tests and separately restored an older dump containing prior cancellation to test replay of a later server root. This was not a physical game receipt, multi-owner recovery or production exercise.

[Current owning contract](../../servers/server-deletion-contract.md)
