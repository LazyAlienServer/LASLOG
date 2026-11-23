# W09-I — Scheduled natural support expiry for online gameplay

- Date:2026-10-30. Local scheduler/native verification;V43 and `w09-a1`/47 capabilities remain unchanged.
- Prerequisites:[W09-F execution](gateway-execution-command-contract.md),[W09-G source reporting](game-reduction-reporting-contract.md),[W09-H physical evidence](native-closure-recovery-contract.md).
- Governing decisions:[ADR-0036](../adr/0036-deliver-game-reductions-through-durable-gateway-commands.md),[ADR-0037](../adr/0037-preserve-established-gameplay-during-laslog-outages.md).
- [中文](../zh-CN/minecraft-gateway/natural-expiry-contract.md).

## 1. Runtime scheduling and authority

The existing opt-in BFF/onboarding entitlement and visitor workers now support independent scheduling overrides:

| Property | Accepted range |
| --- | --- |
| `laslog.access-expiry.entitlement.interval` | 100ms through5m |
| `laslog.access-expiry.entitlement.batch` | 1 through100 |
| `laslog.access-expiry.visitor.interval` | 100ms through5m |
| `laslog.access-expiry.visitor.batch` | 1 through100 |

`AccessExpiryScheduling` validates the owning override;omitted values retain that worker's configured BFF interval/capped batch fallback. See `back-end/laslog-server/config/access-expiry.yml.example`. This reuses the existing finite single-thread/nonoverlapping schedulers and transactional domain services. It introduces no plugin dependency,external checkpoint connection,new expiry daemon or human execution capability.

`WhitelistEntitlementLifecycle.expireBatch` and `VisitorAssignmentService.reconcileExpiredBatch` settle due sources under the existing authority locks. Required source/history/audit/effect/command writes remain atomic. Current original deadlines already exclude due support at admission;the worker materializes terminal source state and queues durable execution for previously admitted connections. An expired source is not extended or revived while waiting for a tick.

An independent still-effective source preserves gameplay. Ending the last supporting entitlement or visitor qualification queues the exact-owner restriction;its DB commit remains separate from physical enforcement. Only accepted physical closure/execution evidence settles the pending command. A later tick drains remaining due rows beyond the batch limit.

## 2. Actual online/native matrix

`verifyGatewayNaturalExpiry` explicitly starts real PostgreSQL/main BFF/HTTPS edge/generated Nuxt/Chromium,then the pinned experimental P proxy/original Limbo/Paper26.2-92/supplied Via stack and pinned1.18.2 client. Identity login and source creation are test-source fixtures,not live SSO/official-account acceptance. The plugin uses the real authenticated LASLOG HTTP client and exact native owner.

The fixture uses100ms intervals and batch1 for each owner. At source creation it stores immutable wall-clock deadlines12s away,or12s/15s for overlap. Each scenario must reach actual forwarded-identity Paper join,client-ready/teleport acknowledgement and native CONNECTED **before** the first deadline. It then waits for the ordinary schedulers;no manual revoke,new admission,clock advance or `expires_at` rewrite triggers the tested expiry.

| Scenario | Required observation | Observed close after final deadline |
| --- | --- | --- |
| `entitlement-expiry` | Last finite MEMBER source naturally EXPIRED;exact physical close and ACK | 188ms |
| `entitlement-overlap` | First source EXPIRED with no command/continued gameplay;last source closes | 61ms |
| `visitor-expiry` | Last qualification EXPIRED;dependent entitlement VISITOR_ACCESS_ENDED;physical close | 202ms |
| `visitor-overlap` | Remaining qualification preserves ACTIVE entitlement/gameplay;last loss closes | 86ms |
| `expiry-outage` | Backend expiry remains PENDING while proxy traffic is unavailable;established gameplay survives;restored traffic executes | 160ms including this brief controlled outage |
| `expiry-batch` | Six simultaneously due sources drain across batch1 ticks;no extension/reopening or second admission | 39ms |

