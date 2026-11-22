# 后端交付运维说明 — 截至 V69 的 D16 适用子集

更新2026-11-20。[English](operations-runbook.md)。按 N1 manifest（本地证据，不随仓库分发）及原runbook（本地证据，不随仓库分发）选取适配，非整树合并。V62是此前已验packaged基线；V63本人END／V64获批PREMIUM实证在[证据入口](README.md)分列身份。不能沿用旧N1“内容域全缺”占位；不宣部署／生产或最终D16/D17完成。

V65／catalog `t17-legacy-a1`纳入获批legacy route管理；V63/V64增量实证及V62 packaged基线身份分别保留。下条补当前V66增量，不代表最终D16/D17门通过。

当前候选V66新增已批准R02/R03 writer，V65及此前证据各保原范围。[Retry领域合同](../zh-CN/t19-t20-legacy-retry-window-contract.md)规定：现有authenticated首次RESULT先安全提交再独立启窗，200不证明已开窗。启窗须current exact attempt／process／time／head／无route，原receivedAt＋300s及最小name＋expiry floor；旧fact／重放不续期，仅过期后新attempt可重开。DB／时间失败可能安全少开窗；warning不授权重放历史启用或重置floor。实际35项实证（本地证据，不随仓库分发）与最小floor升级／known-old恢复（本地证据，不随仓库分发）不认证provider完整RESULT持久报告／重启／native效果或完整startup／latestness。不宣最终D16/D17，不改冻结V66历史SQL或删floor修可用性。

当前V67只新增获批平台管理员selected-gateway inspect／exact单连接END；上文V63–66保历史范围。[平台领域合同](../zh-CN/t03-platform-connection-end-contract.md)／[API实证增量](platform-connection-end-api-delta.md)。须同时onboarding＋gateway.enabled＋gateway.execution.enabled及真实owner服务；缺开关不可用，不借机器凭证治理权限。inspect／status核当前平台权免额外密码；POST／原key重放仍需同发起login900s密码、理由／确认／Origin／CSRF／exact gateway及版本。pending／UNKNOWN不是物理关闭，accepted合成机器fact不等实际client。receipt24h墓碑／op2160h pending-missing pin／audit理由两UTCcalendar年分开。服管保VC移离及D07 authenticated来源信任仍按现边界未交／未获完整批准；不宣最终D16/D17／生产可用。

## 安全预查与交接

交接须带 D01 dirty-source manifest、D02 输入 hash、实际 gate 命令/结果与最终制品 hash，不能只认 HEAD。完整应用为 `laslog-server-0.1.0-SNAPSHOT.jar`；`-core.jar` 只是库；`-host-tool.jar` 独立 non-Web，不启动 BFF/custody/Flyway，不是另一网站。按[配置登记](configuration-and-validation.md)补齐显式启用功能的必需配置并 fail closed；不用 local Compose/默认密码或旧私有配置。实际 topology/TLS/key custody/SSO client 由 operator 提供，本说明不填猜测值。

保留原失败和未知用户变化；不 clean/reset/prune，不停止无归属进程/容器，不改原运行树，不操作真人账号。目标身份、密钥、immutable 制品来源、ledger prefix 或归属不清时，停止受影响激活。健康 UP 和自洽备份 hash 不能补最新性证据。

## Readiness 与安全观测

匿名健康仅 `/actuator/health/liveness` 与 `/actuator/health/readiness`，不公开详细 health。当前 readiness 含 DB/clock/private storage；liveness 不等可用，readiness 不证明最新性、容量或完整 V1，也不声称已有 Prometheus 端点。

有权 operator 可读 `/api/v1/admin/sso-reconciliation/status`、`/api/v1/admin/notifications/status`、`/api/v1/admin/retention/status`，以及领域当前鉴权允许的 execution status。401/403/503 分别为未认证/拒绝/不可用，不是空队列，也不授权冒充他人。只关联安全 X-Request-Id/error/time，不把 subject/IP/token/cookie/queryId 放公开日志或指标标签。实际负荷阈值和 on-call 属 operator 输入，不虚造数字。

