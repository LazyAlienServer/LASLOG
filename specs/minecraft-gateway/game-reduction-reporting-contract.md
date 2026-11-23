# W09-G — Source-wide game execution reporting

- Date:2026-10-29. Status:implemented and verified locally.
- Prerequisite:[W09-F](gateway-execution-command-contract.md),[ADR-0036](../adr/0036-deliver-game-reductions-through-durable-gateway-commands.md).
- Database:V42;V1–V41 unchanged. Capability catalogue remains `w09-a1`/47.
- [中文](../zh-CN/minecraft-gateway/game-reduction-reporting-contract.md).

## Reporting ownership

Restriction facts commit with durable commands before physical execution. This slice extends F's exact-entitlement reporting to the existing ban,server lifecycle,platform access,visitor assignment and gateway governance owners. It adds no new link-release or SSO administration mutation:those existing internal invalidations are visible through the guarded subject aggregate. Ordinary production plugin activation and provider acceptance remain separate.

Mutation responses retain their existing `data`. `X-Game-Execution` reports ENFORCEMENT_PENDING with202,or APPLIED/NOT_REQUIRED with200. The owner samples the execution status inside the same current SSO/browser/login/password/platform/resource transaction as the mutation;the controller does not perform a second authorization request after committing the change. A later physical ACK can make a conservative202 obsolete. Every original password,version,confirmation,reason,audit,idempotency and self-conflict rule still applies.

| Existing mutation | Status scope |
| --- | --- |
| `POST /api/v1/servers/{server}/bans` | Exact created/replayed ban command source |
| `POST /api/v1/servers/{server}/archive` or `/restore` | Retained target commands for that server;restoring does not clear old pending work |
| `POST /api/v1/admin/platform-access/{principal}` | All retained commands owned by that human,including cascade entitlement endings and global security END |
| `POST /api/v1/admin/visitor-assignments/{assignment}/revoke`, `PUT .../{assignment}` | That assignment's holder/server scope,including target commands and global END;non-server assignments use the holder scope |
| `PUT /api/v1/admin/gateways/{gateway}/servers`, `POST .../{gateway}/revoke` | That gateway's retained commands,including previously removed scopes |

F's entitlement ending status remains exact-source. The new object aggregates are **cumulative scope state**,not a single-operation receipt. They may include prior unresolved work and completed commands from other reductions within the same authorized scope. APPLIED means all commands represented in that scope currently have accepted receipts;NOT_REQUIRED means no represented command. Neither grants admission or proves a kick when no command exists. A positive restoration never removes a previous floor or pending restriction.

## Explicit status reads

Each GET returns200/no-store/no-ETag `{requestId,data:{state,pendingCommands,appliedCommands}}`;counts are decimal strings. Reads require current caller SSO/login/profile and the owning authorization inside the transaction. They do not refresh the restricted target's SSO identity merely to inspect cleanup. Scoped/exact-holder queries reveal only their authorized aggregate,not connection/native IDs or other people's commands.

| GET | Authority and scope |
| --- | --- |
| `/api/v1/servers/{server}/bans/{ban}/execution` | Current `server.ban.manage`;ban must belong to that server |
| `/api/v1/servers/{server}/bans/{ban}/execution/me` | Exact current human holder;another holder404 |
| `/api/v1/servers/{server}/execution` | Current server inspection authority,including permitted archived inspection;target command aggregate |
| `/api/v1/admin/platform-access/{principal}/execution` | Current ordinary platform administrator;known principal;includes link/SSO/suspension/global END and cascades |
| `/api/v1/admin/visitor-assignments/{assignment}/execution` | Current platform visitor-assignment management authority |
| `/api/v1/me/visitor-assignments/{assignment}/execution` | Exact current assignment holder |
| `/api/v1/admin/gateways/{gateway}/execution` | Current `platform.gateway.manage`;known gateway,including REVOKED |

V42 adds immutable opaque `(connection_id,principal_id)` execution ownership,without name/IP/credential/SSO-subject copies or cleanup FKs. Existing commands backfill only from retained authoritative connection details. New command insertion requires a matching captured owner;missing/conflicting writes fail the reduction transaction. Ownership survives ninety-day connection-detail purge so a subject query cannot falsely become clean after retention.

V41 commands whose connection details were already purged cannot be assigned a guessed owner. If any unattributed PENDING command exists,the internal aggregate detects it. Subject/exact-holder status returns503 AUTHORIZATION_STATE_UNAVAILABLE rather than inventing a clean result or disclosing unrelated counts. A new otherwise-valid restriction still commits and conservatively reports202/pending;missing historical ownership does not roll back that restriction. Gateway/target views continue to expose only their known scope. No legacy command is silently marked APPLIED by migration.

Gateway scope replacement now deletes only actually removed mappings and adds only new mappings. Previously clear-and-reinsert would fire a reduction for scopes that remained assigned. A PostgreSQL regression forbids deletion of the preserved mapping and verifies successful removal of the other mapping. Gateway credential revocation still immediately invalidates its key;it does not grant an exception for polling/ACK. Pending commands therefore remain explicitly pending if that revoked gateway cannot collect them. A BFF regression verifies401 for the old key and pending human status,without a fabricated ACK.

## Frontend behavior

Shared execution panels present unknown/pending/applied/no-command states and the exact object reference. They explain cumulative scope semantics and require an explicit GET;they never repeat the originating POST/PUT. Ban creation,archive,platform access and visitor changes preserve execution feedback after their mutation form/version inspection is cleared. Managers can inspect known principal or gateway execution from the workspace;holders can inspect own ban/visitor scopes. Invalid references,unavailable/current-authority failures and late responses do not become successful enforcement. Existing stable detail decoders and ETags remain independent.

## Executed verification

See the [stage implementation record](../implementation/minecraft-gateway/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.

## Remaining boundaries

Delivered source status and tested active termination are complete for this local slice. Durable proxy capture/crash/restart recovery,restore latestness,active gameplay freshness and natural-expiry scheduling bounds,full provider/client/plugin combinations,real official/SSO accounts and production activation remain open. Link release remains an internal source rather than a newly invented human unlink workflow. Before owner execution/ACK,commands stay pending and active gameplay may continue. Aggregate `supportedProductionCommitReady` remains false.
