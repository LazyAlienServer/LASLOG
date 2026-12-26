package org.las.log.project;

import static org.las.log.project.ProjectTaskAccess.*;
import static org.las.log.project.ProjectTaskQueries.*;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.las.log.api.BusinessIds;
import org.las.log.api.ResourceVersion;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectMembershipService.Receipt;
import org.las.log.project.ProjectTaskMapper.Stage;
import org.las.log.project.ProjectTaskWrite.*;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceSource;
import org.las.log.server.ServerText;

/** Explicit stage and milestone decisions, never derived from task completion. */
public final class ProjectProgressCommands {
    private final ProjectTaskMapper mapper;
    private final ProjectTaskWrite commands;
    private final ProjectMediaDocuments documents;
    private final ProjectActivityEvents events;
    private final ReferenceDocuments references;

    ProjectProgressCommands(
            ProjectTaskMapper mapper,
            ProjectTaskWrite commands,
            ProjectMediaDocuments documents,
            ProjectActivityEvents events,
            ReferenceDocuments references) {
        this.mapper = mapper;
        this.commands = commands;
        this.documents = documents;
        this.events = events;
        this.references = references;
    }

    public Receipt mode(
            EntryActor actor, UUID project, Request request, boolean manual, Integer percent) {
        if (percent != null && (!manual || percent < 0 || percent > 100)) invalid();
        return commands.run(
                actor,
                project,
                request,
                "PROJECT_PROGRESS_MODE_CHANGED",
                Arrays.asList(manual, percent),
                ProjectProgressCommands::manager,
                c -> {
                    if (!engineering(c)) conflict();
                    var prior = progressRow(mapper, project);
                    ResourceVersion.requireRepresentation(
                            request.match(), progressTag(project, prior));
                    Integer retained = percent == null ? prior.manualPercent() : percent;
                    if (manual && retained == null) invalid();
                    if (prior.manual() == manual && Objects.equals(prior.manualPercent(), retained))
                        return Change.unchanged(project);
                    require(mapper.mode(project, manual, retained, c.at()));
                    return Change.changed(project);
                });
    }

    public Receipt create(
            EntryActor actor, UUID project, Request request, String title, String text) {
        String name = ServerText.text(title, 120, true, false),
                description = ServerText.text(text, 16000, false, true);
        return stageCommand(
                actor,
                project,
                null,
                request,
                "CREATED",
                Arrays.asList(name, description),
                (c, stage, stages) -> {
                    if (stages.size() == 100) conflict();
                    UUID id = BusinessIds.at(c.at());
                    require(
                            mapper.insertStage(
                                    project,
                                    new Stage(
                                            id,
                                            name,
                                            description,
                                            stages.size(),
                                            engineering(c) && stages.isEmpty(),
                                            null)));
                    documents.adopt(
                            key(c, id), description, ProjectMediaDocuments.Budget.DOCUMENT, c.at());
                    references.replace(
                            c.caller().facts(),
                            source(project, id, engineering(c)),
                            description,
                            false);
                    return Change.changed(id);
                });
    }

    public Receipt edit(
            EntryActor actor, UUID project, UUID id, Request request, String title, String text) {
        String name = ServerText.text(title, 120, true, false),
                description = ServerText.text(text, 16000, false, true);
        return stageCommand(
                actor,
                project,
                id,
                request,
                "EDITED",
                Arrays.asList(name, description),
                (c, stage, stages) -> {
                    if (stage.title().equals(name)
                            && Objects.equals(stage.description(), description))
                        return Change.unchanged(id);
                    documents.adopt(
                            key(c, id), description, ProjectMediaDocuments.Budget.DOCUMENT, c.at());
                    require(
                            mapper.updateStage(
                                    project,
                                    new Stage(
                                            id,
                                            name,
                                            description,
                                            stage.position(),
                                            stage.primary(),
                                            stage.completedAt())));
                    if (!Objects.equals(stage.description(), description)) {
                        references.replace(
                                c.caller().facts(),
                                source(project, id, engineering(c)),
                                description,
                                false);
                    }
                    return Change.changed(id);
                });
    }

    public Receipt move(EntryActor actor, UUID project, UUID id, Request request, int position) {
        return stageCommand(
                actor,
                project,
                id,
                request,
                "MOVED",
                List.of(position),
                (c, stage, stages) -> {
                    if (position < 0 || position >= stages.size()) invalid();
                    if (stage.position() == position) return Change.unchanged(id);
                    int affected = mapper.moveStage(project, id, stage.position(), position);
                    if (affected != Math.abs(stage.position() - position) + 1) unavailable();
                    return Change.changed(id);
                });
    }

