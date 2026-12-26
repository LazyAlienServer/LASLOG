# 平台入站与邀请兑换

[用户操作](../../../docs/zh-CN/getting-started/join-laslog.md) · [平台准入](platform-onboarding.md) · [人员初始化](people-directory-and-handle-contract.md) · [权限矩阵](permission-matrix.md)

**登录、入站、资料就绪、取得权益是四个不同的结果。** SSO 负责认证。登录、查看状态和检查邀请都不会建立社区关系；本人明确兑换有效邀请才会建立或升级关系。首位管理员与受限恢复走[主机确认](host-recovery-contract.md)，不由邀请授予。

## 现行入口

应用启用[浏览器登录](../web-security/independent-browser-session-contract.md) （`laslog.sso.enabled`）和平台入站（`laslog.onboarding.enabled`），使用匹配的会话撤销同步、发行方资格服务和外部密钥。见[运行手册](../../../docs/zh-CN/operations/runbook.md)。普通用户在 `/onboarding` 操作。管理入口 `/admin/invitations` 要求已初始化的普通平台管理员具备 `platform.invitation.manage`；恢复管理员、服务器管理员和项目角色不因此获权。

| 邀请类型 | 关系变化 | 可以附带什么 |
| --- | --- | --- |
| `BASIC_VISITOR` | 初次进入成为访客；已入站者保持原关系 | 没有附加权限 |
| `SCOPED_VISITOR` | 与基础访客邀请相同，不升级也不降级 | 1–10 项[限定资源的访客分配](scoped-invitation-contract.md) |
| `MEMBER_INVITATION` | 建立成员关系或在原主体上升级访客 | 可附 1–10 台服务器的[独立权益](../servers/member-invitation-entitlements-contract.md)，不能混入访客分配 |

签发默认 1 个名额、有效期 7 天。有效期为 1–30 个整天，名额为 1–1000；成员邀请和指定目标的邀请只能有 1 个名额。定向只接受已知本地主体的 `targetPrincipalId`。配置在创建时封存，不提供编辑入口。作用域访客邀请和附带服务器权益的成员邀请均须明确确认及发起登录内的[近期密码证明](../web-security/password-evidence-contract.md)；后者还要提供理由及已检查的服务器版本。

## API 与调用顺序

下表路径相对于 `/api/v1/`。业务 JSON 与错误遵循[通用约定](../api/common-api-contract.md)。所有 POST（包括检查）都核对精确 Origin 和本登录的 CSRF 证明，拒绝未知字段。凭据只放在请求体，不进 URL、日志或浏览器存储。

| 方法和路径 | 输入和结果 |
| --- | --- |
| `GET entry-state` | 本人的 `relationship`、`principalId`、`administrator`、`revision` 和 `initialization`。未入站是 `UNENTERED`、空 ID 和修订号、非管理员、`NOT_APPLICABLE`；查询失败不是未入站。 |
| `POST invitations/inspect` | `{token}`。返回邀请引用、类型、状态、到期、余量、是否已兑换或已是成员，以及适用的 `grants`、`memberServers`。不返回目标身份、QQ 或 `qqRequired`，不预留名额。 |
| `POST invitations/redeem` | `{token, confirmed: true}`，适用时另传逐服 `serverConsents`。**不接受 `qq`，包括 `null`**。返回 `invitationId`、`relationship`、`redeemedAt`、`repeated`、`entitlementIds` 和 `deferredState`。 |
| `GET me/invitation-redemptions/{id}` | 以邀请引用查本人的回执、状态、原因、修订号、激活截止、完成时间及适用的权益和变化项。只读，不发放或延期。 |
| `POST me/invitation-redemptions/{id}/server-consents` | `{revision, changes, confirmed: true}`。仅提交当前要求更新的全部逐服确认。保存成功后尝试激活，再读本人回执确认最终结果。 |
| `POST admin/invitations` | 必填 `kind` 与 `Idempotency-Key` 请求头。可按类型传 `targetPrincipalId`、`maxRedemptions`、`lifetimeDays`、`grants` 或 `serverEntitlements`、`confirmed`、`reason`。只有首次成功响应交付秘密。 |
| `GET admin/invitations` | 按类型、签发主体、状态、创建起止筛选并以受保护游标翻页。返回签发、用量、期限、撤销及是否有附带权益，不返回凭据。 |
| `GET admin/invitations/{id}` | 重新核权后返回管理元数据和适用范围，不返回原始凭据。 |
| `GET admin/invitations/{id}/redemptions` | 查询此邀请的人员兑换与独立激活结果。终态抑制的人员不披露主体引用或站内标识。仅有旧记录、无法确认已授来源时返回 `UNKNOWN`，不是未激活。 |
| `POST admin/invitations/{id}/revoke` | 成功为 204。已撤销时可重复确认；保留已建立的关系、历史和已授来源。 |

