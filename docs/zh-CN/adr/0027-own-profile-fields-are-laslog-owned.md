# 可编辑展示字段由 LASLOG 持有

> 对应英文 ADR：[`0027-own-profile-fields-are-laslog-owned.md`](../../adr/0027-own-profile-fields-are-laslog-owned.md)

用户选择两个可选本人自助字段：显示名最多64 Unicode codepoint、纯文本简介最多500 codepoint。LASLOG独立持有，不同于不可变`(issuer,subject)`、可变SSO登录名、Minecraft身份及权限。W05-F只经BFF提供本人已入站资料。

## 后果

- 空值归null、首尾Unicode空白清理、简介换行统一LF。拒不成对surrogate/禁止控制字符/超长；HTML/Markdown不执行。
- 当前identity/login/epoch/SSO资格及未平台暂停门槛；普通自身文本不需pwdstepup，无他人target、入站角色修改。
- strong ETag/If-Match及共享profile revision防丢写，与治理变更冲突。stale不自动覆盖/重试，用户重查review。
- audit只记自改事实/结果/time，无旧新text/hash。只有own API读，账号删除/retention执行仍所属lifecycle。
- SSO仍accountidentity/loginUsername来源，不copydefault/不publicusersearch。avatar/contact/publicaudience/profilehistory另定。

## 本地证据

[W05-F](../w05-profile-contract.md)V15可选text/time、versionedAPI/currentowner/Nuxteditor。PG/BFF/browser无autoentry/Unicodebounds/sameversion/治理conflict/expiry-auditrollback/strictinput/escapedrender/clear/memorydraft已验；真实SSO-TLS及全domain删除待完，local非部署。
