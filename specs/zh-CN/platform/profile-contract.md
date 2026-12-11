# LASLOG 资料、头像与成员联系方式

- 显示名、简介、可选头像与私人 QQ 联系方式由 LASLOG 管理；展示只向合资格的会话开放。
- 依据：[ADR-0027](../adr/0027-own-profile-fields-are-laslog-owned.md)、[平台入站](platform-onboarding.md)、[权限矩阵](permission-matrix.md)及当前 SSO、登录和平台门槛。

## 所有权、字段与 API

仅当前已入站访客或成员可以读取、编辑本人 LASLOG 资料。BFF 从当前登录导出 issuer、subject 与登录引用，写入不接受目标主体或角色。未入站返回 403，不创建主体或资料；暂停、可信终态、SSO 拒绝、旧 epoch 或已结束登录不可用。恢复权限不等于入站。自助写入不额外要求近期密码，不改 SSO、Minecraft 身份或权限。

显示名（64 个 Unicode 码点）与简介（500 个）均为独立可选纯文本。空白归 null，移除首尾 Unicode 空白，简介的 CRLF/CR 统一为 LF；显示名拒绝 ISO 控制字符，简介只允许其中的 LF。拒绝不成对 UTF-16 代理项，按规范化后的码点计数。Vue 按字面转义展示，不解释 HTML 或 Markdown；显示名不唯一，也不是身份或授权依据。

- GET `/api/v1/me/profile` → `{data:{principalId,displayName,bio,enteredAt,updatedAt,revision,hasAvatar,qq,qqRequired}}`，强 ETag `"v<revision>"` 和 no-store；`X-Request-Id` 支持请求追踪。
- PUT同path、If-Match和`{displayName,bio,confirmed:true}`→同view/newETag。两字段必须出现可null，确认必需，unknown/coercion/targetissuer-sub不允许。
- PUT `/api/v1/me/profile/contact` 使用同一强 `If-Match`，传 `{qq,confirmed:true}`，返回本人资料和 ETag。`qq` 为 null 或 5–12 位 ASCII 数字字符串，首位不能为 0。`qqRequired` 表示当前为成员；旧成员缺号只提示补填，不阻止编辑展示资料，不要求重兑。成员有号码后不能清空；访客可免填、自愿填写或清除。QQ 仅用于成员联络，自报而非验证归属，不绑定账号、不按号码查询、不授予权限。
- PUT `/api/v1/me/profile/avatar?size=N&confirmed=true` 传准确长度的原始 `application/octet-stream` 字节；DELETE `/api/v1/me/profile/avatar` 传 `{confirmed:true}`。两者使用同一强 If-Match，返回本人资料和 ETag；全部写入检查精确同源 Origin 和当前会话 CSRF。
- GET `/api/v1/me/profile/avatar` 或 `/api/v1/profiles/{principalId}/avatar` 通过授权后读取当前 PNG。只收最大 2 MiB、单边 2048 像素、总计 4,194,304 像素的静态 JPEG/PNG；居中裁切为 256×256、最大 320 KiB PNG，不保留原图、原名或来源元数据。没有远程图、头像历史或公开签名链接。上传超限 413 `FILE_LIMIT_EXCEEDED`，无效图片/字节 422 `IMAGE_NOT_DISPLAYABLE` / `FILE_CONTENT_INVALID`，槽位耗尽 503 `FILE_TRANSFER_BUSY`。
- GET `/api/v1/profiles/{principalId}` 返回 `{data:{hasAvatar,displayName?,bio?}}`。当前合资格成员可读合资格已入站目标的显示名、简介和头像；访客看他人只返回 `hasAvatar`（**省略两个文本键**），可读头像。该路由可以向本人提供展示文本，但始终不返回 QQ。简介默认供成员读取，不设隐藏开关，不提供匿名、公开资料或人物目录。目标仍须通过当前账号、平台、暂停和可信终态检查；目标缺失或不可用按通用 404 处理（匿名可能先被登录边界拒绝）。图片为 `image/png`，private/no-store 和 `nosniff`。
- POST `/api/v1/admin/members/{principalId}/contact` 传 `{reason,confirmed:true}`，返回 `{data:{qq}}`。查阅人须拥有当前 `platform.membership.manage` 和发起登录内近期密码，精确 Origin 和会话 CSRF 仍适用。只查已知且当前合资格成员；填写不超过 512 码点的单行非空联络理由，不写号码或其他个人资料。成功披露（含未填写）与最小 `MEMBER_CONTACT_READ` 审计一起提交，仅保固定目的 `MEMBER_CONTACT`，不记理由原文、号码或哈希；不向列表、普通管理元数据、展示页或通知增加 QQ。

无IfMatch428、stale-weak-wildcard412 VERSION_CONFLICT、text422 VALIDATION_FAILED、malformed/missing/extra400。revision decimalstring用ResourceVersion。normalized相同是version检查后的授权no-op，保revision/time无重复successaudit。真实text变共享profilerevision+1/updateAt；同version并发最多一，治理降级revision也令旧editor冲突。

## 事务、隐私与页面

V15 增加可空的文本与更新时间字段，保留原成员关系、暂停状态及修订号；不回填资料，不虚构 SSO 别名，不复制外部身份或修改先前迁移。锁外查询当前账号 → 锁内校验 epoch 与完整观测 → BFF 标记、sid、登录与 epoch → 共享平台门闩 → 本人资料行（编辑使用 `FOR UPDATE`）→ 版本检查与 CAS、文本、时间及审计。工作结束后重查 SSO 与登录期限；到期或审计失败会回滚数据及修订号。平台减权用独占门闩。自助编辑审计只记录稳定的操作者、动作、资料引用、时间和原因，不记新旧名称、简介、正文或哈希，证据保留 90 天。原生／JVM 记录的 `toString` 隐去个人文本。自助编辑不发送通知，不保留全文快照，也不记录凭据。受控保留和删除遵循各自的生命周期规则。

