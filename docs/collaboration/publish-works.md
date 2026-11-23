# Publish works and manage files

[简体中文](../zh-CN/collaboration/publish-works.md) · [Collaboration overview](use-collaboration.md)

Works and their files are API-only in the current web app. Use your own LAS LOG session as an authorized personal owner or project work manager. For project-owned works, reading and managing follow project policy; personal works have their own visibility and visitor admission.

1. Create a draft via `POST /api/v1/works` with the correct owner type and project ID (null for personal). Read `GET /api/v1/works/{w}` and `GET /api/v1/works/{w}/authority`. Update current text through `PUT /api/v1/works/{w}/content` with the current work version and ETag. This is current content, not historical revision storage.
2. Upload each file with `POST /api/v1/works/{w}/files` as `application/octet-stream`, using the required `fileName`, `size`, `confirmed=true` query fields and original idempotency key. An accepted upload starts unused, not public. Use `GET /api/v1/works/{w}/files?view=MANAGEMENT` for inventory; attach download/cover purposes through `POST /api/v1/works/{w}/file-uses` and use permitted inline references in content. Do not share private inventory URLs as public files.
3. Set applicable visibility, then use `PUT /api/v1/works/{w}/lifecycle` with `PUBLISH`. Read back state, visible content and intended file access through a correctly authorized reader. Send attribution requests separately via `POST /api/v1/works/{w}/attribution-requests`; never count pending consent as accepted attribution.
4. For withdrawal or archival, use the corresponding lifecycle action. Permanent deletion has its own request and status; hiding content is not erasing a blob.

Use the exact current work or files revision required by each route and applicable confirmation/CSRF. Re-read after conflicts. If a write response disappears, query `GET /api/v1/me/work-operations/by-key` with the original key rather than uploading or publishing again.

## Related specifications

- [Work management](../../specs/collaboration/work-management.md)
