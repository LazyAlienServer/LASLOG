# Current implementation status and remaining backlog

- Snapshot: 2026-11-04, after the local clock-fault runtime recovery and the subsequent design discussion.
- [中文](zh-CN/project-status-and-backlog.md) · [Parallel task book](session-delivery-plan.md).
- Scope: active LASLOG backend/frontend and LASVCPlugin. LASSSO is a separately owned dependency; this is not a fresh audit or release certification of that repository. Archived applications are reference material, not current feature implementations.
- This inventory/task allocation implements no features and starts no implementation sessions. Subsequent repository-baseline verification is recorded separately in section5;it does not deploy changes or alter the operator environment.

## 1. How to read completion

**Implemented locally** means the stated slice has actual code and retained local verification, not that its entire domain is production-ready. **Partial** means a narrower backend/UI/runtime slice exists. **Not implemented** means design documents or infrastructure placeholders do not yet provide the feature. **Acceptance pending** means implementation evidence cannot replace the specified real-user/deployment check.

Current source checks: main backend packages are `api/authorization/config/gateway/identity/persistence/platform/server`;ssoRuntime has authorization/gateway/identity/platform/server controllers. There are no active project/work/announcement/poll packages or corresponding pages. Flyway source is V1–V45. `CapabilityCatalog.VERSION` is `w09-a1`,47 definitions;owner availability and operation checks remain independent of catalog presence. Full website packaging still requires `lasSsoBffRuntime=true` and uses the BFF classifier. Frontend gateway utilities implement registration/inventory/binding,not rotate/revoke. `/me/security` displays the current browser/password/logout surface,not a complete session inventory.

Do not add together historical test totals or infer a completion percentage from controller/test counts. Older W-batch tables retain their slice-time progress and sometimes superseded Join Pass/manual-mapping terminology;current ADRs/contracts and this snapshot define the starting point.

Repository baseline policy after the user's cleanup request:version active source/tests/docs/build inputs;exclude private runtime material,generated output and local legacy snapshots. The184 former tracked application files match their retained local archive copies;original tracked source remains in Git history (`df6e4de`). Once current implementation is committed and both trees are clean,reviewed commit-based worktrees are valid;otherwise the task book's complete dirty-source handoff rule still applies. SDK/native reference binaries and operator secrets require separate provisioning,not blanket copying of ignored directories.

## 2. Implemented slices and their remaining boundaries

