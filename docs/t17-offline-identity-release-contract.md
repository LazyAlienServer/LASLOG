# T17 — Explicit OFFLINE Owner Release Consumer

- Date: 2026-11-05
- Scope: accepted OFFLINE-only exact-owner release, locally implemented in backend/UI and exercised with real PG/HTTP/generated static plus exact experimental P/Limbo/protocol758 native. **Overall T17 remains partial**: PREMIUM unlink, legacy reset/mode/conflict policy and supported-provider/real-user/SSO acceptance remain separate. Earlier dated frontend-only evidence retains its original scope.
- [中文](zh-CN/t17-offline-identity-release-contract.md)

Current follow-up (2026-11-19): [PREMIUM exact unlink](t17-premium-identity-release-contract.md) is independently approved/implemented with one confirmation and the existing recent-password gate. This OFFLINE snapshot, save-handover acknowledgements, wire and key history are unchanged; legacy route administration remains separate. New source/runtime acceptance is recorded under the PREMIUM contract, not retroactively attributed to the historical OFFLINE evidence.

## Surface and current authority

`/me/security` retains T16 read-only own identity/account inventory. Only an OFFLINE inventory row offers selection for `OfflineIdentityManagementPanel`. Selection, including reselection of the same UUID, starts a fresh in-memory panel without an inspected link or consent. PREMIUM has no management button. No identity-name enrichment, SSO deletion substitute, browser-lifetime policy or new capability is added. The initial consumer evidence used `t16-a1`/49; subsequent T02/T14 integration and actual T17 acceptance use `t02-t14-a1`/50, still reusing `minecraft.identity_link.self.manage`.

Selection alone is not authorization or a release inspection. Explicit GET `/api/v1/me/minecraft/offline-identities/{identityUuid}` must return the current own ACTIVE OFFLINE `{linkRef,mode,identityUuid,state,revision,linkedAt}`. The UUID is never used as linkRef or revision. No ETag/If-Match is invented. The decoder returns an allowlisted shape and refuses wrong mode, target, state, reference, decimal version or timestamp. Backend current BFF/SSO epoch/login/platform/owner checks and foreign/PREMIUM/missing generic404 remain authoritative; the consumer never reveals later owners.

After settled OFFLINE backend cutover, the capability label distinguishes own binding reads from explicit release with initiating-login recent password/save-handover acknowledgement; generic read metadata/key/catalog/remaining checks are unchanged. `MINECRAFT_OFFLINE_IDENTITY_RELEASED` is a safe fact notice, not physical closure/save wiping; original operation still needs explicit inspection. Post-label lint/style/types,201unit/0failed/0skipped,24-route build and49focusedbrowser/0failed/0skipped/0flaky pass; existing notice privacy/read-ack case drops raw reason/owner/secret and never posts release. That frontend-only snapshot froze8292e14046c2f49400f05f9ca1db2af868b4fee039dc4d9a7bfb86b263e689d8 without BFF/PG/native rerun. Earlier human T17_OFFLINE actual evidence uses709724ba8a7d36e697c0f726fccd2e2b27d7c82e4bb704afa3d0c356875a2184; later independent actual native below uses8292, without changing either historical report.

## Explicit save-handover confirmation

Before release, the panel names the exact offline UUID, separately displays current linkRef/version and binding local time plus original UTC. Its warning explains that a later claimant may obtain retained inventory, ender chest, progress and character saves. LASLOG neither wipes, isolates nor migrates those saves, adds a character hold, nor transfers LASLOG account/roles/whitelist/account bans. Server-side clearing is a separate administration workflow, not an unlink side effect.

Both acknowledgements are native, individually labelled unchecked checkboxes: accept this save-handover consequence and confirm only the inspected own OFFLINE link release. A fresh explicit command gets an in-memory random key and sends only:

```http
POST /api/v1/me/minecraft/offline-identities/{linkRef}/release
Idempotency-Key: <new key>
X-CSRF-TOKEN: <fresh existing proof>
Content-Type: application/json

{"confirmed":true,"saveHandoverAcknowledged":true,"expectedRevision":"0"}
```

The existing CSRF/exact-Origin transport is reused; no reason, MFA, If-Match or alternate password policy is introduced. Backend requires initiating-login recent password within900s. Password is entered only at SSO, with the existing safe `/me/security` return path; returning never reconstructs or resubmits a command. Reread, selection, session invalidation, submission and failures reset both acknowledgements.

## Release receipt and uncertain first reply

