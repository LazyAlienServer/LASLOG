# 要求访客内容双侧授权

> 对应英文 ADR：[`0018-require-two-sided-visitor-content-authorization.md`](../../adr/0018-require-two-sided-visitor-content-authorization.md)

## 决策

访客读取受保护内容必须同时满足：内容所有者/管理者开启访客准入，以及平台管理员签发且仍有效的匹配 Visitor Access Assignment。缺少任一侧默认拒绝。

## 关键后果

- W07-I（2026-10-17）安装仅支持 `server.access.qualify` 的真实 SERVER owner。Registry／目录／授权／邀请／解释逐能力检查可用性，注册 SERVER 不会启用 `server.content.read`。资格不提供内容准入或 Minecraft ALLOW。内容受众／API／页面执行仍待实现；下文所有 owner 缺席的证据为历史。

- `platform.content.read` 属于平台成员能力，永不授予访客。
- 项目负责人控制项目准入；个人作品所有者控制作品准入；公告/投票管理者控制单条受众；平台管理员控制具体访客、作用域和到期时间。
- 内容读取不产生投票或服务器资格；`poll.vote`、`server.access.qualify` 都必须独立配置和判定，资格也不等于白名单。

## 本地基础证据——2026-10-13

[W05-G](../platform/visitor-assignment-contract.md)individualscope records，SSO-login-profile/sharedgate/resourceowner lifecycle-admission/effectiveassignment与operation同tx，broadchildstorage导scope/directkey精确resource/pollvote另read，工作后重time-resource。admin-expiry收缩registeredownerhook/overlap-terminalnonrevival。[W05-H](../platform/scoped-invitation-contract.md)只经明确原子兑换将sealed admin快照建为独立治理assignment，不绕过contentadmission/poll read-vote分离/whitelist资格，重复不续terminalgrant。PGfixture非productioncontent，真实各domain/APIpageowner仍待，runtimecatalog不可用不授fakeUUID；外部验收另完。

[W06-C](../platform/authorization-catalog-contract.md)校验7定义与共享目录一致、复用visitor谓词解释currentpath。missing-inaccessible-closed-unmatched同安全拒绝无私有scope/version；absentowner不可用。positive scope来自actualchildstorage，poll.vote含独立readproof/deadline/version，保later overlap。CANDIDATE不绕content-eligibility-business执行；planned membership不可用，visitor-only路径不替代资源领域继承。
