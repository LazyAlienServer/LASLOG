package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;

import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.text.InputText;
import org.las.log.authorization.ContentAccess;
import org.las.log.identity.session.*;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectAuthority;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.work.WorkCommands.Receipt;

/** Browser governance remains reversible only until the locally committed execution claim. */
public final class WorkDeletionService {
    public record Guard(long version, boolean confirmed) {}

    public record Cancel(long version, long requestVersion, boolean confirmed) {}

    public record Hold(
            long version, long requestVersion, boolean held, String reason, boolean confirmed) {}

    public record Current(
            UUID requestId,
            UUID workId,
            Instant requestedAt,
            Instant dueAt,
            String state,
            String revision) {}

    private final ContentAccess access;
    private final WorkAuthority authority;
    private final ProjectAuthority projects;
    private final WorkMapper works;
    private final WorkDeletionMapper deletions;
    private final WorkCommands commands;
    private final ContentCommandAudit commandAudit;
    private final PasswordEvidenceCustody passwords;

    public WorkDeletionService(
            ContentAccess access,
            WorkAuthority authority,
            ProjectAuthority projects,
            WorkMapper works,
            WorkDeletionMapper deletions,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            PasswordEvidenceCustody passwords) {
        this.access = access;
        this.authority = authority;
        this.projects = projects;
        this.works = works;
        this.deletions = deletions;
        this.commands = commands;
        this.commandAudit = commandAudit;
        this.passwords = passwords;
    }

