# W06-A SSO 观测到本地登录的安全屏障

- 日期：2026-10-13
- 状态：V18–V19持久失效、新鲜度与版本上界分离、发起checkpoint、签名BFF回调及独立浏览器清理已本地验证；W06轮询、全域删除与游戏执行仍独立
- 依据：D1-A/W02/W04/W05恢复与ADR0015/0023/0024

后续[W06-B](sso-reconciliation-contract.md)已按用户定100/1000/24h目标实现本地browser/knownsubject周期执行。下文A总数与local调度未完表述保留历史切片边界；当前449/384PG+6Linux及live/game门槛见B。

本文的查询新鲜度和排序契约仍适用于要求当前资格的操作。现行 BFF 只使用 [C2 正式流和登录屏障](independent-browser-session-contract.md)，普通操作不刷新 AT/RT，也不需要逐次 `service-access` 观察；查询证据不能擅自推进正式流游标或开启新 epoch。C2 回调必须保留发起时的正式流检查点并核对已验证的身份和当前屏障；密码回调核对发起登录。下文的旧回调查询路径、刷新意图及测试描述属于 V18–V19 历史切片，不是现行 BFF 的兼容路径。

## 本地范围

已认证并提交的DENIED观测结束精确`(issuer,subject)`的全部本地登录，不仅发起查询的浏览器。可逆拒绝保留profile/member/role/visitorgrant；ALLOWED恢复仅允许新登录，不恢复旧login/token/password/recovery。PRINCIPAL_NOT_FOUND是拒绝，不是永久删除证据。ACCOUNT_DELETED仍由现有high-watermark终态保护；完整数据删除/独立抑制归W17及所属lifecycle。

陌生非retired epoch阻断issuer，并在同事务失效该issuer全部本地安全状态。显式epoch协调不能恢复旧安全状态。HTTP故障、malformed/conflict/stale/retired响应不伪造DENIED；事务/存储失败拒绝新protecteduse，不宣称全部会话已提交失效。

## 持久原子效果与锁序

追加V18，保留V1–V17。subject fence仅记录当前拒绝及issuer内单调失效revision，无credential/businesspermission。观测/barrier trigger将session结束、pending refresh→UNCERTAIN、已知client加密撤销job、删除client/passwordslot与可信观测/屏障同commit。bound/hostconfirmed/activated hostclaim在platformgate下关闭，pending恢复操作取消。旧audit保留；最小SYSTEM失效audit记录可信cause，无锁内network/OS调用。

V19区分排序证据与可执行安全效果。query-start60秒墙钟/单调新鲜度在应用前、issuer锁后及全部SQL（含失效/audit）后检查；过期回滚该事务。独立事务可保留已认证、同epoch版本/永久删除上界并标`security_effects_eligible=false`，但不能建立新denyfence、清旧fence、失效session或返回可复用资格。旧generation/retired/不匹配epoch不能更新此watermark；随后fresh匹配响应可应用效果。保留D1-A过期响应排序保证，不由过期证据执行新安全效果；追加V19未改V18。

V1 在发出受保护查询前分配持久顺序号。同一 epoch、同一 SSO 状态版本内比较其发起顺序，而非查询起始 UTC、响应时刻或 `validUntil`；顺序号允许跳号，不是新鲜度证明。保留版本优先级、epoch 屏障、同版事实矛盾拒绝与永久删除保护。原查询起始 UTC、截止及对应进程内单调耗时预算独立检查，过期响应不能因此取得可用资格。

锁序issuerbarrier/observation/securityrevision→BFFmarker→有序sidguard→有序login→platformgate→恢复claim/operation→audit。callback acceptance先shared issuerbarrier与securityrevision再processmarker；subject/deletion fence在该barrier下读取，并发观测应用不能越过。subject失效不扩大sid backchannel语义；job仅接受作业，非remote revocation成功或unknownfamily清理。物理browsercontainer清理在durablecommit后，container失败时DB拒绝仍权威；无game断开宣称。

## 回调不复活

初始authorizationrequest在serverowned OAuth属性中捕获持久issuergeneration与issuer内securityrevision。signature/iss/aud/nonce/state/PKCE仍由Spring/SDK验证。verifiedcallback须携带精确发起checkpoint到initialcredentialcustody；原子accept先shared issuer/state/subject fence再processmarker。blockedissuer/subject、issuergeneration变化、发起后subject失效即拒绝，即使之后恢复ALLOWED也不能接受旧回调；恢复后新flow可建新login。拒绝但已收到credential沿既有bounded known-token compensation。

协议验证给出精确issuer/subject后，callback在custody锁外查询当前service资格，因此无已认证browser也可由新签名flow发现恢复。该query不替换原始发起checkpoint：旧flow即使重新查到ALLOWED也拒绝。query故障映射不可用，明确拒绝使认证失败，已收到凭据沿既有补偿。

密码callback依赖原login，不能重填已清除/endedslot；refresh不推进密码新鲜度。无MFA/token权限/自动重放业务command/SSO修改。

## 启用与后续

onboardingruntime须此initialloginfence，SDK-only/未启onboardingfixture保留原边界；要求fence时拒绝identity-only custody建立。无新publicAPI/useraction。query事务提交durableeffects；独立单线程、不重叠fixed-delay BFFworker每批轮转检查不超过配置batch的livebinding，重试endedcontainer物理失效，不touch idledeadline。复用外部BFF interval/batch，不宣称SSO轮询频率；container阻塞失败不延迟独立known-tokenworker。DB确认ended返回SESSION_EXPIRED，不可用不伪造退出成功。此切片不虚构pollingcadence/querybudget；active-inactive refresh、实测60秒端到端预算、registeredgame执行、hostrestore工具及完整lifecycle仍归W06/W09/W17。

验收覆盖多browser/sid、跨subject/issuer隔离、可逆恢复/终态不复活、queryoutage、epoch阻断协调/迟到响应、原子回滚、refresh竞态、密码和host恢复清除、恢复前后旧initialcallback拒绝、新callback、物理container重试与V17升级。

## 已执行证据——2026-10-13

已执行验证与局限见[阶段实现记录](../implementation/web-security/history-through-v70.md)。此节保留标题供已引用的历史资料定位。
