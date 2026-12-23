package org.las.log.project;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectRoleAccess.Context;

/** Read models for role governance, with the same actor-bound cursors and final scope check. */
public final class ProjectRoleQueries {
    private final ProjectRoleMapper roles;
    private final ProjectRoleAccess authority;
    private final ProtectedCursor cursors;
    private final String issuer;

    ProjectRoleQueries(
            ProjectRoleMapper roles,
            ProjectRoleAccess authority,
            ProtectedCursor cursors,
            String issuer) {
        this.roles = roles;
        this.authority = authority;
        this.cursors = cursors;
        this.issuer = issuer;
    }

    public record Role(
            UUID roleId,
            UUID projectId,
            String name,
            boolean administratorAssignable,
            boolean retired,
            String revision,
            List<String> capabilities) {}

    public record AdministratorRole(UUID projectId, String revision, List<String> capabilities) {}

    public record Assignment(
            UUID assignmentId,
            UUID projectId,
            UUID principalId,
            UUID roleId,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt,
            String revision) {}

    public record Capability(
            String key, String classification, boolean implemented, boolean assignable) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    private static final List<String> OWNER_CAPABILITIES =
            List.of(
                    "project.role_definition.manage",
                    "project.administrator.manage",
                    "project.owner.manage",
                    "project.visibility.manage",
                    "project.visitor_admission.manage",
                    "project.lifecycle.archive",
                    "project.lifecycle.restore",
                    "project.deletion.request",
                    "project.deletion.cancel",
                    "project.work.deletion.request",
                    "project.work.deletion.cancel");

    public List<Capability> capabilities(EntryActor actor, UUID project) {
        return authority.read(
                actor,
                c -> {
                    authority.authorize(c, project, false, false);
                    var result = new ArrayList<Capability>();
                    for (String key : OWNER_CAPABILITIES)
                        result.add(
                                new Capability(
                                        key,
                                        "OWNER_RESERVED",
                                        org.las.log.authorization.CapabilityCatalog.require(key)
                                                .implemented(),
                                        false));
                    for (String key : ProjectRoleWriteRules.ADMINISTRATOR_CAPABILITIES)
                        result.add(
                                new Capability(
                                        key,
                                        ProjectRoleWriteRules.WORK_CAPABILITIES.contains(key)
                                                ? "ORDINARY"
                                                : "DELEGABLE_ADMIN",
                                        true,
                                        true));

                    for (String key : List.of("project.deletion.hold", "project.suspension.manage"))
                        result.add(
                                new Capability(
                                        key,
                                        "OWNER_RESERVED",
                                        org.las.log.authorization.CapabilityCatalog.require(key)
                                                .implemented(),
                                        false));
                    result.sort(Comparator.comparing(Capability::key));
                    authority.authorize(c, project, false, false);
                    return List.copyOf(result);
                });
    }

    public Page<Role> roles(EntryActor actor, UUID project, Integer requested, String cursor) {
        int limit = limit(requested);
        return authority.read(
                actor,
                c -> {
                    var scope = authority.authorize(c, project, false, false);
                    var binding = binding(c, project, "PROJECT_ROLES", "ROLE_ASC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            roles.roles(
                                    project,
                                    !scope.owner() && !ProjectRoleAccess.platform(c),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next = cursors.next(binding, page, "ROLE", rows.getLast().roleId());
                    }
                    var capabilities = new HashMap<UUID, List<String>>();
                    if (!rows.isEmpty())
                        for (var grant :
                                roles.pageCapabilities(
                                        project,
                                        rows.stream().map(ProjectRoleMapper.Role::roleId).toList()))
                            capabilities
                                    .computeIfAbsent(grant.roleId(), ignored -> new ArrayList<>())
                                    .add(grant.capability());
                    var result =
                            rows.stream()
                                    .map(
                                            row ->
                                                    view(
                                                            row,
                                                            capabilities.getOrDefault(
                                                                    row.roleId(), List.of())))
                                    .toList();
                    authority.authorize(c, project, false, false);
                    return new Page<>(result, next);
                });
    }

    public Role role(EntryActor actor, UUID project, UUID id) {
        return authority.read(
                actor,
                c -> {
                    var scope = authority.authorize(c, project, false, false);
                    var row = authority.role(project, id);
                    if (!scope.owner()
                            && !ProjectRoleAccess.platform(c)
                            && (!row.administratorAssignable() || row.retired()))
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    var result = view(row);
                    authority.authorize(c, project, false, false);
                    return result;
                });
    }

