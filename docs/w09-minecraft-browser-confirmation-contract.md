# W09-C — Minecraft Identity Confirmation and Isolated Browser/Native Flow

Historical C boundary: [W09-D](w09-direct-minecraft-admission-contract.md)/ADR-0035 now removes independent Join Pass. Confirmed OFFLINE state itself is the server-managed session;current reads report readiness true after checks and each target requests direct admission. The false-readiness/pass-next statements and counts below describe C's delivery.

- Date: 2026-10-27
- Status: backend and isolated native/Limbo/static-browser confirmation verified; real SSO/official accounts, offline session/pass and target admission remain pending
- Persistence: existing V39 identity links, challenges and connection confirmations; this hardening follow-up adds no migration or capability definition (`w09-a1`/47)
- Policy: [ADR-0034](adr/0034-isolate-minecraft-binding-route-writes-by-login-branch.md); prerequisite: [W09-B](w09-login-attempt-connection-contract.md)
- [中文](zh-CN/w09-minecraft-browser-confirmation-contract.md)

## 1. Registration and identity authority

Registration still requires the authenticated gateway's accepted original native result and an identical final effective identity. SSO lookup derives the human subject from the stored identity link/principal, never a request-supplied account or Minecraft UUID used as a human principal.

| Current identity / branch | Registration requirement and result |
| --- | --- |
| Unbound PREMIUM or OFFLINE | `BIND_IDENTITY`, `AWAITING_CONFIRMATION` |
| Linked OFFLINE, either branch | `CONFIRM_OFFLINE_CONNECTION`, `AWAITING_CONFIRMATION`; every new physical connection needs its current owner |
| Linked PREMIUM, LEGACY_NAME without a captured route | `CONFIRM_LEGACY_ROUTE_OWNER`, `AWAITING_CONFIRMATION` |
| Linked PREMIUM, UUID_HINT or LEGACY_NAME with a current captured route | `NONE`, atomically `IDENTITY_CONFIRMED`, state version `2`, after current SSO/platform/link checks |

An identity-key transaction lock serializes link lookup with first claims. Direct confirmation requires a current ALLOWED observation for the same stored issuer/subject, a nonterminal principal with a nonsuspended LASLOG profile, and the exact active identity link. UUID_HINT leaves contrary name routes and retry windows untouched. Missing LEGACY_NAME routes require explicit browser owner confirmation; existing routes cannot be overwritten by binding.

The browser confirmation service uses current SSO-backed local login custody, platform entry and ownership checks. Inspection does not bind or consume. Required link, route, challenge consumption, connection confirmation, audit and notification writes are atomic. This follow-up preserves that existing implementation and tests its registration/read boundary.

## 2. Current reads, replay and transaction deadlines

Before returning an existing `IDENTITY_CONFIRMED` connection, both registration replay and state read obtain a process-current SSO observation outside the owning transaction, then hold its repository freshness/epoch guard around the platform/gateway/native checks. A database ALLOWED row alone cannot replace lost process timing evidence: the service must query again. Query failure is unavailable, not a fabricated denial or release of identity ownership.

The guarded transaction checks the confirmed principal/link/SSO epoch and current legacy route generation/mode. UUID_HINT is exempt from compatibility-route checks. A legacy connection whose browser confirmation established a route uses its confirmed route generation on replay; the original attempt's missing route does not incorrectly reject that completed confirmation.

Direct confirmation rechecks attempt/connection deadlines after the confirmation SQL; the outer SSO guard checks freshness after the complete operation. SQL waits crossing an attempt or SSO deadline roll back registration, operation bookkeeping, attempt transition and confirmation together. A silently skipped confirmation update also rolls back. The lifecycle clock's observed high-watermark is flushed after the owning transaction releases its locks, including failures during SSO observation and rolled-back expiry checks. Binding uses this same lifecycle clock rather than a second clock instance.

