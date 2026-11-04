# W08 Gateway observation evidence

- Date: 2026-10-21
- Status: **W08-A–P isolated runtime/core evidence recorded; full W08 and supported provider/real-service acceptance remain open.**
- Sources: [delivery gates](v1-design-delivery-plan.md), [gateway draft](minecraft-gateway-contract.md), [takeover proposal](minecraft-authentication-takeover.md), [ADR-0021](adr/0021-prefer-client-uuid-routing-with-name-fallback.md).
- Implementation: [`LASVCPlugin/tools/w08-probe`](../../LASVCPlugin/tools/w08-probe/README.md), separate `src/w08Probe` source set. The normal listener remains the asynchronous legacy boolean client; this evidence supplies no LASLOG gateway schema, endpoint, service credential or human capability.

Latest extension (2026-10-26): **W08-P (§21)** wires the unchanged main coordinator to real native events/physical closure and original Limbo after formal registration in an isolated provider adapter.15 modes/210 assertions pass,including delayed receipts,late registration/reconnect cleanup and confirmed-but-denied target retention;gameplay TCP0. Service ports are explicit in-process fixtures;real backend/browser/Paper and positive native-target commit remain pending. **W08-O (§20)** owns the main-source core and its41 new/full67 tests;P does not activate an ordinary production entry.

Latest extension: **W08-F (§11)** adds a separate experimental snapshot16 lifecycle/registration overlay. Normal and100ms-slow bare observers each pass32 groups with52/52 local event completions and a delivered pending-connection shutdown close; original LimboAPI/Rememberme default/pre ordering each pass14 clients/30 checks, backend TCP0. Deliberate timeout/overflow cases each pass10 failure-accounting checks. A native guard refuses final UUID/exact-name mismatch after Login listeners complete. These are bounded local completions, not durable/remote receipts or production acceptance; complete-source build, secure-profile/invalid-response coverage, crash recovery and R02/R03/provider decisions remain open.

Latest extension: **W08-E (§10)** implements an explicitly experimental snapshot16 native source overlay. Bare runtime passes31 checks; original LimboAPI/Rememberme with default and pre-Limbo ordering each pass11 clients/27 checks. Native result and closure snapshots share a connection-owned handle across profile replacement and Limbo's delegate change. Same-input local recompilation produces identical prototype/observer JARs. This is feasibility evidence, not an official Velocity runtime or supported hook: asynchronous shutdown close delivery is missing, production delivery bounds/recovery and identity-integrity enforcement are not implemented. R02/R03 and provider/W09 decisions remain open.

