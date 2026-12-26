package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.text.MarkdownSummary;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectActivityEvents;
import org.las.log.project.ProjectAuthority;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceMentions;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceSource;
import org.las.log.work.WorkCommands.Receipt;

/** Only current content is persisted; inventory transfers do not advance its CAS version. */
public final class WorkService {
    public record Create(
            String ownerType,
            UUID projectId,
            String title,
            String summary,
            String body,
            boolean confirmed,
            List<String> tags) {
        public Create(
                String ownerType,
                UUID projectId,
                String title,
                String summary,
                String body,
                boolean confirmed) {
            this(ownerType, projectId, title, summary, body, confirmed, null);
        }
    }

    public record Content(
            long version,
            String title,
            String summary,
            String body,
            boolean confirmed,
            List<String> tags,
            List<UUID> notifyMentions) {
        public Content(
                long version,
                String title,
                String summary,
                String body,
                boolean confirmed,
                List<String> tags) {
            this(version, title, summary, body, confirmed, tags, List.of());
        }

        public Content(long version, String title, String summary, String body, boolean confirmed) {
            this(version, title, summary, body, confirmed, null, List.of());
        }
    }

    public record Lifecycle(
            long version, String action, boolean confirmed, List<UUID> notifyMentions) {}

    public record Visibility(long version, String visibility, boolean confirmed) {}

    public record VisitorAdmission(long version, boolean enabled, boolean confirmed) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    private final ContentAccess access;
    private final WorkAuthority authority;
    private final ProjectAuthority projects;
    private final WorkMapper works;
    private final WorkAttributionMapper attributions;
    private final WorkFileMapper files;
    private final WorkCommands commands;
    private final ContentCommandAudit commandAudit;
    private final WorkText text;
    private final WorkImageReferences references;
    private final WorkImages images;
    private final ProjectActivityEvents activity;
    private final ReferenceDocuments referenceDocuments;
    private final ReferenceMentions referenceMentions;

    public WorkService(
            ContentAccess access,
            WorkAuthority authority,
            ProjectAuthority projects,
            WorkMapper works,
            WorkAttributionMapper attributions,
            WorkFileMapper files,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            WorkText text,
            WorkImageReferences references,
            WorkImages images,
            ProjectActivityEvents activity,
            ReferenceDocuments referenceDocuments,
            ReferenceMentions referenceMentions) {
        this.access = access;
        this.authority = authority;
        this.projects = projects;
        this.works = works;
        this.attributions = attributions;
        this.files = files;
        this.commands = commands;
        this.commandAudit = commandAudit;
        this.text = text;
        this.references = references;
        this.images = images;
        this.activity = activity;
        this.referenceDocuments = referenceDocuments;
        this.referenceMentions = referenceMentions;
    }

