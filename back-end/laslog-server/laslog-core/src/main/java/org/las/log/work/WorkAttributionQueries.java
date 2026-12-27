package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.work.WorkAttributionService.requireType;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.pagination.VisibleWindow;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.action.ActionItem;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Current credits, private requests and target candidates under the owning work authority. */
public final class WorkAttributionQueries {
    public record Request(
            UUID requestId,
            UUID workId,
            UUID principalId,
            String type,
            Instant createdAt,
            Instant expiresAt,
            String state,
            String revision,
            UUID initiatorId,
            Instant endedAt,
            boolean authorEditDisclosed,
            UUID authorEditFor) {}

    public record Pending(
            UUID requestId,
            UUID workId,
            UUID principalId,
            String type,
            Instant createdAt,
            Instant expiresAt,
            String effectiveState,
            UUID initiatorId,
            WorkAttributionMapper.Person principal) {}

    public record Attribution(
            UUID attributionId,
            UUID workId,
            UUID principalId,
            String type,
            String position,
            String revision,
            Instant acceptedAt) {}

    public record Current(Attribution attribution, WorkAttributionMapper.Person principal) {}

    public record Requests(List<Pending> items, String nextCursor, long pendingCount) {}

    public record Target(
            UUID principalId,
            String displayName,
            String handle,
            boolean hasAvatar,
            String kind,
            boolean projectMember) {}

    public record Own(
            UUID workId,
            WorkQueries.Owner owner,
            String type,
            UUID requestId,
            UUID attributionId,
            Instant deadline,
            String effectiveState,
            Instant acceptedAt) {}

    private final ContentAccess access;
    private final WorkAuthority authority;
    private final WorkAttributionMapper mapper;
    private final WorkAttributionExpiry expiry;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;
    private final String issuer;

    public WorkAttributionQueries(
            ContentAccess access,
            WorkAuthority authority,
            WorkAttributionMapper mapper,
            WorkAttributionExpiry expiry,
            ProtectedCursor cursors,
            TimeAuthority time,
            String issuer) {
        this.access = access;
        this.authority = authority;
        this.mapper = mapper;
        this.expiry = expiry;
        this.cursors = cursors;
        this.time = time;
        this.issuer = issuer;
    }

    public byte[] avatar(
            EntryActor actor,
            UUID work,
            UUID principal,
            org.las.log.platform.profile.AvatarBudget.Lease lease,
            java.util.function.Function<UUID, byte[]> readThumb) {
        if (principal == null || readThumb == null) invalid();
        return access.withAvatarCaller(
                actor,
                lease,
                c -> {
                    authority.read(c.caller(), work);
                    UUID allowed = mapper.avatarPrincipal(work, principal, issuer);
                    if (allowed == null) missing();
                    byte[] image = readThumb.apply(allowed);
                    authority.read(c.caller(), work);
                    if (image == null) missing();
                    return image;
                });
    }

    public Request detail(EntryActor actor, UUID work, UUID id) {
        return access.withUnreadyCaller(
                actor,
                c -> {
                    var root = authority.lockForSelf(work);
                    var row = mapper.request(work, id);
                    if (row == null) missing();
                    if (!row.principalId().equals(c.caller().id())) {
                        access.requireReady(c);
                        manageRead(c, work);
                    }
                    expiry.expire(root, row);
                    row = mapper.request(work, id);
                    if (row.state().equals("PENDING")) time.before(row.expiresAt());
                    return view(row);
                });
    }

    public Attribution detailAttribution(EntryActor actor, UUID work, UUID id) {
        return access.withUnreadyCaller(
                actor,
                c -> {
                    authority.lockForSelf(work);
                    var row = mapper.relation(work, id);
                    if (row == null) missing();
                    if (!row.principalId().equals(c.caller().id())) {
                        access.requireReady(c);
                        authority.read(c.caller(), work);
                    }
                    return view(row);
                });
    }

