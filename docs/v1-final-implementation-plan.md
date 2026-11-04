# LASLOG V1 Final Implementation Plan

2026-11-04 coordination: start with the [current implementation status/backlog](project-status-and-backlog.md),then the [parallel task book](session-delivery-plan.md):first-wave A–E,later domain/operations prompts and the existing W12–W18 hard dependencies. Includes copyable tasks,source/build isolation and shared integration ownership. This document retains the original implementation dependency baseline;older dated snapshots below are not current delivery status. No new implementation/test completion is claimed by this inventory.

W09-B current local slice:[real attempts/native evidence/pending connection backend and plugin HTTP mapping](w09-login-attempt-connection-contract.md),V38/`w09-a1`/47;883 backend/native JUnit and74 plugin tests pass,10 native/realbackend modes105 runtime assertions/TCP0. Observed close/late/lost-registration-reply cleanup,server IDs/current machine ownership,explicit expiry/clock/retention are delivered;no human binding or target ALLOW. Next remains actual browser/link/pass-session/admission,positive transfer/Paper/provider and production acceptance. Older release snapshots below remain historical.

Current gateway slice [W09-A](w09-gateway-service-credentials-contract.md)/ADR-0033: **V37 / `w09-a1` /47;860 JVM/SDK/BFF/host zero skips**. Real service identity/single-credential issuance,immediate rotation/revocation,platform-only recent-password management,current target scopes and transaction fences are locally delivered;frontend154 unit/5 affected browser/lint-types/static and separate artifact isolation pass. This is W09's service prerequisite,not complete game login/binding/admission. Attempt/outcome/connection persistence and plugin mapping are next;Paper/browser/pass/positive commit/production acceptance remain. Earlier release snapshots retain their dates.

Latest local acceptance: [W07-P](w07-business-text-retention-contract.md)/ADR-0032, **V36/w07-p1/46;837 JVM/SDK/BFF/host zero failures/errors/skips;153unit+148browser**. Confirmed two-year ended-text retention with exact pending/shared-invitation protection, irreversible text-only guards, current representations and independent BUSINESS reconciliation passes full/module-POM/static/V36 packaging. Content/investigation-paging/production recovery/live registered-game/SSO-host and complete W07/M2 remain owning gates; earlier snapshots below historical.

- Date: 2026-10-08
- Status: executable baseline for complete V1. Accepted business designs remain authoritative; new technical proposals and unresolved product choices freeze at the gates below. This does not approve deployment or undecided routing policy.
- Chinese: [最终实施计划](zh-CN/v1-final-implementation-plan.md)
- Architecture: [Complete technical implementation](v1-technical-implementation.md)
- Design gates and original questions: [D0–D6 / R01–R16](v1-design-delivery-plan.md)
- External requirements: [SSO handoff](sso-integration-handoff.md)

## 1. Goal and starting point

Current local acceptance is [W07-O shared retention/ordinary audit export](w07-retention-audit-export-contract.md), V35 / `w07-o1` /46 definitions: **822 JVM/SDK/BFF/host zero failures/errors/skips;145unit+145browser**. User-selected90-day delivered inbox/terminal history with safety pins, fixed shared audit/reason cleanup, separate marker/security lane and startup reconciliation after root replay; actual old-business restoration expiry and no detailed-audit resurrection pass. CSV export instead of manual preservation is retained ordinary metadata only/recent password/reason-confirm/31days/1000rows/4MiB/required evidence. Full/module-POM/separate BFF/static/V35 isolation pass. Next owning work includes other business-body/source/reason retention, content, restricted investigation/full paging and production recovery/registered game/live SSO-TLS-host; full W07/M2 remains open. N and earlier snapshots below are historical.

Current local acceptance is [W07-N server deletion/suppression](w07-server-deletion-contract.md), V34 / `w07-n1` /45 definitions: **798 JVM/SDK/BFF/host zero failures/errors/skips and141unit+141browser**. Separate database on the existing PostgreSQL service, original-deadline hold/password split, guarded claim/independent append/actual descendant erasure/minimal tombstone and mandatory onboarding startup replay are delivered. Actual older pg_dump restoration including an old cancellation cannot revive the root; unrelated profiles/sources remain. Complete/module-POM/separate BFF/static/V34 checks pass. Next: general age-based retention, future content/root domains, production latest-ledger/whole-instance recovery and registered-game/live SSO-TLS-host acceptance; full W07/M2 remains open. M and earlier snapshots below are historical.

