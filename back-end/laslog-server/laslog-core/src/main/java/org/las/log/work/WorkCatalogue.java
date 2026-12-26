package org.las.log.work;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.interaction.ContentLikes;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.ProfileDirectory.CommunityScope;
import org.las.log.time.TimeAuthority;

/** Current authorized catalogue projection and its aggregate-search seam. */
public final class WorkCatalogue {
    public record Query(
            String relationship,
            String state,
            UUID project,
            String author,
            UUID person,
            String q,
            List<String> tags,
            String tagMatch,
            String sort,
            Integer limit,
            String cursor,
            UUID anchor) {}

    record Selection(
            String relationship,
            String state,
            UUID project,
            String author,
            UUID person,
            String phrase,
            List<String> tokens,
            List<String> tags,
            boolean anyTag,
            String sort) {}

    record Point(int rank, Instant time, UUID id, boolean inclusive) {}

    public record Tag(String key, String label) {}

    public record TagSuggestion(
            String key, String label, long uses, @JsonIgnore Instant supportUntil) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Author(String handle, String displayName) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Card(
            UUID workId,
            String ownerType,
            String projectName,
            String title,
            String summary,
            String state,
            Instant firstPublishedAt,
            Instant updatedAt,
            UUID coverFileId,
            List<Author> authors,
            long authorCount,
            List<Tag> tags,
            ContentLikes.State likes) {}

    public record GovernanceQuery(
            String q,
            String ownerType,
            UUID project,
            UUID author,
            String state,
            String visibility,
            Instant updatedFrom,
            Instant updatedBefore,
            Integer limit,
            String cursor) {}

    record GovernanceFilter(
            String title,
            String ownerType,
            UUID project,
            UUID author,
            String state,
            String visibility,
            Instant updatedFrom,
            Instant updatedBefore) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record GovernanceRow(
            UUID workId,
            String title,
            String ownerType,
            String projectName,
            String authorLabel,
            String state,
            String visibility,
            boolean communityVisible,
            boolean deleting,
            Instant updatedAt) {}

    public record ProfileTotals(long personal, long participating, long likes) {}

    public record WorkspaceTotals(long works, long likes) {}

    public record SearchHit(
            UUID workId,
            String title,
            String summary,
            int matchRank,
            Instant updatedAt,
            UUID coverFileId,
            String authorLabel,
            String projectName) {}

    private final ContentAccess access;
    private final WorkMapper mapper;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;
    private final ContentLikes likes;

    public WorkCatalogue(
            ContentAccess access,
            WorkMapper mapper,
            ProtectedCursor cursors,
            TimeAuthority time,
            ContentLikes likes) {
        this.access = access;
        this.mapper = mapper;
        this.cursors = cursors;
        this.time = time;
        this.likes = likes;
    }

    public ProfileTotals profileTotals(CommunityScope scope) {
        var totals =
                stableTotals(
                        scope.viewer(),
                        true,
                        scope.platformReviewer(),
                        scope.actor().issuer(),
                        scope.person(),
                        false);
        return new ProfileTotals(totals.personal(), totals.participating(), totals.likes());
    }

    public WorkspaceTotals workspaceTotals(EntryActor actor) {
        return access.withContentReader(
                actor,
                true,
                context -> {
                    var principal = context.caller().id();
                    var totals =
                            stableTotals(
                                    principal,
                                    context.caller().member(),
                                    ContentAccess.platform(context),
                                    actor.issuer(),
                                    principal,
                                    true);
                    return new WorkspaceTotals(totals.works(), totals.likes());
                });
    }

