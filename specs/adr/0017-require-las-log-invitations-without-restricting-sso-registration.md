# Require LAS LOG invitations without restricting SSO registration

Every person's first LAS LOG entry requires a LAS LOG-issued onboarding invitation that establishes either a platform visitor or platform member relationship after successful SSO authentication. The invitation controls LAS LOG onboarding only: SSO remains the independent authority for account creation and may continue serving Minecraft, AlienCommons, Stratum, and other clients without LAS LOG approval.

## Considered Options

- Automatically onboarding every valid SSO principal as a LAS LOG visitor was rejected because possession of a shared identity must not imply admission to this internal platform.
- Requiring a LAS LOG invitation before creating an SSO account was rejected because it would make one business service control identity availability for unrelated first-party services.
- Creating separate LAS LOG credentials was rejected because it would duplicate authentication and break the SSO boundary.

## Consequences

W07-L clarification (2026-10-20): [attached-member invitation entitlements](../servers/member-invitation-entitlements-contract.md) retain single-recipient membership consent and add independent server sources under ADR-0028, not arbitrary permissions or administrative roles. The user confirmed recent initiating-login password for signing. Verified-token/current-account/target-bound prospective-rule inspection is restricted to offered usable servers, including unentered recipients, and never broadens content audience. Explicit exact current per-server consents, membership/all sources/capacity/required effects are atomic; bans/pending/archive/deadlines/stale rules refuse the whole first redemption. Existing sources are not converted/overwritten, already-member acceptance consumes nothing, repeated redemption does not re-promote or revive rights. V32 local753/zero skips plus133unit+132browser verify this boundary; the older W05 evidence below is historical and physical game/live SSO remain open.

W05-A2026-10-12 implemented the basic/member invitation subset under its [contract](../platform/entry-invitation-contract.md): current SSO/login/administrator gates, explicit entry, target/capacity/unique receipt/single-secret delivery, without auto-onboarding or admin seed. W05-B–G subsequently supplied local host/platform/assignment governance; [W05-H](../platform/scoped-invitation-contract.md) now adds sealed scoped visitor snapshots and all-or-nothing redemption with independent source assignments and historical nonrenewing receipts. Current local evidence396/zero skips,340PG+6Linux/frontend52+50. Production resource owners/member-attached server rules, full lifecycle and real SSO/target-host acceptance remain pending; confirmed business policy is unchanged.

- A valid SSO identity without a valid onboarding invitation cannot establish its first LAS LOG profile or platform relationship.
- People without an SSO account may register through SSO while following an invitation, then return to redeem it.
- A member invitation is single-recipient and single-use. A bounded visitor access link may admit multiple distinct SSO principals and may also add or extend safe visitor access for an existing LAS LOG principal without changing their platform relationship.
- Each redemption binds an independent result to the authenticated immutable SSO subject, and no invitation is needed for later ordinary login.
- An existing visitor becomes a platform member only by accepting a single-recipient member invitation; this preserves explicit participant consent while keeping the same LAS LOG profile and independently scoped access assignments.
- Only platform administrators issue LAS LOG onboarding invitations; scoped server and project authority cannot admit a new person to the platform.
- V1 targets invitations only to principals already known to LAS LOG. It does not reuse SSO's human-administrator user-search API or make LAS LOG platform administrators into SSO administrators; unknown new users receive untargeted invitations unless SSO later exposes a dedicated least-privilege lookup contract.
- Platform membership, visitor status, server access, project membership, and administrative roles remain independent LAS LOG business facts.