Current local acceptance is [W07-M support reminders/preferences](w07-whitelist-reminders-contract.md): V33 / `w07-m1` /42 definitions, **778 JVM/SDK/BFF/host zero failures/errors/skips and137unit+136browser**. User-confirmed aggregate30/7/1-day reminders/global ordinary mute/closest-stage catch-up, actual-source fair scan, atomic checked delivery and explicit versioned own workspace settings are complete. Full/module-POM/separate BFF/static/V33 isolation pass. Next owning work: permanent deletion with independent suppression/restore and retention, content, registered-game/live SSO-TLS/target-host acceptance; full W07/M2 remains open. L and earlier snapshots below are historical.

Current local acceptance is [W07-L attached-member invitations](w07-member-invitation-entitlements-contract.md): V32 / `w07-l1` /41 definitions,753 JVM/SDK/BFF/host zero failures/errors/skips plus133unit+132browser. Signed immutable exact-server offers require original-login recent password/current versions/reason-confirm; prospective rule disclosure is verified-invitation purpose-only, and membership/consents/all independent source grants/capacity/required effects are atomic. Existing visitor sources are preserved, historical/old-member repeats cannot regrant or re-promote. Full/module-POM/separate BFF/static checks pass. Next owning work is permanent deletion/independent suppression/retention, reminders/preferences/content, registeredgame/liveSSO-TLS-host; full W07/M2 remains open. K and earlier paragraphs are historical.

Latest is [W07-K independent entitlement sources](w07-multiple-entitlements-contract.md), V31 / `w07-k1` /41 definitions,735 JVM/SDK/BFF/host zero failures/errors/skips and129unit+128browser. The user chose union/fallback rather than overwrite; atomic temporal factors remain derived and original/current restrictions still govern use. Direct grants add sources, renewal/ending targets exact records; plural selection and support UI pass. Next: member-invitation attached independent MEMBER grants/current-rule consent (signing recent initiating-login password confirmed), then remaining deletion/suppression/retention/reminders/content/game/live acceptance. J and earlier paragraphs are historical; full W07/M2 is open.

Current local acceptance is [W07-J archive/restoration](w07-server-archive-contract.md): V30 / `w07-j1` /41 definitions;720 JVM/SDK/BFF/host zero failures/errors/skips,125unit+125browser. Both lifecycle actions use platform-only/original-login recent password/reason/confirmation/version; archive closes pending initial/renewal without cooldown, independent deadlines/records persist, restore staysPAUSED/nonreviving. Ban/lift/appeal governance remains available while archived. Full/module-POM/separate BFF/static checks pass, final browser externalworkers1 after recorded dev observations. Next owning work: permanent server deletion/independent suppression and retention, member-invitation entitlements, reminders/content, then registeredgame/liveSSO-TLS-host. Full W07/M2 remains open. I and earlier paragraphs are historical.

Latest local acceptance is [W07-I](w07-visitor-qualification-contract.md): V29 / `w07-i1` /39 definitions,698 JVM/SDK/BFF/host zero failures/errors/skips and120unit+120browser. Actual SERVER owner enables qualification only; current initial/renewal/review/direct-grant/extension and last-support expiry/revocation hooks are delivered. User-confirmed promotion preserves visitor provenance/dependency; last support closes pending visitor work without new cooldown, no old-record revival. Manual endings reconcile due support and report actual outcomes. Content reading and physical game execution stay separate. Next owning work: server lifecycle, member-invitation attached entitlements, reminders/retention/content audience, then registered game/live SSO-TLS-host. Full W07/M2 remains open. H paragraph below is historical.

Current local acceptance is [W07-H server bans and own appeals](w07-ban-appeal-contract.md):443 normal+105 SDK+118 BFF+7 host=673 tests/zero failures-errors-skips;frontend116unit+116browser/HTTP. V28/39-key catalog adds independent bans/own appeals/expiry-MOOT/24h receipts, atomic SYSTEM rejection of exact pending initial-renewal and current submission/approval/direct-grant/extension restrictions. Creation needs no added password; lift/ACCEPT requires initiating-login recent password and no self-conflict bypass. Entitlements and membership-independent history remain preserved. No record implies physical game admission/disconnect ACK. Next owning work is complete visitor qualification/content-owner hooks, server lifecycle/reminders/game/retention; full W07/M2 and live SSO-host remain open. Earlier totals are historical.

Deliver operational complete V1: SSO/local sessions/recent password, invitations/profiles/visitor-members, platform governance/host recovery, servers/rules/applications/renewals/entitlements/bans/appeals, premium-offline links/waiting/per-target admission, projects/roles/visibility, works/files, announcements, polls, in-app notifications, audit, permanent deletion/independent suppression/recovery and the corresponding pages.

