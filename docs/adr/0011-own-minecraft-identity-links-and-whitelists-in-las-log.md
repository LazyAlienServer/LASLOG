---
status: accepted
---

# Own Minecraft identity links and server whitelists in LAS LOG

SSO owns and authenticates accounts, while LAS LOG owns verified Minecraft UUID links, account-level server whitelist entitlements, server bans, and final Minecraft access decisions. Velocity supplies a server identifier and Minecraft UUID to LAS LOG; LAS LOG resolves the UUID to the stable SSO subject and evaluates the account's access without making SSO responsible for Minecraft or server business data.

## Considered Options

- Storing UUID links and server whitelists in SSO was rejected because it would make the identity provider own Minecraft-specific business state and couple SSO to server approval and moderation rules.
- Treating the UUID itself as the whitelist subject was rejected because whitelist approval belongs to the account and should apply consistently across its currently linked Minecraft identities.

## Consequences

- SSO does not store or resolve Minecraft UUIDs; it supplies authenticated stable subjects when LAS LOG creates or changes an identity link.
- Velocity and other Minecraft components authenticate as dedicated service principals and request the final access decision from LAS LOG using server ID and UUID.
- A whitelist entitlement is keyed by SSO subject and server, while the server's concrete UUID whitelist is a rebuildable projection.
- The login gateway delivers a five-minute, single-use, opaque binding link tied to the observed UUID and active gateway session. Use, expiry, or termination of that session invalidates the challenge; LAS LOG never trusts an unsigned UUID query parameter as binding proof.
- A UUID has at most one active identity link. Unlinking requires step-up SSO authentication, immediately removes access inherited from the former principal, and disconnects affected sessions. Rebinding has no cooldown but requires authenticating as the new principal and completing the gateway challenge again; it never transfers the former principal's whitelist, bans, roles, or other authority.
- Persistent Minecraft identity links apply only to authenticated premium UUIDs. An offline-mode player completes the browser challenge on every login and receives a single-use, short-lived join pass bound to that gateway connection, server, observed UUID and username, and SSO principal; no durable offline UUID link is created.
- One SSO principal may authorize multiple concurrent offline connections, but every connection requires its own challenge, join pass, access decision, and audit record; a pass can never be shared between connections.
- An authenticated offline identity session lasts for its gateway connection rather than one backend server. Every backend-server transition obtains a new LAS LOG access decision for the target server without another browser login.
- Ordinary browser sign-out does not terminate established Minecraft connections. User-requested global sign-out, security password reset, observed account deactivation, server ban, whitelist removal, and explicit session termination revoke the applicable active connections immediately; an SSO or LAS LOG outage alone does not.
- SSO state-change notifications invalidate LAS LOG's account-state cache immediately. A cached active state is usable for at most one minute; when it is absent or expired LAS LOG queries SSO, and if SSO is unavailable it denies new joins without disconnecting players merely because of the outage.
- Permanent SSO account deletion removes that principal's active Minecraft identity links, whitelist entitlements, and server bans. A later SSO subject is a new principal that may bind the UUID through the normal challenge and inherits none of the deleted principal's authority or punishment; retained audit evidence does not itself enforce access.
