# T07 shared time authority — implementation record

[简体中文](../../zh-CN/implementation/platform/v62-time-authority.md) · [Implementation records](../README.md)

The 2026-11-05 delivery notice in the BFF and password contracts cited `session-e-time-authority-contract.md` and ADR-0039. No such tracked files are present in the available V71 source baseline. This entry records the dated references and verifiable behavior; it is not a new ADR or a reconstruction of a missing contract.

[V70 integration baseline `bbbbc3e`](../../../back-end/laslog-server/src/main/java/org/las/log/time) first carries the shared Java implementation in the current checkout’s Git history. At V71 baseline `17f0e19`, the authority latches unsafe time for readiness, preserves original proof deadlines and known safety work/high-water, and requires controlled restart after trusted UTC is established. No T08 auto-recovery or session/permission policy change is implied. The locally accepted V71 standard startup test exercised the time fault and restart, not actual operator release.

See the [current BFF contract](../../web-security/bff-runtime-contract.md), [password evidence](../../web-security/password-evidence-contract.md) and [operator runbook](../../../docs/operations/runbook.md).