| Area | Actual delivery | Status / remaining boundary | Main evidence / next owner |
| --- | --- | --- | --- |
| Engineering foundation | Java21/Boot4.1.1/PG/Flyway/plain MyBatis;API/error/requestId/ETag/version helpers;isolated archives | Implemented locally;complete signed-cursor/general discovery/OpenAPI coverage still consumer-led work | `common-api-contract.md`, `persistence-contract.md`;L/D |
| SSO browser integration | Confidential BFF Code/PKCE/identity validation,own secure Cookie,CSRF/exact Origin,safe returns,logout entry | Implemented locally;real user reported login and bootstrap use,full two-browser/password/logout/back-channel acceptance still separate | W04 contracts;I/R |
| Session/security custody | Encrypted session-owned clients,refresh intent/CAS,uncertain-result handling,sid/replay barriers,known-token revocation jobs,process generation | Implemented locally under the accepted known-token baseline;own all-session management UI/API and some operations tooling missing | W02/W04 contracts;M/N |
| Recent password | Signed `auth_time`,initiating-browser/login correlation,15min evidence,one-use finite transactions,no refresh extension | Implemented locally;complete real-user boundary matrix remains;clock mechanism needs E | `w04-password-evidence-contract.md`;E/I |
| SSO account-state integration | Seven-field query,epoch/version ordering,denial fences,current checks,bounded active/inactive reconciliation,registered-game source discovery | Implemented locally;full actual SSO capacity/active-game physical timing/restore acceptance not complete | W06 contracts;R/N |
| Platform entry/governance | Member/basic/scoped visitor invitations,atomic redemption,membership/admin/suspension/demotion,last-usable-admin protection | Implemented locally;future domains must register their own complete lifecycle effects | W05 contracts;F/H/J/K |
| Bootstrap/recovery | Non-Web host tool,host issue/browser bind/exact host confirm/browser activate,Windows/Linux audit boundaries | Implemented locally;user completed first-admin bootstrap;target-host production recovery/retention drill remains | `w05-host-recovery-contract.md`;N/I |
| Personal profile | Own display name/bio,versioned explicit edits,escaped presentation | Implemented locally;not a general public profile/SSO account editor | `w05-profile-contract.md` |
| Notifications/audit | In-app inbox/outbox,read marker,preferences,30/7/1-day support reminders,required business audits,bounded metadata CSV export | Implemented locally for current consumers;general investigation/history discovery and new-domain events missing | W05/W07 retention/reminder contracts;L/F–K |
| Authorization | Current platform/server paths,visitor owners,47-key release catalog,own/admin explanations | Implemented for current consumers;project/content/session keys and resource owners need actual domain integration | `CapabilityCatalog`,permission matrix;I/all domain owners |
| Managed servers | Configuration/rules/links,intake,fixed scoped administrators,current rule acknowledgements | Implemented locally with frontend;human scenario coverage still I | W07-A/B contracts |
| Whitelist applications | Initial/renewal submit/review/withdraw,immutable outcomes,rule consent,cooldowns/waivers | Implemented locally;not identical to current gameplay eligibility | W07-C/D/F/G contracts |
| Whitelist support | Independent approval/direct/member-invite sources,grant/end/surrender/extension,derived union,visitor qualification/expiry | Implemented locally;ending one source need not end union;actual owner execution separately reported | W07-E/I/K/L/M and W09 contracts |
| Bans/appeals | Scoped bans,own appeals,current denial,self-conflict rules,lift/accept password gates,expiry/history | Implemented locally;real moderator/holder game scenarios pending | `w07-ban-appeal-contract.md`;I |
| Server lifecycle/deletion | Archive/restore,30-day governed deletion/hold/cancel,independent suppression DB,root purge/startup replay | Implemented locally;whole-instance/latest-ledger/production restore remains | W07-J/N contracts;N |
| Retention | Current-domain90-day/two-year cleanup,dependency pins,irreversible text erasure,minimal immutable evidence | Implemented for current domains;future content/blob/ballot retention absent | W07-O/P contracts;F–K/N |
| Gateway service identity | Independent single active credential,current machine identity,create/rotate/revoke/version/audit backend APIs | Backend implemented;registration UI exists,rotation/revocation UI missing | W09-A,GatewayManagementController;A |
| Endpoint discovery/binding | Stable gateway+exactVCname inventory/CAS,explicit business binding,derived scope,version-bound admission | Implemented backend/plugin/UI;no automatic business-server creation or manual target UUID mapping | V45/ADR-0038/endpoint contract |
| Minecraft identity flow | Real attempts/native facts/server connection IDs,official profile routing,mode-specific browser binding/confirmation | Implemented for the verified path;own account/link overview,unlink and legacy admin workflow not complete | W09-B/C,ADR-0034;M/C |
| Admission/execution | Direct current-target admission,ordered transfer/non-reuse,owner floors,durable reduction commands,pending/status/physical receipts | Implemented locally;full human connection management and supported-release acceptance missing | W09-D/F/G;B/C/R |
| Plugin entry | Normal plugin configuration/startup/shutdown,nonblocking coordinator,LASLOG HTTP,inventory,current target checks | Implemented for exact native-P/Limbo/protocol758;stock/modern combinations unsupported | W09-J and endpoint contract;C/P |
| Closure/outage/expiry | Observed-close local journal/recovery,independent closure ledger,last-source natural expiry;outage preserves established gameplay/refuses new entry | Locally verified;uncaptured close stays unknown/pending;no power-loss or full-restore proof | W09-H/I,ADR-0037;N/R |
| Website layout | Nuxt static SPA,personal/participant/management spaces,existing actual business panels,mobile/keyboard/error/pending states | Implemented for delivered consumers;no content/module demo is a substitute for missing domains | `workspace-ui-contract.md`;A/B/F–M |
| Persistent local environment | Real SSO registration,initialized administrator,credential-connected proxy,two Paper targets,endpoint discovery and synthetic waiting/link/end smoke | Prepared and runtime recovered;real-user browser binding/whitelist/usable gameplay acceptance still pending | `local-vc-management-test.md`;I |

