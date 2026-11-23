# T07 共享时钟权威：实现记录

[English](../../../implementation/platform/v62-time-authority.md) · [实现记录](../README.md)

BFF 和密码契约 2026-11-05 的交付通知引用 `session-e-time-authority-contract.md` 和 ADR-0039。可用 V71 源码基线无这些跟踪文件。本页保留原日期与可核验行为，不是新 ADR，也不补造来源。

现有检出的 Git 历史中 [V70 集成 `bbbbc3e`](../../../../back-end/laslog-server/src/main/java/org/las/log/time) 首次带入共享 Java 实现。V71 基线 `17f0e19` 在时间不安全时锁存就绪，保留原证明期限、高水位与已知安全工作，确认可信 UTC 后受控重启。不代表 T08 自动恢复或会话／权限策略变更。已验 V71 隔离标准启动覆盖时钟故障与重启，不代表真实运维放行。

参见[BFF 契约](../../web-security/bff-runtime-contract.md)、[密码证据](../../web-security/password-evidence-contract.md)和[运维手册](../../../../docs/zh-CN/operations/runbook.md)。
