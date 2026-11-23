# W07-I Server visitor qualification

- Date: 2026-10-18 (policy confirmed 2026-10-17)
- Status: local implementation and acceptance verified; full W07/M2 remains open
- Baseline: V29 / `w07-i1` /39 definitions. V1–V28 remain immutable.
- [中文](../zh-CN/servers/visitor-qualification-contract.md)

## Frozen policy

Only a platform administrator, through independently governed assignments or sealed scoped invitations, can establish `server.access.qualify` for an actual managed server. Server administrators may approve or directly grant a whitelist entitlement only after checking this separate eligibility. Qualification grants neither server content reading nor Minecraft admission. SERVER owner availability is capability-specific: qualification is installed, `server.content.read` stays unavailable until its own audience and enforcement are implemented (ADR-0018).

Initial applications and new direct grants freeze MEMBER or VISITOR eligibility. Visitor-origin applications/entitlements keep that provenance after member promotion; promotion never converts them. Renewal and extension of an existing visitor entitlement still require current visitor support even if its holder is now a member. Independent assignments survive membership changes. Demotion ends MEMBER entitlements as MEMBERSHIP_REMOVAL and closes pending applications without adding a cooldown; it does not turn old member records into visitor records. Bans remain independent and mandatory.

Overlapping effective support is a union. At the last support's expiration/revocation, visitor-origin entitlements end as VISITOR_ACCESS_ENDED and pending visitor initial/renewal applications close with the same reason, without a new cooldown. This closure and preservation of visitor provenance after promotion were explicitly confirmed by the user on 2026-10-17. New support never revives old entitlements or applications. Before adding new support, due old support is reconciled, including its required local effects. Time-based use is refused at the deadline without relying on worker scheduling.

## Transaction and delivery boundary

Use existing current-SSO/login/epoch barriers, platform gate, authoritative server storage and final-SQL deadline rechecks. Required history, audit and notification intents commit with assignment/application/entitlement effects; failures and zero-row required writes roll everything back. Resource owners are installed even with HTTP disabled. No remote I/O occurs under domain locks.

Responses and workers prove local database effects only. No registered gateway, game consumer, physical disconnect or execution ACK exists in this slice. Actual gameplay integration and the reviewed W07/W09 enforcement receipt protocol remain release work; local success is never presented as a physical game ACK.

## Persistence/API/UI

V29 registers SERVER storage, permits immutable VISITOR_SELF application and VISITOR entitlement origins, adds VISITOR_ACCESS_ENDED terminal/history reasons, and verifies renewal/approval origin ownership without rewriting existing member records. SERVER owner remains installed with HTTP disabled. Qualification grant/change/revoke/expiry and sealed scoped invitation redemption reuse the existing platform-admin/password/reason/confirmation/revision contracts; whitelist commands cannot issue assignments.

Existing participant preview/acceptance, initial/renewal/review/direct grant/extension routes now check current independent eligibility and final deadlines. Own historical record reads and baseline self-service remain owner-only. Management target adds `visitorQualified:boolean` as time-sensitive presentation only; stable entitlement detail adds immutable `eligibility:MEMBER|VISITOR`. No client eligibility claim is accepted. Application source is MEMBER_SELF or VISITOR_SELF. Shared explanations can report VISITOR_ASSIGNMENT for SERVER_APPLICATION, with the same remaining operation checks. Content availability stays false.

Before manual withdrawal/removal/surrender of a stored-active visitor record, the owning command reconciles due support in its existing transaction. If support already ended, it commits/returns the actual CLOSED/VISITOR_ACCESS_ENDED (or own natural EXPIRED) result without a manual-ending record or new withdrawal/removal cooldown. Version/authority/password checks still apply. If support crosses its deadline during later manual-operation SQL, the final support check rolls that operation back. UI reports the actual reconciled state rather than claiming the requested manual action occurred.

`/servers` supports an explicitly inspected qualified visitor target and displays original entitlement eligibility. `/server-rules` displays visitor-origin closed applications and immutable entitlement provenance/nonconversion after promotion. Escaped native controls, exact versions/confirmation, current-rule acceptance, no retry/storage/return replay remain in place. Local ACTIVE storage is explicitly distinguished from current qualification and physical game execution.

## Executed evidence —2026-10-17–18

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
