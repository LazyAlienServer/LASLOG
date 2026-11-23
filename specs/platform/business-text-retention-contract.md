# W07-P Business text retention without erasing decisions

- Date: 2026-10-21
- Status: implemented and locally verified; complete W07/M2 and production/live acceptance remain open
- Baseline: append V36 after V35, `w07-p1`/46 definitions, preserveV1–V35
- [中文](../zh-CN/platform/business-text-retention-contract.md)

## Confirmed policy

The user selected two calendar years after a business record is fully ended and related pending work resolved for application/renewal statements and human review notes, entitlement grant/ending/extension reasons, member-invitation attribution, and ban/appeal text. SUBMITTED/ACTIVE records and exact-source pending dependencies retain their text; unrelated independent sources do not indefinitely pin another source's ended text. Existing explicit two-year operation-history deadlines remain authoritative for lifecycle/roles/visitor/access/deletion changes and cooldown waivers. Current rules/configuration/profile presentation, decisions, identities, source/rule references, deadlines, cooldown/ban facts and immutable attribution are not log text and are not removed by this policy.

Retention is system-only. No early-delete, manual-preservation or user-provided cutoff endpoint. Root deletion still overrides descendants; independent suppression/minimal tombstones and other permanent evidence are unchanged. CSV export remains ordinary metadata only and does not keep a hidden text copy.

## Projection, storage and cache

Implemented eligibility uses UTC calendar arithmetic, at the boundary inclusively:

| Text owner | Deadline / protection |
| --- | --- |
| Application / human review | SUBMITTED stays protected. APPROVED stays protected while its exact resulting entitlement does; otherwise later of application end+2 years and that result's text deadline. |
| Grant / manual ending / extension | Stored ACTIVE or an exact-source SUBMITTED renewal protects that source. Otherwise later of source end and attached renewal resolution, then+2 years. An unrelated live entitlement does not pin it. |
| Ban / appeal | ACTIVE ban or a pending appeal protects the ban family; otherwise later of ban end and appeal resolutions, then+2 years. SUBMITTED appeal text remains protected. |
| Member-invitation seal | Any attached protected source protects the shared reason across servers. Otherwise later of invitation terminal/expiry+2 years and all remaining attached-source text deadlines. |
| Lifecycle / role / visitor / platform-access / deletion history | Existing immutable `retain_until`; cooldown waiver uses end+2 years. Fixed SYSTEM role/visitor expiry reasons are retained. |
| Six idempotency receipt owners | Original24h `expires_at`, independent from a still-pending application's statement. Tombstone key/outcome/expiry remain. |

SYSTEM `SERVER_BANNED`, fixed `RENEWAL_APPROVAL` / `APPEAL_ACCEPTED` defaults, operation action/end-reason columns and source/rule facts remain distinguishable from wiped human text. An originally absent optional note never acquires an erasure flag.

Current-clock reads suppress eligible expired free text before physical cleanup and distinguish expired from an originally absent optional note. Stable details add `expiredTextFields`; their strong ETag is base `"vN"` when none, otherwise `"vN-text<mask>"` from a fixed field mask. The numeric revision remains the business command revision; changing only text availability does not change authorization/support/source versions. Conditional GET cannot reuse an old text-bearing representation after expiry; applicable If-Match checks use the current representation. No varying requestId is added to strong bodies. History envelopes expose explicit reason-expired status rather than fake empty user input.

V36 appends per-field erasure flags/nullable text and a narrow private transaction/row/field context. Fixed bounded updates set only text null and its erasure flag; immutable decisions/actors/timestamps/versions/eligibility/source links remain unchanged. Flags cannot be inserted, reverted or used to refill text through ordinary commands. Existing root-purge and original domain-integrity guards coexist. Deterministic SYSTEM decision codes are not mistaken for human free text.

