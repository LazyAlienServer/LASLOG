package org.las.log.project;

import static org.las.log.project.ProjectTaskAccess.*;
import static org.las.log.project.ProjectTaskQueries.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.las.log.api.BusinessIds;
import org.las.log.api.ResourceVersion;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectMembershipService.Receipt;
import org.las.log.project.ProjectTaskMapper.*;
import org.las.log.project.ProjectTaskWrite.*;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceSource;
import org.las.log.server.ServerText;

/** Commands borrow the same project lock for ancestry, assignments, ordering and graph edits. */
public final class ProjectTaskCommands {
    public record TaskSpec(
            String title,
            String description,
            Priority priority,
            UUID stageId,
            Instant deadline,
            Integer participantCap) {
        private static final Instant FIRST_DEADLINE = Instant.parse("0001-01-01T00:00:00Z");
        private static final Instant DEADLINE_LIMIT = Instant.parse("+10000-01-01T00:00:00Z");

        public TaskSpec {
            title = ServerText.text(title, 120, true, false);
            description = ServerText.text(description, 16000, false, true);
            if (priority == null
                    || (participantCap != null && (participantCap < 1 || participantCap > 100)))
                invalid();
            if (deadline != null) {
                if (deadline.isBefore(FIRST_DEADLINE) || !deadline.isBefore(DEADLINE_LIMIT))
                    invalid();
                deadline = deadline.truncatedTo(ChronoUnit.MICROS);
            }
        }

        private List<?> fingerprint() {
            return Arrays.asList(title, description, priority, stageId, deadline, participantCap);
        }
    }

    private enum Permission {
        MEMBER,
        EDIT,
        EXECUTE,
        MANAGE
    }

    private record Snapshot(Task task, TaskRepresentation representation) {
        boolean assigned(UUID actor) {
            return ProjectTaskAccess.assigned(representation, actor);
        }

        long currentAssignments() {
            return representation.assignments().stream().filter(Assignment::current).count();
        }
    }

    private final ProjectTaskMapper mapper;
    private final ProjectTaskAccess access;
    private final ProjectTaskWrite commands;
    private final ProjectMediaDocuments documents;
    private final ReferenceDocuments references;

    ProjectTaskCommands(
            ProjectTaskMapper mapper,
            ProjectTaskAccess access,
            ProjectTaskWrite commands,
            ProjectMediaDocuments documents,
            ReferenceDocuments references) {
        this.mapper = mapper;
        this.access = access;
        this.commands = commands;
        this.documents = documents;
        this.references = references;
    }

    public Receipt create(EntryActor actor, UUID project, Request request, TaskSpec input) {
        return commands.run(
                actor,
                project,
                request,
                "PROJECT_TASK_CREATED",
                input.fingerprint(),
                c -> {},
                c -> {
                    var progress = progressRow(mapper, project);
                    ResourceVersion.requireRepresentation(
                            request.match(), progressTag(project, progress));
                    stage(project, input.stageId());
                    UUID task = BusinessIds.at(c.at());
                    require(
                            mapper.insertTask(
                                    project,
                                    new Task(
                                            task,
                                            input.stageId(),
                                            c.actor(),
                                            input.title(),
                                            input.description(),
                                            input.priority().ordinal(),
                                            "TODO",
                                            input.deadline(),
                                            input.participantCap(),
                                            null,
                                            null,
                                            null,
                                            c.at(),
                                            c.at(),
                                            0)));
                    documents.adopt(
                            descriptionKey(project, task),
                            input.description(),
                            ProjectMediaDocuments.Budget.DOCUMENT,
                            c.at());
                    references.replace(
                            c.caller().facts(),
                            descriptionSource(project, task),
                            input.description(),
                            false);
                    require(mapper.advanceProgress(project, c.at()));
                    return Change.changed(task);
                });
    }