A successful data receipt contains `{operationRef,linkRef,mode:"OFFLINE",identityUuid,state:"RELEASED",revision,releasedAt,repeated}`. Current identity/link and exactly incremented management revision must match the inspected command; timestamps and replay boolean are checked. The existing `X-Game-Execution` header distinguishes202 pending from200; neither is physical-close evidence. Old receipt means the original release fact, never current ownership after a later claim.

There is no automatic POST retry, navigation/storage command encoding, localStorage/sessionStorage persistence, guessed operation reference or recovery after reload. Unknown network/5xx/malformed success retains only the original inspected linkRef/version/key in component memory. Before operationRef arrives the only safe paths are explicit current-UUID inspection or explicit original-key retry after **both new acknowledgements**. Reread404 does not replace or retarget that command to a later link. Retry submits the identical original body/key, obtains only the original fact under current authorization/recent-password checks, and never releases or claims a new link. A visible discard control clears the in-memory original command without claiming to cancel a possible commit.

Known403/404/409 rejection drops inspected mutation state and consent; stale management revision is409 `VERSION_CONFLICT`, not412. A403 from inspection or operation status clears receipt, outcome, retained original command and all consent, but is not treated as logout or a session-GET trigger. A401 clears the panel and requests the existing authoritative current-browser session GET, never assumes mutation success or reposts. Generation guards and unmount cleanup discard late GET/POST results after navigation, selection or session change. Mutation/unknown/refusal invalidates sibling session/identity snapshots without unmounting the source panel: the child is outside the active inventory row and retains its original uncertain command or safe original-actor receipt. After release the active row disappears locally without an automatic inventory/status GET; even a later current-link404 does not erase the known operation reference. Explicit inventory reread or selection deliberately discards the old panel.

## Separate operation-specific physical result

Only a known receipt enables explicit GET `/api/v1/me/minecraft/offline-unlink-operations/{operationRef}`. The independent typed decoder requires the same original operation/link/identity/revision/releasedAt and keeps:

```json
{"execution":{"state":"APPLIED","pendingCommands":"0","appliedCommands":"1"},"physical":{"state":"UNKNOWN"}}
```

Execution counts describe only this operation's captured commands, not cumulative game execution. `APPLIED` never implies physical closure. `UNKNOWN` remains visibly unconfirmed; `PHYSICAL_CLOSED` represents accepted closure for every exact owner requiring close; `NOT_REQUIRED` is a separate backend fact that no physical-close-required command existed, never inferred from either command count. FENCED, DB END, queueing and HTTP200 are explicitly not physical closure. A reread clears prior physical outcome before I/O; unavailable/malformed/expired status cannot leave a stale green physical result. Minimal original-actor reads do not require renewed password and do not disclose a later owner. The backend90d retention/safety pins keep pending/unacknowledged work despite status expiry;404 is not cleanup evidence or permission to reuse a key.

`offline-identity-release.ts` does not route through cumulative `fetchGameExecution` or use its scope counters as physical evidence. It reuses only the established execution-header transport and security date formatting/validation helpers.

## Evidence boundary

The test-only `tests/fixtures/offline-release.mjs` dispatch is cookie-scoped and never a runtime owner store. Browser negative scenarios may intercept API responses to exercise consumer state transitions. The generated-static smoke uses actual isolated HTTP on18091 through the fixture BFF, without business interception; its operation-APPLIED/physical-UNKNOWN response is **synthetic**, not a real backend transaction, gateway ACK, native closure, real SSO/password, server save handover or full T17 acceptance. Previous actual T01/T16 reports cover their frozen pre-T17 static snapshot only; this changed static artifact is identified separately.

## Verification record

In isolated `AI-WORKSPACES/backend-t06`, pinned Node24.15.0/Yarn4.12.0: `yarn lint` (ESLint/stylelint/types) exit0; `yarn test`201passed/0failed/0skipped (seven new typed-boundary tests); `yarn build` exit0/24 static routes. The earlier combined offline/T16/authorization browser run passed40/0/0 before the retained-history403 fix. Its two targeted403 scenarios then reproduced the actual stale-receipt bug (2failed, expected red); they were consolidated into one table-driven consumer-boundary test rather than retaining duplicated rows. After the fix, fresh `yarn test:browser tests/browser/offline-identity-release.spec.ts --workers=2` passed16/0failed/0skipped/0flaky, including both API403 paths with no logout/session GET, released receipt after active row removal/current-link404, no automatic inventory/status GET, explicit actual fixture HTTP release202→detail404→operation200/physicalUNKNOWN, late replies, password/version/owner refusals, keyboard/mobile375×812 and812×375/reduced motion/large text.