202/pending、DB END、FENCED、命令入队都不是物理关闭。精确 operation 与对象累计状态分开；缺证据保持 UNKNOWN。失联保已有健康 gameplay，拒新依赖授权，无有限失联物理关闭 SLA。

V63本人END仅按当前caller的exact operation或`/api/v1/me/minecraft/connection-end-operations/by-key`原key header对账，不自动重放mutation。pending／UNKNOWN保持到accepted exact machine fact，不能当实际client效果。receipt payload24h到期不释放actor/key墓碑；APPLIED operation保原2160h期限，pending／缺必需command则pin擦除（缺command读取不可用）。不重置年龄、不删mapping清backlog。[权威本人合同](../zh-CN/t03-own-minecraft-connection-end-contract.md)与实际public／retention边界（本地证据，不随仓库分发）区分公有路径、direct owning purge及未新验的到期HTTP／竞态。

V64 PREMIUM release要求当前exact L1 owner、inspected revision、单确认及同发起login900s近期密码，不收OFFLINE存档交接确认。按`/api/v1/me/minecraft/premium-unlink-operations/{operation}`或`/by-key`原key对账；每次POST重放仍需当前密码。exact command数必须等expected，缺mapping是不可用而非完成；pending／UNKNOWN不证明物理关闭，expected0为NOT_REQUIRED。保原24h receipt墓碑及2160h operation期限／pin。旧pre-release stored attempt在该UUID release cutoff后不可issue／confirm／register，不END无绑定pending native；L2需新native认证attempt＋fresh challenge。旧L1 key／action／accepted closure不能伤L2。见[权威PREMIUM合同](../zh-CN/t17-premium-identity-release-contract.md)与实际public／retention实证（本地证据，不随仓库分发）：修fixture后同login密码到期／公有路径及direct owning purge有观测，不是actual client／native／latestness或恢复startup证据。

V65 legacy仅平台管理员`minecraft.authentication_route.change`，**不授管理员编辑绑定／转移owner**。inspect只给安全当前route/head；CLEAR／SWITCH／重放需同login近期密码、reason／精确impact／确认／CSRF／Origin／CAS。官方profile不可用必须fail closed，不能当ABSENT；casevariant当前不同owner冲突拒绝且不披露身份。CLEAR清残留window，不踢confirmed；exact preserved连接的admission仍核当前owner／epoch／entitlement／ban，不把noEND事实称native物理保证。ABSENT/PRESENT durable head阻旧unconfirmed ABA，UUID_HINT独立。原key24h receipt擦payload保墓碑，operation两UTCcalendar年到期，head／exact preserved refs不随擦除。见[领域legacy合同](../zh-CN/t17-legacy-route-governance-contract.md)、D13范围（本地证据，不随仓库分发）、实际V64→V65升级／known-old恢复（本地证据，不随仓库分发）：只direct predicates／owning retention，不完整startup／latestness／native效果。包含冻结V65在内历史SQL不重写，后续修正用新迁移。

## 时间故障

T07 shared authority 已交：wall/monotonic/sample/divergence 故障锁存 readiness，旧证明不复活。无 hot reset，也不纳入 T08 自动恢复。operator 独立核可信 UTC，保 DB/ledger/key/command，只在获准窗口停止并按原审核配置重启所拥有的受影响进程；核新 generation/readiness，按需重新 login/近期密码/challenge。不能加大 skew、清 highwater/generation 或给旧 deadline rebase。既有 commit-start reservation 已接受语义不变。

## 备份、恢复、前向修复

