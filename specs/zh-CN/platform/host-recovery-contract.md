# 主机确认初始化与受限恢复

- 日期：2026-10-12
- 状态：本地持久化、BFF/网页、隔离主机上下文与Linux原生日志已验；Windows保护日志及目标部署/真实SSO待验
- 依据：[ADR-0014](../adr/0014-use-a-constrained-recovery-administrator.md)、[ADR-0023](../adr/0023-use-password-reauthentication-without-mfa-in-v1.md)、[权限矩阵](permission-matrix.md)、[平台准入与邀请](entry-invitation-contract.md)、[近期密码验证](../web-security/password-evidence-contract.md)

### 主机控制台到期提示——2026-11-01

主机工具现显示领取状态、UTC到期时间、带offset／时区的本地到期时间及当前本地时间。`issue`明确绑定、主机确认、浏览器激活须在原十分钟内完成。`confirm`在提示输入subject前拒绝已过期领取，输入后再次检查；权威确认阶段与期限相关的STATE_CONFLICT明确显示`CLAIM_EXPIRED / 领取凭据已过期`并提示重新签发／绑定。其他冲突保留真实code。预期确认失败以非零退出码结束，不再只给launcher通用堆栈；不自动重试或授予。后端事务及最终期限校验不变。12项host-tool测试通过（5控制台回归、1真实PG上下文、6原生Linux），零失败／error／跳过，已重建host-tool JAR。这些提示不代表新增Windows受保护日志正向验收或真人初始化成功。

## 1. 权限与时限

主机签发严格十分钟有效的随机 bearer，仅在交互控制台交付一次。数据库只存外部 custody key 加领域分离的 HMAC，不能还原秘密，也不把 bearer 放进日志或命令参数。浏览器在当前 SSO 主体下明确确认并 POST，且必须具备本登录近期密码证据。绑定固定 issuer、不可变 subject、稳定 login ID 和 BFF process generation，不创建 profile 或权限。

主机显示已绑定 issuer/subject，操作员输入精确 subject UUID。LASLOG 先提交准备审计，释放数据库锁后写入并读回受保护 OS 日志，再对未变化绑定提交 OS receipt。浏览器还需在原 claim、当前 SSO 观测、本登录和近期密码都有效时明确激活。绑定、主机确认、访问页面均不自动激活。

`BOOTSTRAP` 只允许永久 gate 从未初始化且零管理员记录。激活为当前主体建立/提升成员 profile、建立正式管理员、原子提交审计/outbox 与 initialized，并关闭 claim。后续过期、删除或全部管理员不可用也不重新开放 bootstrap。

`RECOVERY` 只允许已初始化且无可用管理员。可用性指分配 active、member、未平台暂停、未 terminal，以及当前权威 SSO ALLOWED。相关管理员的观测必须全部明确；query/epoch/credential/clock 不确定时阻断，不能当作管理员不存在。本地上限是 100 条管理员记录，超出返回不可用并需排查。

恢复激活不创建普通 profile/member/admin。仅原浏览器/login 可使用严格一小时的受限 claim。每次受保护调用仍检查当前账号/login 和十五分钟密码证据；重新输密码只允许剩余小时内继续动作，不延长一小时。退出、重启、登录 epoch 变化或平台暂停均阻止复用。锁后与事务返回前重查相关时限。

## 2. 受限动作与并发

仅支持 `ESTABLISH_SELF`、`SUSPEND_ADMIN`、`CLOSE_RECOVERY`。建立动作将当前认证 claimant 设为唯一一位新正式管理员并立即结束恢复；本切片没有任意目标账号选择。暂停只针对当前 active 但不可用管理员的内部 principal ID。关闭不授正式权限。可查管理员状态和本次恢复安全审计，不授邀请、服务器、项目、内容、删除、普通审计导出或平台继承权限。

每次修改需 1–512 字符、无控制字符原因和明确浏览器准备确认。每 claim 最多一个 pending operation。主机显示 issuer/subject/action/target/reason 并要求输入精确 operation UUID；OS receipt 和 LASLOG 确认提交后，浏览器再明确 apply。准备不改权限。正式建立前若已有管理员恢复可用则冲突；暂停前重查目标可用性。

安装范围最多一个 open claim，通过 PG 唯一索引及独占平台 gate 串行化。签发响应丢失不能重放秘密，须主机 close 或等到期再签发。绑定/确认/激活重试只返回同登录状态，APPLIED 重试返回原 claim，不重复授予。冲突/过期需明确查询，无自动修改重试。不含秘密的 claim 引用和 pending-operation GET 支持密码页往返后恢复显示。

浏览器锁顺序：SSO epoch/精确 observations → BFF marker/sid/login/password → 独占 platform gate → claim/operation → principal/profile → audit/outbox。远端查询在锁外。主机两次本地 phase 只持 platform/claim/operation 锁，原生日志在锁外。管理员快照锁后重查；锁等待或完成写入后的账号/密码/login/claim/recovery 到期可整体回滚。