Readable HTML/JSON, exact commands/exits/timings, red evidence, request attachment, screenshots and separate source/static manifest are local at `AI-WORKSPACES/frontend-t17-offline-evidence/`. Final visual observation confirms the handover warning and both controls remain visible and wrap on mobile, and APPLIED/physicalUNKNOWN remain separate on generated static. Fixed ports13000/18090/18091 were empty before and after. That frontend-only slice ran no backend/PG/native/operator service, SSO, commit or deployment. The Windows Nitro cache-driver file-URL warning is retained; subsequent backend/native evidence follows separately below.

## Backend transaction and retention — V49

Current-own detail is `{linkRef,mode:"OFFLINE",identityUuid,state:"ACTIVE",revision,linkedAt}`. Release returns `{operationRef,linkRef,mode:"OFFLINE",identityUuid,state:"RELEASED",revision,releasedAt,repeated}` with original facts on explicit same-key/body replay. Standard requestId/data/no-store applies; no ETag/If-Match. POST is exactly `{confirmed:true,saveHandoverAcknowledged:true,expectedRevision:"0"}` plus one 8–128-character Idempotency-Key. Malformed/unknown body/query/reference400; foreign/missing/PREMIUM404; stale revision409 VERSION_CONFLICT; reused key/different body or expired/erased receipt409 IDEMPOTENCY_CONFLICT. Current login/SSO/epoch/platform/owner and initiating-login900-second password are rechecked for every POST/replay. GET detail/original-principal status adds no password gate.

Operation GET returns `{operationRef,linkRef,mode,identityUuid,state,revision,releasedAt,execution:{state,pendingCommands,appliedCommands},physical:{state}}`; counts are decimal strings and belong only to its immutable captured command set. RELEASED/HTTP200/APPLIED/FENCED/DB END are not PHYSICAL_CLOSED. No required close yields NOT_REQUIRED; otherwise every exact captured owner needs accepted closure, and unknown remains explicit. Missing captured command is unavailable, not clean. Only the original requesting principal reads this minimal result; no later-owner/native disclosure or administrator impersonation.

Order: currentSSO/login/recent-password → exclusive platform authority → sorted exact-native locks → sorted legacy-name/identity keys → immutable current-link generation. Terminal CAS advances independent management revision once. Affected connection/challenge/attempt/admission authority ends atomically with exact-owner commands, operation/mapping, required audit/notification and receipt; skipped required writes roll back. The private queue attribution helper cannot use an old released ref against a later claimant. `MINECRAFT_OFFLINE_IDENTITY_RELEASED` records save-handover acknowledgement/safe notice, not physical closure or reset. Permanent SSO release retains the existing lifecycle, without asking a deleted account to submit voluntary release.

Actor/key receipt payload lasts24h with a nonreuse tombstone. Minimal own operation has90d logical disclosure, pinned while any captured command is missing/pending; existing business-text erasure owns irreversible cleanup. Expired outcome404 never means success. Replay/login/new claimant/old callback does not renew original deadlines or grant ownership. Game saves/roles/whitelist/bans are not migrated, deleted or reassigned.

## Native inputs and isolated reproduction

Java21/Docker runs backend; Java25 builds plugin/P provider; Node24.15.0 runs frozen static/Chromium. All explicit native Gradle tasks require `-PlaslogNativePluginRoot=<isolated-plugin-worktree>` at execution, not ordinary build/probe/host/task realization. Browser uses explicit `LASLOG_W09_BROWSER_WORKER`, not a sibling-tree guess. Transfer verifies P SHA256 `23f613dbb4264197763d3c06590f4bee2a966eddaa72f3d6ed6841f884ac45c0`, manifest `287d7400c24e61bd6c1428a7cc1538639cf40eaac6550525eb29a4b707d42078`, marker and ABI. This is exact reviewed binary execution, **not** source reconstruction, repinning the known generator mismatch, stock/modern-provider approval or production acceptance.

Paper26.2-92 SHA256 `059d00bbce0fa1707739618b3276f5c80b9655dc0f964306fa799a9c7cb01cc2`, original Limbo `1011bd362a6e9c3de5e6a2d7f8e59065f2c6ee7c99d09318f8dd713e89e01a18` and pinned Via inputs are individually provisioned. `LASLOG_W09_PAPER_CACHE_MANIFEST` lists only explicit public bootstrap libraries/version/download files; verify every source before copying and every destination afterwards. Exercised manifest SHA256 `89cc4dcd64942696253704f2eae27ff877c0e0eb07c0f9ca0f7748a0408a4daa` lists105 files, retained with bootstrap declarations at `AI-WORKSPACES/paper-public-cache-readonly-evidence/`. No first-old-runtime glob/copytree, world/config/private import or native source rebuild. VersionFetcher/network exceptions, keepalive mismatch and native errors remain strict failures; no cold/handoff timing/product timeout was relaxed.

