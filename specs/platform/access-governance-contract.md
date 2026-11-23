# W05-E Platform Suspension, Membership Removal and Responsibility Cleanup

[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md) now reports game execution pending separately for changeAccess and exposes a guarded known-principal cumulative status. Cascaded entitlement commands,global suspension/link/SSO ends are included;target SSO denial does not prevent a current ordinary administrator inspecting cleanup. Original password/impact/last-admin gates remain. Actual active demotion/suspension/SSO termination verified;production crash/freshness/provider acceptance stays open.

- Date: 2026-10-13
- Status: V14 persistence, BFF/browser governance and participant boundaries verified locally; future domain cleanup/game execution and real external acceptance remain open
- Rules: [platform onboarding](platform-onboarding.md), [permission matrix](permission-matrix.md), ADR-0003/0006/0010

## Scope and API

Actions are `SUSPEND`, `RESTORE_ACCESS`, `DEMOTE`. All require current ordinary usable administrator, current SSO/login/epoch, initiating-login recent password, reason and explicit confirmation. Targets are existing nonterminal LASLOG profiles, identified by internal UUID. Suspension/restoration changes only the platform restriction, preserving membership, roles and history. Demotion changes member to visitor and atomically ends active platform-administrator assignment plus registered domain responsibilities; it neither deletes profile/content nor restores authority from old invitations. Another promotion requires a new invitation. No administrative direct promotion endpoint exists.

- GET `/api/v1/admin/platform-access/{id}/impact?action=...` → `{revision,action,target,impacts,impactDigest,remainingUsableAdministrators}`.
- POST `/api/v1/admin/platform-access/{id}` → `{action,reason,confirmed:true,expectedRevision,expectedImpactDigest}` → `{principalId,member,suspended,revision,changed}`.

Preview target includes issuer/subject/member/suspended/active-administrator. Impacts include domain, resourceId, effect and exact decimal resource version. Preview binds action/target/authoritative snapshots in a SHA256 fingerprint, not a credential. Changed revision/impact requires fresh preview and confirmation. POSTs use existing Origin/CSRF/strict JSON/no-store. Self-demotion/suspension must leave another usable administrator; frozen/nonmember/suspended/terminal/uncertain candidates cannot justify removing the last usable one. Restoration grants no membership or role and cannot revive responsibilities previously removed by demotion.

## Transaction and participants

SSO queries precede DB locks; exact observation evidence→BFF marker/sid/login/epoch/password→exclusive platform gate→current admin/target snapshot→participant impacts→domain changes→profile/role/version/audit/outbox. Re-preview under the gate rejects a changed effect. Participant cleanup, membership/restriction, required evidence/notifications and revision commit together; failure/expiry rolls all back. Platform demotion's administrator removal also writes permanent minimal V12 assignment history with separate reason, preserving ADR-0003. General access changes/reasons retain two calendar years; failed mutations have90day independent audit.

V14 `platform_responsibility_domains` is empty for the currently absent domains. Each future responsibility-owning module must add its key through migration and supply a `PlatformResponsibilityParticipant` Bean. Registered keys and participants must exactly match at startup and every preview/apply; missing/duplicate/unregistered owners fail unavailable. Registered keys are also bound into the impact fingerprint, including owners with zero current effects. Participants preview at most1000 records collectively, apply the action in the owning Spring DB transaction and return at most1000 distinct notification recipients collectively. Resource IDs, effect names and exact nonnegative bigint versions are validated. Writes must serialize with platform governance and avoid network I/O. Participant apply outside an active transaction is rejected. Suspensions may create durable enforcement work where required, but physical game enforcement/ACK must satisfy the owning gateway contract before full success. No server/project tables or game connections are supplied here; a test-only PostgreSQL responsibility table proves the atomic extension boundary, not those domains' implementation.

Platform suspension is checked on each implemented business operation and current protected auth/password/callback guard. Logout/CSRF bootstrap remains available. A current-request suspension rejection does not erase a valid identity session; a newly rejected OIDC callback still follows failed-result custody/session cleanup rather than accepting a new login. Restoration changes only the restriction, not SSO account or ended login. Every subsequent local protected request checks authoritative state; no game disconnect or all-session lifecycle invalidation is claimed. Suspended users cannot read their own protected notification inbox until restoration; notification delivery remains durable independently.

## UI and acceptance

Administrator workspace offers action/known target query, checked immutable identity/relationship, affected resources and remaining-usable count, reason/current-account confirmation and explicit command. Changing action/target clears preview; changing reason clears confirmation. Conflicts/expiry/errors require new preview, no automatic high-risk replay. Success clears admin/entry display until explicit current query. Test current facts, last-admin/self/concurrent changes, preserved profile/history/independent invitation receipts, rollback of participant/audit/outbox, exact deadlines, missing participants, impact changes, and upgrade from V13 with no seeded state.

Editable profile/scoped visitor, complete future domain cleanup, game execution, rich notifications/retention and real SSO/TLS remain owning follow-ups.

## Executed evidence — 2026-10-13

See the [stage implementation record](../implementation/platform/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
