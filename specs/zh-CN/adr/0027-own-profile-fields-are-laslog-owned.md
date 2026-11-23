# 可编辑展示字段由 LASLOG 持有

> 对应英文 ADR：[`0027-own-profile-fields-are-laslog-owned.md`](../../adr/0027-own-profile-fields-are-laslog-owned.md)

LASLOG 独立持有可选显示名（64 个 Unicode 码点）、纯文本简介（500 个）、可选上传头像，以及分开保存的私人 QQ。它们不改变不可变 `(issuer,subject)`、可变 SSO 登录名、Minecraft 身份或权限。

## 后果

- 空值归null、首尾Unicode空白清理、简介换行统一LF。拒不成对surrogate/禁止控制字符/超长；HTML/Markdown不执行。
- 当前身份、登录、epoch、SSO 资格有效且平台未暂停才可使用。已入站成员按已知 LASLOG 主体引用查看合资格资料的显示名、简介和头像；已入站访客仅可看他人头像。无匿名资料或隐藏简介开关。本人修改不追加近期密码，不能替他人编辑、改身份或角色。
- strong ETag/If-Match及共享profile revision防丢写，与治理变更冲突。stale不自动覆盖/重试，用户重查review。
- QQ 自报，只用于成员联络，不验证归属。首次成员入站或访客升为成员需要 QQ，可复用已填号码；旧成员只提示补填，不要求重兑、不阻止其他编辑；访客免填。仅本人及当前获权的成员联络管理员可见，后者须明确确认、提供理由及发起登录内近期密码，查阅与最小审计一起提交。
- 审计记录操作事实/结果，不记个人值、图片字节、哈希或联络理由原文。可信终态抑制擦除已存资料；降级和暂停只限制访问。不做公开查询、远程图片或资料历史。详见[资料契约](../platform/profile-contract.md)。

## 历史 V15 本地证据

[W05-F](../platform/profile-contract.md)V15可选text/time、versionedAPI/currentowner/Nuxteditor。PG/BFF/browser无autoentry/Unicodebounds/sameversion/治理conflict/expiry-auditrollback/strictinput/escapedrender/clear/memorydraft已验；真实SSO-TLS及全domain删除待完，local非部署。