Trusted SSO restrictions end confirmed connection records; reversible restrictions preserve the active identity link. Ended/expired connections do not regain confirmation through replay. `IDENTITY_CONFIRMED` remains distinct from offline session readiness and target-server admission; `offlineSessionReady` remains false.

## 3. Verification

Verified with Java 21 and Docker-backed PostgreSQL:

- Focused login/binding suite: **43 tests**, comprising 21 binding integration cases (10 added in this follow-up), 20 real HTTP/login integration cases and 2 clock cases; zero failures/errors/skips.
- Complete ordinary backend `build`: **636 tests**, zero failures/errors/skips; ordinary artifacts built.
- `verifySsoBffRuntime --tests "org.las.log.platform.entry.EntryBffIntegrationTest"`: **93 tests**, zero failures/errors/skips, with the pinned SDK hash/dependency verification. This includes browser confirmation HTTP and authenticated machine reads of the resulting confirmed connection.

The 43 focused cases are included in the 636, not an additional total. The 93-case BFF run is a selected integration class, not a rerun of every SDK/BFF/host/native suite. Existing container-shutdown connection warnings were observed while the build completed successfully.

```powershell
.\gradlew.bat test --tests "org.las.log.gateway.login.*" --tests "org.las.log.gateway.binding.*" --offline --no-daemon --console=plain
.\gradlew.bat build verifySsoBffRuntime --tests "org.las.log.platform.entry.EntryBffIntegrationTest" --offline --no-daemon --console=plain -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

Evidence for the 2026-10-27 backend follow-up is in `back-end/laslog-server/build/test-results/test/`, `build/reports/tests/test/` and `build/test-results/verifySsoBffRuntime/`. These counts are prior evidence, not rerun by the next subsection. R02/R03 retry-window opening/reopening, operational lifetimes and provider/restore acceptance retain their separate gates.

## 4. Real native → browser → confirmed-state loop — 2026-10-28

The main `HttpLoginBackend.issueChallenge` now consumes the actual authenticated challenge endpoint. It checks operation/connection references, challenge ID, purpose/mode/name, expiry, first-delivery versus metadata-only replay, and the exact HTTPS `/minecraft-confirm#token=<challengeId>.<secret>` shape. The coordinator independently pins the configured confirmation origin. Secrets are presentation-only, redacted from snapshots/logs; there is no automatic POST retry.

Main `ConfirmationPoller` bounds tracked connections and permits one in-flight read per physical channel. Reads use the coordinator's existing bounded service executor; native effects are explicitly dispatched to the exact channel owner. A temporary query failure preserves waiting without inventing confirmation. The configured finite confirmation-wait deadline ends the connection, and closed/replaced contexts cannot publish late confirmation. Confirmed state is reported once, then removed from this confirmation monitor; this is not ongoing gameplay/lifecycle enforcement.

The separate `RealLoginFlow` bootstrap connects these main classes to the exact P native adapter and original Limbo. Only after native registration does it display the **actual clickable challenge returned by LASLOG**. Its isolated `/laslog-link retry` action resubmits the same operation and receives metadata without replaying a secret; explicit `/laslog-link replace` creates a new challenge. These bootstrap/chat hooks are outside ordinary plugin artifacts; the production entry is not enabled.

`/minecraft-confirm` is the generated Nuxt page served through an isolated HTTPS edge to the real BFF. Opening or inspecting does not bind. Confirmation requires current browser custody, production Origin/CSRF checks and an explicit checkbox/action. Test-only login endpoints install clearly synthetic OIDC principals into real local custody and provision isolated profiles; they neither perform live OIDC authentication nor exist in runtime artifacts.

A real multi-connection run exposed a page bug: navigating to another challenge fragment in an already confirmed tab did not remount the page, retaining old success state. Two browser regressions reproduced it before the fix. The page now consumes subsequent hash changes, immediately removes the fragment from history, clears old success/consent/inspection state and invalidates old request generations. Late inspection results cannot populate a replacement link. A new fragment arriving during initial session loading is not overwritten by the original link.

### Executed acceptance

