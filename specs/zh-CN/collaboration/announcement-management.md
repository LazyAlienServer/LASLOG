# 公告管理

## T12 后端 API 与隔离验收

隔离 T12 工作区包含真实公告 service/controller 与共享私有内容存储。这些 API 定义不是独立验收证据；实际编译/运行范围见下方“本地后端切片实际证据”。以下已接受政策仍是权威。用户于2026-11-18明确将安全事件手动延长保留、独立事件证据保留排除出V1，不再作为未决实现门槛。普通管理权不是受限历史调查权；已实现受审计调查只在既有授权、固定保留期限和父级删除边界内读取。前端页面/renderer、真人SSO及生产恢复仍独立验收。

| 路由 | 合同 |
| --- | --- |
| `POST /api/v1/announcements` | 建草稿：`scopeKind` 为 `PLATFORM`/`SERVER`/`PROJECT`，可空 `scopeId`，`title`、`body`、`priority`、`requiresAck`、`visitorAdmission`、可空 `expiresAt`、`confirmed`。 |
| `GET /api/v1/announcements/{id}` | 当前稳定详情和强表示 ETag，不混入调用者确认/权限；普通撤回详情不含标题、正文、修订标识。 |
| `GET /api/v1/announcements` | 当前授权列表：`scopeKind`、可选 `scopeId`、`archived`、`limit`、`cursor`；精确分页语义仍待实现审阅/真实验收，不自动采用 common API proposal。 |
| `GET /api/v1/announcements/{id}/authority`、`/draft` | 动态管理可用性与仅管理者可见草稿分别读取。 |
| `POST /api/v1/announcements/{id}/commands` | 动作为 `SAVE_DRAFT`/`PUBLISH`/`CORRECT`/`PRESENTATION`/`ARCHIVE`/`RESTORE`/`WITHDRAW`；十进制字符串 `version`、`action`，可空 title/body/priority/expiry/explanation/revisionId，布尔 `requiresAck`/`visitorAdmission`/`notifyAudience`/`confirmed`。必需已检查强 `If-Match`；当前实现同时核 version 与表示 tag，任一旧值按 precondition 失败处理，不形成两套竞争 CAS 错误。 |
| `PUT /api/v1/announcements/{id}/pin` | 十进制字符串 `version`、可空十进制字符串 `position`（1–3，空为取消）、`confirmed`、已检查 `If-Match`；同作用域容量必须串行。 |
| `POST /api/v1/announcements/{id}/acknowledgements` | 精确 `revisionId`、`confirmed`，重新检查当前受众/当前需确认修订，不是页面阅读统计。 |
| `GET/POST /api/v1/announcements/{id}/files` | GET 当前引用或管理者 `draft=true`；POST 原始 `application/octet-stream`，query 为 `fileName`/`mediaType`/十进制 `size`/`confirmed=true`。上传直接引用草稿；每修订最多10文件，单件20000000 SI字节/总计50000000 SI字节，不是所有历史库存总额，也没有作品 UNUSED TTL。 |
| `GET/HEAD /api/v1/announcements/{id}/files/{fileId}/content` | 每次当前授权的私有二进制流，普通入口仅当前修订引用，不以不透明ID作bearer；实际socket Range/HEAD范围见本地后端切片证据。 |
| `GET /api/v1/me/announcement-operations/{operationId}`、`/by-key` | 原操作主体回执，重新检查当前披露权；by-key使用原 `Idempotency-Key` header。 |
| `GET /api/v1/announcements/{id}/acknowledgements` | 仅管理者分页读取当前需确认修订的当前受众：主体、已确认标记、可空确认时间；不是一般实名页面阅读或历史确认名单。 |
| `GET /api/v1/announcements/{id}/acknowledgements/self` | 本人当前修订确认状态，与稳定详情/ETag及管理者受众名单分离。 |
| `PUT /api/v1/announcements/{id}/draft/files` | 替换完整可编辑附件集合：十进制字符串 `version`、`fileIds` 数组、`confirmed`、精确详情 `If-Match`；提交纠正前不改已发布引用。 |
| `DELETE /api/v1/announcements/{id}/draft` | 仅删除从未发布初始草稿：十进制字符串 `version`、`confirmed`、精确详情 `If-Match`；不是已发布内容独立永久删除。 |

所有写入必需 `Idempotency-Key`、当前浏览器/Origin/CSRF和域权限。初始/单个纠正草稿直接持文件，提交冻结修订引用，取消必须只清理独占对象。共享存储沿用 `laslog.work.storage.root`/`id`、`.laslog-store-id` marker 和 FULL 恢复校验，但域引用/容量规则独立。common API 除明确采用的实现条目外仍是 proposal。

新增冻结管理动作为 `CANCEL_DRAFT`：丢弃单个纠正草稿而非已发布修订，仅草稿独占对象可成为删除候选。从未发布初始草稿使用上述 DELETE 入口，不得把取消解释为静默删除已发布历史。物理清理由统一内容删除意图 owner 执行，保留历史引用阻止孤儿删除。具体已执行范围见下方证据，不由API定义本身暗示验收。

