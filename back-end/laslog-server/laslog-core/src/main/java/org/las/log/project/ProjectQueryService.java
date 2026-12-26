package org.las.log.project;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.text.SearchTerms;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.PlatformProfileService.CommunityScope;
import org.las.log.time.TimeAuthority;

/** Current owning-transaction project reads; a returned capability projection is never a permit. */
public final class ProjectQueryService {
    public record Summary(
            UUID projectId,
            String name,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String summary,
            String lifecycle,
            String visibility,
            Instant createdAt,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String projectType,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String businessStatus,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                    ProjectTaskQueries.PrimaryProgress progress) {}

    public record WorkspaceDetail(
            String type,
            String businessStatus,
            String relationship,
            ProjectTaskQueries.PrimaryProgress progress,
            Long ongoingTasks,
            UUID coverId) {}

    public record WorkspaceCard(
            UUID projectId,
            String name,
            String lifecycle,
            Instant activityAt,
            WorkspaceDetail detail) {}

    public record Suspension(boolean imposed, Instant until) {}

    public record Governance(
            UUID projectId,
            String managementVersion,
            String ownerSetVersion,
            String lifecycle,
            String visibility,
            boolean visitorAdmission,
            Suspension suspension,
            String archiveReason) {}

    public record Authority(
            UUID projectId,
            String managementVersion,
            String ownerSetVersion,
            String relationship,
            boolean readable,
            boolean mutable,
            boolean memberManage,
            boolean owner,
            boolean platformReview,
            boolean profileUpdate,
            boolean classificationAvailable,
            boolean businessStatusManage,
            boolean dailyAudit) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    public record GovernanceFilter(
            String q, String type, UUID owner, String visibility, String phase) {}

