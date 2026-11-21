# T17 LEGACY——平台CLEAR与明确SWITCH

2026-11-20。已批准的是legacy路由治理，**不是管理员管理用户身份绑定CRUD**。现交OFFLINE/PREMIUM绑定变更仍只当前owner自助；mode+UUID独立身份不合并。[English](../t17-legacy-route-governance-contract.md)。

## 权限、配置、wire

V65/catalog `t17-legacy-a1`实现既定minecraft.authentication_route.change，为不可委派SYSTEM_ROLE/PLATFORM_ADMIN；服管/gateway无此权。当前SSO/login/epoch/profile/member/有效admin及Origin/CSRF必需。CLEAR/SWITCH和原key重放是影响全部大小写旧客户端的高影响操作，须发起login15分钟密码；GET不要密码，不改其他step-up政策。

runtime同时要求onboarding和gateway-login启用及真实OfficialNameProfiles；关闭login不使合法BFF因缺bean启动失败，也不启绕过路由。目录ownerAvailable按真实service，缺owner说明UNAVAILABLE。

- `GET /api/v1/platform/minecraft/legacy-routes/{name}` → `{nameKey,state:"PRESENT"|"ABSENT",mode:"PREMIUM"|"OFFLINE"|null,revision:"head"}`。ASCII1–16/Locale.ROOT规范键，无owner UUID/名字/计数或全局绑定清单。
- `POST .../{name}/commands`，一个8–128字符Idempotency-Key，body精确为`{action:"CLEAR"|"SWITCH",mode:null|"PREMIUM"|"OFFLINE",expectedRevision:"n",confirmed:true,reason:"...",impactAcknowledged:true,impact:"ALL_CASE_VARIANTS_FUTURE_LEGACY_LOGINS"}`。reason非空单行≤512码点。CLEAR mode必须null，要求已有route或残留window；SWITCH mode必须明确且仅已有PRESENT route；空无动作拒绝。两者均清残留retry window。
- 成功200 `{operationRef,nameKey,action,state,mode,revision,changedAt,repeated}`，requestId/data/no-store，无伪ETag/If-Match。CLEAR令后续legacy重新权威查询，不等于切OFFLINE；SWITCH明确未来legacy模式。
- `GET /api/v1/me/minecraft/legacy-route-operations/{id}`及`.../by-key`（原Idempotency-Key header）仅原actor且当前仍有平台管理权，返回原fact/repeated:false，不要密码。POST同key/body显式重放repeated:true，不因后来修改再执行。不建用户申请、不自动危险POST重放。

错input400 INVALID_REQUEST，旧head409 VERSION_CONFLICT，异key body/过期receipt409 IDEMPOTENCY_CONFLICT，不同当前owner冲突409 IDENTITY_UNAVAILABLE且不泄owner，missing/expired op404，state不符409 STATE_CONFLICT。官方lookup未知/格式错/过期明确拒绝，不当pending或猜模式；认证/SSO/password沿原错误。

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

Fast独占临时真实BFF/PG/profileHTTP及immutable runtime，freeze后必要compile；实际命令/首失败/结果另记。不重旧绿，不加永久feature测试/fullbuild/D17。后续窄64→65/旧DB恢复只证新head/preserved/current事实和receipt，不当全平台恢复/latestness。

## 本地实际证据——2026-11-20

D13（本地证据，不随仓库分发）：1281文件immutable runtime manifest `61b953e30a367dfd586fc711bceab1a79403f10a5d42eab1526c54019fad52c6`，V65 `d6e6444b46424f5d1a55dcaa10afd0e9d8e92ba2d71cbbd44b9f5334b593ae4e`。必要compile0；首Public14守门通过后fixture764/ABSENT错输入422保留。改758继续Java0/34检查含setup。真实profileHTTP503拒绝、无game历史Java派生casevariant owner冲突、必需audit回滚、有效密码admin/currentrole、CLEAR/window/head、missing/present ABA拒旧proof、SWITCH下一模式、原key免重lookup、UUID_HINT及16字母上界通过。原exact confirmed在CLEAR/SWITCH后真production admission仍ALLOW、无END。有有效近期密码的非admin明确403 ACCESS_DENIED；无pwd403不冒称角色证据。

真实owning retention证24h receipt擦/key23505，再按每operation原UTCcalendar截止擦payload且head/preserved不变。首tail误用最早op期限断言后来op而红，只修fixture为max原期限，不改生产、不重Public/24h。非到期后新HTTP/startup/latestness。

V65升级恢复（本地证据，不随仓库分发）首Java0约10.6秒：sole64→65保当前route/confirmed/link/execution，初始化head，旧未确认NULL stamp failclosed不backfill；真实旧dump/新DBrestore保ABSENT head/精确confirmed ref/新absence stamp，并独立擦旧key body不可复用，无END/closure。仅direct owning持久证明，非全startup/独立新鲜度/blob/provider/SSO。自有进程停、helper字节归档重开核后清；freeze后无生产变更，无fullbuild/D17，admin绑定写仍不存在。