    public Requests list(EntryActor actor, UUID work, Integer requested, String cursor) {
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    manageRead(c, work);
                    var binding =
                            WorkService.binding(
                                    c, "WORK_CONSENT", "WORK:" + work, "", "CREATED_ASC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    Instant at = now();
                    var rows = mapper.requests(work, at, last(page), page.lastId(), limit + 1);
                    long count = mapper.pendingCount(work, at);
                    for (var row : rows) time.before(row.expiresAt());
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var tail = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        tail.createdAt().toString(),
                                        tail.requestId());
                    }
                    var people =
                            people(
                                    rows.stream()
                                            .map(WorkAttributionMapper.Request::principalId)
                                            .distinct()
                                            .toList());
                    manageRead(c, work);
                    return new Requests(
                            rows.stream()
                                    .map(
                                            row ->
                                                    new Pending(
                                                            row.requestId(),
                                                            row.workId(),
                                                            row.principalId(),
                                                            row.type(),
                                                            row.createdAt(),
                                                            row.expiresAt(),
                                                            row.state(),
                                                            row.initiatorId(),
                                                            people.get(row.principalId())))
                                    .toList(),
                            next,
                            count);
                });
    }

    public WorkService.Page<Current> current(
            EntryActor actor, UUID work, Integer requested, String cursor) {
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    authority.read(c.caller(), work);
                    var binding =
                            WorkService.binding(
                                    c,
                                    "WORK_ATTRIBUTIONS",
                                    "WORK:" + work,
                                    "",
                                    "POSITION_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            mapper.relations(
                                    work,
                                    page.lastTime() == null ? null : Long.valueOf(page.lastTime()),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var tail = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        Long.toString(tail.position()),
                                        tail.attributionId());
                    }
                    var people =
                            people(
                                    rows.stream()
                                            .map(WorkAttributionMapper.Relation::principalId)
                                            .distinct()
                                            .toList());
                    var result =
                            rows.stream()
                                    .map(
                                            row ->
                                                    new Current(
                                                            view(row),
                                                            people.get(row.principalId())))
                                    .toList();
                    authority.read(c.caller(), work);
                    return new WorkService.Page<>(result, next);
                });
    }

    private Map<UUID, WorkAttributionMapper.Person> people(List<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        var result = new HashMap<UUID, WorkAttributionMapper.Person>();
        for (var person : mapper.people(ids)) result.put(person.principalId(), person);
        return result;
    }

    public WorkService.Page<Own> ownInbox(
            EntryActor actor, String state, Integer requested, String cursor) {
        String filter = state == null ? "PENDING" : state;
        if (!Set.of("PENDING", "ACCEPTED", "REJECTED", "CANCELLED", "EXPIRED").contains(filter))
            invalid();
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withOrdinaryCaller(
                actor,
                false,
                c -> {
                    var binding =
                            WorkService.binding(
                                    c, "OWN_WORK_CONSENT", "SELF", filter, "CREATED_ASC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            mapper.ownRequests(
                                    c.caller().id(),
                                    filter,
                                    now(),
                                    last(page),
                                    page.lastId(),
                                    limit + 1);
                    if (filter.equals("PENDING")) for (var row : rows) time.before(row.deadline());
                    return personalPage(rows, binding, page);
                });
    }

    public WorkService.Page<Own> ownAttributions(
            EntryActor actor, String type, UUID work, Integer requested, String cursor) {
        if (type != null) requireType(type);
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withOrdinaryCaller(
                actor,
                false,
                c -> {
                    var binding =
                            WorkService.binding(
                                    c,
                                    "OWN_WORK_ATTRIBUTIONS",
                                    "SELF",
                                    hash(type, work),
                                    "CREATED_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            mapper.ownRelations(
                                    c.caller().id(),
                                    work,
                                    type,
                                    last(page),
                                    page.lastId(),
                                    limit + 1);
                    return personalPage(rows, binding, page);
                });
    }

    private WorkService.Page<Own> personalPage(
            List<WorkAttributionMapper.PersonalCredit> rows,
            ProtectedCursor.Context binding,
            ProtectedCursor.Page page) {
        String next = null;
        if (rows.size() > binding.limit()) {
            rows = rows.subList(0, binding.limit());
            var tail = rows.getLast();
            next =
                    cursors.next(
                            binding,
                            page,
                            tail.occurredAt().toString(),
                            tail.requestId() != null ? tail.requestId() : tail.attributionId());
        }
        return new WorkService.Page<>(
                rows.stream()
                        .map(
                                row ->
                                        new Own(
                                                row.workId(),
                                                new WorkQueries.Owner(
                                                        row.ownerType(), row.ownerId(), null),
                                                row.type(),
                                                row.requestId(),
                                                row.attributionId(),
                                                row.deadline(),
                                                row.state(),
                                                row.attributionId() == null
                                                        ? null
                                                        : row.occurredAt()))
                        .toList(),
                next);
    }

    public WorkService.Page<Target> targets(
            EntryActor actor,
            UUID work,
            Integer requested,
            String cursor,
            String q,
            UUID principal) {
        if (principal != null && (q != null || cursor != null)) invalid();
        var search = org.las.log.authorization.CandidateSearch.of(q);
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var scope = candidateScope(c, work);
                    var binding =
                            WorkService.binding(
                                    c,
                                    "WORK_ATTRIBUTION_TARGETS",
                                    "WORK:" + work,
                                    search.filter(),
                                    "MEMBERS_FIRST",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            mapper.targets(
                                    work,
                                    scope.work().projectId(),
                                    issuer,
                                    search,
                                    principal,
                                    now(),
                                    page.lastTime() == null
                                            ? null
                                            : Integer.valueOf(page.lastTime()),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var tail = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        Integer.toString(tail.projectRank()),
                                        tail.principalId());
                    }
                    candidateScope(c, work);
                    return new WorkService.Page<>(
                            rows.stream()
                                    .map(
                                            row ->
                                                    new Target(
                                                            row.principalId(),
                                                            row.displayName(),
                                                            row.handle(),
                                                            row.hasAvatar(),
                                                            row.kind(),
                                                            row.projectRank() == 0))
                                    .toList(),
                            next);
                });
    }

    private WorkMapper.Access candidateScope(ContentAccess.Context c, UUID work) {
        var scope = authority.manager(c.caller(), work);
        if (scope.frozen()) throw new ApiException(ApiErrorCode.WORK_READ_ONLY);
        if (!scope.dailyManager()) missing();
        return scope;
    }

    private static Instant last(ProtectedCursor.Page page) {
        return page.lastTime() == null ? null : Instant.parse(page.lastTime());
    }

    private void manageRead(ContentAccess.Context c, UUID work) {
        authority.manager(c.caller(), work);
    }

    private static Request view(WorkAttributionMapper.Request row) {
        return new Request(
                row.requestId(),
                row.workId(),
                row.principalId(),
                row.type(),
                row.createdAt(),
                row.expiresAt(),
                row.state(),
                Long.toString(row.revision()),
                row.initiatorId(),
                row.endedAt(),
                row.authorEditDisclosed(),
                row.authorEditFor());
    }

    private static Attribution view(WorkAttributionMapper.Relation row) {
        return new Attribution(
                row.attributionId(),
                row.workId(),
                row.principalId(),
                row.type(),
                Long.toString(row.position()),
                Long.toString(row.revision()),
                row.acceptedAt());
    }

    public VisibleWindow<ActionItem> pendingActions(EntryActor actor, UUID after, int limit) {
        return access.withOrdinaryCaller(
                actor,
                false,
                c ->
                        ActionItem.page(
                                mapper.pendingActions(c.caller().id(), now(), after, limit + 1),
                                limit,
                                time::before));
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
