# W05-C Ordinary Platform Administrator Governance

- Date: 2026-10-12
- Status: V12 persistence, opt-in BFF and Nuxt governance verified locally; real SSO/TLS and remaining W05 governance remain open
- Rules: [ADR-0003](../adr/0003-platform-administrators-inherit-all-business-authority.md), [permission matrix](permission-matrix.md), [W04 password evidence](../web-security/password-evidence-contract.md)

## Scope and authority

This slice implements ordinary appointment/revocation only. A current active member, not suspended/terminal, with an active Platform Administrator assignment and authoritative SSO ALLOWED may inspect the administrator list or one known profile target. Changing an assignment additionally requires original-login recent password evidence, an explicit confirmation, a reason and the expected platform-authority revision. Identity, invitation acceptance, recovery authority or a frontend flag cannot appoint administrators.

Appointment targets an existing LASLOG member profile by internal principal UUID, never username/Minecraft UUID or an unknown SSO account. Target must be nonterminal/nonsuspended and currently SSO ALLOWED. It creates no profile/membership. Existing identical assignment is an authorized no-op after expected-revision validation. Revocation preserves at least one **usable** administrator after the change; active but frozen, suspended, nonmember or deleted administrators do not satisfy the invariant. Uncertain SSO observation blocks, not synthetic unusability. Self-revocation is available only with another usable administrator. Current bound of100 administrator records remains; new rows beyond it are unavailable.

## API and transaction

- GET `/api/v1/admin/administrators` → `{revision,administrators:[{principalId,issuer,subject,active,member,suspended,usable}]}`.
- GET `/api/v1/admin/administrators/targets/{principalId}` → `{revision,target:{principalId,issuer,subject,active,member,suspended,usable}}` for an already known nonterminal profile.
- POST `/api/v1/admin/administrators/{principalId}/assignment` → `{active,reason,confirmed:true,expectedRevision}`; result `{principalId,active,revision,changed}`.

POST requires exact Origin/session CSRF/strict JSON; all responses no-store/enveloped. Revision is a decimal string, not JavaScript number. Changed platform state returns `VERSION_CONFLICT` and requires fresh inspection/confirmation. Reasons are nonblank1–512 characters without controls. No automatic replay/retry, role in an identity token or secret persistence. Each request reauthorizes; failed reads clear presented authority.

SSO queries occur outside DB locks. The owning REQUIRES_NEW transaction pins exact actor/target/admin observations, BFF marker/sid/login/epoch, then password for changes, exclusive platform gate, complete admin/target snapshot, principal/profile and audit/outbox. Last-usable check and expected revision occur under the gate. Authority facts, target profile revision, platform gate revision, permanent minimal event, two-year reason/management evidence and all affected administrator notification intents commit together. Failures/expired observation/login/password roll everything back. Exclusive gate makes invitation reads/writes begun after successful revocation reauthorize current facts. Concurrent opposite removals cannot remove the final usable administrator; stale preview never authorizes a changed operation.

Permanent minimal append-only events record stable actor/target identity, action/before-after/revision/time without free text or credential material. Free reason and ordinary management evidence retain two calendar years; failed/denied/unavailable attempted mutations retain90days through separate rollback-independent audit. Full investigation/export or retention administration is not supplied here. All administrators before/after plus affected target receive existing committed outbox intents; PENDING is not delivered notification. Bootstrap/recovery evidence remains separately governed by W05-B.

## Browser and remaining work

Administrator-only workspace panel shows checked list/revision, accepts known target UUID, inspects target/issuer/subject/state, displays scope impact and requires current-account confirmation/reason. Target/action changes clear preview, reason changes clear confirmation, errors clear checked facts. Password return/conflict never retries automatically. Success clears entry/admin display until an explicit fresh entry check; self-revocation cannot keep administrator controls visible.

W05 suspension/demotion/complete cleanup/profile/scoped visitor and notification delivery remain separate. This slice does not claim all inherited business domains, future cleanup participants or real SSO/TLS/production acceptance.

## Executed evidence — 2026-10-12

See the [stage implementation record](../implementation/platform/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
## W07-O retention extension

[W07-O](retention-audit-export-contract.md) V35 now governs expired free-reason deletion while preserving permanent minimal `platform_administrator_changes`. Current authority/profile/gate/last-usable facts are untouched, ordinary human UPDATE/DELETE still refused. Older controlled-purge-pending statements in this contract are historical. Shared expiry/ordinary CSV export822 JVM/SDK/BFF/host and145unit+145browser verified; other owner/production retention remains separate.
