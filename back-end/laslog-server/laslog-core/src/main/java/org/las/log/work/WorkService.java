package org.las.log.work;

import static org.las.log.work.WorkCommands.*;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.text.MarkdownSummary;
import org.las.log.interaction.ContentLikes;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectActivityEvents;
import org.las.log.project.ProjectAuthority;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.reference.ReferenceMarkdown;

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
            List<String> tags) {
        public Content(long version, String title, String summary, String body, boolean confirmed) {
            this(version, title, summary, body, confirmed, null);
        }
    }

    public record Tags(List<String> items, String version) {}

    public record Lifecycle(long version, String action, boolean confirmed) {}

    public record Visibility(long version, String visibility, boolean confirmed) {}

    public record VisitorAdmission(long version, boolean enabled, boolean confirmed) {}

    public record ListQuery(
            String relationship,
            String ownerType,
            UUID ownerId,
            String state,
            Integer limit,
            String cursor) {}

    public record Owner(
            String type,
            UUID id,
            @JsonInclude(JsonInclude.Include.NON_NULL) WorkAttributionMapper.Person person) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Detail(
            UUID workId,
            Owner owner,
            String title,
            String summary,
            String body,
            String state,
            boolean everPublished,
            String visibility,
            Boolean visitorAdmission,
            UUID coverFileId,
            String version,
            Instant createdAt,
            Instant updatedAt,
            ContentLikes.State likes) {}

    public record Authority(
            boolean readable,
            boolean mutable,
            boolean edit,
            boolean publish,
            boolean archive,
            boolean visibilityManage,
            boolean visitorAdmissionManage,
            boolean attributionManage,
            boolean draftDelete,
            boolean deletionRequest,
            boolean deletionCancel,
            boolean owner,
            boolean platformReview) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    private final WorkAccess access;
    private final WorkAuthority authority;
    private final ProjectAuthority projects;
    private final WorkMapper works;
    private final WorkAttributionMapper attributions;
    private final WorkFileMapper files;
    private final WorkCommands commands;
    private final WorkText text;
    private final WorkImageReferences references;
    private final WorkImages images;
    private final ProtectedCursor cursors;
    private final WorkCatalogue catalogue;
    private final ContentLikes likes;
    private final ProjectActivityEvents activity;

    public WorkService(
            WorkAccess access,
            WorkAuthority authority,
            ProjectAuthority projects,
            WorkMapper works,
            WorkAttributionMapper attributions,
            WorkFileMapper files,
            WorkCommands commands,
            WorkText text,
            WorkImageReferences references,
            WorkImages images,
            ProtectedCursor cursors,
            WorkCatalogue catalogue,
            ContentLikes likes,
            ProjectActivityEvents activity) {
        this.access = access;
        this.authority = authority;
        this.projects = projects;
        this.works = works;
        this.attributions = attributions;
        this.files = files;
        this.commands = commands;
        this.text = text;
        this.references = references;
        this.images = images;
        this.cursors = cursors;
        this.catalogue = catalogue;
        this.likes = likes;
        this.activity = activity;
    }

    public Receipt create(
            EntryActor actor,
            Create body,
            String key,
            String request,
            InterventionContext intervention) {
        return commands.mutation(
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
        return commands.mutation(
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
        return commands.mutation(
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
        return commands.mutation(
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
        return commands.mutation(
                actor,
                id,
                "WORK_VISITOR_ADMISSION_CHANGED",
                request,
                () -> visitorAdmissionCommand(actor, id, body, match, key, request, intervention));
    }

    public Page<WorkCatalogue.Card> catalogue(EntryActor actor, WorkCatalogue.Query query) {
        return catalogue.list(actor, query);
    }

    public List<WorkCatalogue.SearchHit> search(EntryActor actor, String query, int limit) {
        return catalogue.search(actor, query, limit);
    }

    public Tags tags(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var work = authority.read(c.caller(), id).work();
                    var result = new Tags(works.tags(id), Long.toString(work.version()));
                    authority.read(c.caller(), id);
                    return result;
                });
    }

    public Detail detail(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var scope = authority.read(c.caller(), id);
                    var state =
                            WorkInteractions.visible(scope)
                                    ? likes.state(
                                            ContentLikes.Kind.WORK,
                                            id,
                                            c.caller().id(),
                                            c.caller().member() && !scope.frozen(),
                                            c.caller().member())
                                    : null;
                    var result = view(scope.work(), null, works.cover(id), state);
                    authority.read(c.caller(), id);
                    return result;
                });
    }

    public Page<Detail> list(EntryActor actor, ListQuery query) {
        if (query == null) invalid();
        String relationship = query.relationship() == null ? "READABLE" : query.relationship();
        if (!Set.of("READABLE", "MANAGEABLE", "MINE").contains(relationship)
                || query.ownerType() != null
                        && !Set.of("PERSONAL", "PROJECT").contains(query.ownerType())
                || query.state() != null
                        && !Set.of("DRAFT", "PUBLISHED", "ARCHIVED").contains(query.state()))
            invalid();
        int limit = PageParameters.of(query.limit(), query.cursor()).limit();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var binding =
                            binding(
                                    c,
                                    "WORKS",
                                    "ALL",
                                    hash(
                                            relationship,
                                            query.ownerType(),
                                            query.ownerId(),
                                            query.state()),
                                    "CREATED_DESC",
                                    limit);
                    var page =
                            query.cursor() == null
                                    ? cursors.first(binding)
                                    : cursors.read(binding, query.cursor());
                    Instant last = page.lastTime() == null ? null : Instant.parse(page.lastTime());
                    var initial = listRows(c, query, relationship, last, page.lastId(), limit + 1);
                    var parents =
                            initial.stream()
                                    .map(row -> row.work().projectId())
                                    .filter(Objects::nonNull)
                                    .distinct()
                                    .sorted()
                                    .toList();
                    if (!parents.isEmpty()
                            && works.lockReadParents(parents).size() != parents.size()) missing();
                    var ids = initial.stream().map(WorkMapper.Access::workId).sorted().toList();
                    if (!ids.isEmpty() && works.lockReadWorks(ids).size() != ids.size()) missing();
                    var rows = listRows(c, query, relationship, last, page.lastId(), limit + 1);
                    if (!initial.equals(rows)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    for (var row : rows) authority.deadline(row);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var tail = rows.getLast().work();
                        next =
                                cursors.next(
                                        binding, page, tail.createdAt().toString(), tail.workId());
                    }
                    var owners =
                            rows.stream()
                                    .map(WorkMapper.Access::work)
                                    .filter(work -> work.ownerType().equals("PERSONAL"))
                                    .map(WorkMapper.Row::ownerId)
                                    .distinct()
                                    .toList();
                    var people = new HashMap<UUID, WorkAttributionMapper.Person>();
                    if (!owners.isEmpty())
                        for (var person : attributions.people(owners))
                            people.put(person.principalId(), person);
                    var covers = new HashMap<UUID, UUID>();
                    if (!rows.isEmpty()) {
                        for (var cover : works.covers(rows))
                            covers.put(cover.workId(), cover.fileId());
                    }
                    var liked =
                            likes.batch(
                                    ContentLikes.Kind.WORK,
                                    rows.stream()
                                            .filter(WorkInteractions::visible)
                                            .map(WorkMapper.Access::workId)
                                            .toList(),
                                    c.caller().id(),
                                    false,
                                    c.caller().member());
                    var result =
                            new Page<>(
                                    rows.stream()
                                            .map(
                                                    row -> {
                                                        var work = row.work();
                                                        var person =
                                                                work.ownerType().equals("PERSONAL")
                                                                        ? people.get(work.ownerId())
                                                                        : null;
                                                        return view(
                                                                work,
                                                                person,
                                                                covers.get(work.workId()),
                                                                WorkInteractions.visible(row)
                                                                        ? ContentLikes.forTarget(
                                                                                liked,
                                                                                work.workId(),
                                                                                c.caller().member()
                                                                                        && !row
                                                                                                .frozen(),
                                                                                c.caller().member())
                                                                        : null);
                                                    })
                                            .toList(),
                                    next);
                    if (!initial.equals(
                            listRows(c, query, relationship, last, page.lastId(), limit + 1)))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return result;
                });
    }

    private List<WorkMapper.Access> listRows(
            WorkAccess.Context c,
            ListQuery query,
            String relationship,
            Instant last,
            UUID lastId,
            int limit) {
        return works.list(
                c.caller().id(),
                c.caller().member(),
                WorkAccess.platform(c),
                relationship,
                query.ownerType(),
                query.ownerId(),
                query.state(),
                last,
                lastId,
                limit,
                commands.now());
    }

    public Authority authority(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var scope = authority.read(c.caller(), id);
                    boolean edit = can(c, scope, "work.edit"),
                            publish = can(c, scope, "work.publish"),
                            archive = can(c, scope, "work.archive"),
                            attribution = can(c, scope, "work.attribution.manage"),
                            draft = can(c, scope, "work.draft.delete");
                    boolean personal = scope.work().ownerType().equals("PERSONAL");
                    return new Authority(
                            true,
                            !scope.frozen() && edit,
                            edit,
                            publish,
                            archive,
                            personal && can(c, scope, "work.visibility.manage"),
                            personal && can(c, scope, "work.visitor_admission.manage"),
                            attribution,
                            draft,
                            scope.owner(),
                            scope.owner(),
                            scope.owner(),
                            WorkAccess.platform(c));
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
        String generated =
                summary == null
                        ? MarkdownSummary.extract(ReferenceMarkdown.stripForSummary(content))
                        : null;
        return access.withContentCaller(
                actor,
                intervention,
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    WorkAccess.member(c);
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
                    if (generated != null) required(works.generatedSummary(id, generated));
                    if (tags != null && !tags.isEmpty()) replaceTags(id, tags);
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
        var tags = body.tags() == null ? null : WorkTags.normalize(body.tags());
        String fingerprint =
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
        var replay =
                access.withContentCaller(
                        actor,
                        intervention,
                        c -> {
                            var prior = commands.replay(c, key, fingerprint);
                            if (prior == null)
                                authority.write(c.caller(), id, "work.edit", false, intervention);
                            return prior;
                        });
        if (replay != null) return replay;
        String generated =
                summary == null
                        ? MarkdownSummary.extract(ReferenceMarkdown.stripForSummary(content))
                        : null;
        Set<UUID> ids = references.localImageIds(id, content);
        var prepared = images.prepare(actor, id, ids, intervention);
        return access.withContentCaller(
                actor,
                intervention,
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
                    required(
                            works.content(
                                    id, title, summary, content, !old.equals(ids), commands.now()));
                    required(works.generatedSummary(id, generated));
                    if (tags != null) replaceTags(id, tags);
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
                body.action(),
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
                    required(works.state(id, target, commands.now()));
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
            java.util.function.Function<WorkAccess.Context, String> mutation,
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

    private boolean can(WorkAccess.Context c, WorkMapper.Access scope, String key) {
        if (!WorkAuthority.mutable(scope, key.equals("work.archive"))) return false;
        if (scope.work().ownerType().equals("PERSONAL")) return scope.owner();
        return WorkAuthority.ordinaryProjectAction(scope, key);
    }

    public Receipt operation(EntryActor actor, UUID id) {
        return access.withOrdinaryCaller(actor, false, c -> receipt(c, commands.byId(c, id)));
    }

    public Receipt operationByKey(EntryActor actor, String key) {
        return access.withOrdinaryCaller(actor, false, c -> receipt(c, commands.byKey(c, key)));
    }

    private Receipt receipt(WorkAccess.Context c, Receipt row) {
        if (!row.action().equals("WORK_ATTRIBUTION_WITHDRAWN")
                && !row.action().equals("WORK_ATTRIBUTION_REJECTED")) access.requireReady(c);
        return row;
    }

    private static Detail view(
            WorkMapper.Row row,
            WorkAttributionMapper.Person person,
            UUID cover,
            ContentLikes.State likes) {
        return new Detail(
                row.workId(),
                new Owner(row.ownerType(), row.ownerId(), person),
                row.title(),
                row.summary(),
                row.body(),
                row.state(),
                row.everPublished(),
                row.visibility(),
                row.projectId() == null ? row.visitorAdmission() : null,
                cover,
                Long.toString(row.version()),
                row.createdAt(),
                row.updatedAt(),
                likes);
    }

    public static ProtectedCursor.Context binding(
            WorkAccess.Context c,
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
