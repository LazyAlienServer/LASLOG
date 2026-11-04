# W06-A SSO observation-to-login security fence

- Date: 2026-10-13
- Status: V18–V19 durable invalidation, freshness/watermark separation, initiation checkpoint, signed BFF callbacks and isolated browser cleanup verified locally; W06 polling, whole-domain deletion and game enforcement remain separate
- Inputs: D1-A epoch/observation contract, W02 custody, W04 callback/password, W05 recovery, ADR-0015/0023/0024

Follow-up [W06-B](w06-sso-reconciliation-contract.md) now implements local browser/known-subject periodic execution under the confirmed100/1000/24h acceptance target. A's totals and local-scheduling-pending statements below retain their historical slice boundary; B records449/384PG+6Linux and live/game gates.

## Local scope

A committed, authenticated DENIED observation ends all local logins for the exact `(issuer,subject)`, independently of which browser initiated the query. Reversible denial preserves profiles/membership/roles/visitor grants; ALLOWED restoration permits a new login but never restores old login/token/password/recovery state. PRINCIPAL_NOT_FOUND is denial, not deletion evidence. ACCOUNT_DELETED remains terminal in the existing high-watermark; full data deletion/independent suppression stays W17/owning lifecycle.

An unexpected nonretired epoch blocks its issuer and invalidates all issuer-local security state in the same transaction. Explicit epoch reconciliation must not restore old security state. Failed HTTP, malformed/conflicting/stale/retired responses are not fabricated DENIED. A transaction/storage failure refuses new protected use without claiming committed all-session invalidation.

## Persistent atomic effects and locks

Append V18, preserving V1–V17. A subject fence records only current refusal and a monotonically increasing issuer-local invalidation revision; no credentials or business permissions. Observation/barrier triggers apply durable session end, pending refresh→UNCERTAIN, encrypted known-client revocation jobs, client removal and password-slot deletion atomically with the accepted observation/barrier. Bound/host-confirmed/activated host claims close and their pending recovery operations cancel, under the platform gate. Existing audit evidence is retained; minimal SYSTEM invalidation audit records the trusted cause. No network/OS call occurs under DB locks.

V19 separates ordering evidence from eligible security effects. Query-start60s wall/monotonic freshness is checked before application, after the issuer lock and after all SQL, including invalidation/audit. Expiry rolls that transaction back. A separate transaction may retain the authenticated same-epoch version/deletion high-watermark with `security_effects_eligible=false`; it cannot create a new denial fence, clear an existing fence, invalidate sessions or return reusable eligibility. Old-generation/retired/mismatched epochs cannot update that watermark. A subsequent fresh matching response may apply the effects. This preserves D1-A's expired-result ordering guarantee without executing new security effects from expired evidence. V18 is unchanged by this follow-up migration.

Order: issuer barrier/observation/security revision → BFF process marker → ordered sid guards → ordered login rows → platform gate → recovery claims/operations → audit. Callback acceptance shares the issuer barrier and security revision before the process marker; subject/deletion fences are read under that barrier, so concurrent observation application cannot pass it. Subject invalidation does not broaden sid back-channel logout semantics. Revocation jobs are accepted work, not remote revocation success or unknown-family cleanup. Physical browser-container cleanup follows durable commit; database refusal remains authoritative if container invalidation fails. No gameplay-disconnection claim is made.

## Callback nonrevival

Each initial authorization request captures the durable issuer generation plus issuer-local security revision in its server-owned OAuth request attributes. Signature/iss/aud/nonce/state/PKCE verification remains Spring/SDK-owned. The verified callback must carry that exact initiation checkpoint into initial credential custody; atomic acceptance takes a shared issuer/state/subject fence before the process marker. Blocked issuer/subject, changed issuer generation or subject invalidation newer than initiation rejects acceptance even after restoration. A fresh flow after restoration may establish a new login; credentials received on a rejected callback retain existing bounded known-token compensation.

