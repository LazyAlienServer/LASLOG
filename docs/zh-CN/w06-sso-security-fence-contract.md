# W06-A SSO 观测到本地登录的安全屏障

- 日期：2026-10-13
- 状态：V18–V19持久失效、新鲜度与版本上界分离、发起checkpoint、签名BFF回调及独立浏览器清理已本地验证；W06轮询、全域删除与游戏执行仍独立
- 英文：[W06-A](../w06-sso-security-fence-contract.md)，依据D1-A/W02/W04/W05恢复与ADR0015/0023/0024

后续[W06-B](w06-sso-reconciliation-contract.md)已按用户定100/1000/24h目标实现本地browser/knownsubject周期执行。下文A总数与local调度未完表述保留历史切片边界；当前449/384PG+6Linux及live/game门槛见B。

## 本地范围

已认证并提交的DENIED观测结束精确`(issuer,subject)`的全部本地登录，不仅发起查询的浏览器。可逆拒绝保留profile/member/role/visitorgrant；ALLOWED恢复仅允许新登录，不恢复旧login/token/password/recovery。PRINCIPAL_NOT_FOUND是拒绝，不是永久删除证据。ACCOUNT_DELETED仍由现有high-watermark终态保护；完整数据删除/独立抑制归W17及所属lifecycle。

陌生非retired epoch阻断issuer，并在同事务失效该issuer全部本地安全状态。显式epoch协调不能恢复旧安全状态。HTTP故障、malformed/conflict/stale/retired响应不伪造DENIED；事务/存储失败拒绝新protecteduse，不宣称全部会话已提交失效。

## 持久原子效果与锁序

追加V18，保留V1–V17。subject fence仅记录当前拒绝及issuer内单调失效revision，无credential/businesspermission。观测/barrier trigger将session结束、pending refresh→UNCERTAIN、已知client加密撤销job、删除client/passwordslot与可信观测/屏障同commit。bound/hostconfirmed/activated hostclaim在platformgate下关闭，pending恢复操作取消。旧audit保留；最小SYSTEM失效audit记录可信cause，无锁内network/OS调用。

V19区分排序证据与可执行安全效果。query-start60秒墙钟/单调新鲜度在应用前、issuer锁后及全部SQL（含失效/audit）后检查；过期回滚该事务。独立事务可保留已认证、同epoch版本/永久删除上界并标`security_effects_eligible=false`，但不能建立新denyfence、清旧fence、失效session或返回可复用资格。旧generation/retired/不匹配epoch不能更新此watermark；随后fresh匹配响应可应用效果。保留D1-A过期响应排序保证，不由过期证据执行新安全效果；追加V19未改V18。

锁序issuerbarrier/observation/securityrevision→BFFmarker→有序sidguard→有序login→platformgate→恢复claim/operation→audit。callback acceptance先shared issuerbarrier与securityrevision再processmarker；subject/deletion fence在该barrier下读取，并发观测应用不能越过。subject失效不扩大sid backchannel语义；job仅接受作业，非remote revocation成功或unknownfamily清理。物理browsercontainer清理在durablecommit后，container失败时DB拒绝仍权威；无game断开宣称。

## 回调不复活

初始authorizationrequest在serverowned OAuth属性中捕获持久issuergeneration与issuer内securityrevision。signature/iss/aud/nonce/state/PKCE仍由Spring/SDK验证。verifiedcallback须携带精确发起checkpoint到initialcredentialcustody；原子accept先shared issuer/state/subject fence再processmarker。blockedissuer/subject、issuergeneration变化、发起后subject失效即拒绝，即使之后恢复ALLOWED也不能接受旧回调；恢复后新flow可建新login。拒绝但已收到credential沿既有bounded known-token compensation。

协议验证给出精确issuer/subject后，callback在custody锁外查询当前service资格，因此无已认证browser也可由新签名flow发现恢复。该query不替换原始发起checkpoint：旧flow即使重新查到ALLOWED也拒绝。query故障映射不可用，明确拒绝使认证失败，已收到凭据沿既有补偿。

密码callback依赖原login，不能重填已清除/endedslot；refresh不推进密码新鲜度。无MFA/token权限/自动重放业务command/SSO修改。

## 启用与后续

onboardingruntime须此initialloginfence，SDK-only/未启onboardingfixture保留原边界；要求fence时拒绝identity-only custody建立。无新publicAPI/useraction。query事务提交durableeffects；独立单线程、不重叠fixed-delay BFFworker每批轮转检查不超过配置batch的livebinding，重试endedcontainer物理失效，不touch idledeadline。复用外部BFF interval/batch，不宣称SSO轮询频率；container阻塞失败不延迟独立known-tokenworker。DB确认ended返回SESSION_EXPIRED，不可用不伪造退出成功。此切片不虚构pollingcadence/querybudget；active-inactive refresh、实测60秒端到端预算、registeredgame执行、hostrestore工具及完整lifecycle仍归W06/W09/W17。

验收覆盖多browser/sid、跨subject/issuer隔离、可逆恢复/终态不复活、queryoutage、epoch阻断协调/迟到响应、原子回滚、refresh竞态、密码和host恢复清除、恢复前后旧initialcallback拒绝、新callback、物理container重试与V17升级。

## 已执行证据——2026-10-13

**普通238＋SDK105＋BFF71＋host7＝421项，零失败/错误/跳过，其中364项PostgreSQL、6项Linux原生。** W06-A在W05-H396基础新增17项真实PG、7项签名HTTP/RS256/SDK/BFF PG及1项worker隔离JVM。普通/host/SDK/BFF验证、POM-only SDK/BFF与opt-in BFF打包通过，固定`.20261007.1`哈希/版本/锁不变。V1–V17旧迁移未改，V18 SYSTEM audit ID使用PostgreSQL18 UUIDv7；V19追加新鲜度/版本上界分离，未改V18。

PG覆盖subject全部login/sid与密码slot、hostclaim关闭/pendingoperation取消、其他identity保留、恢复后新login与旧checkpoint拒绝、businessmember不变、PRINCIPAL_NOT_FOUND与terminal ACCOUNT_DELETED区分、issuer epoch阻断协调、query故障/conflict/retired响应、job/audit回滚、迟到refresh补偿、真实issuer锁等待、重复deny job去重、必需checkpoint及V17真实升级。签名BFF覆盖unentered callback/no seed、多浏览器、拒绝恢复及epoch前旧callback、token HTTP期间拒绝恢复、已收到credential拒绝补偿、物理container失败重试。阻塞的containercleanup不能重叠自身，也不阻独立known-token执行。

最终回归另覆盖响应到期、issuer锁等待到期、安全audit SQL期间到期、过期ALLOWED不清旧fence、expiredwatermark后同版本fresh重查、旧browser仍ended时新签名login查询恢复。原D1-A过期响应版本上界测试仍通过。

早期回归揭示security/password错误分类和旧测试假设epoch变化不结束custody，已修正且完整suite通过。本地HTTP/identity/query fixture非部署SSO/client/TLS或物理game执行证明。前端代码/API形状未改，之前52unit/50browser与lint/static仍是W05-H证据，不称本次新执行W06验收。

复现Java21/Docker与已审定外部仓库下`build hostToolJar verifyHostTool verifySsoSessionAdapters verifySsoBffRuntime`、POM-only SDK/BFF变体及独立`bootJar -PlasSsoBffRuntime=true`。未构建/启动/修改SSO，未执行生产migration/authority mutation或主机provisioning。
