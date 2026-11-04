# ADR-0024: Re-establish Local Browser Login after Initial Backend Restarts

- Date: 2026-10-02
- Status: Accepted product decision; W02-A/B internal generation/token storage verified, browser/SDK acceptance pending
- Amends: the initial D1 cross-restart browser-session persistence proposal

## Decision

For the initial single-instance LASLOG BFF, restarting the business process ends its old local browser login state. The user completes a new top-level SSO Authorization Code + PKCE flow. An independently valid SSO session can permit ordinary login without password entry; this does not transfer the former local session's fifteen-minute recent-password window.

Restart discards old local authenticated-session/authorized-client associations, unfinished login and reauthentication transactions, and local step-up evidence. An old Cookie or callback cannot restore them. If local session state is stored durably, the implementation must still invalidate the preceding process generation before accepting traffic; merely losing an in-memory logout index is insufficient.

## Considered Options

- Preserve browser login across restarts using persistent sessions, authorized clients and revocation indexes: deferred because the user accepted a new SSO round trip for the initial deployment, reducing the first integration's state-management scope.
- Restore login while dropping its logout/revocation index: rejected because stale sessions would be usable without a complete revocation path.

## Consequences

- Session ownership and single-flight refresh remain mandatory during process uptime; B1 cannot be resolved by clearing sessions only at restart.
- Durable token-revocation work, replay/receipt rules, monotonic service-access versions, lifecycle cleanup and audit remain separate contracts. Choosing login loss does not authorize losing already accepted security work or resetting security clocks.
- SSO's own JDBC sessions and password-challenge persistence are unchanged. Business restart is not global SSO logout and does not change roles, membership or whitelist authority.
- This browser-session decision does not define Minecraft disconnect/reconnect behavior during a LASLOG outage; D3's established-session availability rules remain authoritative.
- Reauthentication after the new local login still requires a correlated SSO password flow; ordinary callback/refresh cannot silently rebuild high-risk evidence. No pending command is automatically replayed.
- Acceptance covers old Cookie/callback rejection, new login with and without an active SSO session, cleared recent-password evidence, runtime multi-session isolation and durable security-work recovery. Multi-instance and optional restart-preserved login remain later work.

## Implementation evidence — 2026-10-09

B2026-10-12 V9/realPG restart removes pending-consumed, oldgeneration/callback cannot fill newlogin/noordinary-login-refresh assurance.243/211PG/frontend27+17, actualSSO/TLS pending,[contract](../w04-password-evidence-contract.md), historical below.

Update 2026-10-11: W02-C staged public-SDK repository/lifecycle adapter verifies old-binding refusal, ID rotation, HttpSession destruction/local logout and atomic initial/fault recovery. Normal89 plus isolated22 SDK/PG tests =111/zero skips; staged classes remain outside foundation runtime. Real Cookies/callbacks/password evidence and durable back-channel/worker/browser acceptance remain pending; restart-login policy is unchanged.

W02-D then adds22 real HTTP/PG refresh cases, including restart during HTTP and late-result custody without login restoration; isolated SDK44 + normal89 =133/zero skips. It uses the accepted lost-result residue baseline, not historical RT compensation. Runtime/real browser/back-channel/worker acceptance remains pending.

W02-E adds V7 durable sid invalidation guards and replay leases/receipts that survive restart independently of login. Twenty-five PG cases include restart barrier/receipt continuity and refusal of old/late login; current isolated69 + normal89 =158/zero skips. Browser authentication is still not restored; worker/cleanup and live SSO/old-Cookie/callback/password-evidence acceptance remain pending. Applied V1–V6 were not modified.

W02-F adds V8 durable known-token sink/worker/maintenance, preserving original client identity and pending source material across restart without restoring login.36 new HTTP/PG cases bring isolated105 + normal89 =194/zero skips (168PG); stale leases and result/import/cleanup faults do not claim remote success or revive local authorization. Runtime scheduling/browser/history-retention/operational tooling remain follow-ups. Historical RT compensation is still deferred; V1–V7 unchanged.

[W02-A/B](../w02-security-state-contract.md) implements V4–V6 internal generation/session/encrypted custody, refresh intent/CAS and result receipts. Startup atomically ends old local records, queues encrypted material and publishes a new generation; stale store instances cannot reload or write it. Faults latch local invalidation, preserve recovery material and never restore usable authorization. Eighteen W02-A plus 17 W02-B cases pass in the current 88-test backend build, zero failures/errors/skips. This verifies storage semantics only; actual HttpSession/callback/password-evidence invalidation, SDK adapters/replay/worker and browser login remain pending. No route or role is granted.

The user-returned SSO `.20261009.2` review confirms that consumed predecessor RT revocation cannot currently clean up the successor family. On 2026-10-11 the user accepted bounded remote residue and deferred that enhancement: local restart invalidation and durable known-token retries remain required, while unknown remote cleanup is recorded rather than claimed. Historical RT compensation is not a runtime/release prerequisite. See [SSO-02 §3.2](../sso-integration-handoff.md#32-sso-02-acceptance-refinement-lost-refresh-result). The restart policy and business permission rules are unchanged.