    @com.fasterxml.jackson.annotation.JsonInclude(
            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record GovernanceRow(
            UUID projectId,
            String name,
            String type,
            String ownerLabel,
            long memberCount,
            String lifecycle,
            String visibility,
            boolean suspended,
            String deletion,
            Instant createdAt) {}

    public record SearchHit(
            UUID projectId,
            String name,
            String summary,
            String projectType,
            String businessStatus,
            String lifecycle,
            int rank) {}

    public record Creation(boolean member, boolean creationSuspended, Instant restrictionUntil) {}

    private record Context(EntryActor actor, Facts caller, UUID generation, boolean qualified) {}

    private record Access(
            ProjectMapper.Row row,
            boolean owner,
            boolean member,
            boolean administrator,
            boolean platform,
            boolean memberManage,
            boolean suspended,
            boolean profileUpdate,
            boolean businessStatusManager) {}

    public record PersonProject(
            UUID projectId,
            String name,
            String lifecycle,
            String projectType,
            String businessStatus,
            String relationship,
            Instant activityAt) {}

    public record PersonTotals(long projects, long postLikes) {}

    private final ProjectMapper mapper;
    private final BrowserGate entry;
    private final AuthorizationSubjects facts;
    private final BrowserLoginAuthority loginAuthority;
    private final TimeAuthority time;
    private final ProtectedCursor cursor;
    private final String issuer;

    public ProjectQueryService(
            ProjectMapper mapper,
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            String issuer) {
        this.mapper = mapper;
        this.entry = entry;
        this.facts = facts;
        this.loginAuthority = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.time = time;
        this.cursor = cursor;
        this.issuer = issuer;
    }

    public long governanceCount(EntryActor actor) {
        return browser(
                actor,
                c -> {
                    if (!platform(c)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    return mapper.governanceCount();
                });
    }

    public Page<Summary> list(
            EntryActor actor, String relationship, Integer requested, String token) {
        return list(actor, relationship, null, null, requested, token);
    }

    public Page<Summary> list(
            EntryActor actor,
            String relationship,
            String type,
            String status,
            Integer requested,
            String token) {
        return list(actor, relationship, type, status, null, null, requested, token);
    }

    public Page<Summary> list(
            EntryActor actor,
            String relationship,
            String type,
            String status,
            String lifecycle,
            String search,
            Integer requested,
            String token) {
        return list(actor, relationship, type, status, lifecycle, search, requested, token, null);
    }

    public Page<Summary> list(
            EntryActor actor,
            String relationship,
            String type,
            String status,
            String lifecycle,
            String search,
            Integer requested,
            String token,
            Function<List<UUID>, Map<UUID, ProjectTaskQueries.PrimaryProgress>> primaryProgress) {
        String selected = relationship == null ? "READABLE" : relationship;
        if (!switch (selected) {
            case "READABLE", "MANAGEABLE", "MINE" -> true;
            default -> false;
        }) invalid();
        if (!validFilter(type, ProjectProfileService.TYPES)
                || !validFilter(status, ProjectProfileService.STATUSES)) invalid();
        if (lifecycle != null && !lifecycle.equals("ACTIVE") && !lifecycle.equals("ARCHIVED"))
            invalid();
        if (search != null
                && (search.isBlank()
                        || search.codePointCount(0, search.length()) > 64
                        || search.codePoints()
                                .anyMatch(
                                        cp ->
                                                Character.isISOControl(cp)
                                                        || Character.getType(cp)
                                                                == Character.SURROGATE
                                                        || cp == 0x2028
                                                        || cp == 0x2029))) invalid();
        String filter =
                lifecycle != null || search != null
                        ? selected
                                + "|"
                                + part(type)
                                + "|"
                                + part(status)
                                + "|"
                                + part(lifecycle)
                                + "|"
                                + part(search)
                        : type == null && status == null
                                ? selected
                                : selected + "|" + part(type) + "|" + part(status);
        int limit = limit(requested);
        return browse(
                actor,
                c -> {
                    var binding =
                            binding(c, "PROJECT_LIST", "PROJECTS", filter, "CREATED_DESC", limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows =
                            mapper.list(
                                    c.caller().id(),
                                    c.caller().member(),
                                    platform(c),
                                    selected,
                                    type,
                                    status,
                                    lifecycle,
                                    search,
                                    now(),
                                    lastTime(page),
                                    page.lastId(),
                                    limit + 1);
                    Instant until = null;
                    for (var snapshot : rows) {
                        if (!snapshot.readable()) unavailable();
                        if (snapshot.authorityUntil() != null
                                && (until == null || snapshot.authorityUntil().isBefore(until)))
                            until = snapshot.authorityUntil();
                    }
                    if (until != null) time.before(until);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast().project();
                        next =
                                cursor.next(
                                        binding,
                                        page,
                                        last.createdAt().toString(),
                                        last.projectId());
                    }
                    Map<UUID, ProjectTaskQueries.PrimaryProgress> progress = Map.of();
                    if (primaryProgress != null && c.caller().member()) {
                        var projectIds =
                                rows.stream()
                                        .filter(ProjectMapper.Access::member)
                                        .map(ProjectMapper.Access::project)
                                        .filter(
                                                row ->
                                                        row.projectType() != null
                                                                && !row.deletionExecuting())
                                        .map(ProjectMapper.Row::projectId)
                                        .toList();
                        if (!projectIds.isEmpty()) {
                            BrowserLoginAuthority.requireQualification(c.qualified());
                            progress = primaryProgress.apply(projectIds);
                        }
                    }
                    var needsSummary =
                            rows.stream()
                                    .filter(row -> row.project().summary() == null)
                                    .map(ProjectMapper.Access::projectId)
                                    .toList();
                    var display = new HashMap<UUID, ProjectMapper.Display>();
                    if (!needsSummary.isEmpty())
                        for (var item : mapper.display(needsSummary))
                            display.put(item.projectId(), item);
                    var output = new ArrayList<Summary>(rows.size());
                    for (var snapshot : rows) {
                        var row = snapshot.project();
                        var item = display.get(row.projectId());
                        if (row.summary() == null && item == null) unavailable();
                        output.add(
                                new Summary(
                                        row.projectId(),
                                        row.name(),
                                        row.summary() == null
                                                ? item.derivedSummary()
                                                : row.summary(),
                                        row.lifecycle(),
                                        row.visibility(),
                                        row.createdAt(),
                                        row.projectType(),
                                        row.businessStatus(),
                                        progress.get(row.projectId())));
                    }
                    return new Page<>(List.copyOf(output), next);
                });
    }

    public List<WorkspaceCard> workspace(EntryActor actor, ProjectTaskQueries tasks) {
        return loginAuthority.reviewable(
                actor,
                (login, deadline, qualified) ->
                        authorized(
                                actor,
                                login.processGeneration(),
                                deadline,
                                qualified,
                                context -> {
                                    if (!context.caller().member()) return List.of();
                                    var principal = context.caller().id();
                                    var selected = mapper.workspace(principal, now());
                                    if (selected.isEmpty()) return List.of();
                                    var ids =
                                            selected.stream()
                                                    .map(ProjectMapper.WorkspaceRow::projectId)
                                                    .toList();
                                    if (mapper.lockWorkspaceProjects(ids).size() != ids.size())
                                        unavailable();
                                    if (!selected.equals(mapper.workspace(principal, now())))
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    for (var row : selected)
                                        if (row.authorityUntil() != null)
                                            time.before(row.authorityUntil());
                                    var typed =
                                            selected.stream()
                                                    .filter(row -> row.projectType() != null)
                                                    .map(ProjectMapper.WorkspaceRow::projectId)
                                                    .toList();
                                    if (!typed.isEmpty())
                                        BrowserLoginAuthority.requireQualification(qualified);
                                    var progress = tasks.primaryForAuthorizedProjects(typed);
                                    if (progress.size() != typed.size()) unavailable();
                                    var ongoing =
                                            tasks.ongoingForWorkspace(
                                                    selected.stream()
                                                            .filter(
                                                                    row ->
                                                                            "LONG_TERM"
                                                                                    .equals(
                                                                                            row
                                                                                                    .projectType()))
                                                            .map(
                                                                    ProjectMapper.WorkspaceRow
                                                                            ::projectId)
                                                            .toList());
                                    var covers = new HashMap<UUID, UUID>();
                                    for (var cover : mapper.workspaceCovers(ids))
                                        covers.put(cover.projectId(), cover.imageId());
                                    if (!selected.equals(mapper.workspace(principal, now())))
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    return selected.stream()
                                            .map(
                                                    row ->
                                                            new WorkspaceCard(
                                                                    row.projectId(),
                                                                    row.name(),
                                                                    row.lifecycle(),
                                                                    row.activityAt(),
                                                                    new WorkspaceDetail(
                                                                            row.projectType(),
                                                                            row.businessStatus(),
                                                                            row.relationship(),
                                                                            progress.get(
                                                                                    row
                                                                                            .projectId()),
                                                                            "LONG_TERM"
                                                                                            .equals(
                                                                                                    row
                                                                                                            .projectType())
                                                                                    ? ongoing
                                                                                            .getOrDefault(
                                                                                                    row
                                                                                                            .projectId(),
                                                                                                    0L)
                                                                                    : null,
                                                                            covers.get(
                                                                                    row
                                                                                            .projectId()))))
                                            .toList();
                                }));
    }

    public long workspaceCount(EntryActor actor) {
        return loginAuthority.ordinary(
                actor,
                (login, deadline) ->
                        authorized(
                                actor,
                                login.processGeneration(),
                                deadline,
                                false,
                                context -> {
                                    if (!context.caller().member()) return 0L;
                                    var principal = context.caller().id();
                                    return stablePersonTotals(principal, principal, false, false)
                                            .projects();
                                }));
    }

    public PersonTotals profileTotals(CommunityScope scope) {
        var totals =
                stablePersonTotals(scope.viewer(), scope.person(), scope.platformReviewer(), true);
        return new PersonTotals(totals.projects(), totals.postLikes());
    }

    private ProjectMapper.PersonTotals stablePersonTotals(
            UUID viewer, UUID person, boolean platformReviewer, boolean includePosts) {
        var totals = mapper.personTotals(viewer, person, platformReviewer, includePosts, now());
        if (totals.authorityUntil() != null) time.before(totals.authorityUntil());
        if (!totals.equals(
                mapper.personTotals(viewer, person, platformReviewer, includePosts, now())))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return totals;
    }

    public List<PersonProject> profilePreview(CommunityScope scope) {
        var filter = new ProjectMapper.PersonFilter(null, null, null, null);
        return stablePersonProjects(scope, filter, null, null, null, 3).stream()
                .map(ProjectQueryService::personProject)
                .toList();
    }

    public Page<PersonProject> profileProjects(
            CommunityScope scope,
            String lifecycle,
            String type,
            String status,
            String relationship,
            Integer requested,
            String token) {
        if (lifecycle != null && !Set.of("ACTIVE", "ARCHIVED").contains(lifecycle)
                || !validFilter(type, ProjectProfileService.TYPES)
                || !validFilter(status, ProjectProfileService.STATUSES)
                || relationship != null
                        && !Set.of("OWNER", "ADMINISTRATOR", "MEMBER").contains(relationship))
            invalid();
        int limit = limit(requested);
        var filter = new ProjectMapper.PersonFilter(lifecycle, type, status, relationship);
        var login = scope.actor().login();
        var binding =
                new ProtectedCursor.Context(
                        "PROFILE_PROJECTS",
                        scope.viewer(),
                        login.loginId(),
                        login.processGeneration(),
                        scope.person().toString(),
                        part(lifecycle)
                                + "|"
                                + part(type)
                                + "|"
                                + part(status)
                                + "|"
                                + part(relationship),
                        "LIFECYCLE_ACTIVITY_DESC",
                        limit);
        var position = token == null ? cursor.first(binding) : cursor.read(binding, token);
        var after = position.lastTime() == null ? null : position.lastTime().split("\\|", 2);
        var rows =
                stablePersonProjects(
                        scope,
                        filter,
                        after == null ? null : after[0],
                        after == null ? null : Instant.parse(after[1]),
                        position.lastId(),
                        limit + 1);
        String next = null;
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
            var last = rows.getLast();
            next =
                    cursor.next(
                            binding,
                            position,
                            last.lifecycle() + "|" + last.activityAt(),
                            last.projectId());
        }
        return new Page<>(rows.stream().map(ProjectQueryService::personProject).toList(), next);
    }

    private List<ProjectMapper.WorkspaceRow> stablePersonProjects(
            CommunityScope scope,
            ProjectMapper.PersonFilter filter,
            String afterLifecycle,
            Instant after,
            UUID afterId,
            int limit) {
        var selected =
                mapper.personProjects(
                        scope.viewer(),
                        scope.person(),
                        scope.platformReviewer(),
                        filter,
                        now(),
                        afterLifecycle,
                        after,
                        afterId,
                        limit);
        if (selected.isEmpty()) return selected;
        var ids = selected.stream().map(ProjectMapper.WorkspaceRow::projectId).toList();
        if (mapper.lockWorkspaceProjects(ids).size() != ids.size()) unavailable();
        if (!selected.equals(
                mapper.personProjects(
                        scope.viewer(),
                        scope.person(),
                        scope.platformReviewer(),
                        filter,
                        now(),
                        afterLifecycle,
                        after,
                        afterId,
                        limit))) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        for (var row : selected)
            if (row.authorityUntil() != null) time.before(row.authorityUntil());
        return selected;
    }

    private static PersonProject personProject(ProjectMapper.WorkspaceRow row) {
        return new PersonProject(
                row.projectId(),
                row.name(),
                row.lifecycle(),
                row.projectType(),
                row.businessStatus(),
                row.relationship(),
                row.activityAt());
    }

    private static String part(String value) {
        return value == null ? "" : value;
    }

    public Page<GovernanceRow> platformList(
            EntryActor actor, GovernanceFilter input, Integer requested, String token) {
        String keyword = input.q() == null ? "" : input.q().strip();
        if (keyword.codePointCount(0, keyword.length()) > 120
                || keyword.codePoints().anyMatch(Character::isISOControl)
                || !validFilter(input.type(), ProjectProfileService.TYPES)
                || input.visibility() != null
                        && !Set.of("MEMBER_VISIBLE", "PROJECT_PRIVATE")
                                .contains(input.visibility())) invalid();
        String phase = Objects.requireNonNullElse(input.phase(), "ALL");
        if (!Set.of("ALL", "SUSPENDED", "ARCHIVED", "DELETING").contains(phase)) invalid();
        int size = org.las.log.api.PageParameters.of(requested, token).limit();
        var filter =
                new GovernanceFilter(
                        keyword, input.type(), input.owner(), input.visibility(), phase);
        return browser(
                actor,
                c -> {
                    if (!platform(c)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    var context =
                            binding(
                                    c,
                                    "PLATFORM_PROJECTS",
                                    "PROJECTS",
                                    phase
                                            + "|"
                                            + input.type()
                                            + "|"
                                            + input.owner()
                                            + "|"
                                            + input.visibility()
                                            + "|"
                                            + keyword,
                                    "CREATED_DESC",
                                    size);
                    var page = token == null ? cursor.first(context) : cursor.read(context, token);
                    var rows =
                            mapper.platformList(
                                    c.caller().id(),
                                    issuer,
                                    filter,
                                    now(),
                                    lastTime(page),
                                    page.lastId(),
                                    size + 1);
                    if (rows.size() <= size) return new Page<>(rows, null);
                    var items = List.copyOf(rows.subList(0, size));
                    var tail = items.getLast();
                    return new Page<>(
                            items,
                            cursor.next(
                                    context, page, tail.createdAt().toString(), tail.projectId()));
                });
    }

    public List<SearchHit> search(EntryActor actor, SearchTerms query, int bound) {
        SearchTerms.requireLimit(bound);
        return browse(actor, c -> searchHits(searchRows(c, query, null, bound)));
    }

    public Page<SearchHit> search(
            EntryActor actor, SearchTerms query, Integer requested, String token) {
        int limit = limit(requested);
        return browse(
                actor,
                c -> {
                    var binding =
                            binding(
                                    c,
                                    "PROJECT_SEARCH",
                                    "READABLE",
                                    query.getPhrase(),
                                    "RELEVANCE",
                                    limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    ProjectMapper.SearchPoint point = null;
                    if (page.lastTime() != null) {
                        String[] parts = page.lastTime().split("\\|", 2);
                        if (parts.length != 2 || !parts[0].matches("[0-4]")) invalid();
                        try {
                            point =
                                    new ProjectMapper.SearchPoint(
                                            Integer.parseInt(parts[0]),
                                            Instant.parse(parts[1]),
                                            page.lastId());
                        } catch (DateTimeException malformed) {
                            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
                        }
                    }
                    var rows = searchRows(c, query, point, limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursor.next(
                                        binding,
                                        page,
                                        last.rank() + "|" + last.updatedAt(),
                                        last.projectId());
                    }
                    return new Page<>(searchHits(rows), next);
                });
    }

    private List<ProjectMapper.SearchRow> searchRows(
            Context c, SearchTerms query, ProjectMapper.SearchPoint point, int limit) {
        try {
            var rows =
                    mapper.search(
                            c.caller().id(),
                            c.caller().member(),
                            platform(c),
                            now(),
                            query,
                            point,
                            limit);
            if (!rows.isEmpty()) {
                var ids = rows.stream().map(ProjectMapper.SearchRow::projectId).toList();
                if (mapper.pinSearch(ids).size() != ids.size()
                        || !rows.equals(
                                mapper.search(
                                        c.caller().id(),
                                        c.caller().member(),
                                        platform(c),
                                        now(),
                                        query,
                                        point,
                                        limit)))
                    throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
            }
            for (var row : rows)
                if (row.authorityUntil() != null) time.before(row.authorityUntil());
            return rows;
        } catch (org.springframework.dao.QueryTimeoutException failure) {
            throw new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE);
        }
    }

    private static List<SearchHit> searchHits(List<ProjectMapper.SearchRow> rows) {
        return rows.stream()
                .map(
                        r ->
                                new SearchHit(
                                        r.projectId(),
                                        r.name(),
                                        r.summary(),
                                        r.projectType(),
                                        r.businessStatus(),
                                        r.lifecycle(),
                                        r.rank()))
                .toList();
    }

    public Governance governance(EntryActor actor, UUID project) {
        return browser(
                actor,
                c -> {
                    var current = resolve(c, project);
                    if (!current.owner() && !current.administrator() && !current.platform())
                        missing();
                    var p = current.row();
                    return new Governance(
                            p.projectId(),
                            Long.toString(p.managementVersion()),
                            Long.toString(p.ownerSetVersion()),
                            p.lifecycle(),
                            p.visibility(),
                            p.visitorAdmission(),
                            new Suspension(p.suspensionImposed(), p.suspensionUntil()),
                            p.archiveReason());
                });
    }

    public Authority authority(EntryActor actor, UUID project) {
        return browse(
                actor,
                c -> {
                    var p = resolve(c, project);
                    boolean mutable =
                            p.row().lifecycle().equals("ACTIVE")
                                    && !p.suspended()
                                    && !p.row().deletionExecuting();
                    String relationship =
                            p.owner()
                                    ? "OWNER"
                                    : p.administrator()
                                            ? "ADMINISTRATOR"
                                            : p.member()
                                                    ? "MEMBER"
                                                    : p.platform() ? "PLATFORM_REVIEW" : "READER";
                    return new Authority(
                            project,
                            Long.toString(p.row().managementVersion()),
                            Long.toString(p.row().ownerSetVersion()),
                            relationship,
                            true,
                            mutable,
                            p.memberManage(),
                            p.owner(),
                            p.platform(),
                            p.profileUpdate(),
                            mutable && p.owner() && p.member() && p.row().projectType() == null,
                            mutable && p.businessStatusManager(),
                            p.administrator() && !p.suspended() && !p.row().deletionExecuting());
                });
    }

    public Page<ProjectMember> members(
            EntryActor actor, UUID project, Integer requested, String token) {
        int limit = limit(requested);
        return browser(
                actor,
                c -> {
                    var current = resolve(c, project);
                    if (!current.memberManage() && !current.platform()) missing();
                    if (current.suspended() && !current.owner() && !current.platform()) missing();
                    var binding =
                            binding(
                                    c,
                                    "PROJECT_MEMBERS",
                                    "PROJECT:" + project,
                                    "",
                                    "PRINCIPAL_ASC",
                                    limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows = mapper.members(project, page.lastId(), limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next =
                                cursor.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    resolve(c, project);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    private Access resolve(Context c, UUID id) {
        var snapshot = mapper.access(id, c.caller().id(), c.caller().member(), platform(c), now());
        if (snapshot == null || !snapshot.readable()) missing();
        if (snapshot.authorityUntil() != null) time.before(snapshot.authorityUntil());
        return new Access(
                snapshot.project(),
                snapshot.owner(),
                snapshot.member(),
                snapshot.administrator(),
                platform(c),
                snapshot.memberManage(),
                snapshot.suspended(),
                snapshot.profileUpdate(),
                snapshot.businessStatusManager());
    }

    private <T> T browser(EntryActor actor, Function<Context, T> work) {
        return loginAuthority.qualified(
                actor,
                (login, deadline) ->
                        authorized(actor, login.processGeneration(), deadline, true, work));
    }

    private <T> T browse(EntryActor actor, Function<Context, T> work) {
        return loginAuthority.reviewable(
                actor,
                (login, deadline, qualified) ->
                        authorized(
                                actor,
                                login.processGeneration(),
                                deadline,
                                qualified,
                                c -> {
                                    if (platform(c))
                                        BrowserLoginAuthority.requireQualification(qualified);
                                    return work.apply(c);
                                }));
    }

    private <T> T authorized(
            EntryActor actor,
            UUID generation,
            Instant deadline,
            boolean qualified,
            Function<Context, T> work) {
        if (!entry.shareGate()) unavailable();
        var caller = facts.own(issuer, actor.subject());
        usable(caller);
        facts.shareProfiles(List.of(caller.id()));
        caller = facts.ownWithReadiness(issuer, actor.subject());
        usable(caller);
        org.las.log.authorization.PeopleAdmission.requireCaller(
                Boolean.TRUE.equals(caller.ready()));
        T value = work.apply(new Context(actor, caller, generation, qualified));
        var current = facts.own(issuer, actor.subject());
        usable(current);
        time.before(deadline);
        return value;
    }

    private ProtectedCursor.Context binding(
            Context c, String purpose, String scope, String filter, String order, int limit) {
        return new ProtectedCursor.Context(
                purpose,
                c.caller().id(),
                c.actor().login().loginId(),
                c.generation(),
                scope,
                filter,
                order,
                limit);
    }

    private static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static Instant lastTime(ProtectedCursor.Page p) {
        try {
            return p.lastTime() == null ? null : Instant.parse(p.lastTime());
        } catch (DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static boolean validFilter(String value, Set<String> options) {
        return value == null || value.equals("UNCLASSIFIED") || options.contains(value);
    }

    private static int limit(Integer n) {
        int value = n == null ? 20 : n;
        if (value < 1 || value > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value;
    }

    private static void usable(Facts p) {
        if (p == null || !p.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (p.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (p.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