    public AdministratorRole administratorRole(EntryActor actor, UUID project) {
        return authority.read(
                actor,
                c -> {
                    var scope = authority.authorize(c, project, true, false);
                    var result =
                            new AdministratorRole(
                                    project,
                                    Long.toString(scope.project().managementVersion()),
                                    List.copyOf(roles.capabilities(project, null)));
                    authority.authorize(c, project, true, false);
                    return result;
                });
    }

    public Page<ProjectRoleAssignmentRow> assignments(
            EntryActor actor,
            UUID project,
            boolean administrator,
            Integer requested,
            String cursor) {
        int limit = limit(requested);
        return authority.read(
                actor,
                c -> {
                    var scope = authority.authorize(c, project, administrator, false);
                    var binding =
                            binding(
                                    c,
                                    project,
                                    administrator ? "PROJECT_ADMINS" : "PROJECT_ROLE_ASSIGNMENTS",
                                    "CREATED_DESC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    Instant last = parse(page.lastTime());
                    var rows =
                            roles.assignmentSummaries(
                                    project,
                                    administrator,
                                    !scope.owner() && !ProjectRoleAccess.platform(c),
                                    c.caller().id(),
                                    authority.now(),
                                    last,
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var end = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        end.createdAt().toString(),
                                        end.assignmentId());
                    }
                    authority.authorize(c, project, administrator, false);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    public Assignment assignment(EntryActor actor, UUID project, boolean administrator, UUID id) {
        return authority.read(
                actor,
                c -> {
                    var scope = authority.authorize(c, project, administrator, false);
                    var row = authority.assignment(project, id, administrator);
                    authority.assignmentAudience(c, scope, row, administrator);
                    var result = view(row);
                    authority.authorize(c, project, administrator, false);
                    return result;
                });
    }

    public Page<ProjectRoleAssignmentTarget> assignmentTargets(
            EntryActor actor, UUID project, Integer requested, String cursor, String q) {
        var search = org.las.log.authorization.CandidateSearch.of(q);
        int limit = limit(requested);
        return authority.read(
                actor,
                c -> {
                    var scope = authority.authorize(c, project, false, true);
                    var binding =
                            new ProtectedCursor.Context(
                                    "PROJECT_ROLE_ASSIGNMENT_TARGETS",
                                    c.caller().id(),
                                    c.actor().login().loginId(),
                                    c.generation(),
                                    "PROJECT:" + project,
                                    (scope.owner() ? "OWNER:" : "DELEGATED:") + search.filter(),
                                    "PRINCIPAL_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            roles.assignmentTargets(
                                    project,
                                    issuer,
                                    !scope.owner(),
                                    c.caller().id(),
                                    authority.now(),
                                    search,
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next =
                                cursors.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    authority.authorize(c, project, false, true);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    private Role view(ProjectRoleMapper.Role row) {
        return view(row, roles.capabilities(row.projectId(), row.roleId()));
    }

    private static Role view(ProjectRoleMapper.Role row, List<String> capabilities) {
        return new Role(
                row.roleId(),
                row.projectId(),
                row.name(),
                row.administratorAssignable(),
                row.retired(),
                Long.toString(row.revision()),
                List.copyOf(capabilities));
    }

    private static Assignment view(ProjectRoleMapper.Assignment row) {
        return new Assignment(
                row.assignmentId(),
                row.projectId(),
                row.principalId(),
                row.roleId(),
                row.createdAt(),
                row.expiresAt(),
                row.endedAt(),
                Long.toString(row.revision()));
    }

    private ProtectedCursor.Context binding(
            Context c, UUID project, String purpose, String order, int limit) {
        return new ProtectedCursor.Context(
                purpose,
                c.caller().id(),
                c.actor().login().loginId(),
                c.generation(),
                "PROJECT:" + project,
                "",
                order,
                limit);
    }

    private static int limit(Integer requested) {
        int result = requested == null ? 20 : requested;
        if (result < 1 || result > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return result;
    }

    private static Instant parse(String value) {
        try {
            return value == null ? null : Instant.parse(value);
        } catch (DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }
}
