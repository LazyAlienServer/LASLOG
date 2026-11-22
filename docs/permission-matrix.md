# LAS LOG V1 Permission Matrix

V67/catalog `t03-platform-a1` adds implemented `platform.minecraft_connection.manage`, nondelegable SYSTEM_ROLE/PLATFORM_ADMIN: bounded selected-gateway confirmed-history inspect and exact single global END, never bulk/admin binding/SSO control. Mutation/replay require same initiating-login15m password, explicit reason/confirmation/version/key/current role; GET does not. Owner availability follows actual onboarding+gateway+execution service. This is separate from gateway credentials and V63 own END; no scoped-manager whole-VC authority is added. [Contract](t03-platform-connection-end-contract.md).

V69/catalog `t03-scoped-source-a1`: V68 [`server.session.end`](t03-scoped-connection-end-contract.md) is nondelegable SCOPED_ASSIGNMENT/SERVER/SERVER_ADMIN. It is conditional on the same current native arrival in the managed server, with reason, confirmation, current version, key and initiating-login 15-minute password. Unknown/elsewhere/superseded is no action, with no global fallback. V69 [`platform.minecraft_source.investigate`](minecraft-network-source-contract.md) is nondelegable SYSTEM_ROLE/PLATFORM/PLATFORM_ADMIN: current recent password, reason, confirmation and mandatory audit are required for unexpired full source. `server.session.read` exposes only associated masked source.

V66 [retry-window writer](t19-t20-legacy-retry-window-contract.md) adds no human capability or password prompt. Existing current authenticated gateway exact-native RESULT intake remains the only seam; normal current time/process/attempt/name-head proof authorizes separate temporary routing state. Terminal safe END is not window/identity/physical authority. Unknown/CLOSED/old/UUID_HINT/established-route inputs never open; original facts/absolute deadlines cannot be replayed into fresh authority.

V65/catalog `t17-legacy-a1` adds implemented `minecraft.authentication_route.change`, SYSTEM_ROLE/PLATFORM_ADMIN, nondelegable/nonvisitor. It permits only current platform-admin legacy CLEAR/explicit SWITCH with reason/precise impact/confirmation/version/key/audit and initiating-login15m password for mutation/replay, never GET. No admin binding CRUD or SSO management is granted; existing self-only binding contracts remain. Owner availability follows the actual onboarding+gateway-login service, no external lookup under locks, conflicting current owners/unknown official lookup refuse. [Contract](t17-legacy-route-governance-contract.md).

T03 self-only (2026-11-19/V63) extends existing BASELINE/SELF `session.self.manage` to explicit ending of one stored own confirmed Minecraft connection, with no extra recent-password gate. Current login/SSO/epoch/profile, Origin/CSRF, inspected version, confirmation, idempotency, required audit and exact operation-command mapping remain mandatory. Do not casually add password gates: reserve reauthentication for genuinely high-risk operations without removing independently accepted unlink/investigation/governance requirements. No manager write route or historical-ALLOW authority is added; catalog unchanged. [Contract](t03-own-minecraft-connection-end-contract.md).

T09 source implementation (2026-11-05/unpublished local V50/catalog t09-a2) includes real authenticated project creation/current plaintext profiles alongside governance, inherited review and explicit intervention. The user approved required name1–64 Unicode codepoints and optional summary≤500, no other fields; the product decision gate is closed. Frontend profile integration is paused/partial for this backend API milestone, not whole-T09/browser/deployment acceptance. No future T10/T11 content/storage policy or project-server/game grant is implied; see [T09 contract](t09-project-governance-contract.md).

T01/T06 integration (2026-11-05): existing `platform.gateway.manage` remains the fixed nondelegable SYSTEM_ROLE/PLATFORM_ADMIN path. Current list/detail authority and mutation recent-password/CSRF/If-Match/key/reason/confirmation are unchanged; credential UI now consumes them with secret-first-only/terminal-revoke/pending semantics (174 reviewed unit +15 affected browser/static-HTTP, zero final failures/errors/skips). Default complete application packaging adds no permission: feature opt-ins and owning authorization remain required; host tooling contains no SDK/OAuth2/BFF. No catalog/schema change.

T07 (2026-11-05/V46) adds no capability or recovery/reset API. Shared clock faults make security readiness unavailable and reject proof-dependent current authorization; only controlled restart recovers. Known revocation/terminal/physical-capture work remains narrowly durable without new authority. Existing15-minute initiating-login password, CSRF/Origin and owner checks are unchanged. [Contract](session-e-time-authority-contract.md)/ADR0039.

T16 (2026-11-05/V47) publishes catalog `t16-a1`/49: BASELINE/SELF `session.self.manage` owns current-generation usable local-browser inventory/exact own END, and `minecraft.identity_link.self.manage` exposes only own ACTIVE-link/account READ here. No administrator impersonation, visitor grant/delegation, SSO/game termination, unlink or duration policy is added. Strict current SSO/login/epoch/platform checks, protected purpose-bound original-five-minute cursor, body management CAS/idempotency/required audit and exact target cookie/container effect remain owner-enforced. [Own security contract](session-m-own-security-contract.md).

T02/T14 (2026-11-05/V48/catalog `t02-t14-a1`/50): server.session.read is implemented SCOPED_ASSIGNMENT/SERVER/SERVER_ADMIN with existing platform inheritance/current effective server role, including archived retained history via actual ServerAuthority owner/explanation. Own reads use session.self.manage stored confirmed ownership. Selected-server principal discovery uses only existing ACTIVE-server GRANT purpose, not a new directory permission. SQL retention and retained-ALLOW association filter before paging; no T03 termination/online authority is implied. [Contract](session-b-minecraft-connections-contract.md).

T17/V49's OFFLINE release retains its current-owner/recent-password/save-handover contract and original wire/keys/history. V64 separately implements approved **PREMIUM-only** unlink under the same `minecraft.identity_link.self.manage`: inspected exact link generation, one confirmation and initiating-login900s password on POST/replay; status/detail/by-key reads do not require password. No OFFLINE save acknowledgement is accepted for PREMIUM. Exact attached owners alone are disconnected; pending same-UUID is not attributed. Independent operation/mapping/retention and stale pre-release attempt cutoff preserve later claimants. No capability/catalog release or administrator impersonation. Legacy administration remains unimplemented. [OFFLINE](t17-offline-identity-release-contract.md) / [PREMIUM](t17-premium-identity-release-contract.md).

T21 same-complete-facts replacement changes no capability/catalog/schema. Protected transaction eligibility checks complete stored SSO state, epoch/effects eligibility and original plus locked-current deadlines; identical query replacement is not a reusable ALLOW, and identical DENIED may still be consumed by existing internal safety owners. Actual human callers continue current SSO decision/login/platform/resource checks; different state, expired watermark or missing original proof cannot be authorized by an older capture. [SSO transaction contract](w06-sso-security-fence-contract.md).



## Decision Model

2026-11-03 [gateway endpoints](gateway-endpoints-contract.md)/ADR-0038,V45 adds no capability (`w09-a1`/47). A gateway may discover only its own Velocity targets;discovery cannot bind business identity. Existing `platform.gateway.manage` is required to read private endpoint metadata and bind/unbind with initiating-login password/reason/confirmation/endpoint version. Scope derives from bindings;server managers have no gateway-binding authority. Target names are resolved by the backend,not accepted as reusable player authority. Changed endpoints queue existing pending execution without a fabricated physical ACK.

[Workspace UI](workspace-ui-contract.md),2026-11-01,V44: personal/participant/management routes add no capabilities (`w09-a1`/47). Session/entry navigation is display only; all owning backend checks remain. Scoped managers use `/manage/servers`,platform areas require current administrator state,participant tiles are not whitelist grants. Gateway list/execution UI is read-only. Fixed password-return pages neither carry commands nor establish authority; V44 changes only their persistence constraint.

[W09-J](w09-configured-plugin-entry-contract.md) changes plugin wiring only,V43/47 unchanged. Config mappings and `/laslog` player actions are requests,not grants. Auto-entry after backend confirmation still requires current admission;unknown config/provider/provenance fails closed. Exact P provider uses the same gateway Bearer/owner commands and mandatory close journal,no new external service or human capability.

[W09-I](w09-natural-expiry-contract.md) keepsV43/47 capabilities. Natural expiry is SYSTEM-owned existing domain work,no new human execute-now or plugin privilege. Remaining independent support preserves gameplay;last-source loss queues the existing exact-owner command. Tick/source DB state alone cannot report physical enforcement. Independent scheduling overrides and6/89 actual-online checks preserve ADR-0037's unbounded outage pending policy.

[W09-H](w09-native-closure-recovery-contract.md)/ADR-0037 retains47 capabilities atV43. Physical-close lookup requires current gateway Bearer/exact handle owner,not withdrawn target scope;UNKNOWN does not disclose another gateway's evidence. Journal replay recovers only observed historical closure,no human principal/game admission/reauth evidence. LASLOG outage preserves established gameplay but refuses current-authority-dependent new entry/transfers;pending restriction is never labelled enforced and no finite physical-enforcement outage SLA is promised.

[W09-G](w09-game-reduction-reporting-contract.md) keeps47 capabilities atV42. Execution inspection reuses ban management/exact holder,server inspect,platform-access admin,visitor manager/exact holder and gateway manager authority. Status endpoints are current-caller guarded aggregates,no raw connections or reusable grant. Subject aggregate covers internal link/SSO invalidation without adding unlink/SSO mutation authority. Source operations202/pending and18/184 native active closure verified;revoked gateway key remains401 and its unresolved execution stays pending.

[W09-F](w09-gateway-execution-command-contract.md)/ADR-0036 adds no capability/catalogue change (`w09-a1`/47,V41). Current gateway proof and exact connection/native ownership govern poll/read/ACK,without requiring a withdrawn target scope. Human execution status reuses current entitlement-manager or exact-holder authority;it grants no admission. Entitlement endings distinguish202/pending from applied receipts without changing detail ETags.10/96 native tests enforce the delivered-owner delayed-ALLOW/active-close seam;undelivered/full production coverage stays pending.

[W09-E](w09-positive-paper-transfer-contract.md) adds real Paper arrival but no capability. Native owner/target/permit checks do not enforce a remote reduction not yet delivered to the owner. Its8/73 matrix deliberately reproduces R11 and is production-commit-not-ready. Plugin83 passes;V40/catalogue47 unchanged. Persistent barrier/physical ACK remains required by ADR-0006 before reporting enforced gameplay reduction.

