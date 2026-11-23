# LASLOG specifications

[简体中文](zh-CN/README.md) · [General documentation](../docs/README.md)

Browse the business, authorization and engineering contracts by domain. For procedures, use the guides above. A route or a specification does not establish deployment or production acceptance.

- [HTTP contracts and route inventory](api/README.md)
- [Architecture and component boundaries](engineering/v1-technical-implementation.md) and [V1 scope](engineering/v1-scope.md)
- [Architecture decisions (ADRs)](adr/README.md)
- [Implementation and verification records](implementation/README.md) (non-normative)

## Platform

| Contract | Responsibility |
| --- | --- |
| [Entry and basic invitations](platform/entry-invitation-contract.md) | Platform entry and explicit invitation redemption |
| [Scoped invitations](platform/scoped-invitation-contract.md) | Sealed, scoped visitor invitation redemption |
| [Profiles, avatars and member contact](platform/profile-contract.md) | LASLOG-owned profile fields and presentation boundaries |
| [Administrator governance](platform/administrator-governance-contract.md) | Ordinary platform administrator appointment and revocation |
| [Host recovery](platform/host-recovery-contract.md) | Host-confirmed bootstrap and constrained recovery |
| [Access governance](platform/access-governance-contract.md) | Platform suspension, membership removal and responsibility cleanup |
| [Visitor assignments](platform/visitor-assignment-contract.md) | Direct scoped assignments for visitors |
| [Authorization catalog](platform/authorization-catalog-contract.md) | Shared capability evaluation and permission explanations |
| [In-app notifications](platform/notification-contract.md) | Inbox, outbox and delivery boundaries |
| [Retention and audit export](platform/retention-audit-export-contract.md) | Shared retention and bounded ordinary audit export |
| [Business text retention](platform/business-text-retention-contract.md) | Expiry of free text without erasing decisions |
| [Permissions and role boundaries](platform/permission-matrix.md) | Capability sources, scope and role restrictions |
| [Platform onboarding](platform/platform-onboarding.md) | Membership, entry and invitation rules |

## Web security

| Contract | Responsibility |
| --- | --- |
| [Security state](web-security/security-state-contract.md) | Local browser session and token custody |
| [Frontend foundation](web-security/frontend-foundation-contract.md) | Static frontend, proxy integration and registration constraints |
| [BFF runtime](web-security/bff-runtime-contract.md) | BFF distribution, configuration, routes, CSRF and background jobs |
| [Password evidence](web-security/password-evidence-contract.md) | Recent-password evidence bound to the initiating login |
| [SSO security fence](web-security/sso-security-fence-contract.md) | Observation, invalidation and login/callback barriers |
| [SSO reconciliation](web-security/sso-reconciliation-contract.md) | Bounded query scheduling and inactive-account reconciliation |
| [Identity and onboarding integration](web-security/identity-onboarding-contract.md) | Working integration contract; distinguish proposals from delivered behavior |
| [Workspace UI](web-security/workspace-ui-contract.md) | Navigation, page ownership and browser interaction |

## Managed servers

| Contract | Responsibility |
| --- | --- |
| [Server management](servers/server-management-contract.md) | Managed server configuration and fixed administrator scopes |
| [Rules acceptance](servers/rules-acceptance-contract.md) | Participant preview and own versioned rules acceptance |
| [Visitor qualification](servers/visitor-qualification-contract.md) | Server qualification distinct from content access and admission |
| [Whitelist applications](servers/whitelist-application-contract.md) | Initial member applications, intake and withdrawal |
| [Whitelist review](servers/whitelist-review-contract.md) | Member application review and resulting entitlement |
| [Entitlement governance](servers/entitlement-governance-contract.md) | Direct grants, managed removal and own surrender |
| [Extension and cooldown](servers/extension-cooldown-contract.md) | Entitlement extension and exact cooldown ending |
| [Renewal](servers/renewal-contract.md) | Applications to renew an existing entitlement |
| [Multiple entitlements](servers/multiple-entitlements-contract.md) | Independent sources and derived effective support |
| [Invitations with entitlements](servers/member-invitation-entitlements-contract.md) | Member invitations with sealed server entitlement attachments |
| [Whitelist reminders](servers/whitelist-reminders-contract.md) | Support-union reminders and own preferences |
| [Ban and appeal](servers/ban-appeal-contract.md) | Server bans and exact-holder appeals |
| [Server archive](servers/server-archive-contract.md) | Archival, restoration and nonrevival |
| [Server deletion](servers/server-deletion-contract.md) | Irreversible deletion and independent suppression |
| [Whitelist management](servers/whitelist-management.md) | Whitelist applications, entitlements and restrictions |

