# LASLOG 持久化实施契约

V1 当前规则见[宿主机 UTC 边界](../web-security/bff-runtime-contract.md#v1-host-utc)。下文 V38 时钟水位描述为历史：保留旧数据，不再作为登录门槛。SSO 同版本观测以查询发起顺序裁定，网关执行以所属版本与真实关闭证据裁定；均不以可回拨的 UTC 时间戳证明因果顺序。

V45／[端点契约](../minecraft-gateway/gateway-endpoints-contract.md)持久gateway／name发现身份、单调inventory／endpoint版本、可空业务绑定、不可变最小绑定归因及准入端点归属。真实V44升级保凭据／scope不猜名称。业务根删除清当前绑定／推进清单；端点身份和最小归因继续保留，不造执行ACK。发现不写玩家授权，必需binding／scope／history／audit一并回滚；V1–V44不改。

[W09-H](../minecraft-gateway/native-closure-recovery-contract.md) V43追加不可变exact gateway-native物理关闭证据，独立business END／24h receipt／90d private详情；只回填仍保留真实CLOSED，不把legacy reason-only END变证据。ledger INSERT结算确切pending，支持详情清理后授权历史查。main插件journal网络前force owner-bound最小snapshot，拒损坏／错配／竞争存储；仅process-crash恢复，不证明断电／合法旧备份latestness。V1–V42不改，普通678／选定BFF104／插件100／四native任务通过。

[W09-G](../minecraft-gateway/game-reduction-reporting-contract.md) V42加不可变opaque execution主体归属，仅从仍保留权威connection回填，新command同事务捕获。无cleanup FK，跨90d private／root详情清理。无法归属旧PENDING令subject inspect不可用、不猜clean；新合法限制仍保守pending。实际V41→V42升级／保留通过，V1–V41不改。gateway scope按差异改mapping，避免对保留scope假缩权。

[W09-F](../minecraft-gateway/gateway-execution-command-contract.md) V41与缩权同事务持久每连接单调head／不可变最小command，准入回执pin executionVersion。同事件事务去重允许恢复后再次缩权。必需command／ACK写缺失拒绝，platform shared native ending不升级锁。root先捕获ALLOW再删详情，opaque command跨清理保留。仅接受确切native CLOSED／signal才在90d清理前对账物理执行。实际V40→V41升级、36 admission-execution PG及完整普通672通过；V1–V40不改，不seed假ACK。

[W09-D](../minecraft-gateway/direct-minecraft-admission-contract.md) V40新增不可变有序准入operation key及私有决定详情，无Join Pass／session凭证表。ALLOW／重放前核当前SSO／平台／gateway／native／分支／绑定／目标／来源及最终SQL期限回滚。连接90天清理先删决定详情，server-root manifest明确拥有目标详情，最小防重用key保留。实际V39→V40保留不seed及22项准入HTTP／PG已含普通658；选定BFF93／插件80及真实browser-native6／68／直接DENY通过。V1–V39不改，物理commit／撤权／provider／恢复门槛仍分开。

[W09-B](../minecraft-gateway/login-attempt-connection-contract.md) V38新增不可变原attempt／native observation、pending-only game connection、terminal physical-handle／operation墓碑、24h outcome-end receipt及最初空route-window读表；无writer／link seed／confirm-admission。profile HTTP在事务外，W09-A current machine proof／native-name锁及SQL后-end-retention必需计数fence迟到登记；有界maintenance逻辑expiry／90d private-detail删及fingerprint擦，独立短durable clock highwater防观察过期回退。实际V37→V38保gateway credential不seed game，完整883 backend-native及10real-native模式通过，V1–V37未改，整store restore latestness／durable client提交仍分开。

[W09-A](../minecraft-gateway/gateway-service-credentials-contract.md) V37新增真实gateway身份／当前keyed摘要、显式managed-server映射及不可变24h mutation receipt。轮换撤销current generation事务fence、scope移除核必需计数；root purge只删相关mapping并推进active gateway版本一次，BUSINESS保tombstone擦过期receipt fingerprint。实际V36→V37保留不seed／并发-finalSQL-audit-expiry-root测试属于860本地验收，V1–V36未改、raw gateway key不持久化，游戏attempt-connection-binding-admission表仍后续。

[W07-P](../platform/business-text-retention-contract.md) V36追加可空历史文字／不可逆字段flag、必填文字或flag约束、固定owner元数据目录、私有事务行字段上下文及精确计数有界更新。原不可变／领域／root DELETE守卫保留；拒flag插入逆转回填及普通回执改删，清指纹保键结果期限墓碑。所属最终时钟展示与独立BUSINESS lane对账旧文字，不改数字事实／投影／权限。837 JVM／SDK／BFF／host零跳过，153unit+148browser／module-POM／V36隔离通过，保留V1–V35，下文为历史。

[W07-O](../platform/retention-audit-export-contract.md) V35追加可空信箱保留起点（不假回填历史）、审计区间期限索引、不可变导出生成回执、进度lane及私有事务截止清理上下文；固定共享SQL覆盖中央审计／管理员自由理由／主机审计／导出证据／信箱outbox。安全SQL独立先process marker，只先子后父清无依赖旧代次终态；必需计数／时钟倒退回滚半批。永久最小事实台账墓碑屏障及活动待办保留；旧业务dump对账不复活已知过期，root不重生到期详细审计。822 JVM／SDK／BFF／host零跳过及145unit+145browser／module-POM／V35隔离，V1–V34未改；不暗交其他业务正文来源保留。

[W07-N](../servers/server-deletion-contract.md) V34新增request／change／recipient证据、最小墓碑／本地验证root／checkpoint、单调request／attempt排序和受控root purge函数；私有事务root上下文只允许已交不可变后代DELETE，不通用禁触发器或审计编辑。manifest处理续期循环并拒未知owner，V1–V33未改。独立[`tools/deletion-ledger/schema.sql`](../../../tools/deletion-ledger/schema.sql)由操作员开通、不属业务Flyway，runtime只读追加且不持业务事务调用；claim／append／purge分别持久、重放幂等。798 JVM／SDK／BFF／host零跳过及141unit+141browser，完整／module-POM／V34隔离通过。[开通恢复](../../../docs/zh-CN/operations/recovery.md)；全局按年龄保留及整实例恢复仍独立。

[W07-M](../servers/whitelist-reminders-contract.md) V33追加独立通知偏好版本、仅实际权益支持head触发器／回填扫描作用域、单调轮转序列和精确主体／服务器／截止／阶段的只追加回执。队列必需写且保扫描位置，资格／来源／期限用应用时钟。独占平台gate使有界扫描与来源／偏好变更串行，回执SYSTEM90天审计outbox信箱DELIVERED同事务／最终当前检查。回执不外键依赖到期审计，保留执行独立。528普通+105 SDK+138 BFF+7 host＝778零失败／错误／跳过，升级故障并发期限打包已验，V1–V32不改；下文更早快照为历史。

[W05-G](../platform/visitor-assignment-contract.md)V16 individualscope/history/空ownerrequirement/effective-expiryindexes/terminal与HUMAN-SYSTEMauditshape。SSO-login-pwd/exclusivegate-ownerhook-history-outbox同commit，internalgate shared/postchecks；V15upgrade-overlapexpiry-nonrevival-PGrollback377/323PG+6Linux，无resource-grantseed/V1–V15不改。

[W05-F](../platform/profile-contract.md)V15 null display_name/bio/profile_updated_at无identitybackfill，ProfileMapper ownjoin/rowlock/CAS/sharedrevision+SSO-login-sharedgate-audit同tx，Unicodebound/audit无正文/ETag治理conflict，V14upgrade/fault-expiry-concurrent356/306PG+6Linux、V1–V14不改。

[W05-E](../platform/access-governance-contract.md)V14 access-changeaudit/空responsibilityrequirements，future迁移key+matchingatomicparticipant。exclusivegate pinrevision-target-domainkeys-resource-impact/SSO-login-pwd→cleanup/profile/adminhistory/auditoutbox，missingowner/残留拒。V13upgrade/PGrollback-race338/291PG+6Linux，V1–V13不改。

[W05-D](../platform/notification-contract.md)V13 dedupinbox只kind/time/event，PENDING-SKIPLOCKED→inbox→DELIVERED独立同tx/failure回PENDING，本人SSO-login-epoch-profile/readAtrepeat；独立finite scheduler/积压aggregate。V12upgrade/current320/276PG+6Linux、oldmigration不改。

[W05-C](../platform/administrator-governance-contract.md)V12 permanentminimal adminchange/两年reason分离，GovernanceMapper exactsnapshot/exclusivegate/currentSSO-login-pwd，assignment/profilegate revision/audit-outbox同commit。V11upgrade/race/fault已验、无seed/oldmigration改，309/267PG+6Linux。

[W05-B](../platform/host-recovery-contract.md)新增V11 host claim/受限operation/独立append-only安全审计，无admin seed。PG单open/pending索引、独占authoritygate、精确SSO/login/password和grant-audit-outbox原子事务本地已验；真实Windows/SSO待验，V1–V10不改。

W05-A V10/MyBatis principal-profile/invitation/redemption/receipts/audit-outbox本地已验，business/audit UUIDv7/platform sharedgate/exactSSOepoch-observation/BFF参与事务同commit，远端无锁。271/237PG、migration无profile-adminseed；[契约](../platform/entry-invitation-contract.md)，受控purge/full治理cleanup待完。

B2026-10-12 V9/PasswordEvidenceMapper XML沿REQUIRES_NEW marker→sid→login→slot、原子一次/到期/end删除/V8upgrade新13PG，243合计211PG，无cache/ORM/SSO表/业务permit，[契约](../web-security/password-evidence-contract.md)。

- 日期：2026-10-09
- 状态：按用户已选普通MyBatis及[ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md)实施；各领域schema/API独立冻结。

## 1. 结构和所有权

Mapper接口位于所属域`infrastructure.persistence`，XML放`laslog-core/src/main/resources/mybatis/<domain>/...Mapper.xml`，定义明确row/projection类型和应用/接口DTO。扫描要求`@Mapper`，namespace匹配接口全名，不将所有接口扫描成mapper，不把实体/mapper直接作为HTTP输入输出。

应用服务协调命令/事务，Mapper不提供业务授权、审计或自动完整回滚；有实际边界价值时Repository组合Mapper。避免隐藏lifecycle/scope/version检查的generic CRUD service。Flyway是schema权威，不引入Plus自动DDL或逻辑删除政策。

## 2. SQL、映射和缓存

- 值用`#{}`绑定；列/表/排序结构由服务端白名单选择，不用`${}`插入用户输入。共享XML片段为固定代码，不是用户自定义查询。
- 显式列投影与ResultMap/constructor映射，不直接把`SELECT *`结果作为接口数据。含secret/restricted列的row类型不是安全DTO。
- UUID用PG原生类型；UTC Instant经OffsetDateTime绑定，可空timestamptz明确`jdbcType=TIMESTAMP_WITH_TIMEZONE`，存储微秒精度。enum固定名称/映射，不用ordinal；revision内部bigint、接口十进制字符串。
- JSON/JSONB处理器在所属schema需要时再加，含roundtrip/null/error测试；当前只注册UUID/Instant，不宣称通用JSON映射已完成。
- 二级cache关闭，`localCacheScope=STATEMENT`；`cacheEnabled=false`本身不关一级cache。锁查询`useCache=false/flushCache=true`；未来cache变更必须核对立即收缩规则。
- 带DML RETURNING的mappedSELECT标`affectData=true/useCache=false/flushCache=true`，明确返回/影响行数契约。JDBC/其他namespace/进程写入不自动提供cache失效。
- `NoLoggingImpl`关闭原始参数/结果日志。运维事件只记录requestId/operation/安全scope/result；本地调SQL也需明确脱敏。关闭MyBatis日志不保证任意异常消息或其他组件不会含秘密。

## 3. 事务和并发

Mapper与JdbcClient使用同一Spring DataSource/PlatformTransactionManager；应用入口外部调用`@Transactional`或TransactionTemplate，自调用/新线程不会自动继承proxy事务。领域不手动open/commit SqlSession。

锁/检查/修改/版本/审计/outbox组成数据库事务，固定跨参与者锁顺序，等待锁后重新检查权限/截止。unique/check约束最终防竞争；查无记录再insert不是独占。条件写检查影响行数，零行stale不记成功；仅按接口明确幂等契约重试可恢复冲突。

长事务不等待SSO/网关HTTP、浏览器或上传。作业短事务领取提交，再外部执行，按version/lease保存回执；outbox提交不等于远端撤销或物理断开。

## 4. 授权分页和调优

先构造当前principal/resource/scope/lifecycle/visitoradmission/expiry谓词，再keyset limit；适用list/count/detail复用已审核条件，但仍可能遗漏，必须有负例。无默认totalCount，需要时显式授权count；resourceVersion和authorizationRevision不同空间。

参数化keyset SQL保留ID tiebreaker，signedcursor的context/expiry/编码在应用层实现。避免每row嵌套查询，验证执行数量和实际投影。隔离代表数据用PG EXPLAIN/ANALYZE/BUFFERS定位索引/计划/锁/连接池，不能因MyBatis或AI生成就宣称更快。

## 5. 本轮接入证据

runtime starter 4.1.0/core 3.5.19/MyBatis-Spring 4.1.0由Catalog/锁固定并对齐Boot 4.1.1；配置为`MyBatisPersistenceConfiguration`及`laslog-core/src/main/resources/application.yml`，handlers在`persistence.mybatis`。初次仅接入基础时6项真实PG fixture使后端53项零失败/错误/跳过并通过SDK验证，当时无生产Mapper；见[ADR-0025](../adr/0025-use-plain-mybatis-for-domain-persistence.md#后果与证据)。

随后[W02-A/B](../web-security/security-state-contract.md)提供生产内部`SessionCustodyMapper`/XML及V4–V6保管、刷新意图和回执表。W02-A新增18项、W02-B新增17项，使实际后端88项零失败/错误/跳过（63PG），SDK验证通过。保管默认关闭、使用独立REQUIRES_NEW安全接受事务，不是通用领域事务或已运行OIDC/浏览器功能；业务路由仍拒绝，现D1-A JDBC保留。
