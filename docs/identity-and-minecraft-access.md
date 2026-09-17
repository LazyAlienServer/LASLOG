# Identity and Minecraft Access

## Responsibility Boundary

- SSO owns registration, credentials, authentication, sessions at SSO, MFA, and authoritative global account lifecycle.
- LAS LOG identifies a person by SSO `(issuer, sub)` and owns the LAS LOG profile, platform relationship, business roles, Minecraft identity links, whitelist entitlements, bans, and access decisions.
- SSO tokens prove identity only. LAS LOG never treats token roles, permissions, Minecraft UUIDs, QQ identifiers, project data, whitelist state, or bans as business authority.
- LAS LOG does not read or write the SSO database. Integration uses supported OIDC and controlled service APIs.

## LAS LOG Session Boundary

- The LAS LOG backend acts as its own confidential relying party and establishes its own host-scoped secure session after SSO authentication.
- Browser code does not store reusable SSO or LAS LOG bearer tokens in local storage.
- LAS LOG self-service may display and end LAS LOG sessions and Minecraft connections, but it does not manage SSO sessions.
- Back-channel logout ends relevant relying-party sessions but does not replace authoritative account-state synchronization.

## Premium Minecraft Identity Binding

- The game gateway observes the active premium UUID and requests a short-lived Minecraft Binding Challenge from LAS LOG.
- The gateway sends the resulting marked link to that active player connection.
- The player opens the link, authenticates through SSO, and confirms binding in LAS LOG.
- LAS LOG binds the UUID to the authenticated authorization principal only after validating the challenge, its server and connection context, expiration, and single-use state.
- Later premium logins are evaluated from the presented server and UUID against the current LAS LOG identity link and server-access state.
- Rebinding requires unlinking the UUID and completing a new challenge while authenticated as the new LAS LOG principal. Username is never the identity key.

## Offline Minecraft Access

- An offline player does not create a persistent UUID-to-SSO binding.
- After gateway initiation, the person authenticates to LAS LOG and receives a short-lived, single-use Offline Join Pass for that gateway connection and target server.
- Every target-server admission receives a fresh authoritative decision. Moving between backend servers does not reuse a decision for another server.
- One principal may hold multiple concurrent offline connections. Each connection is independently identified, authorized, recorded, and terminable.
- IP address and random browser-session signals may support anomaly detection but never prove device identity or silently become authorization rules.

## Minecraft Access Decision

For a normal admitted connection, LAS LOG evaluates current identity and account state, target managed server, effective whitelist entitlement, applicable server ban, visitor support assignment where required, and other active restrictions. The gateway receives a short-lived decision and reason suitable for enforcement but never receives broader user or authorization data than needed.

For a Platform Visitor, an effective `server.access.qualify` assignment is a prerequisite for applying for or retaining a whitelist entitlement. It is not itself an entitlement and does not permit entry. The effective entry condition remains:

```text
current identity or offline session
+ SSO and LAS LOG access allowed
+ effective server qualification
+ no applicable server ban
+ visitor support assignment when the principal is a visitor
= allow
```

## Gateway Service Principals

- Every gateway authenticates through a dedicated non-human Service Principal limited to its managed server.
- Gateway capabilities are limited to creating binding challenges, requesting access decisions, reporting connection lifecycle and permitted source signals, and executing disconnect instructions for connections owned by that gateway.
- Gateway credentials are never shared with human accounts, browser clients, or another integration.
- Platform Administration creates managed servers, appoints Server Administrators, and rotates gateway credentials. Server Administrators cannot delegate their role or rotate service credentials.

## Sessions, Disconnects, and Audit

- LAS LOG records every binding challenge, offline pass, access decision, resulting connection, and known disconnect independently.
- Users may inspect and end their own Minecraft connections.
- A Server Administrator may inspect and end connections only for their server and must record a reason for administrative termination.
- Platform Administrators may act across servers subject to audit and restricted evidence rules.
- Full IP addresses are access-restricted and retained for at most 30 days. Ordinary access records and minimized source signals are retained for 90 days; evidence promoted to a security incident may be retained for two years.
- LAS LOG imposes no fixed per-account concurrent-connection limit in V1. Abnormal concurrency produces rate limits, user notifications, or administrator alerts rather than an automatic ban.

## SSO Account-State Propagation

- SSO is authoritative for whether a principal may use first-party services.
- SSO lifecycle changes use durable, retryable delivery. LAS LOG applies observations idempotently and in version order and queries the authoritative SSO service-access endpoint when an observation is absent or expired.
- A running LAS LOG service enforces an SSO denial within at most one minute. Once observed, LAS LOG invalidates local sessions and authorization caches and disconnects affected Minecraft sessions.
- A service outage does not extend expired identity state. Protected operations fail closed when current state cannot be confirmed, while already established Minecraft connections are not disconnected solely because LAS LOG storage is temporarily unavailable.
- Deactivation and deletion-pending are reversible restrictions and preserve LAS LOG relationships. Permanent SSO deletion terminalizes the LAS LOG principal and applies the deletion and attribution rules defined by each business domain.

## Still Open

- Concrete OIDC callback, session-cookie, lifecycle-event, reconciliation, gateway, and disconnect API contracts.
- Persistence schemas, cryptographic credential storage, rate-limit values, timeout values not already fixed by business rules, and acceptance tests.

