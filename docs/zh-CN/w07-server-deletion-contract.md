# W07-N 受管服务器删除与独立抑制

[W07-P](w07-business-text-retention-contract.md)保删除治理最小历史，沿retain_until清自由理由、reason可NULL且明确reasonExpired。BUSINESS在独立root重放后激活前对账，与原不可变root清理守卫共存；共享邀请理由保他服活动依赖。台账墓碑／最新备份证明及删除不可逆边界保留，下文当时保留描述为历史。

- 日期：2026-10-20
- 状态：服务器root本地实现及2026-10-21验收通过；全域保留／生产恢复／真实游戏仍开
- 基线：V34／`w07-n1`／45定义，V1–V33未改，无生产操作或SSO改动
- [English](../w07-server-deletion-contract.md)

## 已确认政策

仅当前平台管理员可对ARCHIVED服务器申请删除、取消待执行删除、设置／解除hold。用户确认：REQUEST和UNHOLD须发起浏览器／login最近15分钟SSO密码，CANCEL和HOLD不额外要求密码；所有变更仍须理由、确认和已检查版本。申请起等待绝对30天；hold只阻执行不暂停计时，解除保留原截止并明确提示已超期可能立即执行。无人工执行／缩短等待权限。执行者提交EXECUTING前可取消或hold，之后仅能重试不可逆执行。恢复服务器须先明确取消待删，不暗中取消或复活旧请求。

用户选择复用现有PostgreSQL实例的独立台账库，凭据／权限／备份恢复独立，不新增数据库服务。恢复业务库不得覆盖台账；整实例恢复须先取得最新独立保留的台账，缺失／过旧／未验证则保持恢复关闭。单独数据库本身不是独立灾难恢复证据。台账schema／开通由操作员显式完成，不放业务Flyway；测试只用隔离数据库，不开通生产。

## 执行与恢复

当前[W07-O](w07-retention-audit-export-contract.md) V35在root后对账可清共享安全到期；已完成root超过详细审计两年期时不因重放重建旧审计，未完成本地工作仍可要求父证据／intent。永久root墓碑引用不变；下文N计数为当时切片，O综合822项本地边界不证明生产整实例放行。

本地等待请求→独占平台／root锁→重查截止hold取消→提交EXECUTING并抑制普通root展示；不持本地数据库锁进行台账I/O。独立台账幂等追加并验证精确最小SERVER root，再本地删除所属已交依赖、提交最小墓碑及必需审计通知。台账／清理失败保持EXECUTING隐藏并重试，不谎报DELETED。投递失败不撤销不可逆抑制或先前减权。安全生命周期不受普通静音影响，邮件仍CHANNEL_UNAVAILABLE。

root标识／不可逆时间／作用域版本／审计引用／执行ID不可变；独立台账无服务器名／内容／秘密／理由／接收者名单。本地墓碑仅服务器ID、删除时间、审计引用；必要治理审计按所属策略分开保留，root删除优先清服务器业务正文。既有资料／成员／其他服务器／全局身份链接保留。包含被删服的邀请整体撤销未来兑换，不撤其他范围已接受授予；来源配置不能留作隐藏归档。

显式清理manifest覆盖已交V21–V33：申请续期审核／来源／规则角色／封禁申诉／访客范围授权／邀请附加／支持／提醒。受控root清理不全局禁触发器或开放通用审计编辑。未知未来服务器所属存储在接入manifest前阻完成；未实现公告／blob／凭据／游戏不造空执行器，未来安装须扩展manifest／scope版本并证明恢复清理后才可用。

V34启用业务入站须完整独立抑制配置，不能关闭删除开关绕恢复。启动固定外配台账标识、检查独立库身份、在激活业务前重放root，并用独立有限worker重试本地执行。恢复须隔离并完成运维要求的保留／当前SSO安全／投影对账再开放，单独抑制重放不是整个平台恢复放行。默认关闭的普通产物仍仅探针且无需台账连接；容器测试不证明生产备份新鲜度／整实例恢复或目标主机验收。

## API／页面与验收