    public Receipt edit(EntryActor actor, UUID project, UUID id, Request request, TaskSpec input) {
        return taskCommand(
                actor,
                project,
                id,
                request,
                "EDITED",
                input.fingerprint(),
                Permission.EDIT,
                (c, s) -> {
                    var row = s.task();
                    stage(project, input.stageId());
                    if (input.participantCap() != null
                            && s.currentAssignments() > input.participantCap()) conflict();
                    boolean deadlineChanged = !Objects.equals(row.deadline(), input.deadline());
                    if (row.title().equals(input.title())
                            && Objects.equals(row.description(), input.description())
                            && row.priority() == input.priority().ordinal()
                            && Objects.equals(row.stageId(), input.stageId())
                            && !deadlineChanged
                            && Objects.equals(row.participantCap(), input.participantCap()))
                        return Change.unchanged(id);
                    documents.adopt(
                            descriptionKey(project, id),
                            input.description(),
                            ProjectMediaDocuments.Budget.DOCUMENT,
                            c.at());
                    require(
                            mapper.updateTask(
                                    project,
                                    new Task(
                                            id,
                                            input.stageId(),
                                            row.creatorId(),
                                            input.title(),
                                            input.description(),
                                            input.priority().ordinal(),
                                            row.state(),
                                            input.deadline(),
                                            input.participantCap(),
                                            row.completedAt(),
                                            row.completedBy(),
                                            row.completionNote(),
                                            row.createdAt(),
                                            c.at(),
                                            row.revision())));
                    if (!Objects.equals(row.description(), input.description())) {
                        references.replace(
                                c.caller().facts(),
                                descriptionSource(project, id),
                                input.description(),
                                false);
                    }
                    require(mapper.advanceProgress(project, c.at()));
                    var change =
                            deadlineChanged
                                    ? notice(c, id, "DEADLINE_CHANGED", id, null)
                                    : Change.changed(id);
                    if (engineering(c) || Objects.equals(row.stageId(), input.stageId()))
                        return change;
                    return completed(row)
                            ? readiness(c, change, input.stageId(), id)
                            : readiness(c, change, row.stageId(), null);
                });
    }

    public Receipt delete(EntryActor actor, UUID project, UUID id, Request request) {
        return taskCommand(
                actor,
                project,
                id,
                request,
                "DELETED",
                List.of(),
                Permission.EDIT,
                (c, s) -> {
                    var recipients =
                            mapper.noticeAudience(project, id, s.task().creatorId(), c.actor());
                    documents.release(descriptionKey(project, id), c.at());
                    documents.release(completionKey(project, id), c.at());
                    mapper.reviseDependers(project, id);
                    require(mapper.deleteTask(project, id));
                    require(mapper.advanceProgress(project, c.at()));
                    var change =
                            new Change(
                                    id,
                                    true,
                                    s.task().creatorId().equals(c.actor()),
                                    "PROJECT_TASK_DELETED",
                                    recipients,
                                    null);
                    return completed(s.task())
                            ? change
                            : readiness(c, change, s.task().stageId(), null);
                });
    }

    public Receipt state(EntryActor actor, UUID project, UUID id, Request request, State state) {
        if (state == null || state == State.COMPLETED) invalid();
        return taskCommand(
                actor,
                project,
                id,
                request,
                "STATE_CHANGED",
                List.of(state),
                Permission.EXECUTE,
                (c, s) -> {
                    var row = s.task();
                    if (completed(row)) conflict();
                    if (row.state().equals(state.name())) return Change.unchanged(id);
                    transition(c, row, state, null);
                    return state == State.BLOCKED
                            ? notice(c, id, "BLOCKED", id, row.creatorId())
                            : Change.changed(id);
                });
    }

    public Receipt complete(
            EntryActor actor, UUID project, UUID id, Request request, String markdown) {
        String note = ServerText.text(markdown, 16000, false, true);
        return taskCommand(
                actor,
                project,
                id,
                request,
                "COMPLETED",
                Arrays.asList(note),
                Permission.EXECUTE,
                (c, s) -> {
                    if (completed(s.task())) conflict();
                    documents.adopt(
                            completionKey(project, id),
                            note,
                            ProjectMediaDocuments.Budget.DOCUMENT,
                            c.at());
                    transition(c, s.task(), State.COMPLETED, note);
                    references.replace(
                            c.caller().facts(), completionSource(project, id), note, false);
                    return readiness(
                            c,
                            notice(c, id, "COMPLETED", id, s.task().creatorId()),
                            s.task().stageId(),
                            null);
                });
    }

