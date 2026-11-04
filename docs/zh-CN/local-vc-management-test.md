# 本地VC管理功能验收环境

- 准备日期：2026-11-04。[English](../local-vc-management-test.md)。
- 持续环境：`LASVCPlugin/runs/management-test/`；命令见[环境README](../../../LASVCPlugin/tools/local-management/README.md)。
- 使用已有LASLOG数据库及真人SSO，不seed用户／管理员／白名单／网关凭据。

当前诊断：进程仍监听，但安全时钟事件影响后台工作，见[2026-11-04 记录](#安全时钟事件2026-11-04)。早先冒烟通过不表示当前完整认证／网关 ready。

## 地址与首次连接

网站`https://127.0.0.1:3443`；真人SSO `http://127.0.0.1:9000`；BFF8090；PG54330。BFF已使用保留配置／key更新，V44→V45成功，保已初始化平台及1位本地合资格管理员；启动后浏览器需重新走SSO。SSO由所属操作员启动。

游戏入口`127.0.0.1:25565`，目标`test-a`→25566、`test-b`→25567。用原版1.18.2客户端，当前固定P／Limbo只验protocol758，其他协议会明确拒绝。Paper26.2后端用固定ViaVersion／ViaBackwards和modern forwarding。连接代理，不直连后端。

首次顺序：网站完成近期密码→登记空网关→本地运行环境脚本`credential`隐藏输入一次性凭据→等待代理启动／自动发现端点→建立两台业务服务器→明确绑定`test-a`／`test-b`。先不给白名单验证拒绝。游戏保持在线，用游戏给出的fragment确认链接及预期SSO账号确认连接。已存在的正版名字须真实正版登录；使用真实官方profile查询，依赖不可用不会假造离线fallback。

## 建议管理验收顺序

准备1位平台管理员＋另1个真人SSO账号，通过邀请入站。无痕／独立浏览器profile分开身份。记录时间、非secret resource／subject ID、requestId、HTTP结果和实际游戏效果；不截图或记录challenge／凭据／密码。

| 步骤 | 网站／操作 | 预期 |
| --- | --- | --- |
| 1 | `/admin/gateways`登记并读发现端点 | 凭据只交付一次；name／port自动出现，未绑定不准入。 |
| 2 | `/manage/servers`建两业务服、发规则、绑定端点 | 独立固定业务ID，不自动授角色／白名单，连接地址仍归VC。 |
| 3 | 入代理、网页确认身份，未获资格时`/laslog enter test-a` | 身份确认可成功，但缺白名单仍拒目标。 |
| 4 | 本人接受规则／申请，管理者明确审核 | 精确版本／确认，pending不授访问，批准创建独立权益。 |
| 5 | 已进入A，再`/laslog enter test-b`且无B权益 | B拒绝，保留A，不踢已有A。 |
| 6 | 明确给B权益后重试 | 真正到达B，可移动／交互，业务状态匹配B。 |
| 7 | 多个独立来源时结束一个 | 其余支持可能保留访问，不把单来源结束当全部结束。 |
| 8 | 玩家在线时结束最后来源 | 领域可能202／pending，另查物理断开和执行回执。 |
| 9 | 不同moderator／holder测封禁、解封、申诉 | 禁本人create／lift／review；ban阻准入不删权益；lift／ACCEPT须近期密码且不授白名单。 |
| 10 | 按已知成员principal任固定服务器管理员 | 仅管理确切scope，不能管理平台网关／其他服；到期／撤销生效。 |
| 11 | 归档／恢复 | 归档阻访问、关待审；恢复保持入口暂停、不复活结束来源。 |
| 12 | 端点解绑／改绑 | 旧准入不能进入新绑定；检查pending／真实断开，业务历史不搬移。 |
| 13 | 通知、资料、权限解释、审计导出 | 明确read／confirm／version／error，解释非可复用ALLOW，通知不自动已读。 |

需近期密码的操作必须用发起浏览器15分钟证据，认证返回后重新检查／确认，不自动重放。旧版本重读。暂停／降级／last-admin保护用独立测试成员，不尝试移除唯一可用平台管理员。

## 已有管理页面与缺口

已有UI：服务器配置／规则／链接／入口、固定管理员、初始／续期审核、直接权益授予／结束／延长、冷却、封禁／申诉、归档／恢复／删除治理、邀请／成员／平台管理员／访客治理、通知／资料／权限解释、审计／保留导出、网关登记／端点绑定／执行检查。

仍有缺口：网关凭据轮换／撤销已有后端API，但完整网站写表单未接；跨SSO用户搜索未提供，须已知LASLOG principal。完整本人／live Minecraft连接管理、一般分页／调查及内容模块不由本部署交付。项目／作品／公告／投票／附件另属后续；Paper waiting／AUTO、现代原始UUID来源／更多client版本、受支持provider／restore／生产验收仍开，不能因为测试服运行就算功能齐全。

删除治理保真实30天期限，无人工execute-now测试入口，不为手测加速而缩短产品规则。代理／全局退出／失联场景仅在此独立测试目标操作，SSO生命周期由其操作员管理。既定失联策略为保已有gameplay、拒新当前授权入服／转服；pending不等物理已执行。

## 验证及当前启动边界

初次准备已启动两台新Paper，并验证真实protocol758 status和console `list`。显式本地上限、当前user／SYSTEM／Administrators目录ACL、新forwarding secret、无复制旧world／player／probe插件。初建flat配置缺layers提示已以显式层修正，后续启动正常加载；一次过早startup `list`遇上游null-level console异常，ready后两台均正常回答，append日志保历史。随机非凭据字节验证DPAPI加解密通过。

### 网关已接入——2026-11-04

用户已启动SSO并明确登记`Main_LAS`网关（`01a1a4ca-2707-7218-9856-5b5246e1c1a6`）。提供的凭据经真实gateway/service核验，以Windows当前用户DPAPI加密保存在已忽略／受限目录，短时私有安装脚本已删除。插件配置／进程参数／本文均无凭据原文。Supervisor已启动Velocity PID41016／25565，只加载Velocity、LimboAPI和正常LASVCPlugin。DB已自动发现真实`test-a`／25566、`test-b`／25567，均present且初始未绑定。两Paper PID7356／9396继续ready，操作前重查PID。

首次真实1.18.2握手在路由前失败，原因是官方名字查询超过原2秒网络期限。只输出public header的Java probe观察首次直连约4.9秒、已有回环HTTP代理约0.6秒。本地BFF以已有外部`HTTPS_PROXY`对应JVM HTTPS代理参数重启为PID36364，排除回环；未加超时、未放宽真实官方查询／身份校验。重启后网站须重新登录。LASLOG目录命令：`python tools/gateway/start-local-services.py bff --executable "<java21.exe>" --https-proxy $env:HTTPS_PROXY`；重启前仅停止已核对身份的旧LASLOG进程，不在受跟踪配置硬编码工作站代理地址。

之后`tools/local-management/smoke.cjs`对持续真实VC通过：随机名临时合成1.18.2客户端经实际官方ABSENT查询进入Limbo，收到正确第一方fragment确认链接（未输出／未打开）并关闭。后端attempt为OFFLINE／PROFILE_ABSENT、连接ENDED及接受物理close；代理和两后端status均通过。这证明握手／等待／challenge交付和结束上报，不证明真人浏览器确认、白名单审核或真实游戏到达。冒烟未seed业务服／profile／admin／权益。接下来人工建两业务服、绑定发现端点，再用真人账号按上表验收。

### 安全时钟事件：2026-11-04

用户报告 JSON `AUTHENTICATION_STATE_UNAVAILABLE`，requestId `1688335a-4cd8-4279-94a0-b649e3a7fffb`。它是 503 认证状态失败，不证明密码错误或管理员权限丢失。

诊断实测：

- 原 BFF36364、edge34636、SSO16632、proxy41016、Paper7356／9396 仍监听各自回环端口，PG 健康。readiness 和匿名 `/api/auth/session` 均 200，后者为未登录。`node tools/gateway/check-local-sso.mjs` 用新匿名 Chromium 经真实 HTTPS 到真实 SSO 登录页，PKCE／state／nonce／Secure host Cookie 均通过；这不测试用户那次已登录请求。
- `management-bff.stdout.log` 从本地 14:44:36 起持续出现 gateway-login maintenance／SSO discovery 不可用。Windows System／Kernel-General event1 在同一时刻记录墙钟跳变：`06:44:35.1076346Z -> 06:44:36.1107356Z`，约向前 1.003101 秒，操作进程为时间服务；后续两次亚毫秒调整是另外的事件。
- 检查原进程两次短时 JFR 采样中的 exception 事件，看到重复 `SsoStateUnavailableException`，以及源于 `GatewayLoginClock.instant:14` 的 `ApiException`；这些采样未捕获 SQL／网络异常。GatewayLoginClock 在墙钟／单调时钟偏差超过 1 秒或时间倒退时锁存拒绝；SSO 对账、近期密码保管有类似 1 秒守卫，密码守卫抛 `SecurityStateException`，会映射到用户错误。时钟跳变对已观察共同失败有强解释力；密码守卫是通向截图错误码的一条可能路径，不是捕获到该请求的异常栈。
- 可用应用日志没有该 requestId；原始 URL、时间和已登录浏览器上下文未捕获，新匿名流程也不能复现。因此**尚未确证截图那一条请求的精确原因**，不宣称已完成 authenticated 红绿回归或恢复。

墙钟稳定后原进程仍保持锁存。上述已观察时钟故障的恢复路径是：协调者确认系统时间稳定，保留配置／密钥有序重启 LASLOG，再新登录并明确重新检查待执行操作。ADR-0024 结束的是旧本地登录／密码证据，不是成员／管理员／业务数据。重启不证明 pending 物理执行完成，须另验后台恢复和真实网关效果。

本次诊断未重启服务、未改 OS 校时政策、未放宽时钟容差／安全检查、未编辑业务数据。JFR 自动结束，`jcmd 36364 JFR.check` 为无录制；私有 capture 保留在已忽略／受限 `build/local-sso/diagnostic/`，不作为公开交接产物。如果核验恢复后同一请求仍失败，应收集 URL／时间／requestId 做聚焦已登录复现，不能假设所有认证错误都同源。

### 时钟故障运行恢复：2026-11-04

用户要求解决后，协调者核对精确 LASLOG 命令／配置及已有外部 HTTPS 代理。15秒墙钟／单调时钟增量差仅-0.003ms，未发现更晚的 Kernel-General 跳时事件。`w32tm /query /status` 报时间服务未启动，因此这些观测不证明主机已具备持续受管校时；本次未改 OS 服务或时钟政策。

通过仓库外临时 JDK attach 维护工具向已核对身份的 detached JVM36364 请求执行 shutdown hooks。日志确认本地18:02:40–18:02:43 graceful shutdown 及连接池有序关闭，未强杀。随后以原配置／密钥、已有外部 HTTPS 代理启动未改动 BFF 制品，新 PID53024。Flyway 验证45项，无新增迁移。HTTPS edge、SSO、proxy 和两台 Paper 保持运行。

重启后已验证：

- BFF readiness200／UP，HTTPS 匿名 session200／false；真实 Chromium 到真实 SSO 的 PKCE／state／nonce／安全 Cookie 检查通过。
- PG 中 SSO discovery 正常推进；最近成功对账为10:03:06Z，在10:03:42Z检查 READY 任务失败数为0。
- 10:04:32Z 时 gateway clock high-water 距当前1.466秒，SSO discovery 距当前0.455秒，证明 worker 已恢复，不只 HTTP 端口能访问。仍有1位本地合资格平台管理员。
- 所查新 PID 启动后日志无 WARN／ERROR，旧日志错误继续作为历史证据保留。

已观察到的进程时钟故障已恢复。用户现在需打开 `https://127.0.0.1:3443/login` 新登录网站，再明确完成近期密码验证、重新检查原操作后重试。旧浏览器／密码事务不能跨重启恢复。真人认证／密码完成及截图请求红绿仍需用户浏览器确认，匿名 probe 不证明这些步骤；pending 游戏执行另需物理证据。

这是运行恢复，未修改时钟容差政策，也不自动修复未来跳时。启动前先校时，运行中避免手动大幅改时间；再次显著跳时仍可能触发保护。原凭据、密钥、管理员关系与业务配置均保留。
