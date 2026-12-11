# W05-H 访客邀请授权快照与原子兑换

- 日期：2026-10-13
- 状态：V17 快照/原子兑换、opt-in BFF 和 Nuxt 流程已本地验证；真实资源领域与外部验收仍待完成
- 依据：A邀请/Gassignment/ADR0017-18

## 范围

新增`SCOPED_VISITOR`配置非角色/preset/member，admin提供1–10固定catalog `{capability,scopeId,expiresAt:null|UTC}`，type由key导/actualowner验证。重复key-scope拒绝、canonical排序/微秒UTC绑定idempotency。grant期限为绝对deadline、独立invite默认7/max30day；issue与首次redeem均须future，可晚于link、linkexpiry-revoke不截grant；null无限期，无新relative/default。

MEMBER/BASIC不带visitorgrant，memberinvite服务器权益需未来owner rulesacceptance，不用serverqualify冒充。actualdomain未交，production scopedissue不可用，testresource仅协议证据。

## API确认

POST admin/invitations保kind-target-capacity-life/Idempotency-Key，SCOPED加grants/confirmed:true、ordinaryadmin原login近期pwd。旧basic/member不改。inspect/detail新增bounded snapshot `{capability,scopeType,scopeId,expiresAt}`，无target/redeemer/extra凭据/ALLOW。redeem仍明确POST currentSSO-login-Origin-CSRF-target-platformgate，访客接收trustedgrant不需新pwdstepup。

issue keyed首次bearer+全snapshot+receiptfingerprint+audit同commit；replay重新授权token:null、conflict拒。inspect/detail无名额/entry/grantsideeffect。快照创建起immutable无edit接口；首次redeem资源/deadline不再可用整个reject，不能drop部分entry。

## 原子事务与非复活

exactSSO/BFFmarker-sid-login-epoch→exclusiveplatformgate→invite→principal/profile→ownerscope→unique receipt/grant/source→capacity-audit-outbox，无HTTP。exclusive防share升级死锁且与减权expiry串行。scopeissuerpwd/ownerdeadline commit重查，redeem在全部工作（含最终 audit/outbox SQL）后重查；grant-hook-source/audit-notify-freshness失败整体rollback profile/member/capacity/receipt。必需通知插入须恰好影响一行；签发人与接受者相同只提交一条去重兑换意图，不重复尝试插入。

每acceptor独立assignment、unique(invite,principal,position) source；旧grant不改、只加support不缩短移除，G pre-grant expiry防旧entitlementrevival。existingvisitor/member关系保，firstentry visitor非member/admin。重复只originalreceipt、不新grant续期、之后revoked-expired不复活/demoted不恢复。linkrevoke-expiry-exhaust只阻新兑换，旧grant独立。

V17 snapshot/source表无legacycredential-role/resource seed。sourcehistory两年，接受actor+trustedinviteRef非假visitoradminpermission；invite-grant-audit-safeoutbox同tx，bearer不进日志记录。retention/full account-resource deletion所属。

## 页面与后续

admin draft添加删除最多10行、humanlabel+exactkey/type/resource/optionalUTC，owner不可用禁用，scoped明确confirm说明无member-admin-game。draft变重置key-secret。inspect展示immutable scope-deadline+当前账号接受，无autoGET/storage/retry，repeated为history非复活。

actualowner-contentadmission/eligibility/memberinvite-serverrules/gameACK/pre-firstedit/historyretention-lifecycle/真实SSO-TLS待。snapshotrecord非ALLOW。

## 已执行证据——2026-10-13

已执行验证与局限见[阶段实现记录](../implementation/platform/history-through-v70.md)。此节保留标题供已引用的历史资料定位。

## 阶段一附件激活（ADR-0039）

[人员身份契约](people-directory-and-handle-contract.md)将入站关系与新增作用域权利分开。待初始化主体仍可检查、明确同意并兑换作用域访客邀请；合法兑换不因初始化缺项停建关系，也不令附加权利生效。已就绪接受者保持上文原子兑换行为，存量已提交分配不因引入门禁被撤销。

本人原同意覆盖不可变 `capability/scopeId/expiresAt` 快照；不允许换项、换范围或延期。资料提交后后端独立重核当前资格与所属资源约束，自动整组建立有效分配、来源与必需证据；失败无部分授予，不回滚初始化，不要求再次领取。

链接自然到期／耗尽仅阻止新兑换；延后整组须在最早非空附件截止前激活，全空则无时间上界或独立 TTL。激活后每项仍按封存绝对期限和所属域限制独立使用。即使链接已过期／耗尽，明确撤销先提交仍关闭待激活组；有确切持久安全终止证据时同理。正常签发人离任／会话变化和暂不可分配不当作终态。重试不延长期限、不复活终态，见[后端设计](people-backend-design.md#三只时钟撤销与权威证据)。
