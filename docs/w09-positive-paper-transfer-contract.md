# W09-E — Positive native/Limbo/Paper transfer and measured commit boundary

Historical E snapshot below. [W09-F](w09-gateway-execution-command-contract.md)/ADR-0036 now implements/tests durable commands,owner version floors,physical-close receipts and mutation pending status:10/96 matrix blocks this held old ALLOW and verifies active termination/lost ACK. E evidence remains unchanged as the pre-fix reproduction;F does not claim undelivered work or broad production/provider/restart acceptance.

- Date:2026-10-28.
- Status:actual first positive Paper arrival and local timeout/target guards verified; **R11 remote reduction-to-commit is explicitly reproduced and remains open**.
- Prerequisite:[W09-D direct admission](w09-direct-minecraft-admission-contract.md),[ADR-0035](adr/0035-use-confirmed-connections-for-direct-minecraft-admission.md).
- No backend migration/capability change:V40/`w09-a1`/47 remain current.
- [中文](zh-CN/w09-positive-paper-transfer-contract.md).

## 1. Actual path and fixes

`verifyGatewayTransferNativeFlow` launches the real HTTP/BFF/PostgreSQL application and the exact experimental P proxy/original Limbo,generated confirmation page/Chromium/HTTPS edge and pinned Paper26.2-92 with the supplied ViaVersion/ViaBackwards snapshots. Synthetic OIDC identity/profile/entitlement preparation is confined to the isolated test source set;no business admission response is stubbed. Paper here is an isolated **gameplay arrival target** after Limbo,not proof that the configurable Paper-waiting adapter or the user's full production plugin set is accepted.

The final positive path requires all of:

1. Native registration and actual clickable challenge,explicit browser owner confirmation.
2. Actual LASLOG `ALLOW` for the connection/target/transfer under current source state.
3. Owner-thread native permit claim for the exact selected target.
4. Original Limbo's **public** `LimboPlayer.disconnect(RegisteredServer)` exit,not reflection or a patched reference JAR.
5. Actual `ServerPostConnectEvent`,Paper `PlayerJoinEvent` with the same exact-name-derived offline UUID and Via-observed758,and client receipt of the Paper marker/teleport acknowledgement.

The earlier ordinary `createConnectionRequest(...).connect()` could reach Paper's join event without releasing the Limbo session handler/pipeline. The client never received usable Paper play and retained Limbo read-timeout behavior. The isolated native adapter now records the exact waiting player's public exit hook and uses it on authorized transfer,keeping a pending exact-target permit while the public Limbo hook initiates connection. Arrival is completed only from actual post-connect evidence. No bare future or server-side join alone is labelled complete.

Main `LoginLimits` now requires an explicit `transferTimeout` separately from bounded service HTTP invocation/queue/body timeout. The fixture keeps HTTP1200ms/core service1500ms,decision2s,transfer10s;these are explicit test inputs,not production defaults or a relaxation of decision expiry at claim. A decision must still be live at native permit claim. Three main coordinator regressions cover independent transfer completion,claimed-transfer timeout ending the exact context,and unclaimed timeout revoking its old permit. The last regression went red before adding a local sequence/invalidation fence on failure.

If native commit was already claimed and its terminal result is unknown,the coordinator ends that exact local flow instead of respawning waiting while a late backend arrival may still occur. This bounds local uncertainty;it is not a remote revocation protocol. The original Limbo exit API is fire-and-forget:an initial backend failure has no previous real backend to preserve and Velocity ends the channel. The test truthfully requires an explicit unconfirmed terminal result and no false arrival;it does **not** claim automatic waiting recovery. Existing healthy A-to-B policy remains separate.

The tiny hand-built transfer client's invalid packet framing was replaced with the already pinned `minecraft-protocol1.66.2`/`minecraft-data3.97.0` fixture dependencies. Click URLs remain in worker/control memory only;no secret body/URL is written into evidence,trace or screenshot.

## 2. Executed matrix

| Mode | Actual result |
| --- | --- |
| `positive` | Real ALLOW → public Limbo exit → exact native permit → Paper join/forwarded UUID → client ready/teleport ACK |
| `denied` | No source → real DENY;no Paper join,no native commit |
| `revoked-before-request` | Source reduction commits before admission → DENY;no Paper join |
| `backend-unavailable` | Real ALLOW but initial backend TCP refused;terminal unconfirmed result,no false arrival. Expected native connection-refusal error retained |
| `close-allow` | Hold committed ALLOW reply,close exact physical channel first;late response cannot reach Paper |
| `expired-allow` | Delay committed reply beyond HTTP/decision use;no backend start/arrival |
| `superseded-allow` | Hold ALLOW,receive a newer unknown-target intent;old result is STALE,no claim/arrival |
| `revoked-after-allow` | **Known gap:**hold a committed ALLOW,commit source reduction,prove exact backend replay now409 ADMISSION_NO_LONGER_VALID,then deliver original timely reply;the proxy still reaches Paper |

