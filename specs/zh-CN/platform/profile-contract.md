# LASLOG 资料、头像与成员联系方式

[用户操作](../../../docs/zh-CN/account/profile-and-notifications.md) · [人员目录与初始化](people-directory-and-handle-contract.md) · [权限矩阵](permission-matrix.md) · [ADR-0039](../adr/0039-laslog-people-directory-handles-and-local-profile-disclosure.md)

## 谁可以看什么

身份由当前登录确定，不能通过请求体选择本人身份。稳定业务关联使用 `principalId`；站内名、昵称、SSO 登录名与 Minecraft 身份不能替代它。知道链接或 UUID 不授予权限。

| 读取场景 | 调用者和目标 | 披露范围 |
| --- | --- | --- |
| 本人资料 `GET /api/v1/me/profile` | 当前已入站、未暂停的本人，含待初始化成员和访客 | 本人可编辑字段、关系所需的 `qqRequired`、版本及改名时间。未入站返回 403，不自动建档。 |
| 社区目录 `GET /api/v1/people` | 合资格且已初始化的正式成员；同发行方、本地正常且已初始化的成员与访客可被找到 | `principalId`、`handle`、`displayName`、`relationship`、`administrator`、`hasAvatar`。数字页返回当前筛选的授权总数，可含获准的正式成员行活动；原游标页投影不变。两者均不含简介、游戏绑定或 QQ。 |
| 社区详情 `GET /api/v1/profiles/{selector}` | 同目录。`selector` 是本地 UUID 或当前 `@handle` | 增加 `bio`；只有正常且已初始化的正式成员目标才披露 `qq`。不要求专门的近期密码、理由或治理审计。 |
| 平台治理 `GET /api/v1/admin/people` | 已初始化且有权的普通管理员；包含已暂停及待初始化的非终态主体 | 增加访问与初始化状态，不批量返回 QQ。管理员标签只表示本地有效任命，不代表实时治理资格。 |
| 业务人员摘要 | 所属模块按资源范围、当前读权及人员关联决定 | 仅随已授权业务返回所需字段。无通用查人接口，不带 QQ、简介或 SSO 状态。 |

**访客可以被发现，但不能直接查询社区目录、他人资料或社区头像。** 访问自己的资料用本人入口。调用者认证、资格、未初始化或依赖故障按真实原因返回 401、403 或 503；只有目标不可披露（含旧名称、跨发行方、暂停、待初始化及终态抑制）才在社区详情返回 404。

