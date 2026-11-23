---
status: accepted
---

# 按登录分支隔离Minecraft绑定的名字路由写入

2026-11-20[V65](../minecraft-gateway/legacy-route-governance-contract.md)增加普通首绑写之外明确人工治理：平台CLEAR/明确SWITCH、持久missing/present revision、拒旧pending proof及精确confirmed route保留。UUID_HINT、binding/资格/SSO屏障不变，两动作清残留window不开户；不授admin身份绑定CRUD。

2026-11-19／V64[PREMIUM解绑](../minecraft-gateway/premium-identity-release-contract.md)两分支均不写compatibility route/window；精确PREMIUM UUID最新RELEASED cutoff在register/challenge消费拒旧release前stored attempt，允许新代fresh证明，不复用旧owner consent。不改下方分支规则、OFFLINE或未定legacy管理/retry政策。

2026-10-27用户明确接受ADR-0021原建议写策略：

- UUID_HINT绑定／当前owner确认不创建覆盖或失效compatibility name route-window，相反兼容路由不拒该分支身份归属。
- LEGACY_NAME首次绑定或当前身份owner明确确认时，原子建立缺失case-fold name route，已有route不可覆盖，接受确认前继续核generation-mode。
- 经UUID_HINT已绑定的身份以后无UUID登录，须当前owner确认才建立缺失route，不需解绑重绑、不从旧link自动造route。
- legacy route建立后失效共享临时retry window；不选择R02-R03开重开信号或管理员reset-switch／live-session政策。

身份归属仍为(mode,UUID)及browser principal，新offline physical连接仍每次owner确认，case-sensitive offline UUID及存档独立，绑定不授target admission。见[W09-C](../minecraft-gateway/minecraft-browser-confirmation-contract.md)，[English](../../adr/0034-isolate-minecraft-binding-route-writes-by-login-branch.md)。

本地验证补充：已确认登记／读取／重放重核当前 SSO／绑定／legacy 代次，最终 SQL 到期失败整笔回滚登记。完整普通636及选定 BFF93零失败／错误／跳过；完整 native／浏览器／准入验收另行推进。

2026-10-28运行补充：[W09-C §4](../minecraft-gateway/minecraft-browser-confirmation-contract.md)已验隔离真实 legacy-OFFLINE native／Limbo／browser／BFF／PG确认，含当前owner重连及关闭／迟到／替换／过期边界：6场景／64条具名检查、插件78、前端157unit／5项browser。未把已接受政策扩大为窗口开启／route管理或生产／native PREMIUM／provider验收；上文完整套件计数保留当期范围。
