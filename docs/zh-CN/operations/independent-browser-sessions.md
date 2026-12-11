# C2 独立浏览器登录：部署与恢复

[English](../../operations/independent-browser-sessions.md) · [架构契约](../../../specs/zh-CN/web-security/independent-browser-session-contract.md) · [发布记录](../../releases/0.1.0-c2.4.md)

## 部署闸门

1. 使用发布记录中的配对版本。`0.1.0-c2.4` 沿用 `0.1.0-c2.3` 的 LASSSO 身份提供方（OP）及其 V20 数据库。停止旧写入者后迁移 LASLOG 业务库至 V88；V86 是第一批的迁移上限。不要把 OP 或参考 BFF 的迁移用于 LASLOG。首次从 C2 之前升级时，LASLOG V82 建立新的正式进度，不可转用影子 ACK 或转换旧 Cookie；已运行的正式流保留已提交进度。
2. 登记精确 TLS callback、post-logout 和 session-required BCL URI。启用 `laslog.bff.enabled` 并将 `laslog.formal-stream` 绑定到已登记的精确发行方和受众（公共 client ID）；其机器凭据与 `service-access` 分开。开放前核对初始 epoch、签名与 JWKS 信任、正式流和对账容量、独立恢复输入、UTC 及告警。保留完整的 BFF、会话托管和退出配置；不要导出秘密或整个生效环境。
3. 仅对**新登录**启用 `las.sso.client.session-mode=independent`。首选显式设置 `las.sso.client.session-idle-lifetime=P14D`、`las.sso.client.session-absolute-lifetime=P30D`；经保留期、失联暴露和容量核定，可选 `P90D` 绝对期。省略独立期限时仍为 2 小时／24 小时；legacy 仍是默认模式且绝对上限 14 天。持久 Cookie 独立选择。仅记录生效模式、两项期限及其配置来源，不记录秘密。隔离验证重启、迟到回调、撤销、追赶及恢复；普通进程重启已结束上一代登录，不需要轮换 epoch。
4. 签发长期登录前，先设置对应 OP 受众的 `c2_recipients.max_session_absolute_days`（默认 14）。按发码当时的受众上限保存不可变参与记录，截止为原授权码到期＋配置天数＋1 小时。初登 ID Token 的签名 `las_participation_retain_until` 为该行的实际截止，向下取整到 UTC 秒；承诺不足或非法拒绝登录，后续调大不补足早期记录。只有历史 14 天契约允许兼容旧 OP 缺此声明；未核验声明的旧 SDK 不能调低该受众的历史下界；策略调小不缩短旧行。无匹配 BCL 屏障覆盖 90 天＋1 小时，不随当前策略缩短；正式事件历史另有 30 天窗口。不以 ACK 或 OAuth 凭据到期作为参与记录可清理的依据。
5. P1 客户端和严格后端同步切换；兑换不再送 `qq`，不得将旧页面留在不兼容接口上。校验两个头像规格及独立抑制重放前，不开放新头像读取；核对非活跃对账覆盖、积压、容量和当前机器／游戏资格。

健康链路的撤销传播与完全失联不同。失联时，未送达的远端撤销可能要等剩余空闲期（无活动）或原绝对期的剩余时长（有活动）才自然阻断。更长期限减少 OIDC 往返但扩大这个窗口，不会延长近期密码证明或绕过业务授权。

## 恢复与回退

同 epoch 缺史时，在屏障内验证受众、epoch、快照清单摘要、固定切点和完整分页；确认快照 ID，再追赶并明确 ACK 连续后缀。基线 ACK 不能证明全部历史业务效果都曾执行。

OP 恢复换代须独立评审离线轮换，不是重试、浏览器／管理界面动作或单库复原操作。保持入口关闭，停止所有 LASLOG Web 实例、消费者、作业和直接写入者，阻止重连并断开其他目标库客户端。使用正常隔离维护身份，不为应用加权限。独立核验精确 issuer／recipient、仓外见证的新旧 epoch、当前签名密钥（拒绝已退役密钥）、可信新 HEAD 下界和尾部、备份身份及新鲜度、对齐后的可信终态名单及独立删除抑制台账。两个回档系统吻合或空 HEAD 都不是新鲜性证明。仓外保留审批证据及 SHA-256：审批记录、备份、新签名公钥 DER SubjectPublicKeyInfo、排序后的规范小写终态 UUID 名单（每行以 ASCII LF 结束；仅已验证的空名单使用空字节）。

V85 已应用、旧范围已封闭后，从隔离库读取旧正式／legacy 代次、屏障、全部进度及抑制检查点，与独立评审记录逐项核对。用安全 PostgreSQL service 与这些确切参数运行[离线换代 SQL](../../../tools/recovery/rotate-formal-epoch.sql)。失败整笔回滚；结果未知先复查当前状态和不可变退役审计，禁止盲重试。提交会退役旧 epoch、结束该发行方的旧登录与证明，不清除删除、不复制旧游标；同 epoch 恢复进行中不能轮换。legacy 资格须另行对账；发行方恢复前分别处理每个已登记的 RP 受众。

从仓库根目录按[离线命令及参数清单](../../operations/independent-browser-sessions.md#offline-rotation-command)执行。维护凭据通过安全 service profile 提供，不写进命令行。旧 legacy epoch 必须仍匹配旧正式 epoch；只有未使用的占位可传空值。不要先把 legacy 资格对账到新 epoch。

保持隔离，用已核验新 epoch 和密钥启动。新范围从零开始，必须验证连续页面，或验证同 epoch 快照及连续后缀，并确认安全效果已提交、当前 HEAD 已正向 ACK（或验证一致的零 HEAD）。恢复见证是下界，不是绕过追赶的许可。重开前另验独立删除抑制、业务与 legacy 资格、游戏安全及旧登录拒绝。禁止手改屏障标志，禁止单独回滚 OP 或 RP 数据库来撤销已提交的安全效果或换代。

暂停或撤回发布时，先阻止建立新 C2 登录，保留消费、BCL 和清理直至安全排空，结束无法证明仍可撤销的存活登录。保留已确认收紧、删除、参与记录、游标及执行证明；不补造刷新令牌、不恢复旧浏览器状态。优先兼容前向修复。隔离验证不授予发布或生产操作权限。
