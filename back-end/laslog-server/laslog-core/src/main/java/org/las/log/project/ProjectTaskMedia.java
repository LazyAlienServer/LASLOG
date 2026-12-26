package org.las.log.project;

import static org.las.log.project.ProjectTaskAccess.*;
import static org.las.log.project.ProjectTaskQueries.*;

import java.io.InputStream;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;
import org.las.log.api.ResourceVersion;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectMediaDocuments.Budget;
import org.las.log.project.ProjectMediaDocuments.Key;
import org.las.log.project.ProjectMediaDocuments.Kind;
import org.las.log.project.ProjectMediaService.Read;
import org.las.log.project.ProjectMediaService.Upload;
import org.las.log.time.TimeAuthority;

/** Uses V95's real owner and representation proofs; a media receipt is never a task command. */
public final class ProjectTaskMedia {
    private final ProjectTaskAccess access;
    private final ProjectTaskMapper tasks;
    private final ProjectMembershipMapper projects;
    private final ProjectMediaDocuments documents;
    private final TimeAuthority time;

    ProjectTaskMedia(
            ProjectTaskAccess access,
            ProjectTaskMapper tasks,
            ProjectMembershipMapper projects,
            ProjectMediaDocuments documents,
            TimeAuthority time) {
        this.access = access;
        this.tasks = tasks;
        this.projects = projects;
        this.documents = documents;
        this.time = time;
    }

    public Upload upload(
            EntryActor actor,
            Key key,
            String expected,
            UUID attempt,
            long size,
            InputStream input) {
        if (expected == null)
            throw new org.las.log.api.ApiException(
                    org.las.log.api.ApiErrorCode.PRECONDITION_REQUIRED);
        var plan =
                access.run(
                        actor,
                        true,
                        c -> {
                            var owner = edit(c, key, expected);
                            var prepared =
                                    documents.prepare(
                                            key,
                                            c.id(),
                                            attempt,
                                            size,
                                            Budget.DOCUMENT,
                                            null,
                                            access.now());
                            access.finishWrite(c, owner);
                            return prepared;
                        });
        return documents.stage(
                plan,
                input,
                commit ->
                        access.run(
                                actor,
                                true,
                                c -> {
                                    var owner = edit(c, key, expected);
                                    if (!c.id().equals(plan.principal())) missing();
                                    var result = commit.apply(access.now());
                                    access.finishWrite(c, owner);
                                    return result;
                                }));
    }

    public Upload uploaded(EntryActor actor, Key key, UUID attempt) {
        return access.run(
                actor,
                true,
                c -> {
                    var owner = edit(c, key, null);
                    var result = documents.uploaded(key, c.id(), attempt, null, access.now());
                    access.finishWrite(c, owner);
                    return result;
                });
    }

    public ProjectMediaDocuments.Capacity capacity(EntryActor actor, Key key) {
        return access.run(
                actor,
                true,
                c -> {
                    var owner = edit(c, key, null);
                    var result = documents.capacity(key, Budget.DOCUMENT);
                    access.finishWrite(c, owner);
                    return result;
                });
    }

    public <T> T readImage(EntryActor actor, Key key, UUID image, Function<Read, T> pin) {
        return access.run(
                actor,
                false,
                c -> {
                    var proof = access.read(c, key.project(), taskKind(key));
                    if (taskKind(key)) {
                        var task = tasks.task(key.project(), key.document());
                        if (task == null
                                || key.kind() == Kind.TASK_COMPLETION
                                        && !"COMPLETED".equals(task.state())) missing();
                    } else checkStage(key, proof);
                    var current = documents.published(key, image);
                    Instant until = proof.access().authorityUntil(), deadline = c.deadline();
                    if (until != null && until.isBefore(deadline)) deadline = until;
                    T result = pin.apply(new Read(c.id(), current, deadline, time.proof()));
                    access.finishRead(c, proof);
                    return result;
                });
    }

    private ProjectAuthority.ScopeProof edit(Caller c, Key key, String expected) {
        if (projects.lock(key.project()) == null) missing();
        var owner = access.write(c, key.project());
        if (taskKind(key)) {
            var row = tasks.task(key.project(), key.document());
            if (row == null) missing();
            var representation = representation(tasks, key.project(), row);
            if (key.kind() == Kind.TASK) {
                if (!mayEdit(owner.dailyManager(), row.creatorId(), c.id())) missing();
            } else {
                if ("COMPLETED".equals(row.state())
                        || !mayExecute(owner.dailyManager(), assigned(representation, c.id())))
                    missing();
            }
            if (expected != null)
                ResourceVersion.requireRepresentation(expected, representation.tag(row));
        } else {
            if (!owner.dailyManager()) missing();
            checkStage(key, owner);
            if (expected != null)
                ResourceVersion.requireRepresentation(
                        expected, progressTag(key.project(), progressRow(tasks, key.project())));
        }
        return owner;
    }

    private static boolean taskKind(Key key) {
        return switch (key.kind()) {
            case TASK, TASK_COMPLETION -> true;
            case STAGE, MILESTONE -> false;
            default ->
                    throw new org.las.log.api.ApiException(
                            org.las.log.api.ApiErrorCode.RESOURCE_NOT_FOUND);
        };
    }

    private void checkStage(Key key, ProjectAuthority.ScopeProof owner) {
        String type = owner.access().project().projectType();
        if ((key.kind() == Kind.STAGE ? !"ENGINEERING".equals(type) : !"LONG_TERM".equals(type))
                || !tasks.stageExists(key.project(), key.document())) missing();
    }
}
