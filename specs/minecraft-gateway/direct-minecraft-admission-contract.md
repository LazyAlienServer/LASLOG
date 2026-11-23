# W09-D — Direct admission from confirmed Minecraft connections

The W09-E fixed-provider positive arrival experiment exposed the held-ALLOW race. The [durable execution protocol](gateway-execution-command-contract.md) covers reductions delivered to the native owner; it does not establish physical effects across an outage. See [native verification](../../back-end/laslog-server/README.md#native-integration-verification).

- Decision: [ADR-0035](../adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md), accepted2026-10-28.
- Implementation status: real main HTTP/MyBatis/PostgreSQL/current-policy decisions and plugin direct HTTP/coordinator adapter verified; positive physical transfer/production enforcement remains pending.
- Persistence: V40; V1–V39 unchanged; implemented capability catalogue remains `w09-a1`/47.
- Prerequisite: [W09-C](minecraft-browser-confirmation-contract.md).
- [中文](../zh-CN/minecraft-gateway/direct-minecraft-admission-contract.md).

## Authority and wire

`POST /api/v1/gateway/connections/{connectionId}/admissions` uses gateway Bearer identity and an `Idempotency-Key` equal to the canonical UUID `transferId`. Exact JSON body: `{transferId,transferSequence,targetServerId}`. Sequence is a positive exact integer no greater than2^53−1; extra identity/principal/pass fields are rejected. All IDs are canonical UUIDs. Gateway scope is current server-side state, not caller metadata.

HTTP200 is a completed policy evaluation: `{requestId,data:{connectionId,transferId,transferSequence,targetServerId,decisionId,decision,reasonCode,authorizationRevision,issuedAt,expiresAt}}`. `decision` is ALLOW or DENY; ALLOW has null reason, DENY has an audience-safe reason. Unavailable current authority is503; missing machine ownership/scope is404/403; conflicting input, stale sequence or obsolete replay is409. Replies are no-store and contain no human account details or secret.

The live confirmed connection is the authentication session. `offlineSessionReady` on connection reads is true only for a currently verified, unexpired OFFLINE `IDENTITY_CONFIRMED` connection; it is not a reusable ALLOW and requires no extra session/ticket table. A valid binding/confirmation survives lack of a target whitelist.

## Owning transaction and replay

SSO lookup derives the stored confirmed principal outside owning locks. Its process-current observation/epoch guard wraps platform shared gate → current gateway → target → physical connection → legacy branch/identity. Every initial request and ALLOW replay checks account/profile, exact active link, applicable route generation, current target scope/lifecycle, bans and current whitelist support. Multiple entitlement sources and visitor qualification use the existing authoritative support projection with original-state/deadline checks.

Transfer IDs cannot be reused under another connection, target or sequence. A per-connection high sequence fences older requests; an exact current operation returns its original result/deadline only while valid. ALLOW replay additionally requires the same current authorization snapshot. It never refreshes an old result after expiry/reduction; a genuinely new transfer gets a new ID/sequence and evaluation. DENY is an immutable refusal, not a grant that can turn into ALLOW on replay.

`laslog.gateway.admission.enabled` is default-off. Enabling requires explicit `decision-validity` (positive, no more than the one-minute SSO evidence bound) and `maximum-operations-per-connection`. The result deadline is further capped by current SSO observation, connection validity and the next relevant support deadline. Final SQL/deadline/current-policy checks must roll back incomplete or expired decisions. No request extends the registered connection lifetime.

Minimal immutable operation keys/references remain non-reusable. Detailed admission decisions contain no free text, identity secret or token and follow the connection's governed90-day terminal-detail purge. Target-root deletion explicitly purges its decision details while preserving minimal key tombstones. Missing required writes/deletes fail closed; no global trigger disable or destructive migration edit is allowed.

## Execution boundary

The plugin calls admission directly after confirmation, including first entry and later target switches; it does not prepare/issue/consume a pass. Local target/sequence/connection/expiry checks and the existing single-use owner-thread transfer permit remain mandatory. A denied/unavailable B transfer preserves a healthy established A; late old results cannot apply to a replacement target or reconnect.

This slice supplies authoritative backend decisions and adapter logic. An HTTP ALLOW is not physical arrival or proof that cross-system revocation-to-commit races are solved. Production/new plugin entry, durable liveness/arrival/restore and positive-provider commit remain gated by R07/R11/R12. Existing synthetic identity fixtures never become production principals or seeds.

## Executed verification — 2026-10-28

See the [stage implementation record](../implementation/minecraft-gateway/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
