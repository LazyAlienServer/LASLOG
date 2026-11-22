# LASLOG 资料、头像与成员联系方式

- V15 引入本人显示名与简介；V71 增加可选头像、受当前会话保护的展示页和私人 QQ 联系方式。
- 依据：[英文](../w05-profile-contract.md)、[ADR-0027](adr/0027-own-profile-fields-are-laslog-owned.md)、[平台入站](platform-onboarding.md)、[权限矩阵](permission-matrix.md)及当前 SSO、登录和平台门槛。

## 所有权、字段与 API

仅当前已入站访客或成员可以读取、编辑本人 LASLOG 资料。BFF 从当前登录导出 issuer、subject 与登录引用，写入不接受目标主体或角色。未入站返回 403，不创建主体或资料；暂停、可信终态、SSO 拒绝、旧 epoch 或已结束登录不可用。恢复权限不等于入站。自助写入不额外要求近期密码，不改 SSO、Minecraft 身份或权限。

显示名（64 个 Unicode 码点）与简介（500 个）均为独立可选纯文本。空白归 null，移除首尾 Unicode 空白，简介的 CRLF/CR 统一为 LF；显示名拒绝 ISO 控制字符，简介只允许其中的 LF。拒绝不成对 UTF-16 代理项，按规范化后的码点计数。Vue 按字面转义展示，不解释 HTML 或 Markdown；显示名不唯一，也不是身份或授权依据。

- GET `/api/v1/me/profile` → `{data:{principalId,displayName,bio,enteredAt,updatedAt,revision,hasAvatar,qq,qqRequired}}`，强 ETag `"v<revision>"` 和 no-store；`X-Request-Id` 支持请求追踪。
- PUT同path、If-Match和`{displayName,bio,confirmed:true}`→同view/newETag。两字段必须出现可null，确认必需，unknown/coercion/targetissuer-sub不允许。
- PUT `/api/v1/me/profile/contact` 传 `{qq,confirmed:true}`，返回本人资料和 ETag。`qq` 为 null 或 5–12 位 ASCII 数字字符串，首位不能为 0。`qqRequired` 表示当前为成员；旧成员缺号只提示补填，不阻止编辑展示资料，不要求重兑。成员有号码后不能清空；访客可免填、自愿填写或清除。QQ 仅用于成员联络，自报而非验证归属，不绑定账号、不按号码查询、不授予权限。
- PUT `/api/v1/me/profile/avatar?size=N&confirmed=true` 传准确长度的原始 `application/octet-stream` 字节；DELETE `/api/v1/me/profile/avatar` 传 `{confirmed:true}`。两者使用同一强 If-Match，返回本人资料和 ETag；全部写入检查精确同源 Origin 和当前会话 CSRF。
- GET `/api/v1/me/profile/avatar` 或 `/api/v1/profiles/{principalId}/avatar` 通过授权后读取当前 PNG。只收最大 2 MiB、单边 2048 像素、总计 4,194,304 像素的静态 JPEG/PNG；居中裁切为 256×256、最大 320 KiB PNG，不保留原图、原名或来源元数据。没有远程图、头像历史或公开签名链接。上传超限 413 `FILE_LIMIT_EXCEEDED`，无效图片/字节 422 `IMAGE_NOT_DISPLAYABLE` / `FILE_CONTENT_INVALID`，槽位耗尽 503 `FILE_TRANSFER_BUSY`。
- GET `/api/v1/profiles/{principalId}` 返回 `{data:{hasAvatar,displayName?,bio?}}`。当前合资格成员可读合资格已入站目标的显示名、简介和头像；访客看他人只返回 `hasAvatar`（**省略两个文本键**），可读头像。该路由可以向本人提供展示文本，但始终不返回 QQ。简介默认供成员读取，不设隐藏开关，不提供匿名、公开资料或人物目录。目标仍须通过当前账号、平台、暂停和可信终态检查；目标缺失或不可用按通用 404 处理（匿名可能先被登录边界拒绝）。图片为 `image/png`，private/no-store 和 `nosniff`。
- POST `/api/v1/admin/members/{principalId}/contact` 传 `{reason,confirmed:true}`，返回 `{data:{qq}}`。查阅人须拥有当前 `platform.membership.manage` 和发起登录内近期密码，精确 Origin 和会话 CSRF 仍适用。只查已知且当前合资格成员；填写不超过 512 码点的单行非空联络理由，不写号码或其他个人资料。成功披露（含未填写）与最小 `MEMBER_CONTACT_READ` 审计一起提交，仅保固定目的 `MEMBER_CONTACT`，不记理由原文、号码或哈希；不向列表、普通管理元数据、展示页或通知增加 QQ。