    public Receipt reopen(EntryActor actor, UUID project, UUID id, Request request) {
        return taskCommand(
                actor,
                project,
                id,
                request,
                "REOPENED",
                List.of(),
                Permission.EXECUTE,
                (c, s) -> {
                    if (!completed(s.task())) conflict();
                    documents.adopt(
                            completionKey(project, id),
                            null,
                            ProjectMediaDocuments.Budget.DOCUMENT,
                            c.at());
                    mapper.clearEndedAssignments(project, id);
                    transition(c, s.task(), State.IN_PROGRESS, null);
                    references.replace(
                            c.caller().facts(),
                            completionSource(project, id),
                            (String) null,
                            false);
                    return notice(c, id, "REOPENED", id, s.task().creatorId());
                });
    }

    public Receipt claim(EntryActor actor, UUID project, UUID id, Request request) {
        return taskCommand(
                actor,
                project,
                id,
                request,
                "CLAIMED",
                List.of(),
                Permission.MEMBER,
                (c, s) -> {
                    var change = assignment(c, s, c.actor(), true);
                    return change.changed()
                            ? notice(c, id, "CLAIMED", null, s.task().creatorId())
                            : change;
                });
    }

    public Receipt exit(EntryActor actor, UUID project, UUID id, Request request) {
        return taskCommand(
                actor,
                project,
                id,
                request,
                "EXITED",
                List.of(),
                Permission.MEMBER,
                (c, s) -> {
                    if (!s.assigned(c.actor())) missing();
                    return assignment(c, s, c.actor(), false);
                });
    }

    public Receipt assign(
            EntryActor actor,
            UUID project,
            UUID id,
            Request request,
            UUID principal,
            boolean assigned) {
        if (principal == null) invalid();
        return taskCommand(
                actor,
                project,
                id,
                request,
                assigned ? "ASSIGNED" : "UNASSIGNED",
                List.of(principal),
                Permission.MANAGE,
                (c, s) -> {
                    var change = assignment(c, s, principal, assigned);
                    return change.changed()
                            ? notice(c, id, assigned ? "ASSIGNED" : "UNASSIGNED", null, principal)
                            : change;
                });
    }

    public Receipt createItem(
            EntryActor actor, UUID project, UUID id, Request request, String label) {
        String text = ServerText.text(label, 250, true, false);
        return checklistCommand(
                actor,
                project,
                id,
                null,
                request,
                "CREATED",
                List.of(text),
                Permission.EDIT,
                (c, item, items) -> {
                    if (items.size() == 100) conflict();
                    require(
                            mapper.insertItem(
                                    project,
                                    id,
                                    new Item(BusinessIds.at(c.at()), text, items.size(), false)));
                    return true;
                });
    }

    public Receipt editItem(
            EntryActor actor, UUID project, UUID id, UUID item, Request request, String label) {
        String text = ServerText.text(label, 250, true, false);
        return checklistCommand(
                actor,
                project,
                id,
                item,
                request,
                "EDITED",
                List.of(text),
                Permission.EDIT,
                (c, row, items) -> {
                    if (row.label().equals(text)) return false;
                    require(
                            mapper.updateItem(
                                    project,
                                    id,
                                    new Item(item, text, row.position(), row.checked())));
                    return true;
                });
    }

    public Receipt moveItem(
            EntryActor actor, UUID project, UUID id, UUID item, Request request, int position) {
        return checklistCommand(
                actor,
                project,
                id,
                item,
                request,
                "MOVED",
                List.of(position),
                Permission.EDIT,
                (c, row, items) -> {
                    if (position < 0 || position >= items.size()) invalid();
                    if (position == row.position()) return false;
                    if (mapper.moveItem(project, id, item, row.position(), position)
                            != Math.abs(position - row.position()) + 1) unavailable();
                    return true;
                });
    }

