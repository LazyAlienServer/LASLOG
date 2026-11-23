# 使用受约束的恢复管理员

> 对应英文 ADR：[`0014-use-a-constrained-recovery-administrator.md`](../../adr/0014-use-a-constrained-recovery-administrator.md)

## 决策

没有可用管理员时走本地主机授权工具，不用隐藏账号/手改库。目标用户完成近期 SSO 密码认证，主机核对主体后才建立最多 1 小时的受限恢复权限；按 ADR-0023，V1 不要求 MFA。

## 关键后果

- 声明有效 10 分钟、单次使用；操作员不接触密码、cookie 或 token。
- 仅本地 OS 管理员和 `laslog-recovery` 组可用，无远程恢复 API；证据写入 LAS LOG 安全审计和受保护 OS 日志。
- 恢复管理员只能查看管理员状态、暂停不可访问管理员、创建一名正式平台管理员、关闭恢复模式和查看本次审计，不能访问普通业务、删除内容或导出审计。
- 正式管理员建立后恢复权限立即结束；首次安装且从未初始化时的一次性 bootstrap 也要求近期 SSO 密码认证和主机确认。

## 本地实现证据——2026-10-12

[W05-B](../platform/host-recovery-contract.md)新增V11原browser/login/generation claim/明确activation/逐operation host证据/唯一自身正式建立/独立append-only审计。同一非Web产物runtime选择Windows/Linux、不迁移/重启custody。Windows预配Event Log核验DACL/retain-archive/readback；Linux用真实UID/groups/kernel loginuid与root预配kernel append-only文件、protectedparent/mode/无额外ACL/force-readback。Linux原生正负/并发隔离已验，Windows演练/目标host retention/真实SSO待验。共享账号禁止属运维、identity记录不证明。普通last-admin/通知投递/retention另完，不改已接受能力。
