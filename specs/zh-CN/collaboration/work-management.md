# 作品管理

## 当前合同与交付边界

用户批准的T10/T11单实例私有文件系统合同成套替换旧**作品**不可变修订、两年正文历史、每版10件/单件20MB规则；公告和投票规则不变。本文是已批准合同，不能把合同当测试通过。本轮前端只适配严格caller，不建设作品页、上传UI或Markdown渲染器。

## 归属、当前读取和权限

作品恰属一个不可变 PERSONAL 主体或 PROJECT 项目。服务端记录实际创建者，客户端不能赋值，普通详情不输出。V103 起新建个人或项目作品时，在同一事务将创建者列为首位作者，以创建操作作为本人同意，不发邀请、不补历史作品。署名和创建者均不转移所有权。个人创建/管理及独立访客双门槛不变，项目作品继承父可见性和准入。

平台可继承读，不继承普通写。代行只能独立干预路由，当前正式管理员、context=VIOLATION/SECURITY_EVENT/OWNER_UNAVAILABLE/DISPUTE/OWNER_REQUEST及必填单行reason≤512码点，通知个人owner或所有项目owner并审计。不新增MFA或普通编辑密码要求。既有work.read只授权精确已发布个人作品，需owner开启准入和有效平台分配；项目child使用既有project.content.read的WORK→PROJECT绑定。不新增第八访客键；grant不开放个人草稿/归档或管理，owner受限使访客失效但不删grant。

当前有效项目成员可以创建作品，并管理本人创建的精确作品（编辑、发布／归档、邀请及未发布草稿删除）；负责人及有资格的在任管理员也可日常管理项目作品。永久删除已发表作品仍为核心治理。没有普通角色或管理员配置，`project.work.create` 为 PROJECT 作用域，五个日常作品键为 WORK 精确作用域。精确 AUTHOR 须显式确认协作，且同一次项目成员关系持续有效，才可以编辑这件作品的文字、封面和附件；不能发布、管理署名、删除草稿或执行核心治理。CONTRIBUTOR、外部署名和既有署名不自动授予上述能力。项目／作品冻结和父受众边界继续生效。

GET /api/v1/works先SQL授权再分页：READABLE缺省为当前可读；MANAGEABLE为当前manager/owner/platform管理授权，保冻结只读摘要，不代表每项动作可执行；MINE为当前可读且PERSONAL owner=caller或PROJECT immutable creator=caller。加入项目、任项目负责人、管理他人作品或作者/贡献者署名都不会把他人项目作品加入MINE。本人退出后若仍有正常受众读取支持，本人创建的已发布作品仍可在MINE。模式可重叠、不授权限；owner/state筛选只收窄。cursor绑定规范relationship及owner/state/order/limit、principal/login/process/time generation，原五分钟不续。

## V9 作品目录与标签

`GET /api/v1/works/catalogue` 与原列表共用授权谓词；默认只读已发布作品。可按 `state`、`relationship`、`project`、已确认作者 `author`（不含 `@`）或资料 `person`（仅已发布且拥有或已确认为作者、贡献者）收窄。`q` 按空白分词，所有词须在标题或可展示简介中出现，不查询完整正文。缺手动简介时只使用保存内容时生成的纯文本摘要。搜索默认按完全匹配、前缀、标题包含、跨字段、仅摘要顺序，同级按最新更新和 UUID；也可显式选择首发新旧或最近更新。未记录历史首发时不显示推测日期；排序可回落到创建时间。

目录项只返回卡片字段：标题、简介、时间、已授权当前封面、最多三位可展示的已确认作者及人数、标签和可读父项目名称；不含正文、创建者、贡献者、不可披露身份或点赞数字。封面不存在或不可读时只展示文字，不使用正文图或占位图。旧 `GET /api/v1/works` 保留原字段、状态默认、创建时排序和五分钟游标。

目录响应只含 `items,nextCursor`，默认每批 20（1–100）。普通已发布列表的游标限同一个有效登录及条件，其余模式的游标保留五分钟。每次重查授权；`anchor` 在同一查询中从当前仍可读的准确作品处重新开始，不同传 `cursor`，不可读与缺失均为 404。浏览器持续追加、虚拟渲染，保留手动继续与失败重试入口；不轮询，也不把关键词、人、游标或位置写入列表网址。