以现有[all-owner恢复程序](../server-deletion-operations.md)为准，不覆盖共享合同。停单writer成对备份业务DB＋整个私有blob卷，保store UUID/marker/manifest及独立ledger UUID/head/prefix/备份责任；共同回滚不证明最新性。既有format1→server-roots→format2→content-roots→format3顺序不变；不重建ledger、不改历史SQL。V63/V64已在列明范围冻结／验证，后续schema修正用新迁移，不改已应用身份。业务Flyway不创建独立ledger；备份不授权复活撤权。

恢复到新隔离 DB/卷，阻普通 ingress 与生产 egress；先独立最新 suppression/permanent markers/personal roots 并验 prefix，再公告到期/poll overdue closure→retention→所有存活 WORK/ANNOUNCEMENT/POLL blobs 的 SIZE/FULL→intents/orphans→readiness。另核 current SSO epoch/key/deletion，以及 gateway credential/scope/ban/entitlement/command floor；重复 replay 证明幂等与不复活。部分恢复不放流量。V62 旧实际启动与此前 all-owner FULL recovery 为不同日期证据，不是假填本候选 fresh 全矩阵。

V71 的头像及 QQ 属于私人 PostgreSQL 数据（`profile_avatars`、`profile_contacts`），不发布静态目录、不进入共享 blob 库存。单头像保存 PNG 最大 320 KiB（千人满额约 313 MiB），另计表/TOAST、vacuum 余量、WAL 和保留备份。边缘限制头像请求体至资料契约的 2 MiB，不缓存授权后图片/API 响应，不采集请求/响应体，不向支持日志、清单或报告导出 QQ。两表随业务数据库备份加密、管控访问及到期。恢复放流量前，在恢复业务库应用独立可信的最新永久删除抑制根，并核验被抑制的文本/头像/联系方式不会复活。这是活动/恢复行的逻辑擦除，不表示立即覆写旧 WAL 或备份介质。详见[资料契约](../zh-CN/w05-profile-contract.md)。

V63增量迁移／恢复实证（本地证据，不随仓库分发）：一次非空V62→V63升级保十表JSON；真实旧V63 dump→新DB restore后生产direct owning retention保pending90d pin、独立擦除24h receipt payload及原key不复用／exact pending owner，无closure。不是完整应用startup replay、独立latestness、paired FULL、native效果或最终D17；不把V62旧证据改称V63。

保固定年龄/parent-root retention 与受审计 investigation READ；2026-11-18 已排除手动 incident 延期、删除分类和独立证据副本。parent hold 不暂停年龄到期；PROTECTED ballot hard cutoff 不能从旧 receipt/audit/notice 重建关联。

V68/V69 分别参见 [`gateway-execution.yml.example`](../../back-end/laslog-server/config/gateway-execution.yml.example) 和 [`minecraft-source.yml.example`](../../back-end/laslog-server/config/minecraft-source.yml.example) 中独立的启用条件。只在确切执行 owner 支持独立 claim/receipt 通道后启用服管动作；pending 或丢失 claim 不回退到全局 END。监听配置及来源信任未经独立核实，保持来源收集关闭。按固定完整披露期限保存原密钥身份；运维报告和归档不记录原始地址或密钥。

非空 V67→V69／已知备份隔离实证（本地证据，不随仓库分发）只应用 V68/V69 并保留现有行。恢复到不同自有 DB 后，既有清理把旧 pending 结为 stale、过期 claim 结为 uncertain，擦除过期私有关联和来源，未生成物理关闭。只证 owning cleanup，不代表恢复后公众读、应用启动、独立最新性或配对 FULL；接通流量前仍需运行权威 all-owner 恢复程序及当前安全状态核对。

RPO15min/RTO4h 是既定生产目标，不是本轮达标值。实际 backup/WAL/current-security latestness、key availability、容量/维护/on-call 与实测恢复时间仍由 operator 提供。原失败保留；executed/UP-TO-DATE/skip 分开。D13–D18 只补受影响消费者；[D19](external-dependencies.md)不豁免必需后端 seam 缺口。
