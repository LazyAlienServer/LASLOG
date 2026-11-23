# 已结束业务文字保留两年，不删除决定事实

> 对应英文ADR：[`0032-retain-ended-business-text-for-two-years.md`](../../adr/0032-retain-ended-business-text-for-two-years.md)

用户于2026-10-21选择业务完全结束且关联待办解决后再保留两日历年，覆盖申请续期说明、人工意见、权益理由、共享邀请归因及封禁申诉文字。[W07-P](../platform/business-text-retention-contract.md)实现V36／w07-p1／46定义，不新增人工删除权限。

## 结果

- 精确来源ACTIVE／待办保护自身证据，其他独立来源不保护已结束来源；共享邀请考虑全部附加服务器，已有明确操作历史沿原两年期限。
- 仅系统有界文字／flag更新，保决定actor时间／不可变来源规则引用／数字revision／冷却封禁事实／永久root墓碑；flag禁插入逆转，原所属守卫与root删除共存，无通用审计编辑／调用者绕过开关。
- 当前时钟展示先于worker，明确过期、原未填及固定SYSTEM码；固定字段mask强ETag和适用If-Match绑定当前表示，不新增授权版本，最后SQL／时间检查防泄旧正文。
- 24h过期指纹清除但保键／结果／期限墓碑，先到期后比较阻旧键新授予；普通元数据CSV不藏文字副本。
- root重放后业务独立平台gate事务清理，与marker-first安全lane分离，旧备份合资格文字激活前再清；不代表生产整实例放行。
- 本地837 JVM／SDK／BFF／host及153unit／148browser不关闭内容调查分页、真实游戏SSO主机或完整W07／M2。