作品创建和内容保存可选 `tags` 数组，最多五项、每项标准化后 1–32 码点。去首尾空白、压缩内部空格；匹配键折叠 ASCII 大小写及全角字母数字，不改标点、不合并近义词。重复键去重；显示使用该作品的可见拼写。省略不改现有标签，空数组清空。版本、幂等、确认及强 ETag 与内容写入相同，不触发上传或署名。`GET /works/{w}/tags` 返回同一作品版本的标签。目录 `tags` 为 URL 编码的 JSON 字符串数组，`tagMatch=ALL|ANY` 默认为全部。`GET /works/catalogue/tags` 返回当前授权范围内最多十项匹配标签及其可见使用数；不披露其他作品的拼写、次数或存在性。删除作品同时移除标签关联及仅该作品使用的词条。

## 当前原文与未来安全渲染

title必填单行≤128 Unicode scalar；summary可空多行≤2000；body可空≤100000。拒非法surrogate/NUL/非文本控制，不截断、不NFC/NFKC。body只把CRLF/CR转LF，保首尾空白/缩进/TAB，全空白归null；不因未闭合Markdown、HTML源串或未启用排版拒保存。API仅application/json原文，不生成bodyHtml/预览、不拼模板/脚本/通知HTML。

未来展示用GLFM通用子集（标题/段落/强调/删除线/列表/任务/引用/代码/表格/普通链接/标准图片），不带GitLab includes/Issue/通知权限语义。预览与详情必须共用可信输出链：raw HTML关闭转义、生成HTML清洗危险标签/属性/URL；普通链接限无userinfo的http/https/fragment；未启用数学/图表保字面。此为未来输出要求，不是本轮已验证渲染。

本站图片标准写法为`![说明](/api/v1/works/{workId}/files/{fileId}/content?disposition=inline)`。CommonMark真实图片节点提取完整INLINE_IMAGE集合，含引用式/去重，不计代码/HTML节点/普通链接/未使用定义/alt内嵌图片。仅精确根相对content路径或配置publicOrigin同origin绝对HTTPS，严格UUID、无userinfo/fragment、无query或唯一disposition=inline；不信请求Host。识别到的路径若跨work/不存在/DELETING统一404且保旧正文/用途。其它图片URL保原文但未来渲染不得请求。

