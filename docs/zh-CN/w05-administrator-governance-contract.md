# W05-C 普通平台管理员任免

- 日期：2026-10-12
- 状态：V12持久化/opt-in BFF/Nuxt任免本地已验，真实SSO-TLS与W05余治理待完
- 英文：[W05-C](../w05-administrator-governance-contract.md)
- 依据：ADR-0003/权限矩阵/W04发起login近期密码

## 范围与权限

仅普通任免。当前active member/未暂停未terminal/active PlatformAdmin/权威SSO ALLOWED可查admin列表或一个已知profile target。变更额外要求原login近期pwd、明确confirm/reason/预期platform revision。identity/invite/recovery/frontend flag不授任命。

任命target必须已存在LASLOG member内部principal UUID，非username/Minecraft/未知SSO；nonterminal/未暂停/当前SSO ALLOWED，不创建profile/member。revision校验后相同assignment是授权no-op。撤销后至少一位**usable** admin，active但frozen/suspended/nonmember/deleted不算；SSO不确定阻断非假不可用。自身撤销仅另有usable。保持admin记录100上限，新增超过不可用。

## API与事务

- GET `/api/v1/admin/administrators` → `{revision,administrators:[{principalId,issuer,subject,active,member,suspended,usable}]}`。
- GET `/api/v1/admin/administrators/targets/{principalId}` → `{revision,target:{principalId,issuer,subject,active,member,suspended,usable}}`，已知nonterminal profile。
- POST `/api/v1/admin/administrators/{principalId}/assignment` → `{active,reason,confirmed:true,expectedRevision}`，返回`{principalId,active,revision,changed}`。

POST exactOrigin/sessionCSRF/strictJSON；全部no-store/envelope。revision decimal string非JSnumber；changed state `VERSION_CONFLICT`要求重新查/确认。reason1–512非空无control。无auto replay/retry/Token role/secret持久；逐request重新授权，读失败清displayed authority。

SSO锁外query。所属REQUIRES_NEW pin exact actor/target/admin observations→BFFmarker/sid/login/epoch→变更pwd→exclusive platformgate→完整admin/target snapshot→principal/profile/audit-outbox。gate内lastusable/expectedrevision。fact/targetprofile revision/gate revision/permanent最小event/两年reason-management/所有admin通知intent同commit；failure或SSO-login-pwd过期全回滚。gate保证成功撤销后新邀请操作读当前权限；并发相互移除不能清最后usable，旧preview不授权。

永久minimal append-only event留stable actor-target/action/before-after/revision/time，无free text/credential；free reason/management两日历年，失败修改90day在rollback后独立审计。无调查export/retention管理。before-after全部admin及target收到已有outboxintent，PENDING非投递；bootstrap/recovery证据W05-B。

## 页面与后续

admin-only工作台checked列表/revision/targetUUID/issuer-subject-state/影响/currentaccountconfirm-reason。target-action变化清preview、reason清confirm、error清checkedfacts；pwdreturn/conflict不重提。成功清entry/admin直到明确重查，selfrevoke不保持controls。

W05 suspension/demotion/cleanup/profile/scopedvisitor/通知投递另完，不宣称全部继承domain/future cleanup或真实SSO-TLS/生产验收。

## 已执行证据——2026-10-12

**普通148＋SDK105＋BFF49＋host7＝309零失败/错误/跳过**：267真实PG与6Linuxnative。C较297新增10PG治理upgrade＋2BFFPG。V11→V12保assignment/gate、空evidence，V1–V11不改。普通/host打包、POM-only opt-in BFF/SDKhash-version通过。

覆盖existingmember/no syntheticprofile/adminauthority/无pwd/permanentminimal与两年reason/no-op/lastusable-selfrevoke/frozen-uncertain其它admin/revision-suspendedtarget/旧admin即时拒邀请/并发相互撤/lockwait到期/audit-outboxfault全回滚/appendonly。BFF custody/session/CSRF-Origin/strictJSON/no-store/password-versionerrors，identity/query仍fixture。

前端lint/type/static、**36unit＋30browser/HTTP**通过。C新3DTO noTokenauthority/large revision/result，4browser exactpreview-submit/conflict单command/actionreset/375px大字；非真实SSO或通知投递。

全量回归旧epoch-lockwait test事务内`pg_stat_activity`快照复用，先采样再release稳定复现；逐次`pg_stat_clear_snapshot()`+有界poll只修observer，production不改。复现沿Java21/Docker/pinned外部SDK build/hostToolJar/verifyHostTool/verifySsoSessionAdapters/verifySsoBffRuntime及前端README。无生产bootstrap/任免、SSO修改启动或远端registration。
## W07-O 保留后续

[W07-O](w07-retention-audit-export-contract.md) V35受控删除到期自由理由，永久最小`platform_administrator_changes`保留；当前权限profile／gate／last-usable事实不变，人类普通UPDATE／DELETE仍拒。本文更早purge待完为历史，综合822 JVM／SDK／BFF／host及145unit+145browser已验，其他owner生产保留独立。