平台独占GET `/api/v1/servers/{s}/deletion`、GET `/deletion-history`（最近100条治理记录）、POST `/deletion`：当前SSO／login／epoch／平台profile、精确root与请求版本、≤512理由／确认及所属密码。POST严格`{serverId,action,requestId:null|UUID,expectedRequestRevision:string,reason,confirmed:true}`加server If-Match，无execute动作。目录增加`server.deletion.request/cancel/hold` SYSTEM_ROLE／SERVER_PLATFORM_ADMIN，不范围委派；hold键涵盖HOLD／UNHOLD但密码政策不同。

状态为no-store envelope `{serverId,serverRevision,serverState,requestId,state,revision,requestedAt,dueAt,irreversibleAt,emailStatus}`；无请求NONE／版本0／空时间。墓碑DELETED／版本0，无请求或旧服务器元数据，保原不可逆时间；优先于从旧备份恢复的取消请求，不改写取消历史。请求排序用数据库生成序号，不依赖静止时钟下随机UUID顺序。治理理由／操作人属于另行授权最小历史，不放普通通知正文。

待删先明确取消才可RESTORE；EXECUTING／DELETED的普通配置历史／参与者路由不泄旧业务内容。root清理同时删除普通提醒信箱／outbox／元数据，避免删除上下文后留下不可解析通知。无自动重试／存储／SSO返回执行，密码版本失败须重查。页面可独立输入已从普通列表隐藏的server引用，明确读取转义治理历史，诚实说明超期解除hold和不可逆执行。见[操作恢复规程](server-deletion-operations.md)／[ADR-0030](adr/0030-separate-server-suppression-database-from-business-restores.md)。

### 已执行验收——2026-10-21

- **542普通+105 SDK+144 BFF+7 host＝798项**，零失败／错误／跳过；服务器领域243／entry BFF82。相比M778新增14真实PG、3 BFF／PG、3调度／启动政策测试。独立库runtime角色拒绝DELETE／UPDATE／直接INSERT／改head；精确追加幂等、错身份／冲突root拒绝。精确30天、超期hold原截止、密码拆分、版本／待删阻恢复、必需申请／最终intent、最终SQL真实SSO到期、取消执行竞态、台账故障／先追加后清理失败重试、未知owner、墓碑不复用、checkpoint回退拒绝通过。
- 完整root图覆盖审批／续期循环、direct／MEMBER_INVITATION来源、访客资格、规则确认角色、封禁申诉、支持及普通提醒元数据；真正擦除root，保其他服已接受来源和成员，撤仍ACTIVE跨服邀请、不改已EXHAUSTED邀请，事务root上下文外普通不可变行删除仍拒绝。
- 真实PostgreSQL pg_dump／另一业务库恢复再现旧server／来源和较早已取消请求；后来独立删除root两次幂等重放清旧权限正文、保profile，当前状态以最小墓碑而非旧取消为准。这是服务器root恢复证据，不证明生产台账备份最新性或全平台保留／当前SSO恢复放行。
- 完整build／host／SDK／BFF使用固定`.20261007.1` module metadata通过；POM-only SDK／BFF及独立POM-only opt-in BFF bootJar通过。ZIP检查普通／host／BFF含V34／删除service-executor／独立PG client，仅BFF含SDK／删除controller-runtime-scheduler，无测试类。无SSO改动构建启动、生产开通迁移／权限变更。
- Node24.19.0／Yarn4.12.0 immutable／ESLint／Stylelint／typecheck／静态生成及 **141unit+141browser／HTTP**通过；新增4unit／5browser覆盖严格无损／空值／30天一致／墓碑DTO、明确双版本申请、hold动作确认失效／密码拒绝无返回重放、执行态安全状态不可取消、有限转义明确治理历史、375px大字／reduced-motion／键盘横屏。最终外部Chromium／单worker，无重试超时默认或存储策略绕行。
- 初始回归修正旧owner可用性断言（未配置删除仍不可用）、Stylelint声明、COPY与JDBC恢复夹具不匹配（pg_dump改INSERT格式）、错误期待将已耗尽邀请改为REVOKED。最终报告全绿；原容器关闭连接及Windows Nitro file-URL警告仍为观察。

未来全域保留删除／内容／游戏真实SSO-TLS主机及完整W07／M2仍开；本轮确实擦除服务器所属正文，通用按年龄审计／session／通知清理和生产整实例恢复另行完成。
