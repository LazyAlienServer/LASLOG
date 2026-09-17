# Require LAS LOG invitations without restricting SSO registration

Every person's first LAS LOG entry requires a LAS LOG-issued onboarding invitation that establishes either a platform visitor or platform member relationship after successful SSO authentication. The invitation controls LAS LOG onboarding only: SSO remains the independent authority for account creation and may continue serving Minecraft, AlienCommons, Stratum, and other clients without LAS LOG approval.

## Considered Options

- Automatically onboarding every valid SSO principal as a LAS LOG visitor was rejected because possession of a shared identity must not imply admission to this internal platform.
- Requiring a LAS LOG invitation before creating an SSO account was rejected because it would make one business service control identity availability for unrelated first-party services.
- Creating separate LAS LOG credentials was rejected because it would duplicate authentication and break the SSO boundary.

## Consequences

- A valid SSO identity without a valid onboarding invitation cannot establish its first LAS LOG profile or platform relationship.
- People without an SSO account may register through SSO while following an invitation, then return to redeem it.
- A member invitation is single-recipient and single-use. A bounded visitor access link may admit multiple distinct SSO principals and may also add or extend safe visitor access for an existing LAS LOG principal without changing their platform relationship.
- Each redemption binds an independent result to the authenticated immutable SSO subject, and no invitation is needed for later ordinary login.
- An existing visitor becomes a platform member only by accepting a single-recipient member invitation; this preserves explicit participant consent while keeping the same LAS LOG profile and independently scoped access assignments.
- Only platform administrators issue LAS LOG onboarding invitations; scoped server and project authority cannot admit a new person to the platform.
- V1 targets invitations only to principals already known to LAS LOG. It does not reuse SSO's human-administrator user-search API or make LAS LOG platform administrators into SSO administrators; unknown new users receive untargeted invitations unless SSO later exposes a dedicated least-privilege lookup contract.
- Platform membership, visitor status, server access, project membership, and administrative roles remain independent LAS LOG business facts.
