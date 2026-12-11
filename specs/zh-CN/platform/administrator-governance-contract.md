# W05-C 普通平台管理员任免

- 日期：2026-10-12
- 状态：V12持久化/opt-in BFF/Nuxt任免本地已验，真实SSO-TLS与W05余治理待完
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

已执行验证与局限见[阶段实现记录](../implementation/platform/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
## W07-O 保留后续

[W07-O](retention-audit-export-contract.md) V35受控删除到期自由理由，永久最小`platform_administrator_changes`保留；当前权限profile／gate／last-usable事实不变，人类普通UPDATE／DELETE仍拒。本文更早purge待完为历史，综合822 JVM／SDK／BFF／host及145unit+145browser已验，其他owner生产保留独立。

## 阶段一治理门禁（ADR-0039）

- [ADR-0039](../adr/0039-laslog-people-directory-handles-and-local-profile-disclosure.md) 与[人员身份、目录与资料披露契约](people-directory-and-handle-contract.md)确认：社区目录和成员视角的单人详情可向已初始化的合资格正式成员披露本地有效的普通平台管理员任命。目标须符合社区本地可见条件（已初始化、未暂停、未终态抑制），且仍为正式成员并持有有效任命。仅有 SSO 临时冻结或删除待定不改变标签；不展示 `Recovery Administrator` 或服务器／项目管理员标签。
- 该标签仅表达熟人社区中的本地治理身份，不代表实时可用权限，也不向普通成员开放 `GET /api/v1/admin/administrators` 的治理元数据（`issuer`、`subject`、`usable`、任免记录、权限明细或审计）。
- **普通治理操作与 `usable` 分开判定**：普通平台管理员须先经本人路径完成初始化，再调用普通治理查询、任免、暂停、降级等接口；`SYSTEM_ROLE` 不整体豁免。新任命或扩大资格的目标须已初始化；查询、撤销或既有关系处置不要求目标已初始化。最后一名可用管理员的 `usable` 仍是 `active && member && !suspended && !terminal && SSO ALLOWED`，不得加入初始化状态或以资料域 `profile_is_suppressed` 替代原 `terminal`。保留各操作原 SSO 核验、版本／影响摘要、近期密码与独占平台门闩。未初始化但可用的管理员能够先自助补齐资料；初始化冲突或失败不能误触发主机恢复，也不阻断按原规则授权的 `BOOTSTRAP`／`RECOVERY`。