```powershell
$env:LASLOG_W09_BROWSER_WORKER='<isolated-LASLOG>/tools/gateway/browser-native-worker.mjs'
$env:LASLOG_W09_REVIEWED_PROXY='<individually-provisioned-reviewed-P.jar>'
$env:LASLOG_W09_REVIEWED_PROXY_MANIFEST='<reviewed-P-manifest.json>'
$env:LASLOG_W09_PAPER_CACHE_MANIFEST='<public-bootstrap-cache-manifest.json>'
$env:LASLOG_W09_PAPER_CACHE_MANIFEST_SHA256='<sha256-of-reviewed-cache-manifest>'
# Isolated LASLOG/back-end/laslog-server; current nativeProviderPJar/Paper observer/static prepared:
.\gradlew.bat verifyOfflineReleaseNativeFlow --offline --no-daemon --console=plain -PlaslogNativePluginRoot=<isolated-plugin-worktree> -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<node24.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

Actual listeners are checked; independently selected ports deny protected9000/8090/3443/54329–30/25565–67 and frontend13000/18090/18091. Only own children/containers are stopped. Later-transfer acceptance needs an independent Paper2: two aliases of one Paper cause its real duplicate-login rejection, not a product rule to bypass.

## Actual backend/browser/native evidence — 2026-11-05

Actual T17_OFFLINE human driver on V49/catalog`t02-t14-a1`/50: one JUnit/31 runtime checks(29unique)/44 HTTP requests including9release POSTs, zero failures/errors/skips,67.07s. Real custody/CSRF/HTTPS/UI covers generic404, independent-login password denial, stale revision, committed reply loss/explicit original-key retry/pending/privacy. Its static manifest is`709724ba8a7d36e697c0f726fccd2e2b27d7c82e4bb704afa3d0c356875a2184`, no native claim. Later201unit/49focusedbrowser/build label checks use`8292e14046c2f49400f05f9ca1db2af868b4fee039dc4d9a7bfb86b263e689d8`, without rewriting older actual evidence.

Separate actual native uses8292 and normal `-native-p-all.jar`, no RealLoginFlow bootstrap: final `paper-transfer-81ddff85-18d2-41ee-8bc4-2d0bdba92e97/evidence.json`, active21/held23 named runtime checks, one JUnit/0failure/error/skip,149.91s (2executed/6UP-TO-DATE). It proves release202→selected callback/accepted physicalclose→operationPHYSICAL_CLOSED/pending0; unrelated active link/client survives and makes current-admission transfer to independent Paper2; oldchallenge/ALLOW refuses with no renewed deadline; real fresh native challenge creates new link generation and reaches Paper; old release/physical callback replay leaves new claimant confirmed/usable. Held replay actually409 CONNECTION_ENDED; acceptance records safe terminal domain rejection rather than incidental guard order. Logs/inputs/source manifests are in `AI-WORKSPACES/backend-t17-offline-evidence/`.

Three harness reds remain: normal plugin PRE lacks fixture-only name, causing IndexError (use actual sequential handle-set difference); game/game2 incorrectly aliased one Paper and caused duplicate-login rejection (independent Paper2, no product change); old ALLOW expected ADMISSION_NO_LONGER_VALID while earlier ended-connection guard actually returned CONNECTION_ENDED (consumer expectation correction). Green runs do not relabel those failures. PG fresh-challenge/claim-release concurrency is separately recorded. Synthetic OIDC/profile/password evidence is not live SSO/official-account/save-file/production acceptance. Overall T17 remains partial; T04 cold keepalive, T05 supported provider and T21 same-state current-auth remain open.

Final standard backend `build` completed after the interrupted attempt was retained: exit0/1242.86s,22 actionable tasks(7executed/15UP-TO-DATE),728 normal+105 SDK+176 BFF+12 host+1 actual startup =1022 JUnit tests, zero failures/errors/skips. This run has no native property requirement. Public locked-coordinate metadata resolution was needed after restart; no SDK/version/lock changes. Package evidence verifier exit0 checks1021 non-startup tests and identical111 gateway-core classes in app/host, SDK only in app; startup is separately1, not missing. Original `^C`, offline metadata red and all prior native reds remain. Hikari/Testcontainers shutdown closed/refused-connection/CDS warnings are retained, not test failures or suppressed. Reports/command/cleanup are in `AI-WORKSPACES/backend-t17-offline-evidence/`; final owned verification process matches empty, only two pre-existing protected PG containers remain. No SSO/operator runtime/commit/deployment action.