The last mode is a successful **gap-reproduction assertion**,not successful revocation enforcement. Aggregate evidence contains `supportedProductionCommitReady:false` and `remoteRevocationEnforcedBeforeNativeCommit:false`. Backend transactions serialize and reject new/replayed reduced authority,but cannot retract bytes already issued without a gateway execution barrier. Short TTL or another unfenced HTTP query cannot alone close this race.

## 3. Verification and evidence

- Plugin **83 tests**,zero failures/errors/skips:prior80 plus3 new coordinator tests. Ordinary main/bundled JARs exclude native adapter/Limbo/bootstrap/fixtures and match compiled classes (only explicitly normalized Gson relocation differs).
- Transfer task:**1 isolated JUnit,8 modes/73 named runtime checks**,plus actual browser/Paper/client and final PostgreSQL per-handle/decision/support checks;zero JUnit failures/errors/skips. Paper closes cleanly,no unmatched keepalive,no unexpected Paper errors. Native delivery healthy/drained/no fact loss/no false native-end ACK. The expected unavailable-backend error is retained rather than hidden.
- Current artifact regressions:confirmation/native **6 modes/68 checks**,B native **10/105**,each one separate JUnit zero failures/errors/skips. P in-process `confirm-denied` separately reran18 checks,not the full15-mode suite.
- Backend main-domain code and frontend product code are unchanged in E;D's658 ordinary/93 selected BFF and C's157unit/5 frontend browser are prior evidence,not new E reruns.

Final transfer:`LASVCPlugin/build/w09-login/paper-transfer-2829b085-276e-4057-9ee1-c3d9c974e5ff/evidence.json`.
Capture:`back-end/laslog-server/build/gateway-evidence/w09-e-paper-transfer-1793199927941534500/evidence.json`.
Plugin capture:`LASVCPlugin/build/login-core-evidence/physical-paper-final-1793199578803669400/evidence.json`;plain SHA `a61b324af66ebf1f01384eaf380b6633c790e41c9fc1ea0f3b52b64e2e7beebc`,bundled SHA `9b6a2919225ea493e6a795ad94f60f2a5a8c14a182e58f34eb56bdf7ccc179b5`.
Regression reports:`browser-native-06c908f3-ee35-41c7-ab3b-28f59b53dac0`,`real-native-88598d56-b553-41d0-b696-106ccaee865d`,`native-login-p-run-7fe490ac-5e04-4da7-a5e3-07d4e37c28e4`.

Retained red evidence includes invalid small-client framing (`paper-transfer-96dd5f85...`,`50982326...`,`44b28242...`),actual Limbo-not-released/client-read-timeout (`1dae684a...`,`7c742615...`) and initial-backend-failure not recoverable waiting (`0d77511d...`). The final matrix never weakens actual client ready/UUID/permit requirements to accept a server join alone. Existing JVM/native/kapt/Paper version warnings remain observations.

Reproduce with current plugin `build`,generated frontend and prepared pinned Paper observer/Via artifacts,then from backend Java21/Docker:

```powershell
.\gradlew.bat verifyGatewayTransferNativeFlow verifyGatewayBrowserNativeFlow verifyGatewayNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
```

`-PlaslogTransferNativeMode=positive` is a diagnostic,not full eight-mode acceptance. The explicit task always executes and fails without Docker. All own processes are stopped;existing work/processes are preserved. No production ordinary entry,provider approval,live SSO/official account or broad translator/client/plugin compatibility is activated.

## 4. Next R11 implementation contract — still proposed

The existing ADR-0006 requirement remains:do not report an enforced game reduction merely because the database changed. Next owning work must persist affected gateway/connection/target revision-floor commands or reservations with the reduction,install the fence on the exact native owner,reject unused old permits,and acknowledge only after in-flight transfer disposition/required physical termination. An unreachable gateway remains `ENFORCEMENT_PENDING`,not a fabricated ACK. The physical commit phase and mutation response need one reviewed protocol;arrival-only reporting,poll intervals and HTTP TTL are insufficient. This E slice measures the failing seam and fixes local timeout/adapter integration;it does not silently promote a command transport/recovery policy to accepted production behavior.
