# W05-F Own LASLOG Profile

- Date: 2026-10-13
- Status: V15 persistence, opt-in BFF and own-profile editor verified locally; scoped visitor and real external/lifecycle acceptance remain open
- User-confirmed fields: optional display name (64 Unicode code points) and plain-text biography (500 code points)
- Rules: `profile.self.read/update` baseline, [ADR-0027](adr/0027-own-profile-fields-are-laslog-owned.md), [onboarding](platform-onboarding.md), current SSO/login/platform restrictions

## Ownership, fields and API

Only an existing onboarded visitor/member may read/edit their own LASLOG profile. The BFF derives issuer/subject/login; no target/principal/role field is accepted. Unentered identity returns403 without creating a principal/profile. Suspended, terminal, SSO-denied, stale-epoch or ended login cannot use the API. Recovery authority is not profile entry. No recent-password requirement for ordinary own text edits. This does not change SSO loginUsername, immutable subject, Minecraft identity, membership/admin assignments, other profiles or public presentation.

`displayName` and `bio` are optional independent LASLOG text. Blank/Unicode-whitespace-only input canonicalizes to null, surrounding Unicode whitespace is removed, bio CRLF/CR canonicalizes to LF. Display name forbids ISO control characters; bio permits LF only among ISO controls. Unpaired UTF-16 surrogate input rejects. Length counts Unicode code points after normalization, not UTF-16 units/bytes. No HTML/Markdown parsing, remote fetch or URL/image upload; ordinary angle-bracket text is stored and Vue renders it as escaped text. Both fields are replaceable/clearable; names are neither unique nor identity/authorization keys.

- GET `/api/v1/me/profile` → stable `{data:{principalId,displayName,bio,enteredAt,updatedAt,revision}}`, `ETag: "v<revision>"`, no-store, varying requestId omitted from body and available through `X-Request-Id`.
- PUT `/api/v1/me/profile` with `If-Match` and `{displayName,bio,confirmed:true}` → same stable view/updated ETag. Both editable fields must be present and may be null; confirmation is required, unknown fields reject. No target ID/issuer/subject fields.

Missing If-Match428, mismatched/weak/wildcard version412 `VERSION_CONFLICT`, invalid text422 `VALIDATION_FAILED`, malformed/coerced/missing/extra fields400. Exact strong revision follows existing ResourceVersion; revision is decimal string. Identical normalized text is an authorized no-op after version check, keeps revision/time and creates no duplicate success event. Every real text change increments the shared profile revision once and writes updatedAt; concurrent same-version writers commit at most one. Governance/demotion also advances this revision and makes a stale editor conflict.

## Transactions, privacy and UI

V15 appends nullable display_name/bio/profile_updated_at with no profile backfill, invented SSO alias, legacy-data migration or external identity copy. Current account query outside locks → locked epoch/complete observation → BFF marker/sid/login/epoch → shared platform gate → own profile row (`FOR UPDATE` for edits) → version/CAS text/update time/audit. SSO/login deadlines recheck after completed work; expiry/audit failure rolls back data and revision. Platform reductions use the exclusive gate. Audit contains stable actor/action/profile reference/time/reason only, never old/new displayName/bio/body/hash; evidence retains90days. Native/JVM record toString methods redact personal text. No notification or full-text audit snapshot for self edits. Governed retention/deletion remains owning lifecycle work.

Workspace exposes explicit load/edit/save. Own fields remain separate from SSO username/UUID, character counts use code points, optional fields clear to null. Draft is component memory only, never URL/storage. Save obtains fresh CSRF and sends one PUT with checked ETag; no autosave/automatic retry. Conflict preserves draft and clears checked version, requiring explicit reload before review/resubmission; unavailable is not an empty profile. Success reports saved/no-op state and updates checked version. End/unmount clears personal data/rejects late result. Plain text output uses Vue escaping; mobile/large text and keyboard labels/focus remain usable.

Scoped visitor/owning-resource permissions, public profile audience/avatar/contact fields, future-domain lifecycle/game and real SSO/TLS remain separate. Display name gives no role or account lookup capability.

## Executed evidence — 2026-10-13

**186 normal +105 SDK adapters +58 BFF +7 host =356 tests, zero failures/errors/skips;306 PostgreSQL +6 real Linux native cases**. F adds12 PG profile/upgrade cases,3 Unicode normalization JVM cases and3 BFF/PG cases over E338. V14→V15 preserves prior member/suspension/revision and adds only null text/time; no profile/identity seed or prior migration modification. Ordinary/host packaging and POM-only opt-in BFF/hash/version checks pass.

Cases cover unentered refusal/no creation, visitor edit without password/role, normalized no-op/clearing, Unicode supplementary exact bounds, literal markup storage, audit text omission/redacted records, distinct-account/verified-login ownership, suspended/terminal/denied/logout/outage/epoch refusal, same-version concurrent writer, demotion revision conflict/text preservation, audit rollback and real profile-row lock expiry rolling back completed data/audit. BFF verifies stable body/no varying requestId/strong ETag and If-Match, Origin/CSRF, explicit fields/nulls, rejection of numeric text coercion and unknown identity fields, status mapping and unchanged SSO username/entry.

Frontend lint/type/static build and **46 unit +42 browser/HTTP** pass. F adds3 profile DTO/Unicode cases,1 typed-transport If-Match/response-metadata case and5 browser cases: explicit save/SSO separation, conflict preserved draft/no retry, mobile codepoint limit, escaped markup/clear-to-null, outage/ETag mismatch not empty. Fixed cached Chromium selected externally; workstation paths are not committed. Real SSO/HTTPS/whole-domain lifecycle remains separate; no production profile edit/migration, SSO edit/startup or native-host provisioning occurred.