Reuse existing partial capabilities: independent Java21/Boot4.1.1/PostgreSQL foundation, selected plain MyBatis baseline, common API helpers, V1–V3/seven-field stateEpoch observations/barrier and V4–V8 W02-A–F custody/session/refresh/back-channel/known-token execution with staged public SDK `.20261007.1` adapters. Current evidence is **89 normal backend tests + 105 isolated SDK/PG cases = 194**, zero failures/errors/skips (168 PG). The isolated cases require `verifySsoSessionAdapters`; staged classes/starter are outside foundation runtime. Plugin evidence remains 17 historical HTTP/event tests. Runtime scheduling/packaging, live integration and several retention/operations follow-ups remain; D0/D1/W02 as a whole are not live-complete.

W04→W05 A–[H scoped invitation snapshots](w05-scoped-invitation-contract.md) locally verified396/zero failures/errors/skips,340PG+6Linux/front52+50. V17 sealed snapshots redeem atomically into independent owner-checked assignments; repeats do not renew ended grants. Actual resource owners remain absent/unavailable catalog/no fakeUUID grants; owner/doublegate/expiry protocol uses testPG resources only. Actual domain/game enforcement, member-invite server rules, lifecycle/retention/realSSO-targethost remain open. Defaults denied; no M1/fixture authority.

## 2. One work breakdown and dependency graph

[W06-A](w06-sso-security-fence-contract.md) verifies V18–V19 observation-to-login invalidation, freshness/watermark separation and initiation checkpoints:238normal+105SDK+71BFF+7host=421/zero skips,364PG+6Linux. Trusted subject denial/issuer epoch ends affected custody/password/bound recovery; old callbacks cannot revive after restoration, independent container cleanup does not delay token execution. Expired response ordering is retained without applying new security effects. Active/inactive scheduling/query budgets, shared authorization evaluation, full deletion/suppression, host restore and game execution remain subsequent gates. Frontend52+50 remains prior W05-H evidence.

[W06-B](w06-sso-reconciliation-contract.md) now supplies V20 durable scheduling, shared bounded rates/concurrency and query-only inactive discovery for the user-confirmed100 active/1000 known/24h inactive target.449 tests/zero skips,384PG+6Linux; actual HTTP/PG fixture first active round16,720ms. Budget-validated external settings are required; live SSO throughput, registered game activity/execution, shared authorization evaluation, whole lifecycle and host restore remain owning gates. B supersedes local-scheduling-pending text in earlier slices, not deployed acceptance.

[W06-C](w06-authorization-catalog-contract.md) now supplies shared release definitions/current platform source checks and own/admin path-specific explanations:470 local tests/zero skips,401PG+6Linux;frontend55+54.19 definitions preserve two planned membership capabilities and absent resource owners as unavailable. CANDIDATE is current path authority, not complete command admission; target/version/password/confirmation/audit remain owning operation checks. Applied V1–V20 unchanged, no new role/cache/migration. Actual server/resource adapters and full member-owner-scoped-role-service evaluation/cache/lifecycle/liveSSO-TLS/game remain follow-ups; local W06-C does not close full W06/M1.

W batches implement the existing D1-A/B/C/D and R questions, not another backlog of duplicated SSO defects/features. D0–D6 explain design gates; this plan explains implementation outputs/order/evidence.

```mermaid
flowchart TD
    W01[W01 Needed common contracts / minimal infrastructure] --> W02[W02 D1-B sessions / durable security work]
    W03[W03 Frontend foundation / actual client registration] --> W04[W04 D1-C OIDC / recent password]
    W02 --> W04
    W04 --> W05[W05 D1-D invitations / platform / host recovery]
    W05 --> W06[W06 Authorization barriers / periodic SSO execution]
    W06 --> W07[W07 D2 complete server business]
    W08[W08 D3 routing / early-handshake / provider spike] --> W09[W09 D3 registered gateway / binding / admission protocol]
    W07 --> W09
    W09 --> W10[W10 Plugin / Paper / Limbo integration]
    W10 --> W11[W11 D4 real browser-game acceptance]
    W06 --> W12[W12 D5 project governance / visibility]
    W12 --> W14[W14 Works / attribution / revisions]
    W13[W13 Restricted content / attachment storage] --> W14
    W12 --> W15[W15 Announcements / pins / acknowledgement]
    W13 --> W15
    W07 --> W15
    W12 --> W16[W16 Polls / privacy / results]
    W13 --> W16
    W07 --> W16
    W06 --> W17[W17 Whole-domain lifecycle / suppression / restore]
    W14 --> W17
    W15 --> W17
    W16 --> W17
    W11 --> W18[W18 D6 complete-V1 release acceptance]
    W17 --> W18
```

