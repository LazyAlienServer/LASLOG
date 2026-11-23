# Archived LASLOG implementation

The previous `front-end/` and `back-end/` implementations were moved here on 2026-10-01 at the user's request. They are reference code, not the active V1 applications. The user confirmed that there is no old LASLOG business data to migrate; V1 starts with new data.

Whole directories are preserved, including local ignored files and any nested metadata. Do not run these archived apps against their remote default services. Their existing configuration, credentials, local password model and UUID/permission arrays are not V1 authority.

These are **local, untracked snapshots**, excluded from the new source baseline because they can include old credentials and workstation state. Only this README is versioned under `backup/`. The former tracked implementation remains available in Git history, including commit `df6e4de`; a fresh checkout does not reproduce the local archive. Repository cleanup preserves the local snapshots rather than deleting or republishing their contents. Git history is not rewritten by this cleanup.

Current requirements are under [specifications](../specs/README.md); task procedures are under [guides](../docs/README.md). The active backend is `../back-end/laslog-server/` and the active Nuxt frontend is `../front-end/`. Archiving source does not authorize deleting or moving Minecraft game saves or changing SSO/Velocity deployments.