    public Receipt toggleItem(
            EntryActor actor, UUID project, UUID id, UUID item, Request request, boolean checked) {
        return checklistCommand(
                actor,
                project,
                id,
                item,
                request,
                "TOGGLED",
                List.of(checked),
                Permission.EXECUTE,
                (c, row, items) -> {
                    if (row.checked() == checked) return false;
                    require(
                            mapper.updateItem(
                                    project,
                                    id,
                                    new Item(item, row.label(), row.position(), checked)));
                    return true;
                });
    }

    public Receipt deleteItem(EntryActor actor, UUID project, UUID id, UUID item, Request request) {
        return checklistCommand(
                actor,
                project,
                id,
                item,
                request,
                "DELETED",
                List.of(),
                Permission.EDIT,
                (c, row, items) -> {
                    require(mapper.deleteItem(project, id, item));
                    if (mapper.closeItemGap(project, id, row.position())
                            != items.size() - row.position() - 1) unavailable();
                    return true;
                });
    }

    public Receipt dependency(
            EntryActor actor,
            UUID project,
            UUID id,
            UUID prerequisite,
            Request request,
            boolean present) {
        return taskCommand(
                actor,
                project,
                id,
                request,
                present ? "DEPENDENCY_ADDED" : "DEPENDENCY_REMOVED",
                List.of(prerequisite),
                Permission.EDIT,
                (c, s) -> {
                    if (present) {
                        if (mapper.task(project, prerequisite) == null) missing();
                        var dependencies = mapper.dependencies(project, id);
                        if (dependencies.contains(prerequisite)) return Change.unchanged(id);
                        if (dependencies.size() == 100
                                || mapper.dependencyCycle(project, id, prerequisite)) conflict();
                        require(mapper.addDependency(project, id, prerequisite));
                    } else if (mapper.removeDependency(project, id, prerequisite) == 0)
                        return Change.unchanged(id);
                    edited(c, id);
                    return Change.changed(id);
                });
    }

    private Change assignment(Command c, Snapshot s, UUID principal, boolean assign) {
        UUID id = s.task().taskId();
        if (assign && completed(s.task())) conflict();
        boolean present = s.assigned(principal);
        if (present == assign) return Change.unchanged(id);
        UUID membership =
                assign
                        ? access.assignmentTarget(c.project(), principal)
                        : mapper.membership(c.project(), principal);
        if (membership == null) missing();
        if (assign) {
            Integer cap = s.task().participantCap();
            if (cap != null && s.currentAssignments() >= cap) conflict();
            require(mapper.assign(c.project(), id, membership));
        } else require(mapper.unassign(c.project(), id, membership));
        require(mapper.reviseTask(c.project(), id, null));
        return Change.changed(id);
    }

    // Completing or removing the last outstanding task can make a nonempty scope ready. Moving a
    // completed task in can only make a new edge if it was empty before (the moved task stands
    // alone).
    private Change readiness(Command c, Change change, UUID stage, UUID soleCompletedTask) {
        if (c.scope().access().project().businessStatus().equals("COMPLETED")) return change;
        boolean engineering = engineering(c);
        if (!engineering && stage == null) return change;
        if (!mapper.ready(c.project(), engineering ? null : stage, soleCompletedTask))
            return change;
        return change.ready(engineering ? c.project() : stage);
    }

    private static boolean engineering(Command c) {
        return c.scope().access().project().projectType().equals("ENGINEERING");
    }

    private Change notice(Command c, UUID task, String kind, UUID assignedTask, UUID direct) {
        var recipients =
                assignedTask == null && c.actor().equals(direct)
                        ? List.<UUID>of()
                        : mapper.noticeAudience(c.project(), assignedTask, direct, c.actor());
        return Change.changed(task, "PROJECT_TASK_" + kind, recipients);
    }