| Scenario | Verified result |
| --- | --- |
| `first-binding` | Native wire carries the real link; generated page opens/inspects without binding, explicit browser confirmation commits, and the game sees the current confirmed-state read |
| `existing-owner` | A new same-identity offline connection still requires confirmation; another browser owner is refused; the current owner succeeds |
| `close-challenge` | Physical end commits while the challenge reply is held; the late link is never presented |
| `late-confirmed-read` | Browser confirmation commits but its machine read is held; closing/reconnecting cannot attach that old result to the new handle, which requires its own confirmation |
| `lost-challenge-reply` | The first challenge commits but its reply is lost; explicit exact retry returns the same ID/key without its secret, then explicit replacement produces a usable new link |
| `expired-challenge` | An isolated backend clock advances to the five-minute boundary; the real browser confirmation is refused and no identity confirmation is committed |

Final `verifyGatewayBrowserNativeFlow`: **1 isolated JUnit test, 6 scenarios, 64 named runtime checks**, plus actual browser assertions and final PostgreSQL per-handle/end/no-entitlement checks; zero JUnit failures/errors/skips. Every scenario has gameplay TCP0, no proxy errors or falsely acknowledged native ends, healthy/drained native delivery and no native fact loss. The runner/edge/browser/proxies stop their own processes. SSO identity and native OFFLINE/profile-absence input remain explicit fixtures; the actual business HTTP/state/transactions are not stubbed.

Other current verification: **78 plugin tests**, zero failures/errors/skips (74 prior +3 polling tests +1 strict challenge-response test); **157 frontend unit tests**, **5 generated-page Chromium tests**, lint/Stylelint/typecheck and static generation pass. The five browser cases include the two red→green fragment regressions. The earlier W09-B real-native suite also reran **10 modes/105 runtime checks** with the current main artifact; it is a separate single JUnit test. Previous backend636/BFF93 counts above are not added as fresh executions.

Evidence:

- Browser/native: `LASVCPlugin/build/w09-login/browser-native-b5b4aed7-541f-49a8-89cc-c91e029a3e64/evidence.json`.
- Source/XML/static-hash/secret-exclusion capture: `back-end/laslog-server/build/gateway-evidence/w09-c-browser-native-1793161916082079300/evidence.json`.
- Current plugin packaging: `LASVCPlugin/build/login-core-evidence/browser-confirmation-final-1793161773692359200/evidence.json`; plain SHA `1b15615a4b47359a069c1e098098bcaa8b8507f8abe6d5641ba3944467944dba`, bundled SHA `be603107b2bc2a17ac1b0bc8681e2b1015559769b745dba174efd8d75dc04e73`.
- W09-B regression: `LASVCPlugin/build/w09-login/real-native-7f2033e0-7c65-418b-b3c7-75f3932f4229/evidence.json`.

Reproduction, after building the current plugin and generated frontend:

```powershell
# LASLOG/front-end, with a compatible Node process
corepack yarn build
corepack yarn playwright test --config playwright.minecraft.config.ts --workers=1
# LASLOG/back-end/laslog-server, Java21/Docker plus external Java25 and Node
.\gradlew.bat verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

The new explicit task fails when Docker is unavailable and always executes rather than reusing a previous skip. Initial fixture-only failures (BFF worker interval outside its accepted range, missing forced-host mappings, incomplete browser-worker shutdown, and omitted owner-thread observation metadata) were corrected without relaxing production limits or assertions. The retained actual fragment failure is under `browser-native-46bac6ae-5091-462c-9850-4ef60a6146b0`; earlier startup/metadata evidence remains under `browser-native-f18778a5-3724-4679-b993-80238a593d35` and `browser-native-c6355f1e-99c5-4edd-9995-4026f92fe677`.

Next: offline session/pass issuance and consumption, current per-target admission and positive native transfer, then broader Paper/client/provider and live SSO acceptance. Identity confirmation still does not grant target access. No migration, permission-catalogue change, SSO edit/build/startup or production activation was made in this follow-up.
