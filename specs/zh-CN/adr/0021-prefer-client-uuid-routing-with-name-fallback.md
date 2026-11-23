# ADR-0021：优先按客户端 UUID 分流，缺失时按名字兼容

- 状态：分流方向已接受；状态写入策略已由 ADR-0034 接受；完整运行验收待完成
- 日期：2026-09-29
- 部分替代：[ADR-0020](0020-use-one-authentication-route-per-name.md) 的路由优先级和名字路由限制范围

## 背景

持久 OFFLINE 名字路由可能使同名正版玩家一直没有机会接受官方认证。部分协议在选择握手模式前提供 UUID，原版 1.18.2 不提供。用户要求先按客户端 UUID 分流，只有未提供 UUID 才沿用此前按名字的流程。

当前 Velocity 上游解析实现从 1.19.1 附近的协议读取可选 UUID，1.20.2 起为必填，并在选择握手前传给 `PreLoginEvent`。这只是源码依据，不是实际部署 JAR、启动器、安全资料检查或协议转换器的验收。应按实际字段判断，不按后端版本或 UUID 的版本号猜测；转换器生成的 UUID 不能直接当作原客户端声明。

## 分流决定

1. 存在实际、格式正确的客户端声明 UUID 时，通过有效官方资料缓存或官方接口取得名字资料，按 UUID 数值比较，不比较字符串格式：
   - 官方资料存在且 UUID 相同：要求官方会话认证。
   - 官方资料存在但 UUID 不同：走离线路径。
   - 官方明确查无资料：走离线路径。
   - 无有效结果且查询异常：返回可重试的暂时不可用，不改用名字路由，不把异常当成不存在。
2. 只有 UUID 缺失时使用 ADR-0020 兼容流程：当前名字路由 → 无路由时有效的 5 分钟窗口 → 官方名字查询。大小写归一、网页确认确定路由及管理员修改权限在此分支继续适用。
3. 名字路由和窗口不能覆盖 UUID 分支。正确正版 UUID 即使遇到 OFFLINE 路由或离线窗口，也要求官方认证；声明不匹配时，即使兼容路由为 PREMIUM，也可选择独立的离线身份。

声明值是不可信的分流提示，不是身份证明。伪造相同正版 UUID 仍必须通过官方认证；认证所得正版 UUID 必须与官方匹配分流所用 UUID 一致，证据矛盾时拒绝并刷新，不能改绑为另一身份。离线最终 UUID 始终由网关按精确名字计算，不采用客户端声明值；当前绑定者网页确认及业务准入仍必须执行。

UUID 分支的正版认证失败结束本次连接，不落入无 UUID 分支，也不创建或使用其离线窗口。协议必填字段格式错误不能视为缺失；真正省略可选字段才进入兼容流程，且不能由此获得未经官方认证的正版权限。

## 状态隔离——已由 ADR-0034 接受

- 网关/服务端记录 `routing_method = UUID_HINT | LEGACY_NAME`，从尝试传到连接和挑战；浏览器或重连不能改写旧记录。
- `UUID_HINT` 的绑定和准入按已验证身份、绑定及当前业务状态执行，不能因相反的兼容路由返回 `ROUTE_CHANGED`；不创建或覆盖兼容路由，也不创建、消耗、延长其窗口。
- `LEGACY_NAME` 保留路由代次和原子确认。首次成功网页绑定/当前绑定者确认确定路径。已通过 UUID 分支绑定的身份以后也可使用兼容流程，由当前绑定者确认，无须解绑重绑，也不从旧绑定默默推导路由。
- [ADR-0034](0034-isolate-minecraft-binding-route-writes-by-login-branch.md)记录该写入隔离政策已接受，目的是避免新版客户端反复改变旧版所需路由；其代价是同一已绑定身份后来首次使用 1.18.2 时，仍可能需要一次兼容路由建立确认。

## 影响

提供可区分 UUID 提示的同名身份可以选择不同路径，但不承诺同时在线，也不解决后端忽略大小写的名字冲突。无 UUID 客户端仍有一条名字路由的限制；正版启动器若提交错误 UUID，仍可能被分到离线，不能宣传为绝对准确的正版识别。

名字路由管理只作用于兼容分流，不是全协议封禁或强制模式。清理与直接切换的产品取舍、活动连接和路由移除仍属独立待决事项。本决定不改变暂停、封禁、白名单、账号状态和绑定归属对两条分支的约束。

## 验收

2026-10-28：[W09-C §4](../minecraft-gateway/minecraft-browser-confirmation-contract.md)新增真实 legacy-OFFLINE native／Limbo／静态browser／BFF／PG确认（6场景／64条具名检查）。UUID_HINT PREMIUM／转换器／provider及目标准入验收仍分开，不改变重试窗口政策。

W09-C 本地加固：[确认边界](../minecraft-gateway/minecraft-browser-confirmation-contract.md)已验 UUID_HINT 相反路由／窗口隔离、LEGACY_NAME 已有／缺失路由、当前 owner 确认，以及当前保护的确认读取／重放和最终 SQL 到期回滚。完整普通636及选定 BFF93通过，属于本地 PostgreSQL／BFF 证据；完整 native／浏览器／准入／provider 验收仍后续。下文旧段落保留当期范围。

W09-B：[真实backend-native集成](../minecraft-gateway/login-attempt-connection-contract.md)已做严格name-profile lookup及actual UUID_HINT-LEGACY server decision、original成功native／final身份检查及逐handle pending登记。HTTP-PG验相反route-window隔离及expected premium UUID，actual native完整路径仍direct758 offline／profile fixture，不证明有效正版账号或translated UUID。未接受route-write-owner政策，R06-provider／正向admission仍门槛。

W08 的直接客户端验证区分 758 无 UUID、760 可选省略及 764 必填；缺失或畸形的必填字段不降级为名字分支。764 原始 UUID 在握手完成前只验证为客户端分流输入；固定 P／Limbo 当前验证仍限 758，不能推断转换器或标准提供者支持。参见[网关提供者范围](../minecraft-gateway/configured-plugin-entry-contract.md)。

固定实际协议/转换器/插件组合，覆盖：无 UUID；正确正版 UUID 遇到 OFFLINE 路由或窗口；不匹配 UUID 遇到 PREMIUM 路由；伪造正版 UUID 但会话验证失败；任意离线 UUID；官方查询故障；可选省略与必填错误；存在相反旧路由时的网页绑定和准入。验证 UUID 分支不改变兼容状态，且不绕过官方验证、网页归属确认和目标服授权。

## 源码参考

此前核对的 Velocity 4.1.0 参考源码不等于实际部署构建、协议转换器或插件已经通过验收。以下链接指向持续变动的上游分支；实施验证前须固定实际部署版本及被审查的源码修订。

- [Velocity 登录包解码](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/protocol/packet/ServerLoginPacket.java)
- [Velocity 登录前事件与握手执行](https://github.com/PaperMC/Velocity/blob/dev/3.0.0/proxy/src/main/java/com/velocitypowered/proxy/connection/client/InitialLoginSessionHandler.java)