Graph edges are hard dependencies. Complete needed W01 facilities before first use rather than building unused generic frameworks. Notifications/audit/retention start in W02/W05 and accompany each domain. W17 integrates and exercises them across the full system, not their first implementation.

W05 first supplies minimal platform capability catalog/authorization/revision barriers and cleanup transactions. W06 expands those into shared multi-scope evaluation/scheduling; platform governance never opens without authorization. Before server/project modules exist their cleanup participants are empty; W07/W12 must register complete demotion/deletion effects and prove atomicity in their own batches. Do not claim W05 already handles unimplemented domains. Deliver minimal independent-ledger write/replay before the first permanent-deletion root; W17 performs the full restore exercise.

## 3. Batches, dependencies and completion evidence

| Batch / existing stage | Outputs | Dependencies | Completion evidence / current state |
| --- | --- | --- | --- |
| W01 / D0 | Freeze API/UUIDv7/signed cursor/receipts/time/errors, minimal audit/outbox/jobs, lock graph/revisions | Existing foundation and first consumer requirements | Actual PG concurrent idempotency/expiry/cursor authorization, OpenAPI/strict JSON/no secret replay; helpers exist, remainder pending |
| W02 / D1-B | loginId/process generation, encrypted session-owned tokens/indexes/SDK adapters, durable revocation/replay, refresh races/crash boundaries | Fixed SSO-01/02/06, handoff for any required public-SPI gap | **W02-A–F storage/staged adapters verified:** normal89 + isolated105 =194/zero skips. V8 public sink/known-token worker/secret+receipt+replay+guard bounded maintenance verified. Runtime scheduler/packaging/browser, session/refresh-history retention and operational replay remain; historical RT compensation deferred; [contract](w02-security-state-contract.md) |
| W03 / D1-C preparation | ADR-0026 Nuxt static SPA; pages/session middleware/typed transport/CSRF proof requirement/actual preserved proxy verified, client/public URI/secret inputs pending | SSO-05 owner registration; user deferred origin | Immutable/lint/type/build22unit+9browser/HTTP pass; CSRF acquisition/runtime/real callback pending, no8088 reuse |
| W04 / D1-C | A BFF/CSRF/logout/jobs and B V9/login900s verified locally | W02/W03/fixedSDK; actualclient/origin deferred | 243/211PG, frontend27+17; originalclient/noauto-command, trueSSO/two-browser/TLS/JWKS/restart pending |
| W05 / D1-D | A basicinvite/B V11host/C V12admin/D V13inbox/E V14access/F V15text/G V16individualscope-owner-expiry/H V17sealed invite snapshots/atomic redemption | W01/W04/query |396/zero skips,340PG+6Linux/front52+50; actualowner-domain-game/member server rules/targethost-SSO/retention open; [A](w05-entry-invitation-contract.md), [B](w05-host-recovery-contract.md), [C](w05-administrator-governance-contract.md), [D](w05-notification-contract.md), [E](w05-access-governance-contract.md), [F](w05-profile-contract.md), [G](w05-visitor-assignment-contract.md), [H](w05-scoped-invitation-contract.md) |
| W06 / follow-up D1-A/D2 | Catalog/evaluate/explain, scope revision gates/cache, active-inactive SSO budgets/scheduling/session-epoch-lifecycle wiring | W02/W05/measured activity/SSO budget | A/B/[C catalog/path explanations](w06-authorization-catalog-contract.md) local470/zero skips,401PG+6Linux;frontend55+54. Shared platform sources, visitor-path proof, current revision/privacy/remaining checks verified. Full domain member-owner-role-service evaluation/cache/liveSSO capacity/registered game/whole lifecycle/host restore remain pending |
| W07 / D2 | Servers/rules/admins/resources, complete applications/renewal/direct grants/entitlements/cooldowns/bans/appeals/archive-deletion/reminder pages | W05/W06/W01 plus early notification/audit/deletion-root facilities | A–[H bans/own appeals](w07-ban-appeal-contract.md) verified673/zero failures-errors-skips, frontend116+116; initial-renewal/direct grants/endings/extensions/cooldown/bans/appeals/immutable history/current barriers/cleanup pass. Complete visitors/server lifecycle/game/reminders/retention remain; M2 not closed |
| W08 / D3 evidence | Pinned Velocity/plugin inventory/early failure/UUID provenance/both waiting hooks/collisions/target rewrites, relevant R01–R07/R13/R14 choices | Isolated environment, no need for released backend | [A/B1/B2](w08-gateway-evidence.md):27 JVM zero skips;17 bare-proxy cases/three Limbo cases; supplied login plugins on Paper26.2-92 pass three direct JoinGame-position-UUID cases and three sequential1.18.2 snapshot16→modernPaper→DeluxeHub ConnectOther→localDENY-retainWaiting cases, zero forbidden TCP (11checks each). Earlier cold-start keepalive mismatch unresolved; full restrictions/clientVia/protocol/collision/correlation/provider/product gates remain, W09 not enabled |
| W09 / D3 backend | Dedicated credentials/scopes, attempts/registered connections/routes/windows/links/challenges/confirmations/passes/offline sessions/events/admission-commit/invalidation-ACK | W06/W07/W08, frozen R10/R11 | PG binding/consumption/relink/retry/target/sequence/secret/reduction races and real connectionId; pending |
| W10 / D3 plugin | One coordinator/nonblocking evidence/service APIs/Paper-Limbo waiting/all-target admission/local barrier/terminal ACK/reliable events | W09/W08 supported route | Real isolated proxy/backends/all entry-command-portal-plugin-fallback paths/A-to-B denial preserves A/stale-disconnect/no bypass; existing listener/JSON client partial evidence only |
| W11 / D4 | First SSO→invitation→binding→offline-confirmation→gameplay-transfer vertical slice and faults/recovery | W04–W10 | Real browsers/1.18.2/UUID clients/both waiting/ban-unlink-epoch-denial-ACK, all affected release blockers closed; pending |
| W12 / D5 projects | Creation/invites/members/owner consensus/roles-delegation/visibility/visitor gate/intervention/archive-suspension-deletion/pages | W05/W06/relevant shared facilities | Owner-set races/permission negatives/lost membership/double gate/30d root deletion/real UI; pending |
| W13 / D5 content foundation | Restricted Markdown/private attachment staging-validation-reference-download-cleanup/editor-upload components | W01/W06/first content consumer | Allowlist/ten-files/20MB/50MB/forbidden types/access denial/interruption/DB-file consistency/orphan recovery; pending |
| W14 / D5 works | Personal-project drafts/publish/unpublish/archive/revisions/attribution consent/7d deletion/history access | W12/W13 | Immutable revision/owner-author separation/30d consent/account deletion/file refs/retention/full pages; pending |
| W15 / D5 announcements | Three-scope revisions/priority/pins/expiry/ack/withdrawal/notifications/history privacy | W07/W12/W13 | Fourth-pin race/current revision ack/expiry/restricted superseded-withdrawn access/2y cleanup/pages; pending |
| W16 / D5 polls | Frozen contract/eligibility/current ballot/replace-withdraw/privacy/results/closure/quorum/decision/cancel-archive-retention | W07/W12/W13 | Vote-close race/later eligibility loss/privacy negatives/exact result/de-identification and restore/pages; pending |
| W17 / D6 foundations complete | Whole-domain roots/retention/jobs, independent ledger, consistent DB-blob backup/isolated restore/SSO epoch-local invalidation/investigation-export operations | Early facilities continuously delivered; full W07/W12/W14–W16 | Historical backup cannot revive roots/expired associations/files; hold-cancel-execution/crash and dual evidence traceable; pending |
| W18 / D6 final | All-V1 requirements/E2E/capacity-faults/TLS-key-config/monitoring-on-call-runbooks/compatibility/build-release-maintenance-cutover | W11/W17 and every included domain | Complete acceptance/restore exercise/supported versions and explicit release decision; not executed |

