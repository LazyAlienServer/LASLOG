package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.work.WorkService.action;
import static org.las.log.work.WorkService.source;
import static org.las.log.work.WorkService.state;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.api.text.MarkdownSummary;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectAuthority;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceMentions;
import org.las.log.reference.ReferenceProjection;
import org.las.log.work.WorkCommands.Receipt;

/** Creates and edits the current work content and qualifies its proposed references. */
public final class WorkAuthoring {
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
    private final ReferenceDocuments referenceDocuments;
    private final ReferenceMentions referenceMentions;

    public WorkAuthoring(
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
                                    authority.mentionAudience(context.caller(), id))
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
                            authority.mentionAudience(context.caller(), id));
                });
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
                                    authority.mentionAudience(c.caller(), id),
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
}
