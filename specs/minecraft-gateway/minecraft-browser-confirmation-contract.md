# W09-C — Minecraft Identity Confirmation and Isolated Browser/Native Flow

Historical C boundary: [W09-D](direct-minecraft-admission-contract.md)/ADR-0035 now removes independent Join Pass. Confirmed OFFLINE state itself is the server-managed session;current reads report readiness true after checks and each target requests direct admission. The false-readiness/pass-next statements and counts below describe C's delivery.

- Date: 2026-10-27
- Status: backend and isolated native/Limbo/static-browser confirmation verified; real SSO/official accounts, offline session/pass and target admission remain pending
- Persistence: existing V39 identity links, challenges and connection confirmations; this hardening follow-up adds no migration or capability definition (`w09-a1`/47)
- Policy: [ADR-0034](../adr/0034-isolate-minecraft-binding-route-writes-by-login-branch.md); prerequisite: [W09-B](login-attempt-connection-contract.md)
- [中文](../zh-CN/minecraft-gateway/minecraft-browser-confirmation-contract.md)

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

See the [stage implementation record](../implementation/minecraft-gateway/history-through-v70.md) for the executed verification and its limits. This heading is retained for historical references.
# LASLOG/front-end, with a compatible Node process
corepack yarn build
corepack yarn playwright test --config playwright.minecraft.config.ts --workers=1
# LASLOG/back-end/laslog-server, Java21/Docker plus external Java25 and Node
.\gradlew.bat verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

The new explicit task fails when Docker is unavailable and always executes rather than reusing a previous skip. Initial fixture-only failures (BFF worker interval outside its accepted range, missing forced-host mappings, incomplete browser-worker shutdown, and omitted owner-thread observation metadata) were corrected without relaxing production limits or assertions. The retained actual fragment failure is under `browser-native-46bac6ae-5091-462c-9850-4ef60a6146b0`; earlier startup/metadata evidence remains under `browser-native-f18778a5-3724-4679-b993-80238a593d35` and `browser-native-c6355f1e-99c5-4edd-9995-4026f92fe677`.

Next: offline session/pass issuance and consumption, current per-target admission and positive native transfer, then broader Paper/client/provider and live SSO acceptance. Identity confirmation still does not grant target access. No migration, permission-catalogue change, SSO edit/build/startup or production activation was made in this follow-up.
