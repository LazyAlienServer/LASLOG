# 管理投票并提交选票

[English](../../collaboration/run-polls.md) · [协作概览](use-collaboration.md)

当前 Web 应用的投票操作仅通过 API 提供。使用获准的客户端和本人当前 LAS LOG 会话。阅读权限与投票资格相互独立：平台、服务器和项目投票默认分别检查活跃平台成员、有效的服务器 Minecraft 资格和活跃项目成员。访客投票还需要符合受众条件及适用的阅读和投票授权。

1. 有权管理者通过 `POST /api/v1/polls` 创建，检查 `GET /api/v1/polls/{id}/authority`，通过 `PUT /api/v1/polls/{id}/draft` 编辑。开放前核对选项、选择规则、资格、结果及隐私模式、截止时间和适用法定人数。手动开放时，带当前版本通过 `POST /api/v1/polls/{id}/commands` 执行 `OPEN`。发布锁定配置，随后在详情核对实际投票窗口。
2. 投票者查看 `GET /api/v1/me/pending-decisions` 或 `GET /api/v1/polls/{id}`。通过 `POST /api/v1/polls/{id}/ballots` 提交完整选票，按动作填写 `optionIds`、`abstention`、`withdraw` 和 `confirmed`。用 `GET /api/v1/polls/{id}/ballots/self` 查询本人当前选票。
3. 仅在投票可见性规则允许时读取 `GET /api/v1/polls/{id}/results`。汇总可见不赋予实名选票查询权。检查终态：取消不产生有效结果，关闭也不代表决议通过。

遭拒时核对当前窗口和资格，不更换身份或试探 ID。状态过期先重读；若提供操作回执，响应丢失后携原键查询 `GET /api/v1/me/poll-operations/by-key`。

## 相关契约

- [投票管理](../../../specs/zh-CN/collaboration/poll-management.md)
