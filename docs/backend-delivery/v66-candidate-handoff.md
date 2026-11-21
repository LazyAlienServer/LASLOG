# V66 partial unified candidate handoff — D12/D16/D18

2026-11-20. This is one reviewable **partial candidate**, not final acceptance/readiness/JAR release. Production schema V66/catalog t17-legacy-a1; fixed JDK21/SDK0.1.0-dev.20261007.1. No Git-clean claim, deployment/account authorization or new runtime work. Existing [entrypoint](README.md) remains the detailed scope index; this record closes source availability and joins reusable evidence/ownership, not a new total plan.

## Source → ordered overlay → exact expected bytes

Approved commit `fb5b2e1aa619ba3cd53c83be8ccd430440d617ac` alone lacks delivered dirty source. D01 source manifest (local evidence, not in this checkout) records1199allowlisted files, three tracked deletions and excluded inputs; source availability gap is now closed by exact baseline ZIP (local evidence, not in this checkout), receipt (local evidence, not in this checkout):8881264bytes/SHA256 `d3627bbbeb8c95eaa84ea8fcdc358c5d0c087d3f5bc6ff0dfaa817e64b4392bc`,1200members reopened byte/hash-verified. Every source byte came only from original captured isolated source matching D01 hash/length; no blind current-tree overlay/private/generated/input copy. Frontend inside original1199manifest remains source preservation only, no frontend delivery/gate.

Replay into an empty owned destination (or verify approved baseline then exact D01 replacement/deletions), then apply these **production members only, in order**, checking each archive's recorded existing/absent per-file baseline precondition; stop rather than overwrite unknown edits:

| Overlay | Existing receipt / expected archive SHA256 | Production replacements/additions |
|---|---|---|
| V63 self END | receipt (local evidence, not in this checkout), `5d318a399849029052b44cb3d539ea90e7d5f75c02bdd2334747cff1be362993` |6|
| V64 PREMIUM | receipt (local evidence, not in this checkout), `67e345f7dd61397a834d9bd1b52d2c0ecb84e7e2d8de972d61a8ca2b9920fc69` |9|
| V65 legacy | receipt (local evidence, not in this checkout), `5e8abb78c78867132800200dfc46201c24ffd8a0ced614b1bc24faef7c2a047d` |13|
| V66 final minimal floor | receipt (local evidence, not in this checkout), `a1836bc7ae5f972b2e8f9aaf84d826326a2038f916d1871f0269ea6856d1d2e4` |4|

Actual byte reconstruction receipt (local evidence, not in this checkout): consumed these accepted receipts/manifest preconditions during normal replay, then527current production main/runtime/adapter/resource files matched final freeze (local evidence, not in this checkout) SHA+length; D01deleted paths stayed absent. New Temp destination removed with receipt. No rebuild/app/test/Git or separate re-audit of old ZIPs. This proves source bytes reconstruct, **not** a newly runnable JAR or reconstruction of all current business policy/docs. Current owning contract versions are linked/hash-pointed by increments; other owner docs remain in existing integration. Do not claim full-tree current documentation archive.

## Supported artifact/command → actual evidence

