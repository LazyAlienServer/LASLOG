# Publish and acknowledge announcements

[简体中文](../zh-CN/collaboration/publish-announcements.md) · [Collaboration overview](use-collaboration.md)

Announcements are API-only in the current web app. Sign in to LAS LOG through an approved client. Use authority for the exact platform, server or project scope; a visible announcement is not evidence that you can manage it.

1. List `GET /api/v1/announcements` for the intended `scopeKind` and applicable `scopeId`. Authorized managers create a draft with `POST /api/v1/announcements`; keep the ID and inspect its `/authority` and `/draft` routes. Choose audience, expiry and acknowledgement requirements before publication. Attachments belong to the editable draft or correction draft, not an arbitrary published revision.
2. Use `POST /api/v1/announcements/{id}/commands` with the current version and `PUBLISH` to create the published revision. Read `GET /api/v1/announcements/{id}` as an intended reader to confirm scope, published revision and presentation. Draft saves do not publish. Corrections create a distinct revision; expiration, archive and withdrawal can remove presentation.
3. If acknowledgement is required, submit the displayed `revisionId` and `confirmed:true` through `POST /api/v1/announcements/{id}/acknowledgements`. Verify with `GET /api/v1/announcements/{id}/acknowledgements/self`. An old acknowledgement is not acknowledgement of corrected content.

Writes require the original idempotency key and current browser-session protections. On stale revision, re-read before confirming. On a lost response use `GET /api/v1/me/announcement-operations/by-key` with the original key. Withdrawn-content investigations are separately authorized, not ordinary reads.

## Related specifications

- [Announcement management](../../specs/collaboration/announcement-management.md)