普通资料、社区查询与治理操作按[独立浏览器会话的操作分类](../web-security/independent-browser-session-contract.md#状态撤销与权限)核验调用者。以上读取不逐目标查询 SSO；目标 `ACCOUNT_FROZEN`、`DELETION_PENDING` 不直接隐藏资料，也不证明本人仍可登录。生产必须运行[后台对账](../web-security/sso-reconciliation-contract.md)，覆盖非活跃主体并排除已终态主体。

## 所有权、字段与 API

`GET /api/v1/me/profile` 在 `data` 中返回 `principalId`、`handle`、`handleChangeAvailableAt`、`displayName`、`bio`、`enteredAt`、`updatedAt`、`revision`、`hasAvatar`、`qq` 和 `qqRequired`。使用强 ETag `"v<revision>"`、`no-store` 与 `X-Request-Id`；修订号是十进制字符串。

所有本人写操作使用当前会话、精确同源 Origin、CSRF、同一资料的强 `If-Match` 和明确确认，无需额外近期密码。成功返回本人资料及对应 ETag。以下路径相对于 `/api/v1/me/profile`。

| 方法与路径 | 输入和约束 |
| --- | --- |
| `PUT /initialization` | `confirmed: true` 与需要补齐的 `handle`、`displayName`、`qq`。成员必须有站内名和有效 QQ，访客必须有站内名。已就绪访客也可补填缺失的选填 QQ，不重开初始化。已有名称不能在此改名。 |
| `PUT /handle` | `{handle, confirmed: true}`。首次设置后不可清空。本人首次设置和每次成功变更后均须满 30 天才能再改。 |
| `PUT` 本人资料本身 | `{displayName, bio, confirmed: true}`。两个文本键都必需，值可为 `null`。不接受代改目标、角色或额外字段。 |
| `PUT /contact` | `{qq, confirmed: true}`。只维护已有号码。成员不可清空，访客可传 `null` 清除；首次或清除后重新填写走 `/initialization`。 |
| `PUT /avatar?size=N&confirmed=true` | 原始 `application/octet-stream`，`N` 为准确字节数。 |
| `DELETE /avatar` | `{confirmed: true}`。同时清除标准图和缩略图。 |

- `handle` 为 3–32 个 ASCII 字母、数字或分隔符，首尾须为字母或数字，分隔符 `-`、`_` 不能连续。以小写保存，同一发行方内唯一，保留词不可用。`handleChangeAvailableAt` 是固定 UTC 时间，不是随请求变化的布尔值。冷却在锁内判定并在提交前复核。历史名只允许本人冷却后改回，改回前旧链接不重定向。可信终态擦除后名称可被其他人使用。
- 显示名（64 个 Unicode 码点）与简介（500 个）均为独立可选纯文本。空白归 null，移除首尾 Unicode 空白，简介的 CRLF/CR 统一为 LF；显示名拒绝 ISO 控制字符，简介只允许其中的 LF。拒绝不成对 UTF-16 代理项，按规范化后的码点计数。Vue 按字面转义展示，不解释 HTML 或 Markdown；显示名不唯一，也不是身份或授权依据。
- 昵称未设置时展示 `@handle`，不把回退值写回资料。QQ 是首位非 0、5–12 位 ASCII 数字的字符串；仅供联络，不验证归属、不绑定账号、不据此查人或授予资格。邀请兑换不采集 QQ。

## 特殊治理查阅

`POST /api/v1/admin/members/{principalId}/contact` 使用 `{reason, confirmed: true}`。查阅者须为已初始化、当前具备 `platform.membership.manage` 的普通平台管理员，具有发起登录内 15 分钟近期密码证明，满足 Origin 与 CSRF 校验。理由须为非空单行文本，最多 512 个 Unicode 码点，不写号码或个人资料。

目标必须为同发行方未被终态抑制且已登记号码的成员，可包括已暂停或待初始化者，不包括访客和已降级者。目标不可查或缺号返回 404，不作为普通详情的自动回退。成功披露 `data.qq` 与 `MEMBER_CONTACT_READ` 最小审计同事务，只记固定目的 `MEMBER_CONTACT`，不记理由、号码或哈希。结果仅在当次面板内存中保留，关闭、切换或失权时清除。

## 头像与资源预算

- 本人读 `GET /api/v1/me/profile/avatar` 或 `GET /api/v1/me/profile/thumbnail`。社区读 `GET /api/v1/profiles/{principalId}/avatar` 或 `GET /api/v1/profiles/{principalId}/thumbnail`，只能用 UUID。响应为 `image/png`，使用 `private, no-store` 和 `nosniff`。
- 访客只可在已授权的作品或具名投票场景读取关联人员的 64×64 缩略图。资源读权、人员关联、抑制状态和取图在同一受保护读取中成立。撤权提交后拒绝新读取；已获准的在途响应可以完成。见[作用域与并发约束](people-backend-design.md)。
- 输入为静态 JPEG 或 PNG，最多 2 MiB、单边最多 2048 像素、总计最多 4,194,304 像素。事务外居中裁切并重编码，256×256 标准 PNG 最多 320 KiB，64×64 缩略 PNG 最多 24 KiB。`profile_avatars` 同表原子更新、共享版本；不保存原图、文件名、来源元数据或历史，不提供公开签名地址。存量缩略图须先回填验证，不能长期回退标准图。
- 在读库、分配缓冲或解码前取得对应的进程、主体和内存额度。读库并发低于连接池容量；不持有数据库事务等待额度或网络写出，所有退出路径释放资源。超限为 413 `FILE_LIMIT_EXCEEDED`，内容或长度不合法为 422 `IMAGE_NOT_DISPLAYABLE` 或 `FILE_CONTENT_INVALID`，过载为 503 `FILE_TRANSFER_BUSY`。

## 事务、隐私与页面

1. 平台共享门闩保护资料操作，平台减权使用独占门闩。编辑锁定本人行（`FOR UPDATE`），检查版本并条件更新；资料、关系变动可能使旧编辑器失效。实际变更推进共享修订号和更新时间。同版本并发至多一次有效变更；规范化后的相同文本或同名请求也要检查版本，但不刷新冷却或追加重复成功审计。
2. 缺少 `If-Match` 为 428；过期、仅弱匹配或通配符为 412 `VERSION_CONFLICT`；字段缺失、额外字段或类型错误为 400；文本校验失败为 422。名称占用与改名冷却分别为 409 `HANDLE_UNAVAILABLE`、`HANDLE_CHANGE_COOLDOWN`。
3. 资料更新与必需审计原子提交；复核或审计失败整体回滚。自助编辑仅记操作者、动作、目标、时间和结果，保留 90 天，不发资料变更通知。个人值、图片、哈希及凭据不进日志或对象调试输出。草稿只在组件内存中保留，冲突时重新读取、核对并确认，不自动重试；忽略迟到响应。
4. 暂停或降级不删除资料。可信终态及抑制重放清除当前与历史站内名、文本、双图和联系方式，防止恢复旧备份后复活。无法撤回先前已披露的数据。重新开放前按[恢复规程](../../../docs/zh-CN/operations/recovery.md#核对配对备份并恢复)核验。
