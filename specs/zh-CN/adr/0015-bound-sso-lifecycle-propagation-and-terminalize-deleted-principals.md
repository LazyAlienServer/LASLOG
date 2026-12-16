# 约束 SSO 生命周期传播并终结已删除主体


## 决策

SSO 权威决定主体能否使用第一方服务。SSO 本地立即冻结/限制，运行中的 LAS LOG 必须最多一分钟内执行 service-access 拒绝。用户已于 2026-10-02 确认独立的持久服务状态事件之后补充；初始接入因此采用认证查询、单调版本、过期/重启补偿与活动会话主动刷新。事件延期不放宽一分钟要求。仍不要求所有业务服务同步确认，也不在每个请求都查询 SSO。

现行浏览器登录采用[独立浏览器会话](../web-security/independent-browser-session-contract.md)，须配置与已登记受众匹配的会话撤销同步。普通 Web 操作采用当前本地登录和已同步的撤销状态，不把 60 秒查询窗当远程续租。健康且容量内的账号拒绝仍以 OP 提交至 RP 持久拒绝 60 秒为目标，而非在失联时保证撤销送达；当前资格查询、治理、游戏与持久删除的边界仍分别有效。下文的初始接入证据记录旧路径，不是可选回退方案。

## 关键后果

用户决定与W06-B本地证据（2026-10-13）：首轮100个去重active/1000known；正常可达时inactive状态变化24小时内发现。[V20调度](../web-security/sso-reconciliation-contract.md)持久dedup来源/lease/nextdue/failure及429cooldown、保active-inactive-foreground rate/worker份额、复用W06-A失效、普通adminaggregate。完整本地449项零skip，含384PG+6Linux；完整run实际HTTP/PG100/1000首次active刷新16,720ms，inactive round由受控时钟验证。不放宽active60秒、不承诺physicalgame/不可达依赖无条件时限；live query吞吐/registeredgame来源执行/full domain deletion仍待。下文W06-A标local调度未完的部分为历史。

W06-A本地证据（2026-10-13）：[V18–V19安全屏障](../web-security/sso-security-fence-contract.md)可信fresh DENIED原子结束subject全部login，epochbarrier变化结束issuer全部login，接受加密known-tokenjob、清client/passwordslot并关闭boundrecovery。V19保留过期排序证据，不执行新安全效果、不清旧fence。initial OAuth发起捕获issuergeneration/securityrevision，verified迟到callback不能在恢复协调后复活旧安全状态，新签名flow可查恢复资格。独立finitecontainercleanup不延迟token执行。**238+105+71+7＝421项零失败/错误/跳过、364PG+6Linux**，固定SDK/POM/BFF打包过。可逆deny保business关系，不自动角色/旧会话恢复；本地browser切片替代下文session/evidence失效未完表述。active-inactive预算、host协调restore、完整deletion/suppression与物理MC执行仍待，不证明一分钟端到端上界。

实现证据（2026-10-08）：LASLOG D1-A 已消费 SSO-04 七字段契约及 V3 PostgreSQL epoch/本地代次屏障，后端 47 项零跳过。版本只在 `(issuer, subject, stateEpoch)` 内排序；陌生 epoch 阻断 issuer、改变本地代次并失效资格，显式新鲜协调须携带预期本地代次及独立核验的恢复 epoch。同事务退役旧 epoch、清除其观测，旧请求/退役响应不能切回；V2 升级及回滚测试覆盖最小永久删除证据跨代次保留。60 秒从查询开始起算，重启重新查询，不增加业务权限/放行。真实 SSO/主机恢复、会话/Token/近期密码证据失效、活动/非活动调度、领域墓碑/审计/独立抑制台账、删除清理及游戏断开仍待完成。

- 初始仅查询阶段，LAS LOG 幂等按版本保存观察；观察缺失或过期时查询 SSO，恢复不能延长已过期观察，不能确认当前状态时拒绝受保护操作。后续事件须持久、可重试并补齐传播；Back-channel Logout 只清除现有依赖方会话，不能代替账号状态契约。
- 仅随网页请求查询不能覆盖空闲 Minecraft 连接。初始游戏接入须为有活动连接的主体周期查询，并限制调度/查询延迟，以满足不变的一分钟拒绝要求。轮询、重试、故障及无活动主体的删除对账仍需实现契约，不代表已完成。
- 观察到拒绝后失效本地会话/缓存并断开受影响 Minecraft 连接；依赖故障本身不单独断开已建立连接。
- SSO 删除待定或暂缓状态拒绝受保护访问，但保留角色、成员关系、归属、UUID 绑定、白名单权益及封禁。取消后只可在新登录中重新使用未变化的关系，不复活旧会话或独立撤销的 LAS LOG 关系。
- LAS LOG 提供自身非阻塞的影响视图和通知，列出平台、服务器及项目职责，以便本人在等待期前或期间自愿交接。SSO 只提供通用警告和第一方服务链接，不聚合或解释业务职责。服务不可用、影响通知不完整或仍持有角色和归属均不能否决 SSO 删除，也不触发自动权限转移。
- 永久删除终结 LAS LOG 主体，其有效分配、成员关系和归属随即失效。删除本人直接持有的个人作品和附件；项目及其他共享内容保留审计历史，并显示“已删除用户”。永久主体墓碑仅保留 SSO 签发者、不可变主体、删除时间及审计引用；用户名、电子邮箱、QQ、头像、展示资料及其他非必要个人字段移除。
- 以已删除主体作为个人作品的一条抑制根，防止历史恢复复活作品及附件；可逆停用或待删除不删除这些数据。
- 还有其他负责人的项目继续运行；失去唯一负责人的项目归档，直至平台管理员重新任命或依独立流程永久删除。服务器失去唯一管理员时由平台管理员管理至完成替补任命；失去最后一名可用平台管理员则走主机授权恢复，不阻止 SSO 删除或自动提任他人。
- 永久删除移除该主体的 Minecraft 绑定、服务器白名单权益及封禁。之后的 SSO 主体视为全新主体，可正常挑战重新绑定相同 UUID，不继承原账号封禁。该取舍不把账号级封禁变成长久的 UUID 处罚。