Fixed input evidence (local evidence, not in this checkout) records real Wrapper/locks/JDK/SDK identities. [Backend README current distribution](../../back-end/laslog-server/README.md#current-application-distribution--t06) owns tasks: application `laslog-server-0.1.0-SNAPSHOT.jar`, independent non-Web `-host-tool.jar`, `-core.jar` library only. Existing standard `build` and actual startup/Testcontainers/SDK/BFF/host gates remain mandatory at final-candidate stage; no new package fabricated. Capture launcher (local evidence, not in this checkout) records raw stdout+stderr/numeric exit; on Windows use actual repository Wrapper main via explicit Java argv as recorded, not the failed PowerShell/cmd pipeline. No launch authorized merely by this command documentation.


### Recipient command (source-only)

The historical `close-v66-source-chain.py` remains a one-time generator/proof, not the recipient tool. Copy replay-v66-source.py (local evidence, not in this checkout), portable input allowlist (local evidence, not in this checkout) and exactly its12 named existing inputs into one handoff directory: D01 ZIP/manifest/receipt, four V63–66 ZIP/receipt pairs, and final `retry-production-freeze-minimal.json`. No outer bundle/archive duplication, current workspace, Git, absolute receipt archive path or fixture/private state is required.

```text
python /path/to/handoff/replay-v66-source.py /path/to/handoff /existing/owned/parent/new-v66-source
```

Run from any cwd. Destination must not exist; canonical bundle filenames/hash/length, ZIP paths/member sets, per-file prior-overlay preconditions and final527production hashes are validated before publication. Traversal/absolute/link members refuse; failure removes owned staging/partial destination without touching any preexisting destination. Success keeps reconstructed source and its `V66-SOURCE-REPLAY-RECEIPT.json`; no build/app/optional stage. Recipient CLI smoke receipt (local evidence, not in this checkout) records a different-cwd run with **only explicit copied inputs**, exit0/527match/D01absent; a second invocation only exercised existing-destination refusal(exit1) with sentinel preserved. Temporary smoke tree removed. This is changed recipient surface verification, not a rerun of historical source generator or software tests.

Windows-safe member contract additionally rejects trailing dot/space aliases (including disguised parent components), reserved device names (including extensions), controls and filesystem metacharacters independent of OS/checksum trust. Focused path-guard receipt (local evidence, not in this checkout) records22unsafe classes rejected/3ordinary classes accepted after that guard change; the unchanged527-file replay was not rerun. The earlier recipient smoke applies to the core replay surface, this later receipt to the tightened path guard.

| Applicable identity | Actual evidence (reused, not rerun) | Limit |
|---|---|---|
| V62 packaged baseline | startup verdict (local evidence, not in this checkout), XML1/0failure/error/skip, real executable+bootRun; app/host hashes in result |LauncherEXIT1 reporting issue retained; final Gradle exit unobserved. Not V66 JAR.|
| V63 self END | D13 (local evidence, not in this checkout), upgrade/old restore (local evidence, not in this checkout) |Exact software/synthetic fact; no client physical proof.|
| V64 PREMIUM | D13 (local evidence, not in this checkout), upgrade/old restore (local evidence, not in this checkout) |53corrected checks include setup; firstred retained; direct retention not public multi-owner/full startup.|
| V65 legacy | D13 (local evidence, not in this checkout), upgrade/old restore (local evidence, not in this checkout) |First422fixture guard retained; no actual kick/transfer; known-old DB not latestness.|
| V66 writer/floor | V65 shortred (local evidence, not in this checkout), actual35checks (local evidence, not in this checkout), nonempty65→66/known-old restore (local evidence, not in this checkout) |Only final minimal history. Superseded compile unused; restart/secondinsert tails unexecuted.|

### D14 evidence already present, exact safe log lines

Fresh V66 application HTTP is **already observed**, not merely a prepared command: `execution/retry-public-first/application/app.log` L23 history absent, L25create history, L26 `<< Empty Schema >>`, L98V66, L99successfully applied66/nowv66, L104Tomcat57974, L105StartedContentChildRuntime; machine HTTP log (local evidence, not in this checkout) and35CHECK/Java0 then prove selected actual requests. This is direct current application classpath+fixture startup from empty business schema, not a V66 executable-JAR/bootRun startup gate or final D17. No private application.properties inspected for this reconciliation.

Separately, nonempty V45→V62 row preservation is baseline D14 (local evidence, not in this checkout); V63–66 incremental nonempty/old-dump evidence is listed above. Existing historical server-only ledger format1→server-roots→format2→content-roots→format3 preservation is reused by exact resource reconciliation (local evidence, not in this checkout) and `t10-t11-execution/final-status.md` L37: actual original UUID/head/prefix preserved, current scripts hash-identical. That is not a fresh production latestness or new full restore claim. V66 floor restore has no ledger and does not replace this independent evidence. Final package/hash/standard build gates remain unrun.

## T21/N1 actual carry disposition and owner

Approved manifests: T21 final-source (local evidence, not in this checkout), N1 final-manifest (local evidence, not in this checkout). N1 applicable nonoverlapping operations content **already adapted**, not pending wholesale copy: [paired operations](operations-runbook.md), [中文](operations-runbook.zh-CN.md), current ledger README and this release evidence index replace stale V49/missing-content placeholders. Production owner retains all-owner recovery contract; operations author supplies real deployment/latestness/on-call inputs separately. No second duplicate N1 runbook/index tree is needed.

T21 `session-r` EN/ZH source is retained immutable historical fixture evidence (V49), referenced by [carry map](t21-source-carry-map.md), not current policy. All manifested native/scenario/client/browser scripts are **not carried/executable in this backend rollout**: inseparable Java25/provider/plugin/Paper/Limbo/Via/browser/static/Gradle-test prerequisites and external authorization remain; copying scripts alone would be misleading, not self-contained reproduction. Old build.gradle/testJava/native-plugin/index/status files never overlay current candidate. There is no unperformed safe required source carry left in these manifests; disposition is cite/adapt existing docs or hold excluded executable lane for its owner, not invent runnable replacements. Existing original exact reproduction instructions/manifests stay in place; no repeat review/run.

## Task-ready disposition, not final readiness

- Production owner: V66 partial candidate bytes are reproducible with existing ordered overlays; D05 scoped-manager policy/current-target proof and D06exact protected conditional owner command/result remain unresolved. D07 has a known fixed-provider PreLogin event/exact-native-handle value seam; missing pieces are authenticated network payload/retention owner wiring and actual direct-socket versus trusted-proxy provenance responsibility. The public remote-address getter can contain proxy-protocol claimed source, not universally trustworthy physical player IP. See upstream-owner exact-source facts (local evidence, not in this checkout). Do not manufacture those missing contracts or call final backend complete.
- Delivery owner: D12 partial composition/source/evidence chain prepared; D16 paired operations applicable, final deployment inputs/gates not done; D18 source convenience/handoff prerequisites prepared, not final runnable package.
- Acceptance owner: reuse actual selected evidence above; no baseline/public rerun while waiting. Only future authorized real changes require their changed-consumer gate. D17 final standard build is not run/approved by this record.
- External owners: T04/T05/T18/T21/provider durable RESULT/restart/native/client, actual SSO/production/latestness still [D19](external-dependencies.md); no account/deployment action or scope waiver.
