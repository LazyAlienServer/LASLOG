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

    public record Assignment(
            UUID assignmentId,
            UUID projectId,
            UUID principalId,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt,
            String revision) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    public Page<ProjectRoleAssignmentRow> assignments(
            EntryActor actor, UUID project, Integer requested, String cursor) {
        int limit = limit(requested);
        return authority.read(
                actor,
                c -> {
                    authority.authorize(c, project, false);
                    var binding = binding(c, project, "PROJECT_ADMINS", "CREATED_DESC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    Instant last = parse(page.lastTime());
                    var rows = roles.assignmentSummaries(project, last, page.lastId(), limit + 1);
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
                    authority.authorize(c, project, false);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    public Assignment assignment(EntryActor actor, UUID project, UUID id) {
        return authority.read(
                actor,
                c -> {
                    authority.authorize(c, project, false);
                    var row = authority.assignment(project, id);
                    var result = view(row);
                    authority.authorize(c, project, false);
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
                    authority.authorize(c, project, true);
                    var binding =
                            new ProtectedCursor.Context(
                                    "PROJECT_ADMIN_ASSIGNMENT_TARGETS",
                                    c.caller().id(),
                                    c.actor().login().loginId(),
                                    c.generation(),
                                    "PROJECT:" + project,
                                    search.filter(),
                                    "PRINCIPAL_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            roles.assignmentTargets(
                                    project, issuer, search, page.lastId(), limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next =
                                cursors.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    authority.authorize(c, project, true);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    private static Assignment view(ProjectRoleMapper.Assignment row) {
        return new Assignment(
                row.assignmentId(),
                row.projectId(),
                row.principalId(),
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
