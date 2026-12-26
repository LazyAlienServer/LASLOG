package org.las.log.project;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.PageParameters;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.CandidateSearch;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Collaboration projections only. Management and invitation decisions stay in their owners. */
public final class ProjectRosterService {
    public enum Role {
        OWNER,
        ADMINISTRATOR,
        MEMBER
    }

    private static final Role[] ROLES = Role.values();

    public record Counts(long total, long owners, long administrators, long members) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Participant(
            UUID principalId,
            String displayName,
            String handle,
            boolean hasAvatar,
            Role role,
            Instant joinedAt,
            Long assignedTasks,
            Long completedTasks,
            long creditedWorks) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Roster(
            UUID projectId, Counts counts, List<Participant> items, String nextCursor) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Label(String displayName, String handle) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record InviteeBrief(
            UUID invitationId,
            UUID projectId,
            String invitationRevision,
            Instant issuedAt,
            Instant expiresAt,
            String name,
            String projectType,
            String businessStatus,
            String summary,
            long memberCount,
            List<Label> owners,
            boolean moreOwners,
            Label inviter,
            UUID coverId) {}

    private final ProjectTaskAccess access;
    private final ProjectAuthority authority;
    private final ProjectMembershipService membership;
    private final ProjectTaskMapper tasks;
    private final ProjectRosterMapper rows;
    private final ProjectRosterCredits credits;
    private final ProtectedCursor cursors;
    private final ProjectMediaDocuments media;
    private final TimeAuthority time;

    ProjectRosterService(
            ProjectTaskAccess access,
            ProjectAuthority authority,
            ProjectMembershipService membership,
            ProjectTaskMapper tasks,
            ProjectRosterMapper rows,
            ProjectRosterCredits credits,
            ProtectedCursor cursors,
            ProjectMediaDocuments media,
            TimeAuthority time) {
        this.access = access;
        this.authority = authority;
        this.membership = membership;
        this.tasks = tasks;
        this.rows = rows;
        this.credits = credits;
        this.cursors = cursors;
        this.media = media;
        this.time = time;
    }

    public Roster roster(
            EntryActor actor, UUID project, Role role, String q, PageParameters input) {
        var search = CandidateSearch.of(q);
        return access.run(
                actor,
                false,
                caller -> {
                    var proof = authority.requireRead(caller.facts(), project, false);
                    var parent = proof.access().project();
                    if (parent.deletionExecuting() || tasks.suppressed(project)) missing();
                    var binding =
                            new ProtectedCursor.Context(
                                    "PROJECT_COLLABORATION_ROSTER",
                                    caller.id(),
                                    actor.login().loginId(),
                                    caller.generation(),
                                    "PROJECT:" + project,
                                    (role == null ? "" : role.name()) + ":" + search.filter(),
                                    "ROLE_PRINCIPAL_ASC",
                                    input.limit());
                    var cursor =
                            input.cursor() == null
                                    ? cursors.first(binding)
                                    : cursors.read(binding, input.cursor());
                    var at = access.now();
                    var page =
                            rows.page(
                                    project,
                                    at,
                                    search,
                                    role == null ? null : role.ordinal(),
                                    rank(cursor),
                                    cursor.lastId(),
                                    input.limit() + 1);
                    var totals = page.getFirst(); // The aggregate produces a row even if the filter
                    // has no matches.
                    if (totals.termDeadline() != null) access.before(totals.termDeadline());
                    String next = null;
                    if (page.size() > input.limit()) {
                        page = page.subList(0, input.limit());
                        var last = page.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        cursor,
                                        last.rank().toString(),
                                        last.principalId());
                    }
                    List<UUID> principals =
                            page.stream()
                                    .map(ProjectRosterMapper.Row::principalId)
                                    .filter(Objects::nonNull)
                                    .toList();
                    boolean showTasks = parent.projectType() != null && proof.access().member();
                    var taskCounts =
                            showTasks && !principals.isEmpty()
                                    ? taskCounts(project, principals)
                                    : Map.<UUID, ProjectRosterMapper.TaskCounts>of();
                    var creditCounts =
                            principals.isEmpty()
                                    ? Map.<UUID, Long>of()
                                    : credits.count(project, caller.facts(), principals, at);
                    var result = new ArrayList<Participant>(principals.size());
                    for (var row : page) {
                        if (row.principalId() == null) continue;
                        var count = taskCounts.get(row.principalId());
                        if (showTasks && count == null)
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        result.add(
                                new Participant(
                                        row.principalId(),
                                        row.displayName(),
                                        row.handle(),
                                        row.avatar(),
                                        ROLES[row.rank()],
                                        row.joinedAt(),
                                        count == null ? null : count.assigned(),
                                        count == null ? null : count.completed(),
                                        creditCounts.getOrDefault(row.principalId(), 0L)));
                    }
                    authority.recheckRead(caller.facts(), proof);
                    return new Roster(
                            project,
                            new Counts(
                                    totals.owners() + totals.administrators() + totals.members(),
                                    totals.owners(),
                                    totals.administrators(),
                                    totals.members()),
                            List.copyOf(result),
                            next);
                });
    }

    public InviteeBrief inviteeBrief(EntryActor actor, UUID invitation) {
        return pending(
                actor,
                invitation,
                scope -> {
                    var row = scope.invitation();
                    var project = scope.project();
                    var owners = new ArrayList<Label>(5);
                    Label inviter = null;
                    boolean moreOwners = false;
                    for (var person : rows.inviteeLabels(project.projectId(), row.issuerId())) {
                        var label = new Label(person.displayName(), person.handle());
                        if (person.kind().equals("INVITER")) inviter = label;
                        else if (owners.size() < 5) owners.add(label);
                        else moreOwners = true;
                    }
                    return new InviteeBrief(
                            row.invitationId(),
                            row.projectId(),
                            Long.toString(row.revision()),
                            row.issuedAt(),
                            row.expiresAt(),
                            project.name(),
                            project.projectType(),
                            project.businessStatus(),
                            project.summary(),
                            rows.activeCount(project.projectId()),
                            List.copyOf(owners),
                            moreOwners,
                            inviter,
                            media.coverReference(project.projectId()));
                });
    }

    public <T> T inviteeCover(
            EntryActor actor,
            UUID invitation,
            String revision,
            UUID cover,
            Function<ProjectMediaService.Read, T> read) {
        return pending(
                actor,
                invitation,
                scope -> {
                    var row = scope.invitation();
                    if (!Long.toString(row.revision()).equals(revision))
                        throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
                    var current = media.currentCover(scope.project().projectId(), cover);
                    return read.apply(
                            new ProjectMediaService.Read(
                                    row.principalId(), current, scope.deadline(), time.proof()));
                });
    }

    private <T> T pending(
            EntryActor actor,
            UUID invitation,
            Function<ProjectMembershipService.PendingInvitee, T> read) {
        return membership.readPendingInvitee(
                actor,
                invitation,
                scope -> {
                    if (tasks.suppressed(scope.project().projectId()))
                        throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
                    return read.apply(scope);
                });
    }

    private Map<UUID, ProjectRosterMapper.TaskCounts> taskCounts(
            UUID project, List<UUID> principals) {
        var result = new HashMap<UUID, ProjectRosterMapper.TaskCounts>();
        for (var count : rows.taskCounts(project, principals))
            result.put(count.principalId(), count);
        return result;
    }

    private static Integer rank(ProtectedCursor.Page next) {
        if (next.lastTime() == null) return null;
        return switch (next.lastTime()) {
            case "0" -> 0;
            case "1" -> 1;
            case "2" -> 2;
            default -> throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        };
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }
}