    public Receipt create(
            EntryActor actor,
            Create body,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                null,
                "WORK_CREATED",
                request,
                () -> createCommand(actor, body, key, request, intervention));
    }

    public Receipt content(
            EntryActor actor,
            UUID id,
            Content body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commandAudit.mutation(
                actor,
                id,
                "WORK_CONTENT_UPDATED",
                request,
                () -> contentCommand(actor, id, body, match, key, request, intervention));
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

    public List<ReferenceProjection> referenceTargets(
            EntryActor actor, UUID id, List<ReferenceKey> targets) {
        return access.withCaller(
                actor,
                List.of(),
                context -> {
                    authority.write(context.caller(), id, "work.edit", false, null);
                    return referenceDocuments.qualify(context.caller(), targets);
                });
    }

    public List<ReferenceProjection> publicationMentions(EntryActor actor, UUID id, long expected) {
        return access.withCaller(
                actor,
                List.of(),
                context -> {
                    var work =
                            authority
                                    .write(context.caller(), id, "work.publish", false, null)
                                    .work();
                    if (work.version() != expected)
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    state(work, "DRAFT");
                    var source = source(id);
                    return referenceDocuments.tracked(source, work.body())
                            ? referenceMentions.candidates(
                                    context.caller(),
                                    source,
                                    work.body(),
                                    mentionAudience(context, id))
                            : List.of();
                });
    }

    public List<ReferenceProjection> editPublicationMentions(
            EntryActor actor, UUID id, long expected, Set<UUID> proposedUsers) {
        return access.withCaller(
                actor,
                List.of(),
                context -> {
                    var work =
                            authority.write(context.caller(), id, "work.edit", false, null).work();
                    if (work.version() != expected)
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    state(work, "PUBLISHED");
                    return referenceMentions.candidates(
                            context.caller(),
                            source(id),
                            proposedUsers,
                            mentionAudience(context, id));
                });
    }

    private ReferenceMentions.Audience mentionAudience(ContentAccess.Context context, UUID id) {
        return ids ->
                Set.copyOf(
                        works.mentionReaders(id, ids, context.caller().issuer(), commands.now()));
    }

    static ReferenceSource source(UUID id) {
        return new ReferenceSource(ReferenceSource.Field.WORK_BODY, id, null);
    }

    private Receipt createCommand(
            EntryActor actor,
            Create body,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        if (!Set.of("PERSONAL", "PROJECT").contains(body.ownerType())
                || body.ownerType().equals("PERSONAL") != (body.projectId() == null)) invalid();
        String title = text.title(body.title()),
                summary = text.summary(body.summary()),
                content = text.body(body.body());
        var tags = body.tags() == null ? null : WorkTags.normalize(body.tags());
        String base =
                hash(
                        "WORK_CREATED",
                        body.ownerType(),
                        body.projectId(),
                        title,
                        summary,
                        content,
                        intervention);
        String fingerprint = tagFingerprint(base, tags);
        var graph = ReferenceDocuments.prepare(content);
        String generated = summary == null ? MarkdownSummary.extract(graph.summarySource()) : null;
        return access.withContentCaller(
                actor,
                intervention != null,
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    ContentAccess.member(c);
                    ProjectAuthority.WorkScopeProof proof = null;
                    if (body.projectId() != null)
                        proof =
                                projects.requireWorkCapability(
                                        c.caller(),
                                        body.projectId(),
                                        "project.work.create",
                                        true,
                                        intervention);
                    else if (intervention != null) invalid();
                    Instant at = commands.now();
                    UUID id = BusinessIds.at(at);
                    if (!references.localImageIds(id, content).isEmpty()) missing();
                    var row =
                            new WorkMapper.Row(
                                    id,
                                    body.ownerType(),
                                    body.projectId() == null ? c.caller().id() : null,
                                    body.projectId(),
                                    c.caller().id(),
                                    title,
                                    summary,
                                    content,
                                    "DRAFT",
                                    false,
                                    body.projectId() == null ? "MEMBER_VISIBLE" : null,
                                    false,
                                    0,
                                    0,
                                    0,
                                    at,
                                    at);
                    required(works.create(row));
                    required(attributions.insertCreator(id, BusinessIds.at(at)));
                    if (generated != null) required(works.generatedSummary(id, generated));
                    if (tags != null && !tags.isEmpty()) replaceTags(id, tags);
                    referenceDocuments.replace(c.caller(), source(id), graph, false);
                    commands.record(
                            c,
                            row,
                            row,
                            action("WORK_CREATED", intervention),
                            id,
                            intervention,
                            request,
                            false,
                            List.of());
                    if (proof != null) projects.recheckWorkCapability(c.caller(), proof);
                    return commands.store(
                            c,
                            id,
                            action("WORK_CREATED", intervention),
                            id,
                            "SUCCEEDED",
                            0L,
                            0L,
                            key,
                            fingerprint);
                });
    }

    private Receipt contentCommand(
            EntryActor actor,
            UUID id,
            Content body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        String title = text.title(body.title()),
                summary = text.summary(body.summary()),
                content = text.body(body.body());
        var notify = body.notifyMentions();
        if (notify == null || notify.size() > 100) invalid();
        var tags = body.tags() == null ? null : WorkTags.normalize(body.tags());
        String baselineFingerprint =
                tagFingerprint(
                        hash(
                                "CONTENT",
                                id,
                                body.version(),
                                title,
                                summary,
                                content,
                                match,
                                intervention),
                        tags);
        String fingerprint =
                notify.isEmpty() ? baselineFingerprint : hash(baselineFingerprint, notify);
        var replay =
                access.withContentCaller(
                        actor,
                        intervention != null,
                        c -> {
                            var prior = commands.replay(c, key, fingerprint);
                            if (prior == null)
                                authority.write(c.caller(), id, "work.edit", false, intervention);
                            return prior;
                        });
        if (replay != null) return replay;
        var graph = ReferenceDocuments.prepare(content);
        String generated = summary == null ? MarkdownSummary.extract(graph.summarySource()) : null;
        Set<UUID> ids = references.localImageIds(id, content);
        var prepared = images.prepare(actor, id, ids, intervention);
        return access.withContentCaller(
                actor,
                intervention != null,
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var before =
                            authority
                                    .write(c.caller(), id, "work.edit", false, intervention)
                                    .work();
                    version(before.version(), body.version(), match);
                    images.lockAndCache(id, ids, prepared);
                    var old = new HashSet<>(files.purpose(id, "INLINE_IMAGE"));
                    for (UUID removed : old)
                        if (!ids.contains(removed))
                            required(files.removeUse(id, removed, "INLINE_IMAGE"));
                    for (UUID added : ids)
                        if (!old.contains(added)) required(files.addUse(id, added, "INLINE_IMAGE"));
                    boolean changedBody = !Objects.equals(before.body(), content);
                    boolean published = before.state().equals("PUBLISHED");
                    if (!notify.isEmpty() && (!published || !changedBody)) invalid();
                    Instant at = commands.now();
                    required(works.content(id, title, summary, content, !old.equals(ids), at));
                    required(works.generatedSummary(id, generated));
                    if (tags != null) replaceTags(id, tags);
                    if (changedBody) {
                        var source = source(id);
                        referenceDocuments.replace(c.caller(), source, graph, false);
                        if (published)
                            referenceMentions.publish(
                                    c.caller(),
                                    source,
                                    graph,
                                    notify,
                                    mentionAudience(c, id),
                                    request,
                                    at);
                    }
                    var after = works.find(id);
                    String action = action("WORK_CONTENT_UPDATED", intervention);
                    commands.record(
                            c, before, after, action, id, intervention, request, false, List.of());
                    authority.write(c.caller(), id, "work.edit", false, intervention);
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

    private static String tagFingerprint(String base, List<WorkTags.Tag> tags) {
        if (tags == null) return base;
        return hash(
                base,
                tags.stream()
                        .map(tag -> hash(tag.key(), tag.label()))
                        .collect(java.util.stream.Collectors.joining()));
    }

    private void replaceTags(UUID id, List<WorkTags.Tag> tags) {
        works.lockTags(id, tags);
        works.removeTags(id, tags);
        if (!tags.isEmpty() && works.writeTags(id, tags) != tags.size())
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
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
                                mentionAudience(c, id),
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

    private static void state(WorkMapper.Row row, String expected) {
        if (!row.state().equals(expected)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
