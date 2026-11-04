# W05-H Scoped Visitor Invitation Snapshots and Atomic Redemption

- Date: 2026-10-13
- Status: V17 snapshots/atomic redemption, opt-in BFF and Nuxt flows verified locally; actual resource owners and external acceptance remain open
- Inputs: W05-A invitation rules, W05-G owner-checked assignments, ADR-0017/0018

## Scope and fields

Add `SCOPED_VISITOR` as a visitor-link configuration, not a role/preset/automatic membership. The administrator supplies1–10 immutable entries `{capability,scopeId,expiresAt:null|UTC}` from the existing seven-key visitor catalog. Scope type derives from that key and is validated by the actual installed resource owner. Duplicate key/scope entries reject; canonical sorting and microsecond UTC bind issuance idempotency. Optional assignment expiry is an absolute configured deadline, independent from invitation's default7/max30-day redemption lifetime. It must be future both at issuance and at each first redemption; it may outlast the link and is not shortened by link expiry/revocation. Null means indefinite, no invented relative lifetime/default.

MEMBER_INVITATION/BASIC_VISITOR carry no visitor grants. Member invitation attached server entitlements require their owning future rule-acceptance contract and are not emulated by server.access.qualify. Real resource modules remain absent, so actual scoped issuance is unavailable until matching storage-backed owners are delivered. Test-only resources provide local protocol evidence, never production availability.

## API and confirmation

POST `/api/v1/admin/invitations` retains existing kind/target/capacity/lifetime/Idempotency-Key and adds `grants` plus `confirmed:true` for SCOPED_VISITOR. Only current ordinary administrator with initiating-login recent password may issue scoped snapshots. Existing basic/member issuance behavior remains. Inspect/detail adds bounded immutable grant metadata `{capability,scopeType,scopeId,expiresAt}`; it reveals no target/redeemer identity, raw extra credentials or reusable ALLOW. Explicit POST redeem uses existing current-owner/Origin/CSRF/account/target/platform gates; accepted source grants require no new password step-up from the redeeming visitor.

Scoped issuance stores a keyed first-delivery bearer, complete immutable snapshot, receipt fingerprint and successful audit together. Replays reauthorize then return token:null; conflicting snapshot/key rejects. Issuance/detail/inspect never consumes capacity or creates entry/grants. There is no snapshot editing endpoint: configuration is immutable from creation, satisfying post-first-redemption invariants. If resource/deadline becomes unusable before first redemption, that whole redemption rejects, not silently drops an entry.

## Atomic transaction and nonrevival

Redemption locks exact SSO evidence/BFF marker-sid-login/epoch → exclusive platform authority gate → invitation → principal/profile → actual owner scopes → unique redemption/grants/source mapping → capacity/audit/outbox. Exclusive gate prevents shared→exclusive upgrade deadlocks and serializes reductions/expiry during grant application. No remote HTTP/query runs inside the transaction. Scoped issuer password and resource/deadline checks are pinned before commit; redeem checks current resources/deadlines again after all work, including final audit/outbox SQL. Any assignment/owner-hook/source-link/audit/outbox/freshness failure rolls back profile entry or promotion, grants, capacity and receipt. Required notification inserts must affect exactly one row; issuer/acceptor identity equality produces one deduplicated redemption intent rather than two attempted inserts.

Every accepting principal gets separate independent assignments mapped uniquely to `(invitation,principal,snapshot-position)`; overlapping prior grants remain untouched, so acceptance only adds support and never shortens/removes prior authority. G's pre-grant expiry reconciliation prevents new support reviving an ended entitlement. Existing visitors/members keep their relationship; first entry creates visitor, never member/admin. Repeated redemption returns the original receipt and performs no new grant/extension: later revoked/expired assignment remains terminal and demoted membership stays demoted. Revoking/expiring/exhausting a link prevents new redemption only; committed source grants remain independently governed.

V17 adds snapshot/source-link tables, no legacy data/credential/role migration or resource seed. Successful source grant history is two-year evidence and records accepting actor plus trusted invitation reference rather than pretending the redeeming visitor had administrative permission. Invite/grant successful audit and safe notification intents share the transaction; raw bearer never enters records/logs. Controlled retention and full account/resource deletion remain owning lifecycle tasks.

## UI and remaining work

Administrator adds/removes bounded snapshot rows only while drafting: human capability label+exact key/type, actual resource reference and optional absolute UTC deadline. Unavailable owner options are disabled; scoped submission requires explicit confirmation and explains no member/admin/game grant. Draft changes reset issuance key and displayed secret. Inspection shows immutable scope/deadline before current-account acceptance, no auto-redemption/GET side effect/storage/transparent retries. Repeated responses show historical result without suggesting reactivated authority.

Actual content/server/project owners, content admission/eligibility, member-invite server qualification/rule acceptance, gameplay physical enforcement/ACK, pre-first configuration editing, complete history views/retention/lifecycle and real SSO/TLS remain owning gates. Snapshot/grant record alone is not domain ALLOW.

## Executed evidence — 2026-10-13

**221 normal +105 SDK +63 BFF +7 host =396 tests, zero failures/errors/skips**, including340 PostgreSQL and6 Linux native cases. H adds15 real-PG cases,2 canonical-snapshot JVM cases and2 BFF PG cases over G377. Module-metadata ordinary build/host tools/SDK/BFF checks pass; POM-only SDK/BFF checks and opt-in BFF `bootJar` pass with the pinned SDK hash/version/locks. V16→V17 preserves existing basic invitations and seeds no snapshot/source/grant/resource. Applied V1–V16 are unchanged.

PostgreSQL cases cover no-effect inspection, complete first entry/source mappings, independent shared recipients, historical replay after grant expiry/revocation, membership/longer-grant preservation, link revocation independence, unavailable resources/deadlines, owner/source/outbox rollback, final-place concurrency, canonical idempotency/no bearer replay, invalid snapshots/password gates, sealed immutable configuration and real upgrade. Additional regressions prove issuer self-redemption deduplicates notifications, a trigger returning no inserted notification rolls back every successful fact, and an advisory-lock wait crossing the grant deadline during final notification SQL rolls back the complete redemption. BFF cases verify explicit confirmation/strict input/recent password and absent-owner refusal without profile/capacity changes.

Frontend lint/type/static generation, **52 unit +50 browser/HTTP tests** pass. H adds3 decoder cases and4 browser cases covering immutable metadata/account confirmation/no auto-redeem, first-only secret/idempotent replay/no browser storage, unavailable owners/mobile large text, and password refusal requiring fresh explicit confirmation. Test resource/identity/query fixtures prove local protocols only; actual resource owners and live SSO/TLS/target-host acceptance remain separate gates.

Reproduce `build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime` with Java21/Docker and the reviewed external artifact repository; add `-PlasSsoPomOnly=true` for the SDK/BFF variant. Build the separate BFF with `bootJar -PlasSsoBffRuntime=true`; build host tooling separately without that property. Frontend commands are in its README.
