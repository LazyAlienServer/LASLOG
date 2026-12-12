# 网页端与后端的连接约定

[项目结构与启动](../../../front-end/README.md) · [浏览器 API](../../../docs/zh-CN/integration/browser-api.md) · [登录协议](bff-runtime-contract.md) · [静态前端的架构决定](../adr/0026-use-nuxt-static-spa-with-spring-bff.md)

## 站点如何转发请求？

Nuxt 生成静态单页应用，生产部署只需要 `.output/public`。开发用的 Nitro 代理不会随静态文件部署。生产边缘按以下顺序分流：

| 请求 | 目标 |
| --- | --- |
| `/api/`、`/oauth2/authorization/`、`/login/oauth2/`、`/internal/oidc/` 下的协议请求 | Spring 后端，保留前缀、查询、请求体、Cookie、状态码、`Location` 和缓存策略 |
| 精确的 `/logged-out` | Spring 的退出回调。不得追加斜杠或交给页面路由 |
| `/signed-out` 和其他站内页面 | 静态应用，深链接可回退到 SPA 入口 |
| 不存在的资源或失败的 API | 保留相应错误，不用 `200.html` 替代 |

公开 HTTPS 来源和可信边缘必须明确登记。开发代理仅接受 HTTPS 来源或回环 HTTP，不增加对转发头的信任。回环测试不证明公网回调和 TLS 配置正确。

## 如何判断登录状态？

- 导航到受保护页面、浏览器返回或标签页重新可见时，重新查询 `GET /api/auth/session`。合并并发读取，忽略重置前的迟到结果。
- 只有明确的 `{authenticated:false,user:null}` 才表示匿名。已登录响应只取稳定 UUID `sub` 和可变 `username`。会话过期、权限拒绝、服务不可用、重定向、HTML 和格式错误不能当作匿名成功。
- 返回路径只允许安全的站内页面，不带查询或片段。Minecraft 确认凭据不进入登录返回地址。登录不是加入社区或取得业务权限。

## 如何提交操作？

同源 JSON 请求禁止缓存和跟随重定向，超时八秒。按接口校验结构，业务响应、认证快照和跳转协议分别处理。错误只展示安全提示和请求编号。

写操作使用当前会话的 CSRF 证明和精确来源。退出和[密码验证](password-evidence-contract.md)使用顶层表单；不把密码或 OAuth 令牌交给网页。重新登录、返回页面和网络恢复都不得自动重发命令。结果未知时优先只读查询；只有支持重试的操作才能在确认仍是原登录后，按用户明确选择重用原键和原输入。

[历史验收范围](../implementation/web-security/history-through-v70.md)与[部署核对步骤](../../../docs/zh-CN/operations/runbook.md#隔离浏览器和-sso-设置)分开维护。
