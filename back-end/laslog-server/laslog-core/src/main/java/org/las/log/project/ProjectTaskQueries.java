package org.las.log.project;

import static org.las.log.project.ProjectTaskAccess.*;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.*;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.NumberedPage;
import org.las.log.api.NumberedPageParameters;
import org.las.log.api.PageParameters;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.text.InputText;
import org.las.log.api.text.SearchTerms;
import org.las.log.authorization.CandidateSearch;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectTaskMapper.*;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceSource;

/** Current project and assignee views. Lists never read Markdown, checklists or edge bodies. */
public final class ProjectTaskQueries {
    public enum Priority {
        HIGH,
        NORMAL,
        LOW
    }

    public enum State {
        TODO,
        IN_PROGRESS,
        BLOCKED,
        COMPLETED
    }

    public enum Sort {
        PRIORITY,
        DEADLINE,
        CREATED,
        UPDATED
    }

    public enum BusinessStatus {
        ALL,
        PREPARING,
        IN_PROGRESS,
        PAUSED,
        COMPLETED
    }

    public enum OwnRelation {
        ASSIGNED,
        CREATED,
        COMPLETED_BY_ME
    }

    public enum Due {
        ANY,
        HAS_DEADLINE,
        NO_DEADLINE,
        OVERDUE
    }

    public enum Direction {
        PREREQUISITES,
        NEXT
    }

    public record TaskFilter(
            State state,
            Priority priority,
            UUID stageId,
            String q,
            Sort sort,
            BusinessStatus businessStatus,
            boolean includeArchived,
            OwnRelation relation,
            UUID projectId,
            Due due,
            boolean outstanding,
            boolean unassigned,
            boolean ungrouped,
            NumberedPageParameters page) {}

    public record Summary(
            UUID projectId,
            UUID taskId,
            UUID stageId,
            String title,
            Priority priority,
            State state,
            Instant deadline,
            Instant createdAt,
            Instant updatedAt,
            String businessStatus,
            String lifecycle,
            String projectName,
            String stageTitle,
            BoardActions actions) {}

    public record BoardActions(boolean canChangeState, boolean canComplete, boolean canReopen) {}

    public record SearchHit(
            UUID projectId, UUID taskId, String title, String projectName, State state, int rank) {}

    public record ProgressAuthority(
            UUID projectId,
            boolean canReadTasks,
            boolean canManageStages,
            boolean canChangeMode,
            boolean canCreateTask) {}

    public record TaskAuthority(
            UUID projectId,
            UUID taskId,
            boolean isCreator,
            boolean isAssigned,
            boolean canEdit,
            boolean canDelete,
            boolean canChangeState,
            boolean canComplete,
            boolean canReopen,
            boolean canClaim,
            boolean canExit,
            boolean canManageAssignments,
            boolean canEditChecklist,
            boolean canToggleChecklist,
            boolean canManageDependencies,
            List<ParticipantLabel> participants) {}

    public record Edge(UUID taskId, String title, State state) {}

    public record Participant(UUID principalId, boolean current) {}

    public record Detail(
            UUID projectId,
            UUID taskId,
            UUID stageId,
            UUID creatorId,
            String title,
            String description,
            Priority priority,
            State state,
            Instant deadline,
            Integer participantCap,
            Instant completedAt,
            UUID completedBy,
            String completionNote,
            Instant createdAt,
            Instant updatedAt,
            String revision,
            List<Participant> participants,
            List<Item> checklist,
            List<UUID> dependencies,
            @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean descriptionReferences,
            @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean completionReferences) {}

    public record Counts(long total, long completed, Integer percent) {}

    public record StageView(
            UUID stageId,
            String title,
            String description,
            int position,
            boolean primary,
            Instant completedAt,
            Counts tasks,
            @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean referenceContent) {}

    public record ProgressView(
            UUID projectId,
            String projectType,
            String revision,
            String mode,
            Integer manualPercent,
            Counts engineeringTasks,
            Integer overallPercent,
            UUID primaryStageId,
            Instant lastActivity,
            List<StageView> stages) {}

