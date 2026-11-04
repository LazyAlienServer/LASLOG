---
status: accepted
---

# Keep editable presentation fields in LAS LOG

The user selected two optional self-service fields: a display name limited to64 Unicode code points and a plain-text biography limited to500 code points. LASLOG owns them separately from immutable `(issuer,subject)`, mutable SSO login name, Minecraft identities and all authority. W05-F exposes only the current onboarded principal's profile through the BFF.

## Consequences

- Optional blank values canonicalize to null; surrounding Unicode whitespace is removed and biography line endings normalize to LF. Unpaired surrogates, forbidden controls and over-limit text reject. HTML/Markdown is never interpreted.
- Profile access requires current identity/login/epoch/SSO eligibility and no platform suspension. Ordinary own text edits need no password step-up; they cannot target another principal or change entry/roles.
- Exact strong ETag/If-Match and shared profile revision prevent lost updates and conflict with intervening governance. A stale save does not silently overwrite or retry; the user reviews a fresh version.
- Audit records self-edit fact/outcome/time without old/new personal text snapshots or hashes. Data remains private to the own-profile API; account-deletion/retention execution remains an owning lifecycle task.
- SSO remains the source of account identity and loginUsername. LASLOG neither copies those values as defaults nor creates a public user search. Avatar, contact details, public audience and profile history remain separate product choices.

## Local delivery evidence

[W05-F](../w05-profile-contract.md) adds V15 optional text/time, public API versioned response/current-owner authorization and a Nuxt editor. PostgreSQL/BFF/browser checks cover no automatic entry, Unicode bounds, same-version writes, governance conflict, expiry/audit rollback, strict input types, escaped rendering, clearing and memory-only draft handling. Real SSO/TLS and whole-domain account deletion remain open; local tests are not production deployment.
