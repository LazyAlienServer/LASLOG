# LASLOG API

先确定谁发出请求。浏览器登录、代理凭据和身份服务签名不能互换。

| 调用方 | 从哪里开始 | 能做什么 |
| --- | --- | --- |
| 网站前端 | [浏览器调用示例](../../../docs/zh-CN/integration/browser-api.md) · [OpenAPI 3.1](../../api/openapi.json) | 用本站会话读取资料、兑换邀请、申请白名单、管理项目。写操作还要校验来源和 CSRF。 |
| Minecraft 网关 | [发现端点与准入示例](../../../docs/zh-CN/integration/gateway-api.md) | 代理用自己的 Bearer 访问 LASLOG 的 `/api/v1/gateway/…`。管理端登记和绑定仍是浏览器操作。 |
| 身份服务 | [后通道退出](../web-security/bff-runtime-contract.md) · [登记与会话撤销](../../../docs/zh-CN/operations/independent-browser-sessions.md) | `POST /internal/oidc/backchannel-logout` 接收已登记发行方的签名退出令牌。不是用户退出按钮或通用回调。 |
| 运维探针 | [启动、就绪与故障处置](../../../docs/zh-CN/operations/runbook.md) | `GET /actuator/health/liveness` 判断进程存活；`GET /actuator/health/readiness` 判断是否可接流量。不能证明能登录或进服。 |

## 查字段、错误和版本

- [OpenAPI](../../api/openapi.json) 给出浏览器 JSON 和私有头像传输的字段、状态码、请求头与示例。可离线阅读或[生成 TypeScript 声明](../../../docs/zh-CN/integration/browser-api.md#校验与生成-typescript-声明)。站点不提供在线 Swagger 页面。
- 维护接入指南时，JSON 代码块在 `json` 后标明方法、路径模板、`request` 或响应状态码，以及可选的示例名，例如 `json GET /api/auth/session 200 anonymous`。HTTP 请求块从首行读取方法和路径。CI 将浏览器正文与对应的 OpenAPI 示例逐项核对；网关只核对机器路由和 JSON 语法，不套用浏览器 Schema。
- [完整路由索引](../../api/controller-routes.json) 的 `routes` 和 `protocolRoutes` 包含表单、重定向、流、机器和内部入口。按方法、路径和 `channel` 找调用方；`source` 指向实现文件或协议章节。未列框架隐式方法、拒绝访问的框架端点和 SPA 页面。
- [通用 API 约定](common-api-contract.md) 解释错误、分页、并发、幂等和执行结果。[权限矩阵](../platform/permission-matrix.md)及[领域规范](../README.md)决定授权范围。索引不能证明现场已启用、有操作权限或已提供网页。

`v1` 表示 API 代际。`/api/auth/…` 等使用各自声明的路径，不能统一加前缀。发行号标识一套网页和后端，Flyway 版本标识数据库迁移进度，两者都不用作 API 文件名。针对旧版本开发时，查对应标签下的规范和脚本，不用当前分支的类型替代。

项目列表支持关系、类型、业务状态、归档和 `q` 名称／简介筛选，以受保护游标分页，不返回无权读取的项目或总数。查询参数、旧项目分类预览／提交及业务状态命令见[项目治理合同](../collaboration/project-management.md#项目类型与业务状态v6)与 [English project API contract](../../project-business-state.md)。

项目进度、单条任务命令及本人任务数字分页见[项目进度与任务](../collaboration/project-management.md#项目进度与任务v95)与 [English task API contract](../../project-tasks.md)。

管理员任命、日常审计、退役接口与历史回执见[固定项目策略](../collaboration/project-management.md#固定治理策略v94)；精确作品作者的协作确认见[作品 API 合同](../collaboration/work-management.md#精确http合同)与 [English fixed policy contract](../../fixed-project-policy.md)。

协作成员及本人待处理邀请简介见[项目成员合同](../collaboration/project-management.md#协作成员与受邀简介)；原治理名单、邀请回应及操作回执仍各自核验。

[公告](../collaboration/announcement-management.md#公告中心与可管理列表)与[投票](../collaboration/poll-management.md#投票中心与可管理列表)另有独立的跨作用域浏览、可管理页和精确创建范围检查。普通数字页不替代旧作用域或敏感游标；重复参数和格式错误调用按接口拒绝，不解释为相邻页或全部作用域。