## 3. Explicitly unfinished work

| Backlog | State | Concrete output needed | Task |
| --- | --- | --- | --- |
| Gateway rotate/revoke website | Backend-only slice | Current detail/version,first-only replacement secret,explicit confirmation/retry,terminal revocation/pending UI | A |
| Human Minecraft connections | Machine APIs only | Own/scoped authorized bounded list/detail/disconnect with exact physical-execution status | B |
| Keepalive/provider/client compatibility | Known unresolved failure/narrow support | Cold/handoff red-capable diagnosis,repair proof;separately supported native/provenance/client matrix | C1/C2 |
| First-premium-failure offline retry window | Existing window read/browser-success clear,not a complete failure-to-window writer | Freeze R02/R03 failure/retrigger rules,then authoritative5min window creation and cross-gateway/late-event tests | Q1/Q2 |
| Default complete application artifact | Staged opt-in distribution | Normal complete backend artifact/run instructions,host/probe/test isolation,external pinned SDK | D |
| Time anomaly handling | Current1s process latch;runtime restart recovered only | Shared time-health/invalidation/recovery contract and first implementation;automatic policy remains second stage | E1/E2 |
| Project governance/visibility | Design only | Current membership/invites,owners/consensus,roles/delegation,visibility/intervention/lifecycle/full pages | F |
| Restricted content/attachments | Design only | Allowlisted Markdown,private file staging/validation/reference/download/orphan recovery;concrete consumer contract | G with H |
| Works | Design only | Personal/project ownership,publication/revisions,attribution consent,visitor gate,7-day/root deletion | H |
| Announcements | Design only | Platform/server/project audience/revisions,pins/priority/ack,withdrawal/history/retention/pages | J |
| Polls | Design only | Frozen contract,current eligibility/ballots,privacy/results/quorum/closure/cancel/archive/retention/pages | K |
| Known-principal discovery/paging | Narrow explicit-ID/recent bounded views | Authorized local-LASLOG selection;concrete signed-cursor consumer with filtered totals/errors | L1 |
| Restricted investigation/history | Export is not investigation | Justified current authority/password/audit/field disclosure,retention-aware bounded access | L2 |
| Own browser sessions/Minecraft identities | Current browser/password/challenge surface only | Own LASLOG sessions/end semantics;linked identity/account-state display;separate policy gate for unlink | M1/M2 |
| Recovery/operations | Current-domain/process tests only | Complete-domain DB/blob/suppression restore/latestness,health/alerts/runbooks/config/capacity/release evidence | N |
| Paper waiting/AUTO | Limbo path only | Restricted waiting adapter,selection/error behavior,all-target/no-bypass/client tests | P |
| Active-game SSO freshness/end-to-end | Query/commands individually implemented | Full bounded query-to-native effect/capacity/outage/recovery proof using registered connections | R plus I |
| Real-user acceptance/release | Partial local interaction | Manual acceptance matrix,actual supported components,TLS/keys/backups/RPO-RTO and explicit release decision | I/N |

Own-browser sessions and human Minecraft connections are separate slices of the designed `session.self.manage` capability. Neither current `/me/security` nor a future B-only Minecraft panel completes both. Gateway APIs named in requirements do not grant human management authority by themselves. Main GatewayLoginService/GatewayLoginMapper consume existing retry windows;MinecraftBindingMapper establishes confirmed name routes and clears windows. No automatic failure-to-window writer was found in the inspected main implementation;recording native failure is not that feature.

## 4. Time anomaly discussion: accepted direction versus unimplemented policy

The user accepted a two-stage direction: first shared failure state/security readiness,precise invalidation and controlled manual recovery while initially retaining the detection threshold;only later consider bounded trusted-forward automatic recovery. Desired recovery never extends/revives old password evidence,challenges,admission or in-flight old proofs.

None of that mechanism has been implemented. Current source still has separate startup-origin1s latches in GatewayLoginClock,PasswordEvidenceCustody and SsoReconciliationService;SSO observations also have their own request-timing checks. The18:02–18:03 orderly restart recovered the observed runtime fault without changing those rules. Exact automatic thresholds,trust evidence,scope of a local time generation,write barriers and recovery authority require E's explicit contract/ADR review. Do not change LASSSO or erase durable high-watermarks as a shortcut.

