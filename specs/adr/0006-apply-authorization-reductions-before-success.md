---
status: accepted
---

# Apply authorization reductions before reporting success

LAS LOG permits newly granted authority to take up to one minute to become usable, but a successful LAS LOG-owned revocation, scope reduction, or ban must prevent every new request from exercising the former authority. This asymmetric rule accepts a small usability delay for grants while refusing the security risk of stale local authority after access has been reduced; SSO-owned account-state changes follow the bounded cross-service propagation rule in ADR-0015.

## Considered Options

- Requiring every authorization decision to read authoritative storage was rejected because it would add latency, load, and a central availability dependency to every request.
- Allowing every change to rely only on a one-minute cache lifetime was rejected because a removed administrator could continue performing sensitive actions during that interval.

## Consequences

- Authorization caches may serve a newly granted assignment late, but never beyond one minute.
- Reductions actively invalidate affected cached authority and are not reported as successful until new requests can no longer use it.
- Assignment expiration is evaluated from its recorded end time and does not depend solely on cache expiry.
- Permanent deletion, ownership changes, and administrative-role grants recheck authoritative permission immediately before execution.

## Local platform implementation evidence — 2026-10-13

W09-H/ADR-0037:[closure/outage contract](../minecraft-gateway/native-closure-recovery-contract.md) preserves existing gameplay on LASLOG network unavailability,refuses new entry/transfers,and leaves undelivered restrictions pending without a finite outage enforcement promise. Three real proxy kills recover only forced observed close evidence;uncaptured close stays pending. V43 separates business-end strings from independently accepted physical closure;neither restart nor DB END is an ACK. This clarifies pending versus successful enforcement rather than relabelling the outage as success.

W09-G2026-10-29:[source-wide execution reporting](../minecraft-gateway/game-reduction-reporting-contract.md) extends pending/status to delivered human reductions and tests actual active native/Paper termination for eight additional origins. Scope aggregates include cascade/prior unresolved work and are not single-operation success receipts. A revoked gateway's401 never proves physical enforcement;its commands stay pending. Opaque owner retention prevents false clean subject status after private detail deletion.

2026-10-29 [W09-F](../minecraft-gateway/gateway-execution-command-contract.md)/ADR-0036 adds same-transaction durable commands,exact-owner version floors and physical-close evidence-backed receipts. Entitlement endings return202/ENFORCEMENT_PENDING until execution;separate authorized status reads do not change detail ETags. Actual10/96 native/Paper matrix blocks E's held old ALLOW,terminates affected active gameplay and replays a lost ACK. This closes the tested delivered-owner seam,not every production/liveness/restore boundary;undelivered work stays pending.

2026-10-28 W09-E proves the distinction with actual native/Paper:committed source reduction makes exact ALLOW replay409,but a previously issued timely reply delivered later still reaches Paper. This predecessor experiment does not relax this ADR; [durable execution](../minecraft-gateway/gateway-execution-command-contract.md) covers reductions delivered to the owner. Persistent owner fences/in-flight disposition/physical ACK and pending mutation reporting remain required;SQL success/current reads alone are insufficient.

[W07-H](../servers/ban-appeal-contract.md) applies independent server bans and exact pending-application SYSTEM rejection under the same exclusive platform gate as submission/approval/direct grants/extensions. The current BanPolicy is checked within those owning commands; a cooldown waiver or stored entitlement cannot bypass it. Required audit/notification intent failures roll back the restriction and dependent application effect together; later delivery failure never reopens a committed restriction. Direct time checks and an independent bounded expiry worker enforce expiry; lift/ACCEPT must finish before the original ban deadline and recheck scope/SSO/original-login password. Ban/appeal history survives member demotion; no local success proves physical game disconnect/admission ACK.

[W07-G](../servers/renewal-contract.md) reuses the exclusive platform gate for renewal submission/review/withdrawal and manual-ending cleanup. Before-expiry approval rechecks the original deadline after all SQL; naturally expired records are never revived, replacement gets a new ID. Administrative removal/surrender closes pending renewal with required SYSTEM evidence in the same transaction; required effect failure rolls back both ending and closure. Demotion closes all pending initial/renewal applications before ending related member entitlements/roles. Notification delivery is independent and supplies no game ACK.

[W07-F](../servers/extension-cooldown-contract.md) extends the same exclusive platform-gate serialization to direct extension and exact cooldown-source ending. Extension must commit before the original expiry even when the new expiry is indefinite; final SQL crossing role/SSO/old-expiry deadlines rolls back. Cooldown ending pins exact source IDs/digest/server version/current-login password and source deadlines; later equal-time sources cannot inherit the waiver. Existing expiry/demotion owners use current extended facts, preserving original approval/grant history. No local result proves physical game ACK.

[W07-D](../servers/whitelist-review-contract.md) adds unconditional member-entitlement cleanup. Direct deadline checks prevent expired use independently from the bounded SYSTEM worker. Demotion ends every ACTIVE member-held entitlement (already due→EXPIRED, others→MEMBERSHIP_REMOVAL), with resource/platform revisions and required history/audit/intents in the same transaction. Failed entitlement cleanup rolls back membership, pending applications and roles. APPROVED history remains immutable; no local effect is a physical game ACK, and game consumers must integrate real execution fences before admission is enabled.

[W05-E](../platform/access-governance-contract.md) serializes suspension/demotion with exclusive PG platform gate. Existing entry/invitation/admin/recovery/inbox and auth/password/callback re-read restrictions; subsequent local use cannot rely on role-cache TTL. Demotion revokes admin/registered responsibilities before visitor commit. Revision/resource/digest/password-SSO expiry/audit-outbox and cleanup postconditions share transaction; missing/remaining responsibilities roll back. This proves implemented local routes only; future scopes/game termination/ACK/inactive lifecycle retain owning gates.

[W06-C](../platform/authorization-catalog-contract.md) pins current platform/profile and actual visitor-resource proof for explanations, using the same release source/admission/effective-support predicates as actual services. PostgreSQL gate-wait tests show removed admin authority cannot appear as candidate after reduction; profile-row waits crossing SSO freshness cannot return candidate. Independent poll.read removal and grant expiry/revocation immediately remove matching visitor support while preserving overlaps. Public recheckAt/version metadata is display, never a cached execution permit. No revision cache or game ACK is inferred from this slice.

[W07-A](../servers/server-management-contract.md) registers the actual `servers` responsibility owner even with HTTP disabled. Multi-server member demotion ends every delivered role with server/platform revisions, immutable history and required intents before success; any failure rolls back membership and all scopes. Expiration is enforced at use and after role-read/final SQL work independently of the bounded SYSTEM reconciliation worker. Ordinary scoped editing cannot commit after role expiry; list/detail cannot return a role that expired during its read. This proves delivered local management only, with no physical game ACK.

[W07-C](../servers/whitelist-application-contract.md) adds an unconditional `server-applications` participant. Demotion closes every pending application and required SYSTEM history/intents before membership reduction succeeds; missing/changed application impact or notification/cleanup failure rolls back the membership and application rows. Paused intake rejects only new submit, while own withdrawal remains an explicit reduction-independent command. Submit/withdrawal recheck exact rules acceptance, intake, cooldown, ownership and deadlines after final SQL; no application success implies entitlement or game admission.
