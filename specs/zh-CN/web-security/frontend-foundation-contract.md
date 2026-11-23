# W03 前端基础与登记准备

- 日期：2026-10-11
- 状态：本地Nuxt基础已验，独立登记/公开origin/真实认证待完
- 决策：[ADR-0026](../adr/0026-use-nuxt-static-spa-with-spring-bff.md)

W04-A 更新：应用自有 CSRF／退出／runtime／有限 worker 本地已验，前端 24 项单元及 13 项浏览器／HTTP 验证。**`/logged-out` 是固定 SDK 的 BFF state 回调，不是 SPA；`/signed-out` 才是 SPA**，见 [W04-A](bff-runtime-contract.md)。下文 W03 数字为历史证据；客户端／公开源、W04-B 证据及真实验收在当时仍待完成。

## 1. 已执行基础

全新`front-end/`：Nuxt4.6.1/Vue3.5.43/router5.4.0/TypeScript5.9.3、`ssr:false`、命名中间件/静态`.output/public`。实际Node24.15.0/Yarn4.12.0，package/lock/Yarn固定依赖/peer修复，无全局Node替换/SSO改动，归档仅参考。

概览/login/workspace/logged-out展示检查/明确未登录/已验身份/不可用，规划区待接入，无虚构数据/授予。工作台导航重查BFF，丢失移除身份，浏览器返回/可见检查，并发合并/reset拒绝旧响应。

## 2. 固定 SDK 与 CSRF 门槛

只读交付`.20261007.1`确认无envelope `{authenticated,user}`，未登录`user:null`，登录UUID `sub`/可变`username`/未采用`businessPermissions`，只保留sub/username。HTTP401/403/503、重定向/HTML/非法载荷/传输为不可用，不伪造未登录。当前后端只放行探针，W04前不可用属预期。

`requestJson`仅本地`/api/v1/`/`/api/auth/`、same-origin/no-store/八秒/拒绝redirect/runtime校验，业务envelope与session/协议分离。展示status/稳定业务码/响应requestID而非原始错误，写操作要求经审定证明，不自动重试/二次认证后续命令。

固定SDK提供签名back-channel POST窄例外，**无CSRF获取端点/浏览器Token传输**。W03只有证明要求，W04先冻结/验获取/会话绑定/轮换/header-form/Origin/auth error再提供退出。登录顶层GET，仅返回`/`/`/workspace`，舍弃query/fragment/协议/外部地址，BFF独立验证/绑定登录事务。

## 3. 代理与静态入口

默认`127.0.0.1:3000`→`127.0.0.1:8090`，外部`LASLOG_DEV_BFF_TARGET`仅HTTPS origin/loopback HTTP。Nitro剥挂载前缀，target补回`/api/`/`/oauth2/authorization/`/`/login/oauth2/`/`/internal/oidc/`，真实HTTP验完整path/query/body/Cookie/status/Location/no-store/requestID，包括中间`/oauth2/authorization/las-sso`。

保留 Host，不新增转发头信任；这不能确定公开源。静态产物不提供生产代理或服务器；边缘层须将 API／协议及精确的 `/logged-out` **先**送往 Spring，再应用 SPA 回退；`/signed-out` 由 SPA 提供。核对 SDK state 处理方式后修正了 W03 初始假设。API 失败保留 HTTP 状态，不替换为 `200.html`；实际 HTTPS 和边缘层仍待验收。

## 4. 证据与范围

已执行immutable/ESLint/Stylelint/strict typecheck/静态生成，**22单元＋9浏览器/真实loopback HTTP通过，零失败/跳过**。actual Nitro/静态深链接、未登录/故障区分、身份不授业务/丢失移除/logout URL非证据、375px/横屏/减少动态/大文本/键盘，桌面/手机截图已检查。

版本限定Yarn扩展用固定Vite/TS/Vue/compiler修peer，安装无警告。Windows上游file-URL cache-driver externalization警告不影响生成静态无page error加载，不验收runtime Nitro。fixture只UI/传输，不是SSO/后端授权/浏览器CSRF/远端back-channel，W02独立194项。命令见[前端README](../../../front-end/README.md)，fixture仅tests、隔离13000/18090/18091、需build/Chromium。

## 5. 待完输入

用户后置地址，本地继续，不静默登记loopback。 [隔离 SSO 配置](../../../docs/zh-CN/operations/runbook.md)需精确批准origin/callback/post-logout/可达HTTPS back-channel/独立client-id/外部secret配置名/scope-audience-query资格/部署来源。`https://lasso.ruomeng.tech`仅测试输入，不是runtime默认/登记证明。

W04组合自有chain、适配打包/有界worker、CSRF/error/return和十五分钟发起会话密码证据，再真实SSO/双浏览器/login/refresh/普通全局退出/back-channel/重启/到期。W03部分交付（本地基础），登记待完，权限键/授予不变。