## 5. Evidence retained at this snapshot

| Evidence | What it establishes | What it does not establish |
| --- | --- | --- |
| Endpoint delivery2026-11-03:686 ordinary backend/107 selected EntryBff/109 plugin/166 frontend unit/171 browser,recorded zero failures/errors/skips | The dated local source slice and relevant regressions | Fresh full execution now,all SDK/BFF/host combinations or complete V1 |
| Configured native7 scenarios/104 named checks,one JUnit;capture `paper-transfer-4eb80620-aa67-4446-abb9-cc50d146096b` | Actual exact-P/Limbo/Paper target behavior including held/active endpoint unbind | 104 extra JUnit tests,stock/modern support or real-user identity |
| Earlier transfer18/184,closure4/38,natural expiry6/89 and confirmation6/68 matrices | Their own dated fixture scenarios | Additive new coverage of every current build or whole-instance restore |
| Local operator environment | Genuine administrator/gateway setup,automatic discovery and synthetic protocol758 waiting/challenge/end | Human confirmation,whitelist approval or usable real-player arrival |
| Clock recovery2026-11-04 | Graceful restart,retainedV45/admin/config,healthy anonymous entry and resumed SSO/gateway workers | Mechanism redesign,original authenticated request red-to-green or future clock stability |

Keep actual cold Paper/Via unmatched-keepalive and PaperVersionFetcher external-timeout failures. A later green run is not proof of their repair. Current historical flags remain `supportedProductionCommitReady=false`;no production release is claimed.

Active-source baseline cleanup verification2026-11-04: fresh ordinary backend686,SDK adapters105,full BFF175 and separate host-tool12 all have zero failures/errors/skips;plugin109 plus reference-artifact6 and frontend166unit/171browser pass,frontend lint/style/typecheck pass. Normal backend build completed;plugin build/native-provider packaging and fixed-input checks passed with unchanged compilation/package outputs UP-TO-DATE. The combined backend runner reached its10min tool deadline at the final host stage;after confirming no remaining worker,the standalone host run passed. Hikari/Testcontainers shutdown warnings were retained,not hidden. Static production frontend/native gameplay matrices and real-user acceptance were not newly rerun for repository cleanup. Runtime/keys/worlds/private archives remain in place;no time-mechanism or business behavior change is introduced by the baseline commit.

## 6. Pending decisions and deliberate exclusions

Implementation gates: remember-me duration/close-browser behavior;optional restart-preserved login;unlink risk/password/revocation semantics;legacy-route reset/change/request/conflict workflow;R02/R03 exact early failure/unknown/retrigger rules;provider-supported seams;automatic time-recovery policy;restore-latestness mechanism and production topology/capacity/RPO-RTO. Existing body/field/search/API details still need freezing with each domain's owner.

Accepted boundaries remain: no MFA V1 gate;recent-password evidence15min within initiating login;restart ends old local login;no Join Pass;explicit endpoint business binding;established-gameplay outage preservation;no extra independent plugin service/DB dependency. Historical lost-refresh-family compensation is deferred,not a release blocker.

Out of V1:2–10GB/large-object distribution beyond bounded attachments,mailbox service,draw-and-guess game,project-to-managed-game-server integration and legacy business-data migration. Archived credentials/permissions are not new defaults.

## 7. Recommended allocation

Use [the task book](session-delivery-plan.md): first **A/B/C/D/E plus coordinator I**,after full-source isolation. With only four implementation slots,prioritize E/A/D and start C;B freezes its API contract and follows E's time interface before shared integration. C1 and C2 stay with one provider owner or run sequentially;E1 and E2 are separate gates.

Next start F and L1 independently after shared contracts,then G/H together around the first file consumer;J/K follow the stable project/content interfaces. M,P,Q,R and N are explicit follow-up workstreams with their own gates. N can prepare recovery/runbooks early,while final restore/release waits for all included domains. Do not open every role on one shared build tree or treat this inventory as authorization to run their implementations.
