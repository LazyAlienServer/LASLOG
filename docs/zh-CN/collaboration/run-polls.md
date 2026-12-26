# 管理投票并提交选票

[协作概览](use-collaboration.md)

使用本人 LAS LOG 登录，打开「投票」。默认浏览所有当前可读的投票，按范围或标题筛选；「我可管理」只列你可直接管理的内容。新建先核验范围，填写问题和选项；披露、隐私、访客、期限和法定人数位于「高级设置」。核对配置并保存，另行开放才会冻结契约。
能阅读题目不等于能投票：平台、服务器和项目投票默认分别检查有效平台成员、有效服务器 Minecraft 资格和有效项目成员。访客还须符合受众条件及适用授权。

1. 有权管理者通过 `POST /api/v1/polls` 创建，检查 `GET /api/v1/polls/{id}/authority`，通过 `PUT /api/v1/polls/{id}/draft` 编辑。开放前核对选项、选择规则、资格、结果及隐私模式、截止时间和适用法定人数。手动开放时，带当前版本通过 `POST /api/v1/polls/{id}/commands` 执行 `OPEN`。发布锁定配置，随后在详情核对实际投票窗口。
2. 投票者查看 `GET /api/v1/me/pending-decisions` 或 `GET /api/v1/polls/{id}`。通过 `POST /api/v1/polls/{id}/ballots` 提交完整选票，按动作填写 `optionIds`、`abstention`、`withdraw` 和 `confirmed`。用 `GET /api/v1/polls/{id}/ballots/self` 查询本人当前选票。
3. 仅在投票可见性规则允许时读取 `GET /api/v1/polls/{id}/results`。汇总可见不赋予实名选票查询权。检查终态：取消不产生有效结果，关闭也不代表决议通过。

遭拒时核对当前窗口和资格，不更换身份或试探 ID。状态过期先重读；若提供操作回执，响应丢失后携原键查询 `GET /api/v1/me/poll-operations/by-key`。

获准查看结果时，每项条形图显示票数和有效参与人数占比。弃权算参与，撤回不算；多选合计可超过 100%。结果区不显示个人选票。决策关闭后查看法定人数与最终结论。

## 相关契约

- [投票管理](../../../specs/zh-CN/collaboration/poll-management.md)
