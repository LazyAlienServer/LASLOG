---
status: accepted
---

# Require two-sided visitor content authorization

LAS LOG requires both content-owner visitor admission and a matching Platform-Administrator-issued Visitor Access Assignment before a Platform Visitor may read protected content. Assignment-only access was rejected because it could bypass the content authority's audience decision, while admission-only access was rejected because it would expose the resource to every visitor and make individual expiry and removal impossible; missing either side denies by default.

## Consequences

- W07-I (2026-10-17) installs a real SERVER owner for `server.access.qualify` only. Registry/catalog/assignment/invitation/explanation availability is checked per capability, so registering SERVER never activates `server.content.read`. Qualification supplies no content admission and no Minecraft ALLOW. Content-owner audience/API/page enforcement remains pending; the prior all-owners-absent evidence below is historical.

- `platform.content.read` remains a Platform Membership capability and is never visitor-grantable.
- Project Owners control visitor admission for their project, Personal Work owners control it for their works, and announcement or poll managers control the visitor audience of those items.
- Platform Administrators control which specific visitors receive scoped reading or participation assignments and their expiration.
- Voting and Minecraft entry remain separate decisions: content reading grants neither `poll.vote` nor server qualification, and `server.access.qualify` still requires an effective whitelist entitlement before entry.

## Local foundation evidence — 2026-10-13

[W05-G](../platform/visitor-assignment-contract.md) persists individual scoped assignments and composes current SSO/login/profile, shared platform gate, resource-owned lifecycle/admission and effective assignment in the same transaction as the protected operation. Broad scope derives from child storage, direct keys bind exact resources; poll vote separately checks read. Work completion rechecks time/resource evidence. Administrative/expiry reduction invokes a registered owner hook, preserving overlap/terminal nonrevival. [W05-H](../platform/scoped-invitation-contract.md) creates independently governed assignments from sealed administrator-issued snapshots only through explicit atomic redemption; this source never bypasses content admission, poll read/vote separation or whitelist eligibility, and repeats cannot renew terminal grants. Owner/table fixtures prove these boundaries in PostgreSQL, not production content modules. Server/project/work/announcement/poll owners and actual API/page enforcement remain pending, so current runtime catalog reports unavailable and cannot grant a made-up resource ID. Real external acceptance remains a separate follow-up.

[W06-C](../platform/authorization-catalog-contract.md) validates these seven definitions against the shared catalog and reuses the same visitor predicate for current-path explanation. Missing/inaccessible/closed/unmatched resources share safe refusal without private scope/revisions; absent owners are unavailable. Positive scope comes from actual child storage, and poll.vote includes independent read proof/deadline/revisions. Later overlapping support is preserved. CANDIDATE never bypasses actual content/eligibility/business execution; planned membership definitions remain unavailable and resource-domain inheritance is not replaced by a visitor-only path.