共享 Tomcat 对拒绝正文采用**有限**drain预算 `max(配置作品库存quota,20000000)` 字节（当前50000000），使普通客户端提交20000001字节能读到完整413 `FILE_LIMIT_EXCEEDED`，而非并发写socket中止导致响应丢失。这只是传输清理，**没有提高公告上传限额**：单附件仍至多20000000字节、每修订50000000字节。超出有限transport envelope的正文可明确拒绝后受控关连接，仍在异步写入的客户端可能报transport abort；没有无限drain。原普通客户端失败证据保留，c1修复有同客户端独立窄回归，不等于整个域完成验收。

### 本地后端切片实际证据

已执行验证与局限见[阶段实现记录](../implementation/collaboration/history-through-v70.md)。此节保留标题供已引用的历史资料定位。

## 公告中心与可管理列表

`GET /api/v1/announcements/browse` 按当前调用者的阅读权限跨平台、服务器、项目查询；不含草稿。`GET /api/v1/announcements/manageable` 只列当前直接管理范围，含草稿，不以平台项目干预扩大范围。两个入口在授权后返回短摘要 `{items,total}`。默认 `page=1&limit=20`（上限 100），`q` 只搜标题；可按 `scopeKind`、`scopeKind` 加精确 `scopeId`、`sort` 和 `archived=true` 筛选。原作用域游标入口保留；详情强 ETag 不含动态权限或统计。撤回标记按既有受众权限显示，无原标题、正文或修订，不可按原标题匹配。

`state` 可选 `DRAFT`、`PUBLISHED`、`ARCHIVED` 或 `WITHDRAWN`，在当前有效状态上筛选；到期公告按归档处理，明确 `state=ARCHIVED` 时不必另传 `archived=true`。`priority` 可选 `NORMAL`、`IMPORTANT` 或 `URGENT`，只匹配可披露的优先级，不匹配撤回记录。`/manage/announcements` 只提供平台或服务器管理入口；仅获项目直接管理权时继续从 `/announcements?view=manage` 进入。两处沿用同一个域鉴权，不给项目干预或详情写入增权。

在「我可管理」批量展示以及 `GET /api/v1/announcements/{id}/acknowledgements/summary` 返回的 `revisionId,eligible,confirmed,pending` 均只限当前可管理且需确认的有效发布修订。已有打开但未确认的人不算已确认；原确认人失去资格后不计入当前进度；修订更正不继承确认。人员与确认时间仍由独立管理者游标读取，读者仅可读取 `self`。`GET /api/v1/announcements/creation-scope` 检查精确创建范围，不是授权票据。

## 已确认边界

- 公告是持久化的有作用域信息，且恰属于平台、受管服务器或项目之一。
- 发布/阅读公告不会授予角色、服务器资格、项目成员、访客能力或其他业务权限。
- 公告不同于应用内通知：公告是内容，通知是发给收件人的投递记录/提示。
- 公告不同于投票，不产生选票、法定人数、通过/失败结论或治理动作。

## 作用域与受众

- 有效平台成员可发现、读取普通已发布平台公告和服务器公告；读取服务器公告不要求额外内容授权或 Minecraft 白名单。
- 项目公告遵循[项目内容可见性](project-visibility.md)；平台成员身份不自动暴露项目私有公告。
- 访客只有在公告受众明确包含访客，且有匹配的有效访客分配（单条公告 `announcement.read` 或项目 `project.content.read`）时可读；两侧缺一不可。
- 草稿、审核材料、审计和管理信息不属于普通受众。
- 受众可见性只有读取权，不产生公告管理权或 Minecraft 访问权。

## 管理权限

- 平台公告由平台管理员创建和管理。
- 服务器管理员只能管理自己当前作用域的服务器公告；平台管理员跨服务器继承该业务权。
- 项目负责人可管理本项目公告，并可把公告管理放入负责人定义的项目管理员角色；未被委派的项目管理员没有权限。
- 平台管理员处理项目公告时遵循平台项目干预：理由、负责人通知和审计。
- 普通成员和作者不会因可见性/署名获得管理权；失去角色、成员、作用域或委派后立即失权，其他当前管理者继续治理。

## 生命周期与修订

- `DRAFT` 仅当前授权管理者可见，发布前可自由编辑；V1 只有手动发布，没有定时发布状态。
- 发布从 `DRAFT` 变为 `PUBLISHED` 并生成第一版不可变修订。
- 已发布公告的纠正每次生成新不可变修订，保留标识并更新对外的最新更新时间；不能换平台/服务器/项目作用域，跨作用域需新公告。
- `PUBLISHED -> ARCHIVED`：从默认列表移除，当前修订只读但仍可被当前受众从详情读取；可恢复为 `PUBLISHED`，不重写历史。
- 因错误、违规或敏感信息可转终态 `WITHDRAWN`；普通受众只看到撤回标记、公开解释和时间，不看到正文/历史。
- `WITHDRAWN` 不可恢复；更正内容必须作为新公告，并可引用旧公告。旧修订和撤回内容属于受治理历史，不自动暴露。