## Minecraft gateway

| Contract | Responsibility |
| --- | --- |
| [Configured plugin entry](minecraft-gateway/configured-plugin-entry-contract.md) | LASVCPlugin entry, distribution and provider boundary |
| [Gateway service credentials](minecraft-gateway/gateway-service-credentials-contract.md) | Gateway identity, single credential and target scope |
| [Login attempts and connections](minecraft-gateway/login-attempt-connection-contract.md) | Native results and pending connection registration |
| [Minecraft browser confirmation](minecraft-gateway/minecraft-browser-confirmation-contract.md) | Exact identity confirmation and browser/native flow |
| [Direct admission](minecraft-gateway/direct-minecraft-admission-contract.md) | Current-policy admission from a confirmed connection |
| [Gateway execution commands](minecraft-gateway/gateway-execution-command-contract.md) | Durable command delivery to the exact native owner |
| [Game reduction reporting](minecraft-gateway/game-reduction-reporting-contract.md) | Execution status across restriction sources |
| [Native closure recovery](minecraft-gateway/native-closure-recovery-contract.md) | Observed native-close evidence and recovery |
| [Natural expiry](minecraft-gateway/natural-expiry-contract.md) | Scheduled online support expiry |
| [Own connection END](minecraft-gateway/own-minecraft-connection-end-contract.md) | Self-only END of one exact connection |
| [Platform connection END](minecraft-gateway/platform-connection-end-contract.md) | Cross-gateway inspection and exact END under platform authority |
| [Scoped connection END](minecraft-gateway/scoped-connection-end-contract.md) | Conditional exact END under current server scope |
| [Legacy route governance](minecraft-gateway/legacy-route-governance-contract.md) | Platform CLEAR and explicit SWITCH of shared legacy routes |
| [Legacy retry window](minecraft-gateway/legacy-retry-window-contract.md) | Temporary OFFLINE retry from an authoritative failure result |
| [OFFLINE identity release](minecraft-gateway/offline-identity-release-contract.md) | Exact owner release with save-handover acknowledgements |
| [PREMIUM identity release](minecraft-gateway/premium-identity-release-contract.md) | Exact current-owner unlink of a PREMIUM generation |
| [Endpoint discovery and binding](minecraft-gateway/gateway-endpoints-contract.md) | Gateway inventory, binding and admission boundaries |
| [Identity and access](minecraft-gateway/identity-and-minecraft-access.md) | Minecraft authentication, bindings and access policy |
| [Login coordinator](minecraft-gateway/minecraft-login-coordinator-contract.md) | Login lifecycle, waiting and target admission |
| [Network source](minecraft-gateway/minecraft-network-source-contract.md) | Source provenance and restricted disclosure |
| [Human connection queries](minecraft-gateway/human-connections-contract.md) | Self and scoped history, and grant-purpose principal selection |

## Collaboration

| Contract | Responsibility |
| --- | --- |
| [Announcements](collaboration/announcement-management.md) | Audience, publishing, corrections and acknowledgement |
| [Polls](collaboration/poll-management.md) | Eligibility, voting, results and ballot privacy |
| [Project governance](collaboration/project-management.md) | Membership, ownership and lifecycle |
| [Project visibility](collaboration/project-visibility.md) | Current audience and scoped disclosure |
| [Works](collaboration/work-management.md) | Ownership, attachments, authorship and lifecycle |

## Engineering and operations policy

| Contract | Responsibility |
| --- | --- |
| [Data lifecycle and release policy](engineering/operations-and-data-lifecycle.md) | Retention, suppression, recovery and coordinated release requirements |
| [Persistence](engineering/persistence-contract.md) | Data ownership, transaction and migration constraints |
