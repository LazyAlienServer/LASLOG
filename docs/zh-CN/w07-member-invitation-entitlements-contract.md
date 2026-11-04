# W07-L 成员邀请附带独立服务器权益

[W07-P](w07-business-text-retention-contract.md)按全部附加服务器来源／精确待审续期治理共享seal理由，一个服结束删除不能清他服有效归因。合资格后来源详情明确标记可NULL的invitation.reason及当前表示tag，保签发者同意来源引用／终态接受不复活语义；下文理由始终存在仅适用到期前。

- 日期：2026-10-20
- 状态：本地实现与验收通过；物理游戏／真实SSO／完整W07仍开
- 基线：V32／`w07-l1`／41定义；V1–V31不变
- [English](../w07-member-invitation-entitlements-contract.md)

平台管理员可为单人MEMBER_INVITATION附带1–10台真实ACTIVE且已发布规则的服务器。用户已确认签发须原login最近15分钟密码证据；必填理由／确认／已检查server版本绑定签发。权益可选截止为绝对微秒UTC，独立于邀请默认7天／最多30天。配置封存不可变、规范排序并绑定幂等回执。基础／无附加成员／范围访客契约仍分开，不可附带任意能力或服务器管理权。

验证邀请后，检查响应提供不可变serverID／期限及用途受限的各可用服务器当前规则／名称／版本。仅限已校验token／账号／target／当前会话流程，包括尚未入站的拟成员；不扩大一般服务器／内容受众。不可用／归档／权益到期的范围只给安全不可用元数据，不泄露当前规则。首次兑换前须逐台明确确认当前精确rulesID／版本／server版本；规则发布变化须重新检查确认，不信任客户端资格或授予人声明。

兑换在一个事务内建立成员、本人不可变规则接受、新增每服一条独立MEMBER_INVITATION权益及来源归因、消耗名额、写必需审计通知。已有访客／成员来源不跳过、不延长缩短、不覆盖转换。待审申请／封禁／归档不可用／配置权益到期／旧确认或任一必需写入及最终期限失败，使首次兑换整体拒绝，不改成员／名额、不留下半份授予。PAUSED入口不阻止此受控授予。接受者不冒充管理员授予人：封存签发者／理由／邀请与实际接受者确认分别留证。

已是成员仍返回already-member且不消耗、不授附加权益；已完成兑换重复只返回原关系／时间／来源引用，不重新升级、复活或延长终态来源。邀请撤销到期仅影响后续兑换。申请终态及来源生命周期／聚合不变。接受者普通明确接受不加额外密码。

API增加：签发MEMBER_INVITATION可传`serverEntitlements:[{serverId,expiresAt,expectedServerRevision}]`、`reason`、`confirmed:true`；检查／详情加`memberServers`；兑换可传精确`serverConsents:[{serverId,rulesId,rulesVersion,serverRevision}]`。空附加／确认数组不能绕过封存配置。no-store envelope，无脱离事务ALLOW。权益详情显示不可变邀请／签发者／规则确认归因，不显示bearer。原来源隐私范围、精确版本、封禁归档、近期密码会话隔离及最终SQL检查保留。前端专门附加成员签发、逐服确认，无自动重试／存储／认证返回重放。

本切片交付本地独立权益，不是网关准入或物理游戏ACK。永久删除抑制保留／提醒／内容／真实SSO主机及完整W07／M2仍后续。

## 执行证据——2026-10-20

- **普通509＋SDK105＋BFF132＋host7＝753项**，零失败／错误／跳过。L在K735上新增14真实PG领域及4 BFF／PG，所属套件210、entry BFF75通过。V31→V32逐字保留原无附加成员入站邀请记录，无封存附加／来源seed；无新附加配置时原邀请receipt指纹不变。
- 覆盖来源并存／升级不覆盖、仅邀请内规则读取而无一般预览、未入站原子成员入站和独立绝对期限、签发原login密码／他登录拒绝／理由／去重／server版本、缺失旧规则确认回滚、封禁待审归档到期拒绝、安全不可用元数据、已成员不消耗、终态来源／降级后的历史不复活、错target／缺owner fail-closed、必需来源通知零行失败回滚、签发最终审计密码／权益期限回滚、兑换最终SQL到期、append-only／来源伪造拒绝及最终名额并发单赢家。保既有续期结束降级聚合和私有逐记录范围。
- 固定`.20261007.1` module metadata完整`build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`通过；POM-only SDK／BFF及独立opt-in POM-only BFF bootJar通过。ZIP确认普通／host／BFF均含V32／member owner及原支持／生命周期／owner，SDK／controller仅BFF，无测试类。没有SSO修改／构建／启动或生产权限迁移变更。
- Node24.19.0／Yarn4.12.0 immutable安装／lint／Stylelint／typecheck／静态生成及**133unit＋132browser／HTTP**通过、零跳过失败。新增4unit／4browser覆盖安全offer／当前规则DTO、签发精确输入版本proof且无客户端权限密码声明、独立来源归因、逐服加当前账号明确确认／无一般预览／不自动兑换、检查行与期限变化取消确认、首次bearer／回放key／无浏览器存储、签发密码拒绝／返回不重放、不可用旧offer拒绝重查、纯规则转义375px／大字／reduced-motion／键盘／横屏。外部Chromium及workers1仅本次输入，不提交默认，无重试／超时／清存储绕行。
- 既有container-pool关闭连接warning及上游Windows Nitro file-URL warning仅执行观察，最终报告全绿零跳过，不把未解决测试失败计入验收。下一所属仍为删除抑制保留、提醒偏好、内容及已注册游戏／真实SSO-TLS主机验收。
