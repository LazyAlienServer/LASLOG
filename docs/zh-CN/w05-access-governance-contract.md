# W05-E 平台暂停、成员降级与责任清理

[W09-G](w09-game-reduction-reporting-contract.md)现为changeAccess分开报告game pending，受保护已知principal累计状态含级联权益command／全局suspend-link-SSO END。目标SSO拒绝不妨碍当前普通admin检查cleanup。原密码／impact／last-admin门槛保留，实际active demote／suspend／SSO终止已验；生产crash／freshness／provider仍开放。

- 日期：2026-10-13
- 状态：V14持久化/BFF网页治理/参与者边界本地已验；未来领域完整清理、游戏执行及真实外部验收待完
- 英文：[W05-E](../w05-access-governance-contract.md)
- 依据：平台准入、权限矩阵、ADR-0003/0006/0010

## 范围与接口

动作`SUSPEND`、`RESTORE_ACCESS`、`DEMOTE`。均需当前普通可用管理员、权威SSO/login/epoch、原登录近期密码、理由/明确确认。target为已存在nonterminal LASLOG profile内部UUID。暂停/恢复只改访问限制，保member/角色/history；降级为visitor并原子结束active平台admin及已登记域责任，不删profile/content、不从旧邀请恢复权限，重新成员需新invite、无直接promotion。

- GET `/api/v1/admin/platform-access/{id}/impact?action=...` → `{revision,action,target,impacts,impactDigest,remainingUsableAdministrators}`。
- POST `/api/v1/admin/platform-access/{id}` → `{action,reason,confirmed:true,expectedRevision,expectedImpactDigest}` → `{principalId,member,suspended,revision,changed}`。

target显示issuer/subject/member/suspended/admin；impact为domain/resourceId/effect/decimalversion。SHA256绑定动作目标真实快照非credential；版本/影响变化需重查confirm，POST Origin-CSRF-strictJSON/no-store。自身降级/暂停须另有usable，frozen/nonmember/suspended/terminal/unknown不能满足lastusable。恢复不授member-role，也不恢复已清责任。

## 事务与参与者

锁外SSOquery→exact observation→BFFmarker/sid/login/epoch/pwd→exclusiveplatformgate→currentadmin-target→participantimpact→domainchanges→profile-role-version-audit-outbox。gate内重preview、changed拒绝，participantcleanup/member-restriction/evidence/notify/revision同commit，failure/expiry全rollback。降级撤admin另写V12永久minimal+独立reason，普通accesschange/reason两年、失败90day独立audit。

V14`platform_responsibility_domains`对尚无领域为空。未来持有责任的模块迁移登记key并提供`PlatformResponsibilityParticipant` Bean，startup及每preview/apply精确匹配，missing/duplicate/unregistered不可用。登记key也绑定digest，包括当前零影响owner。全部participant合计最多1000impact/1000distinct notifyrecipient，校验resourceUUID/effect/非负bigintversion。同SpringDBtx apply、无事务拒绝；写与platformgate串行无network。未来游戏持久work/ACK需所属gateway完整验收，本切片无server/project/game实现；test-only PG责任表只证明原子扩展边界。

已实现business/protectedauth-password-callback逐request查暂停，logout/CSRFbootstrap仍可用。currentrequest暂停拒绝保健康identitysession；新OIDCcallback被拒仍走failedresult/sessioncleanup、不接受新登录。恢复只restriction非SSO/endedlogin复活。每后续localprotectedrequest读权威，不称game断开/all-session lifecycle。暂停用户inbox受保护不可读至恢复，投递独立持久保留。

## 页面与验收

admin工作台action-knownUUID preview、永久identity/关系/affectedresource/剩usable、reason-currentaccountconfirm、明确command。action-target变清preview、reason变清confirm；conflict/expiry/error重查，无auto replay。成功清entry/admin直到明确query。验current-lastadmin-self-concurrent/profilehistory/invitereceipt保留/participant-audit-outboxrollback/exactdeadline/missingparticipant/changedimpact/V13upgrade无seed。

profile/scopedvisitor/futurecompletecleanup/game/richnotify-retention/真实SSO-TLS后续。

## 已执行证据——2026-10-13

E较D320新增 **12PG、3participant JVM、3BFF-PG**，合计 **普通171+SDK105+BFF55+host7＝338零失败/错误/跳过（291PG+6Linuxnative）**。暂停恢复/降级adminhistory/旧invite非复活/newinvite/lastusable-frozen/revision-action-target-digest-pwd/caller-invalid/missingparticipant/changedresource-partial遗漏cleanup-SSOexpiry/audit-outboxrollback/并发selfdemote/lockwait/V13upgrade/visitor残留责任拒绝均验。participant同Springtx实际写PG，apply后重新preview降级责任必须清空，假成功遗漏同tx拒绝，失败过期不能visitor持active责任。

BFF真实custody/login+MockMvc preview/envelope/no-store/password/CSRF-Origin/strictfield/digest-lastadmin，暂停session/password/entry/inbox拒绝、CSRF/logout可用/明确恢复；identityquery仍fixture非真实SSO。前端lint/type/static **42unit+37browser/HTTP**通过，E新增3DTO/4browser：fullimpact-digest明确command/conflict单次/lastadmin解释/actionreset-mobile，不auto replay。

初验Docker停机跳过43DB，排除该结果；恢复Docker重跑，final零skip。复现Java21/Docker/固定外部SDK backend build/hostToolJar/verifyHostTool/verifySsoSessionAdapters/verifySsoBffRuntime及frontendREADME，精确aggregate/packaging见backendREADME。V1–V13不改，无productionmigration/角色暂停/SSO启动修改/host预配。
