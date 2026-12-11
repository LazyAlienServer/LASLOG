# C2 independent browser sessions

[中文契约](zh-CN/web-security/independent-browser-session-contract.md) · [Deployment and recovery](../docs/operations/independent-browser-sessions.md)

C2 changes how an explicitly enrolled LASLOG relying party (RP) authenticates an **existing browser login**. The default remains `legacy`. The independent mode binds a new OIDC login to verified issuer, recipient, subject, `sid`, epoch, browser and LASLOG process generation. The initial signed participation must cover the login's full absolute lifetime. An old cookie, a successful callback alone, an OAuth access/refresh token or another login cannot establish, extend or restore this login. Ordinary authenticated use in independent mode does not depend on refreshing OAuth credentials. Resource-oriented OAuth clients keep their own token requirements.

## Activity and deadlines

When a request authenticates as an established browser login, it counts for that exact login, including reads, session queries, polling, prefetch and automatic refresh. A later authorization denial, validation failure or business rollback does not undo that activity. Anonymous requests, pre-authentication Origin/CSRF rejection, static assets, public health endpoints, service identities and background jobs do not count. Callback binding checks and business commit checks are not additional activity. No new client signal or keepalive endpoint is required.

Admission checks the original generation, identity, binding, revocation fence and both deadlines under the existing locks. Equality with either deadline is expired. Renewal is persisted at most once every **five elapsed minutes per login** (not by wall-clock buckets), and only the committed idle deadline reaches the SDK. This can expire a login less than five minutes before exact last-access expiry; there is no grace period. Activity cannot exceed the original absolute deadline. Restart ends the previous process generation's login and password proof. An opt-in persistent cookie's issued/rotated Max-Age cannot exceed the remaining original absolute lifetime.

## Security state and authorization

| Operation | Authority |
| --- | --- |
| Self profile and notifications, eligible community reads, entry status, own browser login inventory and exact logout; ordinary work/project use, poll participation, own rules acceptance and whitelist applications | Current RP login and the owning service's current business state; an OP outage alone is not a denial. Membership, initialization, suspensions, permission, versions, CSRF and target-specific restrictions still apply. |
| Governance, inherited platform review, invitation issue/redemption and attachment activation, sensitive material, privilege/ownership changes and deletion governance | Preserve the relevant current SSO authority and target checks; fail closed if unavailable. Keep recent password proof (15 minutes from SSO authentication, bound to the initiating login), confirmation and audit wherever required. |
| Minecraft identity, admission, runtime restrictions and existing game connections | Existing account eligibility, machine authority and gateway execution rules. Browser activity does not grant, renew or terminate game access. |

Authentication is not a reusable business authorization. An effect transaction rechecks the original login, current fences, applicable deadlines and owning-domain evidence. Account restrictions and verified terminal deletion, exact browser-session revocation, OAuth token revocation, and OP global logout are distinct. Listing/ending a browser login does not identify a physical device or end unrelated logins.

LASLOG consumes one authenticated formal v2 `head`/`page`/`ack`/`snapshot` stream per enrolled issuer and recipient, not a shadow consumer. A signed Back-Channel Logout (BCL) protects the exact `sid` and records a durable replay guard (including before the first callback); it cannot advance the stream cursor. A formal record, its local effects and contiguous progress commit together before ACK. A verified snapshot installs a fixed cut under the fence: confirm that snapshot ID and consume/ACK the verified suffix separately. Snapshot ACK does not prove all historical business effects ran. Contradiction, missing history or an unverified epoch fences the affected scope rather than reopening it on a signed callback or HEAD. Once a revocation has reached the RP and committed, subsequent requests do not use the revoked state; an unknown remote revocation during a complete outage is not an instantaneous delivery guarantee. Local least privilege, game fencing and independent deletion suppression remain in force.

The healthy, within-capacity target is 60 seconds from OP account restriction commit to durable RP denial. It is not a guarantee for an unavailable OP, exact-session delivery, physical game disconnection, or time to erase data. Non-active reconciliation remains separate from the exact-session stream.