[W09-D](w09-direct-minecraft-admission-contract.md)/ADR-0035:confirmed gateway-owned connections directly request current target admission,no Join Pass issuance capability. V40 adds ordered decisions/non-reuse keys but catalogue stays47. Every ALLOW/replay checks current SSO/link/branch/scope/server/ban/support;identity confirmation is not server qualification. Ordinary658/selected BFF93/plugin80/browser-native6/68 pass;physical positive commit/revocation remains gated.

W09-C integration (2026-10-28): [real confirmation loop](w09-minecraft-browser-confirmation-contract.md#4-real-native--browser--confirmed-state-loop--2026-10-28) verifies machine challenge delivery, current-browser owner confirmation and subsequent machine reads with the actual native/Limbo/static page/BFF/PG. First delivery/retry/replacement,wrong owner,expiry/close/reconnect and same-tab link changes do not grant or transfer authority. Catalogue remains `w09-a1`/47; confirmation grants neither offline session/pass nor target admission. Six scenarios/64 named checks,plugin78 andfrontend157unit/5 browser pass; test SSO identity is explicitly synthetic.

W09-C local confirmation follow-up: [contract](w09-minecraft-browser-confirmation-contract.md), V39, catalogue unchanged at `w09-a1`/47. A trusted native PREMIUM result may confirm only its existing current linked principal under SSO/platform/branch checks; it grants no target access. OFFLINE still requires its current owner for every new connection, and a missing legacy route requires browser owner confirmation. Confirmed reads and registration replays retain current SSO/link/route checks. Full ordinary636 and selected BFF93 pass; B's pending-only scope below is historical.

W09-B (2026-10-27): [real attempt/connection persistence](w09-login-attempt-connection-contract.md),V38,still`w09-a1`/47. Authenticated gateways may create only their own attempts/native facts/pending connections and end those exact handles/records;current machine identity is rechecked before replay/commit. Stored native success is not human binding or server qualification;registration remains BIND_IDENTITY/AWAITING_CONFIRMATION and no pass/session/admission ALLOW exists.883 backend/native plus74 plugin tests and10 realbackend/native modes pass. No new human capability,route-write policy or token permission is added.

Current W09-A (2026-10-27): [gateway service credentials](w09-gateway-service-credentials-contract.md)/[ADR-0033](adr/0033-use-laslog-managed-single-gateway-credentials.md), **V37 / `w09-a1` /47 definitions**. `platform.gateway.manage` is nondelegable SYSTEM_ROLE/PLATFORM_ADMIN governance;list/detail require current authority,issuance/rotation/revocation/scope changes additionally use initiating-login recent password/reason/confirmation/version/idempotency. Each gateway has one independent random service credential;replacement immediately invalidates the old key,service calls recheck current scope/generation in their owning transaction,and browser cookies grant no service identity.860 JVM/SDK/BFF/host cases pass with no skips;154 frontend unit/5 affected browser cases pass. This delivers service identity/management,not player login/binding/admission or production takeover. W08 and W07 paragraphs below are dated history.

[W08-O §20](w08-gateway-evidence.md#20-w08-o--main-source-new-login-coordination-core) consumes server-authoritative identity/session/target facts. Local phase/permit is not a human/service capability or remote grant;game input cannot supply browser confirmation. No catalogue/token authority change:V36/`w07-p1`/46;real service/native/waiting integration remains gated.

[W08-P §21](w08-gateway-evidence.md#21-w08-p--real-native-event-and-limbo-wiring-of-the-new-coordinator) tests isolated actual-native/Limbo wiring with in-process backend ports (15/210,TCP0). Fixture state/read/IDs and terminal local receipts confer no human/service capability,real ownership or target grant;authenticated service/browser and native positive-commit acceptance remain pending. V36/`w07-p1`/46 unchanged.

[W08-N §19](w08-gateway-evidence.md#19-w08-n--recent-observation-leases-and-producer-generation-fencing) recent observation/generation selection is not a human/service privilege or gameplay permit. Neither recent sample nor expiry proves physical liveness/closure;fixture producer replacement supplies no authority to displace or kick established players. No capability/catalogue change;V36/`w07-p1`/46 and product/service gates remain.

[W08-M §18](w08-gateway-evidence.md#18-w08-m--client-journal-forced-proxy-crash-and-historical-recovery) journal recovery observes/submits exact historical fixture operations only. A file lock,fingerprint,forced frame,old receipt or repaired tail is not a service/human grant,live connection,binding or gameplay admission. Explicit fixture resubmit/repair is not an administrative capability;catalogue remains V36/`w07-p1`/46.

[W08-L §17](w08-gateway-evidence.md#17-w08-l--http-fact-bridge-commit-ambiguity-and-read-only-reconciliation) collector receipt/history/current fixture authorization test no human/business capability. Observation-stream IDs are not registered LASLOG connections;historical commit/GET cannot revive native authority or grant a window,binding or target. Production service scope/authentication remains R10; catalogue stays V36/`w07-p1`/46.

[W08-K §16](w08-gateway-evidence.md#16-w08-k--required-local-consumer-receipts-and-shared-login-barrier) provides declared local receipt/registration ordering only. A configured plugin ID is not a human/service principal; a matching receipt is not durable/remote acceptance,browser binding or target authorization. No new capability or identity-token permission is added; catalogue stays V36/`w07-p1`/46 and R02/R03 remain explicit.

[W08-J §15](w08-gateway-evidence.md#15-w08-j--stop-rejected-native-tracking-before-prelogin) repairs tested native refusal-before-PreLogin, not identity binding/service registration/consumer acknowledgement or gameplay authority. A PENDING/OBSERVER_UNAVAILABLE close opens no retry window. No permission/catalogue change; V36/`w07-p1`/46 and R02/R03 remain separate.

[W08-I §14](w08-gateway-evidence.md#14-w08-i--observer-exceptions-late-effects-and-native-registry-capacity) proves that normal event-future completion may follow observer exceptions and PreLogin may follow rejected native tracking. Neither is successful consumer acknowledgement/native admission or a human/service/binding/window/gameplay grant. No capability/catalogue change; V36/`w07-p1`/46 and separate R02/R03 gates remain.

[W08-H §13](w08-gateway-evidence.md#13-w08-h--review-bundle-clean-reconstruction-and-incompatible-input-refusal) accepts only experimental package reconstruction/input compatibility. Externally anchored hashes, exact rebuilt artifacts, public signatures and incompatible-input refusal grant no human/service/binding/window/gameplay capability. It adds no permission; V36/`w07-p1`/46 and separate R02/R03/provider/service gates remain.

[W08-G §12](w08-gateway-evidence.md#12-w08-g--complete-java-source-build-and-strict-response-experiments) adds experimental native response/secure-profile validation on a complete Java-source build. Structural validity, source-build reproducibility, synthetic session success or local handler completion grants no LASLOG human/service/binding/window/gameplay capability. No new permission or production provider activation; catalogue remains V36/`w07-p1`/46.

[W08-F §11](w08-gateway-evidence.md#11-w08-f--bounded-local-delivery-and-native-registration-integrity) enforces experimental native registration integrity and local delivery-health refusal. Neither local handler completion nor a native registration success grants human/service/binding/window/gameplay authority. The positive control's target is independently refused and TCP count is zero; timeout/overflow facts remain unconfirmed/lost, not authorization. Catalogue stays V36/`w07-p1`/46.

[W08-E §10](w08-gateway-evidence.md#10-w08-e--experimental-native-observation-source-overlay) experimentally observes a native handle/result in a modified proxy. An opaque handle, synthetic `SESSION_VERIFIED`, offline-established snapshot or close notification grants no human/service/binding/window/target capability. Supported delivery and identity-integrity enforcement remain absent; catalogue stays V36/`w07-p1`/46.

[W08-D §9](w08-gateway-evidence.md#9-w08-d--early-outcome-differential-and-provider-comparison) adds diagnostic cause comparisons, not a capability or retry-window permission. Fixture status, crypto rejection, repeated HTTP requests and unknown closure confer no identity/binding/target authority. The proposed native hook is not an issued service credential or accepted provider. Catalogue remains V36/`w07-p1`/46.

[W08-C §8](w08-gateway-evidence.md#8-w08-c--conditional-public-profile-to-player-identity-bridge) records only local reference-identity correlation. Linked attempt/profile/Player objects confer no identity proof, SSO/human authority, LASLOG-issued connection, retry-window authority or target admission. Unknown or expired correlation must not be guessed from equal name/UUID. Catalogue remains V36/`w07-p1`/46; provider/service gates remain open.

[W08-B2](w08-gateway-evidence.md) uses synthetic offline identities and a separately packaged fixed-refusal gate. Modern forwarding, Paper JoinGame or DeluxeHub's original ConnectOther action grants no LASLOG authority. Target refusal/retained waiting proves a scoped execution path, not a service credential or production admission. Catalogue remains V36/`w07-p1`/46.

[W08-B1](w08-gateway-evidence.md) adds no permission/catalogue revision. Limbo world entry/presentation/release, protocol login-success and Rememberme's last-server preference are not business authentication or admission. Even a restored initial target must pass the future coordinator's waiting classification/current target authorization. V36/`w07-p1`/46 remains; synthetic fixtures grant no human authority.

[W08-A gateway observations](w08-gateway-evidence.md) add no capability, service authority or gameplay ALLOW. Synthetic HTTP/profile evidence, waiting/progress observations and local attempt IDs are never identity proof, LASLOG-issued connection IDs or admission. Catalogue remains V36/`w07-p1`/46; gateway service scopes and provider integration remain owning D3 gates.

Current [W07-P](w07-business-text-retention-contract.md)/[ADR-0032](adr/0032-retain-ended-business-text-for-two-years.md): **V36/w07-p1/46 definitions**, no new human capability. Existing own/scoped/platform reading sees eligible expired text explicitly absent while retaining decision/source/actor metadata; current representation tags bind applicable commands without changing business authorization revisions. Only the fixed system cleanup lane may erase text; no manual early-delete/preservation, no export expansion.837 JVM/SDK/BFF/host zero failures/errors/skips and153unit+148browser pass. O and earlier snapshots below are historical; other content/live/production/complete W07 gates remain.

Current [W07-O](w07-retention-audit-export-contract.md)/[ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md): V35 / **`w07-o1` /46 definitions**, delivering existing specified `platform.audit.export` through SYSTEM_ROLE/PLATFORM_ADMIN. Current ordinary platform administrator/member/nonsuspended identity with exact SSO/login/epoch and initiating-login15min password, reason/confirmation/validated UTC range/filter may generate only retained ordinary metadata CSV,31days/1000rows/4MiB; no free-reason/credential/protected body export, no general investigation/read authority. Two-year immutable generation evidence commits before file bytes. Aggregate retention status grants no human cleanup/early-delete or manual-preservation ability.822 JVM/SDK/BFF/host zero failures/errors/skips and145unit+145browser pass. N and earlier evidence below is historical; other owner retention/full recovery/game remain open.

Current [W07-N](w07-server-deletion-contract.md)/[ADR-0030](adr/0030-separate-server-suppression-database-from-business-restores.md): V34 / **`w07-n1` /45 definitions**, adding `server.deletion.request/cancel/hold` SYSTEM_ROLE/SERVER_PLATFORM_ADMIN. Only current platform administrators govern exact archived roots/request versions/reason/confirmation; REQUEST/UNHOLD use initiating-login recent password, CANCEL/HOLD no extra password. Hold preserves the original30-day deadline. Governed execution has no human execute capability; independent append/purge/replay/tombstones never grant authority. Onboarding requires validated independent database configuration/replay; default probe-only/unconfigured domain exposes no deletion owner.798 JVM/SDK/BFF/host zero failures/errors/skips and141unit+141browser pass. M and earlier snapshots below are historical; whole-platform retention/production restore/game gates remain open.

Current [W07-M](w07-whitelist-reminders-contract.md)/[ADR-0029](adr/0029-remind-current-whitelist-support-union.md): V33 / **`w07-m1` /42 definitions**, adding `notification.self.preferences.update` BASELINE/SELF. Current entered/nonsuspended/nonterminal owner with SSO/login/epoch/platform gates may inspect and explicitly change only their global ordinary whitelist-reminder switch, exact preference If-Match/confirmation/required90d minimal audit, no extra password or administrator override. `notification.self.read` covers own preference reading and safe historical reminder metadata. Internal union/deadline/stage delivery grants no human or game authority; security/lifecycle notices never follow the switch.778 JVM/SDK/BFF/host zero failures/errors/skips and137unit+136browser pass; L and earlier release snapshots below are historical.

Current [W07-L](w07-member-invitation-entitlements-contract.md): V32 / **`w07-l1` /41 definitions**. `platform.invitation.manage` remains current ordinary platform-administrator authority; attached MEMBER_INVITATION signing additionally requires initiating-login recent password/reason/confirmation/inspected server revisions, never scoped delegation. Verified invitation entry/target/account consent permits only purpose-bound current-rule disclosure for offered usable servers; no ordinary server/content permission is granted by inspection. Atomic redemption creates independent MEMBER_INVITATION sources with sealed issuer and recipient consent attribution, even beside existing visitor sources. Pending applications/bans/archive/expiry/stale consent remain barriers; existing members consume nothing and completed receipts never re-promote/regrant.753 JVM/SDK/BFF/host and133unit+132browser pass; game/live and full W07 remain open. K and earlier evidence below is historical.

Current [W07-K](w07-multiple-entitlements-contract.md)/[ADR-0028](adr/0028-preserve-independent-whitelist-entitlement-sources.md): V31 / **`w07-k1` /41 definitions**. Existing grant/read/review/renewal keys now govern independent sources and their current support union. Direct grant can explicitly add a source without overwriting another, but cannot bypass a pending application/current eligibility/ban/version/reason/confirmation. Initial apply still requires no effective support; renewal selects an exact source ID/revision. Removal/surrender ends only that source and its attached renewal; remaining support may continue. Derived temporal projection is atomic/rebuildable, not a permission token; source deadlines and current membership/visitor support remain mandatory, with bans/archive/SSO/platform restrictions separate. Own support is private BASELINE relationship reading; known-target summary uses actual scoped management.735 JVM/SDK/BFF/host and129unit+128browser pass. Invitation-attached grants and physical game enforcement remain follow-ups. J and earlier evidence below is historical.

[W07-J](w07-server-archive-contract.md) is current: V30 / **`w07-j1` /41 definitions**, adding specified `server.lifecycle.archive/restore` SYSTEM_ROLE/SERVER_PLATFORM_ADMIN paths. Only current platform administrators with initiating-login recent password/reason/confirmation/server If-Match may transition state; scoped administrators retain configuration/lifecycle-history read and ban/lift/appeal governance while archived, never lifecycle authority. Archive closes all pending initial/renewal CLOSED/SERVER_ARCHIVED without new cooldown; restore remains PAUSED/nonreviving. Qualification/whitelist/configuration establishment cannot bypass archive; existing independent records/deadlines persist. Verified720 JVM/SDK/BFF/host and125unit+125browser; physical game ACK/deletion/suppression and full W07/M2 remain open. I and earlier release evidence below is historical.

[W07-I](w07-visitor-qualification-contract.md) supersedes the visitor-owner-pending boundary below: V29 / `w07-i1`, still39 definitions. Only platform-admin assignment/sealed invitation grants `server.access.qualify`; actual SERVER storage supports that key alone, while `server.content.read` remains unavailable. Application/renewal explanation may show MEMBERSHIP or VISITOR_ASSIGNMENT, never a reusable ALLOW. Commands pin immutable MEMBER/VISITOR origins, current independent support/ban/rules/versions and deadlines. Last support ends visitor entitlements and closes pending visitor applications without new cooldown; promotion preserves origin/dependency, demotion ends MEMBER records and closes pending work while preserving independent visitor grants and bans. Manual endings reconcile due support without inventing manual success/cooldown. Local698 JVM/SDK/BFF/host and120unit+120browser pass; physical game enforcement, content and full W07/M2 remain owning gates. H and earlier totals are historical.

[W07-H](w07-ban-appeal-contract.md) is the current **`w07-h1`/39-definition** locally verified release. `server.ban.manage` and `server.ban_appeal.review` use actual scoped/inherited SERVER_ADMIN; own `server.ban_appeal.submit` is BASELINE/SERVER_SELF. No self-create/lift/review even under platform inheritance. Create needs reason/confirmation/server version/key but no extra password; lift/ACCEPT requires initiating-login recent password, exact ban/appeal versions and current scope. Reject/withdraw same-ban7d, statement2000, first-terminal outcomes; independent ban preserves entitlements across membership changes. Ban creation SYSTEM-rejects exact pending initial/renewal; current bans block submit/approve/direct grant/extension and cannot be bypassed by cooldown waiver.673 backend/SDK/BFF/host and116unit+116browser pass. Explanations remain source-only; complete visitor/lifecycle/game enforcement remains owning work. G and earlier releases below are historical.

[W07-G](w07-renewal-contract.md) is the current **`w07-g1`/36-definition** locally verified release, adding `server.whitelist.renew` MEMBERSHIP/SERVER_APPLICATION. Own submit requires finite effective MEMBER source/exact30d window/current rules/OPEN/no pending/no same-server cooldown/server version/original entitlement revision; no extra password. Scoped/inherited review binds original current revision as well as application version:before expiry extend original ID, after natural expiry create a new approval record; immutable source/history remains. Removal/surrender atomically close pending renewal without new cooldown; demotion closes all.645 backend/SDK/BFF/host and108unit+108browser cases pass. Candidate is source only; bans/visitors/lifecycle/game remain owning gates. F and earlier releases below are historical.

[W07-F](w07-extension-cooldown-contract.md) is the current locally verified catalog **`w07-f1`/35 definitions**, adding `server.whitelist_entitlement.extend` (actual scoped/inherited SERVER_ADMIN, no additional password) and `server.whitelist_cooldown.end` (SYSTEM_ROLE/SERVER_PLATFORM_ADMIN only, initiating-login recent password). Extension is strict later expiry or explicit indefinite for a currently effective finite MEMBER record; no terminal revival/source rewriting. Cooldown ending requires server version/exact inspected source digest/reason/confirmation and waives only those source IDs, never future cooldowns or bans.620 backend/SDK/BFF/host and100unit+100browser cases pass; renewal application lifecycle/visitor/ban/game remain owning gates. E and earlier release totals below are historical.

[W07-E](w07-entitlement-governance-contract.md) historically delivered **`w07-e1`/33 definitions**. Grant/remove use actual fixed server scope or platform inheritance; `server.whitelist.surrender` is own BASELINE/SERVER_SELF, never administrative authority over another holder. Direct MEMBER grant requires reason/confirmation/server If-Match/key/current eligible target, no pending application or effective entitlement, and no additional password. Administrative removal requires initiating-login recent password/reason/confirmation/entitlement If-Match, preserves APPROVED/source history and adds7d reapplication cooldown. Own surrender requires warning/confirmation/entitlement version, adds no cooldown or password step-up and never erases prior cooldown. Candidate remains source-only; F above supplies extension/exact cooldown ending, while renewal/visitors/bans/game remain owning work.

[W07-D](w07-whitelist-review-contract.md) historically delivered **`w07-d1`/30 definitions**, adding `server.whitelist_application.review` through actual fixed server scope or platform inheritance, with current actor/target facts, note/confirmation/application If-Match and final deadlines. Ordinary review needs no additional recent password. Rejection and self-approval require a reason; first terminal wins and cannot be rewritten. Approval atomically creates an independent MEMBER entitlement, indefinite or future UTC expiry. Own results/history remain personal; effective entitlement blocks another initial application and rejection imposes7d cooldown. Unconditional `server-entitlements` owner ends member records on demotion; direct expiry and SYSTEM reconciliation remain separate. No reviewer role, visitor qualification, direct grant, ban or gameplay ALLOW was introduced by D; E above supplies direct grant/ending governance.

[W07-B](w07-rules-acceptance-contract.md) historically delivered `w07-b1`/25 definitions, adding `server.rules.self.accept` as BASELINE/SERVER_PARTICIPANT. It is own explicit acknowledgement only within current members or independently qualified visitors, not an administrative role, delegated grant or another person's consent. Local B delivers member preview/acceptance; SERVER visitor owner stays unavailable until full qualification/entitlement hooks. Rules are plain text: replacement requires current-version confirmation for future application/renewal/invitation entitlement workflows only and does not itself affect existing whitelist access. Current body ID/version/If-Match/confirmation/account/login/participant audience remain mandatory; no recent-password step-up for ordinary own acknowledgement.

[W07-C](w07-whitelist-application-contract.md) historically delivered **`w07-c1`/29 definitions**, adding `server.application_intake.manage`, `server.whitelist.apply`, `server.relationship.self.read` and `server.whitelist.withdraw` paths. Apply is a membership-source candidate only. C delivered member initial submit/own history/withdraw and actual intake OPEN/PAUSED, without reviewer/entitlement/ban/game grants. Apply requires current membership, OPEN server, exact accepted current rules, no pending row and no24h withdrawal cooldown; later D/E add effective-entitlement and7d rejection/removal barriers. Statement is≤2000 codepoints. Own reads/withdrawal require actual record ownership, with no administrator override. Demotion closes pending application history atomically with no cooldown; publishing new rule text affects future workflows only.

[W07-A](w07-server-management-contract.md) historically delivered **`w07-a1`/24 definitions** with actual `server.create`, `server.administrator.manage`, `server.profile.update`, `server.rules.manage` and `server.resources.manage` paths. Current eligible platform administrators inherit ordinary server management; A supplied effective member Server Administrators the three ordinary configuration keys for their exact server, without peer appointment. Later C–E add intake/review/entitlement governance. Create/role changes require initiating-login recent password; ordinary configuration editing does not additionally require it. Version/confirmation/current SSO-login/suspension/expiry/audit remain enforced. Registered `servers` demotion cleanup ends delivered roles atomically. Configuration alone supplies no visitor qualification/content/whitelist/game authority. The following W06-C paragraph records the prior release boundary.

[W06-C](w06-authorization-catalog-contract.md) supplies release-controlled `w06-c1` definitions and current-authority explanations.19 definitions cover actual self/platform sources, seven VISITOR paths and two unavailable membership definitions. Invitation/profile/notification/visitor-management source checks and visitor-key validation share the catalog. Explanations disclose only categories/verified revisions/recheck deadline; CANDIDATE is path-specific authority, not complete operation admission or reusable ALLOW. Own explanation uses BASELINE; other-known-principal explanation uses current ordinary admin `platform.authorization.explain` with minimal90d access audit and no private text/session/password evidence. Actual resource owners/member-owner-role-admin resource policies remain owning gates; inheritance and permission rules are unchanged.

- [W06-B](w06-sso-reconciliation-contract.md) adds internal deduplicated query execution for current browser/known-principal sources, not human authority. Current ordinary administrators may read aggregate reconciliation status only; visitors/members/recovery-only identities get no operational view, and subjects/credentials are not disclosed. Rates, leases, observations and task completion never grant a profile/role/resource/game operation. User-confirmed100 active/1000 known and24h inactive discovery govern the local acceptance target; live SSO/game enforcement and permanent domain deletion remain separate.

[W06-A](w06-sso-security-fence-contract.md) applies trusted SSO DENIED/epoch invalidation to all exact-subject/issuer local security state, including tokens/password/recovery, and prevents old initial callbacks from reviving it after restoration. Reversible restrictions preserve business relationships; only a new verified login may use restored eligibility. Query outage/conflict is not fabricated denial, no new role/key/grant is introduced, and metadata/worker completion supplies no game ALLOW or physical-disconnect ACK. Active/inactive scheduling, permanent domain deletion and game execution remain separate gates.

[W05-H](w05-scoped-invitation-contract.md) extends `platform.invitation.manage` with administrator-confirmed, recent initiating-login password issuance of immutable seven-key visitor snapshots. Explicit acceptance applies trusted source assignments atomically without pretending the visitor has `platform.visitor_access.manage`; it supplies no new role/key/member/admin grant. Historical repeats never renew assignments; link termination does not revoke committed grants. Owner scope/deadline checks and required audit/outbox writes are pinned through final work. Actual owners remain absent, so scoped issuance is unavailable; metadata supplies no resource/game ALLOW.

[W05-G](w05-visitor-assignment-contract.md) implements individual `platform.visitor_access.manage` records only from the seven-key catalog and exact resource-owned scopes. Ordinary current admin/password/reason/confirmation/revision govern mutations; content admission is independent and poll.vote additionally needs read. Time/owner/authority reductions apply before subsequent protected use; SYS expiry has no human principal. Actual domains are absent: catalog unavailable/mutations blocked, not arbitrary UUID grants. Full resource enforcement remains open; records alone grant no member/admin/whitelist/game authority.

[Profile](w05-profile-contract.md): `profile.self.read/update` remains the own-profile baseline for current onboarded visitors/members. The versioned own text, avatar and contact writes share a strong ETag; no proxy edits or authority change. Separately, a known-target presentation read allows eligible members display name, plain-text biography and avatar; a visitor receives only avatar availability/bytes for someone else. Anonymous, unentered, suspended, terminal or stale-login users have no profile read. QQ is not part of presentation or ordinary member metadata and may be explicitly disclosed only to the owner or under current `platform.membership.manage` with originating-login recent password, reason, confirmation and committed audit.

[W05-E](w05-access-governance-contract.md) implements `platform.membership.manage` removal and `platform.access_suspension.manage` for ordinary usable admins with original-login password/reason/confirmation/revision/impact. Suspend preserves stored relationships and denies subsequent protected use; restore lifts only restriction; demote preserves profile, revokes admin and applies registered cleanup atomically. Last-usable protected across both actions, missing/changed/remaining member responsibilities fail closed. Visitor grants/future scopes/game cleanup remain owning domains; no new key/direct-promotion source.

[W05-D](w05-notification-contract.md) supplies `notification.self.read` for an existing nonterminal/nonsuspended visitor/member with current SSO/login/epoch. List/read is recipient-only; GET never acknowledges, unknown/other ID404, unentered/recovery-only identity gets no inbox authority. Ordinary administrator aggregate backlog is part of existing platform administration and grants no other's inbox/content. Local dedup delivery commits independently of prior business facts; no new key/email/content privilege.

[W05-C](w05-administrator-governance-contract.md) locally implements `platform.administrator.manage`: current usable ordinary admin, recent original-login password, known member target, reason/confirmation/expected revision and transactional last-usable protection. Permanent minimal audit +two-year reason/outbox commit with immediate facts. Recovery/identity/display supply no appointment authority; suspension/demotion/scoped grants/notification delivery remain open.

[W05-A](w05-entry-invitation-contract.md) explicitly configures entry/basic invitations; `platform.invitation.manage` requires current member/nonsuspended/active administrator. Confirmed redemption grants visitor/member, no administrator/scoped grant. Reductions take the exclusive platform gate; full cleanup remains pending.

[W05-B](w05-host-recovery-contract.md) implements original-login/password-bound bootstrap/recovery via runtime Windows/Linux host adapters. OS receipt + LASLOG audit precede explicit activation; recovery cannot inherit ordinary authority/manage invitations. Only own audit/admin-state and establish-self/suspend-inaccessible/close after host confirmation; one formal grant ends recovery/max1h. Linux native tested; Windows/target-host/realSSO and ordinary governance remain open. No new permission key/Token grant.

[W04-B](w04-password-evidence-contract.md) supplies initiating-login password freshness only.900s grants no identity switch/eligibility/entry/role/capability. Owning command rechecks assurance/current authority/resource; frontend claims/callback auto-run cannot substitute. No permission key/grant change or MFA gate.

[W04-A](w04-bff-runtime-contract.md) opens only explicitly enabled authentication/own-session/CSRF/logout protocol routes. Identity or CSRF proof supplies no SSO eligibility, invitation, membership/role, action grant or recent-password evidence; business/gateway routes remain denied. Sid logout/global OP state do not imply all-game termination. W04-B/W05/W06 own the remaining gates; capability keys/grants unchanged.

[W03 Nuxt](w03-frontend-foundation-contract.md) supplies navigation/session display only. Middleware/authenticated snapshot/SDK `businessPermissions` grant no member/role/action authority; that map is discarded. CSRF/OIDC/entry/domain gates remain W04 onward; capability keys/grants unchanged.

D0's [engineering](d0-engineering-baseline.md) and [API](common-api-contract.md) proposals change no capability sources or grants. A session, cursor, resource ID, expected version or idempotency record never supplies business authority; authentication/step-up integration remains a D1 decision.

The new backend foundation's deny-all non-probe configuration establishes no platform administrator/member or service admission. A successful health response is operational readiness, not business eligibility. Archived role/whitelist records are not imported as new authority.

D1-A stores epoch-scoped SSO observations behind an opt-in flag. An unexpected epoch durably blocks the entire issuer until explicit fresh reconciliation with the expected local generation and recovery epoch; retired/pre-barrier results cannot restore authority. A valid ALLOWED observation satisfies only an account-state prerequisite for a separately authenticated principal; it neither supplies onboarding/roles nor grants a target operation. Minimal confirmed-deletion evidence survives epoch switching. W06-A now atomically invalidates local login/client/password/bound-recovery state and fences old callbacks; full domain cleanup, coordinated host restore and game enforcement remain pending. Neither primitive adds business authority.

Per [ADR-0023](adr/0023-use-password-reauthentication-without-mfa-in-v1.md), V1 requires no MFA. Every existing step-up requirement means recent SSO password authentication, in addition to current business authority; it supplies no default first administrator. OIDC may establish restricted session metadata, but no platform relationship without the confirmed onboarding/bootstrap rules. D1 still implements verifiable freshness evidence, not a second factor.

The confirmed fifteen-minute reuse window is isolated to the initiating browser/login session. SSO's verified signed `auth_time` flow supplies an integration prerequisite, not an automatic LASLOG grant: local-session correlation, expiry and revocation enforcement remain D1 implementation work. Refresh never restarts the window.

ADR-0024 ends local browser login and recent-password evidence at initial business-process restart. A new ordinary SSO login grants no business role or replacement step-up window; current authorization and a newly correlated password flow remain separate requirements. This decision changes no permission key or assignment.

[W02-A/B internal custody](w02-security-state-contract.md) persists restricted session metadata, encrypted clients, committed refresh intent/CAS, result receipts and pending revocation intent with restart-generation rejection. Storage handles/fixtures are neither verified OIDC identity nor `session.self.manage` authorization. Enabling storage adds no route permission, profile, role or recent-password evidence; SDK/HTTP/remote execution acceptance remains pending. Capability keys and grants are unchanged.

W02-C staged initial-client/HttpSession adapters now have public-SDK/PG fixture evidence for ownership and termination, not real authentication or `session.self.manage` authorization. They are excluded from foundation runtime and add no route/capability/grant; refresh, durable back-channel/work execution and live acceptance remain their own gates.

W02-D staged refresh adds actual bounded HTTP/PG evidence for session-owned intent/CAS and refusal/late-token handling. It grants no route/role or onboarding authority, never derives business permissions/password evidence from refresh claims, and remains outside foundation runtime. Durable back-channel/worker and live acceptance remain pending; permission keys/grants are unchanged.

W02-E persists a verified `(issuer,registrationId,sid)` local invalidation barrier and digest-bound delivery leases/receipts. Sid-scoped logout does not broaden to subject/account-global or Minecraft termination; replay success supplies no account eligibility, entry or business authority and does not prove OP revocation. SDK controller/PG/local-signature fixture acceptance is staged, not a public production route. Capability keys/grants are unchanged; worker/cleanup and live integration remain pending.

W02-F known-token tasks bind original issuer/client/registration and deduplicate per token hint/HMAC; missing legacy client identity never adopts another client's credentials. ACKNOWLEDGED is an RFC7009 response receipt, not eligibility, business authority or unknown-family cleanup. Maintenance never restores login/grants or deletes unfinished security work; runtime scheduling/browser and operations acceptance remain pending. User test SSO Discovery is protocol availability, not an authenticated human/client grant. Capability catalog is unchanged.

The user accepted bounded remote residue on 2026-10-11 and deferred historical RT compensation. Local refusal remains mandatory; predecessor revocation HTTP 200 cannot restore login or establish unknown successor-family cleanup. Family deletion and client/sid-scoped back-channel invalidation have separate scopes; neither grants business authority or automatically authorizes account-global/game termination. This optimization changes no permission key/grant and is not an integration gate; see [SSO-02 §3.2](sso-integration-handoff.md#32-sso-02-acceptance-refinement-lost-refresh-result).

Independent SSO service-access events are deferred. Initial integration consumes authenticated, versioned service-access queries; Back-channel Logout supplies no account eligibility or business authority. Query-only sequencing does not relax the one-minute observation/denial requirement or permanent-deletion rules; D1/D3 must verify query compensation, active refresh and inactive-principal reconciliation.

Every protected decision evaluates the authorization principal, requested action, authoritative target resource, authoritative scope, and current restrictions. A role, membership, ownership relationship, or visitor assignment supplies candidate authority; it never bypasses account state, suspension, ban, lifecycle, expiry, or other applicable restrictions.

Authorization is deny-by-default. The resource-owning service derives the target scope from authoritative data rather than trusting a client-supplied scope. A permission key names one stable business capability and does not itself identify the resource instance on which it may be exercised.

## Capability Sources

- `BASELINE`: fixed self-service capability available to every onboarded principal who is currently permitted to use LAS LOG. It cannot be individually granted or removed; platform access suspension is the mechanism that disables protected use.
- `MEMBERSHIP`: capability derived from an active platform-member relationship rather than an assignable role.
- `SYSTEM_ROLE`: capability supplied by a release-controlled system role. V1 has one ordinary platform-wide administrative role, Platform Administrator.
- `SCOPED_ASSIGNMENT`: capability supplied by a server or project assignment and limited to that authoritative scope.
- `VISITOR_ASSIGNMENT`: explicitly visitor-grantable capability limited to its recorded resource scope and optional expiration.
- `SERVICE_ASSIGNMENT`: capability supplied to a dedicated non-human service principal and limited to its configured integration scope.

## Platform and Self-Service Capabilities

| Permission key | Capability source | Visitor | Platform member | Platform administrator | Boundary |
| --- | --- | ---: | ---: | ---: | --- |
| `profile.self.read` | `BASELINE` | Yes | Yes | Yes | Reads only the current principal's LAS LOG profile. |
| `profile.self.update` | `BASELINE` | Yes | Yes | Yes | Updates only LAS LOG-owned, user-editable profile fields. |
| `notification.self.read` | `BASELINE` | Yes | Yes | Yes | Reads and acknowledges only the current principal's notifications. |
| `notification.self.preferences.update` | `BASELINE` | Yes | Yes | Yes | Changes only own global ordinary whitelist-reminder preference; exact version/confirmation/audit, no extra password. Never mutes security/lifecycle events or targets another principal. |
| `session.self.manage` | `BASELINE` | Yes | Yes | Yes | Views and ends the current principal's LAS LOG sessions and Minecraft connections; it does not manage SSO sessions. |
| `authorization.self.explain` | `BASELINE` | Yes | Yes | Yes | Explains the current principal's own effective LAS LOG decision without exposing restricted evidence. |
| `platform.content.read` | `MEMBERSHIP` | No | Yes | Yes | Covers ordinary published member-audience platform and server content, not project-private content, voting, drafts, audit, or management. It is never visitor-grantable. |
| `project.create` | `MEMBERSHIP` | No | Yes | Yes | Also requires an active member relationship and no project-creation restriction. |
| `platform.invitation.manage` | `SYSTEM_ROLE` | No | No | Yes | Creates, inspects, and revokes LAS LOG visitor links and member invitations. |
| `platform.visitor_access.manage` | `SYSTEM_ROLE` | No | No | Yes | Establishes, extends, shortens, and removes visitor access assignments. |
| `platform.membership.manage` | `SYSTEM_ROLE` | No | No | Yes | Governs platform-member admission and removal (promotion still requires invitation acceptance); allows explicit audited QQ contact lookup of a current eligible member with initiating-login recent password, reason and confirmation. |
| `platform.access_suspension.manage` | `SYSTEM_ROLE` | No | No | Yes | Applies and removes LAS LOG platform access suspension with reason, notification, and audit. |
| `platform.administrator.manage` | `SYSTEM_ROLE` | No | No | Yes | Governs the Platform Administrator role while preserving at least one usable platform administrator. |
| `platform.audit.read` | `SYSTEM_ROLE` | No | No | Yes | Reads platform audit within field-level privacy and investigation restrictions. |
| `platform.audit.export` | `SYSTEM_ROLE` | No | No | Yes | Requires step-up authentication and creates immutable export audit evidence. |
| `platform.gateway.manage` | `SYSTEM_ROLE` | No | No | Yes | Current platform-only gateway identity/server-scope/credential governance;mutations require initiating-login recent password,reason,confirmation and exact version/idempotency. Service identities cannot exercise it. |
| `platform.authorization.explain` | `SYSTEM_ROLE` | No | No | Yes | Explains another principal's decision without impersonating that principal or issuing a session. |

Platform announcement and poll capabilities are listed in their owning content-domain sections rather than hidden inside a broad platform-management permission.

## Platform Role Rules

- `minecraft.authentication_route.change` is a global `SYSTEM_ROLE` capability exclusive to Platform Administrators for existing no-UUID compatibility routes, with reason, impact explanation, and audit. It is not a mode restriction on UUID-aware connections (ADR-0021). Users may request action but cannot execute it; scoped administrators and gateways cannot hold this human capability. It transfers no link, authority, or saves. Reset versus explicit mode change, final action key, request workflow, and conflict resolution remain under discussion; this draft key does not settle them.

- V1 defines no independently assignable invitation administrator, membership administrator, or audit administrator role.
- Every ordinary platform-wide administrative capability is supplied by the Platform Administrator system role. Platform administrators also inherit business authority in server and project scopes, subject to the already defined intervention, reason, notification, step-up, and audit requirements.
- Baseline and membership capabilities remain explicit permission checks so endpoints and tests use stable action names, but they cannot be inserted into arbitrary roles or assignments.
- Recovery Administrator is excluded from the ordinary matrix. It is a short-lived host-authorized recovery capability with its own constrained action set and cannot exercise inherited platform business authority.

## Managed Server Lifecycle Capabilities

These capabilities belong only to the Platform Administrator system role. A Server Administrator cannot receive or delegate them.

| Permission key | Platform administrator | Server administrator | Boundary |
| --- | ---: | ---: | --- |
| `server.create` | Yes | No | Creates a new managed-server identity and initial configuration. |
| `server.lifecycle.archive` | Yes | No | Archives with initiating-login recent password/reason/confirmation/server version, atomic pending closure/no new cooldown/notification/audit. |
| `server.lifecycle.restore` | Yes | No | Same current password/reason/confirmation/version gates; intake stays paused, no ended record revives. |
| `server.deletion.request` | Yes | No | Starts30 absolute days only after archive; recent initiating-login password, reason/confirmation, exact server/request versions. |
| `server.deletion.cancel` | Yes | No | Before EXECUTING, protective cancellation needs no extra password, but current authority/reason/confirmation/versions remain. |
| `server.deletion.hold` | Yes | No | HOLD needs no extra password; UNHOLD needs recent initiating-login password and preserves original deadline, potentially already due. No human execute override. |
| `server.administrator.manage` | Yes | No | Grants, expires, or revokes the fixed Server Administrator role for one server. |
| `platform.gateway.manage` | Yes | No | Implemented W09-A gateway-wide credential rotation and server-scope governance;supersedes the earlier proposed `server.credential.rotate` spelling. No separate per-server credential key is published. |

Permanent deletion after the waiting period is executed by the governed retention process, not by a separate human `execute` permission. Platform administrators control the request, cancellation, and hold rather than bypassing the waiting period.

## Server Administration Capabilities

Every capability below is supplied by the fixed Server Administrator system role as a `SCOPED_ASSIGNMENT` for exactly one server. Platform administrators inherit the same business authority across servers. V1 does not allow a Server Administrator to split or delegate this role.

| Permission key | Server administrator | Platform administrator | Boundary |
| --- | ---: | ---: | --- |
| `server.profile.update` | Yes | Yes | Updates ordinary server presentation and non-secret configuration. |
| `server.rules.manage` | Yes | Yes | Publishes and replaces the rules whose acceptance may gate qualification. |
| `server.resources.manage` | Yes | Yes | Manages ordinary server resources and links, excluding gateway credentials and server lifecycle. |
| `server.application_intake.manage` | Yes | Yes | Opens or pauses new whitelist application intake. |
| `server.whitelist_application.review` | Yes | Yes | Approves or rejects submitted initial and renewal applications. |
| `server.whitelist_entitlement.grant` | Yes | Yes | Adds an independent MEMBER/qualified-VISITOR source with reason/confirmation/current target/server version/key; no pending application, no additional password, no implicit change to other sources. |
| `server.whitelist_entitlement.extend` | Yes | Yes | Exact effective finite source; later expiry or explicit indefinite, reason/confirmation/entitlement If-Match/current original eligibility/notification/audit; no added password, other-source change or terminal revival. |
| `server.whitelist_entitlement.remove` | Yes | Yes | Exact source version/reason/confirmation/initiating-login recent password;7d new-application cooldown and immutable history/required effects. Other effective sources continue; use ban for principal-wide exclusion. |
| `server.ban.manage` | Yes | Yes | Exact server/known target/reason-confirm/version/key; no self-conflict override. Create no extra password; manual lift initiating-login recent password. No entitlement deletion. |
| `server.ban_appeal.review` | Yes | Yes | Exact ban+appeal versions/current scope, never own-subject review; imposing actor may review another's appeal. ACCEPT recent password, REJECT required reason/no extra password. |
| `server.session.read` | Yes | Yes | Reads active and recent Minecraft connections for this server with restricted source evidence. |
| `server.session.end` | Yes | Yes | Exact conditional native close: current server arrival, same-login recent password, version, reason, confirmation, key and audit. No global fallback. |
| `server.audit.read` | Yes | Yes | Reads server-scoped business audit with network evidence redacted by policy. |
| `server.announcement.manage` | Yes | Yes | Uses the announcement lifecycle only within this server. |
| `server.poll.manage` | Yes | Yes | Uses the poll lifecycle only within this server. |

`server.whitelist_cooldown.end` is a separate **SYSTEM_ROLE/SERVER_PLATFORM_ADMIN** capability, not part of the fixed Server Administrator role:only a current ordinary platform administrator may waive exact inspected application cooldown sources with initiating-login recent password/reason/confirmation/server If-Match/source digest. It grants no whitelist or ban bypass.

During archive, scoped ban creation/lift/appeal review and own appeal actions remain available under all existing restrictions; accepting/lifting never overrides server archive. Ordinary configuration, role changes and new/extended whitelist authority stop. Independent automatic expiry and history reads continue.

## Server Participant Self-Service

| Permission key | Visitor | Platform member | Boundary |
| --- | ---: | ---: | --- |
| `minecraft.identity_link.self.manage` | Yes | Yes | Reads own ACTIVE premium/offline links; confirms mode-specific connection challenges and explicitly releases only own OFFLINE link under current-owner/password/revision/save-handover checks. PREMIUM unlink/legacy administration are not implemented. |
| `server.relationship.self.read` | Yes | Yes | Reads only the current principal's applications, entitlements, cooldowns, bans, appeals, and disclosed outcomes. |
| `server.rules.self.accept` | With effective `server.access.qualify` | Yes | Own explicit acknowledgement of the current immutable rules; no qualification, whitelist or game grant. Participant presentation follows the same audience. |
| `server.whitelist.apply` | With effective `server.access.qualify` | Yes | Also requires open intake, accepted current rules, no blocking ban or cooldown, and other application eligibility. |
| `server.whitelist.withdraw` | Own submitted application | Own submitted application | Explicit own withdrawal with checked application version;24h same-server reapplication cooldown. No administrator withdrawal on another's behalf. |
| `server.whitelist.renew` | With effective `server.access.qualify` | Yes | Explicit own finite source ID/revision in exact30d window/current original eligibility, own rules/OPEN/no pending or cooldown/server version/statement/confirmation; no extra password. |
| `server.whitelist.surrender` | Yes, for own entitlement | Yes, for own entitlement | Own exact source version/warning/confirmation, no extra password/new cooldown; other sources and prior cooldowns/bans/visitor assignments remain independently governed. |
| `server.ban_appeal.submit` | Yes, for own ban | Yes, for own ban | Own effective ban/checked version/statement≤2000/confirmation/key, one pending; same-ban reject/withdraw7d. No extra password, membership or visitor qualification invented. |
| `session.self.manage` | Yes | Yes | Reads and ends only the current principal's LAS LOG and Minecraft sessions, as defined in the platform baseline. |

A visitor's whitelist entitlement is effective only while at least one matching `server.access.qualify` assignment remains effective. Server administration may process an eligible visitor's whitelist business but cannot create or expand that outer visitor scope.

## Minecraft Gateway Service Capabilities

ADR-0035 removes the formerly planned human key `server.offline_join_pass.issue`; it was not in the47-key implemented catalogue. Browser owner confirmation and target eligibility remain required, but there is no separate ticket issuance permission or endpoint.

Each game gateway authenticates as a dedicated `SERVICE_ASSIGNMENT` limited to its own managed server. A gateway credential is never shared with a human account or reused as a browser client credential.

| Permission key | Game gateway | Boundary |
| --- | ---: | --- |
| `minecraft.binding_challenge.create` | Yes | Creates a short-lived, single-purpose identity binding or offline connection-confirmation challenge for its server connection flow; login mode and observed identity come from the gateway, and challenge creation never reserves or replaces an owner. |
| `minecraft.access.evaluate` | Yes | Requests the actual target's current decision for its recorded confirmed connection; identity/owner derive from stored state. No Join Pass or caller-selected human/UUID. |
| `minecraft.connection.report` | Yes | Reports connection establishment, termination, and permitted minimal source signals for its own server. |
| `minecraft.disconnect.execute` | Yes | Receives and executes a LAS LOG disconnect instruction only for a connection owned by that gateway. |

## Server Permission Rules

- Server Administrator covers routine content, rules, player access, bans, connections, announcements, polls, and resources in the assigned server, but never server creation, archive, permanent deletion, administrator appointment, service-credential rotation, or project governance.
- A Server Administrator may approve or directly grant their own whitelist entitlement with explicit self-review audit, but cannot impose, lift, or review an appeal for a ban against themselves. Another administrator for that server or a Platform Administrator must act.
- Server archive blocks mutable routine server operations without deleting historical relationships. Restoration does not automatically reopen application intake.
- Server announcement and poll permissions do not widen their audience or voting eligibility and do not confer Minecraft qualification.
- No project role, project ownership, whitelist entitlement, or server content visibility implies Server Administrator authority.

## Project Membership Admission

Ordinary project membership is established by invitation and acceptance rather than direct addition. Only an active Platform Member may accept and become a Project Member; a Platform Visitor cannot hold project membership. The sole direct-membership exception is explicit narrow replacement for a zero-owner project archived specifically as `SOLE_OWNER_DELETED` or `SOLE_OWNER_DEMOTED`, described below.

| Permission key | Project owner | Project administrator | Invited or current member | Boundary |
| --- | ---: | ---: | ---: | --- |
| `project.member.manage` | Yes | Only when delegated | No | Creates or revokes membership invitations and removes ordinary members. It grants no direct-addition, role, administrator, or owner authority. |
| `project.member_invitation.respond` | No | No | Yes, if targeted | Accepts or declines the actor's own still-valid invitation after current eligibility is rechecked. |
| `project.membership.leave` | Yes, subject to owner rules | Yes | Yes | Ends the actor's own membership and dependent ordinary role assignments; owner departure follows owner-governance invariants. |

Project Member invitations expire after seven days and may be revoked before acceptance. Acceptance fails without consuming or transferring the invitation if the invited person is no longer an active Platform Member, the project is not mutable, the invitation has expired or been revoked, or the target identity does not match. An invitation creates membership only; role assignment is a separate action after membership exists. Project ownership changes follow Owner Consensus and never use this invitation flow.

A Project Administrator holding `project.member.manage` may remove only an ordinary Project Member, must record a reason, and causes notification to that member. They cannot remove themselves through this permission, another Project Administrator, or a Project Owner. They leave through `project.membership.leave`. A Project Owner may govern ordinary members and, through the separate administrator-governance capability, remove a Project Administrator assignment before or atomically with ending that person's membership; ownership changes always remain in the owner-governance flow.

## Project Governance and Delegation

Project Owners automatically hold every permission in their project. The single Project Administrator role may contain only release-classified delegable administration permissions selected by the owners. Ordinary project roles may contain ordinary collaboration and content permissions but no owner-reserved governance capability.

| Permission key | Project owner | Project administrator | Ordinary project role | Platform administrator | Boundary |
| --- | ---: | ---: | ---: | ---: | --- |
| `project.profile.update` | Yes | Only when delegated | No | By intervention | Updates ordinary project presentation; visibility and lifecycle are separate. |
| `project.member.manage` | Yes | Only when delegated | No | By intervention | Follows the invitation and ordinary-member limits defined above. |
| `project.role_assignment.manage` | Yes | Only when delegated | No | By intervention | Owners may assign ordinary roles; administrators may assign only roles explicitly marked administrator-assignable and never assign a role to themselves. |
| `project.role_definition.manage` | Yes | No | No | By intervention | Creates, changes, retires, and classifies ordinary roles and configures the single Project Administrator role from allowed capabilities. |
| `project.administrator.manage` | Yes | No | No | By intervention | Appoints or removes Project Administrator assignments; administrators cannot appoint peers. |
| `project.owner.manage` | Owner Consensus | No | No | Forced intervention only | Adds an owner only by unanimous current-owner consent; voluntary exit and forced removal follow owner invariants and always retain or restore responsible ownership. |
| `project.visibility.manage` | Yes | No | No | By intervention | Changes between `MEMBER_VISIBLE` and `PROJECT_PRIVATE` with the defined impact confirmation and notification. |
| `project.visitor_admission.manage` | Yes | No | No | By intervention | Enables or disables the content-owner side of visitor access; it never creates a visitor assignment. |
| `project.lifecycle.archive` | Yes | No | No | By intervention | Archives the project as read-only without starting deletion. |
| `project.lifecycle.restore` | Yes | No | No | By intervention | Restores an owner-archived project without changing its identifier or visibility. |
| `project.deletion.request` | Yes | No | No | On an owner's behalf only by intervention | Starts the separate 30-day deletion request. |
| `project.deletion.cancel` | Yes | No | No | By intervention | Cancels a pending request during the waiting period. |
| `project.deletion.hold` | No | No | No | Yes | Places or removes a reasoned, audited platform hold. |
| `project.suspension.manage` | No | No | No | Yes | Applies or lifts a platform safety suspension; it is not project archive. |
| `project.audit.read` | Yes | No general audit; managed-resource history only | No | Bounded inherited review | Project business evidence only; no Minecraft source, protected ballot, or platform security disclosure. |

### Project Governance Rules

- V1 has no project-to-managed-server association, server project directory, or project-to-game-server integration permission.
- Project Administrator assignments and ordinary project-role assignments may expire. Project Owner status does not expire automatically.
- Losing Project Membership immediately ends every dependent administrator and ordinary-role assignment. Ownership is governed separately and cannot be silently removed as an ordinary membership side effect.
- Platform Administrator actions shown as intervention are not routine project governance: they require an applicable violation, security event, owner unavailability, dispute, or owner request, together with a reason, owner notification, and audit.
- Project archive blocks mutation except the owner-reserved restoration and deletion-governance actions that are valid for the archived state. Platform suspension overrides normal owner and delegated operation until lifted.
- Project works, announcements, and polls use separately listed content capabilities. Holding one content capability grants no role-definition, member-management, visibility, archive, or deletion authority.

### Implemented T09 source paths and review boundary

The accepted policy table now has real approved profile/create source paths; future content owners remain unavailable. Current t09-a2 project governance definitions are:

| Exact keys | Source / PROJECT path | Delegable |
|---|---|---|
| `project.member.manage`, `project.role_assignment.manage`, `project.profile.update` | `SCOPED_ASSIGNMENT` / `PROJECT_ADMIN` | Yes, configured effective project administrators only; never ordinary role grants |
| `project.member_invitation.respond`, `project.membership.leave` | `BASELINE` / `PROJECT_SELF` | No; exact own target/relationship |
| `project.role_definition.manage`, `project.administrator.manage`, `project.owner.manage`, `project.visibility.manage`, `project.visitor_admission.manage`, `project.lifecycle.archive`, `project.lifecycle.restore`, `project.deletion.request`, `project.deletion.cancel` | `SCOPED_ASSIGNMENT` / `PROJECT_OWNER` | No |
| `project.deletion.hold`, `project.suspension.manage` | `SYSTEM_ROLE` / `PROJECT_PLATFORM_ADMIN` | No |
| `project.audit.read` | `SCOPED_ASSIGNMENT` / `PROJECT_READ`; lawful platform review inherits `SYSTEM_ROLE` | No |

The six Sources remain BASELINE, MEMBERSHIP, SYSTEM_ROLE, SCOPED_ASSIGNMENT, VISITOR_ASSIGNMENT, SERVICE_ASSIGNMENT; closed exact domain paths remain, without enum/source refactor. project.content.read retains VISITOR_ASSIGNMENT/VISITOR plus current admission/lifecycle. Existing project.create is now implemented true, MEMBERSHIP / PLATFORM scope / PROJECT_CREATE path, nondelegable, requiring current active Platform Membership/no effective creation restriction. New project.profile.update is implemented true, SCOPED_ASSIGNMENT / PROJECT / PROJECT_ADMIN, delegable only through administrator configuration. Normal profile writes need owner or that configured effective source plus mutable/version/If-Match/key; inherited platform review alone uses explicit PUT /platform/projects/{p}/interventions/profile with context/reason, not the owner endpoint. No extra recent password. Dynamic profileUpdate is source-only independently of mutable. Exact PROFILE history requires resourceId=projectId/current profile authority, not member.manage or role_assignment.manage, and never retains copied old/new profile text. Future content keys remain unassignable; explanations are not reusable permits.

Current eligible Platform Administration may read governance, member/owner rosters, manager invitation details, role definitions/configuration/assignments, owner proposals/responses, and lawful business audit/history without an intervention reason or recent password. Reads recheck current SSO/login/platform, exact project/resource and retention; they reveal only the business DTO and confer no ordinary owner/delegated write.

Actual platform write families are explicit intervention routes for membership invitation/removal, role/administrator governance, forced owner removal/narrow recovery, visibility/admission, archive/restore, and deletion request/cancellation on an owner's behalf. Each requires applicable context and reason, inspected versions/confirmation, required audit and owner-notification intents; operation-specific eligibility/state limits still apply. Ordinary member exit and invitation response remain exact self actions, not platform impersonation. Each owner-add approval, forced owner removal, recovery appointment and deletion initiation uses the initiating login's 900-second password evidence; no blanket password gate is added to reads or ordinary governance.

Ordinary owner addition requires an existing eligible project member and unanimous current owners under the project lock and `ownerSetVersion`; proposals have no artificial expiry, and owner-set changes stale pending consent. Last-owner voluntary exit/forced removal refuses. Only the zero-owner sole-deletion/demotion archive recovery may atomically create a new membership and `PLATFORM_INTERVENTION_REPLACEMENT` ownership, without revival, automatic restore/suspension lift/deletion reset/other-role grants.

Root deletion preserves required minimal immutable project audit, visibility attempts and owner-consent facts to their original two-year deadlines, with logical read expiry and existing BUSINESS retention. Deleted-project audit/history and the minimal tombstone are current-platform-review-only, not a former-owner ACL. This source mapping makes no final test, browser, deployment or whole-T09 acceptance claim.


## Work Capabilities

Approved T10/T11 catalog `t10-t11-a1` clean cutover; implementation/evidence remains separately tracked in [status](project-status-and-backlog.md). [Work contract](work-management.md) specifies the exact current-read and mutation boundaries. Six existing Sources remain unchanged; these are closed definitions, never prefix-derived grants.

| Exact keys | Source / scope / path | Delegation |
|---|---|---|
| `work.create` | MEMBERSHIP / PLATFORM / WORK_CREATE | No; current Member creates own PERSONAL |
| `work.edit`, `work.publish`, `work.archive`, `work.visibility.manage`, `work.visitor_admission.manage`, `work.attribution.manage`, `work.draft.delete`, `work.deletion.request`, `work.deletion.cancel` | BASELINE / WORK / WORK_OWNER | No; personal owner, explicit SYSTEM_ROLE intervention candidate only |
| `work.attribution.respond`, `work.attribution.withdraw` | BASELINE / WORK / WORK_SELF | No; exact self relation/request, no general read or manage |
| `work.deletion.hold` | SYSTEM_ROLE / WORK / WORK_PLATFORM_ADMIN | No |
| `project.work.create/edit/publish/archive/attribution.manage/draft.delete` (six exact keys) | SCOPED_ASSIGNMENT / PROJECT / PROJECT_WORK | Yes; ORDINARY, assignable; administrator configuration also permits these six |
| `project.work.deletion.request`, `project.work.deletion.cancel` | SCOPED_ASSIGNMENT / PROJECT / PROJECT_OWNER | No; OWNER_RESERVED |
| `work.read` | Existing VISITOR_ASSIGNMENT / WORK / VISITOR | Existing personal-work double gate, not an eighth visitor key |

Ordinary roles allow only the six project work business keys. Administrator configuration allows the old member.manage/role_assignment.manage/profile.update three plus those six; governance/unknown keys cannot leak into ordinary. `platform.content.read` remains unimplemented as a general content-domain capability: actual work Member audience reading does not claim its whole-domain installation.

WORK explanations bind exact WORK resourceId; project.work.* binds PROJECT resourceId=projectId and child execution additionally checks work.projectId. PLATFORM create has no resourceId. WORK_SELF accepts BASELINE only; WORK_OWNER and project work owner/business paths permit explicit SYSTEM_ROLE intervention candidates, never ordinary admin write bypass. Every write retains CURRENT_STATE_ON_EXECUTION/OPERATION_VALIDATION/CONFIRMATION_VERSION_AUDIT; deletion request additionally OPERATION_SPECIFIC_PASSWORD.

Manager-read is current support union of edit/publish/archive/attribution.manage/draft.delete, never create. PROJECT DRAFT exact creator with current same-project create support has only current-read, including after unpublish; not mutable/edit/publish, UNUSED/summary/MANAGEMENT/audit or unrelated pending access. Membership/role removal/expiry and parent read/suspension/deletion barriers still apply. Attribution does not grant read/manage. Personal/platform reading and published audience paths remain independent.

READABLE is current readable; MANAGEABLE is current manager/owner/platform authorization with frozen summaries, not every action executable; MINE is current readable AND personal owner=caller or project immutable creator=caller. Joining/owning/managing a project or attribution does not include another creator's work; former members may retain own created published works only through a still-valid normal audience path. Filters only narrow, cursor binds relationship. Files with uses follow current work read; UNUSED and inventory summaries require manager-read. Read never grants mutation.

## Announcement Capabilities

V1 uses one management capability per authoritative announcement scope. It does not split authoring, review, and publication into separate roles.

| Permission key | Ordinary authority | Platform administrator | Boundary |
| --- | --- | ---: | --- |
| `platform.announcement.manage` | None | Yes | Manages platform announcements. |
| `server.announcement.manage` | Server Administrator for that server | Yes | Manages announcements only in the assigned server. |
| `project.announcement.manage` | Project Owner, or Project Administrator when configured | By intervention | Manages announcements only in that project; no ordinary Project Role receives it in V1. |

Each management capability covers draft creation and editing, publication and correction, priority, pinning and pin order, expiration, acknowledgement requirement, archive and restoration, and withdrawal in its scope. It never changes the announcement's authoritative scope or audience through a role side effect.

### Announcement Reading and Acknowledgement

| Capability source | Boundary |
| --- | --- |
| `platform.content.read` | Lets an active Platform Member read ordinary published platform and server announcements in their effective lifecycle. |
| Project visibility or Project Membership | Determines member access to published project announcements. |
| `project.content.read` plus project and announcement visitor admission | Lets an explicitly authorized Platform Visitor read a published announcement in exactly one project. |
| `announcement.read` plus announcement visitor admission | Lets an explicitly authorized Platform Visitor read exactly one published platform or server announcement. |
| Announcement audience relationship | Lets a current audience member acknowledge a current revision that requires acknowledgement. It grants no agreement, vote, or management authority. |

### Announcement Permission Rules

- Announcement management grants no project role, server qualification, visitor assignment, voting eligibility, or authority over another scope.
- An announcement manager may inspect acknowledgement status only for the current revision when acknowledgement is required.
- Management authority alone does not permit browsing superseded revisions or withdrawn content. Such access requires the applicable audit or security-investigation authority and is itself audited.
- A Platform Administrator manages a project announcement only as Platform Project Intervention; direct read access alone is inherited and is not intervention.
- Losing the role or scoped assignment that supplied management authority ends it immediately; creating an announcement gives no lasting creator override.

## Poll Capabilities

V1 uses one management capability per authoritative poll scope. It does not split poll drafting, review, and opening into separate roles.

| Permission key | Ordinary authority | Platform administrator | Boundary |
| --- | --- | ---: | --- |
| `platform.poll.manage` | None | Yes | Manages platform polls. |
| `server.poll.manage` | Server Administrator for that server | Yes | Manages polls only in the assigned server. |
| `project.poll.manage` | Project Owner, or Project Administrator when configured | By intervention | Manages polls only in that project; no ordinary Project Role receives it in V1. |

Each management capability covers draft creation and editing, opening, early closure, future-deadline extension, cancellation, and archive in its scope. It cannot alter the frozen published poll contract, reopen a closed or cancelled poll, cast or alter another person's ballot, or execute a downstream governance action.

### Poll Participation and Results

| Capability source | Boundary |
| --- | --- |
| Poll audience | Permits discovery and reading of audience-visible poll information but never proves voting eligibility. |
| Current voting eligibility | Permits the principal to submit, atomically replace, or withdraw their own current ballot before effective closure. |
| `poll.read` plus poll visitor admission | Lets an explicitly authorized Platform Visitor discover and read exactly one published poll. |
| `poll.vote` plus a visitor-admitting frozen poll contract | Permits that visitor to satisfy the visitor portion of the eligibility rule for exactly one poll; it does not replace read access. |
| Frozen result-visibility rule | Determines when the audience may see aggregates; management authority does not bypass it. |
| Closed named-ballot rule | Exposes final current voter-to-selection associations to the poll audience only after valid closure. |
| Protected-ballot self access | Lets a voter inspect only their own currently retained protected-ballot association. |

### Poll Permission Rules

- Platform polls derive ordinary voting eligibility from active Platform Membership, server polls from an effective qualification for that server, and project polls from active Project Membership. Administrative authority alone grants none of these relationships.
- A poll manager obeys the same aggregate-result timing as the ordinary audience and cannot preview hidden results.
- A poll manager cannot inspect another person's protected ballot. That requires a platform-level security investigation with step-up authentication, a specific reason, and immutable audit evidence.
- Passing a decision poll records a governance conclusion only. A separately authorized actor must perform any role grant, whitelist change, ban, archive, deletion, session termination, or other protected operation.
- Losing the role or scoped assignment that supplied poll management ends that authority immediately; creating a poll gives no lasting creator override.
- A Platform Administrator manages a project poll only as Platform Project Intervention; inherited read access does not itself constitute intervention.

## Visitor Capability Catalog

Visitor content access is deny-by-default and requires two independent approvals: the content owner or manager must admit visitors for the resource or governing scope, and Platform Administration must give the principal a matching effective Visitor Access Assignment. Neither approval is sufficient alone.

| Visitor-grantable permission | Assignment scope | Additional content-side requirement | Boundary |
| --- | --- | --- | --- |
| `server.content.read` | One managed server | The individual announcement or poll admits visitors | Reads visitor-admitted published content for that server; grants no whitelist or vote. |
| `project.content.read` | One project | The Project Owner has enabled project visitor admission; announcements and polls must also admit visitors | Reads the project profile and eligible published project content; grants no membership or management. |
| `work.read` | One personal work | The Personal Work owner has enabled visitor admission | Reads that one published work only. |
| `announcement.read` | One announcement | The announcement manager has included visitors in its audience | Reads that one published platform or server announcement only. |
| `poll.read` | One poll | The frozen poll audience includes visitors | Reads that one published poll only. |
| `poll.vote` | One poll | The frozen poll contract admits visitors as eligible voters | Permits the visitor to vote only while separately able to read the poll and otherwise currently eligible. |
| `server.access.qualify` | One managed server | None; this is an access-qualification gate rather than content admission | Allows the visitor to apply for or hold a whitelist entitlement for that server; it does not itself grant Minecraft entry. |

### Visitor Capability Rules

- `platform.content.read` is membership-derived and never appears in a Visitor Access Link or Visitor Access Assignment.
- A missing, expired, shortened, or removed visitor assignment denies access even when content still admits visitors. Disabling visitor admission denies access even while an assignment remains recorded.
- Content admission never grants authority to every Platform Visitor automatically and never creates a visitor assignment.
- Visitor reading grants no publication, management, project membership, server qualification, audit, role, archive, or deletion authority.
- `poll.vote` never implies `poll.read`; `server.content.read` never implies `server.access.qualify`; and `server.access.qualify` never implies a whitelist entitlement.
- The double gate is evaluated on every protected read or vote using current state. Either reduction takes effect immediately for subsequent decisions.

## Audit and Investigation Capabilities

| Permission key or authority | Ordinary principal | Scoped administrator | Project owner | Platform administrator | Boundary |
| --- | --- | --- | --- | --- | --- |
| `audit.self.read` | Own records only | Own records | Own records | Own records | Reads only audit and security records explicitly disclosed to the current principal, with protected fields redacted. |
| `server.audit.read` | No | Server Administrator, assigned server only | No | Yes | Reads server business audit and redacted source indicators; full network evidence remains restricted. |
| `project.audit.read` | No | No general access for Project Administrator | Yes, own project | Yes | Reads project business audit, excluding Minecraft network evidence, another person's protected ballot, withdrawn restricted content, and platform security material. |
| `platform.audit.read` | No | No | No | Yes | Reads platform-wide ordinary audit under field-level restrictions. |
| `platform.audit.export` | No | No | No | Yes | Recent initiating-login SSO password/reason/confirmation/exact validated UTC query; ordinary retained metadata CSV only,31days/1000rows/4MiB. Immutable actor/query/count/digest evidence, no credential/free-reason/protected-content export or general audit-read delegation. |
| `platform.security_investigation.read` | No | No | No | Yes | Temporarily reveals specifically justified restricted evidence, such as recent full IP data, another person's retained protected-ballot association, or retained withdrawn content. |

A Project Administrator may see the normal revision, membership, or workflow history presented by a resource they are currently authorized to manage and receipts for their own actions. That operational history is not `project.audit.read`, does not expose unrelated governance or denied attempts, and cannot be exported as project audit.

### Implemented content investigation boundary — 2026-11-17

`platform.security_investigation.read` is a current Platform Member/Administrator operation, not ordinary content management or `platform.audit.read/export`. The concrete owners accept one announcement retained revision, or one protected-poll principal with bounded signed pagination. Every request requires a specific reason, explicit confirmation and password evidence from the initiating login within fifteen minutes. Missing or expired password evidence is `403 RECENT_AUTHENTICATION_REQUIRED`; unavailable custody/DB/session state remains unavailable under its existing authentication contract. No read ticket, prior receipt or prior successful investigation grants future disclosure.

Announcement historical-file disclosure uses a separate JSON POST carrying the exact revision, reason and confirmation; it rechecks the same authority and exact file reference before the private binary response. Descriptor access never authorizes an ordinary history download. Successful and denied attempts require immutable private exact-evidence and matching platform audit writes; a required audit failure releases no content. Expiry is checked logically before disclosure, not only by a background purge.

At valid protected closure plus two UTC calendar years, the governed process atomically moves final selections to fresh random identifiers with no actor, acceptance time, original UUIDv7 identifier/order or old-to-new mapping. All reconstructible ballot receipt/key/fingerprint/vote-audit/notification chains are destroyed. A still-retained investigation event is **not deleted early**: its original event ID, investigator, time and outcome remain until its own two-year expiry, while poll/subject/free reason and central target/before/after linkage are irreversibly removed in the exact internal hard-cutoff context. This narrow linkage expiry is not human audit editing. No incident exception can extend that hard final-association deadline.

UTC calendar-year retention is evaluated per anchor. Around leap-day closure, a pre-close ballot audit/receipt can expire slightly **after** the final-association hard cutoff. Such unexpired domain/platform events are not deleted early: exact governed hard-cutoff unlink clears poll/target/relations/free reason, and the actor-owned minimal receipt returns `pollId: null` without choices or access authority; key fingerprints are erased. Original actor/time/outcome and the original event/receipt deadline remain, with normal deletion at that deadline. This does not extend any protected association or allow a receipt to reconstruct it.

**V1 scope decision, 2026-11-18:** no role receives incident confirmation/preservation WRITE authority, manual retention extension or independent evidence-custody permission. `platform.security_investigation.read` permits audited reads only within existing retention and deletion boundaries; it never renews deadlines or preserves a hidden business copy. Existing server/project/work deletion-hold permissions remain separate and do not pause age-based retention or protected de-identification. This is an explicit V1 exclusion, not an unimplemented release gate; see [ADR-0031](adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md).


## Deletion and Retention Authority

| Permission key or executor | Authority | Boundary |
| --- | --- | --- |
| `server.deletion.hold` | Platform Administrator | Places or removes a reasoned hold on a pending managed-server deletion. |
| `project.deletion.hold` | Platform Administrator | Places or removes a reasoned hold on a pending project deletion. |
| `work.deletion.hold` | Platform Administrator | Places or removes a reasoned hold on a pending personal- or project-work deletion. |
| Governed deletion process | Internal system process only | Executes an eligible request only after its waiting period and only when no cancellation or hold is effective; no human role receives a bypass permission. |
| Governed retention process | Internal system process only | Expires data according to its policy and cannot be manually directed to delete selected audit evidence early. |
| Deletion-suppression reconciliation | Internal recovery process only | Reapplies deletion roots and retention expiry after restore before recovered business data may be exposed. |

Permanent SSO-principal deletion is initiated and governed by SSO rather than a LAS LOG permission. LAS LOG consumes the authoritative lifecycle outcome, terminalizes the local principal, and performs the already defined descendant cleanup without allowing a LAS LOG role to veto the SSO decision.

## Recovery Authority

Recovery Administrator is a short-lived host-authorized authority and not a temporary Platform Administrator. Its capabilities cannot be inserted into a system role, project role, visitor assignment, or remote API client.

| Recovery capability | Recovery Administrator | Ordinary Platform Administrator | Boundary |
| --- | ---: | ---: | --- |
| Inspect platform-administrator state | Yes | Yes through ordinary administration | Recovery view contains only the state needed to repair administration. |
| Suspend an inaccessible platform administrator | Yes | Yes through ordinary administration | Requires the active recovery claim and independent recovery audit. |
| Create one formal Platform Administrator | Yes | Yes through ordinary administration | Recovery may create exactly one and ends immediately after successful repair. |
| Close recovery mode | Yes | Not applicable | Ends the claim and all remaining recovery authority. |
| Read this recovery's audit | Yes | Yes after recovery | Does not grant access to ordinary platform, server, project, content, or export data. |

Backup restoration, database repair, and host recovery are infrastructure operations authorized by operating-system access, not LAS LOG business permissions. A restored service remains unavailable to ordinary users until deletion-suppression and retention reconciliation complete.

## Cross-Domain Enforcement Rules

- Audit evidence is append-only to human administrators. No permission permits editing an event or deleting it before governed expiry.
- No human or service may impersonate a user or acquire a user's LAS LOG session to exercise that user's authority.
- Platform Administrator inheritance never bypasses SSO denial, permanent-principal deletion, platform suspension, resource lifecycle, a server ban applicable to gameplay, visitor double-gating, poll privacy, or a deletion waiting period.
- Authorization reductions are enforced before a success response and invalidate affected current authorization state according to the established immediate-effect rules.
- A dependency outage never creates authority. Protected operations fail closed after any permitted current cache expires; established Minecraft connections follow their separately defined availability rule.
- Every service principal is dedicated, scoped, independently revocable, and prohibited from receiving a human administrative role.

## Matrix Status

The V1 business permission catalog and role-to-capability boundaries are complete. API routes, persistence schemas, policy-evaluation inputs, error codes, cache contracts, and acceptance tests remain implementation contracts and are designed separately.
