# W05-A 平台入站与基础邀请——本地交付

- 日期：2026-10-12
- 状态：基础入站/邀请持久化、opt-in BFF及Nuxt本地已验，W05未整体完成
- 依据：[入站](platform-onboarding.md)、[D1](d1-identity-onboarding-contract.md)、[W04-A](w04-bff-runtime-contract.md)、[W04-B](w04-password-evidence-contract.md)、[权限矩阵](permission-matrix.md)

## 1. 范围与启用

显式invite兑换建principal/profile/visitor-member，login/callback/state/inspect/UUID不建authority。[W05-F](w05-profile-contract.md)现提供本人displayName/bio，SSOusername仍独立session展示。

- MEMBER_INVITATION：容量 1/单人，本人确认以有效 QQ 建立成员关系或将现有访客升级；已有成员不占名额且不被要求重新填 QQ。
- BASIC_VISITOR：有限访客link，**无附加资源权限**，首次visitor、既有visitor/member不变。基础preset snapshot，不是新role/任意permission。

仅当前SSO允许/无平台暂停/active member+active Platform Administrator可签发、查看管理metadata、撤销，沿platform.invitation.manage；恢复/scopedadmin/Tokenclaim不授。兑换不建admin，无runtime seed/default credential/手改role tool/fixturegrant。

须显式LASLOG_ONBOARDING_ENABLED/laslog.onboarding.enabled=true、opt-in BFF产物/启BFF、外部key、同精确issuer的SSO query，缺gate启动失败。BFF/onboarding仍false、普通仍探针。config/bff.yml.example仅外部名、无sample secret。

## 2. 资格/login/事务

每operation先无锁取得D1-A current观测，再owning REQUIRES_NEW锁epoch barrier及**完整相同观测**FOR SHARE，UTC/monotonic freshness、变化冲突/blocked-newepoch/query-start60秒前后检查；提交后返回，不随caller开放tx。

SessionTokenCustody.withCurrentLogin加入同DataSource事务，pin marker→sid→stablelogin/身份/idle-absolute。domain锁序**SSOepoch→observation→BFFmarker→sid→login→platform共享gate→invitation→principal→profile/redemption/audit/outbox**；issue gate后actor/key advisory。未来减权先独占platformgate。无远端I/O持锁、无前端/TTL role cache授权。

onboarding启用后初始/reauth callback成功前pin service_access_epoch，session/password状态和initiation同gate，旧login不接受恢复后另一epoch，结束重新登录；domain也查。logout/CSRF bootstrap query outage仍可用。真实SSO DENIED当前browser结束、403、不占位；network/credential/payload/barrier 503不可用非假denial/allow，不仅故障结束健康session。platform suspension另拒绝。

这是request/callback保护，不是active-inactive polling/permanent cleanup/host epoch recovery/issuer全部session失效/idlegame一分钟物理界限；W06/各域/game另验，无game断开。

## 3. API

业务JSON `{requestId,data}`/safeerror/no-store，auth/OIDC形状独立。须当前真实BFF，POST全部Origin/maskedCSRF，包括inspect（bearer在JSON不在URL），unknown field拒绝。

| 路由 | 输入/结果 |
| --- | --- |
| GET /api/v1/entry-state | own `{relationship:UNENTERED|VISITOR|MEMBER,principalId,administrator,revision}`，未入站nullID/revision/falseadmin |
| POST invitations/inspect | `{token}`→安全引用/类型/状态/期限/余量/alreadyRedeemed/alreadyMember 和 `qqRequired`（是否需要输入新号码），不返回目标身份或 QQ。 |
| POST invitations/redeem | `{token,confirmed:true,qq?}`（适用时另带服务器规则确认）；仅成员邀请可传 5–12 位、首位非 0 的 ASCII 数字字符串。返回原回执或本次 invitationId/relationship/redeemedAt/repeated 及适用的权益引用；已有成员 no-op 时间为 null。 |
| POST admin/invitations | kind/targetPrincipalId?/maxRedemptions?/lifetimeDays?+Idempotency-Key，admin only；id/expiry/token/repeated，默认1/7d |
| GET admin/invitations/{id} | admin safemetadata/effectivestate，无rawsecret |
| POST admin/invitations/{id}/revoke | admin204、已revoke重复可成功，已生成关系保留 |

期限1–30整天默认7，capacity1–1000为本切片操作界限，不无限shared。member/targeted容量1，target仅已存在非terminal LASLOG profile ID映射immutable iss/sub；新SSO未入站用untargeted，无SSOadmin search/username/QQ/Minecraft targeting。

API支持target，当前最小UI只untargeted。[W05-H](w05-scoped-invitation-contract.md)现仅为SCOPED_VISITOR新增bounded grants/明确确认、inspect/detail不可变grant metadata；member/basic不能带visitorgrant。成员附serverentitlement/ruleacceptance/edit配置仍不可用；创建即不可变满足首兑换后不可变，首兑换前edit后续。

DB ACTIVE/EXHAUSTED/REVOKED，active到now>=expiresAt导EXPIRED，禁止新兑换；合法原redeemer经当前账号/暂停/目标重查可历史receipt、不占不续不恢复后来移除资格。已有member no-op无receipt。inspect不兑换、不reservation，redeem锁下重查。

