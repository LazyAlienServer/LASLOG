# Platform administrators inherit all business authority

W07-F clarification (2026-10-16):[direct entitlement extension](../servers/extension-cooldown-contract.md) uses the same current target/scope/version/reason/confirmation/audit checks under platform inheritance or scoped administration, with no added password. Early application-cooldown ending is separately platform-reserved (`server.whitelist_cooldown.end`), with original-login recent password and exact checked source digest; server administrators do not receive it. Neither operation accepts rules for another person, creates membership or bypasses bans.

Platform administrators automatically possess every LAS LOG business permission across every management scope, in addition to assigning and revoking administrative roles. The small team accepts the larger compromise impact of this role in exchange for simpler operations and the ability to resolve cross-scope incidents without first creating additional assignments.

## Considered Options

- Separating platform administration from scoped business authority was rejected because it would require additional assignments before platform administrators could handle routine cross-scope support and incidents.

## Consequences

- Granting or using the platform-administrator role is a highest-risk action and requires strong confirmation, reauthentication, and complete audit history.
- A compromised platform-administrator account affects every server, project, and global operation.
- Scoped assignments remain the normal authority source for all non-platform administrators.
- LAS LOG maintains at least one platform administrator; ordinary administration cannot remove the last active one. Administrators use independent accounts, without a V1 MFA requirement; shared credentials remain prohibited.
- Any current platform administrator may independently grant or revoke another after recent SSO password authentication and a recorded reason, per ADR-0023. The change takes effect immediately, notifies every administrator and retains permanent minimal audit evidence; the final administrator is protected from ordinary removal.
- SSO account deletion is not an ordinary LAS LOG administrator removal and cannot be vetoed by the platform-administrator assignment. If it eliminates the final usable platform administrator, the host-authorized recovery process restores administration without transferring authority automatically.

## Local implementation evidence — 2026-10-12

[W07-B](../servers/rules-acceptance-contract.md) adds a distinct own-participant consent path: administrative inheritance never accepts rules for another principal or bypasses participant member/visitor audience. A personal acknowledgement is not whitelist/game authority. New published text alone does not invalidate existing entitlements under the confirmed policy.

Latest [W07-A](../servers/server-management-contract.md) verifies actual server management inheritance without a redundant server assignment. Current eligibility/member/admin, exact scope, suspension, deadlines, version/confirmation/audit remain required. Per the2026-10-14 user decision, ordinary inherited profile/rules/link editing does not additionally require recent password; create and administrator appointment/removal do. This clarifies operation-specific reauthentication, not an inherited bypass.497 local tests/zero skips,428PG+6Linux;frontend64+64. Full content/player/game/lifecycle authority remains owning follow-ups.

[W05-C](../platform/administrator-governance-contract.md) implements existing-member appointment/revocation with current SSO/admin authority, original-login recent password, reason/confirmation and expected platform revision. Exclusive gate/current snapshots preserve a usable administrator in concurrent/self-removal cases. V12 permanent minimal identity/action/revision evidence is separate from two-year reason; notification intents commit atomically. Invitation authority rechecks reductions. Local PG/BFF/browser pass; notification delivery, remaining cleanup/governance and real SSO/TLS remain open. Assignment does not introduce inherited server/project/content APIs.

[E](../platform/access-governance-contract.md) extends last-usable protection to suspension/demotion. Suspend preserves assignment but removes usability; demote revokes it with permanent minimal history. Frozen/uncertain other admin cannot justify removal. Cleanup/audit-outbox failure rolls back; inheritance never bypasses suspension. Future domain/game/realSSO remains open; D supplies local notification delivery.

[W06-C](../platform/authorization-catalog-contract.md) shares current platform source checks and ordinary-admin known-target explanations. Stored role flags alone do not qualify an unentered/suspended/terminal/nonmember subject. A CANDIDATE explanation preserves concrete password/confirmation/target/version/last-usable/audit checks. Its resource path is explicitly VISITOR only; a refused visitor path does not redefine member/owner/platform-admin resource inheritance. Actual domain authorization adapters remain pending.470 local tests/zero skips,401PG+6Linux and frontend55+54 verified; no new role or inherited Recovery authority.
