# ADR-0023：V1 不要求 MFA，保留密码重新认证

2026-10-12实施：[W04-B](../w04-password-evidence-contract.md)本地发起login/strict signed900秒，无普通login-refresh捷径/业务授予，真SSO/TLS/host bootstrap恢复仍门槛，无MFA。

- 日期：2026-10-02
- 状态：产品决定已接受；依赖方重新认证接入待完成
- 英文源文档：[ADR-0023](../../adr/0023-use-password-reauthentication-without-mfa-in-v1.md)
- 修订：ADR-0003、0010、0014 的原 MFA 要求

## 决定

W07-H操作政策（用户确认2026-10-17）：创建serverban检查currentScope/reason-confirm/version/audit，无额外recentpwd；手动解封及ACCEPTappeal均须当前发起browser/login的15min SSO密码证据，reject及ownappeal submit-withdraw不额外要求。不加factor/MFA门槛，freshpwd不绕selfconflict/currentauthority。[本地契约](../w07-ban-appeal-contract.md)。

用户明确 LASLOG V1 不需要 MFA。普通登录、平台治理、初始化、恢复、身份解绑和安全调查均不要求第二因素或高等级 MFA claim；补齐 SSO MFA 不再是 V1 开发/上线依赖。

原二次认证门槛保留，改为**近期 SSO 密码认证**。密码由 SSO 收集验证，LASLOG 核对同一不可变 issuer/subject 及当前会话的认证证据。原权限、明确确认、理由、通知、审计、主机确认、一次性恢复凭证和最后管理员保护均保留。不是每次普通请求都重输密码；每条离线连接的绑定者网页确认属于另一流程。

## 接入边界

当前 SSO `amr=[pwd]`、`acr=urn:las:loa:1` 符合单因素选择，但单凭它们不能证明最近输入了密码。Token 签发/刷新、BFF 会话建立时间和确认弹窗都不是近期重新认证证据。

用户已确认近期密码认证可在 **15 分钟窗口**内跨高风险操作复用，但同一主体的不同浏览器或独立登录会话不共享窗口。会话 A 的密码认证不能满足会话 B 发起的操作；须核验当前会话的证据，不能只按主体查最近认证时间。Token 签发/刷新不重新起算窗口。

D1 仍需定义并验证证据流程、精确到期及失效规则。SSO 侧 PostgreSQL 测试已验证 OIDC `prompt=login`/`max_age`、浏览器/请求关联的密码 challenge，以及刷新不推进的签名 ID Token `auth_time` 快照。该前置能力不代表 LASLOG 本地会话隔离或新鲜度边界通过验收，依赖方实现仍待完成；已验证行为与回调/到期建议见 D1 第 7 节。

证据缺失/过期时阻止需重新认证的操作；成功认证不自动重放此前命令，用户明确再次提交，重新检查权限。不把密码或可复用凭据交给 LASLOG、主机操作员或网关。

## 影响

原 MFA 要求已替换而不是推迟。管理员继续使用独立账号，无共享默认管理员、业务密码库或仅凭认证授角色。初始化/恢复仍为受约束主机确认流程。身份/新鲜度证据和测试仍属 D1，此次文档修改不启用认证代码。
