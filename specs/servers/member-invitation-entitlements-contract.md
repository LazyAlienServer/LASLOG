# W07-L Member invitations with independent server entitlements

[W07-P](../platform/business-text-retention-contract.md) governs the seal's shared reason across every attached server/source and exact pending renewal. One ended/deleted server cannot clear another live attribution. Once eligible, source details explicitly flag nullable `invitation.reason` with a current representation tag, preserving issuer/consent/source references and terminal redemption/nonrevival semantics. Earlier always-present text descriptions apply only before eligible expiry.

- Date: 2026-10-20
- Status: local implementation and acceptance verified; physical game/live SSO/full W07 remain open
- Baseline: V32 / `w07-l1` /41 definitions; V1–V31 unchanged
- [中文](../zh-CN/servers/member-invitation-entitlements-contract.md)

Platform administrators may attach1–10 exact ACTIVE managed servers with published rules to a single-recipient MEMBER_INVITATION. The user confirmed recent initiating-login15-minute password evidence for signing. Required reason/confirmation and inspected server revisions bind issuance; optional entitlement expiry is absolute microsecond UTC, independent of the invitation7-day default/30-day maximum. Configuration is sealed/immutable, canonical and receipt-bound. Basic/member-without-attachments/scoped-visitor contracts remain distinct; arbitrary capabilities or server administration cannot be attached.

Verified invitation inspection returns immutable server IDs/expiry and a purpose-limited view of each usable server's current rules/name/revision. It is available only inside the validated token/account/target/current-session flow, including an unentered prospective member; no general server/content audience is widened. Unavailable/archived/expired-offer scopes return safe unavailable metadata without private current rules. Before first redemption the recipient explicitly confirms every attached server's current exact rule ID/version/server revision. Publication changes require fresh inspection/consent; no client eligibility or grantor claim is trusted.

Redemption establishes membership and own immutable rule acceptances, adds one independent MEMBER_INVITATION entitlement/source attribution per attached server, consumes one place and writes required audit/notification intents in one transaction. Existing visitor/member sources are not skipped, extended, shortened, overwritten or converted. A pending application, ban, archived/unavailable server, expired configured entitlement, stale consent or any required write/final deadline failure rejects the whole first redemption without membership/capacity/half-grants. PAUSED intake does not block this governed grant. The accepting actor is not impersonated as the administrative grantor: the sealed issuer/reason/invitation and actual accepting consent are separate immutable evidence.

Existing members still get already-member/no-consumption and no attached grants; repeated completed redemption returns original membership/time/source references only, never re-promotes or revives/extends a terminal source. Invitation revocation/expiry affects future redemption only. Existing terminal application outcomes and per-source lifecycle/aggregation remain unchanged. No added password step-up for the receiving person's ordinary explicit acceptance.

API additions: signing MEMBER_INVITATION may supply `serverEntitlements:[{serverId,expiresAt,expectedServerRevision}]`, `reason`, `confirmed:true`; inspect/detail add `memberServers`; redeem optionally supplies exact `serverConsents:[{serverId,rulesId,rulesVersion,serverRevision}]`. Empty attachment/consent arrays cannot bypass a sealed offer. Replies are no-store envelopes, no detached ALLOW. Source details expose immutable invitation/grantor/consent attribution, not bearer. Existing source/private-record scopes, exact versions, bans, archive, recent-password isolation and final-SQL checks remain. Frontend has dedicated explicit attached-member signing and per-server consent, without automatic retry/storage/return replay.

This implements local independent entitlements, not gateway admission or physical game ACK. Permanent deletion/suppression/retention/reminders/content/live SSO-host and complete W07/M2 remain owning follow-ups.

## Executed evidence —2026-10-20

See the [stage implementation record](../implementation/servers/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
