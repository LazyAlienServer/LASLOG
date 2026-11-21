# Exact Minecraft network-source evidence — D07/V69 candidate

[中文](zh-CN/minecraft-network-source-contract.md). Isolated DIRECT evidence is recorded below; production forwarding is not certified. ADR0012/0013/0031 bounds only; IP grants no identity or authority.

## Origin and authenticated attachment

Fixed P PreLogin event executes on exact physical native owner, snapshots actual Netty channel socket peer separately from the public player peer. The latter may be HAProxy claimed source. Reporting defaults disabled. DIRECT is enabled only when actual fixed proxy configuration has proxy-protocol disabled and both peers match. TRUSTED_PROXY requires actual proxy-protocol enabled, explicit configured authority ID, exact numeric physical-socket allowlist and a distinct player peer. Unknown mode/origin/forwarded transport is not reported; proxy peer is not presented as player. Production trust topology is operator responsibility, not inferred by this software or public getter.

Optional POST `/api/v1/gateway/login-attempts/{attempt}/source` carries only exact nativeHandle/provenance/authorityId/socketPeer/playerAddress in authenticated request body. Existing current service Bearer binds gateway, stored attempt and handle; no name/subject/scope from payload. Backend separately matches explicit per-gateway authority/mode/socket allowlist. No DNS/ports/zones/fingerprint/traffic scan. Addresses never occur in route/query/log/audit/replay receipts. Optional queue/report/HTTP failures never reject normal login/admission and do not log body/exception text.

Age is conservatively server-known **attempt.issuedAt**, not a fabricated physical-observed timestamp. First late attachment cannot extend it; report is accepted only before that original30-day boundary. Same attempt replay is immutable and compares keyed digest under retained original key identity; changed source/provenance conflicts, key rotation does not rewrite evidence. No fallback to a current same-name/UUID subject. Ciphertext uses existing AES-GCM custody with exact gateway/attempt AAD, dedicated external source keyring. Original decryptable key custody must be retained for its fixed deadline, not copied into source.

## Narrow disclosure

No new self-source endpoint. GET `/api/v1/servers/{server}/connections/{connection}/source` returns only safe masked numeric network (/24IPv4 or/48IPv6), typed provenance and fixed age/expiry, under current server.session.read and exact stored ALLOW association for that server. Gateway whole scope/history row alone is insufficient. No cross-server source, raw peer, port, owner inventory or location.

POST `/api/v1/platform/minecraft/connections/{connection}/source-investigations` accepts exact reason/confirmed only. Current platform.minecraft_source.investigate and same initiating-login15m password plus Origin/CSRF and mandatory access audit before disclosure. Full source only while original30-day deadline unexpired. Authenticated nonentered/denied callers get standard safe refusal and required central audit with fixed denial code, no attacker-selected free reason/resource references. Authorized-boundary failures record denial with reason; successful disclosure audit rolls back with failed transaction, no second success record. Existing immutable platform event/retention holds the reason; no duplicate source free-text access lane or raw IP in audit.

No global source search/export, manager full-IP inference, prior receipt disclosure authority or retention extension. Field-holder toString is redacted.

## Expiry, cleanup and recovery

At original30days logical reads reject and owning bounded cleanup removes full ciphertext/keyID/nonce/digest. At90days cleanup removes mask/provenance/authority/gateway/native/attempt source correlation entirely. Old report cannot revive: original stored attempt age is enforced before insertion and source retention does not erase that age. No extra source tombstone with reusable raw identifier is necessary. Owner stores no socket peer after validation; forwarded player source alone encrypted.

V69 wraps existing V68 shared retention same signature; source work contributes to returned work count so a100-row batch drains rather than falsely reporting idle. Dedicated purge and wrapper are invoker functions, PUBLIC execute/table rights revoked; caller-controlled cutoff is not a public definer erasure bypass. API expiry is independent of worker scheduling. Recovery invokes existing startup shared reconciliation before exposure; new source retention/known-backup/public expired disclosure needs actual proof, not claimed by source existence. Parent/account lifecycle must not reveal expired evidence or rebind original source; actual implementation/verification records will distinguish new deltas and production latestness limitations.

D06/shared files remain one owner; V68 precedesV69, V1–67 unchanged. Experimental P is not formal provider support. No deployment, actual account/IP use, frontend or D17 approval. Current source-only implementation is not completion evidence.

## Actual narrow verification

One real fixed experimental P/Limbo/Paper client on owned loopback emitted DIRECT source at original PreLogin. It reached Paper and the original connection; an initial test-only proof read failed, so the retained owned database was queried directly without a second client. The encrypted row joined the same gateway/native handle/attempt and original issued time; after a fresh synthetic scoped login the production endpoint returned only the expected mask and provenance. See the observed result (local evidence, not in this checkout). Original-age late reporting and bounded 30/90-day SQL erasure were separately exercised; the known-backup witness (local evidence, not in this checkout) exercised direct restored cleanup only. Production trust, public missing-source after known-backup expiry, and rotation across a live key change are not claimed by these runs.