### 3.1 Delivery order inside every batch

1. Freeze APIs/fields/state machine/permissions/disclosure/lock order/time/idempotency/audit/notifications/retention/pages; synchronize English/Chinese/ADRs/matrix for policy changes.
2. Append Flyway and repositories/policies/explicit transactions/owning-service authorization; never begin with permissive placeholder routes.
3. Wire controllers/public SDK adapters/outbox/deadlines/execution receipts/recovery, distinguishing pending/unavailable.
4. Deliver UI loading/confirmation/conflict/deadline/denial/fault/enforcement pending, without transparent high-risk retries.
5. Execute meaningful logic/MockMvc/real database/required external and page acceptance, reporting executed/failed/skipped and evidence limits.
6. Update implementation status/API/schema/user-operating configuration/bilingual docs and next dependency. Fixture success is not live completion.

## 4. Milestones and sequencing

| Milestone | Scope | Usable result | Remaining work |
| --- | --- | --- | --- |
| M0 current | Foundation/D1-A/W02-A/B internal storage/fixed SDK consumption | Buildable foundation/account observations/internal encrypted security state | No live login/domain/game feature |
| M1 identity-entry platform | Relevant W01/W02–W06 | Real login/fifteen-minute gate/invitations/profiles/relationships/platform admin-recovery/minimal notifications-audit | Games/full content pending |
| M2 complete server business | W07 | Rules/application-renewal/direct grant/ban-appeal/history/server governance UI | New gateway pending |
| M3 real browser-game slice | W08–W11 | Supported clients/both waiting/link/per-offline-connection confirmation/per-target admission/reduction | Projects/works/announcements/polls still required |
| M4 complete business | W12–W16 with lifecycle obligations | Every V1 domain/page/API/privacy/notification | Full restore/release proof still pending |
| M5 releasable complete V1 | W17/W18/all gates | Operable/recoverable/observable/traceable complete package | Deployment only after explicit execution |