    private Receipt checklistCommand(
            EntryActor actor,
            UUID project,
            UUID task,
            UUID item,
            Request request,
            String action,
            List<?> input,
            Permission permission,
            ItemMutation mutate) {
        return taskCommand(
                actor,
                project,
                task,
                request,
                "CHECKLIST_" + action,
                Arrays.asList(item, input),
                permission,
                (c, s) -> {
                    var items = mapper.checklist(project, task);
                    Item current = null;
                    if (item != null) {
                        for (var candidate : items)
                            if (candidate.itemId().equals(item)) current = candidate;
                        if (current == null) missing();
                    }
                    if (!mutate.apply(c, current, items)) return Change.unchanged(task);
                    edited(c, task);
                    return Change.changed(task);
                });
    }

    private Receipt taskCommand(
            EntryActor actor,
            UUID project,
            UUID id,
            Request request,
            String action,
            List<?> input,
            Permission permission,
            TaskMutation mutate) {
        return commands.runWith(
                actor,
                project,
                request,
                "PROJECT_TASK_" + action,
                List.of(id, input),
                c -> {
                    if (permission == Permission.MANAGE && !c.manager()) missing();
                    var task = mapper.task(project, id);
                    if (task == null) {
                        if (action.equals("DELETED")
                                && c.replay() != null
                                && (c.manager()
                                        || mapper.deletedByCreator(c.replay().operationId())))
                            return null;
                        missing();
                    }
                    var snapshot = new Snapshot(task, representation(mapper, project, task));
                    if (permission == Permission.EDIT
                                    && !mayEdit(c.manager(), task.creatorId(), c.actor())
                            || permission == Permission.EXECUTE
                                    && !mayExecute(c.manager(), snapshot.assigned(c.actor())))
                        missing();
                    return snapshot;
                },
                (c, s) -> {
                    ResourceVersion.requireRepresentation(
                            request.match(), s.representation().tag(s.task()));
                    return mutate.apply(c, s);
                });
    }

    static ReferenceSource descriptionSource(UUID project, UUID task) {
        return ReferenceSource.inProject(ReferenceSource.Field.TASK_DESCRIPTION, project, task);
    }

    static ReferenceSource completionSource(UUID project, UUID task) {
        return ReferenceSource.inProject(ReferenceSource.Field.TASK_COMPLETION, project, task);
    }

    private static ProjectMediaDocuments.Key descriptionKey(UUID project, UUID task) {
        return new ProjectMediaDocuments.Key(project, ProjectMediaDocuments.Kind.TASK, task);
    }

    private static ProjectMediaDocuments.Key completionKey(UUID project, UUID task) {
        return new ProjectMediaDocuments.Key(
                project, ProjectMediaDocuments.Kind.TASK_COMPLETION, task);
    }

    private void transition(Command c, Task row, State state, String note) {
        boolean completed = state == State.COMPLETED;
        require(
                mapper.updateTask(
                        c.project(),
                        new Task(
                                row.taskId(),
                                row.stageId(),
                                row.creatorId(),
                                row.title(),
                                row.description(),
                                row.priority(),
                                state.name(),
                                row.deadline(),
                                row.participantCap(),
                                completed ? c.at() : null,
                                completed ? c.actor() : null,
                                note,
                                row.createdAt(),
                                c.at(),
                                row.revision())));
        require(mapper.advanceProgress(c.project(), c.at()));
    }

    private void edited(Command c, UUID task) {
        require(mapper.reviseTask(c.project(), task, c.at()));
        require(mapper.advanceProgress(c.project(), c.at()));
    }

    private void stage(UUID project, UUID stage) {
        if (stage != null && !mapper.stageExists(project, stage)) missing();
    }

    private static boolean completed(Task task) {
        return task.state().equals("COMPLETED");
    }

    @FunctionalInterface
    private interface TaskMutation {
        Change apply(Command command, Snapshot snapshot);
    }

    @FunctionalInterface
    private interface ItemMutation {
        boolean apply(Command command, Item item, List<Item> items);
    }
}
