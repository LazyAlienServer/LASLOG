# W09-D — Direct admission from confirmed Minecraft connections

[W09-E](w09-positive-paper-transfer-contract.md) adds actual isolated positive Paper/client arrival and local native-timeout guards. Held-ALLOW-after-source-reduction reproduces an **unclosed R11 remote commit gap**;backend current replay checks below do not retract already-issued bytes. D's counts remain dated evidence.

- Decision: [ADR-0035](adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md), accepted2026-10-28.
- Implementation status: real main HTTP/MyBatis/PostgreSQL/current-policy decisions and plugin direct HTTP/coordinator adapter verified; positive physical transfer/production enforcement remains pending.
- Persistence: V40; V1–V39 unchanged; implemented capability catalogue remains `w09-a1`/47.
- Prerequisite: [W09-C](w09-minecraft-browser-confirmation-contract.md).
- [中文](zh-CN/w09-direct-minecraft-admission-contract.md).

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

- Complete ordinary backend `build`: **658 tests**,zero failures/errors/skips. This includes **22 new real HTTP/PostgreSQL admission cases**,not an additional total.
- Selected `EntryBffIntegrationTest`: **93 tests**,zero failures/errors/skips,including updated confirmed OFFLINE session readiness. Fixed SDK hash/dependency verification passes;SDK/host full suites are not claimed as rerun.
- Plugin `build`: **80 tests**,zero failures/errors/skips. Coordinator now has no pass/preparation classes/call or uncertainty barrier. Direct `HttpLoginBackend` has strict reference/type/deadline/revision/duplicate-JSON checks and bounded/no-redirect/no-POST-retry transport. Two new HTTP cases cover ticket-free requests and invalid responses;existing coordinator cases now exercise direct offline first/later/unknown-result behavior.
- Actual P native/Limbo/generated-browser/HTTPS-edge/BFF/PG: **6 scenarios/68 named runtime checks** plus browser and owning DB assertions,one isolated JUnit zero failures/errors/skips. Four successful confirmation scenarios now request the real admission endpoint and receive `DENY/WHITELIST_REQUIRED`,retaining waiting with gameplay TCP0. Relay asserts the exact three request fields and rejects ticket/identity input. This is real target refusal,not a positive physical transfer.
- W09-B real native regression: **10 modes/105 runtime checks**,one separate JUnit zero failures/errors/skips. The updated old in-process P fixture's `confirm-denied` mode separately passes18 checks;no full15-mode P rerun is claimed.

Admission coverage includes unconfirmed denial,direct OFFLINE and PREMIUM policy,independent targets,exact/concurrent replay,stale sequence/conflicting body,expiry without renewal,multi-source fallback,visitor-support deadlines,ban/archive/scope/owner/native-close/link-release/SSO effects,strict HTTP including rejected `joinPass`,query outage without synthetic denial,actual final-SQL deadline wait/required-insert rollback,platform-gate source-reduction race,legacy-generation/UUID_HINT isolation,V39→V40 real upgrade/no tickets or session seeds,and governed90-day/private/root deletion with persistent key fences.

Initial new test-fixture failures were invalid ban metadata/self-ban and legacy branch carrying CLIENT provenance. Tests were corrected to obey existing constraints;production policy/constraints were not relaxed. Existing Hikari/Testcontainer shutdown connection warnings remain observed;test reports are green.

Evidence:

- Source/XML/static/artifact checks: `back-end/laslog-server/build/gateway-evidence/w09-d-direct-admission-1793191238046204600/evidence.json`.
- Plugin: `LASVCPlugin/build/login-core-evidence/direct-admission-1793187657872383300/evidence.json`;plain SHA `be3550fa6e21c129f2f0aa8e5830ce015d12c5ab5aa7bb6fddd1958a36742647`,bundled `adc9dd7c30ca1758cab2d1a1de14d35701586e581a01b8e49a1b4b58c4349936`.
- Real confirmation/direct DENY: `LASVCPlugin/build/w09-login/browser-native-95ebf992-fc22-4298-b6e1-fc19538b8ccb/evidence.json`.
- Real B regression: `LASVCPlugin/build/w09-login/real-native-c8bc8287-77b1-494a-892d-eb6cee97cecd/evidence.json`.
- Narrow P fixture: `LASVCPlugin/build/w08-probe/native-login-p-run-20975b94-104e-471c-b5ed-e88ee68dc2db/evidence.json`.

Use Java25 for plugin `build`,Java21/Docker for backend `build`,and explicit external Java25/Node/reviewed SDK for `verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow`. `config/gateway-admission.yml.example` contains variable names only;production decision lifetime is not silently selected. No frontend product change or new frontend run belongs to D;C's157unit/5 browser evidence remains prior. Next is positive native/Paper arrival and the R11 physical commit/reduction protocol,not reintroducing a pass.