    public record PrimaryStage(UUID stageId, String title, Instant completedAt, Counts tasks) {}

    public record PrimaryProgress(
            UUID projectId,
            String projectType,
            Instant lastActivity,
            PrimaryStage primary,
            Counts engineeringTasks,
            Integer overallPercent) {}

    public record Versioned<T>(T body, String etag) {}

    public record ContentBody(
            String version, String markdown, List<ReferenceProjection> resources) {}

    record TaskRepresentation(List<Assignment> assignments, List<UUID> suppressed) {
        String tag(Task task) {
            var redaction = new StringBuilder(assignments.size() + 2);
            redaction.append(suppressed.contains(task.creatorId()) ? 'x' : 'a');
            redaction.append(
                    task.completedBy() != null && suppressed.contains(task.completedBy())
                            ? 'x'
                            : 'a');
            for (var assignment : assignments)
                redaction.append(
                        assignment.suppressed()
                                ? (assignment.current() ? 's' : 'x')
                                : (assignment.current() ? 'a' : 'e'));
            return "\"task-"
                    + task.taskId()
                    + '-'
                    + task.revision()
                    + '-'
                    + ProjectRoleFingerprint.digest(List.of(redaction))
                    + '"';
        }
    }

    private final ProjectTaskAccess access;
    private final ProjectTaskMapper mapper;
    private final ProtectedCursor cursors;
    private final ReferenceDocuments references;

    ProjectTaskQueries(
            ProjectTaskAccess access,
            ProjectTaskMapper mapper,
            ProtectedCursor cursors,
            ReferenceDocuments references) {
        this.access = access;
        this.mapper = mapper;
        this.cursors = cursors;
        this.references = references;
    }