Expired24h idempotency receipts lose body fingerprints but retain their key/outcome/expiry tombstones, so erased text is not retained as a reconstructible digest and expired keys still conflict, never become new requests. Replay checks expiry before fingerprint comparison. No bearer or credentials are recovered.

Business cleanup uses a separate exclusive-platform-gate transaction, table/field batch1–100, original eligibility rechecks, exact required-update counts and clock-reversal rollback. It joins periodic/startup reconciliation after independent roots alongside existing shared/security lanes; progress remains aggregate and never reports game ACK or whole-platform production recovery acceptance. Member-invitation reasons are shared platform evidence and remain while any attached live source or pending renewal needs them; deleting one server cannot erase another's live attribution.

Fixed ETag bit positions (least-significant first): application `statement,review.note`; entitlement `grant.reason,ending.reason,invitation.reason`; ban `reason,endingReason`; appeal `statement,note`. Masks are lowercase hexadecimal, nonzero1–7; field names are bounded, unique and sorted in server responses. Preview of an initial application uses the same representation tag; renewal preview remains a varying no-store envelope. The frontend accepts missing additive expiry metadata only while the original text still validates; null required text without its explicit expiry evidence, incompatible state/field combinations, leaked expired bodies and mismatched tags are refused.

`BusinessTextProjection` gathers metadata inside the owning locked invocation and rechecks all projected expiry states after its final SQL; crossing a deadline or reversing time refuses publication. The per-invocation metadata scope is always cleared, with no shared text/cache copy. `SharedRetentionService` runs BUSINESS as another independent transaction, retaining the existing SHARED/SECURITY lock-order separation. Aggregate status adds `business:{endedYears:2,completedAt,dueFields,protectedFields}`, with decimal-string counts and no record identities/text. All current mutation/password/SSO/source gates remain in their owners.

## Acceptance

- **574 normal+105 SDK+151 BFF+7 host=837**, zero failures/errors/skips; server-domain257 / entry-BFF87. P adds13 real PG domain cases and2 real PG/HTTP cases over O822. **153 frontend unit+148 browser/HTTP** pass, including3 new browser cases; immutable install, ESLint/Stylelint/typecheck, static build/deep links, mobile375px/large text/reduced motion/landscape and no automatic retry/storage pass.
- Actual end+two-year boundary before/after worker, exact-source approval/renewal pins versus unrelated live support, cross-server invitation reasons, free-versus-SYSTEM text, all operation-history reasons and grant/ending/extension facts, mandatory insert/immutable-flag guards, expired digest tombstones, required-zero-row rollback, clock reversal and expiry during final authority SQL pass. Real older `pg_dump --inserts` restore is reconciled twice without reviving the old statement or losing decision/revision/rules/profile facts; V34 root purge/replay regressions remain green.
- BFF conditional GET with an old text-bearing tag returns the new redacted200, current mask may304, stale If-Match412/current mask authorized historical no-op; own/management privacy and source/ban/appeal actor/state metadata pass. Initial preview uses the current mask. No varying requestId is put in strong bodies.
- Complete build/host/SDK/BFF, fixed reviewed `.20261007.1` module metadata and POM-only SDK/BFF, separate POM-only opt-in BFF bootJar and ZIP checks pass: V36 / projection / version helpers in all three artifacts, SDK/controllers/schedulers BFF-only, no tests packaged. V1–V35 preserved; no production or SSO edit/build/startup.
- Development caught and fixed an initial constraint-name substring rewrite, a frontend transport rejecting masked tags, and a historical BFF fixture missing immutable eligibility. One earlier full browser invocation timed out in the tool after148 case-level successes; the final standalone full run exited successfully,148 passed in3.2min. No project test timeout/retry/worker-default workaround. Existing container shutdown/Nitro Windows file-URL warnings remain observations. [ADR-0032](../adr/0032-retain-ended-business-text-for-two-years.md) records the policy. Content/restricted investigation/paging/production whole-instance recovery/live game/SSO-TLS/target-host and complete W07/M2 remain separate.