阅读页只渲染当前作品的受保护内嵌图片，不请求外链或任意本站地址。已获编辑权的作品编辑器可选择、拖入、粘贴新增图片，确认后写入[设备草稿](../engineering/backend-boundaries.md#存储边界与恢复)。手动保存时才上传，使用当前可用文件 ID 替换本地引用；库存中的已有图片不复制到设备草稿。作品文件库直接上传仍立即入库。保存最终事务原子更新正文和 INLINE_IMAGE 差集，客户端不提交 inlineImageFileIds。

## 统一私有库存与用途

每work独立opaque文件；同fileId可同时INLINE_IMAGE/COVER/DOWNLOAD_ATTACHMENT，只存/计量一次，work最多一个COVER。无跨work复用或hash去重；正文图不自动进读者下载列表。撤用途不删库存，零用途由查询派生UNUSED，不存易漂移状态；UNUSED跨重启无限期保留至手动删除/root purge，仍占容量。

默认每work合计**50,000,000 SI bytes**，可配置正long且首版小于2,000,000,000，按全部不同ACTIVE fileId算一次；无永久文件数、单件20MB、个人/项目累计配额。调低不删旧文件/撤读权，文字/既有用途可改；新上传须符合当前合计，溢出视超限。DELETING等待物理回收不算ACTIVE逻辑占用。

任意opaque bytes可存：HTML/SVG/EXE/ZIP/PDF/音视频/非UTF8/NUL不按后缀/内容白名单拒、不解包/扫描/宣称无病毒。文件名仅展示元数据1–255码点，拒非法Unicode/控制/U+2028/U+2029/路径和HTTP危险字符、点/双点、尾ASCII空格/点；生成UUID才决定路径。默认octet-stream attachment/nosniff，存HTML不代表允许inline执行。

仅inline/cover对JPEG/PNG/WebP/GIF作最多262144字节前缀的首图正尺寸轻量识别，不解像素/逐帧/转码/整件入内存，不要求后缀一致。非图/头超预算在授权后422 IMAGE_NOT_DISPLAYABLE，但仍可普通下载；头可读尾损坏可能通过，不是完整验证/杀毒。

## 生命周期、版本及同意

只存当前内容，无不可变作品修订/历史正文API/旧附件集合/历史署名集合。PUBLISH DRAFT→PUBLISHED置sticky everPublished；UNPUBLISH回DRAFT；ARCHIVE/RESTORE在PUBLISHED↔ARCHIVED间切换，ID不变。ARCHIVED默认列表隐藏/只读，当前受众仍可按规则详情读；父归档/暂停/删除覆盖访问而不改child state。

version为当前内容/治理；filesVersion为库存/用途，初值0。正文/生命周期/可见性/当前署名推进work version；正文图片差集另推进filesVersion；file-uses推进两者。纯上传/删UNUSED只推进filesVersion/fileBytes，不改正文version/updatedAt/详情强ETag。编辑器上传时保原草稿vN，不借receipt/summary偷升CAS；真实并发编辑仍412。详情不含动态库存字段。

他人署名须由准确的、已初始化的 LAS LOG 主体同意；同一作品和主体只能有一种当前署名及一个有效待决邀请。两类邀请都可发送给符合条件的项目外用户；界面按作者或贡献者选择、项目成员优先，每次独立确认和查证回执，不提供批量命令。相同邀请重复请求不再审计或通知、不延长原 30 天期限；角色或用途不同则冲突。变更署名先移除再邀请，拒绝或到期不恢复旧署名。作者与贡献者分别按确认顺序展示，不手动排序。待确认不阻塞发布，管理者可看到当前待确认数量，读者只看到已确认的署名。

精确受邀人接受或拒绝，署名管理者取消邀请或移除关系，本人可退出。本人操作不要求项目成员身份或正文读取权，但仍按当前登录、精确身份、版本和冻结状态核验。本人待办与署名管理共用处理入口，只显示 ID、归属范围、类型及截止或确认时间，不泄露私有标题、正文或他人邀请。「参与创作」只列独立可读的已署名作品；个人主页只列独立可读的已发布个人归属或有效署名内容，不公开仅有项目创建者关系的作品。

既有 AUTHOR 的协作复核须用可选 `authorEditFor` 针对当前署名 ID 及精确版本发起，是允许已有署名与待决邀请并存的唯一例外，仍占用同一待决位置和原 30 天期限。接受时重新核发起人与目标实时资格、原发起关系／任期及双方成员关系、署名和请求版本、时间及父状态，成功不改原署名 ID、接受依据、顺序或时间。失败或拒绝不改变原署名；同键只重读原回执，不能复活旧权限。移除原署名时取消仍有效的关联复核，旧回应不能恢复授权。移除或退出署名不影响独立读取或创建者原有权限。成员离开后重加入、撤销或替换任期也不能被旧邀请绕过；昵称变化不影响精确主体绑定。

归档/暂停/删除WAITING/HELD/EXECUTING冻结普通mutation，含本人接受/拒绝/撤回；自动到期继续，worker迟到不延长期限。work自身RESTORE/曾发布7天删除例外不绕父冻结。删除主体在仍存项目作品只投影最小已删除用户/UUID/position，不留昵称/头像/联系方式。可逆限制/DEMOTE不删个人作品，仅可信eligible且非conflicted的ACCOUNT_DELETED永久事实触发。

## 精确HTTP合同

所有路径在/api/v1下，actor来自BFF custody。严格已知query/body/primitive/完整UUID/decimal-string版本，可空字段显式存在；拒重复敏感头，不禁任意扩展头。JSON mutation要confirmed:true、Idempotency-Key `[A-Za-z0-9._:-]{8,128}`、CSRF/Origin及适用强If-Match。缺前置428、语法400、弱/旧412。

| 方法/路径 | 输入/输出 |
|---|---|
| POST /works | `{ownerType,projectId,title,summary,body,confirmed}`；PERSONAL projectId=null，PROJECT UUID；无If-Match；201 receipt |
| GET /works | relationship/ownerType/ownerId/state/limit/cursor，default20/max100 |
| GET /works/{w} | `{workId,owner:{type,id},title,summary,body,state,everPublished,visibility,visitorAdmission,coverFileId,version,createdAt,updatedAt}`；PROJECT visibility/admission=null；稳定work ETag |
| GET /works/{w}/authority | 动态readable/mutable/actions/owner/platformReview；no-store无ETag，不是permit |
| PUT /works/{w}/content | `{version,title,summary,body,confirmed}` + work If-Match |
| PUT /works/{w}/lifecycle | `{version,action,confirmed}`；PUBLISH/UNPUBLISH/ARCHIVE/RESTORE |
| PUT /works/{w}/visibility | PERSONAL `{version,visibility,confirmed}` |
| PUT /works/{w}/visitor-admission | PERSONAL `{version,enabled,confirmed}` |
| GET /works/{w}/files | DOWNLOADS缺省只下载用途；MANAGEMENT需manager/全部ACTIVE；仅管理接受purpose与usage ALL/USED/UNUSED；UNUSED+purpose400；cursor绑定filesVersion |
| GET /works/{w}/files/{f} | `{fileId,name,size,sha256,uses,usageState,createdAt}`；size decimal，uses固定INLINE_IMAGE/COVER/DOWNLOAD_ATTACHMENT序；envelope ETag filesVersion |
| POST /works/{w}/files | raw application/octet-stream；query必填fileName/size非负decimal long/confirmed=true＋key/CSRF；无client hash/work If-Match，Content-Length可选且须匹配size，合法chunked可用；201 UNUSED receipt |
| POST /works/{w}/file-uses | `{version,addDownloadFileIds,removeDownloadFileIds,coverFileId,confirmed}`＋work If-Match；数组各≤100无重复/重叠，同work ACTIVE；保INLINE_IMAGE |
| DELETE /works/{w}/files/{f} | `{filesVersion,confirmed}`＋files If-Match；当前edit且零用途才DELETING/排intent；仍用409；非unlink证明 |
| GET/HEAD /works/{w}/files/{f}/content | `inline` 仅图片：用中图片按当前 read 授权，未用图片需 manager。`attachment` 为默认：当前封面或有下载用途的附件允许读者访问，其余需 manager。查看器下载 GET 须同时传 `disposition=attachment&purpose=DOWNLOAD_ATTACHMENT` 并有当前下载用途。仅 GET 接受 `variant=thumbnail\|preview`，隐含 inline，与显式 attachment 冲突。跨 scope、DELETING 或未授权返回 404。 |
| GET /works/{w}/files/summary | manager-only `{filesVersion,fileBytes,usedBytes,unusedBytes,maxTotalBytes}`全decimal字符串；used/unused互斥非用途相加；no-store无ETag |
| GET /works/{w}/attributions | 当前关系/profile或最小deleted-user，动态无ETag |
| GET /works/{w}/attributions/{a} | 当前reader/精确本人/manager；`{attributionId,workId,principalId,type,position,revision,acceptedAt}` relation ETag，不嵌profile |
| GET /works/{w}/attribution-targets | 当前署名管理者搜索 `q` 或按 `principalId` 复核所选人（与 `q`、cursor 互斥）；项目成员优先，排除任何类型已有署名或有效待决者 |
| GET/POST /works/{w}/attribution-requests | 管理列表含 `pendingCount`，列表项无请求版本／ETag；POST 单人 `{version,principalId,type,confirmed,authorEditFor?}`＋work If-Match |
| GET /works/{w}/attribution-requests/{r} | manager/精确目标；`authorEditDisclosed` 披露协作，`authorEditFor` 标识精确原署名或为空，使用请求版本 ETag |
| POST /works/{w}/attribution-requests/{r}/response | `{requestVersion,decision,confirmed,authorEditConfirmed?}` ACCEPT/REJECT＋request If-Match；同意披露协作的作者邀请时 `authorEditConfirmed:true` |
| DELETE /works/{w}/attribution-requests/{r} | manager `{requestVersion,confirmed}`＋request If-Match |
| DELETE /works/{w}/attributions/{a} | self/manager `{attributionVersion,confirmed}`＋relation If-Match |
| GET /me/work-attribution-requests | 本人有效pending缺省，可选state |
| GET /me/work-attributions | 本人当前关系含 `acceptedAt`，可选 `type`／`workId`，无私有标题或正文 |
| GET /works/{w}/audit | 当前personal owner/project owner/work manager/platform最小元数据，无正文历史；root后仅当前platform |
| GET /me/work-operations/by-key、/me/work-operations/{op} | 当前actor本人的最小receipt，by-key用原header |

receipt=`{operationId,workId,action,targetId,outcome,acceptedAt,repeated,workVersion,filesVersion}`，版本是原成功事务decimal字符串或显式null，不是当前permit。上传/删UNUSED workVersion:null、targetId=fileId。actor+原key成功重放24h；不同意图同key409，24h后409；receipt读两日历年，digest永久不复用。上传fingerprint只有metadata/context/reason无客户端hash/正文版本：同key/名/size换内容只能重放首次成功，换文件需明确新key。成功重放不读body/不复活已删文件；进行中409 FILE_UPLOAD_IN_PROGRESS；未成功可原意图/key从零重传，无offset/stage/READY。

平台mutation为`/platform/works/{w}/interventions/{content|lifecycle|visibility|visitor-admission|file-uses|attribution-requests|attribution-requests/{r}|attributions/{a}|draft}`，同方法/body加context/reason，draft DELETE。raw上传`.../interventions/files` query加context/reason，DELETE `.../interventions/files/{f}`。项目代创建POST `/platform/projects/{p}/work-interventions`，不代他人建PERSONAL。

## 传输、存储与失败

[私有存储边界与恢复](../engineering/backend-boundaries.md#存储边界与恢复)：启动在停写条件下分批核验存活对象和作品用途。删除命令只在事务提交后处理意图；孤儿在启动和定时维护时轮转扫描目录。PT24H 是最短保护期，不保证届时立即回收。在读、在写或仍有存活库存的文件均不能作为孤儿删除。

单应用/单writer/独占私有卷。LASLOG_WORK_STORAGE_ROOT必须已存在绝对私有目录，不在源码/build/static/易失层；LASLOG_WORK_STORAGE_ID显式UUID与PG及.laslog-store-id一致。已有数据缺/错marker/卷拒绝，不造空卷。.writer.lock持至关闭，第二writer拒绝；UUID路径staging/{fileId}.part、objects/{末两hex}/{fileId}.bin，NOFOLLOW/root/普通文件检查；operator ACL，POSIX0700/0600或Windows受管继承ACL。

上传非阻塞抢全站 4/每人 2 槽；下载全站 32/普通 24、每人总计 8/普通 4，满时返回 503 `FILE_TRANSFER_BUSY`。仅服务器命中的就绪派生图可用预留槽；原图回落、原图、附件和调查均走普通预算。内存预留声明磁盘 bytes，安全水位 1 GiB。65536 固定 buffer 流式长度/SHA，最多读声明剩余+1；超声明/容量 413，EOF 短 422，零字节可用。force 并同卷 ATOMIC_MOVE 不覆盖，不支持时 503，不 copy 降级。最终短事务 fresh identity/精确 edit/父 barrier/真实容量再 ACTIVE/receipt/audit/必需 intent；长 I/O 无 DB 锁/连接。提交未知保私有 blob 待核对，不误删可能已提交库存。丢成功回复查原 key/明确原样重试，禁止自动 POST/新 key 重放；进度 100% 仅已传输/提交中，201 或原成功 receipt 才完成。

`thumbnail` 最大长边 480 px、`preview` 最大长边 1600 px，不放大。确认静态的光栅图可回落到原图并使用普通预算；动图返回首帧及 `X-Image-Animated: true`，首帧未就绪时返回 503，不能回落到原件。无法识别为安全静态回落或受支持的动图时返回 422 `IMAGE_NOT_DISPLAYABLE`。原图及每个派生表示使用其实际媒体类型、长度、强 ETag 和 Range；始终 `no-store`、`nosniff`。派生图不计入作品限额并随原图删除。

同步请求scope持不可变blob pin及所有子流直到Spring转换真正结束，含multipart尾/HEAD/304/416/异常/断连。所有unlink共用coordinator；子流close不还pin，filter finally先关全部handle再pin再槽；不安全close保删除阻挡/health DOWN。逻辑删除拒新pin，既有pin可读完。复制无事务；PT30M软预算/原proof检查只在I/O返回后协作，不硬取消阻塞socket/disk，不即时回收已发/代理缓冲字节。

Spring Framework 的 `Resource`／`ResourceRegion` 负责 GET Range/复制：普通200、有效单/多206、坏/越界/未知单位通常416 bytes */N，专用适配保证空体/Content-Length:0；不自写Range parser/error code。框架最多100段、多段合计<N。独立HEAD授权/open metadata但不读正文，忽略Range，200/full size/Accept-Ranges；If-None-Match可304。GET If-Range仅唯一匹配强SHA tag保Range，弱/date/失配屏蔽Range回完整200。binary no-store/nosniff/X-Request-Id/安全UTF8 disposition/SHA强ETag，无Last-Modified；handoff后异常rethrow/终止，不因尚未committed而追加JSON，预检失败仍JSON。

错误FILE_LIMIT_EXCEEDED413、FILE_CONTENT_INVALID422、IMAGE_NOT_DISPLAYABLE422、FILE_IN_USE409、FILE_UPLOAD_IN_PROGRESS409、FILE_TRANSFER_BUSY/FILE_STORAGE_UNAVAILABLE/FILE_TRANSFER_FAILED503、WORK_READ_ONLY409。无客户端hash mismatch/必需length/自定义Range码。代理413/408/502/504可能非JSON；错误不带路径/原文/文件内容/异常message。Tomcat30s connection-timeout、threads200/queue100/connections256/accept100不是全上传硬期限；精确代理和日志隐私见[操作手册](../../../docs/zh-CN/operations/recovery.md)。

startup先suppression/retention后核存活ACTIVE同store普通文件/size；恢复FULL另流式SHA及fileBytes合计/用途/唯一cover/正文图片集合；默认SIZE不每次全盘hash。不一致503/DOWN隔离，不改size/hash/造空件掩错。验证后仅清intent及满PT24H、无库存、生成格式的part/final，排writer/pin；未知路径/DB不可用不删。PT15M/batch100清理不设UNUSED TTL；onboarding关闭INACTIVE/UP，存储故障不改liveness。

## 永久删除、审计与恢复

DELETE `/works/{w}` `{version,confirmed}`＋work If-Match/key仅never-published DRAFT及owner/project.work.draft.delete，真删当前域/排文件intent，无独立ledger；unpublish不重置everPublished。

POST `/works/{w}/deletion-requests` `{version,confirmed}`＋work If-Match/key需personal/project owner及发起login15分钟密码证据，固定7×86400秒。waiting/held/executing隐藏普通受众含creator-read，冻结普通写，manager保治理只读。GET `.../current`给管理请求/ETag。POST `.../{r}/cancel` `{version,requestVersion,confirmed}`＋request If-Match在不可逆claim前恢复精确原state/visibility，due过但未claim仍可。PUT `/platform/works/{w}/deletion-requests/{r}/hold` `{version,requestVersion,held,reason,confirmed}`＋request If-Match需当前正式admin；hold/unhold不改dueAt。平台代request/cancel走`.../interventions/deletion-requests[/{r}/cancel]`加context/reason，request用本人密码证据；无execute-now。

GET `/works/{w}/deletion-requests/current`稳定管理data为扁平`{requestId,workId,requestedAt,dueAt,state,revision}`，revision为decimal字符串，ETag=request revision；不嵌动态work version，cancel/hold另读冻结下manager仍可读作品detail取body.version。新删除request201，cancel/hold200；ARCHIVED不得RESTORE跨附加WAITING/HELD/EXECUTING删除冻结。

executor先commit不可逆EXECUTING/audit，再事务外独立ledger append，失败保barrier/原executionId重试，不可取消。ledger **format3** Root为kind/rootId/sequence/deletedAt/scopeVersion/auditId/executionId/ownerType；WORK必须PERSONAL/PROJECT，其它SERVER/PROJECT/PRINCIPAL_WORKS必须null，scopeVersion1，无旧append重载/format2兼容。WORK即使无本地work/request也能造准确最小墓碑；PRINCIPAL_WORKS根ID为LASLOG principal UUID，仅用可信eligible/非conflicted ACCOUNT_DELETED，不用ordering-only水位，只删个人作品。PROJECT parent purge真删作品/用途/consent/visitor后代并排所有文件，不给每child另建root/tombstone；已独立claim保原append事实。

purge先为全部UNUSED/DELETING等库存持久化无FK的storeId/fileId/期望size/hash deletion intent，再删当前域。commit后物理unlink遵pin/失败重试，不能伪称完成。墓碑仅workId/ownerType/deletedAt/auditId。两日历年UTC最小audit/consent/receipt不存旧title/summary/body/附件快照；fingerprint24h擦除，key永久不复用。普通编辑不群发；发布/生命周期/署名/删除按需通知owner/全部project owner/直接当事人。必需audit/intent/receipt失败整事务回滚，后续投递失败不撤已提交命令；不做实名浏览/下载分析。

唯一startup顺序：独立ledger身份/格式/prefix→可信永久marker/个人root→最新prefix→共享retention/consent expiry→SIZE/FULL存活库存→intent/orphan→ready。[操作手册](../../../docs/zh-CN/operations/recovery.md)规定停应用PG＋整卷COMPLETE manifest成套备份/隔离FULL恢复。放流前必须有独立最新ledger/WAL证据：一致双回滚无法自证最新，绿色health不是恢复授权。生产root/ACL/容量/代理/密钥/维护窗口及 [ADR-0005](../adr/0005-verify-backups-through-recovery-exercises.md) 的恢复目标仍须在部署环境验收，不因本地fixture宣称达标。

## typed配置初值

全部前缀laslog.work并启动校验，不在handler散常量；root/id无工作站默认，JSON限长只包JSON mutation不包raw上传。

| 属性后缀 | 初值/约束 |
|---|---|
| storage.root / storage.id | 已存在绝对私有目录/显式UUID，LASLOG_WORK_STORAGE_ROOT / LASLOG_WORK_STORAGE_ID |
| files.max-total-bytes | 50000000，正long小于2000000000，全部ACTIVE含UNUSED |
| text.title-max-codepoints / summary-max-codepoints / body-max-codepoints | 128 / 2000 / 100000 |
| transfer.soft-timeout / buffer-bytes | PT30M / 65536上传buffer，不自写下载转换器 |
| upload.concurrent / upload.per-actor-concurrent | 4 / 2，非阻塞取槽 |
| download.concurrent / download.non-preview-concurrent | 32 / 24，非阻塞取槽 |
| download.per-actor-concurrent / download.per-actor-non-preview-concurrent | 8 / 4，由全局上限截断 |
| storage.min-free-bytes | 1073741824，保守扣全部活跃声明bytes整笔预留 |
| cleanup.interval / batch / orphan-grace | PT15M / 100 / PT24H，无UNUSED TTL |
| http.json-max-bytes / uses.batch-max | 1572864 / 100，不是永久文件数限制 |
| images.header-max-bytes | 262144有界头前缀 |
| storage.verification-mode | 普通SIZE，隔离恢复显式FULL |


## 阶段一人员摘要与头像（ADR-0039）

- [ADR-0039](../adr/0039-laslog-people-directory-handles-and-local-profile-disclosure.md) 与[人员身份契约](../platform/people-directory-and-handle-contract.md)确认：作品署名（`GET /api/v1/works/{workId}/attributions`）、个人作品归属展示与该作品署名候选（`GET /api/v1/works/{workId}/attribution-targets`）复用业务人员摘要 `principalId`、`handle`、`displayName`、`hasAvatar`，不含 `bio`、QQ 或 SSO 状态；可信删除仅留安全占位，不建设通用摘要 API。新增署名资格的候选与提交均须核验目标已初始化；原有署名的授权读取、撤销和历史关系不加此目标前提。
- 获授 `work.read` 或 `project.content.read` 且通过作品／项目访客准入的访客，只能随已授权作品响应读取必要摘要。`GET /api/v1/works/{workId}/people/{principalId}/avatar` 在同一授权快照验证当前作品读权与该人员关联后，仅返回 64×64 缩略图。不使用无作用域头像直读，不改变既有作品所有者访客准入规则。
