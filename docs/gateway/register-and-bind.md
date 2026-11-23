# Register a gateway and bind its endpoints

[简体中文](../zh-CN/gateway/register-and-bind.md)

This workflow needs a current platform administrator for LAS LOG changes and a proxy operator for plugin, secret and storage provisioning. Use an instance running the endpoint-discovery backend and corresponding web app. A managed server is a business record; neither registering it nor binding a proxy endpoint provisions Minecraft infrastructure.

## Register and discover

1. Create or identify the intended active business server in `/manage/servers`. Check its rules, whitelist and ban policy separately. Opening whitelist application intake requires published rules and is a separate decision; pausing intake prevents new applications, not existing gameplay by itself. See [Server management](../servers/manage-servers.md).
2. In **Gateway management** (`/admin/gateways`), complete recent password verification at SSO, then explicitly submit the gateway name, reason and confirmation. This registers an empty gateway; no server UUID or manual target map is needed.
3. Secure the one-time service credential immediately. Put it in the proxy process's named environment variable using operator-managed secret storage. Do not paste it into the configuration file, chat or logs. A refreshed page or replay will not restore it. Rotation and revocation have backend operations, **not full forms on this page**; coordinate through the operator if the secret is lost or exposed. Do not blindly register another gateway after an uncertain response: read the list first.
4. Prepare `plugins/lasvcplugin/gateway.properties` from the plugin's example. Use the gateway HTTPS API base, first-party confirmation origin, credential environment-variable name, explicit `endpoint-interval`, actual Velocity `initial-target` and the required capacity/time settings. Remove old `target.*` mappings. Provision the protected journal directory before startup; do not reset a damaged journal to get the proxy to start.
5. Start the configured proxy. The plugin reports actual Velocity target names and connection addresses. In `/admin/gateways`, read the list, inspect the exact gateway, then load endpoints and bindable servers. Discovery does not create business servers or bind anything automatically.

## Bind and verify

Select the discovered endpoint and intended active server; enter the reason and explicitly confirm the binding. Read the binding back and check the target and reported presence. One endpoint belongs to at most one business server; several endpoints can bind the same server. A changed Velocity name is a new unbound endpoint. An absent endpoint can retain its old binding but cannot admit players; reported presence is not a reachability probe. Unbind deliberately when needed and inspect execution and the actual player outcome separately if a change is pending.

To establish usable access, test an authorized player's browser confirmation and actual entry to the intended target. Discovery and binding are only prerequisites. Admission still checks current conditions for that player and target, including applicable rules, whitelist and bans. A platform administrator role is not a whitelist. See [Account security and Minecraft](../account/security-and-minecraft.md).

## If setup fails

- **No endpoints:** Check the exact gateway, credential environment and configured plugin startup before reloading. Missing/invalid configuration, native provider, credential or journal blocks new work; there is no fallback to the old login path.
- **Binding refused or stale:** Re-read the endpoint and server. Verify endpoint presence for binding, active business target, current authority and password, and submit only after a fresh explicit confirmation.
- **Bound but cannot enter:** Separate browser confirmation, target mapping, current admission and physical transfer. Check the specific connection, not just the gateway list. See [Manage game connections](manage-game-connections.md).

**Provider boundary:** The configured-entry witness is the exact experimental native P/Original Limbo composition and the verified 1.18.2/protocol 758 path. Use only the matching provider-bearing plugin artifact for that composition; plain and ordinary `-all` artifacts do not supply a native provider. This evidence is not stock Velocity support, a production deployment, certified SSO/account coverage or proof for other client versions or waiting providers.

## Related specifications

- [Gateway endpoint discovery and binding](../../specs/minecraft-gateway/gateway-endpoints-contract.md)
- [Gateway service credentials](../../specs/minecraft-gateway/gateway-service-credentials-contract.md)
- [Configured plugin entry and provider](../../specs/minecraft-gateway/configured-plugin-entry-contract.md)
- [Whitelist application intake](../../specs/servers/whitelist-application-contract.md)
