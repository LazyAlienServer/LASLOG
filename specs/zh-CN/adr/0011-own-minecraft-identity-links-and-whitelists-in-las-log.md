# 在 LAS LOG 持有 Minecraft 身份链接和白名单


离线绑定部分已由 [ADR-0019](0019-bind-offline-identities-and-authenticate-every-connection.md) 修订；SSO/LAS LOG 职责和按账号管理白名单的决定继续适用。

## 决策

SSO 证明账号身份；LAS LOG 持有 Minecraft UUID 链接、按服务器白名单资格、封禁和访问判定。白名单申请绑定 SSO 账号，不绑定 UUID。

SSO 不保存或解析 Minecraft UUID，只在创建或修改绑定时证明稳定主体。把 UUID 绑定和白名单放入 SSO 会耦合认证发布与 Minecraft 审核治理；把 UUID 当成权益主体则无法让同一账号的有效身份共享批准结果。

## 关键后果

- Velocity 等组件以专用服务主体认证。原决定以服务器标识和 UUID 请求最终准入，由 LAS LOG 解析稳定主体并执行检查；现行准入使用 [ADR-0035](0035-use-confirmed-connections-for-direct-minecraft-admission.md) 的已确认连接。每条独立权益归属稳定主体与服务器；[ADR-0028](0028-preserve-independent-whitelist-entitlement-sources.md) 允许多来源提供当前支持。实体 UUID 白名单只是可重建投影，不是独立授予。
- 原决定的网关绑定链接为五分钟、单次使用、不透明，绑定到观察到的 UUID 与活动网关会话；使用、过期或会话结束即失效，不信任未签名的 UUID 查询参数。一个 UUID 同时最多一条有效绑定；解绑须以近期 SSO 密码重新认证并立即撤销从原主体继承的访问权限。重新绑定无冷却，但必须以新主体登录并重新完成挑战，不转移原主体白名单、封禁、角色或其他权限。
- 原先仅使用临时通行证的离线模型已被 ADR-0019 替代：离线身份建立独占、持久的 LAS LOG 绑定，当前绑定者仍须对每次新网关连接进行网页确认。ADR-0035 取消后续独立 Join Pass，使用已确认连接直接申请当前逐目标准入。
- 一个主体可有多个并发离线连接，每条连接独立挑战、确认、判定和审计，不能把连接认证共享给重连。
- 已认证的离线身份会话随网关连接而非单台后端服务器存在。每次转服都对新目标取得新的 LAS LOG 准入决定，无须再登录浏览器。
- SSO 状态通知在收到时立即使账号状态缓存失效；缓存中的有效状态最多使用一分钟，缺失或过期即查询 SSO，不可用时拒绝新入服。SSO 生命周期传播和游戏执行分别见 [ADR-0015](0015-bound-sso-lifecycle-propagation-and-terminalize-deleted-principals.md) 与 [ADR-0036](0036-deliver-game-reductions-through-durable-gateway-commands.md)。
- 账号永久删除后移除其有效 UUID 链接、白名单权益和封禁；新主体可走普通挑战重新绑定 UUID，不能继承旧权限或处罚。保留的审计证据本身不执行访问控制。

## 规则接受澄清——2026-10-14

W07-M（2026-10-20）：[支持提醒](../servers/whitelist-reminders-contract.md)／ADR-0029按当前主体服务器并集、全局普通静音、仅补最近阶段；不改精确来源续期，也不绕封禁归档账号连接检查，历史信箱截止阶段不授当前权限。V33／778项零跳过及137unit+136browser仅验证本地投递偏好。

W07-L（2026-10-20）：[成员邀请](../servers/member-invitation-entitlements-contract.md)经逐服当前规则明确确认后可建独立MEMBER_INVITATION来源，与旧访客来源并存而不转换。封存签发者和实际接受者分别留不可变归因，不使用UUID或虚构审核。签发原login近期密码已确认，首次成员／全部来源／名额／必需效果原子，当前封禁／待审／归档／期限／规则版本仍检查。本地753零跳过及133unit+132browser不证明物理游戏执行。

W07-K／[ADR-0028](0028-preserve-independent-whitelist-entitlement-sources.md)（2026-10-20）：用户选择多条独立治理来源，不覆盖短期权益。结束一条可回落到其他有效来源，仅全部支持消失或覆盖性限制才禁入。当前支持因子为派生数据，不替代原来源／成员／访客期限、封禁归档账号连接检查及物理执行。V31本地735项零跳过、129unit+128browser验证持久化／API／页面，不是游戏ACK；成员邀请附加来源仍是下一所属流程。

W07-I澄清（2026-10-17确认／2026-10-18验收）：[服务器访客资格](../servers/visitor-qualification-contract.md)由平台管理员为真实服务器独立签发，白名单审核／直接授予不能创建扩大。用户确认最后支持结束时关闭待审访客初始／续期、不新增冷却，并结束依赖权益；升级保访客来源及支持依赖。降级结束 MEMBER 权益且不转换，保独立授权与封禁；手动结束先对账并返回真实结果、不新增冷却。逐能力可用性让内容读取继续不可用。V29及本地698零跳过／前端120+120仅证明本地效果，不是已注册游戏准入／断开 ACK。

W07-H澄清（2026-10-17）：[serverban/本人appeal](../servers/ban-appeal-contract.md)为独立LASLOG principal/server限制，非SSO身份生命周期或MinecraftUUID记录。ban保权益但阻已交申请／批准／directgrant-extend，exactpendingapp变immutableSYSTEM拒绝并引用该ban；lift/acceptedappeal仅除限制，不创建复活权益，demotion不删ban。local673零skip及front116+116不实现上文physicalconnectiontermination，registeredgameenforcement仍所属门槛。

W07-G澄清（2026-10-16）：[member续期](../servers/renewal-contract.md)为holder本人／currentrule确认申请，非Minecraft身份修改；自然到期前批准同IDextend保原grant/application归因，到期后新建记录，pending不延长访问。用户确认adminremove/surrender同tx关pendingrenewal无新cooldown、自然expiry保待审；批准仍默认无限期或明确更晚UTC，须原currentrevision及operationdeadline。local645零skip/front108+108不证明物理game执行。

W07-E澄清（2026-10-15）：[MEMBER直接授予／移除／本人放弃](../servers/entitlement-governance-contract.md)保account/server权益归属及不可变申请终态。directgrant记actualgrantor/reason/selfgrant，不造申请或替holder接受规则。仅adminremove加原login近期pwd，directgrant/own surrender无额外pwd；remove加7d申请cooldown、surrender不新增不抹旧，无endedsource复活。已验localfact不证明上文物理连接缩权，registeredgateway执行仍开。

用户确认参与者预览限currentmember与独立合资格visitor，replacementrule仅后续申请／续期／成员邀请附加权益确认。发布纯文案本身不撤销暂停已有白名单，不自动检测game违规。[W07-B](../servers/rules-acceptance-contract.md)记录本人immutable精确版本ack，与member/visitorassignment/entitlement分开且不授其中任一；成员预览接受本地519零skip/450PG+6Linux/front70+70已验。visitorowner/白名单/game/lifecycle仍所属后续。