All six scenarios/89 named runtime checks plus Java PostgreSQL assertions pass in one isolated JUnit,zero failures/errors/skips. Every final connection has accepted physical evidence,terminal dependent sources and no pending execution. The five continuously connected cases measured39–202ms after the last deadline. These are local observations,not a production timing/throughput SLA. Arbitrary backlog,lock/DB/network delay or provider stalls can increase latency. Under ADR-0037 an outage has **no finite physical-enforcement deadline**;the brief outage measurement does not change that policy.

## 3. Retained failure and fixture correction

The initial4s/7s fixture deadlines could expire during cold Paper arrival even though the existing native transfer budget is10s. The fresh narrow red `paper-transfer-3bc8e242-05e6-4d3f-8162-dfd191dcc5f8` reproduced `Missing transfer condition: Paper ready and committed native result`:source deadline12:52:09.336360Z,physical close12:52:09.470679Z,then TRANSFER_COMMIT_UNCONFIRMED. There was no keepalive mismatch in that reproduction. It was testing an in-flight reduction rather than an established-online expiry.

Only the fixture's original source lifetimes were changed to12s/15s,with first-source/outage waits derived from those original deadlines. Native/service timeouts,provider artifacts,immutable history and physical assertions were preserved. The narrow scenario passed,then the full six-mode matrix passed. The older `paper-transfer-9119dda5-be7e-47e8-906d-4fd49b52ec40` also logged an unmatched keepalive;this correction does not claim to fix that independent Paper handoff compatibility observation. Final natural-expiry and transfer runs require no Paper keepalive mismatch.

## 4. Verification and evidence

- Fresh natural expiry:6 modes/89 checks,one JUnit;fresh shared transfer regression:18 modes/184 checks,one JUnit. Both zero failures/errors/skips.
- Retained ordinary suite:681,including the three natural-expiry PG regressions for last-source-only execution,required-command failure rollback and multi-tick backlog. Retained selected BFF/scheduler suite:108 =104 EntryBff+2 override-policy+2 scheduler cases. `build` and the same selected runtime test invocation were verified UP-TO-DATE in this follow-up,not reported as fresh681/108 executions.
- Main plugin product classes/artifacts were unchanged in this follow-up;H's100 JVM tests are prior evidence. No frontend product code changed. Existing confirmation/native-login/crash-recovery results remain prior dated evidence.
- Natural report:the stage’s isolated verification record (historical, not distributed with the repository).
- Transfer regression:the stage’s isolated verification record (historical, not distributed with the repository).
- Source/XML/artifact/secret check capture:`back-end/laslog-server/build/gateway-evidence/w09-i-natural-expiry-1793365909320462900/evidence.json`,generated by `tools/gateway/verify_natural_expiry.py`.
- Existing Testcontainers/Hikari shutdown warnings remain recorded;final JUnit verdicts are green. The frozen P SHA23f613db... and original Limbo013034d remain unchanged.

From backend Java21/Docker with prepared current plugin/generated frontend/Paper inputs and external Java25/Node/reviewed SDK:

```powershell
.\gradlew.bat verifyGatewayNaturalExpiry verifyGatewayTransferNativeFlow --offline --no-daemon --console=plain -PlaslogNativeJavaHome=<jdk25> -PlaslogBrowserNode=<compatible-node.exe> -PlasSsoArtifactRepository=<reviewed-sdk-maven>
# From LASLOG/after both successful tasks:
python tools/gateway/verify_natural_expiry.py
```

`-PlaslogNaturalExpiryMode=entitlement-expiry` selects the narrow reproduction. The final acceptance uses all six modes. This local result closes the tested scheduled-online-expiry seam;production bootstrap/provider support,broader real-account/client compatibility,full active SSO freshness and independently verified restore latestness remain separate. `supportedProductionCommitReady` stays false.
