# exact Minecraft网络来源证据 — D07/V69候选

下文记录隔离 DIRECT 实证，不认证生产转发信任；仅 ADR0012／0013／0031 既有范围，IP 不授身份或权限。

## 来源与机器鉴权接线

固定P既有PreLogin exact owner事件分别快照Netty channel原socket peer和public player peer，后者可能为HAProxy声称来源。默认不报。DIRECT须实际固定proxy配置未启proxy-protocol且两peer相同。TRUSTED_PROXY须实际启proxy-protocol、显式authorityId／numeric物理socket exact allowlist且player peer不同；模式／可信origin不明就不报forwarded，不把proxy当玩家。生产拓扑责任由operator给，软件／public getter不自证可信。

可选POST `/api/v1/gateway/login-attempts/{attempt}/source`仅在有效Bearer body带nativeHandle／provenance／authorityId／socketPeer／playerAddress；后端当前machine＋存储attempt／handle归属及pergateway authority二次核验，不收payload名字／subject／scope。无DNS／端口／zone／指纹／流量探测；地址不进URL／日志／audit／receipt。queue／HTTP／报告失败不拒正常login／admission，不log body／异常文本。

年龄保守用server-known **attempt.issuedAt**，不称physical observedAt。迟到首次attach不续，原30d后拒；同attempt按原keyID保留的HMAC核不可变语义，改source／provenance冲突，换key不重写证据。不能按同名／UUID选当前人。AES-GCM使用专用外置keyring、exact gateway／attempt AAD；保原有效期所需旧key，不复制真实key到repo。

## 受限披露

不新增self source接口。GET `/api/v1/servers/{server}/connections/{connection}/source`只安全masked网段（IPv4/24、IPv6/48）、typed provenance、固定age／expiry；当前server.session.read且该连接有本服exact stored ALLOW才读，不以gateway整scope或可读历史直接授源。无跨服／raw peer／port／owner全集／位置。

POST `/api/v1/platform/minecraft/connections/{connection}/source-investigations`仅reason／confirmed；当前platform.minecraft_source.investigate＋同发起login15m密码＋Origin／CSRF＋披露前必需访问audit，原30d内才给full。已认证但未entered／无权caller安全拒绝并必需central audit，用fixed code、不记其任意resource／free reason；已过授权边界后失败记具体拒绝reason。成功audit与失败事务共同回滚，不双写success。复用既有immutable平台event／期限，无重复source自由理由表，audit不含IP。DTO toString脱敏。

无全库源搜索／export、服管fullIP、旧receipt复活披露或保留延期。

## 到期、清理与恢复

原30d逻辑拒raw读；bounded owner清ciphertext／keyID／nonce／digest；90d删除mask／provenance／authority与gateway／native／attempt全部source关联。不另建含raw关联墓碑；旧报告插前核原attempt age，不能擦后重生。socketPeer仅可信验证不持久，player source单独加密。

V69在V68共享retention同签名外包，source工作累加返回work计数，100行batch可drain，不假idle。sourcepurge／wrapper为invoker并revoke PUBLIC execute／table，at_time不成为public definer擦除旁路。API逻辑expiry不等worker。恢复必须先既有startup shared reconciliation再披露；新source30/90d、known-old backup/public reader仍须实际实证，不以源码占位称过。parent/account生命周期不得复活到期源／换owner关联，实际验证应单列增量和productionlatestness边界。

D06/shared单writer、V68先V69后、V1–67不改；固定P仍experimental不升级正式支持。无部署／真人IP账号／前端／D17授权；候选源码不等完成。

## 实际窄验

自有回环上的一个固定实验 P/Limbo/Paper 客户端在原 PreLogin 记录 DIRECT，实际到达 Paper 并关联原连接。首次测试专用证据读取失败；不另起客户端，直接核对同一自有数据库：加密行匹配同一 gateway/native handle/attempt 和原签发时间，重新建立合成 scoped login 后，生产接口只返回预期掩码及来源类型。见实测结果（本地证据，不随仓库分发）。原龄迟到上报及有界 30/90 天 SQL 擦除另验；已知备份实证（本地证据，不随仓库分发）只证明恢复后的直接 owning cleanup。本轮不宣生产转发信任、恢复后到期公众读取或实际密钥轮换。

另见[阶段实现记录](../implementation/minecraft-gateway/history-through-v70.md)中的已执行验证与局限；本节标题保留供历史引用。
