# W05-G 资源范围访客授权基础

[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md)补revoke／expiry-change202 pending和管理／确切holder execution GET。累计holder-server含级联权益command／global END，不只assignment直接trigger；其他独立support不造最后支持断开。实际最后qualification active游戏关闭通过，原资格／密码／来源政策保留。

- 日期：2026-10-13
- 状态：V16授权治理/owneradapter-gate/expiryworker/BFF-UI本地已验；W05-H已交邀请快照，actualdomains待完
- 依据：权限矩阵目录/ADR0018/入站

## 范围

W07-I（2026-10-17）取代本历史基础的全部领域缺席边界。真实 SERVER owner 现仅支持 `server.access.qualify`，实现必需本地权益／申请缩权并明确无游戏 ACK。逐能力可用性保持 `server.content.read` 及其他缺席内容领域不可用。见[当前资格契约](../servers/visitor-qualification-contract.md)。

逐人VisitorAssignment与internal resourceownergate，无server/project/work/announcement/poll资源。当前领域未实现，production七key owner均不可用，不能任意UUID授权。未来module迁移scopeType登记+exact `VisitorResourceOwner` Bean，missing/duplicate/unregistered拒绝。

固定7key：server.content.read→SERVER/project.content.read→PROJECT/work.read→WORK/announcement.read→ANNOUNCEMENT/poll.read-poll.vote→POLL/server.access.qualify→SERVER，无wildcard/arbitrary/admin-entry/membergrant。assignment principal-capability-scope不可变、独立可选expiresAt；多记录overlap有效union/null无限期。expired-revoked terminal不可续，新grant不复活endedentitlement。member升降保独立visitorgrant、suspension覆盖；record非resourceadmission/whitelist/voteeligibility。

## API与治理

- GET `/api/v1/visitor-capabilities`：普通admin，7`{key,scopeType,ownerAvailable}`。
- GET `/api/v1/admin/visitor-assignments/targets/{principalId}`：knownnonterminalprofile issuer-subject/principalId/最多100metadata/platformrevision，无SSOsearch/自动entry。
- GET `/api/v1/admin/visitor-assignments`：要求当前合资格、已初始化且有管理权限的普通平台管理员。按人员、能力、资源类型与精确资源、当前记录状态、有限或无限期及到期上界筛选；受保护游标绑定原登录和条件。来源是邀请兑换或独立授予；不披露邀请码、SSO 主体或变更理由。当前可用记录的提示不代替真实资源权限。
- POST `/api/v1/admin/visitor-assignments`：`{principalId,capability,scopeId,expiresAt:null|UTC,reason,confirmed:true,expectedRevision}`。
- PUT `/api/v1/admin/visitor-assignments/{id}`：`{expiresAt,reason,confirmed:true,expectedRevision}`明确extend/shorten，不改scope-cap-recipient。
- POST `/api/v1/admin/visitor-assignments/{id}/revoke`：`{reason,confirmed:true,expectedRevision}`授权revoke重复noop/nonrevive。
- GET `/api/v1/me/visitor-assignments`：本人existingprofile/最多100minimal`{id,capability,scopeType,scopeId,state,expiresAt,revision,ownerAvailable}`，ACTIVE仅recordtime非resourceALLOW。

修改currentactor SSO/login-epoch/profile/admin+原login近期pwd/reason1–512无control/confirm，无auto retry。establish另查target当前SSO/nonterminal/nonsuspendedprofile。scope由catalog-owner实际storage校验、非用户type/UUID。deadline无新造default/max，有限UTC commitfuture不早于createdAt；exactdecimalrevision/stale412重查。owneravailability仅presentation，client无admissionflag。

## 事务、双门槛与过期

锁外SSOquery→exactobservations→BFFmarker-sid-login-epoch-pwd→exclusiveplatformgate→assignment/ownerscope→change-revision-history-audit-notify。ownerreductionhook/facts/gaterevision/两年reasonhistory/本人adminsafeoutbox同commit，失败90d独立audit。每principal记录100当前bound，paging-retention扩容前完。

V16平台audit明确HUMAN/SYSTEM，既有human subject不改；expiry SYSTEM/nullsubject、不冒用recipient或造SSOaccount，DB限制两shape。worker只有internal expiration无browser/servicebusinessgrant，terminal/history区分administrative removal/expiry。

`withVisitorAccess(actor,resourceType,resourceId,capability,operation)`在同identitytx/sharedgate问实际owner导scope/lifecycle/visitoradmission，查有效assignment，operation同tx执行且后查resource/assignmentdeadline；非缓存ALLOWtoken。content owneradmission+matchinggrant必须都有，poll.vote另同poll poll.read独立；serverqualify无需contentadmission但非gameentitlement。owner需真storagelock、sharedplatformlockgraph、无network。

actualresource与assignment-scopeowner都必须installed，直接work/announcement/poll/serverqualify需原resource-type精确，broadserver-projectcontent由childowner导parent并聚合各parent-childaudience/当前restriction。closed-deleted scope须owner提供historical/tombstone可nonassignable，供reduction-expiry-history完成后再清理。此gate仅visitorassignment路径非通用member/admin evaluator。

now>=deadline立即deny非等job。boundedreconcile exclusivegate materializeEXPIRED并调用scope原子`assignmentsChanged`。管理新grant前先清当前recipient-scope到期support防新授权复活旧entitlement；每change后effectiveoverlap交owner，server最后support须VISITOR_ACCESS_ENDED/physicalACK才完整成功。missingowner非静默cleanup。独立finite1thread复用外部BFFinterval-batch、不阻securityworker。

现hook/200只证明localassignment/owner-effectcommit，非gatewayACK/physicaldisconnect。真实server-gameowner启用前W07/W09须冻结reviewed减权执行receipt协议、需要时调整pending-response并live验。无事务等gatewayHTTP、不由基础自动接受跨系统提案、tick不证明gameexpiry终止。

## 页面与后续

管理列表可以从人员或资源上下文带入筛选。撤销前必须重新检查确切授权，并说明同主体、能力和资源是否另有有效授权记录；没有其他同类记录不代表不存在其他独立业务权益。延长、缩短或撤销仍提交原命令及所检查的平台版本、近期密码、原因和明确确认，不自动重放。

admin目录/availability/known-targetcheck→scopedkey-resourceId-optionalUTC→明确create/modify/revoke/revision-reason-confirm。本人panel强调record非资源/MCaccess。absentselector禁用/无fakeresourceseed，failureconflict清checked重新查，无secret/role/browsercredential。

[W05-H](scoped-invitation-contract.md)已交sealed scopedinvite快照与基于本独立assignment/ownerhook的原子兑换。actualowner存在前production scoped签发仍不可用。actualdomains/contentpageAPI/serverentitlement-game/paging-retention-lifecycle/真实SSO-TLS另gate；test-onlyPGowner证明协议并发rollback非productionavailability。下文G证据为历史，当前combined总数见H。

## 已执行证据——2026-10-13

已执行验证与局限见[阶段实现记录](../implementation/platform/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