## 3. API 与网页

浏览器入口须显式启用平台入站及[浏览器登录](../web-security/bff-runtime-contract.md)，提供匹配的会话撤销同步、发行方对应的资格查询和外部密钥；默认关闭。业务 JSON 为 `{requestId,data}`，错误安全且不缓存；POST 检查精确 Origin 和本会话 CSRF，拒绝未知字段。

| 方法/路径 | 输入/结果 |
| --- | --- |
| POST `/api/v1/host-claims/bind` | `{token,confirmed:true}` → claim |
| GET `/api/v1/host-claims/{id}` | 原浏览器 claim |
| POST `/api/v1/host-claims/{id}/activate` | `{confirmed:true}` → claim |
| GET `/api/v1/recovery/{id}/administrators` | active recovery 当前管理员可用性 |
| GET `/api/v1/recovery/{id}/audit` | 本次 active recovery 最早 100 条按时间排序事件 |
| GET `/api/v1/recovery/{id}/operation` | 本次 pending operation 或 null |
| POST `/api/v1/recovery/{id}/operations` | `{action,targetPrincipalId?,reason,confirmed:true}` → prepared operation |
| POST `/api/v1/recovery/operations/{id}/apply` | `{confirmed:true}` → claim |

无 HTTP 签发/主机确认/OS 日志配置接口。状态/过期冲突 `STATE_CONFLICT`；缺近期密码 `RECENT_AUTHENTICATION_REQUIRED`；SSO 不确定 `SSO_STATE_UNAVAILABLE`。原 BFF guard 对真实 DENIED 结束浏览器，拒绝旧 epoch。bearer 格式目前复用 `INVITATION_UNAVAILABLE` 解码错误，不泄露主体。

工作台分步骤绑定→主机确认→明确激活、准备→主机确认→明确 apply，显示当前 subject/mode/deadline/action/target/reason 和非秘密引用。成功绑定、结束或卸载清 bearer，不放 URL/持久存储。错误清 displayed authority；密码页返回不重提。到期隐藏动作，实际授权始终由服务端决定。正式管理员显示需用户明确刷新入站状态；关闭本身不证明授予成功。

## 4. 主机工具与双审计

`hostToolJar` 单独构建 `-host-tool.jar`，入口 `PlatformHostApplication`、非 Web、无应用 component scan/会话保管或 scheduler startup/Flyway migration。不得带 BFF property 同构建。要求已迁移 V11、显式 host-tool/service-access/keys；用受保护外部 `config/host-tool.yml.example` 副本经 `SPRING_CONFIG_ADDITIONAL_LOCATION`。启动不轮换/结束已存在 BFF 浏览器会话。

同一Java21主机产物支持 **Windows和Linux**，启动按实际JVM系统选择，无build flag/profile/request OS选择；未知系统明确拒绝。业务服务保持平台无关。主机身份/授权先于datasource配置，无自动配权限或弱审计回退。

Windows取当前token SID/name，要求enabled Administrator或本地`laslog-recovery`。Linux用root保护的native `id`取real/effective UID、账号和真实进程组，从受保护`/etc/group`解析专用local组，要求effective root或组成员；另记kernel `/proc/self/loginuid`，未设明确记录，`USER/SUDO_USER/SUDO_UID`不能提供身份。共享账号仍运维禁止，身份记录不能证明个人使用。

基础设施操作员需另行预配 source/channel `LASLOG-Recovery`、ACL 和保留归档，identified recovery users 仅 read/append。工具不创建组/source/channel/privilege。要求 enabled、非 circular retain/archive、DACL allow 仅 SYSTEM/Administrators/可选 recovery 组；组只允许 read/write，不能 clear/改 ACL/ownership。未知 ACL/不可用 native fail closed。1101 event 记录 operation/claim/phase/operator/issuer-subject/target/reason，不记录 bearer/password/OAuth Token；UTF-8、有界进程/输出和精确 write/readback 生成 receipt。

Linux另需外部`LASLOG_HOST_AUDIT_PATH`，绝对normalized且仅字母/数字/点/下划线/连字符/斜杠，指向预配regular host审计文件。必须root-owned/single-linked，root-only0600或root:`laslog-recovery`0660。所有parent root-owned/无group-other写权限/无symlink；额外POSIX ACL、symlink/hardlink目标及非root所有者拒绝。必须kernel append-only `chattr +a`，不可immutable `i`阻写；缺保护/不支持filesystem无receipt。

Linux在进程间锁下追加UTF-8 JSON-lines、`FileChannel.force(true)`持久化、精确读回新字节并重查dev/inode/protection。历史末行不完整则阻断，无truncate/create/repair/自动rotation。随机eventID和SHA256关联receipt；锁等/原生命令输出及时间有界。前置为procfs、root保护的GNU coreutils `id/ls`和`/usr/bin/lsattr` e2fsprogs、支持append-only的filesystem，不依赖systemd/journald/syslog。归档轮换保留由infra维护，application operator不清flags/history。root/Administrator仍属于已接受host信任边界，不能宣称本地文件防御已攻陷特权主机。

