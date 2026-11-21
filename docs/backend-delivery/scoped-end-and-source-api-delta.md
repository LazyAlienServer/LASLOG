# V68/V69 API delta: scoped connection end and network-source evidence

This adds eleven annotated routes to the previously issued baseline/earlier deltas. Routes are conditional on their configured owning services. None are OIDC provider routes, binary streams or replacements for the old global execution-command API.

| Verb and path | Caller and use |
|---|---|
| `GET /api/v1/servers/{server}/connections/{connection}/end-inspection` | Current scoped END authority; returns opaque `inspectionRef` and `stateVersion`, not proof that the player is physically present. |
| `POST /api/v1/servers/{server}/connections/{connection}/end` | Same initiating login with recent password, current authority, Origin/CSRF, `Idempotency-Key`, and strict `{expectedRevision,inspectionRef,confirmed,reason}`. `expectedRevision` is a canonical decimal string, `confirmed` must be true. Queue acceptance is not a close. |
| `GET /api/v1/servers/{server}/connection-end-operations/{operation}` | Original actor and current scoped authority; returns the canonical state, not a new action. |
| `GET /api/v1/servers/{server}/connection-end-operations/by-key` | Same status constraints; original `Idempotency-Key` header, no key in URL. |
| `GET /api/v1/gateway/scoped-end-commands?limit=…` | Current machine Bearer; only this gateway's conditional work. One explicit bounded `limit`, not a stream. |
| `GET /api/v1/gateway/scoped-end-commands/{id}` | Current owning gateway Bearer; canonical operation used during receipt reconciliation. |
| `POST /api/v1/gateway/scoped-end-commands/{id}/claim` | Current owning gateway Bearer and exact owner/arrival proof. One-shot short ticket, no repeat successful claim. |
| `POST /api/v1/gateway/scoped-end-commands/{id}/receipt` | Current owning gateway Bearer; `{proof,outcome}`. `EXECUTED` requires the exact claimed close and accepted native closure; elsewhere/stale is no action, lost confirmation is uncertain. |
| `POST /api/v1/gateway/login-attempts/{attempt}/source` | Current gateway Bearer, exact stored attempt and native handle, approved configured provenance. Address values in strict request body only, never in a URL or receipt. |
| `GET /api/v1/servers/{server}/connections/{connection}/source` | Current server read authority and exact stored server association. Masked `/24` or `/48`, provenance and fixed age/expiry only. |
| `POST /api/v1/platform/minecraft/connections/{connection}/source-investigations` | Current investigation authority, same-login recent password, Origin/CSRF, strict `{reason,confirmed}` and mandatory audit; only this restricted response may disclose a still-unexpired full source. |

Use the [scoped end contract](../t03-scoped-connection-end-contract.md) / [中文](../zh-CN/t03-scoped-connection-end-contract.md) for exact operation, recheck and no-action states and the [network-source contract](../minecraft-network-source-contract.md) / [中文](../zh-CN/minecraft-network-source-contract.md) for provenance, expiry and disclosure. Treat accepted receipt, no action, uncertain and proven physical close separately; never automatically replay a dangerous write or fall back to unconditional END. Source reporting is optional and non-authoritative for admission. Keep SOURCE disabled for unproven deployments; isolated DIRECT evidence does not certify forwarded trust.
