# 约束 SSO 生命周期传播并终结已删除主体

> 对应英文 ADR：[`0015-bound-sso-lifecycle-propagation-and-terminalize-deleted-principals.md`](../../adr/0015-bound-sso-lifecycle-propagation-and-terminalize-deleted-principals.md)

## 决策

SSO 权威决定主体能否使用第一方服务。SSO 本地立即冻结/限制，运行中的 LAS LOG 必须最多一分钟内执行 service-access 拒绝。用户已于 2026-10-02 确认独立的持久服务状态事件之后补充；初始接入因此采用认证查询、单调版本、过期/重启补偿与活动会话主动刷新。事件延期不放宽一分钟要求。仍不要求所有业务服务同步确认，也不在每个请求都查询 SSO。

## 关键后果

用户决定与W06-B本地证据（2026-10-13）：首轮100个去重active/1000known；正常可达时inactive状态变化24小时内发现。[V20调度](../web-security/sso-reconciliation-contract.md)持久dedup来源/lease/nextdue/failure及429cooldown、保active-inactive-foreground rate/worker份额、复用W06-A失效、普通adminaggregate。完整本地449项零skip，含384PG+6Linux；完整run实际HTTP/PG100/1000首次active刷新16,720ms，inactive round由受控时钟验证。不放宽active60秒、不承诺physicalgame/不可达依赖无条件时限；live query吞吐/registeredgame来源执行/full domain deletion仍待。下文W06-A标local调度未完的部分为历史。

W06-A本地证据（2026-10-13）：[V18–V19安全屏障](../web-security/sso-security-fence-contract.md)可信fresh DENIED原子结束subject全部login，epochbarrier变化结束issuer全部login，接受加密known-tokenjob、清client/passwordslot并关闭boundrecovery。V19保留过期排序证据，不执行新安全效果、不清旧fence。initial OAuth发起捕获issuergeneration/securityrevision，verified迟到callback不能在恢复协调后复活旧安全状态，新签名flow可查恢复资格。独立finitecontainercleanup不延迟token执行。**238+105+71+7＝421项零失败/错误/跳过、364PG+6Linux**，固定SDK/POM/BFF打包过。可逆deny保business关系，不自动角色/旧会话恢复；本地browser切片替代下文session/evidence失效未完表述。active-inactive预算、host协调restore、完整deletion/suppression与物理MC执行仍待，不证明一分钟端到端上界。

实现证据（2026-10-08）：LASLOG D1-A 已消费 SSO-04 七字段契约及 V3 PostgreSQL epoch/本地代次屏障，后端 47 项零跳过。版本只在 `(issuer, subject, stateEpoch)` 内排序；陌生 epoch 阻断 issuer、改变本地代次并失效资格，显式新鲜协调须携带预期本地代次及独立核验的恢复 epoch。同事务退役旧 epoch、清除其观测，旧请求/退役响应不能切回；V2 升级及回滚测试覆盖最小永久删除证据跨代次保留。60 秒从查询开始起算，重启重新查询，不增加业务权限/放行。真实 SSO/主机恢复、会话/Token/近期密码证据失效、活动/非活动调度、领域墓碑/审计/独立抑制台账、删除清理及游戏断开仍待完成。

- 初始仅查询阶段，LAS LOG 幂等按版本保存观察；观察缺失/过期时查询 SSO，过期状态不能被恢复服务延长。后续事件必须持久、可重试并补齐传播，不能用 Back-channel Logout 替代。
- 仅随网页请求查询不能覆盖空闲 Minecraft 连接。初始游戏接入须为有活动连接的主体周期查询，并限制调度/查询延迟，以满足不变的一分钟拒绝要求。轮询、重试、故障及无活动主体的删除对账仍需实现契约，不代表已完成。
- 观察到拒绝后失效本地会话/缓存并断开受影响 Minecraft 连接；依赖故障本身不单独断开已建立连接。
- deletion-pending 保留角色、成员、负责人、UUID、白名单和封禁，取消后可在新登录恢复；永久删除终结主体、删除个人作品/附件并移除 UUID 链接、白名单和封禁。
- 共享项目内容保留 `已删除用户` 署名；唯一负责人项目归档；服务器失去唯一管理员时由平台管理员接管。
