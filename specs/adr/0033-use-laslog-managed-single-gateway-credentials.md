---
status: accepted
---

# Use LASLOG-managed single gateway credentials

On 2026-10-26 the user selected the simple first scheme after reviewing service identity and rotation: LASLOG issues a separate random credential for each gateway; replacing it immediately invalidates the old credential, without overlapping keys. This is distinct from a human SSO login and from gameplay admission.

## Decision

2026-11-03 amendment: [ADR-0038](0038-discover-gateway-endpoints-and-bind-business-servers.md) replaces normal manual target-scope configuration with gateway endpoint discovery and explicit human business binding. Empty gateway registration is supported; inventory-managed scope derives from bindings. The credential/security decision below remains unchanged.

- Each Velocity instance has a stable non-human gateway ID and its own 256-bit random Bearer secret. Only a domain-separated keyed verification digest and its key ID are persisted.
- Platform Administrators manage gateways, their allowed managed-server set, and credential issuance/rotation/revocation through current browser authority, initiating-login recent password, explicit confirmation/reason and version checks. Server Administrators cannot manage these credentials.
- At most one credential generation is active. Rotation keeps gateway identity, increments generation/revision and atomically replaces its digest. Revocation is terminal for that gateway; a new registration receives a new ID.
- Secret delivery is first-response-only. Idempotent replay returns metadata, never the plaintext secret or a new secret. Lost delivery requires an explicit versioned rotation.
- Service requests authenticate over HTTPS using the credential, derive gateway identity from it, and recheck current gateway/generation/scope in the owning transaction. A previous authentication result or receipt never bypasses current revocation. Browser cookies and SSO identity tokens do not authenticate the service API.
- Allowed server scope limits gateway requests, not player access. Registration, native evidence, browser confirmation, current account state and per-target admission remain separate requirements.

## Consequences

Updating the plugin to a replacement key may briefly interrupt service calls. Credential rotation is not an automatic mass-disconnect instruction. No automatic key overlap, renewal or human impersonation is introduced. Domain-key backup/rotation and production TLS provisioning remain operational responsibilities. Other routing/lifetime/native-commit decisions are unchanged.

See the [implementation contract](../minecraft-gateway/gateway-service-credentials-contract.md).
