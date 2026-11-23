# W07-P 业务文字保留，不擦除决定事实

- 日期：2026-10-21
- 状态：已实现并完成本地验收；完整W07／M2及生产／真实联调仍开放
- 基线：V35后追加V36，`w07-p1`／46定义，保留V1–V35
- [English](../../platform/business-text-retention-contract.md)

## 已确认政策

用户选择业务完全结束且关联待办解决后再保留两日历年：申请续期说明／人工审核意见、权益授予结束延长理由、成员邀请归因理由、封禁申诉文字。SUBMITTED／ACTIVE及精确来源待办先保留，不由其他独立来源无限保护旧来源文字。生命周期／角色／访客／访问／删除变更及冷却豁免等已有明确两年历史期限沿用。当前规则配置profile展示、决定身份／来源规则引用／有效期／冷却封禁／不可变归因不是日志文字，不按本政策移除。

仅系统受控清理，无提前删／手动保全／用户截止时间接口；root删除仍优先，独立台账最小墓碑／永久证据不变。CSV仍仅普通元数据，不留隐藏正文副本。

## 展示、存储与缓存

实现按UTC日历计算，到达边界即合资格：

| 文字所属域 | 期限／保护 |
| --- | --- |
| 申请／人工审核 | SUBMITTED保护；APPROVED由精确结果权益保护，否则取申请结束+两年与结果文字期限较晚者。 |
| 授予／人工结束／延长 | 存储ACTIVE或绑定该来源的SUBMITTED续期保护；否则取来源结束与绑定续期待办解决较晚者，再加两年。其他独立有效来源不保护它。 |
| 封禁／申诉 | ACTIVE封禁或待审申诉保护该封禁族；否则取封禁结束与申诉解决较晚者再加两年，SUBMITTED申诉文字继续保护。 |
| 成员邀请seal | 任一附加受保护来源跨服保护共享理由，否则取邀请终态／到期+两年与仍存附加来源文字期限的较晚者。 |
| 生命周期／角色／访客／平台访问／删除历史 | 沿不可变retain_until；冷却豁免结束+两年。SYSTEM角色／访客到期固定原因保留。 |
| 六类幂等回执 | 原24小时expires_at，与仍待审申请的说明独立；键／结果／期限墓碑不删。 |

SYSTEM的SERVER_BANNED、固定RENEWAL_APPROVAL／APPEAL_ACCEPTED默认码、动作／结束原因列及来源规则事实与已清人工文字继续可区分；原本未填的可选意见不会获得擦除flag。

读取按当前时钟在worker前隐藏合资格到期自由文字，并区分“已清理”和原本无可选意见。稳定详情加`expiredTextFields`，无到期字段强ETag仍`"vN"`，有则固定掩码`"vN-text<mask>"`；数字revision仍业务命令版本，不因文字可用性变更而修改权限／支持／来源版本。条件GET不能复用旧正文，适用If-Match检查当前表示；强正文无变化requestId。历史envelope明确reasonExpired，不伪装用户空填。

V36追加字段擦除flag／可空文字和狭窄事务行字段上下文，固定有界更新只置文字NULL及flag，不改决定actor／时间／版本／资格／关联。普通插入不能预置flag、不能逆转或补回文字，原root purge和完整性守卫共存；固定SYSTEM原因码不当作人工自由理由清掉。

24小时已到期幂等回执清正文fingerprint但保键／结果／期限墓碑，不让摘要变相保留原文；先查到期再比较指纹，过期键仍冲突、不变新请求，不恢复bearer凭据。

业务清理独立事务先独占平台gate，按表字段1–100有界，重查原资格／必需更新计数／时钟倒退回滚；接入root后周期启动对账，聚合进度非游戏ACK或全平台生产恢复。邀请理由是平台共享证据，任一附加有效来源／待审续期依赖仍保留，删一个服务器不抹其他服活跃归因。

固定ETag位序（从最低位起）：申请statement／review.note，权益grant.reason／ending.reason／invitation.reason，封禁reason／endingReason，申诉statement／note。掩码小写十六进制非零1–7；服务端字段名有界唯一且排序。初始申请preview使用同一表示tag，续期preview仍是时间变化的no-store envelope。前端仅在原文字仍有效时兼容缺少新增过期元数据，拒绝必填NULL无证据、非法状态字段组合、标记到期却仍含正文、tag不符。

BusinessTextProjection在所属锁内收集元数据，最后SQL后复查本次全部展示期限；跨边界／时间倒退拒发布。调用级元数据scope始终清理，无共享正文cache。SharedRetentionService增加独立BUSINESS事务，SHARED／SECURITY锁序仍分离。聚合状态加business:{endedYears:2,completedAt,dueFields,protectedFields}，计数字符串且无记录身份正文；变更／密码／SSO／来源门槛仍由原owner执行。

## 验收

- **574普通+105 SDK+151 BFF+7 host＝837项**，零失败错误跳过；服务器领域257／entry-BFF87。相比O822新增13真实PG领域及2真实PG／HTTP。**153unit+148browser／HTTP**通过，含3新浏览器用例；immutable／ESLint-Stylelint-typecheck／静态构建深链、375px大字／reduced-motion／横屏及无自动重试存储通过。
- 真实结束+两年边界worker前后、精确批准来源／待审续期保护且无关来源不保护、邀请跨服理由、自由文字与SYSTEM码、全部操作历史理由和授予结束延长事实、必填插入／不可逆flag、过期摘要墓碑、必需零行／时钟倒退回滚和最后权限SQL跨期限通过。真实旧pg_dump --inserts恢复两次对账不复活旧说明、不丢决定revision／规则profile，V34 root purge重放回归全绿。
- BFF携旧含正文tag条件GET返回脱敏200、当前mask可304，旧If-Match412／当前mask授权历史幂等无修改；本人／管理隐私及来源封禁申诉actor-state保留通过，初始preview同mask，强正文无变化requestId。
- 完整build／host／SDK／BFF、固定已审.20261007.1 module及POM-only SDK-BFF、独立POM-only opt-in BFF bootJar和ZIP通过：三制品含V36／projection／version helper，仅BFF含SDK-controller-scheduler，无测试类。V1–V35未改，无生产／SSO修改构建启动。
- 开发阶段修正初版约束子串替换、前端传输拒mask及历史BFF夹具缺不可变eligibility；较早一次完整浏览器调用打印148项成功后工具超时，最终独立完整进程3.2分钟退出148通过，无项目timeout／retry／默认worker绕行。既有容器关闭／Windows Nitro file-URL warnings仍为观察。[ADR-0032](../adr/0032-retain-ended-business-text-for-two-years.md)记录政策。内容／受限调查分页／生产整实例恢复／真实游戏SSO-TLS目标主机及完整W07／M2仍独立。
