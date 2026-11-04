# W09-J — Configured LASVCPlugin entry and exact-provider distribution

2026-11-03 follow-up: [ADR-0038/endpoint discovery](gateway-endpoints-contract.md) supersedes manual `target.*` mappings below. Normal config now requires explicit `endpoint-interval` and discovers actual Velocity servers;administrators bind business targets in LASLOG. Original provider/hash/protocol/journal boundaries remain. The extended configured matrix includes active/held endpoint unbinding;dated W09-J counts below remain historical.

- Date:2026-10-30. Normal plugin entry locally wired and verified on the exact experimental P/Limbo combination.
- Backend schema remainsV43,capabilities `w09-a1`/47 unchanged. No business API or SSO implementation change.
- [中文](zh-CN/w09-configured-plugin-entry-contract.md). Builds on [F](w09-gateway-execution-command-contract.md),[H](w09-native-closure-recovery-contract.md),[I](w09-natural-expiry-contract.md).

## 1. Entry and distribution

The actual `lasvcplugin` entry now loads explicit `plugins/lasvcplugin/gateway.properties` and constructs `GatewayRuntime`:real authenticated login/admission HTTP clients,bounded service executor,confirmation reads,independent execution polling and mandatory durable observed-close recovery. It does not register the legacy boolean listener or use `PlayerAuthURL`. The previous listener is preserved as `gateway/LegacyTransferListener.kt` with its existing regression tests,not selected at startup.

Provider-specific native APIs remain isolated behind `GatewayNativeProvider`/`GatewayPlatform`. The stock plain/`-all.jar` artifacts contain the entry/configuration/runtime but no native provider;they refuse new login/transfers without the matching provider. The separately built `LASVCPlugin-1.0-SNAPSHOT-native-p-all.jar` includes the P provider and the existing exact-channel adapter,with a ServiceLoader declaration. Install only that one plugin JAR for the tested combination,not both entry-bearing artifacts. Velocity/Limbo classes and fixture bootstrap are never bundled.

The P adapter verifies actual loaded proxy and Limbo JAR SHA256 before registering:

- Proxy:`23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`.
- Original Limbo:`1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18`/git013034d.

This is a configurable distribution for that reviewed experimental provider,not stock/upstream-supported Velocity compatibility or provider release approval. P still exposes experimental `w08*` API names and requires native observation/lifecycle plus required-consumer owner `lasvcplugin`. No reflection or reference-JAR patch was added.

## 2. Configuration and interaction

`LASVCPlugin/config/gateway.properties.example` lists all inputs without production timing/capacity defaults. Replace every placeholder explicitly. The UTF-8 file is bounded64KiB,regular/non-symlink;duplicate/unknown keys,invalid booleans,durations,targets and missing required values refuse startup. There is no hot reload/key replacement or automatic configuration generation.

- `backend-uri` must be HTTPS and exactly `/api/v1/gateway/`;HTTP is accepted only for explicit `allow-loopback-http=true` and a literal supported loopback hostname.
- `confirmation-origin` is a first-party HTTPS origin. Challenge URLs remain chat-memory presentation only and are not logged/stored by the configuration/runtime.
- `credential-environment` names the environment variable containing the LASLOG-issued gateway Bearer. The file never contains the secret itself. The journal binds the credential's gateway UUID and backend URI,not the secret or a separately supplied owner override.
- `target.<Velocity-key>` maps each actual registered target to a distinct LASLOG server UUID. `initial-target` must be mapped. Invalid/missing Velocity targets refuse startup.
- `auto-enter=true` requests the configured initial target after authoritative confirmation. `false` leaves explicit target choice. Both paths use a fresh real target decision;there is no cached ALLOW/fallback or browser-provided ownership boolean.
- Login/service/native-transfer/waiting limits,service threads/queue,confirmation interval,execution wait/interval/deadline/batch and every journal bound are explicit. Service timeout must cover HTTP timeout;execution timeout must exceed long-poll wait. P tracked capacity is1–128,not beyond its fixed native registry. Journal record capacity must at least cover tracked connections.
- `journal-directory` must already exist on protected local storage;relative paths resolve against the configuration directory. Ownership/parent ACL/storage provisioning remains operator-owned under H. Startup does not silently create/repair/reset a missing or corrupt journal.

The current provider supports **only the verified1.18.2/protocol758 Limbo path**. It refuses other protocol provenance rather than fabricating ABSENT UUID input. Modern original login UUID/client-translator provenance and broader versions require a supported native contract before enabling them. No Paper/AUTO waiting provider is claimed by this slice.

Player actions in waiting and gameplay:

```text
/laslog enter <Velocity-target-key>
/laslog link retry
/laslog link replace
```

Retry explicitly reuses the original challenge operation;replacement explicitly creates a new one under the existing core contract. Commands grant no administrative authority or secret replay. Limbo presents the clickable confirmation link after formal native registration. Actual-target interception/owner permits govern command,initial selection and other plugin target requests.