Make W02 the next independently accepted batch, followed by W03/W04 rather than adding runtime starter and opening all routes immediately. Frontend accompanies its domain; D3 spike can proceed while waiting for actual client inputs. W12–W16 may develop independently after M1/common authorization stability, but server-scope dependencies need W07 and do not imply M4 completion.

Recommended single-developer order: **W01 facilities needed for W02→W02→W03→W04→W05→W06→W07→W08→W09→W10→W11→W12→W13→W14→W15→W16→W17→W18**. Remaining W01 capabilities arrive before their first dependent batch, not as an unused generic framework. With actual multiple developers, backend-domain/frontend/gateway-runtime streams may share frozen contracts and work concurrently without skipping integration acceptance.

### 4.1 Schedule management

The user selected plain MyBatis under [ADR-0025](adr/0025-use-plain-mybatis-for-domain-persistence.md). Historical builds progressed from 53 foundation cases to 71 W02-A and 88 W02-B cases; the latest W02-C–F scope is 194 cases as recorded below. New persistence follows the [persistence contract](persistence-contract.md), and D1-A JdbcClient stays. [ADR-0026](adr/0026-use-nuxt-static-spa-with-spring-bff.md) now selects Nuxt static SPA; the [W03 local foundation](w03-frontend-foundation-contract.md) is verified while actual registration remains pending.

Candidate comparison remains [33 passing cases, zero skips](research/persistence-candidate-validation-2026-10-09.md) in tools. The selected plain MyBatis baseline is now in the actual backend; business schemas/mappers, SQL plans, scope negatives, reliable security work and live acceptance remain owning W-batch deliverables. Do not reopen selection as a duplicate backlog or infer full W01/W02 completion from this foundation.

Use batch/gate delivery, not invented calendar commitments: actual staffing/allocation/deadline has not been provided. Execute high-uncertainty W02 and W08 samples, record effort, then estimate remaining batches.

Budget separately for contracts/migrations/transactions, UI/authorization negatives, real SSO/game integration and fault/restore repairs. Controller count is not completion. Prefer reviewable small change sets and freeze supported versions at milestones. New SDK inputs/breaking protocols require affected re-verification; another project's green total is not consumer effort saved.

## 5. Inputs that must close before affected implementation

