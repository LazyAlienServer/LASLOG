---
status: accepted
---

# Require two-sided visitor content authorization

LAS LOG requires both content-owner visitor admission and a matching Platform-Administrator-issued Visitor Access Assignment before a Platform Visitor may read protected content. Assignment-only access was rejected because it could bypass the content authority's audience decision, while admission-only access was rejected because it would expose the resource to every visitor and make individual expiry and removal impossible; missing either side denies by default.

## Consequences

- `platform.content.read` remains a Platform Membership capability and is never visitor-grantable.
- Project Owners control visitor admission for their project, Personal Work owners control it for their works, and announcement or poll managers control the visitor audience of those items.
- Platform Administrators control which specific visitors receive scoped reading or participation assignments and their expiration.
- Voting and Minecraft entry remain separate decisions: content reading grants neither `poll.vote` nor server qualification, and `server.access.qualify` still requires an effective whitelist entitlement before entry.