After protocol validation supplies exact issuer/subject, the callback queries current service eligibility outside custody locks. A new signed flow can therefore discover restoration without an already authenticated browser. That query never replaces the original initiation checkpoint: an old flow remains rejected even if it observes ALLOWED again. Query outage maps to unavailable; explicit refusal fails authentication and received credentials follow existing compensation.

Password callbacks use the original login and cannot repopulate cleared/ended slots. Ordinary refresh never advances password freshness. No MFA, permission-token grants, automatic business-command resubmission or SSO-side changes.

## Activation and remaining work

Onboarding runtime requires this initial-login fence; staged SDK-only/no-onboarding fixtures retain their reviewed boundary. Identity-only custody establishment is refused when the fence is required. No new public API or user action is needed. Observe/query transactions supply durable effects. A separate one-thread, nonoverlapping fixed-delay BFF worker rotates through at most the configured batch of live bindings and retries physical invalidation of already-ended containers without touching idle deadlines. It uses the existing external BFF worker interval/batch, not a promised SSO polling cadence; container blocking/failure cannot delay the separate known-token worker. Confirmed durable session end is SESSION_EXPIRED; unavailable state is not invented as a successful logout. No polling cadence/query budget is invented here: active/inactive refresh, measured60-second end-to-end budget, registered game execution, host restore tooling and complete lifecycle remain W06/W09/W17 gates.

Acceptance must cover multiple browsers/sids, cross-subject/issuer isolation, reversible restoration/terminal nonrevival, query outage, epoch block/reconcile/stale responses, atomic rollback, refresh races, password and host recovery clearing, late initial callback before/after restore, fresh callback, physical-container retry and V17 upgrade.

## Executed evidence — 2026-10-13

**238 normal +105 SDK +71 BFF +7 host =421 tests, zero failures/errors/skips**, including364 PostgreSQL and6 Linux native cases. W06-A adds17 real-PG cases,7 signed HTTP/RS256/SDK/BFF PG cases and1 worker-isolation JVM case over W05-H396. Ordinary/host/SDK/BFF verification and POM-only SDK/BFF plus opt-in BFF packaging pass against the unchanged fixed `.20261007.1` hash/version/locks. Previous V1–V17 migrations are unchanged; V18 uses PostgreSQL18 UUIDv7 for system audit IDs, and V19 appends freshness/watermark separation without editing V18.

PG evidence covers all subject logins/sids and password slots, host-claim closure/pending-operation cancellation, other identities preserved, restored fresh login versus rejected old checkpoint, unchanged business membership, PRINCIPAL_NOT_FOUND versus terminal ACCOUNT_DELETED, whole-issuer epoch block/reconcile, query outage/conflict/retired response, job/audit rollback, late refresh result compensation, real issuer-lock wait, repeated denial job deduplication, mandatory checkpoint and real V17 upgrade. Signed BFF evidence covers unentered callback/no seeded authority, multiple browsers, pre-denial/restored and pre-epoch callbacks, denial/restoration during token HTTP, rejected received-token compensation and physical-container failure/retry. A blocked container-cleanup batch cannot overlap itself or prevent known-token execution in its independent worker.

Final regressions additionally cover response expiry, issuer-lock expiry, expiry during security audit SQL, expired ALLOWED not clearing an existing fence, same-version fresh recheck after an expired watermark, and a new signed login querying restoration while the old browser remains ended. The original D1-A expired-result version test remains passing.

Earlier regression failures exposed security-versus-password error classification and old tests assuming epoch changes did not end custody; these were corrected and the complete suites pass. Local HTTP/identity/query fixtures are not deployed SSO/client/TLS acceptance or a physical-game termination proof. Frontend code/API shapes are unchanged; its previous52 unit/50 browser and lint/static evidence remains W05-H evidence, not newly executed W06 acceptance.

Reproduce Java21/Docker `build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime` with the reviewed external artifact repository, POM-only SDK/BFF variant and separate `bootJar -PlasSsoBffRuntime=true`. No SSO build/startup/edits, production migration/authority mutation or host provisioning was performed.