| Input | Owner | Latest gate | Required treatment |
| --- | --- | --- | --- |
| Token/replay/revocation/refresh adapter APIs | LASLOG public-SPI evaluation; remaining required gaps to SSO owner | Before W04 runtime | Fixed SDK adapter tests, local refusal and durable known-token retries. User accepted lost-result remote residue in [SSO-02 §3.2](sso-integration-handoff.md#32-sso-02-acceptance-refinement-lost-refresh-result); historical RT compensation is deferred and not a required delivery |
| Actual client/origin/callback/back-channel | LASLOG topology, SSO registration | W03/W04 | Exact URI/scopes/audience/query eligibility/secret setting names, no secret values |
| Activity count/query budget/inactive discovery goal | LASLOG/SSO query budget | W06/W09 | User chose100 active/1000 known/24h inactive; W06-B explicit budget/local HTTP-PG timing/rate429/fault/backlog verified. Dedicated live SSO supported throughput and registered-game execution remain required for the physical60s bound |
| R01 reset-change/request/owner conflict | Product confirmation, LASLOG documentation | W08→W09 routing | Case variants affected, UUID_HINT unaffected, no link/save transfer |
| R02/R03 early failure/reopening | Runtime spike/product confirmation | W08→W09 retry | Exact/unknown/unavailable separate; duplicates never extend |
| R04–R06 lifecycle/live connections/branch writes | Product confirmation/transaction design | W08→W09 binding | Link/generation/branch isolation without silently accepting proposals |
| R07 TTL/lease/cache/rate/replacement | Measurements/contract review | Before W09 temporary state | Accepted5min unchanged, concrete new bounds/rationale/expiry cases |
| R10 service scopes/cross-backend registration | LASLOG/plugin | Before W09 authentication | Stable gateway identity/each target scope/connection ownership consistent with matrix |
| R11 native-transfer/reduction ACK | LASLOG/plugin runtime | W09 protocol/W10–W11 proof | No terminal ACK means no complete enforcement success; pending explicit, no restored authority |
| R13/R14 provider/hooks/plugin collisions | Runtime spike | W08→W10 | Pin inventory/builds/both waiting/no unverified displacement/actual final target |
| Domain/TLS/JDK/DB/blob/ledger/backups/RPO-RTO/on-call | Operations/user | W17/W18 | Isolated exercise/measurable goals/supported config, separate deployment authorization |

Unknown inputs block their affected feature, not unrelated pure domain/page development. Obtain focused decisions at first use, preserving R IDs and avoiding implicit adoption of sample parameters during coding.

## 6. Cross-domain acceptance matrix

| Requirement | Batches | Evidence |
| --- | --- | --- |
| Immutable identity/no automatic entry | W04/W05 | Real Code identity/restricted unentered session/explicit redemption |
| No MFA/fifteen-minute initiating session | W04/W05 | Two-browser isolation/900s boundary/no refresh extension/old callback refusal/resubmission |
| Restart loses login, retains security work | W02/W04 | Old cookies/callbacks fail, durable replay/jobs recover, logged-out session never reopens |
| Epoch-scoped seven fields/old response barrier | Existing D1-A/W06/W17 | Lower restored versions/retired requests/local evidence invalidation/real coordinated restore |
| Asymmetric grant/reduction | W06/owning domains | Grant<=1min, new requests after success refuse old authority, expiry independent of jobs, sensitive authoritative recheck |
| SSO denial bound/outage policy | W06/W10/W11 | Idle-game scheduling/physical execution/durable commands/unreachable pending-alerts/no outage-only A kick |
| Visitor double gate/demotion | W05/W07/W12–W16 | All gate combinations/read-vote separation/atomic cleanup/no entitlement revival |
| Applications vs entitlement/ban/appeal | W07/W11 | UUID optional/terminal race/new post-expiry record/ban preserves entitlement/self-conflict |
| Premium-offline/UUID-first/exact name | W08–W11 | Official authentication/forged hint fails/Steve-case UUID separation and shared route/1.18.2 |
| Every offline connection owner confirmation | W09–W11 | Unique first claim/wrong owner privacy/new connection invalidates old credentials/same connection target recheck |
| All transfers/reduction race | W09–W11 | Rewrites/portals/fallback/sequence competition/native barrier/physical ACK |
| Project delegation/owner consensus/intervention | W12 | No owner-only grant/self-role, owner-set races, inherited read not mutation |
| Works/revisions/attribution/files | W13/W14 | Immutable history/read-management-attribution separation/file limits/root cleanup |
| Announcements/ack/withdrawal | W15 | Pin race/revision acknowledgement/expiry/no manager access to restricted old body |
| Poll eligibility/privacy/results | W16 | Atomic current ballot/deadline closure/privacy negatives/quorum/exact ratio |
| Notifications/audit/retention | Each batch/W17 | Notify-independent commits/unavailable email/no secret logs/30d-90d-2y/incident holds |
| Independent suppression/restore | W17/W18 | Historical real DB+blob/root ledger/expired associations stay removed/current SSO-epoch-keys/timing-defect report |

## 7. Common milestone Definition of Done

- Design/API/schema/pages agree; new or changed domain rules synchronize English/Chinese/ADRs/matrix and distinguish implemented/pending.
- No unauthorized scope/role escalation/owner-visitor-protected-ballot exceptions. Backend decides; button visibility does not.
- Clean/upgrade migration and actual PG race/fault/rollback/restart acceptance; report skips.
- Deadline/generation/secret replay/idempotency/notification/audit/retention/recovery scenarios exist; illustrative TTL never grants authority.
- UI covers denial/conflict/dependency/expiry/pending; SSO/game behavior has real external acceptance beyond fixture tests.
- Deliver pinned inputs/runtime configuration/test commands/reports/fault recovery/uncompleted external enforcement, without workstation paths/secrets in source.
- Build success does not automatically commit/deploy/start production/switch proxy. Deployment status follows explicit execution/evidence.

## 8. Final release sequence and completion

1. Trace every included requirement to passing UI/API/data/permission/transaction/notification/audit/retention evidence. M3 never replaces M4/M5.
2. Freeze checksummed backend/frontend/SSO/plugin/Velocity/Paper/Limbo/retained-plugin compatibility set; apply partial maintenance to incompatible API/schema/permission changes.
3. Exercise migration/consistent DB-blob restore/independent root suppression/SSO epoch-key/local session invalidation/job backlog/gateway reconnect/authority propagation in isolation.
4. Configure actual TLS/domains/secrets/independent backups/monitoring-alerts/owners; record capacity/query budget/RPO/RTO and unachievable physical bounds under unreachable execution.
5. After explicit release decision, schedule maintenance, migrate/start LASLOG, restart proxy with one provider, verify forwarding/real admission, then reopen affected traffic.
6. After irreversible migrations or used UUID/save semantics, failures remain in maintenance/repair forward; merely restoring old JARs is not safe identity/data rollback.
7. Record full version/migration/E2E/restore/deployment time/outcome before marking complete V1 delivered/deployed.

## 9. Next batch: W02 checklist

W04-A supersedes runtime-packaging/scheduling-pending wording below for its explicit local slice. Numbered W02 records retain historical boundaries; latest214/W04-B in W04 contract, registration/live/history/operations still open.

W02-A–F storage/staged adapters are verified under the [security-state contract](w02-security-state-contract.md): normal89 + isolated SDK105 =194 passing cases/zero skips. Initial/lifecycle, HTTP refresh, V7 back-channel and V8 known-token sink/worker/maintenance are verified locally. Next W03 frontend/origin/client preparation, then W04 runtime packaging/scheduling/evidence/live browsers. Remaining history retention/operations contracts arrive before first dependent use; historical RT compensation stays deferred.

1. **W02-C staged initial-client slice complete:** fixed-SDK custom Bean invocation, atomic establishment/client acceptance, metadata, ID rotation, idle/absolute expiry, destruction/logout and stale-binding/fault recovery pass22 PG cases. Keep accepted code for later runtime packaging; do not repeat the slice.
2. **W02-D staged refresh complete:** public Bean/filter calls V5–V6 through bounded HTTP/Spring response SPI, stable-login single-flight, intent-before-send, CAS/late-result queue and ambiguity/fault/restart recovery pass22 HTTP/PG cases. Runtime OIDC/returned ID Token processing and final error policy remain W04.
3. **W02-E durable back-channel complete for staged state:** V7 scoped sid barrier/index, atomic end/known jobs, digest conflict binding, independent committed replay lease/receipt, retry/stale-owner/lock-wait/restart and physical-container-failure handling pass25 PG cases, including local RS256 validation through the SDK controller. Final callback TTL/barrier horizon, deployed routing/JWKS/browser acceptance and automatic cleanup remain their owning follow-ups.
4. **W02-F staged known-token sink/worker complete:** V8 original-client/source binding, HMAC dedup, lease/HTTP/retry/terminal/secret/receipt and bounded replay/guard cleanup pass36 HTTP/PG cases. Explicit tick is verified, not runtime scheduling/monitoring. No dead-letter administrative reexecution or session/refresh-history purge supplied; finalize those policies before their dependent release/operations gates. Preserve the known-token200 versus UNCERTAIN-family distinction; do not edit V1–V8.
5. Run meaningful fixed-SDK/MockMvc/real PostgreSQL acceptance for isolation, refresh/logout races, replay failure/retry, lease crash recovery, restart-job continuation and secret-safe output. Browser/OIDC acceptance remains W04.
6. **W03 local foundation verified:** the user selected Nuxt static SPA. Immutable installation, lint, typecheck, static build and **22 unit + 9 browser/HTTP cases** pass, including the actual proxy and generated deep links. The user deferred integration addresses; an independent SSO-05 client still needs approved origin/callback/logout, reachable HTTPS back-channel, deployed version, scopes/query eligibility and external secret configuration. Discovery at `https://lasso.ruomeng.tech` is not registration, and workstation loopback is not a remote receiver. W04 owns CSRF acquisition/rotation, error/safe-return handling, runtime chain/logout, fifteen-minute evidence, bounded worker scheduling and real browsers; W05 owns entry/recovery and W06 authorization. Historical RT compensation stays deferred.
