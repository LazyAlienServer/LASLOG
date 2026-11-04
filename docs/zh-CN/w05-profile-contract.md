# W05-F 本人 LASLOG 资料

- 日期：2026-10-13
- 状态：V15持久化/opt-in BFF/本人editor本地已验；scopedvisitor/真实外部与全域lifecycle待完
- 用户确认：可选显示名最多64 Unicode codepoint、纯文本简介最多500 codepoint
- 英文：[W05-F](../w05-profile-contract.md)，依据[ADR-0027](adr/0027-own-profile-fields-are-laslog-owned.md)/profile.self.read-update/当前SSO-login限制

## 所有权、字段与 API

仅已入站visitor/member本人读取编辑，BFF导issuer/subject/login，无target/principal/role输入。unentered403不建profile/principal，suspended/terminal/SSOdenied/old epoch/ended拒绝，recovery不提供入站。普通自身文本无需近期pwd。不改SSO loginUsername/subject/Minecraft/member/admin/他人资料或公开展示。

displayName/bio独立LASLOG可选text：空/Unicodewhitespace归null、首尾strip，bio CRLF/CR→LF。name禁止ISOcontrol，bio只允许LF控制字符；unpairedUTF16surrogate拒绝。规范化后按codepoint计长，非UTF16units/bytes。无HTML/Markdown执行、remote fetch、URL-imageupload，尖括号正常文本由Vueescape。可清空，不唯一非identity-authority。

- GET `/api/v1/me/profile`→stable `{data:{principalId,displayName,bio,enteredAt,updatedAt,revision}}`，ETag`"v<revision>"`/no-store，body无变动requestId、header X-Request-Id。
- PUT同path、If-Match和`{displayName,bio,confirmed:true}`→同view/newETag。两字段必须出现可null，确认必需，unknown/coercion/targetissuer-sub不允许。

无IfMatch428、stale-weak-wildcard412 VERSION_CONFLICT、text422 VALIDATION_FAILED、malformed/missing/extra400。revision decimalstring用ResourceVersion。normalized相同是version检查后的授权no-op，保revision/time无重复successaudit。真实text变共享profilerevision+1/updateAt；同version并发最多一，治理降级revision也令旧editor冲突。

## 事务、隐私与页面

V15追加null display_name/bio/profile_updated_at，无backfill/fakeSSOalias/旧迁移。锁外query→epoch-exactobservation→BFFmarker-sid-login-epoch→sharedplatformgate→本人profilerow（edit FOR UPDATE）→version-CAS/text-time-audit。工作后SSO/login期限重查，expiry/auditfault rollback值/revision，platform减少exclusivegate。audit仅actor-action-profile-time-reason，无旧新name/bio/body/hash，ownedit/失败90d。self文本无通知、无全文snapshot/credentiallog，治理retention/lifecycle另完。

工作台明确load/edit/save，个人fields与SSOusername/UUID分开，codepoint计数/nullclear。draft仅componentmemory，无URL/storage。save freshCSRF单PUT checkedETag，无autosave-retry。conflict保draft/清version、用户明确reload再review提交；unavailable非空profile。成功提示更新checked版本；end/unmount清text/rejectlate，Vue纯textescape/mobile-largefont/keyboardlabel可用。

scopedvisitor-owningresource/publicaudience/avatar/contact/futurelifecycle-game/真实SSO-TLS另门槛，name无角色或账号lookup。

## 已执行证据——2026-10-13

**普通186+SDK105+BFF58+host7＝356零失败/错误/跳过，306PG+6Linuxnative**。F较E338新增12PG profile-upgrade/3Unicode JVM/3BFFPG。V14→V15保旧member/suspended/revision只加nulltext-time，无profile/identityseed/旧migration改。普通-host/POM-only opt-in BFF/hashversion过。

unentered不建/visitor无pwd-role编辑/normalization-noop-clear/Unicode补充字符bounds/literalmarkup/audit无text+recordtoString redact/独立账号-loginowner/suspended-terminal-denied-logout-outage-epoch/sameversionconcurrent/demotionconflict保text/auditrollback/realprofilerowwait到期completedwrite-audit rollback均过。BFF stablebody无varyingrequestid/strongETag-IfMatch/OriginCSRF/requirednullfields/numericcoercion-unknownidentity拒绝/status/SSOusername-entry不变。

前端lint/type/static **46unit+42browser/HTTP**通过。新3DTO-Unicode、1transport IfMatch-responsemetadata、5browser explicit保存/SSO分开、conflict保draft不重试、mobilecodepoint、escapedmarkup-nullclear、outage-ETagmismatch非空。缓存Chromium外部选无工作站路径；真实SSO-HTTPS/全域lifecycle另验，无productionedit/migrate/SSO启动修改/host预配。