    private WorkMapper.ContentTotals stableTotals(
            UUID viewer,
            boolean member,
            boolean platform,
            String issuer,
            UUID person,
            boolean workspace) {
        var before = time.instant();
        var parents =
                mapper.contentParents(
                        viewer, member, platform, issuer, person, workspace, before, true);
        var totals =
                mapper.contentTotals(viewer, member, platform, issuer, person, workspace, before);
        if (totals.supportUntil() != null) time.before(totals.supportUntil());
        var now = time.instant();
        if (!totals.equals(
                        mapper.contentTotals(
                                viewer, member, platform, issuer, person, workspace, now))
                || !parents.equals(
                        mapper.contentParents(
                                viewer, member, platform, issuer, person, workspace, now, false)))
            conflict();
        return totals;
    }

    public List<Card> profilePreview(CommunityScope scope) {
        var selection =
                select(
                        new Query(
                                "READABLE",
                                "PUBLISHED",
                                null,
                                null,
                                scope.person(),
                                null,
                                List.of(),
                                null,
                                null,
                                3,
                                null,
                                null));
        var reader =
                new Reader(scope.viewer(), true, scope.platformReviewer(), scope.actor().issuer());
        var initial = lockedRows(reader, selection, null, 3);
        var rows = project(initial, reader);
        if (!rows(reader, selection, null, 3).equals(initial)) conflict();
        deadlines(initial);
        return rows;
    }

    private record Reader(UUID viewer, boolean member, boolean platform, String issuer) {
        private Reader(ContentAccess.Context c) {
            this(
                    c.caller().id(),
                    c.caller().member(),
                    ContentAccess.platform(c),
                    c.actor().issuer());
        }
    }

