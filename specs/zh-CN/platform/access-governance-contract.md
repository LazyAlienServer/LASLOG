# W05-E 平台暂停、成员降级与责任清理

[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md)现为changeAccess分开报告game pending，受保护已知principal累计状态含级联权益command／全局suspend-link-SSO END。目标SSO拒绝不妨碍当前普通admin检查cleanup。原密码／impact／last-admin门槛保留，实际active demote／suspend／SSO终止已验；生产crash／freshness／provider仍开放。

- 日期：2026-10-13
- 状态：V14持久化/BFF网页治理/参与者边界本地已验；未来领域完整清理、游戏执行及真实外部验收待完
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

### 成员详情中的治理入口

列表和快速查看只读，在独立人员详情上执行既有暂停、恢复和降级命令。以选中的不可变主体提交，切换人、动作或登录清除已有检查和确认；近期密码后重新检查，不自动重放。只陈述 `impact` 返回并受版本和摘要约束的现行责任变化。游戏执行另读回执；独立授权、已保留的历史和其他领域后果不作估算，也不并入第二套影响计算。

## 已执行证据——2026-10-13

已执行验证与局限见[阶段实现记录](../implementation/platform/history-through-v70.md)。此节保留标题供已引用的历史资料定位。

## 阶段一人员披露（ADR-0039）

- [ADR-0039](../adr/0039-laslog-people-directory-handles-and-local-profile-disclosure.md) 与[人员身份、目录与资料披露契约](people-directory-and-handle-contract.md)确认以下联动：普通管理员调用者须已初始化；原有 `SUSPEND`／`RESTORE_ACCESS`／`DEMOTE` 的实时最后可用管理员保护、近期密码、`expectedRevision`、`expectedImpactDigest`、参与者原子清理与独占平台门闩不变。目标初始化状态不参与 `usable` 判定，也不阻挡访问限制处置；解除暂停不等于新增成员或授予资格。
  - `SUSPEND` 提交后，目标在社区目录、单人详情与社区头像入口立即隐藏（直读 404），不展示管理员标签或 QQ，但保留当前及历史 `@handle` 归属。符合原成员联络权限的已初始化普通管理员仍可按特殊查阅流程（`platform.membership.manage`、近期密码、理由、确认、审计）读取该非终态成员已登记的 QQ。
  - `RESTORE_ACCESS` 提交后，若目标已完成初始化且未命中资料终态抑制，其社区目录与个人详细资料可见性恢复；本地平台管理员标签仅在其仍为成员且持有有效管理员任命时恢复。
  - `DEMOTE` 原子撤销平台管理员与成员身份后，本地平台管理员标签立即移除。仍符合社区可见条件的主体显示为访客并保留当前与历史 `@handle` 锁定；保留的 QQ 不向普通成员披露，特殊成员联络接口不向非成员扩张。
  - **治理查询与目标**：已初始化并持有对应权限的普通管理员（排除 `Recovery Administrator`）可检索同 `issuer` 下正常、已暂停及待初始化的非终态本地主体（保留精确 `principalId` 排障兜底）。批量不返回 QQ 或逐目标查 SSO；高权限单目标路径按原权限获取必要信息。待初始化主体仍可作为处置目标，写入继续使用不可变 `principalId` 和既有并发／影响校验。
