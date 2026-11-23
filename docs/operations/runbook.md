# Configure and operate the LASLOG backend

[简体中文](../zh-CN/operations/runbook.md) · [Backend module](../../back-end/laslog-server/README.md) · [Backup and recovery](recovery.md)

**Who:** An authorized operator or integration maintainer. **Before you start:** Record the exact checkout, pinned dependency and artifact identities, approved target, available independent ledger/WAL evidence, key custody and owners. Do not run these procedures against someone else's services or use prior private configuration. Set deployment topology, TLS, thresholds, capacity and on-call procedures for the actual environment.

## Configure the application

1. Select the executable application JAR, not the core library or separate non-Web host tool. The BFF runs in the same process; the old build switch and `-bff.jar` are obsolete. Use the backend module's local/deployed commands and reviewed SDK repository.
2. Provision a business DB and the [independent deletion ledger](recovery.md#provision-the-independent-ledger). Supply mandatory DB and opted-in feature settings outside source/static/build outputs. Maintain the private storage UUID, marker and one-writer boundary; use an existing absolute private storage root, not a shared build directory.
3. Review the [BFF example](../../back-end/laslog-server/config/bff.yml.example), [gateway example](../../back-end/laslog-server/config/gateway.yml.example), [ledger example](../../back-end/laslog-server/config/server-deletion.yml.example) and [application defaults](../../back-end/laslog-server/src/main/resources/application.yml). Set only the approved feature switches. A profile or packaged JAR does not activate business routes by itself.
4. Verify `/actuator/health/liveness` and `/actuator/health/readiness`. Only these health probes are public; readiness checks DB, time and private storage, not backup latestness, supported providers, capacity or release acceptance. Verify anonymous session transport and protected-route refusal before any authorized identity testing.

**If it fails:** Stop on wrong input/identity, missing configuration or collapsed trust boundaries. Do not substitute an old deployment, silence readiness, or give runtime expanded ledger privileges.

## Isolated browser and SSO setup

1. Get an approved dedicated FIRST_PARTY registration from the SSO owner. Use code/PKCE S256, `openid profile`, LASLOG audience and server-side `client_secret_basic`; keep secrets, custody keys and certificates outside source. Selection of a real issuer, user, server and allowed actions needs separate authorization.
2. Register the actual HTTPS origin's `/login/oauth2/code/las-sso` and `/logged-out`. Route signed `/internal/oidc/backchannel-logout` to the BFF at an approved reachable address; use the same browser origin throughout. Keep OIDC paths and `/api/v1` paths, not an SPA fallback rewrite. A bare static dev origin is not the secure OIDC entry.
3. If suitable for the isolated setup, use the tracked [local HTTPS helper](../../tools/gateway/local-https-edge.mjs) with separate configuration, generated static output and loopback upstream. It is not a production proxy. The [SSO](../../tools/gateway/check-local-sso.mjs) and [workspace](../../tools/gateway/check-local-workspace.mjs) checks target a prepared authorized instance. Bootstrap business administration using [host-confirmed governance](../administration/platform-governance.md), not SSO identities alone or seeded users.

**Success:** Exact-origin anonymous/protected/form transport checks succeed; a separately authorized user proves their actual login and same-login password flow. **If it fails:** Distinguish OIDC registration/issuer/forwarding from auth failure and business refusal; preserve safe correlation only. Anonymous flow does not prove actual user sign-in, password evidence or Minecraft admission.

## Explicit development opt-in for scoped END

The production and unconfigured defaults remain off. Only for a chosen development session, from the workspace root in PowerShell:

~~~powershell
& .\LASLOG\back-end\laslog-server\config\gateway-development.ps1
~~~

The [development script](../../back-end/laslog-server/config/gateway-development.ps1) starts no process. It defaults `LASLOG_GATEWAY_SCOPED_END_ENABLED` (backend) and `LASLOG_SCOPED_END_ENABLED` (plugin) only when unset; either can independently be set to `false` before invoking it. Launch both configured development processes as children of that same shell. The backend still needs a reviewed external YAML based on [gateway execution example](../../back-end/laslog-server/config/gateway-execution.yml.example); import it with normal Spring config import or `--spring.config.additional-location`. The plugin still needs its own reviewed config, gateway credentials and exact provider. This sets no source-reporting, proxy or global execution defaults and does not enable any production environment.

Keep the scoped lane off outside approved development until the exact native owner supports its separate claim/receipt. Never forward it through global END. Keep [source reporting](../../back-end/laslog-server/config/minecraft-source.yml.example) independently off until provenance and listener trust are established. Neither setting verifies any physical closure. For registration first use [gateway setup](../gateway/register-and-bind.md). A historical fixed P/Limbo/protocol 758 exercise is experimental; arrival on gameplay Paper is not a Paper waiting/AUTO or modern provider certification.

## Triage readiness, visibility and time faults

1. Use current operator authority for `/api/v1/admin/sso-reconciliation/status`, `/api/v1/admin/notifications/status` and `/api/v1/admin/retention/status`; use domain-authorized reads for game execution. Treat 401/403/503 as signed-out, denied, or unavailable respectively, not empty queues or authority to impersonate. Log only safe request ID, code and timing; never log IP, QQ, tokens, cookies or private request/response bodies.
2. Distinguish an exact operation from cumulative status. Report pending/unknown rather than declaring success from 202, DB END, FENCED, an enqueue, or no response. Follow [game connection procedures](../gateway/manage-game-connections.md). Allow healthy existing gameplay during LASLOG outages and disallow new dependent entry/transfer; there is no physical-effect deadline during outage.
3. A shared time fault latches process readiness; there is no hot reset or automatic recovery. Establish trusted UTC independently, preserve database, ledger, keys and commands, and restart only the authorized affected process with the reviewed configuration. Verify new-generation readiness and collect new login/password/challenge where applicable. Do not clear time high-water, widen tolerated skew, or rebase old deadlines. If trusted time cannot be established, remain isolated.

## Related specifications

- [BFF runtime](../../specs/web-security/bff-runtime-contract.md), [frontend boundary](../../specs/web-security/frontend-foundation-contract.md), [host recovery](../../specs/platform/host-recovery-contract.md)
- [Scoped execution](../../specs/minecraft-gateway/scoped-connection-end-contract.md), [source reporting](../../specs/minecraft-gateway/minecraft-network-source-contract.md), [provider boundary](../../specs/minecraft-gateway/configured-plugin-entry-contract.md), [outage policy](../../specs/adr/0037-preserve-established-gameplay-during-laslog-outages.md)
- [V71 HTTP contracts](../../specs/api/README.md), [data lifecycle](../../specs/engineering/operations-and-data-lifecycle.md)
