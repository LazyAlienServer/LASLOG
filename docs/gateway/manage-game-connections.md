# Manage game connections

[简体中文](../zh-CN/gateway/manage-game-connections.md)

Use a current LAS LOG login and the exact connection reference, gateway or server scope. A connection is neither a Minecraft identity link nor a browser or SSO session. Ending a connection is not a ban, whitelist change, identity release or logout. For player confirmation and identity links see [Account security and Minecraft](../account/security-and-minecraft.md).

## Start with the visible inspection tools

Platform administrators can select a known principal or gateway in **Execution and operations** (`/admin/operations`). Gateway administrators use the gateway's execution view in `/admin/gateways` as platform administrators; member-governance changes can also expose execution state. These panels check execution, not a general connection directory or manual END form.

Read the business result and game execution separately. An accepted mutation, durable database `END`, queued command or pending/unknown status does not establish physical closure. Look for an accepted exact native closure observation for the same connection and, where claiming a specific operation caused closure, its matching execution outcome. Investigate missing or stale observations with the [operations runbook](../operations/runbook.md); do not turn uncertainty into another disconnect request.

## Read or end an exact connection through the API

Read your own retained records at `/me/access`. An authorized manager can inspect an exact server in `/manage/servers`, then open **Connection records**. The paged list and details are read-only; a retained allow does not establish physical arrival or an online player. Manual END, platform-wide connection listing and source investigation remain API-only. Use the owning route rather than a service credential or another role’s lane.

| Who | Where to start | Boundary |
| --- | --- | --- |
| Participant | `GET /api/v1/me/minecraft/connections`; read exact detail and use its `/end` action for your own connection. | Own connection only. Check operation status; do not infer a browser logout or identity release. |
| Platform administrator | `GET /api/v1/platform/gateways/{gateway}/minecraft/connections`; inspect the exact connection under that gateway before its `/end` action. | Gateway-wide scope differs from server scope. Use current authority and same-login recent password, reason and confirmation as required. |
| Authorized server manager | `GET /api/v1/servers/{server}/connections`; for conditional END, read `.../{connection}/end-inspection` then submit `.../{connection}/end` with `expectedRevision`, `inspectionRef`, `confirmed:true` and reason. | `server.session.end` is a separate opt-in lane, with backend `laslog.gateway.scoped-end.enabled`, matching enabled plugin (`LASLOG_SCOPED_END_ENABLED=true`) and same initiating-login password within 15 minutes. It can act only if the exact connection is still on the same verified arrival when executed. Inspection is not proof of physical location. |

Use the route's current revision, CSRF/Origin protections, confirmation and idempotency key as required. On a lost response, check the original operation or by-key status where supported. On a stale inspection or changed target, re-read and decide afresh. For scoped END, `PENDING` and `CLAIMED` are not closure, `NO_ACTION` means it did not act, `UNCERTAIN` is not success, and `EXECUTED` with the matching accepted closure is the positive result. A disabled or older consumer does not fall back to global END.

## Optional network-source evidence

There is no source lookup form or self-source endpoint. Reporting is off by default and depends on explicit matching plugin/backend configuration and exact attempt provenance. It grants no identity, authority or location proof. Server managers with current read authority can query `GET /api/v1/servers/{server}/connections/{connection}/source` for an exact admitted association: only a masked network and safe provenance/age fields. Platform investigations use `POST /api/v1/platform/minecraft/connections/{connection}/source-investigations`, requiring current investigation authority, same-login password within 15 minutes, explicit reason/confirmation and audit before disclosure. Full source expires at 30 days from the original attempt; reporting late cannot extend it. No global search/export or fallback to a same-name identity. Missing evidence is not an admission failure and does not justify widening scope. Isolated DIRECT evidence does not certify production forwarding.

## Related specifications

- [Human connection reads](../../specs/minecraft-gateway/human-connections-contract.md)
- [Own END](../../specs/minecraft-gateway/own-minecraft-connection-end-contract.md), [platform END](../../specs/minecraft-gateway/platform-connection-end-contract.md) and [scoped END](../../specs/minecraft-gateway/scoped-connection-end-contract.md)
- [Execution and native closure](../../specs/minecraft-gateway/gateway-execution-command-contract.md) and [network-source evidence](../../specs/minecraft-gateway/minecraft-network-source-contract.md)