错误：INVITATION_UNAVAILABLE404缺/坏bearer/target/revoke/exhausted；正确scope的active expired410；idempotency409/platform暂停403/SSOdeny403/SSO不可用503/authz不可用503。无target私密/远端原error，ID/admin展示不是授权。

## 4. 秘密/幂等/原子效果

bearer为invitationUUID＋256bit base64url随机，DB keyId+独立域HMACSHA256，无raw/普通hash，旧key在引用期间保留、缺key不可用。新business/invitation/audit RFC9562 UUIDv7随机bit，SSO/Minecraft/securityIDs语义不改，opaque非authority/time证据。

issue按当前admin+operationkey串行，24h fingerprint kind/target/capacity/lifetime；先重授权，再repeat safe metadata **token:null**，秘密只首次、不存receipt。冲突/expiredkey拒绝、保留键不误新建。首次response丢失查reference/revoke再显式新request。UI同key手动retry/明确新签发，无自动mutation。

redeem锁invitation→principal、target/account/platform/expiry/capacity，missingprofile或promote、unique receipt/counter/audit/outbox同commit，失败全回滚；sameactor一次/finalplace只有一人。revoke与兑换串行，不撤已有关系。

实际成为成员时，新填或复用已保存的有效 QQ 在同一兑换事务检查。必需号码缺失或无效，不更改关系、权益或名额。界面仅按检查返回的 `qqRequired` 提示；号码不进入检查、回执、审计、邀请凭据或通知。旧成员提示与私人联系方式自助编辑见[资料契约](w05-profile-contract.md)。

成功/management保留两日历年，service denial/failure/unavailable90d；audit DB update/delete trigger append-only，stable actor/action/target/requestid/time/reason/before-after，无bearer/credential/body。受控purge/incidenthold/admin auditview/bootstrap OS双证据未交付，trigger不代表永久保留。

签发者/接受者outbox dedup，**PENDING仅意图非通知已送达**，delivery/view/backlog后续，无email。后来delivery故障不回滚business；必需intent不能commit则事务失败。

## 5. Nuxt

workspace入站关系独立identity，queryfault不可用不伪造未入站/admin，admin flag只展示/server每op重查，SDK businessPermissions仍丢弃。bearer只非持久input→POST inspect→当前SSO/type/time/capacity/显式确认；切账号先结束browser再正确登录，无auto-redemption/loginGET/queryBearer/localStorage/sessionStorage或透明retry。input变清inspect，失败重inspect，commit清secret/re查，unmount/end拒late展示。

管理UI基础issue/一次显示/无persist、nonsecretreference query/confirm revoke，repeat清secret、explicitnew；角色/故障下降清display，不作authoritycache。

## 6. 已验——2026-10-12

**普通122＋SDK105＋BFF44＝271项，零失败/错误/跳过，237真实PG**。A新增20PG＋6PGBFF＋2policy，历史B243。元数据普通/SDK/BFF及POM普通suite/BFF build实际通过，SDK/hash/version无变，无新依赖。

覆盖无自动profile/admin、member/visitor/promote/原receipt/不续/memberno-op/known-target隐私、admin-only/lostrole replay、firstsecret/concurrentkey/finalplace/sameactor、锁等精确到期/SSO过期全回滚、deny/outage/suspension/audit-outbox故障、exclusivegate/旧key/append-only/V9→V10无seed。BFF真实custody/SDKsuccess+MockMvc envelope/strictJSON/CSRF/Origin/account/epoch/outagelogout，身份/query/adminfixture仅test，非真实OIDC/query登记/bootstrap。

前端lint/type/static＋**30单元＋22浏览器/HTTP**零失败跳过，inspect不自动redeem/确认/DTO/无persist/expiry一次/replay无secret/revokeconfirm/mobile大文本。复现既有backend build verifySsoSessionAdapters verifySsoBffRuntime Java21/Docker/外部repo、POM与opt-in build，front README；SDK/runtime独立plain build。JAR/final报告见backendREADME，无remoteSSO构建启动登记管理/凭据调用/生产migration。

## 7. 后续

**W05-B提供本地主机确认流程**：[独立契约](w05-host-recovery-contract.md)，V11十分钟claim/原login密码/host identity/LASLOG+OS receipt后明确激活、永久bootstrap closure/一小时受限恢复。同一产物选Windows/Linux、Linux native隔离已验；Windows/目标host日志-retention/真实SSO待验，无生产首admin，test手插非初始化路线。

[C](w05-administrator-governance-contract.md)/[D](w05-notification-contract.md)/[E](w05-access-governance-contract.md)/[F](w05-profile-contract.md)/[G individualassignment](w05-visitor-assignment-contract.md)/[H邀请快照](w05-scoped-invitation-contract.md)本地；H已加scopedinvite，member/basic仍无visitorgrant。actualowner/附serverqualify/fullcleanup所属、G/H不能fakeUUID、basicvisitor非server-project治理；richnotify-retention/lifecycle-issuer-poll-suppression/actualSSO仍门槛，oldreceipt非member-admin复活。上文A的历史API/证据由H当前contract/combined总数扩展。
