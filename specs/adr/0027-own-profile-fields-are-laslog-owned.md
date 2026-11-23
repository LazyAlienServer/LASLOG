---
status: accepted
---

# Keep editable presentation fields in LAS LOG

LASLOG owns the optional display name (64 Unicode code points), plain-text biography (500), optional uploaded avatar and separately held QQ contact. None alters immutable `(issuer,subject)`, mutable SSO login name, Minecraft identities or any authority.

## Consequences

- Optional blank values canonicalize to null; surrounding Unicode whitespace is removed and biography line endings normalize to LF. Unpaired surrogates, forbidden controls and over-limit text reject. HTML/Markdown is never interpreted.
- Profile access requires current identity/login/epoch/SSO eligibility and no platform suspension. An onboarded member can read eligible profiles' display name, biography and avatar by known LASLOG reference. An onboarded visitor may read only another profile's avatar. There is no anonymous profile or hide-biography switch. Own edits require no password step-up and cannot target another principal or change entry/roles.
- Exact strong ETag/If-Match and shared profile revision prevent lost updates and conflict with intervening governance. A stale save does not silently overwrite or retry; the user reviews a fresh version.
- QQ is a self-reported member contact number, not a verified identity. First member entry and visitor promotion require it (existing saved value can be reused); legacy members are prompted to add it without re-redemption or blocking other edits, and visitors are exempt. Only the owner and current platform contact managers may see it; the latter must explicitly request it with a reason and originating-login recent password, with minimal committed audit evidence.
- Audit records facts/outcomes without personal values, image bytes, hashes or the contact reason text. Trusted terminal suppression removes stored profile data; demotion and suspension only restrict access. Public lookup, remote images and profile history are out of scope. See the [profile contract](../platform/profile-contract.md).

## Historical V15 delivery evidence

[W05-F](../platform/profile-contract.md) introduced V15 optional text/time, a versioned own-profile BFF API and a Nuxt editor. Historical PostgreSQL/BFF/browser checks cover no automatic entry, Unicode bounds, same-version writes, governance conflict, expiry/audit rollback, strict input types, escaped rendering, clearing and memory-only draft handling. This does not establish V71 acceptance, real SSO/TLS or production deployment.