    public Versioned<ProgressView> progress(EntryActor actor, UUID project) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, false);
                    String type = proof.access().project().projectType();
                    var progress = progressRow(mapper, project);
                    var stageRows = mapper.stages(project);
                    var tracked =
                            stageRows.isEmpty()
                                    ? Set.<UUID>of()
                                    : references.scopedDocuments(
                                            project,
                                            type.equals("ENGINEERING")
                                                    ? ReferenceSource.Field.STAGE_DESCRIPTION
                                                    : ReferenceSource.Field.MILESTONE_DESCRIPTION);
                    var totals = new HashMap<UUID, Counts>();
                    for (var row : mapper.totals(project))
                        totals.put(row.stageId(), counts(row.total(), row.completed()));
                    Counts empty = counts(0, 0),
                            engineering =
                                    type.equals("ENGINEERING")
                                            ? totals.getOrDefault(null, empty)
                                            : null;
                    var stages = new ArrayList<StageView>(stageRows.size());
                    UUID primary = null;
                    for (var s : stageRows) {
                        if (s.primary()) primary = s.stageId();
                        boolean hasReferences =
                                s.description() != null && tracked.contains(s.stageId());
                        stages.add(
                                new StageView(
                                        s.stageId(),
                                        s.title(),
                                        ReferenceDocuments.neutralBody(
                                                s.description(), hasReferences),
                                        s.position(),
                                        s.primary(),
                                        s.completedAt(),
                                        totals.getOrDefault(s.stageId(), empty),
                                        hasReferences));
                    }
                    access.finishRead(c, proof);
                    Integer percent =
                            engineering == null
                                    ? null
                                    : progress.manual()
                                            ? progress.manualPercent()
                                            : engineering.percent();
                    return new Versioned<>(
                            new ProgressView(
                                    project,
                                    type,
                                    Long.toString(progress.revision()),
                                    progress.manual() ? "MANUAL" : "AUTOMATIC",
                                    progress.manualPercent(),
                                    engineering,
                                    percent,
                                    primary,
                                    progress.lastActivity(),
                                    stages),
                            progressTag(project, progress));
                });
    }

    /**
     * Owner-local projection: caller supplies only its authorized, locked page, never request IDs.
     */
    Map<UUID, PrimaryProgress> primaryForAuthorizedProjects(List<UUID> selectedProjects) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive()
                || selectedProjects.size() > 100) unavailable();
        if (selectedProjects.isEmpty()) return Map.of();
        var result = new HashMap<UUID, PrimaryProgress>();
        for (var row : mapper.primaryForPage(selectedProjects)) {
            var primary =
                    row.stageId() == null
                            ? null
                            : new PrimaryStage(
                                    row.stageId(),
                                    row.title(),
                                    row.completedAt(),
                                    counts(row.stageTotal(), row.stageCompleted()));
            var engineering =
                    row.projectType().equals("ENGINEERING")
                            ? counts(row.total(), row.completed())
                            : null;
            Integer overall =
                    engineering == null
                            ? null
                            : row.manual() ? row.manualPercent() : engineering.percent();
            result.put(
                    row.projectId(),
                    new PrimaryProgress(
                            row.projectId(),
                            row.projectType(),
                            row.lastActivity(),
                            primary,
                            engineering,
                            overall));
        }
        return Map.copyOf(result);
    }

    Map<UUID, Long> ongoingForWorkspace(List<UUID> selectedProjects) {
        if (selectedProjects.isEmpty()) return Map.of();
        var result = new HashMap<UUID, Long>();
        for (var row : mapper.ongoingForPage(selectedProjects))
            result.put(row.projectId(), row.count());
        return result;
    }

    public ProgressAuthority progressAuthority(EntryActor actor, UUID project) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, false);
                    boolean write = access.canWrite(proof);
                    boolean manage = write && proof.dailyManager();
                    boolean engineering =
                            proof.access().project().projectType().equals("ENGINEERING");
                    access.finishRead(c, proof);
                    return new ProgressAuthority(
                            project, proof.access().member(), manage, manage && engineering, write);
                });
    }

    public TaskAuthority taskAuthority(EntryActor actor, UUID project, UUID task) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, true);
                    var facts = taskFacts(project, task, c.id());
                    boolean write = access.canWrite(proof), manage = write && proof.dailyManager();
                    boolean creator = c.id().equals(facts.creatorId()), assigned = facts.assigned();
                    boolean edit = write && (manage || creator),
                            execute = write && (manage || assigned);
                    boolean completed = facts.state().equals("COMPLETED");
                    var participants = mapper.participantLabels(project, task);
                    access.finishRead(c, proof);
                    return new TaskAuthority(
                            project,
                            task,
                            creator,
                            assigned,
                            edit,
                            edit,
                            execute && !completed,
                            execute && !completed,
                            execute && completed,
                            write && !assigned && openForAssignment(facts),
                            write && assigned,
                            manage,
                            edit,
                            execute,
                            edit,
                            participants);
                });
    }

    public ProjectQueryService.Page<Candidate> assignmentCandidates(
            EntryActor actor, UUID project, UUID task, PageParameters bounds, String q) {
        var search = CandidateSearch.of(q);
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, true);
                    if (!access.canWrite(proof) || !proof.dailyManager()) missing();
                    var facts = taskFacts(project, task, c.id());
                    var binding =
                            new ProtectedCursor.Context(
                                    "PROJECT_TASK_ASSIGN_TARGET",
                                    c.id(),
                                    c.actor().login().loginId(),
                                    c.generation(),
                                    "PROJECT:" + project + ":TASK:" + task,
                                    search.filter(),
                                    "PRINCIPAL_ASC",
                                    bounds.limit());
                    var page =
                            bounds.cursor() == null
                                    ? cursors.first(binding)
                                    : cursors.read(binding, bounds.cursor());
                    var rows =
                            openForAssignment(facts)
                                    ? mapper.assignmentCandidates(
                                            project,
                                            task,
                                            search,
                                            page.lastId(),
                                            bounds.limit() + 1)
                                    : List.<Candidate>of();
                    String next = null;
                    if (rows.size() > bounds.limit()) {
                        rows = rows.subList(0, bounds.limit());
                        next =
                                cursors.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    access.finishRead(c, proof);
                    return new ProjectQueryService.Page<>(List.copyOf(rows), next);
                });
    }

    public NumberedPage<Edge> edges(
            EntryActor actor,
            UUID project,
            UUID task,
            Direction direction,
            NumberedPageParameters bounds) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, true);
                    var rows =
                            mapper.edgePage(
                                    project,
                                    task,
                                    direction == Direction.NEXT,
                                    bounds.limit(),
                                    bounds.offset());
                    if (rows.isEmpty()) missing();
                    var items = new ArrayList<Edge>(rows.size());
                    for (var row : rows)
                        if (row.taskId() != null)
                            items.add(
                                    new Edge(
                                            row.taskId(), row.title(), State.valueOf(row.state())));
                    access.finishRead(c, proof);
                    return new NumberedPage<>(items, rows.getFirst().total());
                });
    }

    private TaskFacts taskFacts(UUID project, UUID task, UUID principal) {
        var row = mapper.taskFacts(project, task, principal);
        if (row == null) missing();
        return row;
    }

    private static boolean openForAssignment(TaskFacts row) {
        return !row.state().equals("COMPLETED")
                && (row.participantCap() == null || row.activeCount() < row.participantCap());
    }

    public NumberedPage<Summary> list(EntryActor actor, UUID project, TaskFilter filter) {
        return list(actor, project, filter, null, null);
    }

    public NumberedPage<Summary> list(
            EntryActor actor, UUID project, TaskFilter filter, UUID assignee, UUID completedBy) {
        if (assignee != null && completedBy != null) invalid();
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, true);
                    UUID target = assignee == null ? completedBy : assignee;
                    UUID membership =
                            target == null ? null : access.assignmentTarget(project, target);
                    var result =
                            page(
                                    c,
                                    project,
                                    filter,
                                    proof,
                                    assignee == null ? null : membership,
                                    completedBy);
                    if (target != null
                            && !membership.equals(access.assignmentTarget(project, target)))
                        conflict();
                    access.finishRead(c, proof);
                    return result;
                });
    }

    public List<SearchHit> search(EntryActor actor, SearchTerms query, int limit) {
        SearchTerms.requireLimit(limit);
        return access.run(actor, false, c -> search(c, query, limit, 0));
    }

    public NumberedPage<SearchHit> search(
            EntryActor actor, SearchTerms query, NumberedPageParameters page) {
        return access.run(
                actor,
                false,
                c -> {
                    var items = search(c, query, page.limit(), page.offset());
                    try {
                        return new NumberedPage<>(
                                items,
                                mapper.countAuthorizedSearch(
                                        c.id(),
                                        c.facts().member(),
                                        c.facts().administrator(),
                                        access.now(),
                                        query));
                    } catch (org.springframework.dao.QueryTimeoutException failure) {
                        throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
                    }
                });
    }

    private List<SearchHit> search(
            ProjectTaskAccess.Caller c, SearchTerms query, int bound, long offset) {
        try {
            var rows =
                    mapper.searchAuthorized(
                            c.id(),
                            c.facts().member(),
                            c.facts().administrator(),
                            access.now(),
                            query,
                            bound,
                            offset);
            if (!rows.isEmpty()
                    && (mapper.pinSearch(rows).size() != rows.size()
                            || !rows.equals(
                                    mapper.searchAuthorized(
                                            c.id(),
                                            c.facts().member(),
                                            c.facts().administrator(),
                                            access.now(),
                                            query,
                                            bound,
                                            offset))))
                throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
            for (var row : rows)
                if (row.authorityUntil() != null) access.before(row.authorityUntil());
            return rows.stream()
                    .map(
                            r ->
                                    new SearchHit(
                                            r.projectId(),
                                            r.taskId(),
                                            r.title(),
                                            r.projectName(),
                                            State.valueOf(r.state()),
                                            r.rank()))
                    .toList();
        } catch (org.springframework.dao.QueryTimeoutException failure) {
            throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
        }
    }

    public NumberedPage<Summary> mine(EntryActor actor, TaskFilter filter) {
        return access.run(actor, false, c -> page(c, null, filter, null, null, null));
    }

    public Versioned<Detail> detail(EntryActor actor, UUID project, UUID taskId) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, true);
                    var row = mapper.task(project, taskId);
                    if (row == null) missing();
                    var projection = representation(mapper, project, row);
                    boolean description =
                            references.tracked(
                                    ProjectTaskCommands.descriptionSource(project, taskId),
                                    row.description());
                    boolean completion =
                            references.tracked(
                                    ProjectTaskCommands.completionSource(project, taskId),
                                    row.completionNote());
                    var participants =
                            projection.assignments().stream()
                                    .map(
                                            a ->
                                                    new Participant(
                                                            a.suppressed() ? null : a.principalId(),
                                                            a.current()))
                                    .toList();
                    var detail =
                            new Detail(
                                    project,
                                    row.taskId(),
                                    row.stageId(),
                                    projection.suppressed().contains(row.creatorId())
                                            ? null
                                            : row.creatorId(),
                                    row.title(),
                                    ReferenceDocuments.neutralBody(row.description(), description),
                                    Priority.values()[row.priority()],
                                    State.valueOf(row.state()),
                                    row.deadline(),
                                    row.participantCap(),
                                    row.completedAt(),
                                    row.completedBy() != null
                                                    && projection
                                                            .suppressed()
                                                            .contains(row.completedBy())
                                            ? null
                                            : row.completedBy(),
                                    ReferenceDocuments.neutralBody(
                                            row.completionNote(), completion),
                                    row.createdAt(),
                                    row.updatedAt(),
                                    Long.toString(row.revision()),
                                    participants,
                                    mapper.checklist(project, row.taskId()),
                                    mapper.dependencies(project, row.taskId()),
                                    description,
                                    completion);
                    access.finishRead(c, proof);
                    return new Versioned<>(detail, projection.tag(row));
                });
    }

    public ContentBody taskContent(
            EntryActor actor, UUID project, UUID task, boolean completion, boolean author) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, true);
                    var row = mapper.task(project, task);
                    if (row == null) missing();
                    if (author
                            && (completion
                                    || !access.canWrite(proof)
                                    || !(proof.dailyManager() || c.id().equals(row.creatorId()))))
                        missing();
                    if (completion && !row.state().equals("COMPLETED")) missing();
                    var source =
                            completion
                                    ? ProjectTaskCommands.completionSource(project, task)
                                    : ProjectTaskCommands.descriptionSource(project, task);
                    var body =
                            content(
                                    c,
                                    source,
                                    row.revision(),
                                    completion ? row.completionNote() : row.description(),
                                    author);
                    access.finishRead(c, proof);
                    return body;
                });
    }

    public ContentBody stageContent(EntryActor actor, UUID project, UUID stage, boolean author) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, false);
                    if (author && (!access.canWrite(proof) || !proof.dailyManager())) missing();
                    var row = mapper.stage(project, stage);
                    if (row == null) missing();
                    var progress = progressRow(mapper, project);
                    var source =
                            ProjectProgressCommands.source(
                                    project,
                                    stage,
                                    proof.access().project().projectType().equals("ENGINEERING"));
                    var body = content(c, source, progress.revision(), row.description(), author);
                    access.finishRead(c, proof);
                    return body;
                });
    }

    public List<ReferenceProjection> qualifyTask(
            EntryActor actor,
            UUID project,
            UUID task,
            boolean completion,
            List<ReferenceKey> targets) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, true);
                    if (!access.canWrite(proof)) missing();
                    if (task != null) {
                        var facts = taskFacts(project, task, c.id());
                        if (completion) {
                            if (facts.state().equals("COMPLETED")
                                    || !mayExecute(proof.dailyManager(), facts.assigned()))
                                missing();
                        } else if (!mayEdit(proof.dailyManager(), facts.creatorId(), c.id()))
                            missing();
                    } else if (completion) missing();
                    var result = references.qualify(c.facts(), targets);
                    access.finishRead(c, proof);
                    return result;
                });
    }

    public List<ReferenceProjection> qualifyStage(
            EntryActor actor, UUID project, UUID stage, List<ReferenceKey> targets) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, project, false);
                    if (!access.canWrite(proof)
                            || !proof.dailyManager()
                            || (stage != null && mapper.stage(project, stage) == null)) missing();
                    var result = references.qualify(c.facts(), targets);
                    access.finishRead(c, proof);
                    return result;
                });
    }

    private ContentBody content(
            ProjectTaskAccess.Caller caller,
            ReferenceSource source,
            long version,
            String markdown,
            boolean author) {
        if (author) return new ContentBody(Long.toString(version), markdown, null);
        var body = references.read(caller.facts(), source, markdown, false);
        return new ContentBody(Long.toString(version), body.markdown(), body.resources());
    }

    private NumberedPage<Summary> page(
            ProjectTaskAccess.Caller c,
            UUID project,
            TaskFilter f,
            ProjectAuthority.ScopeProof proof,
            UUID assigneeMembership,
            UUID completedBy) {
        var bounds = f.page();
        boolean write = proof != null && access.canWrite(proof);
        boolean manager = write && proof.dailyManager();
        var rows =
                mapper.page(
                        new Filter(
                                project,
                                f.projectId(),
                                c.id(),
                                c.facts().member(),
                                c.facts().administrator(),
                                access.now(),
                                f.state() == null ? null : f.state().name(),
                                f.priority() == null ? null : f.priority().ordinal(),
                                f.stageId(),
                                InputText.text(f.q(), 120, false, false),
                                (f.sort() == null ? Sort.PRIORITY : f.sort()).name(),
                                f.businessStatus() == null ? null : f.businessStatus().name(),
                                f.includeArchived(),
                                f.relation() == null ? null : f.relation().name(),
                                f.due() == null ? null : f.due().name(),
                                f.outstanding(),
                                f.unassigned(),
                                f.ungrouped(),
                                assigneeMembership,
                                completedBy,
                                write && !manager,
                                bounds.limit(),
                                bounds.offset()));
        var summaries = new ArrayList<Summary>(rows.size());
        for (var row : rows) {
            if (row.taskId() == null) continue;
            var state = State.valueOf(row.state());
            boolean execute = write && (manager || Boolean.TRUE.equals(row.assigned()));
            boolean completed = state == State.COMPLETED;
            var actions =
                    proof == null
                            ? null
                            : new BoardActions(
                                    execute && !completed,
                                    execute && !completed,
                                    execute && completed);
            summaries.add(
                    new Summary(
                            row.projectId(),
                            row.taskId(),
                            row.stageId(),
                            row.title(),
                            Priority.values()[row.priority()],
                            state,
                            row.deadline(),
                            row.createdAt(),
                            row.updatedAt(),
                            row.businessStatus(),
                            row.lifecycle(),
                            row.projectName(),
                            row.stageTitle(),
                            actions));
        }
        return new NumberedPage<>(summaries, rows.getFirst().total());
    }

    static TaskRepresentation representation(ProjectTaskMapper mapper, UUID project, Task row) {
        return new TaskRepresentation(
                mapper.assignments(project, row.taskId()),
                mapper.suppressedAuthors(row.creatorId(), row.completedBy()));
    }

    static Progress progressRow(ProjectTaskMapper mapper, UUID project) {
        var progress = mapper.progress(project);
        if (progress == null) unavailable();
        return progress;
    }

    static String progressTag(UUID project, Progress progress) {
        return "\"progress-" + project + '-' + progress.revision() + '"';
    }

    private static Counts counts(long total, long completed) {
        return new Counts(
                total, completed, total == 0 ? null : (int) Math.round(100.0 * completed / total));
    }
}
