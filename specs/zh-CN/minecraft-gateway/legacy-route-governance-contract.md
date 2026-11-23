# T17 LEGACY——平台CLEAR与明确SWITCH

2026-11-20。已批准的是legacy路由治理，**不是管理员管理用户身份绑定CRUD**。现交OFFLINE/PREMIUM绑定变更仍只当前owner自助；mode+UUID独立身份不合并。

## 权限、配置、wire

V65/catalog `t17-legacy-a1`实现既定minecraft.authentication_route.change，为不可委派SYSTEM_ROLE/PLATFORM_ADMIN；服管/gateway无此权。当前SSO/login/epoch/profile/member/有效admin及Origin/CSRF必需。CLEAR/SWITCH和原key重放是影响全部大小写旧客户端的高影响操作，须发起login15分钟密码；GET不要密码，不改其他step-up政策。

runtime同时要求onboarding和gateway-login启用及真实OfficialNameProfiles；关闭login不使合法BFF因缺bean启动失败，也不启绕过路由。目录ownerAvailable按真实service，缺owner说明UNAVAILABLE。

- `GET /api/v1/platform/minecraft/legacy-routes/{name}` → `{nameKey,state:"PRESENT"|"ABSENT",mode:"PREMIUM"|"OFFLINE"|null,revision:"<持久 head 的十进制字符串>"}`。ASCII 1–16 字符，按 `Locale.ROOT` 规范化；不披露 owner UUID／名字／计数或全局绑定清单。
- `POST .../{name}/commands`，一个8–128字符Idempotency-Key，body精确为`{action:"CLEAR"|"SWITCH",mode:null|"PREMIUM"|"OFFLINE",expectedRevision:"n",confirmed:true,reason:"...",impactAcknowledged:true,impact:"ALL_CASE_VARIANTS_FUTURE_LEGACY_LOGINS"}`。reason非空单行≤512码点。CLEAR mode必须null，要求已有route或残留window；SWITCH mode必须明确且仅已有PRESENT route；空无动作拒绝。两者均清残留retry window。
- 成功200 `{operationRef,nameKey,action,state,mode,revision,changedAt,repeated}`，requestId/data/no-store，无伪ETag/If-Match。CLEAR令后续legacy重新权威查询，不等于切OFFLINE；SWITCH明确未来legacy模式。
- `GET /api/v1/me/minecraft/legacy-route-operations/{id}`及`.../by-key`（原Idempotency-Key header）仅原actor且当前仍有平台管理权，返回原fact/repeated:false，不要密码。POST同key/body显式重放repeated:true，不因后来修改再执行。不建用户申请、不自动危险POST重放。

错input400 INVALID_REQUEST，旧head409 VERSION_CONFLICT，异key body/过期receipt409 IDEMPOTENCY_CONFLICT，不同当前owner冲突409 IDENTITY_UNAVAILABLE且不泄owner，missing/expired op404，state不符409 STATE_CONFLICT。官方 lookup 未知、格式错误或过期时按既有 `PROFILE_LOOKUP_UNAVAILABLE`／状态不可用规则拒绝，不当 pending 或猜模式；认证／SSO／密码沿用原错误。

## 当前owner有界权威核验

lookup前短事务先核shape、当前admin/login/password及原actor/key回执；重放免external lookup但不免当前权限/密码。新命令锁外真实OfficialNameProfiles.lookup规范名字：FOUND提供当前官方PREMIUM UUID，明确ABSENT才无该premium association，错误非不存在。资料是当前名字关联非账号认证/历史显示名，deadline传最终commit。

最终事务重核权限/key，exclusive platform gate串行claim/release/register，再casefold route锁及expected CAS。一次bounded SQL列举全部合法ASCII大小写组合≤65536，C collation并按Java OfflinePlayer MD5/version3/variantbits派生UUID，交ACTIVE OFFLINE links，再union可信当前PREMIUM UUID的ACTIVE link；distinct当前principal>1拒绝。不用可删game历史，不每variant往返，不采永久名字历史、不因最长名直接不支持，不泄owner。exclusive锁仅局部SQL/写，无外部I/O。官方关联仍是有期限的点时事实，不冒称外部改名与本PG原子。

## 持久present/absence代次

minecraft_route_heads不随route删除，已有route从其generation初始化；新LEGACY_NAME attempt INSERT沿name advisory锁stamp head，包含missing。UUID_HINT独立不stamp。preV65未stamp的旧未确认attempt failclosed，不猜缺失代。新建route推进同head并返回新generation，不再固定1；CLEAR/SWITCH推进head并清window同事务，防present→clear→同mode重建或missing→present→clear复用旧证明。不启retry writer。

OUTCOME原receipt仅历史，不授当前route权；新outcome/register/challenge仍核revision。首次绑定建立missing route并写confirmed_route_generation/清window在同锁内，不转link/save。

## 保留已confirmed，不是放行所有旧证明

治理只记录mutation时已有IDENTITY_CONFIRMED LEGACY、存储mode和confirmed_route_generation与当前route匹配的精确connection。不可变preserved refs令其以后可继续原route检查语义；不授pending/newhandle/reconnect，不绕current link/SSO/epoch/profile/support/ban/目标资格。后续普通转服仍原准入；不踢已确认连接、不建END/execution job；不能把DB编辑当撤回已送native ALLOW或物理执行。

旧未完成proof经head比较拒绝。UUID_HINT不供route输入、不读写head。CLEAR/SWITCH不解除转移绑定、资格、角色、ban、save或SSO。不同owner冲突必须外部独立解决，不做admin绑定CRUD。

## 原子回执及保留

head/route/window/preservation、不可变operation、原actor/key receipt及必需MINECRAFT_LEGACY_ROUTE_CHANGED audit同事务。audit含明确reason及operation引用，必需写失败全回滚。operation/audit为UTC两个日历年，Java UTC plusYears(2)同PG显式UTC约束；receipt24h后BUSINESS擦payload且key墓碑不复用，operation原calendar期限。持久最小head/精确preservation跨私密细节清理不成为新用户权。失去admin后不可再读/重放，旧fact不复权。

只追加V65，旧migration不改。新owner入现BUSINESS catalogue/view；不增普通审计手工删、admin绑定目录、用户申请、provider/frontend/SSO或root政策。

## 验证边界

本地实证仅覆盖临时 BFF／HTTP／PostgreSQL 与 profile HTTP fixture，以及直接验证所属持久状态的 V64→V65 升级和已知旧库恢复。恢复检查只涉及变更的 head、保留事实、当前事实和回执生命周期；不认证完整启动、独立最新性、配对 blob 恢复、provider 或真实 SSO。

## 本地实际证据——2026-11-20

当期 D13 运行记录及冻结快照和迁移摘要、fixture 修正、计数与各项结果见本地归档，不作为生产验收。

另见[阶段实现记录](../implementation/minecraft-gateway/history-through-v70.md)中的已执行验证与局限；本节标题保留供历史引用。
