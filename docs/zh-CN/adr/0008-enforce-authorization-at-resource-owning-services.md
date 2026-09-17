# 在资源所属服务最终授权并默认拒绝

> 对应英文 ADR：[`0008-enforce-authorization-at-resource-owning-services.md`](../../adr/0008-enforce-authorization-at-resource-owning-services.md)

## 决策

拥有受保护资源的业务服务作最终授权判定，从自身存储的关系推导权威作用域。网关和客户端过滤可辅助，但不能把客户端作用域或“已过网关”当最终授权；有效缓存过期且无法解析当前状态时，受保护操作 fail closed。

## 关键后果

- 每个服务都必须校验主体、动作、资源、作用域、生命周期和当前限制。
- 跨服务访问使用专用、限作用域服务主体和最小契约，不共享人类会话。
- 依赖故障不产生权限；已建立 Minecraft 连接遵循单独的断开可用性规则。

