---
status: accepted
---

# Use confirmed connections for direct Minecraft admission

On 2026-10-28, after reviewing the original temporary-pass-only offline model and the implemented connection confirmation state, the user accepted removing the independent Join Pass step.

- The authenticated gateway requests the actual target's admission using its LASLOG-issued connection ID, a transfer ID and monotonically increasing transfer sequence. It supplies no human principal, identity, mode or bearer pass.
- LASLOG derives identity/owner from the stored, live, browser-confirmed connection and rechecks current SSO/platform/link/legacy-branch state and target scope/lifecycle/whitelist/ban/visitor support on every transfer.
- The confirmed OFFLINE connection is the server-managed offline authentication session. It is reusable only across backend transfers within that same physical gateway connection; disconnect, ended link and relevant security restrictions invalidate it. It is not a transferable credential or target permission.
- There is no separate pass issuance, secret delivery, replacement or consumption API/table. Web confirmation still uses its existing single-use challenge.
- Each admission result is bound to its connection/target/transfer/sequence. Exact transport replay cannot extend validity or return an obsolete ALLOW; a new transfer requires a new evaluation. Lost replies are reconciled against current state/new admission, never assumed to mean physical arrival.
- Admission decision validity is an explicit required setting when the implementation is enabled; no production duration is selected here. The existing finite registered-connection lifetime is not extended by requesting admission. Gameplay liveness/arrival/physical commit and revocation coordination remain separately gated.

This supersedes only the Join Pass requirement in ADR-0011/ADR-0019 and corresponding earlier gateway drafts. Exclusive offline ownership, per-new-connection browser confirmation, standard offline UUID/save behavior and fresh per-target authorization remain unchanged. See [W09-D](../minecraft-gateway/direct-minecraft-admission-contract.md).