    public Receipt primary(
            EntryActor actor, UUID project, UUID id, Request request, boolean selected) {
        return stageCommand(
                actor,
                project,
                id,
                request,
                "PRIMARY_CHANGED",
                List.of(selected),
                (c, stage, stages) -> {
                    if (stage.primary() == selected) return Change.unchanged(id);
                    if (!selected && engineering(c)) conflict();
                    if (selected) mapper.clearPrimary(project);
                    require(mapper.updateStage(project, withPrimary(stage, selected)));
                    return Change.changed(id);
                });
    }

    public Receipt mark(
            EntryActor actor, UUID project, UUID id, Request request, boolean complete) {
        return stageCommand(
                actor,
                project,
                id,
                request,
                complete ? "MARKED" : "REOPENED",
                List.of(),
                (c, stage, stages) -> {
                    if ((stage.completedAt() != null) == complete) return Change.unchanged(id);
                    require(
                            mapper.updateStage(
                                    project,
                                    new Stage(
                                            id,
                                            stage.title(),
                                            stage.description(),
                                            stage.position(),
                                            stage.primary(),
                                            complete ? c.at() : null)));
                    if (!complete) return Change.changed(id);
                    return Change.changed(
                            id,
                            "PROJECT_PROGRESS_STAGE_MARKED",
                            events.progressCompleted(actor, project, id, engineering(c), c.at()));
                });
    }

    public Receipt delete(EntryActor actor, UUID project, UUID id, Request request) {
        return stageCommand(
                actor,
                project,
                id,
                request,
                "DELETED",
                List.of(),
                (c, stage, stages) -> {
                    if (mapper.stageOccupied(project, id)) conflict();
                    documents.release(key(c, id), c.at());
                    require(mapper.deleteStage(project, id));
                    if (mapper.closeStageGap(project, stage.position())
                            != stages.size() - stage.position() - 1) unavailable();
                    if (stage.primary() && engineering(c) && stages.size() > 1) {
                        var successor = stages.get(stage.position() == 0 ? 1 : 0);
                        require(mapper.updateStage(project, withPrimary(successor, true)));
                    }
                    return Change.changed(id);
                });
    }

    private Receipt stageCommand(
            EntryActor actor,
            UUID project,
            UUID stageId,
            Request request,
            String action,
            List<?> input,
            StageMutation mutation) {
        return commands.run(
                actor,
                project,
                request,
                "PROJECT_PROGRESS_STAGE_" + action,
                Arrays.asList(stageId, input),
                ProjectProgressCommands::manager,
                c -> {
                    var progress = progressRow(mapper, project);
                    ResourceVersion.requireRepresentation(
                            request.match(), progressTag(project, progress));
                    var stages = mapper.stages(project);
                    Stage current = null;
                    if (stageId != null)
                        current =
                                stages.stream()
                                        .filter(s -> stageId.equals(s.stageId()))
                                        .findFirst()
                                        .orElseThrow(
                                                () ->
                                                        new org.las.log.api.ApiException(
                                                                org.las.log.api.ApiErrorCode
                                                                        .RESOURCE_NOT_FOUND));
                    var change = mutation.apply(c, current, stages);
                    if (change.changed()) require(mapper.advanceProgress(project, c.at()));
                    return change;
                });
    }

    static ReferenceSource source(UUID project, UUID stage, boolean engineering) {
        return ReferenceSource.inProject(
                engineering
                        ? ReferenceSource.Field.STAGE_DESCRIPTION
                        : ReferenceSource.Field.MILESTONE_DESCRIPTION,
                project,
                stage);
    }

    private static Stage withPrimary(Stage stage, boolean primary) {
        return new Stage(
                stage.stageId(),
                stage.title(),
                stage.description(),
                stage.position(),
                primary,
                stage.completedAt());
    }

    private static void manager(Command c) {
        if (!c.manager()) missing();
    }

    private static ProjectMediaDocuments.Key key(Command c, UUID stage) {
        var kind =
                engineering(c)
                        ? ProjectMediaDocuments.Kind.STAGE
                        : ProjectMediaDocuments.Kind.MILESTONE;
        return new ProjectMediaDocuments.Key(c.project(), kind, stage);
    }

    private static boolean engineering(Command c) {
        return c.scope().access().project().projectType().equals("ENGINEERING");
    }

    @FunctionalInterface
    private interface StageMutation {
        Change apply(Command command, Stage stage, List<Stage> stages);
    }
}
