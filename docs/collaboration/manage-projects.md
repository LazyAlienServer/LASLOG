# Manage projects

[简体中文](../zh-CN/collaboration/manage-projects.md) · [Collaboration overview](use-collaboration.md)

Use your own current LAS LOG session. Active platform members can create projects unless restricted. Visitors cannot create or join them and can read only where admission and grants allow.

## Use the browser pages

1. Open `/projects`, choose a relationship filter, and explicitly load the first or next page. The list shows project references and states; open an exact project to read its current authorized profile.
2. Choose **Create a collaboration project** and check your eligibility before supplying a name, optional summary and confirmation. Keep the exact project reference from the receipt; on conflict, refusal, or uncertainty reread instead of resubmitting blindly.
3. Open `/me/projects` for your own targeted invitations and explicitly respond. In `/manage/projects`, first select a project and inspect current governance and authority, then use only the available membership, role, owner or lifecycle controls. Visibility is not write permission. Follow the exact state/version and confirmation and do not use platform intervention to bypass an ordinary refusal.

Sign-in and recent-password verification return to the workspace (`/workspace`). Reopen the project page and inspect the exact current project, version and authority again. No pending action is saved or replayed.

## Integrate through the API

1. Check `GET /api/v1/me/project-creation`, then create via `POST /api/v1/projects` if eligible. Keep the returned project ID. For an existing project, fetch `GET /api/v1/projects/{project}` and its `/authority` and `/governance` views as permitted.
2. To invite a member, use `POST /api/v1/projects/{project}/member-invitations` as an authorized manager. The recipient reads `GET /api/v1/me/project-invitations` and explicitly responds via `POST /api/v1/me/project-invitations/{invitation}/response`. Verify the resulting membership through the project's member view; an outstanding invitation is not membership.
3. Use the project's `/visibility` and `/visitor-admission` routes for separate decisions. Member-visible content does not confer project membership; visitor reading requires admission and a matching grant. Project ownership and role assignments are separate from membership and use their own governance routes.
4. Before removing a member, read `GET /api/v1/projects/{project}/members/{principal}/removal-impact`. Check target and owner protections before submitting the confirmed removal. Archive, suspension and delayed permanent deletion are separate states; verify the specific state rather than treating disappearance as deletion.

Use exact IDs, current revisions and route-specific confirmation, CSRF and recent password where required. After a conflict, reload and re-evaluate. After a lost membership-operation response, check `GET /api/v1/me/project-operations/by-key` with the original key before making another change. See [platform governance](../administration/platform-governance.md) for independent visitor grants.

## Related specifications

- [Project management](../../specs/collaboration/project-management.md)
- [Project visibility](../../specs/collaboration/project-visibility.md)
