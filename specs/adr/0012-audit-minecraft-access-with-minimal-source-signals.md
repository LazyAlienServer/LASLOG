---
status: accepted
---

# Audit Minecraft access with minimal source signals

LAS LOG permits one SSO principal to authorize multiple concurrent offline Minecraft connections, so every challenge, decision, and resulting connection is audited independently. Gateway and browser network observations plus a random browser-session marker may be recorded as anomaly signals, but they do not establish device identity and a mismatch never denies access by itself.

V69's [owning source contract](../minecraft-gateway/minecraft-network-source-contract.md) records authenticated exact PreLogin observations only. DIRECT requires proxy protocol disabled and the actual socket and player peer equal; TRUSTED_PROXY requires enabled protocol, an independently verified listener trust boundary, exact physical socket allowlist and a distinct forwarded player peer. Keep it disabled if those facts cannot be established. Only an isolated DIRECT event was witnessed, not production forwarding trust.

## Considered Options

- Treating an IP address as a device identifier was rejected because shared networks, mobile addressing, IPv6, proxies, and VPNs make the inference unreliable.
- Hardware fingerprinting was rejected because it is invasive, unstable, and still spoofable.
- Keeping no connection evidence was rejected because concurrent access, stolen accounts, shared passes, and ban evasion would be difficult to investigate.

## Consequences

- Each record identifies the SSO subject,server,gateway connection,premium/offline mode,observed UUID/name,decision/reason,non-secret challenge/operation reference,connection times and known disconnect reason. Passwords,cookies,complete links and bearer credentials are never logged. ADR-0035 removes pass references from new direct admissions.
- Full IP addresses are access-restricted and retained for at most 30 days. Access records, random browser-session markers, and minimized network characteristics are retained for 90 days. The 2026-11-18 [V1 scope decision](0031-use-fixed-shared-retention-and-bounded-audit-export.md) supersedes the former incident-evidence extension: V1 has no promotion or manual extension to a two-year incident deadline. Investigation reads do not renew these fixed source deadlines.
- Source signals support account-session views, anomaly detection, user notification, and investigation, but do not silently become authorization rules.
- Users may view and end their own Minecraft connections. Server administrators may view and end connections only within their server and must provide an audited reason; platform administrators may act across servers.
- LAS LOG imposes no fixed per-account concurrency limit and does not automatically ban unusual concurrency. Confirmation/admission requests have explicit operational limits;new sources and abnormal concurrency produce notifications/alerts at configured thresholds.