    WorkService.Page<Card> list(EntryActor actor, Query query) {
        Selection selection = select(query);
        int limit = PageParameters.of(query.limit(), query.cursor()).limit();
        if (query.anchor() != null && query.cursor() != null) ContentCommandChecks.invalid();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var binding =
                            WorkService.binding(
                                    c,
                                    "WORK_CATALOGUE_V1",
                                    "ALL",
                                    ContentCommandChecks.hash(
                                            selection.relationship(),
                                            selection.state(),
                                            selection.project(),
                                            selection.author(),
                                            selection.person(),
                                            selection.phrase(),
                                            selection.anyTag(),
                                            ContentCommandChecks.hash(selection.tags().toArray())),
                                    selection.sort(),
                                    limit);
                    if (selection.state().equals("PUBLISHED")
                            && selection.relationship().equals("READABLE"))
                        binding = binding.forLoginLifetime();
                    var page =
                            query.cursor() == null
                                    ? cursors.first(binding)
                                    : cursors.read(binding, query.cursor());
                    Point point = null;
                    WorkMapper.CatalogueRow anchor = null;
                    if (query.anchor() != null) {
                        var exact =
                                rows(
                                        new Reader(c),
                                        selection,
                                        new Point(0, null, query.anchor(), true),
                                        1);
                        if (exact.isEmpty()) ContentCommandChecks.missing();
                        anchor = exact.getFirst();
                        point = new Point(anchor.rank(), anchor.sortTime(), anchor.id(), true);
                    } else if (page.lastTime() != null) {
                        var position = page.lastTime().split("\\|", 2);
                        point =
                                new Point(
                                        Integer.parseInt(position[0]),
                                        Instant.parse(position[1]),
                                        page.lastId(),
                                        false);
                    }
                    var reader = new Reader(c);
                    var initial = lockedRows(reader, selection, point, limit + 1);
                    if (anchor != null && (initial.isEmpty() || !initial.getFirst().equals(anchor)))
                        conflict();
                    var visible = initial.size() > limit ? initial.subList(0, limit) : initial;
                    var cards = project(visible, reader);
                    if (!rows(reader, selection, point, limit + 1).equals(initial)) conflict();
                    deadlines(initial);
                    String next = null;
                    if (initial.size() > limit) {
                        var tail = visible.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        tail.rank() + "|" + tail.sortTime(),
                                        tail.id());
                    }
                    return new WorkService.Page<>(cards, next);
                });
    }

    public WorkService.Page<GovernanceRow> platformList(EntryActor actor, GovernanceQuery request) {
        String title = WorkTags.normalizeSpace(request.q(), 120);
        String state = Objects.requireNonNullElse(request.state(), "PUBLISHED");
        String visibility = Objects.requireNonNullElse(request.visibility(), "COMMUNITY");
        if (!Set.of("ALL", "PUBLISHED", "DRAFT", "ARCHIVED").contains(state)
                || !Set.of("COMMUNITY", "PRIVATE", "ALL").contains(visibility)
                || request.ownerType() != null
                        && !Set.of("PERSONAL", "PROJECT").contains(request.ownerType())
                || request.project() != null && "PERSONAL".equals(request.ownerType())
                || request.updatedFrom() != null
                        && request.updatedBefore() != null
                        && !request.updatedFrom().isBefore(request.updatedBefore()))
            ContentCommandChecks.invalid();
        var filter =
                new GovernanceFilter(
                        title,
                        request.ownerType(),
                        request.project(),
                        request.author(),
                        state,
                        visibility,
                        request.updatedFrom(),
                        request.updatedBefore());
        int limit = PageParameters.of(request.limit(), request.cursor()).limit();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    if (!ContentAccess.platform(c))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    var binding =
                            WorkService.binding(
                                    c,
                                    "PLATFORM_WORKS",
                                    "ALL",
                                    ContentCommandChecks.hash(
                                            title,
                                            filter.ownerType(),
                                            filter.project(),
                                            filter.author(),
                                            state,
                                            visibility,
                                            filter.updatedFrom(),
                                            filter.updatedBefore()),
                                    "UPDATED_DESC",
                                    limit);
                    var page =
                            request.cursor() == null
                                    ? cursors.first(binding)
                                    : cursors.read(binding, request.cursor());
                    var after = page.lastTime() == null ? null : Instant.parse(page.lastTime());
                    var rows =
                            mapper.platformList(
                                    c.caller().id(),
                                    actor.issuer(),
                                    filter,
                                    after,
                                    page.lastId(),
                                    limit + 1,
                                    time.instant());
                    var parents =
                            rows.stream()
                                    .map(WorkMapper.PlatformWork::projectId)
                                    .filter(Objects::nonNull)
                                    .distinct()
                                    .sorted()
                                    .toList();
                    if (!parents.isEmpty()
                            && mapper.lockReadParents(parents).size() != parents.size()) conflict();
                    var ids = rows.stream().map(WorkMapper.PlatformWork::id).sorted().toList();
                    if (!ids.isEmpty() && mapper.lockReadWorks(ids).size() != ids.size())
                        conflict();
                    if (!mapper.platformList(
                                    c.caller().id(),
                                    actor.issuer(),
                                    filter,
                                    after,
                                    page.lastId(),
                                    limit + 1,
                                    time.instant())
                            .equals(rows)) conflict();
                    var visible = rows.size() > limit ? rows.subList(0, limit) : rows;
                    if (visible.isEmpty()) return new WorkService.Page<>(List.of(), null);
                    var authors = new HashMap<UUID, String>();
                    for (var author :
                            mapper.catalogueAuthors(
                                    visible.stream().map(WorkMapper.PlatformWork::id).toList())) {
                        authors.putIfAbsent(
                                author.workId(),
                                author.displayName() != null
                                        ? author.displayName()
                                        : "@" + author.handle());
                    }
                    var output =
                            visible.stream()
                                    .map(
                                            row ->
                                                    new GovernanceRow(
                                                            row.id(),
                                                            row.title(),
                                                            row.ownerType(),
                                                            row.projectName(),
                                                            authors.get(row.id()),
                                                            row.state(),
                                                            row.visibility(),
                                                            row.communityVisible(),
                                                            row.deleting(),
                                                            row.updatedAt()))
                                    .toList();
                    var tail = visible.getLast();
                    String next =
                            rows.size() > limit
                                    ? cursors.next(
                                            binding, page, tail.updatedAt().toString(), tail.id())
                                    : null;
                    return new WorkService.Page<>(output, next);
                });
    }

    public List<SearchHit> search(EntryActor actor, String q, int limit) {
        if (limit < 1 || limit > 20 || WorkTags.normalizeSpace(q, 120).isEmpty())
            ContentCommandChecks.invalid();
        var selection =
                select(
                        new Query(
                                null, null, null, null, null, q, List.of(), null, null, limit, null,
                                null));
        return access.withContentReader(
                actor,
                true,
                c -> {
                    try {
                        var reader = new Reader(c);
                        var rows = lockedRows(reader, selection, null, limit);
                        var presentation =
                                rows.isEmpty()
                                        ? List.<WorkMapper.SearchPresentation>of()
                                        : mapper.searchPresentation(
                                                rows.stream()
                                                        .map(WorkMapper.CatalogueRow::id)
                                                        .toList());
                        var result = new ArrayList<SearchHit>(rows.size());
                        int nextPresentation = 0;
                        for (int i = 0; i < rows.size(); i++) {
                            var row = rows.get(i);
                            var hit =
                                    nextPresentation < presentation.size()
                                                    && presentation.get(nextPresentation).position()
                                                            == i
                                            ? presentation.get(nextPresentation++)
                                            : null;
                            result.add(
                                    new SearchHit(
                                            row.id(),
                                            row.title(),
                                            row.summary(),
                                            row.rank(),
                                            row.updatedAt(),
                                            hit == null ? null : hit.coverFileId(),
                                            hit == null ? null : hit.authorLabel(),
                                            row.projectName()));
                        }
                        if (!rows(reader, selection, null, limit).equals(rows)) conflict();
                        deadlines(rows);
                        return List.copyOf(result);
                    } catch (org.springframework.dao.QueryTimeoutException failure) {
                        throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
                    }
                });
    }

    public List<TagSuggestion> suggest(
            EntryActor actor, String q, UUID project, UUID person, String state) {
        String prefix = WorkTags.key(WorkTags.normalizeSpace(q, 32));
        var selection =
                select(
                        new Query(
                                null, state, project, null, person, null, List.of(), null, null,
                                null, null, null));
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var result =
                            mapper.tagSuggestions(
                                    c.caller().id(),
                                    c.caller().member(),
                                    ContentAccess.platform(c),
                                    actor.issuer(),
                                    selection,
                                    prefix,
                                    time.instant());
                    for (var tag : result)
                        if (tag.supportUntil() != null) time.before(tag.supportUntil());
                    return result;
                });
    }

    private List<WorkMapper.CatalogueRow> lockedRows(
            Reader c, Selection selection, Point point, int limit) {
        var initial = rows(c, selection, point, limit);
        var parents =
                initial.stream()
                        .map(WorkMapper.CatalogueRow::projectId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .sorted()
                        .toList();
        if (!parents.isEmpty() && mapper.lockReadParents(parents).size() != parents.size())
            conflict();
        var ids = initial.stream().map(WorkMapper.CatalogueRow::id).sorted().toList();
        if (!ids.isEmpty() && mapper.lockReadWorks(ids).size() != ids.size()) conflict();
        if (!rows(c, selection, point, limit).equals(initial)) conflict();
        deadlines(initial);
        return initial;
    }

    private List<WorkMapper.CatalogueRow> rows(
            Reader c, Selection selection, Point point, int limit) {
        return mapper.catalogue(
                c.viewer(),
                c.member(),
                c.platform(),
                c.issuer(),
                selection,
                point,
                limit,
                time.instant());
    }

    private void deadlines(List<WorkMapper.CatalogueRow> rows) {
        for (var row : rows) if (row.supportUntil() != null) time.before(row.supportUntil());
    }

    private List<Card> project(List<WorkMapper.CatalogueRow> rows, Reader reader) {
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(WorkMapper.CatalogueRow::id).toList();
        var likeStates =
                likes.batch(
                        ContentLikes.Kind.WORK,
                        rows.stream()
                                .filter(WorkCatalogue::showLikes)
                                .map(WorkMapper.CatalogueRow::id)
                                .toList(),
                        reader.viewer(),
                        false,
                        reader.member());
        var authors =
                mapper.catalogueAuthors(ids).stream()
                        .collect(Collectors.groupingBy(WorkMapper.CatalogueAuthor::workId));
        var covers =
                mapper.catalogueCovers(ids).stream()
                        .collect(
                                Collectors.toMap(
                                        WorkMapper.Cover::workId, WorkMapper.Cover::fileId));
        var tags =
                mapper.catalogueTags(ids).stream()
                        .collect(Collectors.groupingBy(WorkMapper.CatalogueTag::workId));
        return rows.stream()
                .map(
                        row -> {
                            var credited = authors.getOrDefault(row.id(), List.of());
                            return new Card(
                                    row.id(),
                                    row.ownerType(),
                                    row.projectName(),
                                    row.title(),
                                    row.summary(),
                                    row.state(),
                                    row.publishedAt(),
                                    row.updatedAt(),
                                    covers.get(row.id()),
                                    credited.stream()
                                            .map(
                                                    author ->
                                                            new Author(
                                                                    author.handle(),
                                                                    author.displayName()))
                                            .toList(),
                                    credited.isEmpty() ? 0 : credited.getFirst().count(),
                                    tags.getOrDefault(row.id(), List.of()).stream()
                                            .map(tag -> new Tag(tag.key(), tag.label()))
                                            .toList(),
                                    showLikes(row)
                                            ? ContentLikes.forTarget(
                                                    likeStates,
                                                    row.id(),
                                                    reader.member() && !row.frozen(),
                                                    reader.member())
                                            : null);
                        })
                .toList();
    }

    private static boolean showLikes(WorkMapper.CatalogueRow row) {
        return !row.deleting() && !row.state().equals("DRAFT");
    }

    private static Selection select(Query query) {
        String relationship = Objects.requireNonNullElse(query.relationship(), "READABLE");
        String state = Objects.requireNonNullElse(query.state(), "PUBLISHED");
        String phrase = WorkTags.normalizeSpace(query.q(), 120).toLowerCase(Locale.ROOT);
        List<String> tokens =
                phrase.isEmpty() ? List.of() : Arrays.stream(phrase.split(" ")).distinct().toList();
        String sort =
                Objects.requireNonNullElse(
                        query.sort(),
                        !phrase.isEmpty()
                                ? "RELEVANCE"
                                : state.equals("PUBLISHED") ? "PUBLISHED_DESC" : "UPDATED_DESC");
        String author = query.author() == null ? null : query.author().toLowerCase(Locale.ROOT);
        String tagMatch = Objects.requireNonNullElse(query.tagMatch(), "ALL");
        if (!Set.of("MINE", "READABLE", "MANAGEABLE", "PARTICIPATING").contains(relationship)
                || relationship.equals("PARTICIPATING") && !state.equals("PUBLISHED")
                || !Set.of("DRAFT", "PUBLISHED", "ARCHIVED").contains(state)
                || !Set.of("PUBLISHED_DESC", "PUBLISHED_ASC", "UPDATED_DESC", "RELEVANCE")
                        .contains(sort)
                || sort.equals("RELEVANCE") && phrase.isEmpty()
                || !Set.of("ALL", "ANY").contains(tagMatch)
                || author != null
                        && (author.length() < 3
                                || author.length() > 32
                                || !author.matches("[a-z0-9]+(?:[-_][a-z0-9]+)*"))
                || query.person() != null
                        && (!state.equals("PUBLISHED") || !relationship.equals("READABLE")))
            ContentCommandChecks.invalid();
        var tags =
                WorkTags.normalize(query.tags()).stream().map(WorkTags.Tag::key).sorted().toList();
        return new Selection(
                relationship,
                state,
                query.project(),
                author,
                query.person(),
                phrase,
                tokens,
                tags,
                tagMatch.equals("ANY") && tags.size() > 1,
                sort);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
