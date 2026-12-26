package org.las.log.project;

import static org.las.log.project.ProjectTaskAccess.*;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectMembershipMapper.Operation;
import org.las.log.project.ProjectMembershipService.Receipt;

/** One locked project command, with shared project receipt, audit and required outbox. */
final class ProjectTaskWrite {
    record Request(String match, String key, String requestId) {}

    record Command(
            ProjectTaskAccess.Caller caller,
            UUID project,
            ProjectAuthority.ScopeProof scope,
            boolean manager,
            Instant at,
            Operation replay) {
        UUID actor() {
            return caller.id();
        }
    }

    record Change(
            UUID target,
            boolean changed,
            Boolean deletedByCreator,
            String noticeKind,
            List<UUID> recipients,
            UUID readyTarget) {
        static Change changed(UUID target) {
            return new Change(target, true, null, null, List.of(), null);
        }

        static Change changed(UUID target, String kind, List<UUID> recipients) {
            return new Change(target, true, null, kind, recipients, null);
        }

        static Change unchanged(UUID target) {
            return new Change(target, false, null, null, List.of(), null);
        }

        Change ready(UUID scope) {
            return new Change(target, changed, deletedByCreator, noticeKind, recipients, scope);
        }
    }

    private final ProjectTaskAccess access;
    private final ProjectTaskMapper tasks;
    private final ProjectMembershipMapper projects;
    private final PlatformJournal journal;

    ProjectTaskWrite(
            ProjectTaskAccess access,
            ProjectTaskMapper tasks,
            ProjectMembershipMapper projects,
            PlatformJournal journal) {
        this.access = access;
        this.tasks = tasks;
        this.projects = projects;
        this.journal = journal;
    }

    Receipt run(
            EntryActor actor,
            UUID project,
            Request request,
            String action,
            List<?> input,
            Consumer<Command> authorize,
            Function<Command, Change> write) {
        return runWith(
                actor,
                project,
                request,
                action,
                input,
                c -> {
                    authorize.accept(c);
                    return null;
                },
                (c, ignored) -> write.apply(c));
    }

    <T> Receipt runWith(
            EntryActor actor,
            UUID project,
            Request request,
            String action,
            List<?> input,
            Function<Command, T> authorize,
            BiFunction<Command, T, Change> write) {
        if (request == null
                || request.key() == null
                || !request.key().matches("[A-Za-z0-9._:-]{8,128}")) invalid();
        String fingerprint =
                ProjectRoleFingerprint.digest(
                        Arrays.asList(action, project, request.match(), input));
        return access.run(
                actor,
                true,
                caller -> {
                    if (!projects.keyLock(caller.id(), request.key())) unavailable();
                    var parent = projects.lock(project);
                    if (parent == null) missing();
                    var scope = access.write(caller, project);
                    var previous = projects.key(caller.id(), request.key());
                    Operation replay = null;
                    if (previous != null) {
                        if (previous.fingerprint() == null
                                || !fingerprint.equals(previous.fingerprint())
                                || !access.now().isBefore(previous.expiresAt())) {
                            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                        }
                        access.before(previous.expiresAt());
                        replay = projects.operation(previous.operationId(), caller.id());
                        if (replay == null) unavailable();
                        access.before(replay.retainUntil());
                    }
                    var command =
                            new Command(
                                    caller,
                                    project,
                                    scope,
                                    scope.dailyManager(),
                                    access.now(),
                                    replay);
                    T authorized = authorize.apply(command);
                    if (replay != null) {
                        access.finishWrite(caller, scope);
                        return receipt(
                                replay,
                                true,
                                projects.operationNotificationRecorded(replay.operationId()));
                    }
                    var change = write.apply(command, authorized);
                    Instant retain = command.at().atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
                    UUID event = BusinessIds.at(command.at());
                    String decision = change.changed() ? "CHANGE_CONFIRMED" : "NO_CHANGE";
                    audit(command, event, action, change.target(), decision, request, retain);
                    for (UUID recipient : change.recipients())
                        require(
                                journal.publish(
                                        event, recipient, change.noticeKind(), command.at()));
                    var operation =
                            new Operation(
                                    BusinessIds.at(command.at()),
                                    caller.id(),
                                    project,
                                    change.target(),
                                    action,
                                    "SUCCEEDED",
                                    parent.managementVersion(),
                                    parent.ownerSetVersion(),
                                    command.at(),
                                    retain);
                    boolean readinessNotified =
                            change.readyTarget() != null
                                    && publishReadiness(
                                            command, change.readyTarget(), request, retain);
                    boolean notified = readinessNotified || !change.recipients().isEmpty();
                    require(tasks.writeReceipt(operation, change.deletedByCreator(), notified));
                    require(
                            projects.keyInsert(
                                    caller.id(),
                                    request.key(),
                                    operation.operationId(),
                                    fingerprint,
                                    command.at()));
                    access.finishWrite(caller, scope);
                    return receipt(operation, false, notified);
                });
    }

    private boolean publishReadiness(
            Command command, UUID target, Request request, Instant retain) {
        var actor = command.caller().actor();
        var recipients =
                tasks.readinessAudience(command.project(), actor.issuer(), command.actor());
        UUID event = BusinessIds.at(command.at());
        String kind =
                command.scope().access().project().projectType().equals("ENGINEERING")
                        ? "PROJECT_READY_TO_COMPLETE"
                        : "PROJECT_MILESTONE_READY_TO_COMPLETE";
        audit(command, event, kind, target, "CHANGE_CONFIRMED", request, retain);
        for (UUID recipient : recipients)
            require(journal.publish(event, recipient, kind, command.at()));
        if (!recipients.equals(
                tasks.readinessAudience(command.project(), actor.issuer(), command.actor())))
            conflict();
        return !recipients.isEmpty();
    }

    private void audit(
            Command command,
            UUID event,
            String action,
            UUID target,
            String decision,
            Request request,
            Instant retain) {
        var actor = command.caller().actor();
        require(
                projects.change(
                        event,
                        command.project(),
                        command.actor(),
                        action,
                        target,
                        null,
                        command.at(),
                        retain));
        require(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                actor.issuer(),
                                actor.subject(),
                                action,
                                target,
                                "SUCCEEDED",
                                decision,
                                null,
                                null,
                                request.requestId(),
                                command.at(),
                                retain)));
    }

    private static Receipt receipt(Operation row, boolean repeated, boolean notified) {
        return new Receipt(
                row.operationId(),
                row.projectId(),
                row.action(),
                row.targetId(),
                row.outcome(),
                row.acceptedAt(),
                repeated,
                notified ? "INTENT_RECORDED" : "NOT_REQUIRED");
    }
}