Latest extension (2026-10-23): **W08-D (§9)** adds eight early-outcome differential cases. Pinned bare snapshot16 and stable22 each pass29 checks with correlation enabled. HTTP429/503, no HTTP response, truncated HTTP200 body, invalid verify/secret data, and client close during held HTTP200/204 all remain publicly `INCOMPLETE_UNKNOWN` before Player. A fixture timeline proves closure precedes the held responses; no profile/login revival is observed through shutdown. [Takeover §5.1](minecraft-authentication-takeover.md#51-provider-comparison-and-narrow-observation-hook--w08-d-proposal) compares provider paths and specifies a proposed narrow hook; no provider, hook implementation or retry predicate is accepted by this evidence.

Latest extension (2026-10-23): **W08-C (§8)** tests a bounded public `GameProfile` object-identity bridge into the exact `Player`, including actual LimboAPI profile re-fire, two concurrent same-name/same-UUID attempts, property replacement, pre-registration clone failure and non-revival after expiry. Bare snapshot16/stable22 each pass21 checks; supplied LimboAPI/Rememberme on snapshot16 each pass11 clients/22 checks with default and explicit pre-Limbo profile ordering. This is conditional runtime evidence, not a supported immutable connection handle or precise pre-Player authentication outcome. Full W08 remains open.

Latest extension: **W08-B3 (§7)** reproduces a Paper keepalive challenge mismatch when a configuration-phase reply is held across JoinGame, both with direct Paper and through Velocity build16. A three-client transparent proxy control passed; a separate single-client unmodified-tap run recurred naturally. Actual Paper bytecode shows the pending challenge queue is not copied during listener handoff. This establishes the injected mechanism, but the original cold integrated failure's exact sequence remains unproven. Full W08 and provider/routing decisions remain open.

Latest extension (2026-10-22): **W08-B1** in §5 identifies the supplied LimboAPI/Rememberme binaries, records the actual screenshot proxy/Paper versions, verifies six tests of the original Rememberme binary, repeats17 bare-proxy scenarios on official snapshot16, and passes three synthetic1.18.2 combination scenarios/ten checks for Limbo enter/message/release/denied Login. Normal21 tests remain green; full W08 is still open. §1's stable22 run and §4's earlier upstream comparison remain historical, separately scoped evidence.

## 1. Reproducible baseline

| Item | Observed reference |
| --- | --- |
| Proxy | Upstream stable **Velocity 4.1.0 build 22**, not the user's deployed artifact |
| Revision | `a078053e26eff94b106afcaf594f9fde2897c592` |
| Proxy SHA-256 | `bff15036c6a43f0db66600ee405407aa71e95fbf05d692e35e8ab364c7c9083d` |
| Toolchain | OpenJDK25 / Gradle9.6.1 / existing Kotlin2.4.20 and Shadow9.4.3 |
| Loaded IDs | Exactly `velocity`, `las-w08-probe`; no LimboAPI, LimboAuth, Rememberme, Via or other retained plugin |
| Network | Fresh loopback proxy and loopback hasJoined fixture, dynamically allocated ports; bStats disabled |
| Backend | None entered: every constructed Player is denied at LoginEvent; unused backend points at loopback port1 |
| Artifact separation | Both normal JAR descriptors remain `lasvcplugin`; neither contains `/w08/` classes. Probe is the separate `-w08-probe.jar` |

From `LASVCPlugin/`, select Java25 with `JAVA_HOME`, then:

```powershell
.\gradlew.bat build w08ProbeJar --no-daemon --console=plain
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME"
```

The first run downloads and checks the fixed proxy artifact. Every invocation uses a fresh ignored `build/w08-probe/run-<UUID>/`, never the pre-existing `run/`. `evidence.json` contains proxy revision/hash, probe/driver/runner hashes, loaded IDs, scenario results and structured observations. `proxy-output.log` retains failure diagnostics. Processes and the HTTP fixture are stopped after success or failure. The observation records omit credentials, session-server query hashes, encryption material, IP addresses and profile properties. Names/UUIDs are synthetic.

Final local evidence: `LASVCPlugin/build/w08-probe/run-42b81d0b-7adb-46c1-996a-f174b63fee77/evidence.json` (ignored generated output). Its reviewed input hashes are:

| Input | SHA-256 |
| --- | --- |
| Probe JAR | `0e344a77060f6f8edd7613867254835fac29896185020f8bca04f0c4a42e7cf8` |
| `WireClient.java` | `d34700672a5736de21e6b467510bc819fa984875c4e39a3a0fb8e7dbd4b96625` |
| `run.py` | `8f1ab5ddbd491f6ce40c94bd0fac80133f953d2faa34b792f0df07dcdb05573e` |

Verification: **21 JUnit tests (prior 17 + four bounded observation tests), zero failures/errors/skips; 17 isolated runtime scenarios pass.** This is a plugin-only result, separate from W07-P's 837 backend/SDK/BFF/host evidence; no LASLOG or SSO runtime was started. The initial offline build lacked Kotlin build-tools cache entries; normal dependency resolution succeeded and the final offline build passed. Two early harness failures were corrected in the disposable fixture: inherited default forced-host names referenced missing servers, then Windows Java stdout encoding disagreed with UTF-8 decoding. Neither required a product retry/timeout/default change. Upstream terminal/Guice Unsafe/no-forwarding warnings remain observations; the injected HTTP 500 also intentionally produces Velocity's upstream error log with a loopback address. Only structured W08 observations are used for attempt evidence.

## 2. Observed scenarios and limits

| Scenario | Runtime result | Meaning |
| --- | --- | --- |
| Protocol758 / 1.18.2 login start | `PreLoginEvent.uniqueId == null` | Native old-protocol packet has no UUID; no translator loaded |
| Protocol760 / 1.19.2 optional omission and supplied UUID | Null when omitted; exact supplied UUID when present | Actual optional field controls availability, not backend version |
| Protocol764 / 1.20.2 supplied UUID | Exact supplied UUID visible before encryption | Public pre-login API can observe this untrusted hint |
| Protocol764 omitted and truncated UUID | Connection closes before any PreLoginEvent | Malformed required data does not become LEGACY_NAME |
| Close after encryption request and TCP reset | `INCOMPLETE_UNKNOWN`; no profile/Login/Player DisconnectEvent | Public liveness observation cannot call these invalid credentials |
| Still-active handshake at three-second observation expiry | `EXPIRED_STILL_ACTIVE` | Tracker cleanup is neither authentication failure nor connection termination |
| Exact names `W08OffCase` / `W08Offcase` | Distinct standard `OfflinePlayer:<exactName>` UUIDs | Lowercased route keys cannot define offline identity; this does not test simultaneous player slots |
| Synthetic profile rewrite | Original UUID retained in `getOriginalProfile`; final profile and Login Player expose rewritten UUID | Checking only final profile loses original evidence; synthetic handler is not a retained-plugin compatibility test |
| Fixture hasJoined204 /500 | Both end `INCOMPLETE_UNKNOWN`, without Player DisconnectEvent | The fixture knows HTTP reason; public plugin observation does not |
| Declared UUID + fixture204 | No profile or Login | A declared UUID does not bypass the selected online handshake; not a live forged-account test |
| Fixture200 | Online-mode profile event and Login occur | Exercises Velocity's HTTP/encrypted pipeline, **not real official authentication** |
| Delayed fixture200 after observation expiry | Profile and Login still occur, without an attempt ID; no second terminal observation | Expiry must not be misreported as a definitive failed handshake or revive retired tracking |
| Proxy shutdown with unfinished attempt | `PROXY_SHUTDOWN` | Explicit non-authentication outcome, never a retry-window grant |

The 17 counted scenarios comprise four protocol-field cases, two malformed cases, reset, active expiry, three profile/UUID cases, five HTTP-fixture cases and shutdown. The wire driver does not run a vanilla launcher or `join` and uses no account token. HTTP 200/204/500 are injected responses. Fixture names choose forced online/offline mode; secure-profile enforcement is disabled, forwarding is NONE, capacity 128 and observation lifetime 3s are harness controls. These values do not settle any R07 production limit.

### Public correlation seam

On the tested reference, exact object identity correlates PreLoginEvent and GameProfileRequestEvent. **LoginEvent's Player is a different object**; it has no original InboundConnection accessor in the public API. Every tested successful profile path records `sameTrackedInboundObject=false`. This establishes the failure of identity-only handoff, not that no supported public solution could exist.

Do not paper over this with name, UUID or IP matching. Those are claimant-controlled/nonunique and collide in the very R14 cases being investigated. Before registration, W08-B must validate a supported correlation hook or a narrowly version-pinned adapter, including reconnect/collision/late-result/unsupported-version rejection. No reflection or internal adapter was added here.

### Early-result seam

The pinned [InitialLoginSessionHandler](https://github.com/PaperMC/Velocity/blob/a078053e26eff94b106afcaf594f9fde2897c592/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java) internally distinguishes204 from unexpected HTTP status/transport failure before Player construction. This probe confirms that close/progress observation alone does not expose that distinction. The report does not parse localized disconnect text or global console logs as authoritative per-attempt evidence.

R02 therefore remains a product/technical decision: whether `INCOMPLETE_UNKNOWN` may ever open the confirmed shared-name five-minute window, or whether precise internal outcomes are required. Observation expiry alone is insufficient: the delayed200 scenario still completes. No retry window is opened by this spike, and no proposed write-isolation/owner-confirmation policy is promoted to accepted.

## 3. Remaining W08 inputs and acceptance

| Gate | Next evidence/input |
| --- | --- |
| Exact deployed/supported inventory | §5 supplies actual LimboAPI/Rememberme descriptors+hashes and screenshot proxy/Paper versions. Still need the actual proxy/Paper binary match, other retained JARs and relevant forwarding/translation/profile/session configuration |
| R13 provider and waiting adapters | §5 verifies a small1.18.2 Limbo enter/message/release path. Complete restrictions/protocols/Paper, precise outcomes/correlation and provider choice/license/patch comparison remain open |
| R14 arbitration and redirects | Live authenticated/unauthenticated duplicate name/case/UUID/reconnect races without claimant displacement; retained plugins and target rewrites after checking, all real initial/command/portal/plugin/fallback paths |
| R02/R03 retry | Official1.18.2 client abort/invalid session/network/outage/late success; explicit eligible outcome policy, reopening/rate/restart/multi-gateway ordering, duplicate non-extension |
| R01/R04/R05/R06 | User decisions for reset/change/request/conflicting owners, route lifecycle, live LEGACY_NAME sessions and branch-isolated writes/already-linked owner confirmation |
| R07 | Pass/decision/attempt/waiting/liveness/replacement/cache deadlines; neither3s observer nor illustrative draft TTLs are defaults |

Full W08 is **not complete**, and W09 is not enabled. Continue with exact supported artifacts and the correlation/precise-outcome/provider investigation, then review product choices with this evidence. W07 content/investigation/recovery/liveSSO-host and full M2 gates remain independently tracked. Permission catalogue remains V36/`w07-p1`/46; no migration or permission seed accompanies this report.

## 4. User-supplied plugin filenames and pinned source review — 2026-10-22

The user's plugin-directory screenshot supplies the following filenames. These are visible version labels, not verified embedded descriptors, SHA-256 values or a new loaded-plugin observation. The earlier console inventory in the gateway contract remains a separate source. The screenshot does not identify the proxy build or Paper version.

| Component | Exact visible filename | Visible version |
| --- | --- | --- |
| LimboAPI | `limboapi-1.1.27-SNAPSHOT.jar` | `1.1.27-SNAPSHOT` |
| LimboAuth | `limboauth-1.1.14.jar` | `1.1.14` |
| LuckPerms | `LuckPerms-Velocity-5.5.65.jar` | `5.5.65` |
| MiniMOTD | `minimotd-velocity-2.2.4.jar` | `2.2.4` |
| Plan | `Plan-5.6-build-2965.jar` | `5.6-build-2965` |
| Rememberme | `Rememberme-1.1.jar` | `1.1` |
| VeloChatX | `VeloChatX-2.0.8.jar` | `2.0.8` |

### LimboAuth 1.1.14: identifiable upstream reference

`git ls-remote --tags https://github.com/Elytrium/LimboAuth.git` resolves tag `1.1.14` to **`b93122d1c5be82de79aaac259d4e4991897ea24a`**; the [release page](https://github.com/Elytrium/LimboAuth/releases/tag/1.1.14) agrees. The actual deployed JAR still needs comparison. At that revision:

- [Build properties](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/gradle.properties) use LimboAPI `1.1.18` and Velocity `3.3.0-SNAPSHOT`; the build targets Java17. Those are compile-time inputs, not proof that the deployment is incompatible or compatible with Velocity4.1.0.
- [AuthListener](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/src/main/java/net/elytrium/limboauth/listener/AuthListener.java) registers pre-login at default `@Subscribe` order, not explicit LATE. It selects the mode by name/premium state, uses a private delegate getter and Netty close listener for non-strict fallback, and can rewrite profile UUID/name through `SAVE_UUID`, `FORCE_OFFLINE_UUID` and prefixes. Close observation still does not expose a precise official failure predicate.
- [LimboAuth](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/src/main/java/net/elytrium/limboauth/LimboAuth.java) contains local credentials/commands, name+IP+exact-case session-cache reuse and online/Floodgate bypass paths. Its `WAIT` branch simply returns; actual waiting requires separately creating/spawning a Limbo environment and later progressing the login queue. This is source capability, not a claim that those settings are enabled in the user's deployment.
- The source header and [license](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/LICENSE) specify AGPLv3-or-later. A fork comparison must include these credential/session/routing/profile surfaces; copying one close listener would not solve the W08-A precise-outcome or Player-correlation gaps.

### LimboAPI 1.1.27-SNAPSHOT: version label is not a revision

Checked upstream tags include stable `1.1.26` but no `1.1.27` release tag. The observed `master` and `dev-build` reference is **`bfef5799f21d73a80155035c3430f6654aa6b9f8`**. A read-only checkout is under ignored `LASVCPlugin/build/w08-limboapi-reference/`; it was not built, loaded or added as a project dependency. **It is only a pinned upstream comparison, not the screenshot JAR's proven source.**

- Its [build file](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/build.gradle.kts) declares `1.1.27-SNAPSHOT`/Java25, while the [dependency catalogue](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/gradle/libs.versions.toml) targets Velocity `4.1.2-SNAPSHOT`. A same-named current download cannot be substituted for the user's artifact or silently change the4.1.0 baseline. The upstream template generation appends a short Git revision to snapshot version metadata; inspect the actual descriptor/startup version and hash first.
- [EventManagerHook](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/plugin/src/main/java/net/elytrium/limboapi/injection/event/EventManagerHook.java) intercepts profile dispatch and separates pre-Limbo handlers; [LoginListener](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginListener.java) constructs a Player using Velocity internals. [LoginTasksQueue](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginTasksQueue.java) later re-fires a profile event with the initial delegate before LoginEvent. W08-A's bare-Velocity identity and event-order observations must be re-tested in the actual supported combination; they cannot simply be transplanted.
- Public waiting candidates are `LoginLimboRegisterEvent.addOnJoinCallback`, `Limbo.spawnPlayer`, `LimboFactory.passLoginLimbo` and `LimboPlayer.disconnect(...)`. The register event exposes Player but no original inbound/attempt ID, so it is not by itself the missing correlation proof. Queue progression or release is not LASLOG admission.
- The `api/` [license](https://github.com/Elytrium/LimboAPI/blob/bfef5799f21d73a80155035c3430f6654aa6b9f8/api/LICENSE) is MIT; plugin implementation headers specify AGPLv3-or-later, with additional notices in mixed Velocity-derived files. Public API use and implementation-source reuse are separate entries in the provider comparison.

### Next usable input

This earlier request is superseded for the two supplied JARs and screenshot version labels by §5. The other five exact JARs/hashes and relevant configuration remain needed for final retained-combination acceptance. The §4 source review itself added no runtime result or accepted provider/product rule.

## 5. W08-B1 supplied artifacts, corrected baseline and Limbo probe — 2026-10-22

### Artifact identity

The user placed two read-only reference inputs in `LASVCPlugin/ref/`. `inspect_artifacts.py` reads ZIP descriptors/manifest and computes SHA-256 without executing them; output is `LASVCPlugin/build/w08-ref-inventory.json`.

| Supplied file | Embedded identity | Bytes | SHA-256 |
| --- | --- | --- | --- |
| `limboapi-1.1.27-SNAPSHOT.jar` | `limboapi` / `1.1.27-SNAPSHOT (git-013034d)` / `net.elytrium.limboapi.LimboAPI` |2998317| `1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18` |
| `Rememberme-1.1.jar` | `rememberme` / `1.1` / `com.rakku212.rememberme.Rememberme` |4147| `4def920b110405a1ae96a8ea6f9fc81da786194967c3a488c4f8484a47787e57` |

LimboAPI's embedded revision resolves to upstream **`013034de70f41f611f388e9c73e1a677e41b7870`**. Its [build](https://github.com/Elytrium/LimboAPI/blob/013034de70f41f611f388e9c73e1a677e41b7870/build.gradle.kts) targets Java21 and [catalogue](https://github.com/Elytrium/LimboAPI/blob/013034de70f41f611f388e9c73e1a677e41b7870/gradle/libs.versions.toml) uses Velocity3.5.0-SNAPSHOT. This replaces §4's current-master comparison as the applicable source reference; it is not a reproducible-build provenance claim. `javap` confirms the supplied binary's delegate/reflection/profile-event/queue surfaces. The source checkout stays at its documented upstream HEAD; older revision inspection uses `git show`, not a project dependency or local rebuild.

The new user screenshots report:

| Component | User evidence | Upstream reference independently checked |
| --- | --- | --- |
| Proxy | Filename **`velocity-4.1.0-SNAPSHOT-16.jar`**, correcting the earlier assumption that stable22 represented the deployment | [Official snapshot16 metadata](https://fill.papermc.io/v3/projects/velocity/versions/4.1.0-SNAPSHOT/builds/16): revision `00759e52790e85e148efc08adb7e7dd29e6c5110`, SHA-256 `aebade8be3b15d7c3c61514a50ce857cbf78ee87bd32e8d16d2352c6ca3e472f` |
| Paper | `/version`: **`26.2-92-main@0a99345`**, timestamp `2026-08-02T20:33:44Z`, API `26.2.build.92-stable` | [Official build92 metadata](https://fill.papermc.io/v3/projects/paper/versions/26.2/builds/92): revision `0a993450f129c4942c2a9ed45ba047412b4667cf`, `paper-26.2-92.jar`, SHA-256 `059d00bbce0fa1707739618b3276f5c80b9655dc0f964306fa799a9c7cb01cc2` |

Only the two plugin JARs were supplied. The proxy used below is the downloaded/hash-checked **official artifact matching the reported filename**, not a hash match to a user-provided proxy. Paper was neither downloaded nor started. The user subsequently confirmed that Paper26.2-92 is the login/waiting backend and gameplay backends have multiple versions connected through Via; see §6 for confirmed topology and remaining placement/version evidence. The screenshot's player/IP/whitelist-denial line is not identity or gateway evidence and is not reproduced here.

### Rememberme behavior is now identified

The tiny JAR contains only its main class, BuildConstants and descriptor; class version61/Java17. Full `javap -p -c -v` review shows two default-order listeners:

- Disconnect schedules writing current server name to `<player UUID>.txt` in its own data directory when a current server exists.
- `PlayerChooseInitialServerEvent` schedules reading that UUID file. Missing, empty, literal `lobby`, unregistered target or read IOException preserves the existing selection; an existing registered target replaces it. The continuation resumes once in the exercised paths.

No credential/session-authentication or profile/UUID-changing path was found in the reviewed binary. It is a **last-server preference/redirect plugin**, not the previously unknown auto-login candidate. Its descriptor gives no author/source/license URL, so no source-reuse/provenance inference is made from the package name.

`verifyW08RefArtifacts` uses an isolated source set and URLClassLoader to execute this **original hash-pinned JAR**, with temporary files and Player/Proxy/scheduler/event fixtures. **Six tests pass, zero failures/errors/skips**, including actual disconnect-write/read, UUID isolation, missing/empty/lobby/unknown targets, actual IOException and once-only continuation. The saved gameplay server replaces a preselected waiting target in that test. This proves why preferences must feed the future coordinator as candidates, never exempt a target from waiting/admission. It is not an end-to-end bypass demonstration or a production configuration change.

### Runtime evidence and reproduction

From `LASVCPlugin/` with Java25:

```powershell
.\gradlew.bat build w08ProbeJar w08LimboProbeJar verifyW08RefArtifacts --offline --no-daemon --console=plain
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME"
```

- **Normal21 JUnit + separate6 artifact tests =27 JVM tests**, zero failures/errors/skips. Normal artifacts are checked for both probe namespaces, LimboAPI and Rememberme exclusion. The optional `w08LimboProbeJar` compiles only against the supplied hash-checked API and does not bundle it; no main-runtime dependency is added.
- Both **official snapshot16 and stable22 pass17 bare-proxy synthetic scenarios each** with the current observer. They remain two baseline runs of the same17 cases, not34 distinct behaviors. Snapshot16 evidence: `build/w08-probe/run-d0009142-137a-4ca0-889b-b1094c6f1eb2/evidence.json`; stable22: `run-22733ea4-36bb-4256-9bf6-1f3cddf7d545/evidence.json`.
- **Three combination scenarios/ten checks pass**, zero proxy errors and clean shutdown: `build/w08-probe/ref-combination-231935ed-9334-428b-ba76-e3059265b5ae/evidence.json`. Loaded IDs are exactly `velocity`, both disposable probes, `limboapi`, `rememberme`. LimboAuth/other retained plugins are not loaded. The disposable Limbo config prepares only1.18.2, disables update checks/bStats, uses no production files, no forwarding and no real backend.

| Combination scenario | Observed result |
| --- | --- |
| Synthetic online-mode attempt closes at encryption request | `INCOMPLETE_UNKNOWN`, as before; no real session service used |
| Synthetic offline attempt closes after early login-success packet | Confirms LimboAPI can send protocol login success before later LoginEvent; this closing path is not claimed to reach LoginEvent |
| Synthetic offline1.18.2 enters virtual world, reads message, sends `w08-release` | `LIMBO_REGISTER → LIMBO_ENTER → LIMBO_RELEASE → LIMBO_EXIT → re-fired profile → LOGIN(denied)`, then teardown. No ServerPreConnect/backend attempt |

First observed Profile uses `LoginInboundConnection` and retains the attempt ID. Re-fired Profile uses **`InitialInboundConnection`**, loses that identity-keyed correlation, and the later Player is different again. Exact supplied-plugin runtime therefore confirms a stronger version of the W08-A handoff gap; matching by synthetic scenario name in the harness is not a production solution. Original profile events also need phase-aware handling. `LIMBO_EXIT` appears again in teardown; callback count is not a business completion receipt.

The wire driver's first combination run assumed encryption/denial was the only first response and did not understand Limbo's early login-success packet. The next run hit a driver-only64KiB bound on legitimate chunk frames and reset the connection; the report was not accepted. A separate bounded2MiB frame reader, retaining64KiB individual login fields, allowed the final clean run. No plugin patch, timeout increase, retry, production setting change or compatibility fix is claimed.

Current observer JAR SHA-256: `35813209234af84aedb1e96e157ba25222c77542f944fd04ae3479b5f4983ed8`; Limbo probe: `59461df1f8126012c27bbccae6e6542ed11fb84b8e7d39a4b8c72a4f2687e8d7`. Runner/driver hashes and original input hashes are in the reports. Earlier §1 hashes identify the historical A run, not these rebuilt probes.

### Remaining gates after B1

Small **Limbo enter/message/release mechanics are now verified**, not a complete waiting adapter or provider selection. Remaining: original-evidence-to-Player correlation, exact early-outcome policy/hook, both modern/old supported client matrix and actual official sessions, full virtual/Paper waiting restrictions and forwarding, real browser confirmation/target admission/reductions, duplicate/displacement/fallback/late redirect races, retained-plugin/configuration inventory and R01–R07/R13/R14 decisions. The next usable deployment inputs are the other five JARs, relevant redacted LimboAPI/LimboAuth/Velocity settings and exact Via placement/versions for the confirmed topology below. LASLOG V36/`w07-p1`/46 and W09-disabled status remain.

## 6. Confirmed login/backend topology — 2026-10-22

The user confirms **Paper26.2-92 is the login/waiting server**, while **gameplay servers run multiple versions and use Via interoperability**. Subsequent screenshots/clarification locate the pictured ViaFabric/old ViaBackwards on a gameplay backend and newer Via plugins on the Paper login server; see the inventory below. Client-side Via is optional and may also be present. Exact binaries, per-server coverage and active protocol paths remain to verify.

```text
Client (optional client-side Via; versions/settings vary)
  → Velocity4.1.0-SNAPSHOT build16
      ├─ Paper26.2-92 login / restricted waiting
      │    ViaVersion5.11.1-SNAPSHOT + ViaBackwards5.11.1-SNAPSHOT
      │    DeluxeHub3.8.2
      └─ Gameplay targets A/B/… (multiple versions)
           Pictured Fabric backend: ViaFabric0.4.14+77-main + ViaBackwards5.0.3
Proxy-side Via remains unconfirmed; do not infer identical mods on every backend.
```

The older proxy-console screenshot without Via is historical evidence for that observed process. Backend-side and optional client-side translation are now explicitly confirmed by the user; neither establishes a new proxy-side installation. Different backends may use different translator versions.

Before the Paper/runtime compatibility slice, pin the **actual login-server snapshot JARs**, then record embedded versions/hashes, forwarding, the internal Velocity server name and representative oldest/newest gameplay versions. Capture optional client-side translation settings separately; no client mod becomes a requirement. The earlier YAML `lobby` is still only an example. Relevant acceptance is:

| Path | Evidence required |
| --- | --- |
| Oldest supported client, including1.18.2 → Paper26.2-92 waiting | Verify the actual old-to-new translation path, waiting restrictions/link presentation and trusted identity forwarding; merely installing a plugin named Via does not establish support |
| UUID-bearing client → waiting | Keep original login-start UUID/protocol evidence distinct from any translated/synthesized fields and later profiles |
| Waiting → gameplay A/B on different versions | Fresh authorization for the actual selected target plus per-target protocol compatibility; a compatible protocol is not an admission |
| A→B refusal, translation failure or fallback | Refuse the new target under the existing established-session rules; no arbitrary gameplay fallback or reused admission |
| Rememberme-restored target | Treat last-server data as a preference candidate; preserve required waiting and per-target admission regardless of version |
| Client with optional Via vs native/unmodified client | Record the protocol and UUID actually received by Velocity separately from the client's native version and any known translation setting. Client-provided versions/settings are not trusted identity/provenance evidence; an unexplained synthesized field must not silently become an original declaration |
| DeluxeHub menu/command/plugin-message target request, if configured | Inspect the actual configuration/implementation, then exercise that path through the same coordinator and final-target admission. A hub menu, LuckPerms node or backend plugin message is not a gameplay permit |

This is a deployment-input clarification, not a new product policy, test run or provider decision. B1 remains27 JVM tests, the same17 bare-proxy cases per baseline and three combination scenarios/ten checks; Paper/Via acceptance remains pending.

### Additional Via filename evidence

The earlier screenshot shows **`ViaBackwards-5.0.3.jar`** and **`ViaFabric-0.4.14+77-main.jar`**. The user now identifies these as **gameplay-server mods**, and says some players also install Via themselves. The player's own versions/settings were not specified; do not assign the screenshot versions to every client or backend. Neither pictured file is currently in `LASVCPlugin/ref/`; these remain filename labels, not embedded-version/hash/loaded-plugin evidence.

- [Exact ViaFabric release metadata](https://api.modrinth.com/v2/project/viafabric/version/0.4.14%2B77-main), version ID `H5kLGJTQ`, lists **Fabric** as the loader, client/server use, publication2024-07-23, game versions including1.18.2 through1.21, and an embedded ViaVersion dependency. [Upstream documentation](https://github.com/ViaVersion/ViaFabric/blob/707d51cdccfd774488f8a7206e90afee4b7a5c7c/README.md) confirms ViaFabric is the Fabric client/server implementation, not a Paper/Velocity plugin; its moving/current compatibility table is not evidence for this older artifact.
- [Exact ViaBackwards5.0.3 metadata](https://api.modrinth.com/v2/project/viabackwards/version/5.0.3), version ID `Kn9W09hI`, lists publication2024-08-07, game versions through1.21.1, multiple loaders including Fabric/Paper/Velocity and a required ViaVersion dependency. Tag5.0.3 resolves to `4c56605ca0355eb5f36215a14349b2545d2b2bed`; its [README](https://github.com/ViaVersion/ViaBackwards/blob/4c56605ca0355eb5f36215a14349b2545d2b2bed/README.md) also describes loading it alongside ViaFabric in a mods directory.

The exact release metadata does **not list26.2** for either older gameplay-backend version. This does not describe the login server's translator stack: the user supplies different newer snapshot plugins there, listed below. Do not install ViaFabric into Paper/Velocity, substitute current releases or infer an old-to-new compatibility result from directory contents. Client-side translation can occur before Velocity observes login fields; backend-side translation happens on a different segment. No new binary or runtime validation was performed for these Via files.

### Paper login-server plugin inventory supplied by the user

| Location | Exact visible filename | Evidence scope |
| --- | --- | --- |
| Paper26.2-92 login server `plugins` | `DeluxeHub-3.8.2.jar` | User screenshot; enabled features, menu/command/plugin-message behavior and waiting restrictions not yet inspected |
| Same login server | `ViaBackwards-5.11.1-SNAPSHOT.jar` | Filename version only; exact snapshot/embedded version/hash and loaded status remain to pin |
| Same login server | `ViaVersion-5.11.1-SNAPSHOT.jar` | Filename version only; exact snapshot/embedded version/hash and loaded status remain to pin |

This resolves the **installation-location question for the pictured business and login components**, rather than proving protocol compatibility. The optional client Via path must be tested alongside native clients; client-side translation cannot supply retroactive official authentication, establish a Minecraft link, or authorize a target.

The three login-plugin JARs were subsequently supplied and tested in §7; the screenshot-only inventory above is historical. Actual deployment DeluxeHub configuration and redacted forwarding/server mapping remain to inspect. The synthetic command used below exercises a configured PROXY action without claiming it matches the user's production menu.

## 7. W08-B2 Paper/Via initialization, actual JoinGame and DeluxeHub target denial

### Fixed inputs and execution boundary

The read-only `LASVCPlugin/ref/` now contains all three actual login plugins:

| File | Bytes | SHA-256 / implementation |
| --- | --- | --- |
| `DeluxeHub-3.8.2.jar` |2000228| `8a217a8f4d9ad01b86d5d77a1fa939d51ab7b6213ece7e96b689c95008b013ba`; Bukkit main `net.zithium.deluxehub.DeluxeHubPlugin`, version3.8.2 |
| `ViaVersion-5.11.1-SNAPSHOT.jar` |6332080| `c40e43397d83de8a715e5763556cad7377b9efd94a1b2ea8ffce0fb46de4e15a`; bytecode implementation `git-ViaVersion-5.11.1-SNAPSHOT:c124b30` |
| `ViaBackwards-5.11.1-SNAPSHOT.jar` |1378833| `ad45b4cca1c246a489a9c38fe7cb39f9718af17149b3bfd0468051d9a2404951`; implementation `git-ViaBackwards-5.11.1-SNAPSHOT:8fb4660` |

Paper is the official hash-checked26.2-92 artifact already identified in §5, now actually downloaded and started, not a supplied production-server JAR comparison. The separate observer uses Paper API26.2.build.92-stable SHA-256 `31103ce20aec0e375e13c3b461ecd15e8fe0ce6b975986efc71064642453b241`, checked against the repository checksum and locally pinned. Runtime is Java25. The protocol client is **minecraft-protocol1.66.2 / minecraft-data3.97.0**, with the complete dependency tree pinned in `tools/w08-probe/paper-client/package-lock.json` and installed using `npm ci --ignore-scripts` under ignored `build/`.

Every run gets a fresh loopback-only directory/world and synthetic names. Ref binaries are copied without modification; no existing proxy, server, saves, SSO or LASLOG process is started or edited. Update checks/metrics are disabled in disposable configuration. These are offline synthetic identities, not official authentication, browser confirmation or entitlement evidence. The ordinary21 tests and separate six Rememberme tests retain their **27 JVM/zero failures-errors-skips** result; the full offline build and all four optional probe artifacts succeed. The17-case bare snapshot16 suite passes again and checks normal JARs exclude all four probe namespaces and third-party reference classes.

### Direct Paper protocol cases: three clients / eleven checks pass

`run_paper_ref.py` loads exactly the actual DeluxeHub/ViaVersion/ViaBackwards stack, with bundled DeluxeHub defaults and only update checks disabled. ViaVersion reports server version **26.2 (776)**, ViaBackwards registers its protocols and DeluxeHub enables successfully. Clients connect directly to this disposable Paper with forwarding disabled:

| Client case | Required and observed completion |
| --- | --- |
|1.18.2 /758| Login-start UUID absent; actual JoinGame + position packet received, teleport confirmation sent, server-side join observed |
|1.19.2 /760, absent optional UUID| Driver explicitly clears `login_start.playerUUID`; the same JoinGame/position/server-side conditions pass |
|1.19.2 /760, supplied optional UUID| Driver explicitly supplies synthetic `12345678-1234-4234-8234-123456789abc`; conditions pass and server still chooses the exact-name offline UUID |

All three resulting UUIDs equal `UUID.nameUUIDFromBytes("OfflinePlayer:" + exactName)`, not the arbitrary declaration. The driver records the field it sent; this is not a new public production provenance mechanism. Importantly, this library's `playerJoin` event on old protocols occurs at login-success, before the JoinGame packet named `login`. Earlier preliminary B2 runs using only `playerJoin`, or scenario names alone to label optional UUID state, are superseded. The accepted report requires all login-success, actual JoinGame and position observations, not elapsed time or the event name alone.

Accepted report: **`build/w08-probe/paper-reference-dd1385e9-f230-44de-a312-1f93c75114d9/evidence.json`**. Three clients/eleven checks pass, clean server shutdown and no recorded server error lines.

### Velocity→Paper→DeluxeHub request refusal: three sequential clients / eleven checks pass

`run_paper_gateway.py` starts official Velocity4.1.0-SNAPSHOT build16 plus its separate `w08-paper-gateway-probe`, and Paper26.2-92 plus the three supplied plugins and a separate public-API Paper observer. **Modern forwarding** uses a new per-run secret omitted from the evidence report. The fixture permits only the internally registered `w08-waiting` backend and hard-refuses every other target; it does not call LASLOG or wire the main legacy/JSON listener.

The synthetic DeluxeHub command `/w08target` is configured as `[PROXY] w08-forbidden`. Bytecode review of the actual `ProxyAction` confirms UTF fields `ConnectOther`, player name, target on the `BungeeCord` outgoing channel. The command invokes that original JAR action, not copied packet-generation logic. Upstream [build16 BungeeCordMessageResponder](https://github.com/PaperMC/Velocity/blob/00759e52790e85e148efc08adb7e7dd29e6c5110/proxy/src/main/java/com/velocitypowered/proxy/connection/backend/BungeeCordMessageResponder.java) resolves it into a normal connection request.

For all three sequential native1.18.2 clients:

1. Velocity observes758 and no declared UUID, then connects only `w08-waiting`.
2. Paper observer reports the same forwarded UUID and Via native protocol758 against server776; client receives `W08_PAPER_READY` after server-side join.
3. Client invokes the configured original DeluxeHub action. `ServerPreConnectEvent` sees actual target `w08-forbidden`, previous `w08-waiting`; the fixture denies it and sends a safe marker.
4. A separate status command confirms the current server is still `w08-waiting`, not merely that the TCP socket remains open. No arrival is reported for the forbidden target, and a real TCP listener registered as that target counts **zero connection attempts**.

Accepted final report: **`build/w08-probe/paper-gateway-bf6562ff-41b6-4138-b2e8-f6fb9720f8cb/evidence.json`**. Three sequential clients/eleven checks pass, both processes shut down cleanly, no process error lines or keepalive mismatches in this run. Forwarded UUID checks bind all three client/proxy/Paper observations to the independently computed offline UUID; the TCP listener records zero forbidden attempts. This supersedes the earlier `paper-gateway-0bb308b8...` report, which did not explicitly assert matching UUID values across all three surfaces. It validates one configured command-to-PROXY route, not GUI clicks, every plugin-message sender, all transfer paths or production admission/revocation.

### Failed/intermediate observations remain visible

- Initial startup assertions expected nonexistent log text; they were corrected to actual plugin initialization messages. Shutting that aborted run down during an outstanding Via update check produced `IllegalPluginAccessException`; the disposable harness now disables update checks. No upstream fix is claimed.
- Node module lookup initially missed the ignored dependency directory; explicit `NODE_PATH` and the pinned install workflow correct the harness. Partial DeluxeHub configuration changed which modules were enabled in early runs; final direct and proxy runs use the bundled default configuration, with only explicit test changes documented.
- The first integrated **cold** connection was kicked for an unmatched keepalive response (`paper-gateway-04ac3c3a-9191-49ad-986d-0a9612e13d61`). Later traced connections, including the final3/3 run, did not reproduce it. **Root cause is not established and this runtime compatibility item is not closed.** No plugin patch, update, timeout change, skipped keepalive, automatic retry or “fixed” claim is introduced. Native-vs-proxy differential and phase/challenge timing remain appropriate next investigation; a green later run alone is insufficient.
- **W08-B3 phase-handoff differential (mechanism reproduced; original natural failure not fully attributed):** A disposable protocol758 tap between the client endpoint and Paper records only packet phase, keepalive IDs and timing, never packet bodies. At fixed Paper26.2-92/Via versions with DeluxeHub omitted, direct transparent control passes (`paper-reference-266b472e-17cd-4780-aa4e-4221f8ba4caf`); withholding the first configuration-phase keepalive response until after JoinGame is forwarded deterministically reproduces the exact “without matching challenge” disconnect (`paper-reference-6a0d36ec-678c-4600-b994-ef7ed228d8a4`). Through Velocity4.1.0-SNAPSHOT-16, a three-client transparent run passes (`paper-gateway-0674b4f2-75a9-4c03-be37-cdf2262481d7`), the held-response run deterministically reproduces the same Paper mismatch (`paper-gateway-823d5011-7112-4a47-a7f1-b4e34ecc9ef5`), and one single-client transparent run also records the mismatch without configured holding (`paper-gateway-1639249d-c848-480d-9191-efcf94bef97a`). In that no-hold recurrence, ID `229356576` was observed in both directions about149ms before the tap forwarded JoinGame, then Paper reported that same ID as unmatched. The tap uses two independent relay threads and perturbs scheduling; event order is not a timestamp of Paper's listener dispatch. These are isolated loopback observations, not production reproduction.
- The actual running Paper JAR bytecode was inspected. `ServerCommonPacketListenerImpl.createCookie()` obtains `KeepAlive.copyForListenerHandoff()`; that method copies `lastKeepAliveTx` and both ping calculators into a newly constructed `KeepAlive`, but does not copy `pendingKeepAlives`. `handleKeepAlive()` matches the queue head or a later queued challenge; an ID absent from the new queue is rejected. This supplies a concrete Paper listener-phase handoff mechanism for a response delayed across the transition. The injected relay pauses the proxy-to-Paper direction while holding that response, so the deterministic fault experiment proves the timing boundary. The no-hold recurrence is consistent with the same race, but the relay's separate threads perturb scheduling and do not reveal the exact moment Paper dispatches each packet. The first cold integrated report does not retain enough packet-level evidence to assert it followed this exact sequence; **its precise cause remains unproven**. No Paper/Via/Velocity patch, retry, timeout relaxation, keepalive drop, or production change is made.
- After a denial the harness initially sent `/w08status` immediately after `/w08target`; two of three queries were not executed under unchanged default command limits. The synthetic driver now spaces the distinct commands150ms apart, without changing Velocity's50ms limit or adding retries. All three final status commands execute. Diagnostic keepalive IDs are bounded synthetic trace evidence, not credentials or business receipts.

### Reproduce and next gates

```powershell
python tools/w08-probe/prepare_paper_client.py
python tools/w08-probe/prepare_paper_api.py
.\gradlew.bat build w08ProbeJar w08LimboProbeJar w08PaperProbeJar w08PaperGatewayProbeJar verifyW08RefArtifacts --offline --no-daemon --console=plain
python tools/w08-probe/run_paper_ref.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run_paper_gateway.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run_paper_ref.py --java-home "$env:JAVA_HOME" --observe-backend --keepalive-only
python tools/w08-probe/run_paper_ref.py --java-home "$env:JAVA_HOME" --observe-backend --hold-first-config-response --keepalive-only --expect-keepalive-mismatch
python tools/w08-probe/run_paper_gateway.py --java-home "$env:JAVA_HOME" --observe-backend --keepalive-only --client-count 1
python tools/w08-probe/run_paper_gateway.py --java-home "$env:JAVA_HOME" --observe-backend --hold-first-config-response --keepalive-only --client-count 1 --handoff-delay-ms 250 --expect-keepalive-mismatch
```

Next: correlate the original cold-start evidence with precise attempt/profile/Player outcomes; inspect actual DeluxeHub waiting/menu/forwarding configuration; cover optional client-side Via, modern/native protocols, restrictive waiting, both-adapter release, collisions/fallback/late redirects and actual business-target versions. No mandatory client mod is introduced. Provider/product R01–R07/R13/R14 choices and the real R10/R11 service/admission protocol still gate W09. **Full W08 is not complete; no production readiness or authorization is inferred from B2/B3.**

## 8. W08-C — Conditional public profile-to-Player identity bridge

### Question, implementation and fixed sources

The earlier direct `InboundConnection == Player` check remains false. C asks whether **the same Java `GameProfile` object**, observed through public APIs, can connect an already recorded attempt to the exact Player without name, IP/port, UUID-value, client property, cookie or profile-marker correlation. No profile field is added to carry an ID. `ProfileIdentityLinks` lives only in `src/w08Probe`; the optional Limbo observer calls that probe's public observation methods, and its compile classpath references the probe output without bundling it. Neither normal JAR contains these classes.

Source checks use the same pinned revisions as A/B1:

- Velocity snapshot16 [`AuthSessionHandler`](https://github.com/PaperMC/Velocity/blob/00759e52790e85e148efc08adb7e7dd29e6c5110/proxy/src/main/java/com/velocitypowered/proxy/connection/client/AuthSessionHandler.java) passes `profileEvent.getGameProfile()` into the new Player. [`ConnectedPlayer`](https://github.com/PaperMC/Velocity/blob/00759e52790e85e148efc08adb7e7dd29e6c5110/proxy/src/main/java/com/velocitypowered/proxy/connection/client/ConnectedPlayer.java) returns that stored reference from public `getGameProfile()`, but public `setGameProfileProperties()` creates a replacement profile. `GameProfile` is immutable; equal field values do not establish reference identity. The public `InboundConnection` interface has no attempt identifier, attachment map or Player-handoff token.
- Actual LimboAPI013034d [`LoginListener`](https://github.com/Elytrium/LimboAPI/blob/013034de70f41f611f388e9c73e1a677e41b7870/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginListener.java) constructs its Player from the profile, then fires public `LoginLimboRegisterEvent`. [`LoginTasksQueue`](https://github.com/Elytrium/LimboAPI/blob/013034de70f41f611f388e9c73e1a677e41b7870/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginTasksQueue.java) re-fires Profile using that Player's current profile and the `InitialInboundConnection`, then fires Permissions/Login using the **same Player**. Our observer uses those public events only; no new reflection, internal-channel access or upstream patch is introduced.

The throwaway tracker has128 live-attempt slots, at most eight profile aliases per attempt, one exact Player per attempt and the original three-second **observation** deadline. Identity maps compare references, not `equals`, name or UUID. A replacement observed in the same profile event can be explicitly aliased; an unknown replacement cannot be reverse-matched by fields. Shared-profile conflict or alias overflow invalidates tracking. Closure/shutdown/expiry remove references; profile/Player events cannot recreate an expired attempt. These are fixture bounds, not proposed connection/waiting/retry TTLs or authentication decisions.

### Executed cases

| Case | Observed result and boundary |
| --- | --- |
| Bare offline/exact-name case variants and controlled UUID rewrite | Profile reference bridges the known inbound attempt to Permissions/Login; the old inbound-object test still reports false |
| Encrypted HTTP200 fixture versus delayed fixture | Ordinary fixture success links; a3.4-second delayed success reaches Profile/Login with no revived attempt ID. Fixture204/500/abort/reset still remain publicly `INCOMPLETE_UNKNOWN` |
| Profile clone inside an observed event | Explicit original→result reference alias links the eventual Player; no UUID/name equality fallback |
| Bare profile clone after the last observer | Permissions/Login remain `UNLINKED`; a low-priority observer is not an event-completion guarantee |
| Limbo enter/message/release | The same attempt is observed at original Profile, `LoginLimboRegisterEvent`, re-fired Profile (`InitialInboundConnection`), Permissions and denied Login |
| Profile properties replaced **after** exact Player binding | Login remains linked by Player identity while `sameProfileObject == false` |
| Profile properties cloned **before** the first Player binding | `LIMBO_REGISTER`, Permissions and Login all remain `UNLINKED`, even though name and UUID match. This is an intentional negative result, not a missing assertion |
| Two simultaneous `W08OffTwin` sockets, same offline UUID | Both reach the held Login stage before either final refusal. They retain two distinct attempts and exact Player links. All logins are refused; this does not verify registered same-name coexistence, displacement arbitration or backend compatibility |
| Client closes while waiting | Actual Limbo entry is observed; no Login follows. Graceful half-close/drain allows the fixture to finish without an induced reset error |
| Waiting release delayed3.4s | Client keeps reading/replying to heartbeats; the observer expires while active, then eventual Profile/Login remain unlinked. No automatic retry or deadline extension |
| Explicit `pre-limbo-profile-request-plugins: ['las-w08-probe']` | The base profile handlers run before Limbo; a separate post observer sees the re-fired profile. Their order differs from ordinary Velocity priority assumptions, so observer placement is a tested configuration dependency, not a universal contract |

Accepted generated reports, all under `LASVCPlugin/build/w08-probe/`:

| Run | Report directory | Result |
| --- | --- | --- |
| Bare snapshot16 | `run-693cdbaf-4fc0-4585-9ae0-3c1dfa6301ff` |21 checks (original17 plus four correlation assertions) |
| Bare stable22 | `run-f03df7e5-d656-4fd8-87c1-f88e3b50b253` |Same21 checks |
| Limbo/Rememberme default profile ordering | `ref-combination-74e4ca29-eafc-4e26-a9d7-be8665d33ebf` |11 clients /22 checks; clean shutdown; zero proxy errors; no backend attempt |
| Explicit pre-Limbo profile ordering | `ref-combination-6ce6b88b-3d61-42ab-bcfb-d1ba391096be` |Same11/22 conditions |

Each report records hashes of the actual proxy, supplied reference artifacts, probe JARs, driver and runner. No production configuration, running server, existing save, SSO or LASLOG process is used. Official session verification is still a synthetic HTTP fixture in bare runs; Limbo runs use offline synthetic identities.

Early C runs `ref-combination-c85ab237...` and `ref-combination-af1be625...` remain failed evidence. The driver initially stopped reading for3.4s, accumulating keepalive frames and writing after the final denial; delay now occurs asynchronously in the disposable waiting handler while the client keeps servicing packets. A client close also initially caused a reset/error while the server was sending; the close case now half-closes and drains to EOF with the existing bounded socket timeout. Initial assertions also wrongly expected a clone after an already established Player link to erase that link and expected both base profile callbacks after explicit pre-Limbo extraction. The corrected negative case replaces the profile **before** Player binding; no upstream compatibility fix, result suppression, product timeout increase or retry is claimed.

### Verification and remaining gates

The full Java25 offline build and four probe JAR tasks pass. Ordinary tests are now **26** (prior21 plus five identity/expiry/conflict/alias-bound tests), zero failures/errors/skips. The unchanged six original-Rememberme tests retain their earlier passing report (`verifyW08RefArtifacts` up-to-date in this build); combined available JVM evidence is32. Both bare runtime suites also check the ordinary/Shadow JARs are probe/reference-free. Python compilation succeeds.

```powershell
.\gradlew.bat build w08ProbeJar w08LimboProbeJar w08PaperProbeJar w08PaperGatewayProbeJar verifyW08RefArtifacts --offline --no-daemon --console=plain
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --correlation
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --pre-limbo-profile
```

**C narrows the association gap, not the provider contract.** A supported immutable attempt→Player handle or a reviewed pinned adapter must still account for listener ordering, profile replacement and lifecycle ownership. Public APIs still expose no precise HTTP204/500/crypto/transport terminal outcome before Player creation; neither `UNLINKED`, inactive connection nor observation expiry authorizes a retry window. Profile identity does not establish premium UUID integrity after another plugin rewrites fields, browser confirmation, a LASLOG-issued connection or target admission. R02/R13/R14 and the full deployment/version/waiting matrix remain open; C makes no provider selection and does not enable W09.

## 9. W08-D — Early-outcome differential and provider comparison

### Scope and reproducibility

`run.py --early-outcomes` extends the existing hash-pinned bare-proxy harness. Accepted runs use `--correlation` as well: original17 checks + C's four correlation groups + eight new differential cases = **29 checked cases per reference**. The proxy/JARs,3s observation lifetime,10s proxy read timeout, credentials-free wire client and existing normal-plugin behavior are unchanged. Only the disposable `WireClient.java` and Python runner change. No internal adapter, reflection, injected JVM agent, source copy, patched proxy or session-service replacement for production is introduced.

The isolated HTTP fixture supplies known causes for comparison; **its facts are external ground truth for the test, not events available to a production gateway plugin**. Synthetic-name selection is only fixture control, never the proposed correlation strategy. Reports keep fixture sequence/timing/status, request counts and public attempt outcomes, but not full hasJoined URLs, `serverId` hashes, shared secrets, verify tokens, key material or response profile properties. Upstream raw process logs intentionally include500/429/503/transport error diagnostics and loopback addresses; they are not an authentication-outcome API.

| Fixed official reference | Accepted generated report under `LASVCPlugin/build/w08-probe/` | Result |
| --- | --- | --- |
| Velocity4.1.0-SNAPSHOT build16, revision `00759e52790e85e148efc08adb7e7dd29e6c5110`, SHA-256 `aebade8be3b15d7c3c61514a50ce857cbf78ee87bd32e8d16d2352c6ca3e472f` | `run-6ec5246b-6e0f-4485-990b-175bd3a669fc/evidence.json` |29 checks; clean shutdown; normal JARs probe/reference-free |
| Velocity4.1.0 stable22, revision `a078053e26eff94b106afcaf594f9fde2897c592`, SHA-256 `bff15036c6a43f0db66600ee405407aa71e95fbf05d692e35e8ab364c7c9083d` | `run-357a8e1f-0ad4-4827-8c4a-4b60eb09a3d4/evidence.json` |Same29 conditions |

The earlier D runs `run-fad99ed8...` / `run-0e10fa09...` also passed29 but lacked explicit sequence facts/request-count summaries; `run-437bc0bc...` / `run-72daf390...` added those facts and passed29. The final reports above additionally assert exactly one public attempt and one END per new case. HTTP200/204 and all other statuses are synthetic, not real official accounts or live Mojang verification. These bare runs do not retest Limbo/Paper, client mods, secure-profile signature versions or production plugin combinations. C/B runtime evidence retains its original scope. No new JVM unit cases are added for the runner: latest actual normal JVM evidence remains26/zero failures-errors-skips, plus the unchanged six prior original-Rememberme tests. Python syntax and javac compilation/runtime are exercised by these runs.

```powershell
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --correlation --early-outcomes
```

### Eight added cases

All eight cases produce exactly one public `PRE_LOGIN` attempt and an `END` observation of **`INCOMPLETE_UNKNOWN`**, no Profile event and no Player `DisconnectEvent`. They do not become an inferred invalid account or eligible retry-window trigger.

| Synthetic cause | Driver/fixture proof | What the plugin actually observes |
| --- | --- | --- |
| HTTP429 | Complete service response; encrypted denial reaches the client | Inactive unfinished inbound, unknown cause |
| HTTP503 | Same transport completion, different HTTP status | Same public unknown |
| Request accepted, socket closed without any HTTP response | HTTP client reports header EOF; **two** fixture requests occur within **one** public login attempt | Same unknown; request count is not attempt count |
| HTTP200 header with declared100-byte body, only6 bytes sent then close | HTTP client reports truncated-body EOF; one request; encrypted denial | Transport/body failure, not successful profile verification; public unknown |
| Valid RSA encryption of the wrong verify token | Proxy closes before enabling encryption/session HTTP; driver sends no client-close until EOF | Zero fixture requests, no profile/Player, public unknown |
| Truncated one-byte shared-secret field with a correct verify token | Proxy closes before session HTTP; E later pinpoints the packet-length decoder, not an RSA handler exception | Zero fixture requests, no profile/Player, public unknown |
| Client closes while HTTP200 is held | Runner waits for request entry, tells the client to half-close/drain, waits for public closed observation, then releases fixture200 | Closure wins; no profile/login revival observed through shutdown |
| Same ordering, held HTTP204 | Same independently gated experiment with204 instead of200 | Same public unknown; a late204 does not retroactively turn closure into verified auth rejection |

The two pending-response timelines explicitly assert `REQUEST_ENTERED < PUBLIC_CLOSED_BEFORE_RESPONSE < RESPONSE`. For example, snapshot16's held200 records sequences11/12/13 and held20414/15/16. `RESPONSE` means the fixture offered that response, not proof a closed client or callback accepted it. The report's final assertions check no Profile/Login appeared for either pending attempt before shutdown. All synthetic child/proxy/fixture processes are cleaned up; existing directories/worlds/services are not used.

The no-response endpoint was reached twice in both reference runs. No application retry was added; the native Java HTTP stack produced the repeated GET. A future hook must distinguish a protocol request/detail from the one native authentication attempt, deduplicate any terminal notification, and not treat every HTTP exchange as a new window trigger. No retry configuration or workstation JVM property is changed here.

### Fixed-source interpretation and remaining policy

Both pinned [`InitialLoginSessionHandler` implementations](https://github.com/PaperMC/Velocity/blob/00759e52790e85e148efc08adb7e7dd29e6c5110/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java) perform crypto validation and `hasJoined` before creating a Player. The callback first checks `mcConnection.isClosed()`, then handles throwable,200 and204; other statuses use the unavailable path. A truncated declared body reaches the transport-error path, not a valid200 profile. Wrong verify data and invalid ciphertext exit earlier. `MinecraftConnection.exceptionCaught` suppresses some frontline details and closes the channel; neither that close nor its internal known-disconnect flag proves a session rejection.

The actual snapshot16 JAR's public connection/player event inventory and `javap` signatures were inspected: `InboundConnection` exposes activity/protocol/addresses, `LoginPhaseConnection` adds a login-plugin-message response consumer, and Login/Disconnect events require a Player. No early HTTP/crypto-result event or immutable attempt→Player handoff was found in the inspected API. A login-plugin-message callback, client disconnect text, `LoginEvent.getServerIdHash()` or log parsing does not supply the missing authenticated terminal result; hash material is not used as a correlation key. This claim is scoped to the pinned binaries, not an assertion about all future Velocity releases.

Pinned LimboAuth1.1.14 [`AuthListener`](https://github.com/Elytrium/LimboAuth/blob/b93122d1c5be82de79aaac259d4e4991897ea24a/src/main/java/net/elytrium/limboauth/listener/AuthListener.java) adds a username to `pendingLogins` and removes it when the channel closes; successful online Limbo registration removes it first. That observes **unfinished closure**, not204 versus429/transport/local abort. Its local `PreAuthorizationEvent` already carries a Player and registered-account information, so it is not a native pre-Player session-result hook. A fork inherits this ambiguity unless it also changes the observation boundary.

Two different decisions remain necessary:

1. **Technical:** whether to obtain a supported native hook, maintain a narrowly pinned integration, or accept only public unknown evidence in a revised product rule. Preferred next technical investigation is the narrow native observation/handoff hook in [takeover §5.1](minecraft-authentication-takeover.md#51-provider-comparison-and-narrow-observation-hook--w08-d-proposal); no implementation path is selected or deployed by this document.
2. **Product R02/R03:** whether an unfinished LEGACY_NAME premium attempt with no established route may open the confirmed five-minute shared-name window, despite its unknown cause, and what deduplication/reopening bounds apply. Even a precise native hook cannot infer why a client aborts locally before encryption response or distinguish deliberate exit from lost credentials. HTTP204 means no matching joined session, not a verified password error. Explicit204-only treatment may miss ordinary offline launchers that close locally; unknown-closure treatment deliberately includes unrelated exits/network loss and needs explicit approval. Existing PREMIUM routes and UUID_HINT failures remain outside that fallback; no outage/error/expiry is silently relabeled.

Provider comparison, a proposed handle/outcome/lifecycle contract and its required race tests are now written in takeover §5.1. **W08-D closes the scoped differential experiment, not R02/R03/R13, provider acceptance, full W08 or W09.** No schema, route, retry window, challenge, service credential, permission or main-listener behavior changes.

## 10. W08-E — Experimental native observation source overlay

### Question and artifact provenance

E asks whether a connection-owned handle plus native immutable outcome snapshots can bridge the two D/C gaps without moving cryptography, session HTTP, route policy or admission into the plugin. The user approved continuing the proposed technical spike; that is not approval of a retry predicate or production provider. This iteration builds and runs **a modified experimental proxy**, unlike A–D's unmodified official references. Earlier statements that no hook/patch existed remain true for their dated slices, not for E's disposable artifact.

[`prepare_native_hook.py`](../../LASVCPlugin/tools/w08-probe/prepare_native_hook.py) downloads **six SHA-pinned source files** at snapshot16 revision `00759e52790e85e148efc08adb7e7dd29e6c5110`: `InboundConnection`, `MinecraftConnection`, `InitialInboundConnection`, `LoginInboundConnection`, `ConnectedPlayer`, and `InitialLoginSessionHandler`. It adds three clearly named local native templates, recompiles against the fixed original executable, and overlays only those generated class entries plus explicit experimental metadata into **`build/w08-probe/native-hook-snapshot16/velocity-W08-E-THROWAWAY.jar`**. This is not a full Velocity source/release build or an upstream-supported API. No `src/main`, Gradle source set, runtime dependency, official reference JAR or supplied `ref/` JAR is changed.

The generator preserves the original verifier/control flow while inserting observations. It retains downloaded and modified upstream source/license notices under ignored `upstream/` / `sources/`, writes `source-overlay.patch`, and records every input/template/output hash and generated class in `manifest.json`. Six recompiled upstream files generate nine replacement class entries (including inner classes); three new native classes make12 overlay class entries. Compile-only annotations omitted by the executable are separately SHA-pinned (`checker-qual3.53.0`, JetBrains `annotations26.0.2-1`) and are not bundled. The JAR manifest title/version, `META-INF/W08-E-THROWAWAY.json` and observer startup warning explicitly identify the experimental artifact; the retained original upstream version resource is not a claim of official status.

| Artifact | SHA-256 |
| --- | --- |
| Original official snapshot16, rechecked unchanged | `aebade8be3b15d7c3c61514a50ce857cbf78ee87bd32e8d16d2352c6ca3e472f` |
| Final experimental proxy overlay | `3a46732799cf367d95dc8d3e8ec088d8ab40fbd73d8e5e307cfaab2b351821bf` |
| Separate `w08-native-observer.jar` | `7cacbd93b7f5bf25e4fca798cf997e97ae61d418fbf4486ccc7b74fc3cb0ad0e` |
| Generator used for accepted runs | `21f00e634cd88d05736420e8206fa735cee09ce085fb6ad473362c54df857f53` |

`--verify-rebuild` recompiles twice and confirms identical proxy/observer hashes on the local Java25/Python toolchain. ZIP metadata for changed/new entries is fixed; generated class directories are reset only inside this prototype's output. An archive comparison confirms no unexpected original entry changed and checks ordinary/Shadow plugin JARs exclude the native experiment. This is same-input local reproducibility, not cross-toolchain or release reproducibility. Both runners copy the overlay into a fresh run directory before launch. No commits, branch changes or upstream submission were made.

### Observed native facts and continuity

`MinecraftConnection` owns an immutable `W08NativeSnapshot` with fresh random process-local handle, native sequence, outcome, original UUID/exact name/mode and closed flag. Native `RESULT` and `CLOSED` are separate facts. The experimental `InboundConnection.w08NativeSnapshot()` accessor defaults to null for unknown implementations and is overridden in the three native wrappers/Player implementations. No name/IP/port/UUID-value/profile-reference/token/cookie mapping is used for that handoff. Synthetic names label test assertions only.

The native observer is a separate, guarded plugin; the existing base probe still refuses every Login before backend entry. Its public C identity tracker continues to expire at3s and still reports unknown/unlinked honestly. A native handle may remain valid on the still-open physical connection after that **observation** expires; this is not permission to resurrect the expired business attempt or browser credential. A future registration contract must decide how to consume that evidence under its own lifecycle.

| Case | Experimental native result | Distinction preserved |
| --- | --- | --- |
| Synthetic session HTTP204 | `SESSION_JOIN_NOT_CONFIRMED`, then separate close | No joined session, not a password verdict; old public tracker remains unknown |
| HTTP429 versus500/503 | `SESSION_SERVICE_RATE_LIMITED` versus `SESSION_SERVICE_UNAVAILABLE` | Dependency status is not a retry-window grant |
| No-response GET repeated by native HTTP / truncated declared body | One `SESSION_TRANSPORT_ERROR` and one close per native connection | Multiple HTTP exchanges do not create multiple auth results |
| Wrong encrypted verify token | `CLIENT_PROTOCOL_OR_CRYPTO_REJECTED`, then close | Zero session HTTP requests |
| **One-byte** secret field from D's `W08BadSecret` | No auth result; pending snapshot closes with `PROTOCOL_OR_TRANSPORT_ERROR` | Actual fixed decoder enforces1.18.2 minimum packet length **before** `InitialLoginSessionHandler`; do not label it an observed RSA exception |
| New full-width128-byte invalid RSA field | `CLIENT_PROTOCOL_OR_CRYPTO_REJECTED`, zero HTTP, then close | Separate case actually reaches native RSA handling |
| Closed while200/204 HTTP is held | Pending→closed only; no accepted late result/Profile/Login | Close cannot be overwritten by a late response |
| Fixture200 success / delayed success | Original `SESSION_VERIFIED` snapshot survives mutable profile events | Synthetic session fixture, not real official verification; native evidence exists even after the3s public observer expires |
| Offline profile UUID rewrite / post-observer clone / Player properties clone | Original offline evidence/handle persists while final profile can differ | Identity integrity is **observed**, not yet enforced; local Login is denied regardless |
| Actual LimboAPI original and re-fired Profile, unknown pre-registration clone, delayed release | Same native handle at PRE/PROFILE/PERMISSIONS/LOGIN despite failed public reference linkage | No LimboAPI/Rememberme source or JAR patch was necessary for this narrow accessor experiment |
| Overlapping same-name/same-offline-UUID sockets | Distinct native handles at final Login | All logins refused; no registered-player displacement/coexistence acceptance |

Outside shutdown, bare assertions require one delivered close and one result for each explicitly expected result case, native sequence1→2, and no fabricated result for unknown/pending early closures. Notifications are asynchronous, so native sequence, not log order, orders facts. The Limbo reports assert11 unique handles, continuity through selected replacement/delay cases, distinct twin handles, expected result counts and one delivered close per client.

### Accepted runs and commands

All paths below are under ignored `LASVCPlugin/build/w08-probe/`; each report records the **same** final experimental proxy/observer hashes above, original reference provenance and runner/probe/driver inputs.

| Run | Report | Result |
| --- | --- | --- |
| Bare native prototype, D differential plus full-width RSA and native assertions | `run-ee1de357-eb17-44a7-b3fd-87f26be1b2b6/evidence.json` |31 check groups; clean shutdown; ordinary plugins native/probe-free |
| Actual LimboAPI/Rememberme, default ordering | `ref-combination-657d91c6-924c-49ce-be4d-c8b8525eda33/evidence.json` |11 clients /27 checks; zero proxy errors; no backend attempt |
| Same originals, explicit pre-Limbo ordering | `ref-combination-f9e7f0ab-0c5b-49c7-9aad-fbcdc1c4cbe4/evidence.json` |Same11/27 conditions |

```powershell
python tools/w08-probe/prepare_native_hook.py --java-home "$env:JAVA_HOME" --verify-rebuild
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --pre-limbo-profile
```

The bare command is a one-command prepare/compile/run experiment. The prototype is Java25/Python only and has no TUI/database; snapshots in JSON logs expose state transitions on the actual native path. No new model-mirroring JVM tests are added; last ordinary26 and original-Rememberme6 reports retain their earlier scope. The native experiment exercises javac/runtime and Python compilation; ordinary product/runtime acceptance is not inferred from it. With the native flag off, a final unmodified official snapshot16 control (`run-a0ea3fcd-c67e-4985-9beb-3eb2a01fb6f4/evidence.json`) again passes all29 D checks, including normal-artifact exclusion.

### Failed observations and explicit incomplete boundaries

- First source-overlay compilation failed because source-only nullness/JetBrains annotations are absent from the executable JAR. Two pinned compile-only JARs fixed this build input; no annotation stubs or runtime dependency changes were used.
- Initial native run `run-26006cbe...` failed its expected RSA-result assertion. Source and actual bytecode showed the one-byte secret packet was length-rejected before native auth. That original negative case remains pending/unknown; a new full-width invalid-RSA case reaches the intended crypto branch. A later harness run placed that new case after shutdown and got connection-refused; it was moved before shutdown. Earlier logs remain failed/intermediate evidence.
- One first native Limbo invocation exceeded the terminal's300s deadline with no captured report. Process inspection afterward found no experiment Java/Python process left; subsequent ordinary bounded invocations completed. This is not an explained compatibility failure or a timeout-setting fix; javac subprocesses are now explicitly bounded90s/60s. Earlier successful prototypes (`run-ec00d05a...`, `ref-combination-cdd9150b...`, `ref-combination-4586091e...`) precede final artifact metadata/pins and are not the accepted final hashes.
- **Shutdown delivery is not solved.** `fireAndForget` does not guarantee late native-close notifications are drained. The accepted bare report explicitly records `shutdownDelivery.closedEvents = 0`, a pending `SHUTDOWN_SNAPSHOT`, and `guaranteedDrainImplemented = false`. E does not count that as a delivered native close or fabricate an authentication result; shutdown event ownership/drain/loss remains required for any supported hook.
- Connection-local state avoids an unbounded global native handle map, and the temporary observer retains at most128 inbound entries. This is not production bounded event delivery: no backpressure, loss recovery, process-crash replay, supported ABI or complete close-cause taxonomy is implemented. Not all state-mutating paths are proven event-loop-confined; unknown/read-timeout/shutdown combinations need further work.
- This is a six-source-file **class overlay against an existing executable**, not a complete upstream source build, proof of general binary compatibility or a distribution. Original-source notices and exact generated edits are preserved, but provider/licensing/release decisions remain independent. It supports snapshot16 only; stable22, Paper-path native observations, real service/accounts, secure-profile variants, invalid-service200/schema cases and retained production plugin combinations are not validated here.
- The snapshot observes the existing native success branch after response decoding/key checks; it does not add a complete response validator or repair native verifier control flow. Final UUID/name/mode mismatch enforcement, observer failure policy and real LASLOG registration/admission remain absent. Existing synthetic Login refusal must not be mistaken for that missing identity-integrity guard.

**E establishes native-handle/result feasibility on one fixed experimental combination.** Next technical work is a complete-source-build hook with bounded result/closure delivery, explicit shutdown/loss handling, source-branch/security-profile coverage and mismatch enforcement before considering a supported adapter. R02/R03 remain product choices: even this native handle cannot tell why a client cancels before sending an encryption response. No route/window/challenge/schema/service credential/permission changes or W09/provider activation occur.

## 11. W08-F — Bounded local delivery and native registration integrity

### Actual failing seam and implementation scope

The new `--require-native-shutdown-delivery` assertion was first run against E. It failed with **`Pending shutdown native close was not delivered`**, preserved at `build/w08-probe/run-6b1439de-2fe3-47bb-bdf9-4f3c9b6c73d7/failure.json`. This exercises the actual proxy/shutdown path, not a model-only test. Pinned `VelocityServer.shutdown()` waits for registered Players, but E's pending pre-Player connection is absent from that registration list; its `fireAndForget` close notification therefore has no shutdown ownership/drain guarantee.

F keeps E separately selectable and adds `--native-lifecycle`, new templates under [`native-hook/lifecycle/`](../../LASVCPlugin/tools/w08-probe/native-hook/lifecycle/README.md), and one additional pinned upstream file: `VelocityServer.java` at the same snapshot16 revision, source SHA-256 `c83f307578985b07ae70f3af5b27d265bf8d352b0b473c35c863490e33e7a3fb`. The generator now overlays **seven upstream sources /14 generated class entries** into `build/w08-probe/native-lifecycle-snapshot16/velocity-W08-F-THROWAWAY.jar`, keeping source notices/diffs/manifests and explicit W08-F metadata. This remains a partial **class overlay**, not a full-source build or upstream-supported SPI.

Recompiling `VelocityServer` requires the executable's existing bStats relocation (`org.bstats.MetricsBase` source import→`com.velocitypowered.proxy.bstats.MetricsBase`) and a third compile-only dependency, `spotbugs-annotations4.9.8` SHA-256 `6f69d6fe9c55a54dcb30e87d8fa2d5f52246af50d7a3445246d9539ef221be1c`. The metrics branch itself is unchanged; no annotations are bundled and no ordinary Gradle dependency/source set is added. The original proxy, main plugin code and supplied references remain unchanged.

| Final F artifact | SHA-256 |
| --- | --- |
| Experimental proxy | `5fab0a7c954c412036599faeae2c964d971e00178a39f69eed3f51bef0fefb61` |
| Separate F observer | `9fd2846bf74b8632e6c1002247625e55b5c7d6cd2942990921ac3cc0eb21c8c8` |
| Generator used by final reports | `2578befb7e9be47839afd9463c923f8a5e74ff1179a4fe4b21310e94f66a2d7c` |
| Original snapshot16, rechecked unchanged | `aebade8be3b15d7c3c61514a50ce857cbf78ee87bd32e8d16d2352c6ca3e472f` |

Two local identical-input rebuilds produce identical proxy/observer hashes. F's additional logic is isolated in tools/build; normal JAR exclusion is checked by the generator and base runner. No product database, API, service credential, route/window writer, human permission, SSO process or production runtime is involved.

### Delivery, failure latch and shutdown

The experimental delivery owner has one worker, one in-flight event, a default64-entry queue (fixture range1–256), at most128 tracked login connections, default1000ms local-handler-completion deadline (fixture range100–2000ms), and **one shared3s shutdown budget**. These are prototype controls, not accepted production defaults or capacity evidence. Native event-loop state changes append immutable result/close facts without waiting for a consumer. The dedicated worker calls Velocity `EventManager.fire` and waits for its future; no consumer-completion wait runs on a connection event loop.

Before the ordinary `ProxyShutdownEvent`, F stops accepting new native tracks/registration, schedules real channel closure for tracked early login connections on their owning event loops, waits for `channelInactive` to record the close fact, then waits for the delivery worker within the same finite budget. Closure keeps any prior native authentication result and adds the next sequence with `PROXY_SHUTDOWN`; it is not a fabricated authentication failure. On this controlled normal-shutdown path, the formerly missing early connection now has **one delivered native close**. Public A/C tracking may first observe the real closed inbound as `INCOMPLETE_UNKNOWN` while waiting for consumer completion, rather than later receiving its own `PROXY_SHUTDOWN` label; those two levels remain distinct. The native fact must still show shutdown, never an invented session rejection.

Queue overflow or a failing/timed-out local event future irreversibly latches this process's delivery owner unhealthy. Unsent queued facts are counted `dropped`; the dispatched in-flight fact is counted `failed`/unconfirmed. It may already have partially executed and may still run later: timeout does **not** undo, cancel or prove non-delivery of arbitrary observer code. No automatic replay or remote receipt repair is implemented. After latching, new native connection tracking is refused and native registration cannot commit; the health/accepting check and registration commit share the same monitor, eliminating a latch-versus-new-registration race in the tested entry point. Already registered sessions are not proactively disconnected solely for an observer failure.

Summary invariants at the exercised shutdown seam include `produced = delivered + failed + dropped` when `pending == 0`, bounded peak queue/tracked counts, actual close completion and no remaining tracked connection. `drained == true` means the local worker/queue has finished, **not** that every fact was successfully processed: the fault reports have `healthy == false`, explicit failures/drops and zero pending. Even healthy `delivered` means configured local handlers completed their event future; it is not persistence, browser receipt, target admission or remote acceptance.

### Registration guard after all Login handlers

F inserts the check at native **`VelocityServer.registerConnection`**, after the awaited Login event returns, rather than relying on the last plugin priority. Both ordinary native login and the tested original LimboAPI login queue call this entry point. On the connection's owning event loop it requires live accepted native evidence (`SESSION_VERIFIED` or `OFFLINE_ESTABLISHED`), an accepting healthy delivery layer, and exact equality of original native **UUID, case-preserved name and online mode** with the actual Player. The original native authentication result remains unchanged when registration is refused.

The adversarial observer changes offline UUID, offline exact name, or fixture-online UUID at the lowest Profile priority; its lowest-priority Login handler **deliberately overrides the base probe's unconditional refusal** for these controls. Thus a passing test proves the native check is doing real work. Each mutation must produce one `REGISTRATION_GUARD` refusal with `IDENTITY_MISMATCH`, with no target-selection event. A same-field/profile-properties clone is the positive control: native registration succeeds, a separate target fixture refuses it, and a real loopback listener records **zero backend TCP connections**. Mere profile object replacement is therefore not treated as an identity change. Bare runs cover offline UUID/name and online UUID; original Limbo runs cover offline UUID/name and the same-field positive control. The mode predicate exists but an adversarial mode mutation has not been executed in this slice.

Limbo's early login-success/virtual environment can precede final native registration. These tests establish refusal **before registration/real backend entry**, not before any virtual waiting presentation. The guard does not implement real LASLOG admission, route-selected expected premium UUID matching, all post-registration mutation barriers, account linking or collision arbitration. Its current false-return path reuses upstream duplicate-login disconnect wording; a supported adapter needs a reviewed integrity/unavailable message.

### Accepted same-artifact runtime evidence

All reports are under ignored `LASVCPlugin/build/w08-probe/` and record the final F proxy/observer hashes above. Counts are per report, not summed as a single end-to-end acceptance total.

| Scenario | Report directory | Result |
| --- | --- | --- |
| Normal bare local consumer, shutdown and identity controls | `run-043609cd-c07c-4ad0-8c04-daa54a6c0b71` |32 groups;52 produced/52 completed; queue peak2/64; shutdown close1; zero failed/dropped/pending/tracked; TCP0 |
| Consumer completes each event after100ms | `run-587ac33b-7e4e-4e35-9b84-33bcfb0bd423` |32 groups;52/52; queue peak6/64; shutdown close1; same no-loss/TCP0 conditions |
| Original LimboAPI/Rememberme default ordering | `ref-combination-1f989c9c-bcad-4cfb-810b-c2f8e4c41a67` |14 clients/30 checks;27/27 local event completions; one positive-control target refusal, TCP0; clean/no proxy errors |
| Same originals, explicit pre-Limbo ordering | `ref-combination-6ac0d2d0-bec1-4199-87ec-e3a2af6eab71` |Same14/30 and27/27 conditions |
| Never-completing observer;200ms deadline | `native-failure-f8eb2237-430c-475a-9cb8-08821fa89bc5` |10 checks; produced3 = completed0 + failed1 + dropped2; trackRejected1; unhealthy, drained, pending/tracked0 |
| Stalled observer; queue capacity2,2000ms deadline | `native-failure-56d1bc95-6ed0-4637-92c4-3ea2d66a1fee` |10 checks; produced12 = completed0 + failed1 + dropped11; overflow1; peak queue2; trackRejected8; unhealthy/drained, pending/tracked0 |

Fault experiments wait for the real observer-stalled/failure signal before starting the post-failure positive registration client, so refusal is not inferred from a timer alone. The overflow run opens multiple distinct sockets while the single in-flight callback is stalled. No native HTTP application retry, event replay, server timeout relaxation or normal-main listener change is introduced.

```powershell
python tools/w08-probe/prepare_native_hook.py --java-home "$env:JAVA_HOME" --lifecycle --verify-rebuild
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --require-native-shutdown-delivery
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --require-native-shutdown-delivery --observer-mode slow
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --pre-limbo-profile
python tools/w08-probe/run_native_failure.py --java-home "$env:JAVA_HOME" --mode timeout
python tools/w08-probe/run_native_failure.py --java-home "$env:JAVA_HOME" --mode overflow
```

### Intermediate findings and remaining release gates

E's actual red shutdown report is retained. Recompiling the newly included server source initially lacked SpotBugs annotations and the packaged bStats name; fixed compile-only inputs/one relocation import corrected the build without metrics behavior changes. A first Limbo F report (`ref-combination-6e10a432...`) passed identity/delivery assertions but failed the obsolete blanket “no target attempt” assertion: the explicitly allowed same-identity positive control now intentionally reaches a target refusal. The corrected condition requires exactly that one control and actual TCP0; no identity rejection assertion was dropped. A slow bare intermediate run (`run-b0b64dc2.../failure.json`) caught the earlier public shutdown observation change; native shutdown-close ownership remains a strict separate assertion. Earlier green F reports precede the final acceptance/health serialization and are intermediate, not substitutes for the final same-artifact matrix.

F closes the specific **local** shutdown-delivery regression under tested bounds and adds actual final registration-integrity refusal. It does not supply a production provider: full upstream source build, stable ABI/multi-version/Paper-path compatibility, complete secure-profile/invalid-service200 validation, physical read-timeout/observer-exception variants, registry exhaustion stress, crash/restart recovery, exported delivery idempotency and real service credentials/admission are still open. A permanently stalled already-dispatched observer is not preempted; F bounds its own worker/queue/tracking and latches future registration, not the entire plugin executor or external side effects. Shutdown callbacks scheduled during fatal JVM exit/process loss remain unverified. The three-second budget and failure-latch policy are prototype choices, not accepted product defaults.

The registration guard requires the current healthy accepting latch and native evidence, not completion of that connection's result event: the fact can still be queued at registration. A future business registration/admission contract must supply any required evidence-acknowledgement barrier itself. This experiment creates no detached or remotely reusable allow.

The formal plugin code and26 normal + prior unchanged six reference JVM evidence are unaffected; F is exercised through javac, Python syntax and actual isolated proxy/protocol fixtures. A final no-native-flag official snapshot16 control (`run-a1f8d855-1b8d-4da0-9e5c-1bc047aab9c8/evidence.json`) passes all29 D checks and ordinary-artifact exclusion again. **No production/source-build/provider acceptance, R02/R03 retry policy, W09 API/schema/route/window/challenge/permission or SSO change follows from these local results.** Next work remains a reviewed complete-source native hook and broader security/lifecycle compatibility evidence, with policy choices handled separately.

## 12. W08-G — Complete Java-source build and strict response experiments

### Build scope and provenance

G builds the complete upstream API, native **Java** module, proxy, build logic and deprecated-Configurate packaging through the upstream Gradle9.6.1/Shadow task graph, at commit `00759e52790e85e148efc08adb7e7dd29e6c5110`, Git tree `9a88b11fe7fbaa9811ce2c49760b50839b6dba9b`. It is not the E/F technique of recompiling selected classes against the official executable. The12 shared-library resources tracked under `native/src/main/resources` are copied and hashed, **not recompiled**; Windows runtime/testing uses Java fallback paths. This is not an official build16 recreation or accepted release/provider.

The clean, detached baseline checkout is `LASVCPlugin/build/w08-probe/velocity-source-snapshot16/`. An initial unmodified-source `:velocity-proxy:shadowJar` succeeds with API/native/proxy compilation and produces a local baseline SHA-256 `39489fa24de24449f694287011fb062a27378231e94c13c96e4b6d7bd3e15019`, different from the downloaded official reference. The baseline source remains clean. A separate `velocity-native-source-snapshot16/` checkout receives the F hook/delivery/registration changes plus G validation changes. All notices/source context remain there, outside normal plugin source sets. No SSO, production proxy, existing game save or official/supplied JAR is changed; there are no commits, pushes or upstream submissions.

[`prepare_native_source.py`](../../LASVCPlugin/tools/w08-probe/prepare_native_source.py) verifies baseline commit/cleanliness, rejects unrelated experimental source inputs, checks the seven original source hashes in canonical Git LF form, and records raw checkout-byte hashes as well. The Windows checkout uses CRLF for some files: a first raw-byte pin check correctly failed and was replaced by explicit canonical-LF verification **with both hashes retained**, not a silent content mismatch waiver. The full build uses upstream unrelocated bStats source imports; Shadow performs the original relocation, unlike F's binary-overlay compile workaround.

The separate [`native-source-build.init.gradle`](../../LASVCPlugin/tools/w08-probe/native-source-build.init.gradle) enables dependency locking, reproducible archive metadata, visible `W08-G` manifest identity, the resolved-artifact inventory and test-only prototype guard properties. It changes no repository or dependency version. Output lives under `native-source-snapshot16/`: the source-built JAR/observer, timestamped build logs/manifests, `source.patch`, generated lock hashes, new-source/shared-library hashes, `w08-resolved-inputs.json`, test summaries and `rebuild-evidence.json`. `source.patch` contains tracked source edits; the four new native sources are independently recorded by hash and retained in the experimental tree. This is not a self-contained supply-chain archive or a general distribution package.

| Accepted source-build input/output | Identity |
| --- | --- |
| Source-built experimental proxy | `b2aede8bc7655eb8e9f4b9220897df22771ff203d27d0ca2f1b8d5864fa91d6f` |
| Separate observer | `19e52d3b1a23239176bf29c3cd1f2308f971d734b36d2f70ed1d21b55bd72801` |
| Resolved-input inventory | SHA-256 `3cdc88365eaeab90f65c290df752c513317ace145e7a9d07092bcacc062ea1a5`;492 configuration/artifact entries,127 unique artifacts |
| Full rerun pair | `build-1792850116763066300.log`, `build-1792850185304233000.log`; both26 actionable tasks executed, all requested Java compile/archive/test tasks rerun |
| Local rebuild verdict | `native-source-snapshot16/rebuild-evidence.json`: identical proxy, observer and dependency-inventory hashes |
| Upstream changing dependency | `com.velocitypowered:velocity-brigadier:1.0.0-SNAPSHOT`, actual JAR SHA-256 `2d6646ed46d8052fc9f0d504309a0294d08a7c75d534fd84f11db0850cefdcb2` |

The second full rerun is offline and succeeds after initial resolution. Locks pin versions/configurations; they **do not freeze a changing snapshot's contents**. Content hashes describe actual artifacts used, not a promise that a fresh online build at the same commit resolves the same bytes. Build-tool/plugin resolution is not completely archived by the492 project-configuration records. Same-input local reproducibility does not imply cross-JDK/platform or official-release reproducibility. Upstream Shadow's Kotlin metadata duplicate warning, changing-module warnings, javac deprecation/unchecked warnings and Java native-access/test-agent warnings remain recorded. Formatting/Checkstyle/release tasks were not claimed by the requested build/test task set.

### Actual red cases and validation changes

First, an F-equivalent hook was built from the complete source tree with strict response validation disabled. Two actual failures were retained:

- `run-632e40c9-e24b-443b-84e0-100306a54956/failure.json`: HTTP200 JSON `null` leaves the synthetic client waiting until its existing socket timeout, rather than receiving an immediate safe refusal.
- `run-ed048d00-0eed-4091-aa56-cfa49b0aae6d/failure.json`: a complete HTTP200 profile for **a different name** reaches native `SESSION_VERIFIED`/Profile under the same connection handle. The strengthened regression follows that handle, not requested-name event labels; renamed events cannot evade it. The base probe still refuses Login, so this is not evidence of a production gameplay bypass.

G's `--strict-validation` therefore changes experimental native validation, not merely logging. Before decoding a200 into accepted evidence it requires an object, a32-hex-character **string** UUID, a1–16-character ASCII Minecraft **string** name matching the requested login name case-insensitively, and a properties array. Each property requires string name/value; a present signature must be a string. Unknown extra fields remain allowed. Invalid structure/JSON/UUID/name/properties emits `SESSION_RESPONSE_INVALID`, sends the existing safe service-unavailable disconnect, and returns before `AuthSessionHandler`, native verification success or Profile/Player events. The existing key-holder rejection branch now returns after requesting disconnect instead of continuing toward auth initialization. Missing/expired/bad secure-profile validators also emit an immutable rejection fact before normal PreLogin and retain native disconnect behavior.

The identity policy boundary matters: case-insensitive comparison is used **only** to associate an official session-service name response with its requested name; the exact returned spelling remains immutable original evidence and final profile spelling. A positive `W08RespCase` control returns `w08respcase`, succeeds as a synthetic native session fact and preserves that spelling. Offline exact-name UUID generation and route-name normalization are unchanged. This experimental validation contract is not a new accepted LASLOG business/routing policy or a complete official-response/signature specification.

### Source-built runtime matrix

Every report below uses the accepted source-built proxy/observer hashes above; tests are scoped independently, not summed into one E2E acceptance count. Generated reports are under `LASVCPlugin/build/w08-probe/`.

| Scenario | Report directory | Result |
| --- | --- | --- |
| Bare D/F lifecycle/identity regressions plus six malformed200 cases and canonical-case positive control | `run-29e2bd1b-fbd0-4a93-b988-25114d81bfb7` |39 groups;66/66 local event completions, shutdown close1, TCP0 |
| Same cases with100ms consumer completion delay | `run-e4f3d318-bc1b-415a-a6f7-3c7b312c11eb` |Same39 /66-of66 /TCP0 conditions |
| Missing/expired/invalid-signature secure profiles and actual server-side idle-read timeout | `native-security-dfb7e691-2664-44d9-b4ba-3e5f73dccfe4` |8 checks;7/7 local native facts; no session HTTP; clean shutdown |
| Original LimboAPI/Rememberme, default profile ordering | `ref-combination-14e0cc95-bfb5-4ac9-b8ff-aad049d78343` |14 clients/30 checks;27/27 local facts; only positive-control target refusal; TCP0 |
| Same original binaries, explicit pre-Limbo ordering | `ref-combination-ff048450-ea5e-4741-abd5-a8297c926949` |Same14/30,27-of27,TCP0 conditions |
| Never-completing observer with200ms bound | `native-failure-6526af40-ac35-4be3-bc64-1ba0cdc6c759` |10 failure-accounting checks; produced3 = completed0 + failed1 + dropped2; refused new track1; no pending/tracked work |
| Queue capacity2 overflow with stalled observer | `native-failure-9b3b3686-1041-4bbb-9e68-b21c9a1c0ca0` |10 checks; produced12 = completed0 + failed1 + dropped11; overflow1; refused new track8; no pending/tracked work |

The six invalid200 fixtures are wrong name,JSON null,invalid JSON,malformed UUID,numeric name,and non-array properties. Each receives an immediate encrypted refusal, has one `SESSION_RESPONSE_INVALID` plus separate closure, and **no** `SESSION_VERIFIED`, Profile, Permissions or Login event for that native handle. No body/token/key contents are logged. This is six structural examples, not exhaustive JSON/parser fuzzing or response-size enforcement.

The security probe uses1.19.2/protocol760 with secure-profile enforcement enabled only in its disposable configuration. Missing public key, expired synthetic2048-bit RSA public key and an invalid512-byte synthetic official signature are all rejected **before public PreLogin**; no normal business attempt/Player is invented. Each has a unique native handle and result1→close2. A separate1.18.2 connection waits without encryption response; the proxy's actual1000ms fixture read timeout closes it. Its only native fact is pending→`CLOSED` with `READ_TIMEOUT`, not a fabricated authentication result. Session HTTP request count is zero. This does not verify any valid Mojang-signed key/account or all secure-profile revisions, nor the post-HTTP valid-key holder mismatch race.

### Upstream Java suites and build commands

Both full rebuilds actually execute these existing upstream suites, with prototype guard properties supplied only to their test JVMs:

| Module | Passed | Skipped | Failed/errors |
| --- | --- | --- | --- |
| API |17|0|0 /0|
| Native Java |4|4|0 /0|
| Proxy |204|0|0 /0|
| Total |**225**|**4**|**0 /0**|

The four Windows skips are Linux-only native cipher integrity plus native compression integrity/under-reported-size/sanity checks. They are not counted as passed platform validation. Shared libraries were neither rebuilt nor exercised as Linux binaries. XML reports under the experimental tree and timestamped `upstream-test-results-*.json` retain counts, skipped names and report hashes. These upstream tests are **separate** from ordinary LASVCPlugin's existing26 and prior six original-Rememberme tests; no arithmetic promotion to business/backend delivery evidence is made.

Source fetch/build instructions, clean-tree checks and environment-only JDK/cache/network inputs are in [the source-build guide](../../LASVCPlugin/tools/w08-probe/native-hook/SOURCE-BUILD.md). Main reproducible commands from `LASVCPlugin/`:

```powershell
python tools/w08-probe/prepare_native_source.py --java-home "$env:JAVA_HOME" --offline --strict-validation --rerun-tasks --tests --verify-rebuild
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --native-source-build --strict-responses --require-native-shutdown-delivery
python tools/w08-probe/run_native_security.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --pre-limbo-profile
python tools/w08-probe/run_native_failure.py --java-home "$env:JAVA_HOME" --mode timeout --native-source-build
python tools/w08-probe/run_native_failure.py --java-home "$env:JAVA_HOME" --mode overflow --native-source-build
```

Git fetch initially stalled and left a lock only in the newly created ignored checkout; after verifying no associated Git process remained, that stale generated lock was removed and the exact commit fetched using session-local network arguments. Initial plugin/dependency resolution failed or exceeded a terminal deadline; later bounded builds completed without changing repository versions or persisting workstation network configuration. These are local setup observations, not upstream runtime fixes. The source generator uses a finite build watchdog and retains separate logs; no test timeout/retry/default was increased to hide the actual invalid-response red cases.

### Remaining boundaries

G closes the selected Java-source-build provenance gap and adds scoped malformed-response refusal/invalid-secure-profile/physical-timeout coverage. It does not complete W08. Shared-library source compilation/Linux acceptance, exhaustive secure-profile valid paths, response byte/property count limits, duplicate JSON fields, official-service response compatibility, registry exhaustion/observer exception/late-effect variants, process-crash recovery, exported event idempotency, evidence acknowledgement before business registration, supported native ABI, multi-version/Paper native paths, real clients/accounts and real LASLOG service registration/admission remain open. `SESSION_VERIFIED` in these probes is still a synthetic session fixture fact, not a credentialed official login.

F's local-only completion/latch caveats remain: a timed-out dispatched observer can execute partially/later, completion does not prove durable/remote acceptance, and registration can precede delivery of its queued result fact. Source-level early validation now rejects the tested wrong-name/schema responses, but final-target authorization and every post-registration identity mutation are not supplied. The global failure latch and timing/capacity constants remain prototype choices. No R02/R03 window predicate, provider/release/licensing decision, W09 API/schema, route/window/challenge write, human capability or SSO/production mutation follows from G. The catalogue remains V36/`w07-p1`/46. Next work is reviewable supported-hook packaging/compatibility and the remaining security/lifecycle contract, with product choices kept explicit.

Final isolation checks: Python compilation and scoped whitespace/conflict-marker scans pass; the clean baseline still reports the exact commit/tree above and no changes. A no-experiment-flag official snapshot16 control (`run-98b6263b-47b5-47cd-ac76-016b9199daf7/evidence.json`) passes29 D checks, with `runtimeSha256` equal to the original official `aebade8b...` JAR and ordinary-artifact exclusion intact. No experiment runtime process remains after the runners finish. Existing uncommitted workspace changes are preserved.

## 13. W08-H — Review bundle, clean reconstruction and incompatible-input refusal

### Frozen patch and trust boundary

H packages the already-tested G/F experiment for review; it adds no native Java behavior. [`native_bundle.py`](../../LASVCPlugin/tools/w08-probe/native_bundle.py), the [bundle guide](../../LASVCPlugin/tools/w08-probe/native-hook/REVIEW-BUNDLE.md), `review-support.json` and the separately reviewed `review-bundle-anchor.json` are the tracked entry points. Generated bundles, disposable clones, artifacts and evidence remain under `LASVCPlugin/build/w08-probe/`.

Accepted `native-review-v3.zip` contains17 payload files plus `bundle-manifest.json`: a canonical patch for **seven modified and five new paths**, a standalone Python tool, two Gradle init scripts, seven lockfiles, the492-entry dependency inventory, observer source, API MIT/proxy GPL license texts, support profile and guide. The five additions include all four native Java files **and the G experiment marker**; H closes G's tracked-diff-only packaging gap. Existing source notices/headers remain. The ZIP contains no executable proxy, reference plugin binaries, credentials or workstation network defaults.

| Reviewed input/output | SHA-256 |
| --- | --- |
| Review v3 ZIP |`7209aa6acb9dbf4d79dfefca688205f98081b3f0e96221d78174671ebc901180`|
| Externally pinned bundle manifest |`301849342d591638ad6665165540fc9fff5ddf94545b0718748e502bec6ecfcb`|
| Local support profile |`2e43fa936093464acefd0df30300e48d126718d96b80881d363c1be3f50d80ea`|
| Reconstructed proxy, unchanged from G |`b2aede8bc7655eb8e9f4b9220897df22771ff203d27d0ca2f1b8d5864fa91d6f`|
| Recompiled observer, unchanged from G |`19e52d3b1a23239176bf29c3cd1f2308f971d734b36d2f70ed1d21b55bd72801`|
| Resolved input inventory, unchanged from G |`3cdc88365eaeab90f65c290df752c513317ace145e7a9d07092bcacc062ea1a5`|

The external anchor pins the **entire manifest**, not merely a self-reported payload hash. Rewriting both a payload and its manifest cannot pass that anchor. The packaged standalone tool requires an explicitly supplied, independently reviewed manifest digest; it cannot trust a digest supplied only by the same downloaded payload. This is local hash-based review, not signing, author identity or upstream release provenance. Rewriting the trusted tool/anchor can redefine trust.

The allowlist is deliberately exact: snapshot16 commit/tree from §12, tested Java25/Gradle9.6.1, accepted G proxy/observer/inventory, native API marker and `javap -public` signatures for `InboundConnection`, `W08NativeSnapshot` and `W08NativeObservationEvent`. Original LimboAPI013034d and Rememberme1.1 hashes identify the prior tested plugin inputs, not unrestricted plugin compatibility. Official unmodified Velocity and other artifacts/revisions are refused; there is no name/close-only correlation fallback.

### Actual red case: lock mode changes duplicate resources

Candidate v1's clean reconstruction compiled successfully and matched all492 dependency entries, but its JAR was `3e757cd33b0fb6eb666b66167952dc00d49d957a3ba3d232e2424710bdffc97e`, not G. Entry comparison found no added/removed entries and identical class contents; exactly two resource contents differed:

- `META-INF/LICENSE.txt`: G retained the QOS/SLF4J license, while reconstruction retained the Checker Framework qualifiers license.
- `META-INF/services/org.spongepowered.configurate.loader.ConfigurationFormat`: G retained the Gson provider, while reconstruction retained the Hocon provider.

These are not harmless archive timestamps. Upstream Shadow excludes duplicate paths by precedence. Moving the dependency checker from eager resolution to each configuration's original `afterResolve` boundary **alone** still produced the same wrong digest in v2. G's commands always used `--write-locks`; the initial reconstruction only consumed existing locks. Matching G's lock-writing mode reproduced G exactly, with unchanged dependency content and resulting lock bytes. H consequently fixes `--offline --write-locks --rerun-tasks`, checks contents at original resolution boundaries and rechecks all seven frozen locks after the build. It neither relaxes the expected digest nor copies G resources/classes into the output.

Initial v1/v2 bundles are retained. The original rejected v1 clone/log is `native-review-rebuild-1792854693647869400`; v2's successful controlled rerun used `native-review-rebuild-1792855276926590400`. Original Shadow duplicate-resource/service/license completeness is **preserved, not repaired or accepted for distribution**. Same-directory G rebuilds did not establish arbitrary build-mode/platform reproducibility; this exact reviewed mode is the H acceptance boundary.

A further single-variable control, `verify_native_lock_mode.py`, holds the fresh patched checkout, both init scripts, inventory, offline flag and forced task rerun fixed, changing only `--write-locks`. Read-only locks reproduce `3e757cd3...` with exactly the two resource differences and492 matching records; enabling lock writing on that checkout reproduces `b2aede8b...` plus the exact observer and unchanged locks. Report `native-review-lock-mode-1792856484172654600.json` retains both build logs, byte-level entry comparison and checks. It does not replace the independent runtime-evidence pointer or add another runtime matrix.

### Independent reconstruction and executable checks

The packaged tool uses only Python's standard library plus the supplied JDK/Git/Gradle cache. It does not import/execute `prepare_native_source.py` or `prepare_native_hook.py`. It clones the clean exact baseline into a new directory, applies the frozen patch with index-aware canonical conversion, copies locks and checks revision, all12 source digests, exact changed surface, untracked inputs, locks and bundled native bytes. Index changes are confined to the new clone. The build is offline; after native Java/Shadow compilation it checks the whole JAR digest, marker/signatures and inventory, then recompiles the packaged observer and checks its G digest.

`native-bundle-check.init.gradle` checks each recorded project configuration when it resolves, including changing Brigadier **content**, before its compiler/archive consumer uses it. Its final coverage report contains492 matching records. This does not pin/sandbox Gradle/plugin/build-logic bootstrapping, which executes earlier; the ZIP is not a complete build supply-chain/cache archive. Existing native shared libraries remain hashed upstream resources, not rebuilt binaries.

Accepted fresh standalone build root is `native-review-rebuild-1792855681638781700`; log `native-review-rebuild-1792855681638781700-build-1792855682833423000.log`, SHA `173725ef5983c2396efbc3483c7056e2beb68abb6b2ed021432f6f3c804b597c`. `native-review-rebuild-evidence.json` records both artifact paths/hashes, runner SHA `2298e51778a13613df3198cbe682fdea4bbb4cbc065f9c55396cfa3556cc272e`, options, ABI checks and dependency report.

| H check | Actual result/evidence |
| --- | --- |
| Independent proxy + observer | Exact G digests;492 input records/seven resulting locks match; three public API contracts checked |
| Normal bare runtime loaded from independent build |39 groups,66 produced/66 locally completed,0 failed/dropped, pending shutdown close1, forbidden backend TCP0; `run-13126a35-231e-4426-ac27-021433da0d11/evidence.json` |
| Incompatible-input probes |13 passed; `native-review-checks-1792855942722945300/evidence.json` |

The13 probes reject altered patch bytes, unexpected payload, a self-consistent payload/manifest rewrite, standalone use without an external anchor, a different real repository revision, dirty exact-revision baseline, changed native source, changed shared-library bytes, changed lockfile, extra untracked Java source, official unmodified proxy, the same-class/different-resource rejected artifact, and wrong Brigadier content. Mutations use separate fresh copies/checkouts; the accepted build root is not mutated. The wrong-content probe changes only a disposable expected inventory, not shared cached dependency bytes. Its API compile task fails at configuration resolution, emits **no API class files or proxy JAR**, and never reaches proxy Shadow; earlier build-logic/deprecated-Configurate tasks may execute.

The first negative harness incorrectly required the API task name to be absent from the log. Gradle reports `compileJava FAILED` even though dependency resolution prevents compiler output. The corrected check verifies that failure boundary, absent class files and absent proxy archive; the retained earlier failure log is `native-review-rebuild-1792855858298664400-build-1792855860659228300.log`. This was a test interpretation correction, not a weakened dependency check.

From `LASVCPlugin/`, after supplying a valid external JDK/cache and the already-reviewed bundle/anchor:

```powershell
python tools/w08-probe/native_bundle.py verify
python build/w08-probe/native-review-v3/tools/native_bundle.py build --baseline build/w08-probe/velocity-source-snapshot16 --work-base build/w08-probe --java-home "$env:JAVA_HOME" --manifest-sha256 301849342d591638ad6665165540fc9fff5ddf94545b0718748e502bec6ecfcb
python tools/w08-probe/verify_native_bundle.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --native-source-build --native-review-build --strict-responses --require-native-shutdown-delivery
```

Export is explicit and refuses to overwrite a version. A fresh review exports with `native_bundle.py export`, reviews the complete patch/manifest and separately records its external anchor. This is a tested-input reconstruction package, **not a supported SPI/provider release**. H does not rerun/aggregate G's slow/Limbo/security/fault or225-pass/four-skip upstream suites as new H results. Valid-account/response bounds/native Linux/platform/third-party/runtime-license compatibility, registry/observer/crash/export recovery, durable/business evidence acknowledgement, Paper/multi-version/real clients and service registration/admission remain open. R02/R03 and provider policy remain explicit decisions; W09 is not activated. V36/`w07-p1`/46 remains the domain catalogue.

Final H checks: the frozen bundle verifies all17 payloads against the external manifest anchor; four changed/new Python tools compile; scoped whitespace/conflict checks pass; the upstream baseline remains clean. Process inspection after the final control shows no W08 Java/Python runtime left running. Other workspace sessions/processes and pre-existing uncommitted changes are preserved.

## 14. W08-I — Observer exceptions, late effects and native registry capacity

### Question, inputs and isolated fixture

I asks three actual-runtime questions: does a normally completed Velocity event future mean every observer succeeded; can an already-dispatched timed-out callback still act; and how does the128-entry native tracking registry behave at exhaustion/reuse? This is a boundary investigation on H's **unchanged** proxy, not a new native source build or a supported-provider fix.

[`run_native_lifecycle_i.py`](../../LASVCPlugin/tools/w08-probe/run_native_lifecycle_i.py) verifies H's external bundle anchor/artifact/API and compiles the separate [`W08LifecycleFixture.java`](../../LASVCPlugin/tools/w08-probe/native-hook/lifecycle-i/W08LifecycleFixture.java) against it. The [fixture guide](../../LASVCPlugin/tools/w08-probe/native-hook/lifecycle-i/README.md) records assumptions and verdicts. Each disposable loopback proxy loads exactly `velocity` and `las-w08-lifecycle-i`: neither the base public probe nor the H observer can hide these cases behind its denial/capacity behavior. It uses public/experimental APIs, without reflection or native source changes.

| Input | SHA-256 |
| --- | --- |
| H proxy, reused exactly |`b2aede8bc7655eb8e9f4b9220897df22771ff203d27d0ca2f1b8d5864fa91d6f`|
| I fixture JAR |`76f3fc7099c8d0dbca228291b7e8c10589a53d30230976908ac8ba817539ad55`|
| I Java source |`911a577adfbd869b7cde915510799251c6260daf0bec2417183df6a72c1d3c15`|
| I runner |`a567d29814e58740f7a5d46e6d8acf49e6fccc55d12f12a596aa074a45ab8453`|

Accepted parent is `LASVCPlugin/build/w08-probe/native-lifecycle-i-6cf23ce8-8a27-40c3-8cd3-0f307b737352/`. Its aggregate `evidence.json` retains per-mode report hashes. Every per-mode report explicitly says `supportedProviderReady: false` and names the known gap. `passed` means the observations/accounting match the boundary assertions, **not that the discovered gaps were repaired**.

### Actual results

| Mode/report under accepted parent | Boundary checks | Actual native summary/verdict |
| --- | --- | --- |
| `throw-sync/evidence.json` |11|4 produced/4`delivered`,0 failed/dropped,healthy; one deliberately thrown/logged observer exception, later tail handler still executes; both offline controls register and then reach independent target refusal |
| `throw-async/evidence.json` |11|Same counts/healthy behavior using an exceptional `EventTask` continuation; one expected logged error |
| `late/evidence.json` |12|3 produced =0`delivered`+1 failed/unconfirmed+2 dropped; unhealthy,trackRejected1; one callback effect occurs after explicit post-timeout release, but cannot restore native registration/tracking |
| `registry/evidence.json` |15|128 distinct held online connections,129th socket closed,existing128 remain open; a freed slot is reused without restart and a later offline control reaches independent target refusal;132/132 normal future completions,trackRejected1,peakTracked128,healthy,no queue overflow |

All four modes shut down cleanly, drain to zero pending/tracked work and count zero forbidden backend TCP connections. Throwing modes have exactly one **expected** handler error each, not zero-error compatibility results. Late/registry modes have no handler error. These probes add no new upstream225-pass/four-skip result and do not rerun H's39-group or G's slow/Limbo/security/fault matrices.

### Exception gap: event-future completion is not consumer success

The fixed snapshot16 `VelocityEventManager` source at commit `00759e52790e85e148efc08adb7e7dd29e6c5110` catches synchronous listener exceptions, logs them, and continues. `ContinuationTask.resume` likewise logs exceptional continuation completion and resumes later handlers; the aggregate event future ultimately completes normally. Runtime controls prove both paths, including a lower-priority native tail handler and registration after the first failure.

`W08NativeDelivery` only waits on `EventManager.fire(event).get(...)`. In these cases it sees normal completion, increments its frozen field named **`delivered`**, records no failure and leaves health true. Thus previous F/G/H counts mean normal **event-chain future completions**, not that every observer successfully processed an event. Event-future exceptions/timeouts/queue overflow and exceptions swallowed by the event manager are different surfaces. Generic observer throws currently do **not** reliably trip the prototype's failure latch. Native registration can still succeed, followed here by an independent target refusal; this does not prove a required external consumer accepted evidence.

This narrows earlier wording rather than rewriting their numeric evidence. A required consumer needs an explicit success/failure contract under its own ownership; treating a normal broadcast future or an absence of logged errors as business acknowledgement is insufficient. I does not modify Velocity's general exception-isolation policy or add a business acknowledgement API.

### Late effect: timeout is not cancellation or recovery

The first native RESULT callback waits on a disposable `release-callback` file. Login waits independently on `release-login`. The runner first observes native200ms completion timeout, verifies no effect has occurred, then releases the callback and waits for its actual effect and event tail. Only then does it release Login. This demonstrates a **real post-timeout local effect**, not a timing guess or a replay.

The captured RESULT snapshot remains the original immutable evidence. Callback completion does not alter the recorded failed/unconfirmed count or clear health. The held Login reaches the native registration guard and is refused with `OBSERVER_UNAVAILABLE`; a subsequent connection is rejected from tracking. The two later closure facts are counted dropped, while the previously dispatched RESULT can already have executed. There is no rollback/preemption, remote write, durable receipt or crash/restart guarantee in this fixture.

### Capacity gap and controlled recovery

The registry mode opens128 real758 sockets with unique handles, each held after an encryption request without sending an encryption response. A129th login is refused from native tracking and its socket closes. Existing128 sockets remain open; closing one and observing its CLOSED tail frees a slot, then a new socket reaches encryption with a new handle. The remaining held sockets close serially through CLOSED-tail barriers, keeping queue pressure separate from tracking capacity. An offline control afterwards registers and reaches the independently refused target. The summary accounts132 events,peakTracked128,trackRejected1,healthy with no overflow/loss.

However, the129th connection still emits one public **PreLogin**. `W08NativeObservation.login()` requests close after `track()` returns false but returns `void`; `InitialLoginSessionHandler.handle(ServerLoginPacket)` continues into event dispatch before its later liveness checks. The initial red report observed a still-open snapshot at that callback; the final report observed `closed: true`. This ordering variation is itself a reason not to equate PreLogin/accessor presence with successful native admission. Neither run shows Login/registration for the refused online socket; rejected offline/crypto variants and every race are not proven safe.

The original assertion "no PreLogin after capacity refusal" failed in `native-lifecycle-i-79434631-d1cf-4073-9f34-a347ed7e590a/registry/evidence.json`. Its error cleanup then closed128 held sockets as a burst and overflowed the64-event queue (129 produced,1 completed,128 dropped). That summary is cleanup-confounded and is **not evidence that registry exhaustion itself must globally latch unhealthy**. The final probe records the callback escape as an uncorrected gap and serializes cleanup to isolate capacity/reuse. It does not pretend the intended early-abort contract now passes.

### Reproduction and next gates

From `LASVCPlugin/`, with the already-reviewed H bundle/reconstruction and Java25:

```powershell
python tools/w08-probe/run_native_lifecycle_i.py --java-home "$env:JAVA_HOME"
```

Optional `--mode throw-sync`, `throw-async`, `late` or `registry` limits the probe. Config/control files and all compilation/logs live only under generated run directories. Callback200ms,queue64,registry128 and30s read timeout for held synthetic waits are **fixture settings**, not product defaults or production timeout changes. Clients send no official credentials/encryption response; encryption-request bodies are discarded. File gates are local test controls, not remote evidence. The runner closes its own sockets/listener and stops its own proxy.

Next technical work is now more specific: make required-consumer success/failure explicit independently of swallowed broadcast-listener errors, and stop refused native tracking **before** PreLogin dispatch. Rejected offline/racing paths, observer side-effect ownership/expiry and crash/replay reconciliation still require evidence. Mandatory-consumer registration/ack semantics must be reviewed narrowly rather than silently promoted to a business endpoint or authorization barrier. Stable provider/ABI/native-platform/valid-account/service/response limits, durable business acknowledgement and the remaining W08 gates remain open. No R02/R03 predicate/reopening choice, route/window writer, W09 activation or capability follows; V36/`w07-p1`/46 remains unchanged.

Final I checks: Python runner syntax, isolated Java compilation/runtime and scoped whitespace checks pass; H's17 frozen payloads still verify. The upstream baseline retains its exact commit/tree and clean status. Final process inspection finds no W08 Java/Python runtime left running. Existing workspace changes and unrelated processes remain preserved; no commit or production/SSO operation was performed.

## 15. W08-J — Stop rejected native tracking before PreLogin

### Actual red and the minimal native fix

J fixes the specific I callback-admission gap. A new strict run on unchanged H requires a rejected native track to stop **before PreLogin**. `native-lifecycle-i-0f905171-037c-4db3-976c-6a0ae9ef8837/registry/evidence.json` actually fails with `Rejected native tracking still dispatched PreLogin: W08IOverflow`. Unlike I's first red, serial cleanup here leaves129/129 normal future completions,healthy,peakQueue1,zero overflow/drops. The callback escape is therefore reproduced without the bulk-cleanup queue confound.

[`native-admission.patch`](../../LASVCPlugin/tools/w08-probe/native-hook/admission-j/native-admission.patch) applies on top of frozen H v3 and edits only two Java units:

1. `W08NativeObservation.login()` returns `boolean`. The first successful track returns true; rejected tracking still records `OBSERVER_UNAVAILABLE`/requests physical close, then returns false. A repeated invocation is not re-admitted; the upstream packet-state assertion already requires the initial login state.
2. `InitialLoginSessionHandler.handle(ServerLoginPacket)` checks that result and returns immediately on false, before secure-key validation, PreLogin, profile or authentication work. Its `return true` means **packet consumed**, not login accepted.

An explicit J resource marker is added, with `requiredConsumerAcknowledgement: false`. Public snapshot/accessor/event APIs are unchanged, while the internal method descriptor intentionally changes from void to boolean. J therefore compiles the **entire upstream Java tree**, not an overlay that assumes binary compatibility. No alternate verifier, retry, UUID/name routing or business policy is added.

### Source/build review envelope

[`prepare_native_admission.py`](../../LASVCPlugin/tools/w08-probe/prepare_native_admission.py) verifies/reconstructs H into a new isolated clone, checks/applies the J delta using that clone's index, then builds through the inherited content checker and a derived init with explicit J archive identity. All13 cumulative source paths, seven locks and12 retained native resources are checked. `--offline --write-locks --rerun-tasks` preserves H's reviewed build mode and492 dependency contents. No source generator reruns G/F replacements; H/G trees, outputs, frozen17-payload v3 bundle and trust anchor remain unchanged.

Accepted source root is `native-review-rebuild-1792912061665697200`; candidate directory `native-admission-j/candidate-1792912061523026000/` retains the delta/init,manifest,build log,proxy and observer. The cumulative source surface is H's12 paths plus the J marker. Existing source/license notices are inherited from H; this delta/candidate is not a new complete release/supply-chain archive.

| Reviewed J input/output | SHA-256 |
| --- | --- |
| Proxy |`042eb0f9de886d874fc5452dd3a8dd433b89c667249adaa892c3e957839898ae`|
| J delta |`2762db82a4115fa0cdf2d9abfd2095cfe94fa18b0523299b50f4ea7d99652ce7`|
| Derived J build init |`65f311f864f4c544a7cbba1013f8fbfa5c49ffb805d3db7ea6929768b306aa5a`|
| Builder |`68ae6dc5d94cc0f0f411d30f99f6241d222abc6bc9a9b4a97f8fc5b91e40b911`|
| Build log |`c5baaefd66215247a37f1a05dbedc46e44320ac0983199064cbf595cbed4d681`|
| Observer, unchanged from H |`19e52d3b1a23239176bf29c3cd1f2308f971d734b36d2f70ed1d21b55bd72801`|
| Dependency inventory, unchanged from H |`3cdc88365eaeab90f65c290df752c513317ace145e7a9d07092bcacc062ea1a5`|

`admission-j/review.json` separately pins the exact J proxy/delta; it is a local reviewed hash anchor, not signing or stable upstream/provider acceptance. The loader checks the H seed, source revision/tree,delta/init/content hashes, exact proxy/observer, markers/manifest identity, inherited public signatures and internal boolean method. It does not silently fall back when mismatched. The original **H runtime verifier still rejects J** with `Unsupported native runtime artifact digest`; its allowlist was not widened.

Compared entry-by-entry with H, J adds only `META-INF/W08-J-THROWAWAY.json`, changes the manifest identity and changes three class entries emitted by the two edited Java units (`W08NativeObservation`, `InitialLoginSessionHandler`, nested `LoginState`). All other archive entry contents match, including the duplicate license/Configurate resources discussed in H. This is one fresh complete-source build with fixed reviewed mode, not a cross-platform/general rebuild guarantee. Build/plugin bootstrap coverage and unchanged native-library limitations still apply.

### Strict refusal and regression results

The lifecycle fixture now records native close cause and accepts `--expect-prelogin-abort`. With that flag, full capacity tests **both online and offline** refused requests, requiring no PreLogin/Login, a unique PENDING close with `OBSERVER_UNAVAILABLE`, no invented auth result and no damage to existing128 waits. Releasing a slot admits a new handle; after serial cleanup an offline registration control reaches only independent target refusal. After an observer timeout the same two new modes must stop before PreLogin. `--native-admission-build` loads the reviewed J artifact and requires these strict assertions.

Accepted lifecycle parent is `native-lifecycle-i-07364dc8-1202-4e37-9898-04768ae68804/`; this shared runner retains its I-named directories/schema, but records the J runtime/provenance and `expectNativePreLoginAbort: true`. Updated fixture JAR is `34e597f752ac137d6ba62d1739e48f67f46c3bf0a198e5b9b40c7acb8fea251c`; Java source `395536ed158e5e8f68f759325e918972a636b876274b3d9114c3bc39a79f6fb1`; runner `232c8b003ae184ca85267cfca67d777a40f2eb55192fd3267574f09b233d8937`.

| J execution | Actual checks/results |
| --- | --- |
| Strict registry |15;133 produced/133 normal future completions,0 failed/dropped/overflow,peakTracked128,trackRejected2,healthy; both refused modes stop before PreLogin,existing work/reuse preserved |
| Late callback/failure-latched refusal |12;4 produced=0`delivered`+1 failed/unconfirmed+3 dropped,trackRejected2,unhealthy/drained; online/offline early refusal,late effect cannot clear latch |
| Sync throw / exceptional continuation controls |11 each; each4`delivered`,0 failed/dropped,healthy,one expected handler error; demonstrates remaining exception-ack gap rather than a repaired observer contract |
| Normal bare `run-4fa2080f-53ca-4949-9080-dbe26b184e48/evidence.json` |39 groups,66/66 normal completions,shutdown close1,0 loss,forbidden backend TCP0 |
| Original Limbo/Rememberme default `ref-combination-4399adce-de89-4daa-8db2-4788d37ba7df/evidence.json` |14 clients/30 checks,27/27 normal completions,0 proxy errors,TCP0 |
| Same originals,explicit pre-order `ref-combination-a850d967-20aa-4eb8-b913-471cc5ad3e1b/evidence.json` |14 clients/30 checks,27/27 normal completions,0 proxy errors,TCP0 |

All lifecycle modes drain/close cleanly with zero pending/tracked work and forbidden backend TCP0. The throw controls intentionally retain one logged error each; they are not claimed zero-error compatibility runs. Existing native UUID/name guards,same-field clone control,Limbo handoff and shutdown delivery remain exercised by the normal/combination regressions.

The J source build also actually reruns the upstream Java suites: API17 passed/native4 passed+4 Linux-only skipped/proxy204 passed = **225 passed,4 skipped,0 failures/errors**. Skipped method names and counts remain in the candidate manifest and source-root XML reports. Shared `.so/.dylib` resources are hashed,not rebuilt; Windows Java fallback is not Linux platform acceptance. These results are separate from ordinary plugin26+prior original-Rememberme6/business tests; no totals are promoted to LASLOG delivery.

### Reproduce and remaining owning contract

From `LASVCPlugin/`, with reviewed H inputs and a valid external JDK25/Gradle cache:

```powershell
python tools/w08-probe/prepare_native_admission.py --java-home "$env:JAVA_HOME" --tests
python tools/w08-probe/prepare_native_admission.py --java-home "$env:JAVA_HOME" --verify
python tools/w08-probe/run_native_lifecycle_i.py --java-home "$env:JAVA_HOME" --native-admission-build --expect-prelogin-abort
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --native-source-build --native-admission-build --strict-responses --require-native-shutdown-delivery
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --native-admission-build
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --native-admission-build --pre-limbo-profile
```

Omitting the J load flag while requiring `--mode registry --expect-prelogin-abort` intentionally reproduces the red on H. Each J build gets a new candidate/clone; the local review profile must match before runtime loading. The [J guide](../../LASVCPlugin/tools/w08-probe/native-hook/admission-j/README.md) records the narrow source patch and trust boundaries.

**J does not fix mandatory-consumer success/failure acknowledgement.** Velocity still logs/swallows synchronous or continuation errors while the broadcast future completes normally. The frozen `delivered` field therefore remains normal event-future completion, not all-handler success or remote/business acceptance. Late callback effects cannot be rolled back by this early-return fix. Required-consumer ownership/explicit failure/ack and any business evidence barrier remain the next narrow contract work, not an already implemented API.

The tested capacity/unhealthy early-refusal paths are repaired, not every shutdown/crypto/offline race or post-registration mutation. Native platform/valid-account/response limits/Paper/full-client/plugin compatibility,crash/export recovery,durable service admission,source distribution/licensing and stable provider/SPI remain open. No R02/R03 window policy,SSO/production mutation,route/window writer,W09 activation or permission follows; V36/`w07-p1`/46 remains unchanged.

Final J isolation checks: four changed/new Python tools compile, scoped whitespace/conflict checks pass, H's17 frozen payloads still verify, and the original upstream baseline remains clean. No W08 Java/Python process remains after the runs. Existing workspace changes and unrelated processes are preserved; no commit or production/SSO action was performed.

## 16. W08-K — Required local consumer receipts and shared Login barrier

### Owning question and explicit experimental contract

K addresses I/J's actual missing seam: Velocity's broadcast event future can complete after swallowed listener errors. K introduces a **separate required consumer declaration**, rather than treating that future as successful consumer processing. This is a full-source experimental proxy/fixture contract, not a LASLOG endpoint or durable/remote/business receipt.

[`prepare_native_consumer.py`](../../LASVCPlugin/tools/w08-probe/prepare_native_consumer.py), the [K guide](../../LASVCPlugin/tools/w08-probe/native-hook/consumer-k/README.md) and separate local `consumer-k/review.json` own the artifact/profile. K reconstructs frozen H,applies J,then emits a separately inspectable K delta in a fresh clone. The cumulative18-path surface adds `W08RequiredConsumer`, `W08NativeReceipt`, a ProxyServer registration entry, an event-manager Login boundary and K metadata, while replacing native delivery/confirmation handling. Original source notices and H/J inputs remain; none of this is wired into the main legacy plugin JAR.

The experimental contract is:

1. **One named local owner:** `registerW08RequiredConsumer(owner,consumer)` verifies a loaded plugin instance and the configured expected plugin ID. Unknown instances/wrong IDs,duplicates and registration after the first native login attempt are rejected. Missing required consumer faults the dispatcher and stops new work before PreLogin. Default owner `las-w08-native-observer` and numeric limits are fixture/prototype choices,not production policy. Loaded-plugin composition is not a sandbox,service credential or human permission.
2. **Exact receipt key:** `accept(event)` returns `CompletionStage<W08NativeReceipt>` with the same native handle,sequence and RESULT/CLOSED kind. Synchronous throws,exceptional futures,null stages/receipts and mismatched keys fail the required path. A receipt is the configured consumer's **declared local success**,not proof it honestly wrote a database or that an external service committed.
3. **Bounded invocation and completion:** one invocation thread plus one bounded handoff slot ensures even `accept()` blocking before returning a future cannot block the native event loop or delivery worker indefinitely. One delivery worker,one in-flight envelope and the existing bounded queue remain. Invocation,receipt wait and broadcast completion share one processing deadline after dequeue; queue capacity bounds backlog,not a promised end-to-end business deadline.
4. **Separate counts:** `requiredAcknowledged` counts matching local receipts; `broadcastCompleted` counts normal broadcast-chain completion,possibly after swallowed optional-listener errors. K `delivered` requires both. A stalled broadcast still conservatively faults the bounded pipeline even if the required local receipt was valid; an optional throw cannot substitute for required-consumer success/failure.
5. **Native result barrier:** connection-owned confirmation is exposed internally as a read-only completion stage. The shared returned LoginEvent future asynchronously waits for this result after listeners finish. The native registration commit guard independently requires the connection's confirmation,original identity,liveness and healthy accepting dispatcher. Consumer receipt alone cannot override a later queue/fault state. Early Profile/Login callbacks and Limbo virtual presentation may already occur; the guarantee is at formal native registration,not all presentation or gameplay admission.

Timeout/failure completes pending confirmations exceptionally,latches unhealthy,drops unsent envelopes honestly and uses J's early refusal for new online/offline work. There is no automatic consumer replacement,replay or fault reset. A consumer must not wait for the native registration it is itself gating. Native auth evidence is not relabeled into a credential failure when local consumption fails.

### Actual Limbo regression and common-boundary correction

Initial candidate `native-consumer-k/candidate-1792915345003759800/` had proxy SHA `1d24d4977d7e8f974e962225d9176efb7dd65d91f4253716ad8735d3dfe39e71`. Its AuthSessionHandler-only wait passed18 local-consumer modes and39 bare groups, yet both original Limbo orderings failed (`ref-combination-9dbfeeff-c192-4132-9ed0-cce117655ecd`, `ref-combination-ca3f4bdf-996e-42a6-97a7-d5f07cdd84bd`). The same-identity positive control was refused with `RESULT_RECEIPT_MISSING`; all27 facts ultimately completed normally with healthy delivery,no timeout/error.

Ranked hypotheses distinguished a bypassed caller-side wait,wrong handoff key and delayed/failed processing. The supplied original JAR's `javap -p -c` output and exact [LimboAPI013034d LoginTasksQueue source](https://raw.githubusercontent.com/Elytrium/LimboAPI/013034de70f41f611f388e9c73e1a677e41b7870/plugin/src/main/java/net/elytrium/limboapi/injection/login/LoginTasksQueue.java) confirm an independent LoginEvent→`registerConnection` chain. It does not call the native Auth completion method. The moving reference checkout is not used as deployment proof.

The final candidate moves the asynchronous barrier to `VelocityEventManager.fire(LoginEvent)`'s returned completion future. Both native and Limbo callers now await the same receipt; the final commit guard remains. Other event chains retain normal handling,including the no-listeners optimization. Existing private five-argument fire/continuation fields used by pinned Limbo remain compatible. No reference JAR modification,new reflection,receipt/identity relaxation or timeout increase was used. `initial-auth-only-review.json` retains the rejected first-candidate hashes; final review is v2.

### Accepted build and exact review envelope

Final source root is `native-review-rebuild-1792916081588303100`; output `native-consumer-k/candidate-1792916081431657500/`. Build metadata preserves the generated K delta,18 source hashes,template hashes,492-entry dependency check and actual upstream XML counts. All seven H locks and12 native resources are checked; shared libraries remain resources,not rebuilt binaries. Offline lock-writing/forced-rerun mode and bootstrap supply-chain limits remain as H/J.

| K input/output | SHA-256 |
| --- | --- |
| Proxy |`3a54a8d271d9de2ca9b7b5b32e8970e5908a88cf2fee1aa2cae9d46cf8db132a`|
| Regression observer with explicit consumer registration |`a718c75b40bcbdd2c9a4b04a83253337c9d779745a952f3aae4e4ff83bd9896b`|
| K delta on J |`a6d1e850ba6a00a1e437e4a57e176fc95c6aee4d7ac845a06be0e53d13a2cbf3`|
| Derived build init |`7a1d66dfb149e06b120956baab1c9fd1d210cfee07afa04a6316c44bbdd7264c`|
| Captured builder version for this build |`1e46aaa83034fd9e743231cacd7c710dd44b6914012075f188ed16bf7c1489c2`|
| Final build log |`5498a33e4b86d8745a06fcf37ed7f6c13db66b5f6cb031470f26f715b8b9eea3`|
| Consumer fixture |`fb3dd435c1b874a415fda92bab07e813f8152e4f5515e401297f05fbdea51b1d`|
| Consumer fixture source |`087f2c43050538fd7f90e64052b01649092e49e6ec39a395e90efc946b34e22c`|

The local v2 review pins proxy,observer and actual K patch bytes. Runtime loading checks candidate containment,revision/tree,J seed,H bundle,init/content,templates,markers and public consumer/inherited signatures; it refuses mismatches rather than silently downgrading. These local hashes are not author signing,complete source-supply-chain provenance or a supported upstream SPI. H/J trust profiles remain separate.

### Consumer boundary matrix and fault accounting

Accepted18-mode aggregate: `native-consumer-k-run-abc1adc6-71ff-4379-91fe-fa3a56c4c690/evidence.json`,runner SHA `c8ff6c6714cdef0fa0a6fe43020e620d82580fe0ccda76a2651aeef9b3af5978`. A subsequent narrow overflow case uses `native-consumer-k-run-13474f53-3160-4443-b2ce-a9c3ff4ec822/overflow/evidence.json`,runner SHA `91cdc5e6a482cd3adcec63d48fc7355d6e1da4c17c68aa057f8371242478039b`. The current one-command runner includes all19 modes; these two evidence cohorts retain their exact script versions.

| Modes | Observed result |
| --- | --- |
| `normal`,`ack-gate` |2 produced/2 receipts/2 completions; allowed Login waits without registration until exact receipt release |
| `throw`,`failed`,`null`,`wrong` |Each4=0 completed+1 failed/unconfirmed+3 dropped,0 receipts; sync throw/failed future/null stage/wrong sequence fault the required path and refuse new online/offline PreLogin |
| `replay` |Old RESULT receipt from another connection rejected;6=2 original completed+1 failed+3 dropped,only2 valid receipts |
| `late`,`blocking` |Explicit release only after failure permits actual late effect/return,not a valid native completion;4=0+1+3,0 receipts,unhealthy retained |
| `hung` |Consumer invocation ignores interruption forever; native waits are bounded,4=0+1+3,pending/tracked0,**drained=false,invocation active1,executor not terminated**; isolated proxy exits normally in about3.37s |
| `close` |Close before receipt never revives that connection; immutable facts can still be consumed and a separate connection works;4/4 receipts/completions |
| `ownership` |Unknown owner object,duplicate and post-track registration rejected;original consumer retains2/2 receipts/completions |
| `missing`,`owner-mismatch` |Missing required consumer faults before PreLogin;three requests give3 dropped closures/trackRejected3,no invocation or fabricated auth result |
| `optional-throw` |One expected logged broadcast exception,2 valid required receipts/2 normal chain completions,healthy; required success is independent of optional-listener exception isolation |
| `optional-stall` |One local receipt accepted but broadcast deadline fails;4=0 completed+1 failed+3 dropped,health false;receipt does not bypass bounded pipeline |
| `shutdown` |One CLOSED/PENDING/PROXY_SHUTDOWN fact acknowledged,not synthetic auth success |
| `registry` |128 existing waits retained,two refused modes stop before PreLogin,slot reused;133/133 receipts/completions,peakTracked128,trackRejected2 |
| `overflow` |Queue capacity2/peak2,one held invocation plus burst:15=1 valid in-flight completion+14 dropped,overflow1,trackRejected7;queued confirmation waiters fail and the valid in-flight receipt cannot override health false |

All cases have forbidden backend TCP0,native event pending/tracked0 and finite proxy process exit. **Not every consumer is drained:** the intentional hung case truthfully reports the still-running daemon invocation at shutdown. The other cases terminate the native invocation executor. Arbitrary observer code/external work is not preempted,rolled back or made safe by this report. File gates are local test controls;receipt values and logs contain no official credentials/raw session-service request bodies. Future-derived callback work can execute after failure without clearing the latch.

### Normal and original-plugin regressions

| Final K run | Actual result |
| --- | --- |
| Bare `run-832d4627-fb9c-4f96-9e5a-e532d5d1713c/evidence.json` |39 groups,66 matching receipts/66 completions,shutdown close1,TCP0 |
| Original Limbo/Rememberme default `ref-combination-519a8a3d-f97c-4a56-9347-aadff98fae67/evidence.json` |14 clients/30 checks,27 receipts/27 completions,no proxy errors,TCP0 |
| Same originals,pre-order `ref-combination-468e41b6-78d1-4206-8bd6-3154ec9d0c58/evidence.json` |14 clients/30 checks,27 receipts/27 completions,no proxy errors,TCP0 |

The final full Java build actually reruns API17/native4/proxy204 = **225 passed**,with **4 Linux-only native skips**,0 failures/errors. Initial build results are not substituted for the final event-manager fix. Native shared libraries/Linux,real accounts and whole production/plugin compatibility are not promoted by these green runs. Ordinary plugin/business/Rememberme test totals retain their earlier scope.

### Reproduce and next integration boundary

From `LASVCPlugin/`,with reviewed H/J inputs and externally supplied Java25/cache:

```powershell
python tools/w08-probe/prepare_native_consumer.py --java-home "$env:JAVA_HOME" --tests
python tools/w08-probe/prepare_native_consumer.py --java-home "$env:JAVA_HOME" --verify
python tools/w08-probe/run_native_consumer.py --java-home "$env:JAVA_HOME"
python tools/w08-probe/run.py --java-home "$env:JAVA_HOME" --velocity-reference 4.1.0-SNAPSHOT-16 --correlation --early-outcomes --native-hook --native-lifecycle --native-source-build --native-consumer-build --strict-responses --require-native-shutdown-delivery
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --native-consumer-build
python tools/w08-probe/run_ref_combination.py --java-home "$env:JAVA_HOME" --correlation --native-hook --native-lifecycle --native-source-build --native-consumer-build --pre-limbo-profile
```

K experimentally closes the declared-local-consumer failure/own-result-registration seam for these fixed combinations. It **does not supply remote or durable acknowledgement**: a future gateway adapter must own registered LASLOG connection identity,service credentials,idempotent fact submission,ambiguous HTTP/crash recovery and current authorization checks. A local receipt,successful native registration or trusted plugin ID grants no browser binding,SSO identity,route/window or gameplay permission. Production owner policy/bounds/stable ABI/platform/valid-account/Paper/full retained-plugin acceptance remain open. R02/R03 and D1–D3/W09 gates remain explicit; the main listener still uses legacy boolean whitelist checks. No domain schema/permission/SSO/production change follows; catalogue remains V36/`w07-p1`/46.

Final K checks: the strengthened candidate loader verifies actual patch/init bytes and exact reviewed artifacts; H's17 frozen payloads still verify. Four changed/new Python tools compile, scoped whitespace/conflict checks pass and the original upstream baseline remains clean. A final sequential process inspection confirms no W08 Java/Python runtime remains (including the deliberately hung invocation's exited proxy). Existing workspace changes and unrelated processes are preserved; no commit or production/SSO operation was performed.

## 17. W08-L — HTTP fact bridge, commit ambiguity and read-only reconciliation

### Owning seam and fixture-only protocol

L tests what happens between K's local consumer and an HTTP recorder that can commit before its response is lost. It supplies an isolated Java bridge plus a separate loopback collector,not a new native proxy build or LASLOG business endpoint. The [adapter proposal](minecraft-native-fact-delivery-proposal.md) and [fixture guide](../../LASVCPlugin/tools/w08-probe/native-hook/fact-bridge-l/README.md) distinguish tested mechanisms from unresolved production contracts.

`W08FactBridge` is loaded alone as K's configured required owner. It obtains a collector-issued `nativeStreamId` for a fresh producer-instance/native-handle pair,then submits immutable RESULT/CLOSED sequence/kind/evidence. A receipt must bind protocol,operation ID/type,producer,handle,stream,sequence/kind and exact serialized body SHA-256 before the bridge declares K local success. The collector derives its fixture principal from an ephemeral credential,not a body field. It serializes SQLite mutations,stores operation receipts and ordered facts atomically,and checks current authentication/ownership before replay.

**These IDs and paths are not the draft gateway API.** All routes use `/__w08_l`,not `/api/v1`;a stream is only a native-observation association,not a routing attempt,registered LASLOG live connection,browser principal or admission. SQLite/WAL and two environment-supplied temporary fixture credentials are test inputs,not accepted V1 persistence or service provisioning. The Java fixture refuses non-loopback/non-fixture endpoint configuration. No normal plugin source/dependencies,backend migration/endpoint,SSO or production configuration is changed.

### Submission state versus native authority

Before I/O the bridge retains one immutable operation ID,serialized body and digest in a bounded in-memory inventory (128 streams/512 operations). No application POST retries or redirects are enabled. Responses are bounded64KiB/strict UTF-8/JSON,with transport/body deadlines; HTTP receipt references are verified. A transport failure or invalid/nonmatching acknowledgement is **unconfirmed**,not proof of server rollback. In the late-response mode,the native200ms deadline can expire before the HTTP2000ms deadline; a subsequent exact response updates bridge knowledge but cannot clear K's already-failed stage/latch.

Reconciliation is explicitly signalled and GET-only. `REMOTE_RECORD_OBSERVED` means historical commit knowledge;`NOT_OBSERVED` is a404 read result,not proof the write never committed;forbidden/unavailable reads preserve uncertainty. Reads never replace/complete a failed submission future,native receipt or live connection. An old exact authorized replay returns the same historical receipt without reversing later terminal state. Conflicting content under the same key,wrong stream references and cross-gateway access are refused.

### Accepted inputs and results

Accepted aggregate is `LASVCPlugin/build/w08-probe/native-fact-bridge-l-9edcb40f-7fcf-4dfc-b8ad-aa1833771c09/evidence.json`: **10 modes/96 boundary assertions passed**. Each per-mode report retains observations,request counts,collector records,pre/post collector-restart snapshots,native summary and exact hashes. Initial narrower10-mode evidence remains under `native-fact-bridge-l-ce37f19e-7f85-4811-b0fb-597d7bab857e`;the final pass additionally checks sequences,terminal/evidence preservation,concurrent exact replay and per-operation POST counts.

| Input | SHA-256 |
| --- | --- |
| Unchanged K proxy |`3a54a8d271d9de2ca9b7b5b32e8970e5908a88cf2fee1aa2cae9d46cf8db132a`|
| L bridge JAR |`7a8141201e476fa71b9716c1a51db9bae6e53428f4292a1619e194f66147ce86`|
| L bridge Java source |`bb442a166ee7a2d0ad9d57a294b5d0f9e870eda19836510b5780af1b04983294`|
| Final collector source |`96daa2e33538d0fd1813ca7e7bb15ea857a8084543b33ae48802540cdd184c8b`|
| Final runner |`95a9d796bef6f28af4234b8d3aac7a110cd7e0d3a11a2882c793a1992bc7822c`|

| Mode | Checks | Actual result |
| --- | --- | --- |
| `normal` |8|One stream/register+RESULT+CLOSED=3 operations,2 facts,terminal;K2 receipts/completions,native registers only up to independent target refusal |
| `protocol-controls` |13|Original proxy stream plus a separate raw-protocol stream;exact receipt replay stable,same-key changed-body409,concurrent identical writes commit once,sequence gap/cross-handle/evidence rewriting refused,terminal state never reopened;401/403/current revocation precede replay/read |
| `fact-commit-drop` |10|Fact committed then socket closed before response;bridge unconfirmed/native login failed;real collector-process restart retains1 fact/2 operations,GET finds original commit without native receipt |
| `register-commit-drop` |10|Stream committed but response lost;no fact submission or local registration receipt;collector restart preserves1 stream/1 operation,GET cannot revive login |
| `late` |10|Exact fact ACK arrives after native timeout;bridge records collector acknowledgement but K required receipts remain0,unhealthy/new online-offline refusal retained |
| `invalid-ack` |9|One fact committed but wrong response digest rejected;diagnostic read can observe original record,not restore authority |
| `oversized` |9|One fact committed but >64KiB response rejected;history may be read without native success |
| `redirect` |9|Redirect not followed,trap TCP0,no fact recorded;404 receipt read remains diagnostic NOT_OBSERVED |
| `auth-denied` |9|Fixture caller revoked after stream registration;fact POST/receipt GET refused,no recorded fact or local success |
| `proxy-restart` |9|Graceful restart with the same synthetic name creates new producer/native handle/collector stream;2 terminal streams/6 operations/4 facts,no attachment to old identity |

All modes close their own proxy and collector processes,drain K invocation/queue with native pending/tracked0,and count **zero forbidden backend and redirect-trap TCP connections**. Failure modes preserve native4 produced=0 completed+1 failed/unconfirmed+3 dropped,requiredAcknowledged0,trackRejected2. The only replayed POSTs are deliberate protocol controls;server request rows observe no automatic per-operation POST duplicate in the other modes. This measured property is not a blanket promise about all HTTP stacks/server combinations.

### Loss/recovery findings and explicit remaining gaps

The two commit-drop cases actually terminate/restart the collector process on the same SQLite/WAL files,then use fresh authenticated GETs to verify retained records. This proves selected server-fixture **process-restart** behavior,not power-loss,PostgreSQL concurrency,backup/restore/latestness or production durability. Proxy restart is graceful and only proves fresh generation/handle association;the bridge's operation inventory is **not a durable outbox** and can be lost on crash.

The most important limitation is visible in the database: after local failure,the collector can retain RESULT with **no CLOSED** even though the physical client has ended. K's fault latch can drop later close facts. A nonterminal collector record is therefore not a live game connection. Production leases/heartbeats,process-generation fencing,orphaned records,retention and a durable client submission owner are still required;no exact close reason is invented from missing data.

Fixture revocation checks/current authorization before replay are real controls,but not a production authorization-to-commit fence. TLS/credential provisioning/rotation,managed-target scopes,full schema/duplicate-response validation,load/backpressure limits and real-database race enforcement remain open. The fixture keeps only bounded adapter memory and scratch server tables;their names,credentials,bounds and retention are not accepted defaults. Existing established gameplay is governed by a separate authorization/revocation contract,not automatically by the experimental global observation latch.

From `LASVCPlugin/`,with the already-reviewed K input and Java25:

```powershell
python tools/w08-probe/run_native_fact_bridge.py --java-home "$env:JAVA_HOME"
```

The next owning work is explicit durable submission/recovery plus the reviewed mapping between native evidence and the actual attempt/connection model. **R10** service identity/scopes,**R07** lifetimes/liveness,**R11** reduction-to-transfer commit,**R12** persistence and **R13/R14** supported provider/collisions remain gates;**R02/R03** are independent product choices. The [API draft](minecraft-gateway-api.md) now points to these unresolved seams without declaring `/__w08_l` implemented LASLOG routes. No W09,route/window,challenge/binding/pass/admission,permission or production/SSO activation follows;V36/`w07-p1`/46 remains unchanged. K's prior225-pass/four-skip/39/Limbo matrices are prior evidence,not rerun L totals.

Final L checks: both new Python tools compile;the bridge compiles/runs against verified K;scoped whitespace/conflict checks pass;H's17 frozen payloads still verify and the original upstream baseline is clean. Process inspection finds no W08 Java/Python runtime left running. Existing workspace changes and unrelated processes are preserved;no commit,production or SSO operation was performed.

## 18. W08-M — Client journal, forced proxy crash and historical recovery

### Question and journal boundary

M asks whether a real proxy-process kill can preserve an exact prepared native-fact operation and later make a **deliberate, historical** recovery decision, while keeping missing close facts and old native authority separate. It derives a second bridge from L and loads it with unchanged K. It does not modify K/H/J/L outputs, normal plugin code, LASLOG or SSO.

[`W08Journal.java`](../../LASVCPlugin/tools/w08-probe/native-hook/journal-m/W08Journal.java) is an append-only scratch journal with an exclusive file lock, 4MiB/64KiB bounds, frame sequence and SHA-256 chain. It force-writes HEADER/CAPTURE/OPERATION/STATE before selected network/ack boundaries. The new proxy generation refuses a nonempty existing journal. `W08JournalRecovery` is a separate JVM:default behavior only reads historical receipts; explicit `--resubmit` sends the original path,key and exact body after an authorized404. It never attaches to a native future,completes K receipt or calls a native registration API.

The journal records a fixture endpoint/credential fingerprint and producer ID. Recovery refuses an active writer,changed credential or collector URI. Complete frame corruption refuses; incomplete tail refuses unless an explicit prefix-only repair is requested,which records discarded bytes. These checks detect tested accidental/partial damage,not malicious valid rewrites,full suffix deletion,filesystem power-loss ordering,encryption/OS access control or production latestness.

### Actual forced-crash evidence

Final accepted parent: `native-journal-m-42b95307-e464-4c49-b9ad-a789f1b7e4f6/`, **11 modes/103 assertions**. Five modes kill the actual Java proxy process tree while a journal gate is held;no shutdown hook/channelInactive is used. The first recovery attempt is required to fail while the writer lock is live;after the killed process exits,a fresh recovery JVM reads the forced prefix.

| Mode | Result |
| --- | --- |
| `normal` |CAPTURE/OPERATION/state,normal RESULT+CLOSED;3 collector operations/2 facts/terminal;read-only recovery |
| `capture-before-registration` |Killed after CAPTURE;1 captured fact,0 prepared operation,0 collector streams/operations/facts |
| `register-before-send` |Killed after REGISTER operation before POST;explicit original-key recovery creates exactly one stream;repeat does not duplicate |
| `fact-before-send` |REGISTER committed,RESULT prepared before POST;explicit recovery creates exactly one fact;no CLOSED fabricated |
| `fact-after-response` |Response known at collector but accepted state not journaled;fresh recovery observes historical commit without native receipt/resubmit |
| `fact-commit-drop`,`register-commit-drop` |Collector committed before response loss;restart retains records;read sees exact history,not local native success |
| `revoked-recovery` |Current fixture revocation blocks historical read/resubmit;journal cannot bypass current authorization |
| `journal-failure` |1000-byte bound permits capture but no prepared mutation;native failure and zero collector mutation |
| `journal-integrity` |Corruption/torn tail/wrong credential/wrong collector rejected;explicit2-byte prefix repair passes without changing collector records |
| `observed-close` |CLOSED was actually captured/prepared before kill;explicit exact recovery makes the already observed stream terminal once |

All modes stop own processes,keep forbidden backend/redirect TCP0 and never report native authority restored. The `fact-before-send` report demonstrates the key loss boundary:after recovery,one collector fact exists but stream remains nonterminal because CLOSED was not captured. The `observed-close` report becomes terminal only because the CLOSE fact was actually observed and journaled before the kill. A file record cannot create an absent native fact.

| M input | SHA-256 |
| --- | --- |
| Derived bridge JAR |`09f631bdd54fe6f2e5225ba24ca6b785b6ed015281dc4cf254c8bdca684f5401`|
| Derived bridge source |`94f7c7de26e9f74e9023128747deb9c3adfc7e4569ea6fe29910e38507a9436b`|
| Journal source |`636ecfb52fb226ebc775121071c9254c76b2e9abc085b9c20ce39451fe877316`|
| Recovery source |`da3a946ddbc1aee7b7c4533f888b9a590110e253945b958f5239e1639ed668b2`|
| Runner |`db9e769c19edfa33bd4169f5b75909e324cba807a595c1a9d3452306037232e2`|

K proxy remains `3a54a8d271d9de2ca9b7b5b32e8970e5908a88cf2fee1aa2cae9d46cf8db132a`. The runner derives the M bridge from the exact L source through checked anchors and records the generated source/hash. Each process uses new isolated files and ephemeral fixture credentials. Recovery processes receive those same credentials but never store the secret in journal bodies. The header fingerprint is an experimental mismatch guard; it does not provide production credential rotation or a secure identity trust root.

### Retained failure and narrower pass

Initial `native-journal-m-8bbd662a-a448-48a8-bdfe-df2ce54c5e69/fact-before-send/evidence.json` failed with `PermissionError` when Python attempted an external read while Java still held the Windows file lock. The corrected probe first proves the recovery process is refused while the writer lives,then force-kills the proxy and verifies the persisted prefix. It does not disable the lock or discard persistence errors. A preceding narrower full pass remains under `native-journal-m-915e9fd4-c4bb-498a-9da9-b509cfa9e0dd/`;the final pass adds active-writer and collector-binding assertions.

### Limits and next owning work

M proves selected **process-crash ordering**,not storage power-loss/directory fsync guarantees,protected latestness,retention/compaction,encryption/permissions,aggregate recovery deadlines or a production retry budget. Recovery scans a finite scratch journal and performs bounded individual calls;it is explicitly invoked,not an accepted automatic retry/repair workflow. Captured facts without prepared operations remain unsubmitted,and an old exact operation may be recovered as history without becoming a new routing/connection right.

Crucially,the journal sits at the **consumer**,after K's dispatcher. K can fault/drop CLOSED before the consumer receives it;that event is absent from this journal and is still loss/unknown. M only recovers a close already captured/prepared,not all physical closure or crash loss. Producer fencing,live leases,missing native capture and actual LASLOG attempt/connection mapping remain owning work. Historical resubmit tests do not decide R02/R03 or production recovery policy.

From `LASVCPlugin/`,with reviewed K/L inputs and Java25:

```powershell
python tools/w08-probe/run_native_journal.py --java-home "$env:JAVA_HOME"
```

The [M guide](../../LASVCPlugin/tools/w08-probe/native-hook/journal-m/README.md) and [adapter proposal](minecraft-native-fact-delivery-proposal.md) record the final boundary. Next integration still requires R10 service identity/rotation/scopes,R07 liveness/retention,R11 commit/revocation,R12 real persistence and a supported provider/association contract. No normal plugin wiring,backend API/migration,permission/window/binding/admission,SSO or production activation follows. V36/`w07-p1`/46 stays unchanged;K's prior upstream225/four skips and normal/Limbo matrices were not rerun as M counts.

Final M checks: the Python runner compiles,the derived Java bridge/journal/recovery compile and execute against verified K,scoped whitespace/conflict checks pass,H's17 frozen payloads still verify and the upstream baseline is clean. Final process inspection shows no W08 Java/Python process left running,including all five forced-kill runs and recovery JVMs. Existing changes/unrelated processes are preserved;no commit or production/SSO action was performed.

## 19. W08-N — Recent-observation leases and producer-generation fencing

### Question and isolated implementation

N tests the next L/M boundary: immutable receipt/history cannot prove a still-active connection,and old producers must not renew evidence after replacement. It adds a **separate recent-observation lane** to the scratch collector and derives a new bridge fixture from L's checked source anchors. K proxy/native delivery and the main plugin remain unchanged. The [N guide](../../LASVCPlugin/tools/w08-probe/native-hook/liveness-n/README.md) and [delivery proposal](minecraft-native-fact-delivery-proposal.md) keep these mechanisms distinct from accepted production lease/provider policy.

`native_liveness_collector.py` reuses L's unchanged RESULT/CLOSED handlers and adds `/__w08_n/generations`, `/observations`, `/leases/{stream}` and a current-generation read,with separate SQLite tables. Fixture principal identity is derived from ephemeral credentials. Generation selection uses an expected-generation compare-and-set;one contender wins and a conflicting contender cannot overwrite it. Producer IDs cannot be reused under a new operation after retirement. Exact historical activation replay reports `currentlySelected:false` once superseded,without reselecting that producer. Different fixture principals retain independent generations.

The Java fixture samples the exact `ConnectedPlayer`/`MinecraftConnection` channel on its **own event loop**,not by name/IP/UUID equality. It holds the Login listener asynchronously before native formal registration and reports the native stream/handle,current generation and its own ordered observation sequence. A sample means only "this configured gateway recently reported its channel active". Every evidence response explicitly says **`currentPhysicalLivenessProven:false`**. It is not human identity,binding,whitelist or a gameplay permit;sampling and network delay always leave a race.

### Experimental evidence-state rules

Immutable native facts and recent observations are stored independently. Fact/receipt GET or exact history POST replay never renews an observation. An exact observation replay preserves its original recorded deadline;only a new in-order observation of the still-valid current stream can renew. Same-key changed input and sequence gaps are refused.

Actual CLOSED dominates prior evidence. `LOCALLY_INACTIVE`, `OBSERVATION_EXPIRED`, `PRODUCER_RETIRED` and `COLLECTOR_RESTART_UNKNOWN` refuse further renewal through old or new observation keys. The collector uses its process monotonic clock plus a fresh boot ID;restart preserves generation/history but makes old boot deadlines unknown rather than carrying monotonic values across boots. This fail-closed evidence model is **experimental**,not a selected production timeout,re-establishment,active-active,takeover or physical-disconnect policy. Historical native fact recovery remains separate and cannot silently regain recent evidence.

Bounds are fixture inputs:1500ms recent-observation lifetime,100ms sample scheduling,500ms HTTP and30s native read timeout while synthetic Login is held. Pausing observation does not kick a native player;selecting a new producer retires evidence,not the old process's actual established gameplay sessions. No backend target is ever admitted in these tests.

### Accepted ten-mode evidence

Final aggregate: `native-liveness-n-81c02025-0889-4060-b671-f2fcbb676204/evidence.json`, **10 modes/63 assertions passed**. Per-mode reports preserve evidence states,producer/generation/lease rows,native history and actual owner-loop samples. One mode uses a real forced proxy kill;replacement controls run two real proxy processes under the same fixture principal. The direct activation race is an HTTP/DB concurrency control without a game client.

| Mode | Checks | Actual boundary |
| --- | --- | --- |
| `normal-close` |6|Physical client close emits native CLOSED;old observation replay cannot renew the closed stream |
| `history-only` |6|Historical RESULT reads and exact history replays leave the recorded observation deadline unchanged |
| `renewal-controls` |7|Exact sample replay never extends;changed-body conflict/gap refused;next sequence renews while valid;reported inactive evidence cannot reopen |
| `expiry` |7|Pause causes remote evidence expiry;old/new renewals fail;owner-loop probe still finds the actual local channel active |
| `proxy-crash` |6|Forced proxy kill leaves RESULT-only history,no invented CLOSED;recent observation expires |
| `replacement` |6|New real proxy selects generation2;old stream becomes retired,new same-name connection uses distinct native handle/stream |
| `inflight-fence` |7|Old sample enters before serialized generation check;new producer is selected;released old operation is refused409 server-side despite client already timing out |
| `collector-restart` |7|Real collector restart preserves generation/facts but invalidates old boot evidence;local channel remains active,renewals fail |
| `activation-race` |5|Two concurrent activations yield201+409;old activation receipt cannot reselect a retired producer;second fixture principal independent |
| `revocation` |6|Cross-gateway/current-revocation checks precede read/replay;unauthorized calls do not change lease rows |

Every mode exits its own proxies/collector with zero forbidden backend/redirect TCP,no held Login reaching target and no proxy errors. Evidence loss is not reported as physical connection termination. The actual crash control retains a nonterminal native history record;the test does not manufacture a reason or close event. Normal cleanup in other modes may subsequently record real CLOSED;that cleanup is separate from the earlier evidence-expiry observation.

| N input | SHA-256 |
| --- | --- |
| Unchanged K proxy |`3a54a8d271d9de2ca9b7b5b32e8970e5908a88cf2fee1aa2cae9d46cf8db132a`|
| N bridge JAR |`f7d52440a7c7fc43293d5450a375e0abd5ad305fb8aad94b44fc02275e3efe8a`|
| Derived bridge source |`9e397cf1843a71fcd10eb13e0233d2a4e652be7fb5b6968cbbba273bf351b58e`|
| N collector |`733d8a4820508d4b74fdbd289a32d89ca5a3a23a57b973e63440bbe674f6c42f`|
| Runner |`228d77023ab3c6e5627f5f1835ed2b53ca5fb59c4d7a58d7b540cc6cab1303bf`|

### Retained failure: client timeout versus server fence

Initial `native-liveness-n-5a06a566-e18c-4d09-9739-e369f71d0a2c/inflight-fence/evidence.json` failed because it demanded a409 at a client whose500ms HTTP deadline elapsed while the second JVM was still starting. The actual client recorded status0/unconfirmed. The corrected probe **keeps the timeout** and records the exact gated operation ID,then requires its collector request row to be409 after generation2 is selected. Old stream sequence/deadline cannot renew. This verifies the server fence rather than claiming a timed-out client must receive a late status. A narrower nine-mode pass remains under `native-liveness-n-fb16dc35-852a-4308-b788-694b7448b06c`;final adds renewal/inactive and owner-loop-after-expiry checks.

The shared L proxy runner gained an optional held-socket read timeout;the default remains5000ms. Focused L normal (`native-fact-bridge-l-0bc67903-ceba-480b-ba9f-249ca9f8358b`,8 checks) and M normal (`native-journal-m-0c90e761-3f1d-4b47-bade-913b17992029`,7 checks) pass after that helper change. Earlier full K/L/M/upstream tests are prior evidence,not new N test totals.

### Remaining integration and policy gates

From `LASVCPlugin/`,with verified K/L inputs and Java25:

```powershell
python tools/w08-probe/run_native_liveness.py --java-home "$env:JAVA_HOME"
```

N does not integrate the M journal with its observation lane or solve native fact capture before K can drop it. The fixture does not supply TLS/credential provisioning/rotation,real PostgreSQL/restore/latestness enforcement,production heartbeat capacity,decision-to-transfer fencing or the policy for re-establishing evidence after an outage. Its one-selected-producer rule is not accepted multi-proxy topology or authority to displace/kick another session. Server sampling/lease observations never establish instantaneous physical truth or current LASLOG authorization.

Next owning work remains native capture/loss accounting and reviewed business association/liveness/service contracts:R07 lifetimes/leases,R10 credentials/scopes,R11 commit/revocation,R12 production persistence,and supported provider/plugin/collision behavior. R02/R03 remain independent window choices. No normal-plugin wiring,backend API/migration,binding/admission,permission or production/SSO activation follows;catalogue remains V36/`w07-p1`/46.

Final N checks: three changed/new Python tools compile,the derived Java fixture compiles/runs against verified K,scoped whitespace/conflict checks pass,H's17 frozen payloads still verify and the original upstream baseline is clean. Sequential process inspection finds no W08 Java/Python runtime left running,including the forced proxy kill and delayed collector request. Existing workspace changes/unrelated processes are preserved;no commit or production/SSO operation was performed.

## 20. W08-O — Main-source new login coordination core

### User-directed implementation scope

The user redirected work to the new requirement flow rather than the old listener. O implements reusable coordination in normal LASVCPlugin **main sources**,instead of another isolated collector/native proxy variant. It does not activate a fake backend or claim the proposed business endpoints exist. The [coordinator contract](minecraft-login-coordinator-contract.md) / [verification guide](../../LASVCPlugin/tools/login-core/README.md) own adapter responsibilities and runtime integration gates.

New main package `gateway/login` contains `RoutingRules.kt`, `LoginContracts.kt` and `LoginCoordinator.kt`. Existing `LasLogAdmissionClient` implements the new `TargetAdmission` interface without changing its JSON request/reference/expiry validation behavior. Native context is exact channel identity plus a once-per-physical-channel claim;the core never uses a name/IP/Minecraft UUID as its connection identity and never generates a business attempt/connection ID. Such IDs must come from validated `LoginBackend` replies.

### Implemented requirement flow

| Core operation | Implemented behavior / ownership |
| --- | --- |
| `RoutingRules.select` | UUID_HINT official-match/mismatch/absence/unavailable behavior;LEGACY route→effective window→profile selection;route priority and exact-name offline UUID;no route/window writes or automatic fallback trigger |
| `begin` | Validate original UUID provenance,obtain/check server attempt decision,expected premium UUID,request/native references and deadline;no local permit from a routing hint |
| `recordNativeIdentity` | Validate established immutable mode/name/UUID;record an independent outcome;exact duplicate shares original receipt,contradiction ends the flow;does not wait for native Login registration |
| `finishIdentity` | Asynchronously wait for outcome acknowledgement,check final effective identity,obtain server connection and reject mismatched/expired replies;OFFLINE cannot skip owner confirmation |
| `presentWaiting` | After native formal registration,enter configured restricted adapter then request/display an origin-checked challenge;waiting target is disjoint from gameplay mappings |
| Challenge retry/replacement | Explicit retry retains original operation;metadata-only response never invents a secret;explicit replacement uses a new operation and known old challenge;stale callbacks cannot poison newer state |
| `refreshConfirmation` | Only server state confirms identity;validate references/version,ignore older reads,reject same-version contradictions/reversal,and keep terminal state irreversible |
| `requestTarget` | Fresh controlled target/sequence/operation;prepare initial offline pass/current session via adapter,then use existing JSON admission client;unknown initial offline result blocks new issuance until authoritative session evidence |
| Native commit permit | Exact-target,owner-thread,single-use,current connection/intent/fence/deadline checks;known invalidation/new intent/close/shutdown invalidates old local permits |
| Close/shutdown | Immediate local fence,known stable remote end request,late valid registration cleanup without reattachment,explicit unknown end outcomes;native disconnect failure still attempts known remote end |

The owner executor is never blocked waiting for service I/O. Service adapter invocation also runs on a separate injected executor,with queueing/invocation/stage inside the deadline;queued work skips ended contexts,and a blocking invocation's late return cannot revive login. Runtime must supply a bounded/nonblocking-rejecting service executor and own its shutdown;the core does not preempt already blocked code. Concrete native/waiting effects remain owner-affine ports;HTTP/persistence/credential/current business authority belongs to implementations. The logical `prepareAdmission` port is not a new REST route;real pass/session APIs,secret-delivery recovery and durable cleanup remain to be mapped. A backend-confirmed identity is not a target permit. A later offline target uses current session evidence without another browser prompt or reused initial pass;a new physical offline connection still requires confirmation.

### Native timing and actual commit boundaries

`finishIdentity` returns after the independent outcome and business registration steps,not after waiting for Paper or browser confirmation. Native framework registration is a separate milestone. Only afterwards can the registered-channel waiting/presentation port run. Real adapters must also avoid waiting inside native PostLogin for a default initial backend connection whose initiation itself depends on PostLogin finishing. Initial selection,Paper arrival and virtual Limbo entry/release still need a supported provider-specific adapter.

Every transfer adapter must call `permit.claim(actualTarget)` at its native critical boundary and preserve final-target ownership. A reported success without claim or observed wrong-target move is detected as a violation and ends the flow;this detects an adapter error rather than proving arbitrary plugin/socket effects are impossible. Cross-system revocation after a local claim,unobserved invalidations and all native redirects remain R11/provider integration work. A service outage on B preserves a real existing managed A rather than auto-falling back to another gameplay target. Without a gameplay backend,the restricted waiting adapter is used for status;known gameplay arrival clears old waiting-entry state so a later return reacquires it.

All constructor limits/origin/mappings are explicit. Test timeouts,fixture pass strings and `laslog.example` are not production defaults. Relevant waiting expiry is checked on operations;the real runtime must schedule lifecycle/close/expiry signals and own native pre-Player loss monitoring. No SSO/human credential or principal is accepted from game input;browser binding remains authoritative server work.

### Actual red → green and coverage

Four regressions were first run red at `build/login-core-evidence/red-transitions-1792983756099259400/evidence.json` (4 tests/4 failures),with source/XML snapshots:

1. An old challenge's late error overwrote a newer replacement presentation flag.
2. A contradictory confirmation state with the same server version was accepted.
3. A repeated final-profile callback returned the old cached waiting view after confirmation.
4. A native adapter could report a successful move without consuming the exact permit.

Fixes fence challenge failures as well as successes,retain/check remote state per version,return the current view for idempotent finalization and verify adapter claim/actual target. Native mismatch/disconnect failure cases also check known remote cleanup. A fifth red at `red-expired-native-replay-1792985432426449600/evidence.json` (1/1 failure) showed an already-accepted exact native replay wrongly subjected to the expired initial-attempt deadline,kicking established gameplay. It now reuses the original accepted stage without a new outcome/deadline extension;first-time evidence still checks validity and contradictory/ended inputs still fail.

Final capture: `build/login-core-evidence/green-service-isolated-1792986483938788000/evidence.json`:

| Verification | Actual result |
| --- | --- |
| New coordinator suite |34 tests,0 failures/errors/skips |
| Accepted routing-rule suite |7 tests,0 failures/errors/skips |
| Full normal plugin test task |67 tests = prior26 + new41,0 failures/errors/skips |
| Async seam |Actual owner/bounded service executors,delayed/failed/out-of-order futures,synchronously blocked invocation,deadline and invalidation checks;no blocking-owner wait |
| HTTP integration |Real loopback JSON admission using server-fixture connection ID,service header and matching Idempotency-Key through existing client |
| Packaging |Both normal JARs contain49 identical current login-core class bytes;match compiled classes,no W08/reference/native-experiment namespace leakage |
| Existing reference task |`verifyW08RefArtifacts` UP-TO-DATE;prior six Rememberme tests retained,not newly added to67 |

The tests are adapter fixtures,not real routing/profile lookup,SSO/browser consent,backend registration/database,native event or Paper/Limbo acceptance. Neither the67 test count nor a packaged class implies those ports are supplied. Earlier65/66-test greens are retained as intermediate evidence;K's225/four-skip/native/real-plugin matrices remain dated prior evidence.

| Final input/artifact | SHA-256 |
| --- | --- |
| Main coordinator |`fa028a366b86b8c025345e97660dc50c75e8800ac6c9a6213a9aa3790a51048e`|
| Main internal contracts |`5a64057847df1e2de52e517fbc98a71b85e3c74db57c29a1a3a7639dbc8c7c85`|
| Routing rules |`aa0894b063590c30ac3ac65add7292fdc8830d71649126be7dcff6140d2d637f`|
| JSON client with admission port |`63ef90f8d14ea66ed8b57be030fe20c718edbf1abd2cfab1a5dc8e3288dacaf4`|
| Normal plugin JAR |`18d6a7efe4525ca7d8169f4c697dcf250e4473577ce060994f83c832841f8aad`|
| Bundled plugin JAR |`62fbcc5ae4b839eec9d15703acd110dbbe791f826b45556b46b39517598b9bf9`|

### Commands,setup observation and remaining real adapters

From `LASVCPlugin/`,with Java25 and a resolved external cache:

```powershell
.\gradlew.bat build w08ProbeJar w08LimboProbeJar verifyW08RefArtifacts --offline --no-daemon --console=plain
python tools/login-core/verify_login_core.py --label green-coordinator
```

The first offline attempt stopped before compilation because the selected cache lacked Kotlin2.4.20 plugin artifacts. Online resolution with session-only proxy arguments supplied the existing versions;later offline builds passed. No build/dependency version was changed. The known kapt originating-source warning remained nonfatal. Source/XML copies and hashes identify local evidence,not signed release provenance or a reproducibility claim.

Next required implementations are the native entry/channel adapter,restricted Paper/Limbo adapter and real authenticated `LoginBackend` wire/persistence mapping,including its first-pass/current session and durable late-registration/end handling. Internal DTO operation/session/version fields are candidate adapter facts,not accepted wire additions. R02/R03 opening/reopening,R06 write/owner policy,R07 lifetimes,R10 service identity,R11 actual commit,R12 persistence and retained-plugin/client/collision gates remain. O activates no new runtime entry,W09 real business flow,backend migration/route,permission,SSO or production operation;catalogue stays V36/`w07-p1`/46.

Final O checks: the full offline build/test/package command and current-class JAR verification pass;the Python evidence tool compiles,scoped whitespace/control-character/conflict checks pass,H's17 frozen payloads still verify and the upstream baseline is clean. Final process inspection finds no login-test/proxy JVM or verification Python process left running. Source/XML red and final green snapshots are retained;existing user changes and unrelated processes are preserved. No commit or production/SSO operation was performed.

## 21. W08-P — Real native event and Limbo wiring of the new coordinator

### Implemented adapter and precise provider change

P advances the new requirement flow by actually running O's unchanged main coordinator on native events. [`NativeLoginAdapter.java`](../../LASVCPlugin/src/w08LoginAdapter/java/com/LZAlien/lASVCPlugin/w08login/NativeLoginAdapter.java) is separate from normal source sets;[`LoginFlowFixture.java`](../../LASVCPlugin/tools/w08-probe/native-hook/login-p/LoginFlowFixture.java) supplies explicitly in-process `LoginBackend`/admission ports and original Limbo presentation. No test connection ID is represented as a real LASLOG registration. [Guide/commands](../../LASVCPlugin/tools/w08-probe/native-hook/login-p/README.md).

K's early `LoginInboundConnection` exposes a snapshot but its delegate accessor is package-private. A plugin in another class loader cannot call that method. `prepare_login_adapter.py` reconstructs frozen H→J→K into a new disposable clone,adds one public experimental `w08PhysicalConnection()` accessor plus P marker,and performs a full Java source build. No reflection,alternate authentication verifier or reference JAR patch is added. K's shared returned LoginEvent barrier and final native guard remain intact. Cumulative changed surface is19 paths;492 resolved dependency entries,seven locks and12 retained native-library resources match prior inputs. Those native binaries are not rebuilt,and K's225/four Linux-only skips are **not rerun P totals**.

### Actual lifecycle and closure ownership

1. PreLogin preserves earlier denial,obtains the exact physical channel/owner,installs a bounded context and physical-lifetime atomic claim,then asynchronously runs `begin` and selects native mode from the service reply. No name/IP/UUID-value lookup associates a reconnect.
2. Established RESULT waits for the independent outcome port;Login can already be awaiting that evidence. Neither receipt nor Login waits on the registration it gates or on browser/waiting presentation. Failed/closed facts have terminal local disposition,not fabricated backend success;pre-PreLogin key rejection creates no fake attempt.
3. Login checks the final Player against that exact physical context and delegates final identity/business registration. Native registration remains a separate guarded commit. PostLogin returns immediately;owner-scheduled work enters original Limbo only after native registration,then requests/displays the challenge. The wire client must receive actual JoinGame and confirmation message,not just an adapter callback.
4. The channel's close future calls core `close` immediately,independently of serial RESULT/CLOSED delivery. Closing while outcome or registration is held fences pending work before release. A matching late registration is ended with its old stable operation and is never adopted by a same-name replacement.
5. Adapter contexts are bounded to explicit fixture capacity16 and released on CLOSED consumption. If native delivery drops a close,the slot may remain occupied rather than growing memory or inventing a fact. This does not solve crash/loss/durable-end ownership. End observation is nonblocking/thread-safe;native effects and diagnostic checks use the physical owner.
6. An unguarded selected-target request is denied and submitted as a coordinator intent;the default initial request cannot bypass confirmation. Guarded requests carry the permit without recursively reauthorizing themselves. **P validates only negative target paths**:actual ALLOW/arrival,competing same-target requests,final redirect ownership and post-claim revocation remain R11/provider work.

### Final fifteen-mode evidence

Final aggregate: `LASVCPlugin/build/w08-probe/native-login-p-run-c365be97-0970-474f-873e-14c11654e570/evidence.json`, **15 modes / 210 assertions**,all passed. Source copies for adapter,fixture,runner and builder are retained beside per-mode reports and exact packaged core bytes. This final matrix was rerun after setting target denial before asynchronous dispatch (failed/rejected continuation cannot preserve original ALLOW) and making cross-event Player publication explicit. Earlier15-mode green `bd97662d-1366-436e-95f7-f02daddd4d95` is retained separately;counts are not added together. Original Limbo may perform its own early protocol/profile work;the post-registration guarantee concerns the core's waiting port.

| Mode | Checks | Verified boundary |
| --- | --- | --- |
| `normal` |16|Independent outcome→business registration→guarded native registration→real Limbo/challenge;wire JoinGame/message,waiting remains active |
| `confirm-denied` |18|Fixture server-confirmation read→fresh offline preparation/admission;denial retains actual waiting,gameplay TCP0 |
| `outcome-gate` |18|Held outcome permits Login entry/owner pulse,but no business/native registration or challenge until release;then normal presentation |
| `close-route` |14|Physical close before attempt reply;late route cannot advance login |
| `close-outcome` |14|Physical close before result ACK;no registration/revival despite later outcome reply |
| `close-registration` |14|Close while service registration unresolved;matching late connection gets one stable remote end,never native registration |
| `pending-close` |12|Actual encryption request then pre-Player close;CLOSED/PENDING,no invented identity/outcome registration |
| `tamper` |12|Profile UUID mutation cannot use original established identity;no business/native registration |
| `pre-denied` |12|Earlier PreLogin denial retained,no core attempt |
| `waiting-fail` |12|Configured waiting entry fails after native registration;known connection ends,no challenge or gameplay fallthrough |
| `outcome-timeout` |12|1500ms service deadline closes native before late result;no registration,terminal local receipt is not backend ACK |
| `twins` |15|Overlapping same-name direct sockets retain distinct contexts while routes are held;not registered coexistence/displacement proof |
| `direct-uuid` |15|Actual required protocol764 UUID reaches routing as CLIENT hint;test closes before handshake/modern waiting |
| `reconnect` |13|Fresh same-name connection reaches waiting before old registration reply;old cleanup cannot attach/end the new context;IDs/end operations distinct |
| `key-rejected` |13|Actual expired synthetic key rejected before PreLogin;unassociated native RESULT/CLOSED consumed with no fabricated service attempt |

All modes have no proxy errors,gameplay TCP0,healthy/drained native queue/invocation executor,zero pending work and no unexplained produced/delivered/required-receipt loss. Every own process/client exits. Normal Limbo protocol is758;the direct764 case validates early input only. The fixture has no Via/client translator and uses explicit source provenance;it does not establish translated raw-UUID provenance,full modern waiting,valid official accounts or production identity/SSO consent. Fixture1500ms service/2000ms existing K callback/30s waiting/short challenge/capacity16 are not accepted production defaults.

| Final input/artifact | SHA-256 |
| --- | --- |
| P proxy |`23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`|
| Adapter source |`6f07dc2906fe3ee3240532d8eed1bc58cf834eaf0092a9bf5c5c57092765ad83`|
| Service/waiting fixture source |`e63df39b9e5d828f4a9cb96ddce8a3d045e68b8c1b7f7ff9ea549d965a3073b1`|
| Separate fixture/core JAR |`a94d42c142a2e17519dff714e94de6d2bd60ba87fe4ad3e5c7dea4af8c1551a2`|
| Runner |`ae0b39b352694864a36ccdaf28b6e7632d9ac33604a17f15e19fc386d8c0a247`|
| Original LimboAPI |`1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18`|

P source root is `native-review-rebuild-1792997103722715800`,candidate `native-login-p/candidate-1792997103568892500`. Full-source dependency check matched492/492 with no extra/missing inputs. Delta SHA `cd9d8683a04b1098d359858b2c3736a821455a256441d6efef047a045248e1e9`;build-log SHA `0a8fafc52bb02b3c316eebb7cd955119084c8ce3fe86bccd0e03aea76f88d4c8`. Exact P runtime is pinned in the runner;H/J/K profiles remain separate.

### Retained diagnostic failures and remaining delivery

Earlier normal report `native-login-p-run-600840e7-538f-4d06-bd3a-a6e7c0624a8c` caught the adapter's completion diagnostic running on a service thread;completion checks/logging now dispatch explicitly to the physical owner. `805419ca-169f-4187-8779-e1825b6688de/outcome-gate` incorrectly ordered a sibling consumer-completion log before registration;the core can legitimately schedule registration as soon as evidence is accepted. The fixture now records the actual port-return boundary before completing its stage;the held-ACK no-registration assertion is retained. `ff8080d4-7862-41a1-8388-6bfbe578869c/outcome-gate` recorded a client-induced reset from closing unread Limbo output;the driver now half-closes and drains instead of suppressing proxy errors. Initial startup incorrectly requested5000ms beyond K's existing2000ms maximum;it was reduced to the existing bound,not relaxed. Narrow13-mode green `cd1ee82f-75a1-47d6-a2b8-e13d7c0d525d` and the final15-mode evidence are separate.

The ordinary offline build/probe/reference tasks are successful **UP-TO-DATE**,retaining O's67 normal and prior six reference results,not rerun/new P tests. Fresh `build/login-core-evidence/native-p-isolation-1792999759210036300/evidence.json` verifies49 current identical core classes in both ordinary JARs,unchanged hashes `18d6a7ef...` / `62fbcc5a...`,and excludes the new adapter/provider/fixture namespaces. The separate runtime JAR omits the ordinary plugin entry. No normal dependency/version or main-coordinator edit is required.

Next is real authenticated backend wire/persistence/browser/initial-pass-current-session mapping and durable unknown registration/end ownership,plus Paper/full waiting restrictions/expiry driver and positive target commit/fallback/revocation/plugin-collision acceptance. Internal ports remain candidate mappings,not implemented endpoints. R02/R03/R06/R07/R10/R11/R12 and supported provider/platform/real-account gates remain. No W09/production entry,route/window policy,permission,backend schema or SSO operation is activated;catalogue remains V36/`w07-p1`/46.

Final P validation: Python compilation and scoped source/whitespace/conflict checks pass;the exact P loader re-verifies parent/delta/build profile and physical-access signature,H's17 frozen payloads verify,and the original upstream baseline stays clean. Own runtime shutdown is checked in every scenario;existing user changes/unrelated processes are preserved. No commit or production/SSO operation was performed.
