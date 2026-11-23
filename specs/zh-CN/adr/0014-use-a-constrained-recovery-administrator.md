# 使用受约束的恢复管理员


## 决策

没有可用管理员时走本地主机授权工具，不用隐藏账号/手改库。目标用户完成近期 SSO 密码认证，主机核对主体后才建立最多 1 小时的受限恢复权限；按 ADR-0023，V1 不要求 MFA。

不从工具直接授予永久管理员权限，以免选错账号或恢复入口失陷后留下无限制权限。常设应急网页账号会持续暴露另一套认证入口；手改数据库会跳过不变量、通知、恢复关闭和审计。V1 以特权主机访问为基础设施信任边界，不增加独立的离线恢复签名密钥：它会增加保管和丢失风险，不能防住已完全失陷的主机管理员。

## 关键后果

- 工具生成十分钟有效、单次使用的声明；操作员不接触密码、Cookie 或令牌。在主机上确认已验证的签发者和主体前，声明不授予权限。
- 初始化和恢复仅通过本地命令，由 `root/Administrator` 或专用 `laslog-recovery` 操作系统组内可单独识别的成员执行；禁止共享主机、SSH、远程桌面或云控制台账号。无远程恢复 API 或额外恢复私钥。
- 恢复管理员只可查看管理员状态、暂停无法访问的管理员、创建恰好一名正式平台管理员、关闭恢复模式及查看本次审计；不能继承普通平台权限、读取普通业务或用户数据、删除内容、导出普通审计、延长自身权限或创建另一名恢复管理员。
- 权限一小时到期，正式管理员成功建立后立即结束。恢复动作写入独立的追加式安全审计，之后通知所有平台管理员。初始化和恢复的证据必须在权限生效前同时写入 LAS LOG 安全审计及受保护的操作系统日志；V1 不要求远端追加式日志服务。
- 首次初始化仅在从未成功初始化且平台管理员为零时可用，仍须近期 SSO 密码和主机确认；一旦成功永久关闭，不能代替此后恢复。SSO 故障及 LAS LOG 数据丢失分别走 SSO 或数据库恢复流程，本机制只解决缺少可用的平台管理员。

## 本地实现证据——2026-10-12

[W05-B](../platform/host-recovery-contract.md)新增V11原browser/login/generation claim/明确activation/逐operation host证据/唯一自身正式建立/独立append-only审计。同一非Web产物runtime选择Windows/Linux、不迁移/重启custody。Windows预配Event Log核验DACL/retain-archive/readback；Linux用真实UID/groups/kernel loginuid与root预配kernel append-only文件、protectedparent/mode/无额外ACL/force-readback。Linux原生正负/并发隔离已验，Windows演练/目标host retention/真实SSO待验。共享账号禁止属运维、identity记录不证明。普通last-admin/通知投递/retention另完，不改已接受能力。
