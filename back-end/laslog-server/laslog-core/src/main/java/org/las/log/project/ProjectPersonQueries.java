package org.las.log.project;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.profile.ProfileDirectory.CommunityScope;
import org.las.log.time.TimeAuthority;

/** Project contributions for the target pinned by the community profile transaction. */
public final class ProjectPersonQueries {
    public record PersonProject(
            UUID projectId,
            String name,
            String lifecycle,
            String projectType,
            String businessStatus,
            String relationship,
            Instant activityAt) {}

    public record PersonTotals(long projects, long postLikes) {}

    private final ProjectMapper mapper;
    private final TimeAuthority time;
    private final ProtectedCursor cursor;

    public ProjectPersonQueries(ProjectMapper mapper, TimeAuthority time, ProtectedCursor cursor) {
        this.mapper = mapper;
        this.time = time;
        this.cursor = cursor;
    }

    public PersonTotals profileTotals(CommunityScope scope) {
        var totals =
                stablePersonTotals(
                        mapper,
                        time,
                        scope.viewer(),
                        scope.person(),
                        scope.platformReviewer(),
                        true);
        return new PersonTotals(totals.projects(), totals.postLikes());
    }

    static ProjectMapper.PersonTotals stablePersonTotals(
            ProjectMapper mapper,
            TimeAuthority time,
            UUID viewer,
            UUID person,
            boolean platformReviewer,
            boolean includePosts) {
        var totals =
                mapper.personTotals(
                        viewer,
                        person,
                        platformReviewer,
                        includePosts,
                        time.instant().truncatedTo(ChronoUnit.MICROS));
        if (totals.authorityUntil() != null) time.before(totals.authorityUntil());
        if (!totals.equals(
                mapper.personTotals(
                        viewer,
                        person,
                        platformReviewer,
                        includePosts,
                        time.instant().truncatedTo(ChronoUnit.MICROS))))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return totals;
    }

    public List<PersonProject> profilePreview(CommunityScope scope) {
        var filter = new ProjectMapper.PersonFilter(null, null, null, null);
        return stablePersonProjects(scope, filter, null, null, null, 3).stream()
                .map(ProjectPersonQueries::personProject)
                .toList();
    }

    public ProjectQueryService.Page<PersonProject> profileProjects(
            CommunityScope scope,
            String lifecycle,
            String type,
            String status,
            String relationship,
            Integer requested,
            String token) {
        if (lifecycle != null && !Set.of("ACTIVE", "ARCHIVED").contains(lifecycle)
                || !validFilter(type, ProjectProfileService.TYPES)
                || !validFilter(status, ProjectProfileService.STATUSES)
                || relationship != null
                        && !Set.of("OWNER", "ADMINISTRATOR", "MEMBER").contains(relationship))
            invalid();
        int limit = limit(requested);
        var filter = new ProjectMapper.PersonFilter(lifecycle, type, status, relationship);
        var login = scope.actor().login();
        var binding =
                new ProtectedCursor.Context(
                        "PROFILE_PROJECTS",
                        scope.viewer(),
                        login.loginId(),
                        login.processGeneration(),
                        scope.person().toString(),
                        part(lifecycle)
                                + "|"
                                + part(type)
                                + "|"
                                + part(status)
                                + "|"
                                + part(relationship),
                        "LIFECYCLE_ACTIVITY_DESC",
                        limit);
        var position = token == null ? cursor.first(binding) : cursor.read(binding, token);
        var after = position.lastTime() == null ? null : position.lastTime().split("\\|", 2);
        var rows =
                stablePersonProjects(
                        scope,
                        filter,
                        after == null ? null : after[0],
                        after == null ? null : Instant.parse(after[1]),
                        position.lastId(),
                        limit + 1);
        String next = null;
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
            var last = rows.getLast();
            next =
                    cursor.next(
                            binding,
                            position,
                            last.lifecycle() + "|" + last.activityAt(),
                            last.projectId());
        }
        return new ProjectQueryService.Page<>(
                rows.stream().map(ProjectPersonQueries::personProject).toList(), next);
    }

    private List<ProjectMapper.WorkspaceRow> stablePersonProjects(
            CommunityScope scope,
            ProjectMapper.PersonFilter filter,
            String afterLifecycle,
            Instant after,
            UUID afterId,
            int limit) {
        var selected =
                mapper.personProjects(
                        scope.viewer(),
                        scope.person(),
                        scope.platformReviewer(),
                        filter,
                        now(),
                        afterLifecycle,
                        after,
                        afterId,
                        limit);
        if (selected.isEmpty()) return selected;
        var ids = selected.stream().map(ProjectMapper.WorkspaceRow::projectId).toList();
        if (mapper.lockWorkspaceProjects(ids).size() != ids.size()) unavailable();
        if (!selected.equals(
                mapper.personProjects(
                        scope.viewer(),
                        scope.person(),
                        scope.platformReviewer(),
                        filter,
                        now(),
                        afterLifecycle,
                        after,
                        afterId,
                        limit))) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        for (var row : selected)
            if (row.authorityUntil() != null) time.before(row.authorityUntil());
        return selected;
    }

    private static PersonProject personProject(ProjectMapper.WorkspaceRow row) {
        return new PersonProject(
                row.projectId(),
                row.name(),
                row.lifecycle(),
                row.projectType(),
                row.businessStatus(),
                row.relationship(),
                row.activityAt());
    }

    private static String part(String value) {
        return value == null ? "" : value;
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static boolean validFilter(String value, Set<String> options) {
        return value == null || value.equals("UNCLASSIFIED") || options.contains(value);
    }

    private static int limit(Integer n) {
        int value = n == null ? 20 : n;
        if (value < 1 || value > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value;
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
