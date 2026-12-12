# 登录、加入社区与业务授权

[用户操作](../../../docs/zh-CN/getting-started/join-laslog.md) · [浏览器登录协议](bff-runtime-contract.md) · [权限矩阵](../platform/permission-matrix.md)

## 哪一步决定能否操作？

| 问题 | 判断依据 | 不能据此推断 |
| --- | --- | --- |
| 这是哪个账号？ | BFF 验证 OIDC 签名、发行方、受众、时间、state、nonce 和 PKCE。稳定身份是 `(issuer, sub)`。 | 用户名、QQ、Minecraft UUID 或请求正文不能代替主体。 |
| 账号能否使用 LASLOG？ | 初登及要求当前资格的操作，核对 SSO 权威状态。独立模式下普通操作按已提交的本地状态判断。 | 有访问令牌不表示资格有效；身份服务不可用不等于账号已被拒绝。 |
| 这个人是否已加入？ | 看 LASLOG 的成员或访客关系，并另查资料是否已初始化。 | SSO 回调不创建成员、分配角色、兑换邀请或绑定游戏身份。 |
| 本次操作是否允许？ | 资源所属服务在当前事务内核对角色、作用域、限制、版本和截止时间。 | 页面可见、过去的授权解释和密码验证都不是一次可复用的许可。 |

未加入的人可以完成登录、查看本人加入状态、检查和兑换适用邀请、退出。完成资料初始化前，普通业务继续受限。机器网关使用专用服务身份，不能借用浏览器 Cookie。

## 账号状态何时需要重新核对？

- **旧模式：**受保护操作使用仍有效的 SSO 资格观测。
- **独立模式：**[按操作分类](independent-browser-session-contract.md#状态撤销与权限)。例如，普通本人资料或社区读取不因 SSO 暂时失联而一律失败；邀请兑换、管理权限变更及依赖平台继承权的操作仍须核对当前资格。已知限制不能因断连被忽略。
- **游戏连接：**浏览器状态不证明游戏准入。新入服与转服逐目标检查；[失联时已有连接](../adr/0037-preserve-established-gameplay-during-laslog-outages.md)和新请求分别处理。

资格查询使用独立机密客户端，调用 `GET /internal/v1/principals/{subject}/service-access`，不使用用户访问令牌。响应禁止缓存，核对 `issuer`、`subject`、`decision`、`reason`、`stateEpoch`、`stateVersion` 和 `changedAt`。未知主体是明确拒绝（`PRINCIPAL_NOT_FOUND`、版本 0），不是永久删除证据。未知格式、凭据错误或无法完成必需核验时，返回 `503 SSO_STATE_UNAVAILABLE`。

新鲜度从查询发起时起算，最多一分钟，锁等待或迟到响应不续期。只在相同发行方、主体和代次内比较版本。低版本不能覆盖新拒绝，同版本事实冲突、陌生代次或证据不完整时不能继续按原资格放行。普通重试不能解除恢复屏障。具体顺序见[安全屏障](sso-security-fence-contract.md)、[周期对账](sso-reconciliation-contract.md)和[独立登录恢复](../../../docs/zh-CN/operations/independent-browser-sessions.md)。

## 邀请如何生效？

1. 检查邀请只展示当前接收者可以核对的内容。打开链接、登录回调和游戏确认都不能代替明确兑换。
2. 兑换时核对当前账号、来源、CSRF、邀请对象、类型、名额、期限和已有关系。以稳定主体和邀请为单位防止重复消耗。已是成员时不消耗成员邀请。
3. 在同一事务中提交成员或访客关系、兑换记录、所用名额及必要审计和通知。需要延后激活时记录待处理内容，而不是提前授予权限。重复请求不延长访问或复活已结束的来源。
4. 若资料未齐，按照[人员初始化规则](../platform/people-directory-and-handle-contract.md)补齐。之后重新核对[成员邀请附带的服务器权限](../servers/member-invitation-entitlements-contract.md)或[限定范围访客授权](../platform/scoped-invitation-contract.md)。关系已建立不等于附带权限已生效。

## 重新验证密码与退出

[近期密码证据](password-evidence-contract.md)只属于发起验证的本地登录，自 SSO 实际验证密码起最多 15 分钟。不得按用户名或主体跨浏览器复用。初始化与恢复还需要[主机确认](../platform/host-recovery-contract.md)，不增加 MFA 要求，不自动重放原命令。

[重启后重新登录](../adr/0024-reauthenticate-local-browser-sessions-after-initial-backend-restarts.md)适用于两种模式。普通退出、精确会话撤销、账号限制和 SSO 全局退出各自有独立范围，详见[会话与撤销](security-state-contract.md)。
