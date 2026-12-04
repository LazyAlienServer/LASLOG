---
status: accepted
---

# 通过持久网关命令执行游戏权限收紧

2026-11-20／V67独立批准[平台exact单连接END](../minecraft-gateway/platform-connection-end-contract.md)：跨服当前platform admin inspect，END/重放理由及发起login15m密码。复用恰一CONNECTION/globalEND和不可变operation map/原owner物理ACK；自由理由仅private audit，machine固定reason。不改plugin/wire，也不代表服管保VC移离效果。

V68 实现[服管条件 exact END](../minecraft-gateway/scoped-connection-end-contract.md)：native owner 在一次性 claim 前后核对同一当前到达。别处／未知／过时不动作，丢失 claim 确认仍为 uncertain；独立命令／回执通道不回退全局 END 或 FENCE。固定实验 provider 实证一例，不是生产或正式 provider 矩阵。

T03本人后续（2026-11-19／V63）：[明确结束本人连接](../minecraft-gateway/own-minecraft-connection-end-contract.md)同事务为存储的本人connection/native owner捕获恰一既有global END_CONNECTION；operation按不可变映射读取，不用累计source counters，只有accepted exact closure可给PHYSICAL_CLOSED。不改machine wire/provider行为，依批准本人减权不加近期密码；服管current-target条件执行仍独立不可用。

W09-J2026-10-30：[插件配置入口](../minecraft-gateway/configured-plugin-entry-contract.md)在配置runtime中必须启执行轮询及持久关闭捕获、独立网络lane和provider确切channel；只是既有决定接线，不新增权限或外部插件依赖。实验provider／现代来源／生产门槛仍明确。

W09-I2026-10-30：[调度自然到期](../minecraft-gateway/natural-expiry-contract.md)验证既有领域worker无需新准入即可驱动确切owner物理关闭。末来源／重叠／访客／失联／batch1共6／89通过，独立调度覆盖不增能力或插件依赖。本地延迟观察不等生产SLA，也不为失联执行设有限时限。

2026-10-29依赖澄清：插件仅LASLOG HTTP＋自身本地journal，用户不希望增加独立外部插件依赖。曾讨论的后端restore-checkpoint service／store未选择／未实现，本ADR不要求插件连接它。[隔离恢复边界](../../../docs/zh-CN/operations/recovery.md#核对配对备份并恢复)仍需独立验证备份／WAL最新性，不宣称自动回退识别。

W09-H2026-10-29：[已观察物理关闭恢复](../minecraft-gateway/native-closure-recovery-contract.md)补forced opaque close捕获、进程死后原历史重投／读取及V43独立物理证据。business END／reason-only不证明物理关闭。[ADR-0037](0037-preserve-established-gameplay-during-laslog-outages.md)明确LASLOG失联保既有gameplay、拒新入服／转服，pending不等执行成功。

W09-G2026-10-29：[全来源报告](../minecraft-gateway/game-reduction-reporting-contract.md)将本决定应用到既有来源mutation及受保护累计object状态，opaque主体归属跨详情清理，并验18／184 native active收紧。gateway revoke不为失效credential豁免当前认证，未领取仍pending。不改决定、不增human能力。

W09-E复现及时旧ALLOW在缩权提交后仍到达，用户于2026-10-28接受网关主动长轮询、持久指令、owner安装屏障及物理执行回执。

- 与已实现限制同事务保存确切connection／native handle／target及单调execution-version floor；指令不带浏览器凭据、人类私密身份或可复用game permit。
- 长轮询使用当前service凭据和独立短事务读取；有界独立executor在数据库事务外等待，至少一次投递直到ACK，不额外开放代理HTTP端口。
- ALLOW除当前策略fingerprint外带数字执行版本。网关在确切native owner先安装target／global floor，再允许迟到callback claim。低于floor的在途已claim或active目标须结束确切物理连接；保留无关健康目标，恢复授予不复活旧版本。
- ACK须在屏障及旧native工作处理完成，或实际物理关闭后提交。后端仅有独立接受的native关闭信号／fact才接受物理回执；既有CLOSED可对账丢ACK，DB／session过期或本地context缺失不算物理证据。
- V1 使用确切归属、执行版本及已接受的关闭证据证明状态先后；[执行时间戳](../minecraft-gateway/gateway-execution-command-contract.md#归属与协议)只记录 UTC，不因时钟回拨否定合法回执，也不用于推断物理执行。
- 丢回执回复时按同一无secret命令幂等重交，client／HTTP／队列有界。崩溃后无持久本地证据可保留ENFORCEMENT_PENDING，不造ACK。最小不可变命令／来源引用及执行墓碑在详情／root删除后保留。
- 区分领域变更与游戏执行，首轮为权益结束提供pending／applied查询，不改变稳定详情ETag；不据此宣称未实现资源／provider／恢复边界已全部物理执行。

实现契约：[W09-F](../minecraft-gateway/gateway-execution-command-contract.md)。不放宽ADR-0006，长轮询送达本身不等于执行ACK。

2026-10-29本地验证：V41及有界main HTTP／poller／owner-floor／物理关闭回执已实现。后端672、选定BFF95、插件91、前端160unit／16受影响browser及三个隔离native任务零失败／错误／跳过。转服10／96阻止E迟到旧ALLOW，验active物理终止和丢ACK重投。送达／执行前仍pending；生产provider／重启／latestness／全来源响应集成仍分开。
