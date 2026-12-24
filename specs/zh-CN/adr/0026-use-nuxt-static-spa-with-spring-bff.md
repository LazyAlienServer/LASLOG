# ADR-0026：采用 Nuxt 静态 SPA 与 Spring BFF

- 日期：2026-10-11
- 状态：前端选择已接受，本地基础已验，真实身份集成待完

## 背景

V1 需要领域文件路由、共享布局和清晰的会话导航，采用 Nuxt 路由中间件。身份协议和近期密码证据由 Spring 机密 BFF 处理，静态客户端不处理 OAuth 凭据。

## 决定

采用 Nuxt／Vue／TypeScript `front-end/`，`ssr:false` 静态生成。命名中间件检查会话和导航，遇到依赖故障时阻断，不负责业务授权。Spring 处理 OIDC、浏览器会话、CSRF、退出和逐请求领域门槛。启用浏览器登录即使用[独立浏览器会话及会话撤销同步](../web-security/independent-browser-session-contract.md)；已知 OAuth 结果仅由服务端清理，不形成持续令牌托管。

保留API/协议path及中间授权重定向，只保留已验本会话展示；Token/fixture/`businessPermissions`不授成员/权限，不恢复归档auth/proxy。固定依赖/lock，验证兼容Node/actual proxy/生成静态。本地HTTP独立于HTTPS Cookie/独立登记/真实OIDC，批准地址后续确定。

## 浏览器内容草稿

不改变静态 SPA 与 BFF 分工。仅资源编辑器在实时核验编辑权后使用[设备草稿存储边界](../engineering/backend-boundaries.md#存储边界与恢复)。IndexedDB 的基准、草稿和新增作品图片不进入服务端自动保存；会话认证、云端版本和最终权限仍由 BFF 与资源所有者决定。无逐字协同、后台写入、服务器历史修订或新增公共身份字段。

## 影响

2026-11-01补充：[工作空间](../web-security/workspace-ui-contract.md)按个人／参与者／管理文件路由复用卡片与导航。静态托管须支持无扩展名`/servers/<UUID>` fallback，同时保API／OIDC优先及缺资产404。普通HTML使用strict-origin-when-cross-origin保证同源表单Origin，Minecraft确认保no-referrer／fragment清除。V44固定密码返回及导航可见性不改变BFF权威，也不新增生产前端服务。本地HTTPS表单传输通过，完整真人密码／登录验收仍独立。

W04-A现已本地提供自有masked proof/普通global POST控件。SDK logged-out归BFF state，signed-out展示SPA，edge前者优先fallback；修正W03初始路由，不改选型。实际origin/client/HTTPS/W04-B证据待完，见W04 runtime契约。

Nuxt路由/中间件无需第二生产认证服务。静态托管要求BFF优先/SPA回退。CSRF获取/轮换和退出控件归W04，固定SDK无bootstrap端点。Spring身份/授权模型及能力目录不变，见[W03契约](../web-security/frontend-foundation-contract.md)。
