---
status: accepted
---

# Audit Minecraft access with minimal source signals

LAS LOG permits one SSO principal to authorize multiple concurrent offline Minecraft connections, so every challenge, decision, and resulting connection is audited independently. Gateway and browser network observations plus a random browser-session marker may be recorded as anomaly signals, but they do not establish device identity and a mismatch never denies access by itself.

## Considered Options

- Treating an IP address as a device identifier was rejected because shared networks, mobile addressing, IPv6, proxies, and VPNs make the inference unreliable.
- Hardware fingerprinting was rejected because it is invasive, unstable, and still spoofable.
- Keeping no connection evidence was rejected because concurrent access, stolen accounts, shared passes, and ban evasion would be difficult to investigate.

## Consequences

- Each record identifies the SSO subject,server,gateway connection,premium/offline mode,observed UUID/name,decision/reason,non-secret challenge/operation reference,connection times and known disconnect reason. Passwords,cookies,complete links and bearer credentials are never logged. ADR-0035 removes pass references from new direct admissions.
- Full IP addresses are access-restricted and retained for at most 30 days. Access records, random browser-session markers, and minimized network characteristics are retained for 90 days; confirmed security incidents retain their necessary evidence for two years.
- Source signals support account-session views, anomaly detection, user notification, and investigation, but do not silently become authorization rules.
- Users may view and end their own Minecraft connections. Server administrators may view and end connections only within their server and must provide an audited reason; platform administrators may act across servers.
- LAS LOG imposes no fixed per-account concurrency limit and does not automatically ban unusual concurrency. Confirmation/admission requests have explicit operational limits;new sources and abnormal concurrency produce notifications/alerts at configured thresholds.
