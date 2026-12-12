# 阶段实现与验证记录 — web-security

[实现记录](../README.md)

阶段性验收摘要，非现行契约。来源为这些契约拆分前的已跟踪 Git 原文（V71 基线 `17f0e19`，原 `docs/` 路径及其 `zh-CN/` 对照）。本页不分发日志、私有夹具、配置或产物。

## V4–V44：BFF、密码证据和工作台

2026-10-09–11-01: 历史托管适配与浏览器测试覆盖代次会话、只在发起登录内有效的密码证明复用与过期、CSRF／Origin 和静态工作台路由。阶段工作台报告 166 项单元及 167 项浏览器测试，独立于 V71 后端标准验收。历史独立 BFF 制品与夹具浏览器不能替代现行分发和提供者验收。

## 如何查阅旧的测试数字和配置

下表是不同时间的检查范围，**不能相加**。当时分开编译的适配器、单独的 BFF 制品和开发版 SDK 都不是当前构建入口。链接固定到整理前的历史版本，供追查测试条件，不用于站点配置。

| 阶段 | 当时的范围 | 原始记录 |
| --- | --- | --- |
| W02 | 从会话保管到刷新、签名退出和撤销作业，最后一次合计 194 项，其中 168 项使用 PostgreSQL | [存储和适配器](https://github.com/LazyAlienServer/LASLOG/blob/99faec67ca688f60bedf325f48b04b7340f8c3fd/specs/zh-CN/web-security/security-state-contract.md) |
| W03 | 静态站点、开发代理、会话快照；22 项单元与 9 项浏览器或 HTTP 检查 | [前端基础](https://github.com/LazyAlienServer/LASLOG/blob/99faec67ca688f60bedf325f48b04b7340f8c3fd/specs/zh-CN/web-security/frontend-foundation-contract.md) |
| W04-A | 登录链、CSRF、退出与调度；214 项后端检查，其中 182 项使用 PostgreSQL | [BFF](https://github.com/LazyAlienServer/LASLOG/blob/99faec67ca688f60bedf325f48b04b7340f8c3fd/specs/zh-CN/web-security/bff-runtime-contract.md) |
| W04-B | 近期密码证据与重启失效；243 项后端检查，其中 211 项使用 PostgreSQL，前端 27 项单元与 17 项浏览器检查 | [密码验证](https://github.com/LazyAlienServer/LASLOG/blob/99faec67ca688f60bedf325f48b04b7340f8c3fd/specs/zh-CN/web-security/password-evidence-contract.md) |

[登录与入站的早期设计和阶段报告](https://github.com/LazyAlienServer/LASLOG/blob/99faec67ca688f60bedf325f48b04b7340f8c3fd/specs/zh-CN/web-security/identity-onboarding-contract.md)包含当时尚未实施的提案。现在请从[登录与加入社区](../../web-security/identity-onboarding-contract.md)、[工作台](../../web-security/workspace-ui-contract.md)及[后端构建指南](../../../../back-end/laslog-server/README.md)开始。