工作台明确load/edit/save，个人fields与SSOusername/UUID分开，codepoint计数/nullclear。draft仅componentmemory，无URL/storage。save freshCSRF单PUT checkedETag，无autosave-retry。conflict保draft/清version、用户明确reload再review提交；unavailable非空profile。成功提示更新checked版本；end/unmount清text/rejectlate，Vue纯textescape/mobile-largefont/keyboardlabel可用。

头像先在本地预览，再明确上传、换图或确认移除，未设置使用通用图标。`/profiles/{principalId}` 只分享地址，不分享权限。管理员查阅在已确认的成员检查里独立操作；结果仅存在当次面板内存，关闭、失权、切换目标即清除。QQ、凭据不入 URL、浏览器持久存储或日志，服务或浏览器故障不等于资料或号码不存在。

头像 PNG 与私人联系方式在业务 PostgreSQL 中持有，不进入共享文件库存。降级或暂停不擦除；可信终态及已验证抑制根恢复会擦除展示文本、头像和联系方式，已传给获权客户端的内容无法收回。参见[运维恢复](../../../docs/zh-CN/operations/recovery.md#核对配对备份并恢复)。

重新开放流量前须核验抑制结果。本地资料验证不等于真实 SSO、HTTPS、全域生命周期或生产部署验收。

## 阶段一修订（ADR-0039）

本节取代上文 V71 中与人员初始化、头像及联系方式披露冲突的规则，见[人员身份、目录与资料披露契约](people-directory-and-handle-contract.md)与[后端设计](people-backend-design.md)。

- **必要 `@handle` 与统一人员初始化**：`@handle` 是新增的必要、唯一 LASLOG 站内标识（同 `issuer` 大小写不敏感唯一、规范小写 ASCII、首次设置后不可清空、30 天冷却按 V1 宿主机 UTC 在写锁事务内判定；本人资料仅返不可变 UTC 下次可改时间，以保持强 ETag 稳定）。`displayName` 选填、可清空，未设时显示 `@handle`；头像与简介选填。初次 QQ 采集只在初始化，正式成员必填且不可清空，访客选填可清空；升级保留已存资料并只补缺项，无需重兑。待初始化仍可用本人资料／初始化／通知／安全操作，不隐式撤销既有关系与授权。
  - `PUT /api/v1/me/profile/initialization` 统一补齐缺项，`PUT /api/v1/me/profile/handle` 更改当前 handle。已就绪访客可在前者首填或重新填写选填 QQ，不回到待初始化；已有 QQ 按本人资料规则更新，访客可清空。兑换不承担任何首填路径。
- **QQ 成员可见与特殊治理查阅分轨**：仅合资格且已初始化的正式成员可在单人详细资料中读取本地正常、已初始化的正式成员 QQ，不加近期密码、理由或专门治理审计；社区目录、普通业务摘要不返回 QQ。访客自愿填写或降级保留的 QQ 不在普通详情披露。`POST /api/v1/admin/members/{principalId}/contact` 保留暂停或待初始化等普通详情不可读的非终态成员的特殊治理查阅，调用者仍须是已初始化且合资格的普通治理管理员，符合 `platform.membership.manage`、发起登录内近期密码、理由、确认与 `MEMBER_CONTACT_READ` 最小审计；不授予查阅访客 QQ 的新权限。
- **收紧访客与 `principalId` 直读边界**：社区目录、`GET /api/v1/profiles/@{handle}`、`GET /api/v1/profiles/{principalId}` 及 `GET /api/v1/profiles/{principalId}/avatar` 统一归属社区人员查询，仅向已初始化的合资格正式成员开放（访客返 403；本人仍用 `/api/v1/me/profile` 与 `/api/v1/me/profile/avatar`）。访客仅在双侧授权的业务响应中读取必要人员摘要；作用域缩略头像须在同一授权快照验证资源读权及目标关联，复用资料投影、底层读取与预算，不保留 V71 的访客无作用域直读。
- **移除目标实时 SSO 核验与分离调用者错误**：社区人员查询、头像读取与特殊治理 QQ 查阅均不再逐目标实时查询 SSO `service-access`，改为基于 LASLOG 本地状态核验（SSO `ACCOUNT_FROZEN`／`DELETION_PENDING` 不再隐藏资料或阻断查阅；仅 LASLOG 暂停、待初始化与 `profile_is_suppressed` 终态抑制按场景生效）。调用者自身 401／403／503 错误在查目标前真实返回，仅目标侧状态按入口折叠为 404。生产环境必须启用 [SSO 后台对账](../web-security/sso-reconciliation-contract.md) 并修复终态主体占用对账容量。
- **双规格头像先回填后开放与前置预算控制**：`profile_avatars` 同表存储 256×256 标准图与 64×64 缩略图，事务外解码与双尺寸重编码，短事务原子更新并同步纳入终态擦除与恢复重放；**先完成存量缩略图批量回填与校验再开放缩略图读取，不引入长期回退标准图机制**；读取与上传路径的并发额度、单主体限额及内存缓冲／解码预算必须在分配内存、读库或解码之前取得，DB 读取并发严格低于连接池容量且等待时不持事务，全路径确定性释放。
