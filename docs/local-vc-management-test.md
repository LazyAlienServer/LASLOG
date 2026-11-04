# Local VC management acceptance environment

- Prepared:2026-11-04. [中文](zh-CN/local-vc-management-test.md).
- Persistent environment:`LASVCPlugin/runs/management-test/`;operator commands:[environment README](../../LASVCPlugin/tools/local-management/README.md).
- Business authorization uses the existing LASLOG database and real user SSO. No synthetic user/admin/whitelist or gateway credentials are seeded.

Current diagnostic: the process remains listening, but a clock-guard incident affects background work; see [the 2026-11-04 findings](#clock-guard-incident--2026-11-04). Earlier smoke success is not current full authentication/gateway readiness.

## Topology and first connection

Website:`https://127.0.0.1:3443`;real SSO:`http://127.0.0.1:9000`;BFF8090;PostgreSQL54330. Local BFF was updated using retained configuration/keys and successfully migrated V44→V45. Existing initialized platform state and one locally eligible administrator were preserved. Browser logins require a fresh SSO round trip after startup. SSO is started by its owning operator.

Velocity entry is loopback `127.0.0.1:25565`,with targets `test-a`→25566 and `test-b`→25567. Use an unmodified1.18.2 client for the currently verified native P/Limbo/protocol758 path. Other protocols are deliberately refused by this provider. The Paper26.2 targets use pinned ViaVersion/ViaBackwards and require modern forwarding. Connect to the proxy,not directly to a backend.

First configure through the actual website:register an empty gateway after current-password verification,install its one-delivery credential using the environment's hidden `credential` command,wait for proxy start and endpoint discovery,create two business servers,then explicitly bind `test-a`/`test-b`. Initially give no whitelist to prove refusal. Keep the game connection open while using its fragment-only confirmation link and the same intended SSO identity. Known official player names require genuine official login;the server uses actual official profile lookup and does not invent an offline fallback for an unavailable service.

## Management acceptance sequence

Use one platform administrator and a second real SSO account invited into LASLOG. An incognito window/separate browser profile helps keep actors distinct. Record operation time,nonsecret resource/subject IDs,requestId,HTTP outcome and actual game effect;never capture a challenge/credential/password in logs/screenshots.

| Step | Website / operation | Expected result |
| --- | --- | --- |
| 1 | `/admin/gateways`:register gateway,read discovered endpoints | First-only credential;exact names/ports appear automatically;unbound targets cannot admit. |
| 2 | `/manage/servers`:create two records,publish plain rules,bind endpoints | Distinct stable business IDs;no automatic roles or whitelist;target addresses remain owned by VC. |
| 3 | Connect and confirm game identity;`/laslog enter test-a` before qualification | Identity confirmation may succeed,but target admission refuses without whitelist. |
| 4 | Participant accepts rules and submits application;manager reviews | Explicit current versions;submission/pending never grants access;approval creates independent entitlement. |
| 5 | Enter A;attempt `/laslog enter test-b` without B entitlement | Remain in A;B is refused,established A is not dropped. |
| 6 | Explicit grant/approval for B;retry enter | Actual arrival in B,usable world/movement and appropriate B business state. |
| 7 | End one of multiple independent sources | Remaining support may preserve access;do not mistake one source ending for all access ending. |
| 8 | Remove last active source while its holder is online | Domain commit may202/pending;actual physical close and execution receipt must be checked independently. |
| 9 | Ban/lift/appeal using different moderator/holder | No self-target create/lift/review;ban blocks admission without deleting entitlement;lift/ACCEPT requires recent password and does not create a whitelist. |
| 10 | Assign scoped server administrator using known member principal | Actor can manage the exact scope,not platform gateways or other-server operations;expiry/revoke takes effect. |
| 11 | Archive/restore | Archive blocks target access/closes pending work,restore keeps intake paused and does not resurrect ended sources. |
| 12 | Endpoint unbind/rebind | Old endpoint admission cannot authorize a new binding;check pending execution/actual disconnect;business histories are not moved. |
| 13 | Notifications,own profile,authorization explanation,audit export | Explicit read/confirm/version/error semantics;explanation is not reusable ALLOW,notification read is not automatic. |

Where recent password is required,use the initiating browser's fifteen-minute evidence and explicitly repeat inspection/confirmation after reauthentication. Changed versions require reread;do not automatically replay a dangerous command. Suspension/demotion/last-admin checks need a distinct test member;do not try to remove the only usable platform administrator.

## Delivered management surface versus remaining work

Present UI:business configuration/rules/links/intake,fixed server administrators,initial/renewal review,direct entitlement grants/endings/extensions,cooldowns,bans/appeals,archive/restore/deletion governance,invitations/member/platform admin/visitor governance,notifications/profile/access explanation,audit/retention export,gateway registration/endpoint binding/execution inspection.

Remaining gaps:gateway credential rotation/revocation backend APIs exist but their full website forms are not connected;cross-SSO user search is not provided (known LASLOG principal references are required). A full own/live Minecraft connection management view and general paging/investigation/content modules are not supplied by this deployment. Projects,works,announcements,polls and attachments are separate future domains. Paper waiting/AUTO providers,modern original UUID provenance/other client-version combinations,full supported-provider/restore/production acceptance remain open. Do not classify those as delivered because a test server runs.

Deletion governance retains the real30-day deadline;there is no operator execute-now test endpoint. Do not shorten production logic to make a manual test instant. Proxy/global logout/outage scenarios should be run only against this separate test target;SSO lifecycle changes remain owned by its operator. The accepted LASLOG-outage rule preserves existing gameplay and refuses new current-authority-dependent entry/transfers;pending restriction is not physical enforcement.

## Evidence and current startup state

Initial preparation started two fresh Paper backends and verified actual protocol758 status responses and console `list`. Startup used explicit local limits,protected current-user/SYSTEM/Administrators directory ACL,a new forwarding secret and no copied worlds/players/probe plugins. A malformed flat-world settings warning on first creation was corrected with explicit layers;subsequent starts loaded cleanly. One `list` sent during startup returned an upstream null-level console exception;after readiness both servers answered `list` normally. Historical append logs retain those events. Credential DPAPI encryption/decryption was round-trip verified using random noncredential bytes.

### Gateway connected — 2026-11-04

The user started SSO and explicitly registered gateway `Main_LAS` (`01a1a4ca-2707-7218-9856-5b5246e1c1a6`). Its provided credential was verified against the actual gateway/service endpoint and stored only under ignored/restricted Windows current-user DPAPI;the short-lived private installer was removed. No plaintext credential appears in plugin configuration,process arguments or this record. The supervisor started Velocity PID41016 on25565;only Velocity,LimboAPI and normal LASVCPlugin are loaded. Database inventory contains actual `test-a`/25566 and `test-b`/25567,present and initially unbound. Both Paper processes7356/9396 remain ready. Recheck PIDs before actions.

The first actual1.18.2 handshake failed before route selection because the current official-name lookup exceeded the configured2s network deadline. A public-header-only Java probe measured first direct response about4.9s and existing loopback HTTP-proxy response about0.6s. Local BFF was restarted as PID36364 using the existing externally supplied `HTTPS_PROXY` via session JVM HTTPS proxy properties,excluding loopback;the timeout and real official lookup/identity validation were not relaxed. Website sessions require re-login after that restart. Command from LASLOG/:`python tools/gateway/start-local-services.py bff --executable "<java21.exe>" --https-proxy $env:HTTPS_PROXY`;stop only the positively identified existing LASLOG process before restarting. No workstation proxy origin is hardcoded in tracked configuration.

`tools/local-management/smoke.cjs` then passed against the persistent real proxy:an ephemeral synthetic1.18.2 client using a random name received actual official ABSENT lookup,entered Limbo,received the correct first-party fragment confirmation link without printing/following it,and closed. Backend attempt shows OFFLINE/PROFILE_ABSENT,connection ENDED and accepted physical closure. Proxy and both backends passed protocol status. This verifies handshake/waiting/challenge delivery and end reporting,not human browser confirmation,whitelist approval or gameplay arrival. No business server/profile/admin/entitlement was seeded by this smoke check. The next manual step is to create the two business servers,bind their discovered endpoints,and run the acceptance table above with real users.

### Clock-guard incident — 2026-11-04

The user reported JSON `AUTHENTICATION_STATE_UNAVAILABLE`,requestId `1688335a-4cd8-4279-94a0-b649e3a7fffb`. This is a503 authentication-state failure,not proof of wrong password or lost administrator authority.

Observed during diagnosis:

- Existing BFF36364,edge34636,SSO16632,proxy41016 and Paper7356/9396 still listen on their documented loopback ports. PostgreSQL is healthy. Readiness and anonymous `/api/auth/session` return200;the latter reports unauthenticated. `node tools/gateway/check-local-sso.mjs` passes a fresh anonymous Chromium flow through real HTTPS to the real SSO login page with PKCE/state/nonce and secure host cookie. This does not test the user's authenticated request.
- `management-bff.stdout.log` starts persistent gateway-login maintenance and SSO-discovery failures at local14:44:36. Windows System/Kernel-General event1 records a wall-clock step at the same instant: `06:44:35.1076346Z -> 06:44:36.1107356Z`,about+1.003101s,performed by the time service process. Two following sub-millisecond adjustments are separate events.
- Exception events inspected in two short JFR samples on the existing process show repeated `SsoStateUnavailableException` and `ApiException` originating at `GatewayLoginClock.instant:14`;no SQL/network exception was captured in these samples. GatewayLoginClock explicitly latches refusal for wall/monotonic divergence over1s or clock reversal. SSO reconciliation and recent-password custody have analogous1s clock guards;the password guard throws `SecurityStateException`,which maps to the reported error. The clock step strongly explains the observed shared failure;the password guard is one possible path to the screenshot's code,not a captured stack for that request.
- The requestId is absent from available application logs;the original URL,time and authenticated browser context were not captured. A fresh anonymous flow cannot reproduce it. Therefore the exact screenshot request is **not conclusively attributed**,and no authenticated red-to-green regression or recovery is claimed.

The guard remains latched in that process even after the wall clock becomes stable. The recovery path for the observed clock faults is a coordinator-planned LASLOG restart with retained configuration/keys after time stability is checked,then a new browser login and explicit reinspection of any pending operation. ADR-0024 ends old local logins/password evidence,not membership/admin/business data. Restart does not prove pending physical execution is complete;verify background recovery and actual gateway effects separately.

No service was restarted,no OS time policy was changed,no clock tolerance/security check was weakened and no business data was edited in this diagnosis. JFR recordings auto-stopped;`jcmd 36364 JFR.check` reports no available recordings. Private diagnostic captures remain under ignored/restricted `build/local-sso/diagnostic/`,not public handoff artifacts. If the exact request fails after verified recovery,collect its URL/time/requestId for a focused authenticated reproduction rather than assuming every authentication error has this cause.

### Clock-fault runtime recovery — 2026-11-04

After the user requested resolution,the coordinator verified the exact LASLOG command/configuration and existing external HTTPS proxy. A15s wall/monotonic comparison differed by only-0.003ms;no later Kernel-General time-step event was found. `w32tm /query /status` reported that the time service was not started,so this observation does not establish managed ongoing time synchronization. No OS service or clock policy was changed.

The existing detached JVM36364 received an identity-checked temporary JDK attach shutdown request,using only a maintenance helper outside the repositories. Its shutdown hooks logged graceful shutdown18:02:40–18:02:43+08:00 and orderly pool closure;no forced termination was used. The unchanged BFF artifact was started as PID53024 with retained configuration/keys and the existing externally supplied HTTPS proxy. Flyway validated45 migrations and applied none. HTTPS edge,SSO,proxy and both Paper processes remained running.

Verified after restart:

- BFF readiness200/UP and HTTPS anonymous session200/false;actual Chromium-to-real-SSO PKCE/state/nonce/secure-cookie probe passed.
- PostgreSQL SSO discovery advanced normally;the latest successful reconciliation was10:03:06Z and READY tasks had zero failures at10:03:42Z.
- At10:04:32Z,gateway clock high-water age was1.466s and SSO discovery age0.455s,demonstrating resumed workers rather than only a healthy HTTP listener. One locally eligible platform administrator remains.
- The new PID had no WARN/ERROR entries in the inspected post-start log. Retained earlier errors remain historical evidence.

The observed process clock fault is recovered. The user must now open `https://127.0.0.1:3443/login`,establish a fresh website login,then explicitly perform recent-password verification and reinspection before retrying the original action. Old browser/password transactions cannot resume across restart. Actual authenticated/password completion and the screenshot request's red-to-green result still require the user's browser;anonymous probes do not prove them. Pending game execution needs its own physical evidence.

This is runtime recovery,not a changed clock-tolerance policy or an automatic cure for future time steps. Synchronize the host before startup and avoid manual time jumps while it runs;another significant wall-clock discontinuity can trigger the same protection. Existing credentials,keys,administrator relationships and business configuration were retained.
