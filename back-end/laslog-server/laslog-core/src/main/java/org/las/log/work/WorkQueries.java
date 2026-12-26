package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.work.WorkService.binding;
import static org.las.log.work.WorkService.source;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.interaction.ContentLikes;
import org.las.log.platform.entry.EntryActor;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceProjection;
import org.las.log.time.TimeAuthority;
import org.las.log.work.WorkService.Page;

/** Current work views and bounded, rights-pinned listings. */
public final class WorkQueries {
    public record Tags(List<String> items, String version) {}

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
            ContentLikes.State likes,
            @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean referenceContent) {}

    public record WorkspaceCard(UUID workId, String title, String state, Instant updatedAt) {}

    public record Body(String version, String markdown, List<ReferenceProjection> resources) {}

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

    private final ContentAccess access;
    private final WorkAuthority authority;
    private final WorkMapper works;
    private final WorkAttributionMapper attributions;
    private final ProtectedCursor cursors;
    private final ContentLikes likes;
    private final ReferenceDocuments referenceDocuments;
    private final TimeAuthority time;

    public WorkQueries(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkAttributionMapper attributions,
            ProtectedCursor cursors,
            ContentLikes likes,
            ReferenceDocuments referenceDocuments,
            TimeAuthority time) {
        this.access = access;
        this.authority = authority;
        this.works = works;
        this.attributions = attributions;
        this.cursors = cursors;
        this.likes = likes;
        this.referenceDocuments = referenceDocuments;
        this.time = time;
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
                    var result =
                            view(
                                    scope.work(),
                                    null,
                                    works.cover(id),
                                    state,
                                    scope.referenceContent());
                    authority.read(c.caller(), id);
                    return result;
                });
    }

    public Body readerBody(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                caller -> {
                    var work = authority.read(caller.caller(), id).work();
                    var page =
                            referenceDocuments.read(
                                    caller.caller(), source(id), work.body(), false);
                    authority.read(caller.caller(), id);
                    return new Body(
                            Long.toString(work.version()), page.markdown(), page.resources());
                });
    }

    public Body authorBody(EntryActor actor, UUID id) {
        return access.withContentCaller(
                actor,
                false,
                caller -> {
                    var work =
                            authority.write(caller.caller(), id, "work.edit", false, null).work();
                    return new Body(Long.toString(work.version()), work.body(), null);
                });
    }

    /** The first three MINE results, without detail hydration or a continuation token. */
    public List<WorkspaceCard> workspacePreview(EntryActor actor) {
        int limit = 3;
        return access.withContentReader(
                actor,
                true,
                c -> {
                    // Keep the same lookahead in the proof window even though Home has no cursor.
                    var initial = workspaceRows(c, limit + 1);
                    lockList(
                            initial.stream()
                                    .map(WorkMapper.WorkspaceRow::projectId)
                                    .filter(Objects::nonNull)
                                    .distinct()
                                    .sorted()
                                    .toList(),
                            initial.stream()
                                    .map(WorkMapper.WorkspaceRow::workId)
                                    .sorted()
                                    .toList());
                    var rows = workspaceRows(c, limit + 1);
                    if (!initial.equals(rows)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    for (var row : rows)
                        if (row.supportUntil() != null) time.before(row.supportUntil());
                    var cards =
                            rows.stream()
                                    .limit(limit)
                                    .map(
                                            row ->
                                                    new WorkspaceCard(
                                                            row.workId(),
                                                            row.title(),
                                                            row.state(),
                                                            row.updatedAt()))
                                    .toList();
                    if (!initial.equals(workspaceRows(c, limit + 1)))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return cards;
                });
    }

    private List<WorkMapper.WorkspaceRow> workspaceRows(ContentAccess.Context c, int limit) {
        return works.workspacePreview(
                c.caller().id(),
                c.caller().member(),
                ContentAccess.platform(c),
                limit,
                time.instant().truncatedTo(ChronoUnit.MICROS));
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
                    lockList(
                            parents,
                            initial.stream().map(WorkMapper.Access::workId).sorted().toList());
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
                                                                        : null,
                                                                row.referenceContent());
                                                    })
                                            .toList(),
                                    next);
                    if (!initial.equals(
                            listRows(c, query, relationship, last, page.lastId(), limit + 1)))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return result;
                });
    }

    private void lockList(List<UUID> parents, List<UUID> ids) {
        if (!parents.isEmpty() && works.lockReadParents(parents).size() != parents.size())
            missing();
        if (!ids.isEmpty() && works.lockReadWorks(ids).size() != ids.size()) missing();
    }

    private List<WorkMapper.Access> listRows(
            ContentAccess.Context c,
            ListQuery query,
            String relationship,
            Instant last,
            UUID lastId,
            int limit) {
        return works.list(
                c.caller().id(),
                c.caller().member(),
                ContentAccess.platform(c),
                relationship,
                query.ownerType(),
                query.ownerId(),
                query.state(),
                last,
                lastId,
                limit,
                time.instant().truncatedTo(ChronoUnit.MICROS));
    }

    public Authority authority(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var scope = authority.read(c.caller(), id);
                    boolean edit = can(scope, "work.edit"),
                            publish = can(scope, "work.publish"),
                            archive = can(scope, "work.archive"),
                            attribution = can(scope, "work.attribution.manage"),
                            draft = can(scope, "work.draft.delete");
                    boolean personal = scope.work().ownerType().equals("PERSONAL");
                    return new Authority(
                            true,
                            !scope.frozen() && edit,
                            edit,
                            publish,
                            archive,
                            personal && can(scope, "work.visibility.manage"),
                            personal && can(scope, "work.visitor_admission.manage"),
                            attribution,
                            draft,
                            scope.owner(),
                            scope.owner(),
                            scope.owner(),
                            ContentAccess.platform(c));
                });
    }

    private static boolean can(WorkMapper.Access scope, String key) {
        if (!WorkAuthority.mutable(scope, key.equals("work.archive"))) return false;
        if (scope.work().ownerType().equals("PERSONAL")) return scope.owner();
        return WorkAuthority.ordinaryProjectAction(scope, key);
    }

    private static Detail view(
            WorkMapper.Row row,
            WorkAttributionMapper.Person person,
            UUID cover,
            ContentLikes.State likes,
            boolean tracked) {
        return new Detail(
                row.workId(),
                new Owner(row.ownerType(), row.ownerId(), person),
                row.title(),
                row.summary(),
                ReferenceDocuments.neutralBody(row.body(), tracked),
                row.state(),
                row.everPublished(),
                row.visibility(),
                row.projectId() == null ? row.visitorAdmission() : null,
                cover,
                Long.toString(row.version()),
                row.createdAt(),
                row.updatedAt(),
                likes,
                tracked);
    }
}