## 3. Lifecycle and failure behavior

Missing/invalid config,credential,provider,scope mapping or journal prevents startup and refuses new login/transfers. It does not fall back to the legacy API. Once running,ADR-0037 still preserves established gameplay during LASLOG outages and refuses new authority-dependent work;local storage faults refuse new work without synthesizing restrictions.

Startup unwinds already constructed transports,workers,provider waiting and journal ownership when a later step fails. Shutdown stops confirmation/execution pollers,ends current core connections,waits for exact physical close callbacks **before snapshotting native-end submissions**,then drains capture and closes the journal/provider/transports/services off the native owner. Repeated runtime shutdown shares one completion. Uncaptured closure remains unknown;successful business end is still not physical evidence. No hot reload is supported because the required native consumer registration is sealed for its proxy lifetime.

Logs contain fixed operation kinds,opaque handles and a fixed allowlist of non-secret status fields;no names,click URLs,credentials,response bodies or configuration values. Startup failures use a fixed diagnostic rather than exception payloads containing user input.

## 4. Executed verification

- Full plugin build:105 tests,zero failures/errors/skips. Five new tests exercise duplicate/unknown/malformed config,real authenticated execution HTTP,provider failure cleanup/journal lock reuse,idempotent shutdown,missing credential and normal-entry refusal without legacy fallback.
- `verifyGatewayConfiguredEntry`:one actual BFF/PG/browser/native/Limbo/Paper JUnit,5 modes/64 checks,zero failures/errors/skips. Real normal plugin metadata/configuration/command path;no W09 fixture bootstrap flags. Cases manual positive,automatic positive,denied/no Paper,active restriction→physical closure/ACK,and unreachable backend→no false arrival. Each makes exactly one admission. SSO login/source creation remain test-only backend fixtures.
- Current-artifact regressions all fresh:scheduled expiry6/89,transfer18/184,closure recovery4/38 including3 actual proxy kills;each one JUnit zero failures/errors/skips. Confirmation/native-login older reports were not rerun here. Ordinary backend681/selected BFF108 are retained prior evidence,no new main backend change.
- A test double initially returned null instead of Optional from Player.currentServer and failed the missing-config test before exercising its listener;fixed the double. One expiry regression had all six business cases pass but PaperVersionFetcher logged an external SocketTimeoutException,so strict final validation failed;retained `paper-transfer-4cebef33-74b9-40e2-abb2-0c47e47863f0`. A clean rerun passed without disabling/ignoring the error or increasing timeouts. No keepalive repair claim.
- Existing kapt/deprecation/Hikari shutdown warnings remain observations. Builds/packaging verify normal metadata,provider separation/no bundled proxy/Limbo/no fixture bootstrap,source hashes and secret-free reports.

Evidence:

- Configured:`LASVCPlugin/build/w09-login/paper-transfer-146e266e-bcb2-4273-9955-4848e46c1586/evidence.json`.
- Expiry:`paper-transfer-534eac37-0f6c-450c-98d4-ab4592694fd3`;transfer:`paper-transfer-ceb5ff72-cfab-44ea-98b7-a17df6f4e1ab`;recovery:`closure-recovery-907e13c9-eac8-4c8e-87fc-79b55928f512` under the same plugin build folder.
- Backend capture:`back-end/laslog-server/build/gateway-evidence/w09-j-configured-entry-1793372172642716000/evidence.json` via `tools/gateway/verify_configured_entry.py`.
- Plugin core capture:`LASVCPlugin/build/login-core-evidence/configured-entry-1793372085032119600/evidence.json`.
- Plain SHA:`0c1d476215c0c5e3369df683e07dbb08cf10e666645eb6263d138e04029e6968`;all:`74d0aeca10b435d8b2ba7dbc1245e77fb6b203534d7ec67744db1b985d386d99`;native-P-all:`396c2a07622d7ed78592884c4b5e6d64992c4aabe185b1534e750d3afa817601`.

```powershell
# LASVCPlugin/,JDK25,prepared fixed P and original Limbo inputs
.\gradlew.bat build nativeProviderPJar --offline --no-daemon --console=plain -PlasNativeProxyJar=<reviewed-P-proxy.jar>
# LASLOG/back-end/laslog-server/,JDK21/Docker/prepared generated frontend and Paper
.\gradlew.bat verifyGatewayConfiguredEntry verifyGatewayNaturalExpiry verifyGatewayTransferNativeFlow verifyGatewayClosureRecovery --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

Normal entry/configuration is now delivered locally;production activation is not performed. Supported native distribution,modern protocol provenance,real SSO/official-account/client combinations,full active SSO freshness and restore latestness remain separate. `supportedProductionCommitReady` remains false. No SSO edits/build/startup,deployment or commit.