独立 LASLOG host-security 表 application operator append-only、保留两日历年。prepared/OS-received/applying/applied 以 claim/operation 关联。OS 成功 DB 失败无权限激活，重试可写另一关联 OS event 后提交 receipt。审计或必要通知 intent 提交失败整体回滚 grant/suspend/close/consumption。恢复激活、正式建立、apply、host close active recovery 对管理员提交 outbox；PENDING 非投递。原生 ACL/archive/retention 管理、受控到期 purge、普通 admin 审计视图和完整失败 telemetry 待完。

## 5. 已验与待验

2026-10-12执行：**普通136＋SDK105＋BFF47＋host-context1＝289项，零失败/错误/跳过，其中255真实PG**。B较A271新增14恢复PG、3 BFF PG、1 host-context PG。普通/host产物隔离及固定SDK POM-only opt-in BFF打包/hash/version通过。前端lint/type/static、**33单元＋26浏览器/HTTP**通过，外部选择缓存Chromium、无工作站路径进源码。

跨平台后续：**普通138＋SDK105＋BFF47＋host7＝297零失败/错误/跳过**，255PG与6native Linux容器，加JVM/API/HTTP。新增2dispatch只初始化当前OS/未知拒绝，`verifyHostTool`执行Linux真实authorization/audit/concurrency/timeout；无新migration/dependency/生产预配。

PG 覆盖双确认/无自动权限/浏览器主体秘密隔离、真实锁等 claim 到期/并发激活/永久 bootstrap closure、可用与未知管理员拒绝、受限暂停/唯一正式建立立即关闭、一小时、退出/重启/epoch、OS/DB/audit/outbox 故障与回滚、append-only、V10→V11 无 seed。BFF 验密码/envelope/no-store/Origin/CSRF/strictJSON/host-only 无 web permit。独立 real-PG host-context 证明 marker generation/active 浏览器行不变。

前端 DTO/无 auto activation/host confirmation-explicit apply/缺密码单请求/不持久 secret/375px大字到期无动作已验。精确报告和命令在前后端 README。

Linux原生验收在隔离Java21 Linux容器执行真实adapter：root/recovery-group追加读回、普通user拒绝、伪造env拒绝、kernel禁止truncate、错误owner/mode/flags/links/不完整文件拒绝、并发完整记录、native timeout有界。只预配一次性container账号日志，不改工作站。fixture仅为预配+a加`LINUX_IMMUTABLE`，生产工具不改attributes。

Windows真实elevated/group/保护Event Log正向未在工作站演练预配。目标主机需按选用OS核验storage/权限/retention、denied user/missing-full log/readback/correlated retry。actualSSO/OIDC/query client/publicHTTPS/SecureCookie/reachable back-channel仍用户后置SSO-05。无生产initializer/admin；W05普通治理/last-usable/profile/scopedvisitor/通知、W06issuer/poll/game待完。
## W07-O 本地审计保留后续

[W07-O](retention-audit-export-contract.md) V35受控清无活动claim依赖的到期本地主机安全审计，不清原生OS日志、不证明目标主机存储保留身份验收；原OS证据先于权限及当前host-login-password门槛不变。综合822 JVM／SDK／BFF／host及145unit+145browser验证本地共享边界，前文local purge待完为历史，原生运维仍独立。

## 阶段一主机流程豁免（ADR-0039）

- [ADR-0039](../adr/0039-laslog-people-directory-handles-and-local-profile-disclosure.md) 与[人员身份、目录与资料披露契约](people-directory-and-handle-contract.md)引入统一人员初始化门禁时，对本契约确立以下硬性保护边界：
  - `BOOTSTRAP` 与 `RECOVERY` 全流程（绑定、激活、查询管理员状态、准备与执行 `ESTABLISH_SELF`／`SUSPEND_ADMIN`／`CLOSE_RECOVERY`）**永不受人员初始化门禁阻断**，继续允许 `UNENTERED` 或待初始化主体在满足主机确认与近期密码前提下执行。
  - `PlatformRecoveryService.usable()` 与 `noUsable()` 判定**严禁依赖人员初始化状态**，维持 `active && member && !suspended && !terminal && SSO ALLOWED`；经 `BOOTSTRAP` 或 `RECOVERY(ESTABLISH_SELF)` 建立的新普通管理员在符合该谓词时立即计为 `usable`，恢复流程正常关闭。本人可独立完成初始化（必要 `@handle` 与成员 QQ、可选 `displayName`）后再调用普通治理接口；冲突或中断可从本人状态继续，不重新开启主机恢复。
  - `Recovery Administrator` 既不展示在社区目录的本地平台管理员标签中，也不具备普通平台治理查询权限。