## 优先级、置顶、到期和确认

- 优先级为 `NORMAL`、`IMPORTANT`、`URGENT`，只影响展示/通知/是否要求确认，不改变受众或权限。
- 每个平台、服务器或项目作用域最多同时置顶 3 条已发布公告，管理员可在作用域内排序；只有 `PUBLISHED` 可置顶，归档/撤回/到期自动取消置顶。
- 可不设到期或设置自动到期。到期是读取边界：时间一到即视为归档，即使后台任务延迟或服务暂时不可用。
- 恢复时将过期公告物化为 `ARCHIVED`；不能通过故障延长发布期。要重新发布必须没有过去的到期时间。
- 仅 `IMPORTANT`/`URGENT` 可要求显式阅读确认。确认绑定当前不可变修订；修订更新后旧确认无效，需要重新确认。
- 确认只证明看过该修订，不等于同意、投票或完成其他业务动作。归档/撤回/到期不等待确认完成。

## 通知与确认可见性

- `NORMAL` 发布/修订默认不直接通知；管理者可选择向当前受众发应用内通知。
- `IMPORTANT`/`URGENT` 发布/修订向当前受众创建应用内通知。
- 后来加入受众者在下一次访问 LAS LOG 时看到仍有效的重要/紧急公告；要求确认时持续提示至确认或公告结束。
- 管理者只能查看当前需确认修订的“已确认/未确认”名单和确认时间。
- 不要求确认的公告不记录实名页面阅读分析；通知投递或打开页面不算确认。
- 通知失败不回滚发布/修订；暂时失败重试，持续失败上报平台管理员。V1 只保证应用内通知，不依赖或排队邮箱。

## 内容与附件

- 标题纯文本，正文使用受限 Markdown（标题、段落、强调、列表、表格、引用、代码块、普通链接）。拒绝原始 HTML、脚本、iframe、动态嵌入和其他可执行内容。
- 附件允许 JPEG、PNG、WebP、GIF、PDF、纯文本、Markdown；拒绝可执行文件、压缩包、SVG、HTML、带宏 Office。
- 每版最多 10 个附件，单个不超过 20MB，总计不超过 50MB。扩展名、声明媒体类型和实际签名必须一致；文件名只是展示元数据。
- 外部链接允许但不抓取。附件继承公告受众，每次下载重新授权。普通附件 GET 默认原件下载；当前可读光栅图片可请求 `variant=thumbnail`（480 px）或 `variant=preview`（1600 px）。非图片或无法安全分类时返回 422。只有确认静态的图片可回落原图并使用普通并发；动图派生图是带 `X-Image-Animated: true` 的静态首帧，未就绪时返回 503，不发送动图原件。旧修订调查 POST 和 HEAD 不支持 `variant`，旧修订调查权限不变。
- 正文或附件集合变化生成新不可变修订；仅被旧/撤回修订引用的附件遵循旧修订可见性和保留策略。

## 删除与历史保留

- 从未发布的草稿可直接删除，不进删除抑制台账。
- 曾发布公告不能独立永久删除，只能归档或撤回。平台公告没有删除根。
- 服务器/项目永久删除时，其公告、修订、附件和确认记录作为删除根后代删除，不单独建台账项，历史恢复不得复活。
- 被替换修订及仅由其引用的附件，自被替换时起受限保留两年；撤回公告的原内容、修订及附件自撤回时起受限保留两年，到期自动清理。到期后仅保不可复用标识、作用域、撤回时间、安全解释和审计引用，移除原标题/正文/附件/受众数据。
- 管理者不能仅凭管理权浏览旧/撤回内容；需审计或安全调查权限且自身被审计。
- 恢复历史备份后先做保留对账和删除根抑制，再暴露公告，过期内容不得重新出现。
- V1不在删除时判定安全证据，不提供安全事件手动延期保留，也不在父级永久删除后独立保留证据副本。调查、理由和访问审计不会续内容期限。既有明确授权的父级删除hold保持独立，不暂停按年龄的内容到期，也不建立独立证据保管。见[ADR-0031](../adr/0031-use-fixed-shared-retention-and-bounded-audit-export.md)。

## 审计与运维保留

发布、纠正、优先级、置顶、到期、归档、恢复、撤回和确认要求变更均产生两年不可变管理审计；确认记录在当前版本和结束后两年内保留；通知投递记录按共享投递及依赖安全规则保留90天，V1无提升为安全事件后的保留例外。访问旧/撤回版本也审计两年。审计不能编辑或提前删除，保留到期由受控流程执行。

