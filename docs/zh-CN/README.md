# LAS LOG V1 需求与领域设计（中文版）

本目录是 `docs/` 英文需求与领域设计文档的中文对应版本，按文件一一对应整理。英文文档是当前源文档；修改需求时应同时更新两种语言，若内容不一致，以最近确认的领域决策和英文源文档为准。

## 文档导航

- [V1 范围](v1-scope.md)
- [平台准入与邀请](platform-onboarding.md)
- [权限矩阵](permission-matrix.md)
- [身份与 Minecraft 访问](identity-and-minecraft-access.md)
- [白名单管理](whitelist-management.md)
- [项目管理](project-management.md)
- [项目可见性](project-visibility.md)
- [作品管理](work-management.md)
- [公告管理](announcement-management.md)
- [投票管理](poll-management.md)
- [运维与数据生命周期](operations-and-data-lifecycle.md)
- [ADR 中文索引](adr/README.md)

## 共享术语与决策

- 根目录 [`CONTEXT.md`](../../CONTEXT.md) 是领域术语表；本目录不复制另一份术语表，以免产生两个不一致的权威来源。
- 根目录 [`docs/adr/`](../adr/) 保存完整 ADR 原文；[ADR 中文索引](adr/README.md) 提供中文摘要和对应链接。

## 版本说明

V1 先交付 SSO 身份、平台访客/成员、Minecraft 访问、白名单、项目协作、作品、公告、投票以及必要的审计和生命周期治理。邮箱服务、你画我猜、2–10GB 大文件和项目-服务器关联不在 V1。

