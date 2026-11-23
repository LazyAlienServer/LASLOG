# LAS LOG V1 Scope

## Goal

Deliver the first usable LAS LOG release around SSO-backed identity, Minecraft access management, project collaboration, and the minimum governance needed to operate those capabilities safely.

## Included

V1 does not require MFA. Existing step-up gates use recent SSO password authentication under [ADR-0023](../adr/0023-use-password-reauthentication-without-mfa-in-v1.md), without changing business authority, host confirmation or audit requirements.

- SSO sign-in and account-state integration
- Personal LAS LOG profile
- Minecraft identity-link and account-state display
- Gateway-verified premium Minecraft identity and configurable restricted Paper/Limbo waiting for binding and offline browser authentication
- Server whitelist application and management
- Server-scoped bans, access decisions, and active-session management
- Project creation, membership, roles, ownership, archive, suspension, and permanent deletion
- Works management
- Platform, server, and project announcements
- Polls
- Platform, server, and project authorization administration
- Notifications required by included business flows
- Audit, recovery, retention, and deletion controls required by included business flows

## Excluded

- Unique user mailboxes and general SMTP mailbox service
- Draw-and-guess game
- Large-resource uploads and object-storage-backed file distribution beyond the existing bounded attachment model, including the proposed 2–10 GB file capability
- Project-to-managed-server association, server project directories, and project-to-game-server integration

The exclusions apply to V1 only and do not prohibit later independent design and delivery.

## Design Order

Each included business area is designed in this order:

1. Resource ownership and scope
2. Participants and roles
3. Lifecycle and state transitions
4. Permission matrix
5. Conflicts, failures, and exceptional cases
6. Audit and notification requirements
7. API and persistence contracts
8. User interaction and acceptance criteria

Whitelist management is the first business area to complete.