邀请管理先选正式成员或访客，再决定是否附加服务器权益或资源授权。首次签发的结果默认遮住邀请码，可主动显示或复制；复制文案中的入站地址只有 `/onboarding`，凭据在正文另列。关闭结果即丢弃，不写入浏览器持久存储。历史、快速查看与详情都没有再次获取凭据的操作。页面使用当前签发和撤销命令，不代替近期密码、理由、已检查版本或明确确认。

管理历史按当前登录重新核权；续页绑定登录、过滤条件和资源，改变条件后从第一页读取。已撤销的邀请可能仍保留原有到期或耗尽状态，撤销时间单独显示。`APPLIED` 只表示曾成功发放，不代表另一个业务域的授权现在有效。

## 兑换与激活

```mermaid
sequenceDiagram
    participant U as 本人
    participant I as 入站服务
    participant P as 本人资料
    participant A as 权益所属服务
    U->>I: 检查邀请，明确同意后兑换
    I->>I: 核验资格、目标、名额和适用规则
    alt 没有附带权益
        I-->>U: 提交关系与兑换回执
    else 兑换后的资料已就绪
        I->>A: 同一事务应用整组权益
        I-->>U: 成功提交后返回已激活结果
    else 资料待补齐
        I-->>U: 提交关系、原同意和待激活回执
        U->>P: 提交缺失资料
        P->>P: 先提交初始化
        P->>A: 独立尝试激活原封存组
        A->>A: 核对当前条件，整组成功或不授予
    end
    U->>I: 按邀请引用读取本人回执
    I-->>U: 当前处理结果，不是游戏准入许可
```

图示为首次有效兑换。**原兑换人重复提交只返回原关系和相应回执，不再消耗名额或恢复后来被移除的资格。** 已是成员时接受另一份可用的成员邀请，不消耗名额、不取得附带权益，也不产生新的兑换回执，`redeemedAt` 为 `null`。

- 首次及重复兑换都不收集 QQ。按兑换后的关系判定就绪；访客升为成员后即便已有 `handle` 也可能缺 QQ。缺项时从[本人资料](profile-contract.md)补齐，中断后无须原凭据或新名额。已就绪者的附带权益与兑换同一事务提交；未就绪者只记录已同意的封存范围，**不先发放再限制使用**。
- 本人回执的 `state` 为 `NONE`、`PENDING`、`APPLIED` 或 `CLOSED`。无附件不创建待激活组，兑换响应的 `deferredState` 可为空。`APPLIED` 是历史发放事实，不保证来源现在仍有效。
- `PENDING` 下，`NOT_READY` 等待就绪；`RETRY` 等待后续合资格的触发并受退避限制；`CONSENT_STALE` 仅允许本人按当前修订号重新确认变化项；`EVIDENCE_CONFLICT` 隔离待核，不按临时错误自动重试。登录或资料提交后的处理使用已有的本地有效证据，有界选取本人待办，不因普通读取轮询授权服务。
- 链接到期或名额耗尽只阻止新兑换。整组必须在最早的非空权益截止前激活，全空不额外设 TTL。明确撤销即便在链接到期或耗尽后也能关闭仍待处理的组；正常离任或临时失败不等于撤销。已生效的独立来源按自身期限和所属域规则处理。见[三个截止与撤销依据](people-backend-design.md#三只时钟撤销与权威证据)。

## 事务与故障处理

1. **调用者与期限。** 本人入站状态和本人回执使用普通登录路径。检查、兑换、管理及重新同意保留当前 SSO 资格核验。远端查询在持锁前完成；在受保护事务中核验登录、代次及适用证明后取得平台门闩。兑换锁住邀请，再核对凭据、本地主体、暂停、目标、历史兑换和当前可用性。无效授权不能降级为普通读取。
2. **签发。** 凭据由邀请 UUID 和 256 位随机值组成，仅存密钥标识及分域 HMAC-SHA256，引用期间保留所需旧密钥。按管理员和幂等键串行，24 小时回执绑定规范化内容和附带范围。相同请求重放先核权，只回元数据和 `token: null`；内容冲突或已过期的保留键拒绝。丢失首次响应时先核实记录，再按需撤销并明确新签发。
3. **原子效果。** 关系、唯一兑换记录、名额、当次授予或待激活证据、审计和必要通知意图同事务提交。最后一个名额只能由一个主体取得。提交前重核期限及所属域约束；必要写入失败整体回滚。通知意图按收件人去重，后续投递失败不撤销兑换。成功审计保留两个日历年，拒绝或不可用尝试另事务记录 90 天；不记录凭据或请求正文。
4. **恢复。** 目标不符、凭据无效或不可用为 `404 INVITATION_UNAVAILABLE`；适用的有效链接跨过截止为 `410 INVITATION_EXPIRED`。拒绝访问与资格不可用分别处理，不能把 503 当成拒绝或成功。结果未知时先查本人状态和原回执，勿自动重放。备份恢复的待激活清理见[恢复手册](../../../docs/zh-CN/operations/recovery.md#阶段一人员资料与邀请权益)。

[历史实现与验证范围](../implementation/platform/history-through-v70.md)不作为现行接口示例。