无IfMatch428、stale-weak-wildcard412 VERSION_CONFLICT、text422 VALIDATION_FAILED、malformed/missing/extra400。revision decimalstring用ResourceVersion。normalized相同是version检查后的授权no-op，保revision/time无重复successaudit。真实text变共享profilerevision+1/updateAt；同version并发最多一，治理降级revision也令旧editor冲突。

## 事务、隐私与页面

V15追加null display_name/bio/profile_updated_at，无backfill/fakeSSOalias/旧迁移。锁外query→epoch-exactobservation→BFFmarker-sid-login-epoch→sharedplatformgate→本人profilerow（edit FOR UPDATE）→version-CAS/text-time-audit。工作后SSO/login期限重查，expiry/auditfault rollback值/revision，platform减少exclusivegate。audit仅actor-action-profile-time-reason，无旧新name/bio/body/hash，ownedit/失败90d。self文本无通知、无全文snapshot/credentiallog，治理retention/lifecycle另完。

工作台明确load/edit/save，个人fields与SSOusername/UUID分开，codepoint计数/nullclear。draft仅componentmemory，无URL/storage。save freshCSRF单PUT checkedETag，无autosave-retry。conflict保draft/清version、用户明确reload再review提交；unavailable非空profile。成功提示更新checked版本；end/unmount清text/rejectlate，Vue纯textescape/mobile-largefont/keyboardlabel可用。

头像先在本地预览，再明确上传、换图或确认移除，未设置使用通用图标。`/profiles/{principalId}` 只分享地址，不分享权限。管理员查阅在已确认的成员检查里独立操作；结果仅存在当次面板内存，关闭、失权、切换目标即清除。QQ、凭据不入 URL、浏览器持久存储或日志，服务或浏览器故障不等于资料或号码不存在。

头像 PNG 与私人联系方式在业务 PostgreSQL 中持有，不进入共享文件库存。降级或暂停不擦除；可信终态及已验证抑制根恢复会擦除展示文本、头像和联系方式，已传给获权客户端的内容无法收回。参见[运维恢复](../backend-delivery/operations-runbook.zh-CN.md#备份恢复前向修复)。

## 历史 W05-F 证据——2026-10-13（仅 V15 文本）

**普通186+SDK105+BFF58+host7＝356零失败/错误/跳过，306PG+6Linuxnative**。F较E338新增12PG profile-upgrade/3Unicode JVM/3BFFPG。V14→V15保旧member/suspended/revision只加nulltext-time，无profile/identityseed/旧migration改。普通-host/POM-only opt-in BFF/hashversion过。

unentered不建/visitor无pwd-role编辑/normalization-noop-clear/Unicode补充字符bounds/literalmarkup/audit无text+recordtoString redact/独立账号-loginowner/suspended-terminal-denied-logout-outage-epoch/sameversionconcurrent/demotionconflict保text/auditrollback/realprofilerowwait到期completedwrite-audit rollback均过。BFF stablebody无varyingrequestid/strongETag-IfMatch/OriginCSRF/requirednullfields/numericcoercion-unknownidentity拒绝/status/SSOusername-entry不变。

前端lint/type/static **46unit+42browser/HTTP**通过。新3DTO-Unicode、1transport IfMatch-responsemetadata、5browser explicit保存/SSO分开、conflict保draft不重试、mobilecodepoint、escapedmarkup-nullclear、outage-ETagmismatch非空。缓存Chromium外部选无工作站路径；真实SSO-HTTPS/全域lifecycle另验，无productionedit/migrate/SSO启动修改/host预配。