    public Receipt draft(
            EntryActor actor,
            UUID work,
            Guard body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                work,
                "WORK_DRAFT_DELETED",
                request,
                () -> draftCommand(actor, work, body, match, key, request, intervention));
    }

    public Receipt request(
            EntryActor actor,
            UUID work,
            Guard body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                work,
                "WORK_DELETION_REQUESTED",
                request,
                () -> requestCommand(actor, work, body, match, key, request, intervention));
    }

    public Receipt cancel(
            EntryActor actor,
            UUID work,
            UUID id,
            Cancel body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                work,
                "WORK_DELETION_CANCELLED",
                request,
                () -> cancelCommand(actor, work, id, body, match, key, request, intervention));
    }

    public Receipt hold(
            EntryActor actor,
            UUID work,
            UUID id,
            Hold body,
            String match,
            String key,
            String request) {
        return commandAudit.mutation(
                actor,
                work,
                "WORK_DELETION_HELD",
                request,
                () -> holdCommand(actor, work, id, body, match, key, request));
    }

    private Receipt draftCommand(
            EntryActor actor,
            UUID work,
            Guard body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        String fingerprint = hash("DRAFT_DELETE", work, body, match, intervention);
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var before =
                            authority
                                    .write(
                                            c.caller(),
                                            work,
                                            "work.draft.delete",
                                            false,
                                            intervention)
                                    .work();
                    version(before.version(), body.version(), match);
                    if (!before.state().equals("DRAFT") || before.everPublished())
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    String action = WorkService.action("WORK_DRAFT_DELETED", intervention);
                    commands.record(
                            c, before, null, action, work, intervention, request, true, List.of());
                    deletions.purgeDraft(work);
                    return commands.store(
                            c,
                            work,
                            action,
                            work,
                            "SUCCEEDED",
                            before.version(),
                            before.filesVersion(),
                            key,
                            fingerprint);
                });
    }

    private Receipt requestCommand(
            EntryActor actor,
            UUID work,
            Guard body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        String fingerprint = hash("DELETION_REQUEST", work, body, match, intervention);
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    try {
                        return passwords.withRecent(
                                actor.login(),
                                () -> {
                                    var before =
                                            authority
                                                    .write(
                                                            c.caller(),
                                                            work,
                                                            "work.deletion.request",
                                                            true,
                                                            intervention)
                                                    .work();
                                    version(before.version(), body.version(), match);
                                    if (!before.everPublished())
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    var current = deletions.current(work);
                                    if (current != null && !current.state().equals("CANCELLED"))
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    Instant at = commands.now();
                                    UUID id = BusinessIds.at(at);
                                    required(
                                            deletions.insert(
                                                    new WorkDeletionMapper.Request(
                                                            id,
                                                            work,
                                                            before.ownerType(),
                                                            c.caller().id(),
                                                            at,
                                                            at.plusSeconds(604800),
                                                            "WAITING",
                                                            0,
                                                            before.state(),
                                                            before.visibility(),
                                                            null,
                                                            null,
                                                            null)));
                                    required(works.advance(work, false, at));
                                    var after = works.find(work);
                                    String action =
                                            WorkService.action(
                                                    "WORK_DELETION_REQUESTED", intervention);
                                    commands.record(
                                            c,
                                            before,
                                            after,
                                            action,
                                            id,
                                            intervention,
                                            request,
                                            true,
                                            List.of());
                                    return commands.store(
                                            c,
                                            work,
                                            action,
                                            id,
                                            "SUCCEEDED",
                                            after.version(),
                                            after.filesVersion(),
                                            key,
                                            fingerprint);
                                });
                    } catch (SecurityStateException expired) {
                        throw new ApiException(ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                    }
                });
    }

    public Current current(EntryActor actor, UUID work) {
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    authority.manager(c.caller(), work);
                    var row = deletions.current(work);
                    if (row == null) missing();
                    return view(row);
                });
    }

    private Receipt cancelCommand(
            EntryActor actor,
            UUID work,
            UUID id,
            Cancel body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        String fingerprint = hash("DELETION_CANCEL", work, id, body, match, intervention);
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var before = owner(c, work, "work.deletion.cancel", intervention);
                    var row = deletions.current(work);
                    bound(row, id, body.version(), body.requestVersion(), before, match);
                    if (!Set.of("WAITING", "HELD").contains(row.state()))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    if (!before.state().equals(row.previousState())
                            || !Objects.equals(before.visibility(), row.previousVisibility()))
                        unavailable();
                    required(deletions.state(id, "CANCELLED"));
                    required(works.advance(work, false, commands.now()));
                    var after = works.find(work);
                    String action = WorkService.action("WORK_DELETION_CANCELLED", intervention);
                    commands.record(
                            c, before, after, action, id, intervention, request, true, List.of());
                    return commands.store(
                            c,
                            work,
                            action,
                            id,
                            "SUCCEEDED",
                            after.version(),
                            after.filesVersion(),
                            key,
                            fingerprint);
                });
    }

    private Receipt holdCommand(
            EntryActor actor,
            UUID work,
            UUID id,
            Hold body,
            String match,
            String key,
            String request) {
        if (body == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        String reason = InputText.text(body.reason(), 512, true, false);
        String fingerprint =
                hash(
                        "DELETION_HOLD",
                        work,
                        id,
                        body.version(),
                        body.requestVersion(),
                        body.held(),
                        reason,
                        match);
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    if (!ContentAccess.platform(c))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    var before = works.find(work);
                    if (before == null) missing();
                    if (before.projectId() != null)
                        works.lockReadParents(List.of(before.projectId()));
                    before = works.lock(work);
                    var row = deletions.current(work);
                    bound(row, id, body.version(), body.requestVersion(), before, match);
                    if (!row.state().equals(body.held() ? "WAITING" : "HELD"))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    required(deletions.state(id, body.held() ? "HELD" : "WAITING"));
                    required(works.advance(work, false, commands.now()));
                    var after = works.find(work);
                    String action = body.held() ? "WORK_DELETION_HELD" : "WORK_DELETION_UNHELD";
                    var context = new InterventionContext("DISPUTE", reason);
                    commands.record(
                            c, before, after, action, id, context, request, true, List.of());
                    return commands.store(
                            c,
                            work,
                            action,
                            id,
                            "SUCCEEDED",
                            after.version(),
                            after.filesVersion(),
                            key,
                            fingerprint);
                });
    }

    private WorkMapper.Row owner(
            ContentAccess.Context c, UUID work, String key, InterventionContext intervention) {
        var before = works.find(work);
        if (before == null) missing();
        if (before.projectId() != null) {
            var proof =
                    projects.requireWorkCapability(
                            c.caller(), before.projectId(), "project." + key, false, intervention);
            projects.recheckWorkCapability(c.caller(), proof);
        } else if (intervention != null)
            ProjectAuthority.requireIntervention(c.caller(), intervention);
        else if (!c.caller().member() || !c.caller().id().equals(before.ownerPrincipalId()))
            missing();
        var row = works.lock(work);
        if (row == null) missing();
        return row;
    }

    private static void bound(
            WorkDeletionMapper.Request row,
            UUID id,
            long version,
            long requestVersion,
            WorkMapper.Row work,
            String match) {
        if (row == null || !row.requestId().equals(id)) missing();
        ContentCommandChecks.version(row.revision(), requestVersion, match);
        if (work.version() != version) throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private static Current view(WorkDeletionMapper.Request row) {
        return new Current(
                row.requestId(),
                row.workId(),
                row.requestedAt(),
                row.dueAt(),
                row.state(),
                Long.toString(row.revision()));
    }
}
