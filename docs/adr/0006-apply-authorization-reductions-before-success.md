---
status: accepted
---

# Apply authorization reductions before reporting success

LAS LOG permits newly granted authority to take up to one minute to become usable, but a successful LAS LOG-owned revocation, scope reduction, or ban must prevent every new request from exercising the former authority. This asymmetric rule accepts a small usability delay for grants while refusing the security risk of stale local authority after access has been reduced; SSO-owned account-state changes follow the bounded cross-service propagation rule in ADR-0015.

## Considered Options

- Requiring every authorization decision to read authoritative storage was rejected because it would add latency, load, and a central availability dependency to every request.
- Allowing every change to rely only on a one-minute cache lifetime was rejected because a removed administrator could continue performing sensitive actions during that interval.

## Consequences

- Authorization caches may serve a newly granted assignment late, but never beyond one minute.
- Reductions actively invalidate affected cached authority and are not reported as successful until new requests can no longer use it.
- Assignment expiration is evaluated from its recorded end time and does not depend solely on cache expiry.
- Permanent deletion, ownership changes, and administrative-role grants recheck authoritative permission immediately before execution.
