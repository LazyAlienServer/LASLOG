package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectActivityEvents;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceMentions;
import org.las.log.reference.ReferenceSource;
import org.las.log.work.WorkCommands.Receipt;

/** Changes the work lifecycle and audience and exposes work command receipts. */
public final class WorkService {
    public record Lifecycle(
            long version, String action, boolean confirmed, List<UUID> notifyMentions) {}

    public record Visibility(long version, String visibility, boolean confirmed) {}

    public record VisitorAdmission(long version, boolean enabled, boolean confirmed) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    private final ContentAccess access;
    private final WorkAuthority authority;
    private final WorkMapper works;
    private final WorkCommands commands;
    private final ContentCommandAudit commandAudit;
    private final ProjectActivityEvents activity;
    private final ReferenceDocuments referenceDocuments;
    private final ReferenceMentions referenceMentions;

    public WorkService(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            ProjectActivityEvents activity,
            ReferenceDocuments referenceDocuments,
            ReferenceMentions referenceMentions) {
        this.access = access;
        this.authority = authority;
        this.works = works;
        this.commands = commands;
        this.commandAudit = commandAudit;
        this.activity = activity;
        this.referenceDocuments = referenceDocuments;
        this.referenceMentions = referenceMentions;
    }

    public Receipt lifecycle(
            EntryActor actor,
            UUID id,
            Lifecycle body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                id,
                "WORK_LIFECYCLE",
                request,
                () -> lifecycleCommand(actor, id, body, match, key, request, intervention));
    }

    public Receipt visibility(
            EntryActor actor,
            UUID id,
            Visibility body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                id,
                "WORK_VISIBILITY_CHANGED",
                request,
                () -> visibilityCommand(actor, id, body, match, key, request, intervention));
    }

    public Receipt visitorAdmission(
            EntryActor actor,
            UUID id,
            VisitorAdmission body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                id,
                "WORK_VISITOR_ADMISSION_CHANGED",
                request,
                () -> visitorAdmissionCommand(actor, id, body, match, key, request, intervention));
    }

    static ReferenceSource source(UUID id) {
        return new ReferenceSource(ReferenceSource.Field.WORK_BODY, id, null);
    }

    private Receipt lifecycleCommand(
            EntryActor actor,
            UUID id,
            Lifecycle body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null || body.action() == null) invalid();
        var notify = body.notifyMentions();
        if (notify == null
                || notify.size() > 100
                || (!notify.isEmpty() && !body.action().equals("PUBLISH"))) invalid();
        String capability =
                switch (body.action()) {
                    case "PUBLISH", "UNPUBLISH" -> "work.publish";
                    case "ARCHIVE", "RESTORE" -> "work.archive";
                    default -> throw new ApiException(ApiErrorCode.INVALID_REQUEST);
                };
        return change(
                actor,
                id,
                body.version(),
                body.confirmed(),
                match,
                key,
                request,
                intervention,
                capability,
                notify.isEmpty() ? body.action() : List.of(body.action(), notify),
                c -> {
                    var row = works.find(id);
                    String target =
                            switch (body.action()) {
                                case "PUBLISH" -> {
                                    state(row, "DRAFT");
                                    yield "PUBLISHED";
                                }
                                case "UNPUBLISH" -> {
                                    state(row, "PUBLISHED");
                                    yield "DRAFT";
                                }
                                case "ARCHIVE" -> {
                                    state(row, "PUBLISHED");
                                    yield "ARCHIVED";
                                }
                                case "RESTORE" -> {
                                    state(row, "ARCHIVED");
                                    yield "PUBLISHED";
                                }
                                default -> throw new IllegalStateException();
                            };
                    Instant at = commands.now();
                    required(works.state(id, target, at));
                    if (body.action().equals("PUBLISH")) {
                        var source = source(id);
                        String authored =
                                referenceDocuments.tracked(source, row.body()) ? row.body() : null;
                        referenceMentions.publish(
                                c.caller(),
                                source,
                                ReferenceDocuments.prepare(authored),
                                notify,
                                authority.mentionAudience(c.caller(), id),
                                request,
                                at);
                    }
                    return switch (body.action()) {
                        case "PUBLISH" -> "WORK_PUBLISHED";
                        case "UNPUBLISH" -> "WORK_UNPUBLISHED";
                        case "ARCHIVE" -> "WORK_ARCHIVED";
                        default -> "WORK_RESTORED";
                    };
                },
                body.action().equals("RESTORE"));
    }

    private Receipt visibilityCommand(
            EntryActor actor,
            UUID id,
            Visibility body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null || !Set.of("MEMBER_VISIBLE", "PRIVATE").contains(body.visibility()))
            invalid();
        return change(
                actor,
                id,
                body.version(),
                body.confirmed(),
                match,
                key,
                request,
                intervention,
                "work.visibility.manage",
                body.visibility(),
                c -> {
                    if (!works.find(id).ownerType().equals("PERSONAL")) invalid();
                    required(works.visibility(id, body.visibility(), commands.now()));
                    return "WORK_VISIBILITY_CHANGED";
                },
                false);
    }

    private Receipt visitorAdmissionCommand(
            EntryActor actor,
            UUID id,
            VisitorAdmission body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        return change(
                actor,
                id,
                body.version(),
                body.confirmed(),
                match,
                key,
                request,
                intervention,
                "work.visitor_admission.manage",
                body.enabled(),
                c -> {
                    if (!works.find(id).ownerType().equals("PERSONAL")) invalid();
                    required(works.admission(id, body.enabled(), commands.now()));
                    return "WORK_VISITOR_ADMISSION_CHANGED";
                },
                false);
    }

    private Receipt change(
            EntryActor actor,
            UUID id,
            long expected,
            boolean confirmed,
            String match,
            String key,
            String request,
            InterventionContext intervention,
            String capability,
            Object payload,
            java.util.function.Function<ContentAccess.Context, String> mutation,
            boolean allowArchived) {
        confirmed(confirmed);
        validKey(key);
        String fingerprint = hash(id, capability, expected, match, payload, intervention);
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var before =
                            authority
                                    .write(c.caller(), id, capability, allowArchived, intervention)
                                    .work();
                    version(before.version(), expected, match);
                    String action = action(mutation.apply(c), intervention);
                    var after = works.find(id);
                    boolean projectPublication =
                            before.projectId() != null
                                    && ("WORK_PUBLISHED".equals(action)
                                            || "PLATFORM_WORK_PUBLISHED".equals(action));
                    commands.record(
                            c,
                            before,
                            after,
                            action,
                            id,
                            intervention,
                            request,
                            !projectPublication,
                            List.of());
                    if (projectPublication && !before.everPublished()) {
                        activity.workFirstPublished(
                                actor, before.projectId(), id, request, after.updatedAt());
                    }
                    return commands.store(
                            c,
                            id,
                            action,
                            id,
                            "SUCCEEDED",
                            after.version(),
                            after.filesVersion(),
                            key,
                            fingerprint);
                });
    }

    public Receipt operation(EntryActor actor, UUID id) {
        return access.withOrdinaryCaller(actor, false, c -> receipt(c, commands.byId(c, id)));
    }

    public Receipt operationByKey(EntryActor actor, String key) {
        return access.withOrdinaryCaller(actor, false, c -> receipt(c, commands.byKey(c, key)));
    }

    private Receipt receipt(ContentAccess.Context c, Receipt row) {
        if (!row.action().equals("WORK_ATTRIBUTION_WITHDRAWN")
                && !row.action().equals("WORK_ATTRIBUTION_REJECTED")) access.requireReady(c);
        return row;
    }

    public static ProtectedCursor.Context binding(
            ContentAccess.Context c,
            String purpose,
            String scope,
            String filter,
            String order,
            int limit) {
        return new ProtectedCursor.Context(
                purpose,
                c.caller().id(),
                c.actor().login().loginId(),
                c.actor().login().processGeneration(),
                scope,
                filter,
                order,
                limit);
    }

    public static String action(String action, InterventionContext intervention) {
        return intervention == null ? action : "PLATFORM_" + action;
    }

    static void state(WorkMapper.Row row, String expected) {
        if (!row.state().equals(expected)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
