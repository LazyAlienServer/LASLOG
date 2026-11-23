# T19/T20——权威LEGACY离线重试窗口

2026-11-20。用户对窄建议回复“好”，批准R02/R03。[English](../../minecraft-gateway/legacy-retry-window-contract.md)。不扩大native provider支持或一般fallback。

仅production当前authenticated gateway的原始RESULT/sequence1/SESSION_JOIN_NOT_CONFIRMED，按存储gateway/native handle关联真实服务端已决定LEGACY_NAME/PREMIUM attempt，原expiry/current time+process/V65 present/absence revision仍有效，且无既定route，才从首次合格收件起开绝对300秒窗口。窗口仅临时OFFLINE选路，不授身份/官方认证/网页同意/入服。

CLOSED即使携同结果也非原RESULT；取消/断线/PENDING/未知/timeout/profile错/429/5xx/transport/localpolicy/crypto/invalidresponse、无真实attempt、UUID_HINT、过期/旧证明/已有route均不开。原terminal fact/END/closure安全回执仍按原clockfault安全路径，开窗拒绝不阻无关安全捕获、不伪physical。

exact gateway/native/sequence原事实一次，不按transport key。重复同fact/新key不能延长重开；上一窗到期后仅其原expiry后发起的不同合格attempt可新开。CLEAR/SWITCH/binding/restart/丢回包/旧DB不续期或抹消费历史。大小写共享casefold窗口，UUID_HINT独立，稳定PREMIUM不降级。迟到fact仍须原attempt期限/当前proof，不当新attempt。

复用原authenticated native-end路由/body/receipt，不新增browser/admin/fallback API；具体writer/schema及实际证据随实现记录。native/真人SSO/生产验证另列，不变account/role/save规则。

## V66实现：安全捕获与启用分事务

原endNative安全事务照旧写首次不可变RESULT/terminal handle/原operation receipt，不加新mandatory marker表或授权clock barrier。仅成功new原RESULT插入且当时存储attempt为DECIDED/LEGACY_NAME/PREMIUM、无route-generation/window，commit后给原调用一次性内存ticket。旧samefact/key/newkey、CLOSED、先已terminal attempt都不产生ticket。

随后独立启用事务才核current gateway、exact native/attempt/RESULT及原accepted receivedAt、同process/current attempt、原expiry与firstReceived+300双最终期限，V65 head一致/无route/无活跃window；native后同casefold锁串行。持久minecraft_retry_history保原expiry跨window到期/CLEAR/SWITCH/绑定清理；重开须不同attempt且issuedAt严格晚于上一expiry。head变化即使又missing也拒旧ticket。history/window同事务，正常time提交屏障只作用此启用事务。

clockfault/process换代/失权/写失败/expiry或安全commit后crash可留下已接受terminal回执但没有fallback，这是如实少开可用性边界，不允许历史fact补开。启用失败不回滚safe END，也不把terminal receipt当窗口承诺。wire不加成功字段，下次正常route读实际已commit window；过期ticket不回填已过窗口、不覆盖后窗，无猜timer身份或自动transport重试。

V66仅增minecraft_retry_history(name_key,expires_at)最小casefold原expiry floor，不永久关联gateway/native/attempt/window ID、不伪来源；现window只回填真实expiry。单调floor跨当前window删除/90d私密细节清理，确切归属与首次收件仍现私密RESULT及一次ticket。无新human/password/API/provider/physicalACK。window到期不选路，cleanup/restore不重置5分钟；known-old只证备份floor、不证独立最新。第二事务unexpected/unavailable按现规范记固定安全warning，不含玩家名/token/SQL/异常详情，不重试。

## 实际本地证据——2026-11-20

已执行验证与局限见[阶段实现记录](../implementation/minecraft-gateway/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
