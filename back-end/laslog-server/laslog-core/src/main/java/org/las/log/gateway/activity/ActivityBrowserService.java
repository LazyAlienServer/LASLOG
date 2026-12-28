package org.las.log.gateway.activity;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationRequest;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.gateway.activity.infrastructure.ActivityBrowserMapper;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.platform.profile.CommunityDisplayNames;
import org.las.log.server.ServerAuthority;
import org.las.log.server.ServerParticipationPolicy;
import org.las.log.server.ServerScopes;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class ActivityBrowserService {
    static final ZoneId DAY_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int PAGE_SIZE = 20;
    private static final Population NOT_CONFIGURED =
            new Population("NOT_CONFIGURED", null, null, null);
    private static final OnlineItem ANONYMOUS = new OnlineItem(null, null, null, null, false);
    private static final int MICROS_PER_SECOND = 1_000_000;
    private final ActivitySettings settings;
    private final ActivityBrowserMapper mapper;
    private final CommunityDisplayNames displayNames;
    private final TimeAuthority time;
    private final EntrySubjects.Visibility entry;
    private final AuthorizationSubjects facts;
    private final ServerParticipationPolicy participation;
    private final ServerAuthority serverAuthority;
    private final ServerScopes servers;
    private final BrowserLoginAuthority browser;
    private final ProtectedCursor cursor;
    private final String issuer;

    record Population(String status, Long count, Instant observedAt, Long roleCount) {}

    record ServerPopulation(UUID serverId, String name, Population population) {}

    record Overview(Population overall, List<ServerPopulation> servers) {}

    record OnlineItem(
            String gameName,
            String displayName,
            UUID profileId,
            String relationship,
            boolean hasAvatar) {}

    record Online(String status, Instant observedAt, List<OnlineItem> items, String nextCursor) {}

    record Participation(long today, long week, long month, long participants, long seconds) {}

    record HistoryPoint(
            Instant at,
            String status,
            Double count,
            Integer peak,
            int completeSamples,
            int expectedSamples) {}

    record History(List<HistoryPoint> points) {}

    record ServerTime(UUID serverId, String name, long seconds) {}

    record Account(String key, String mode, String name, long seconds, List<ServerTime> servers) {}

    record Personal(long totalSeconds, List<ServerTime> servers, List<Account> accounts) {}

    record Rank(long rank, String displayName, long seconds) {}

    record Leaderboard(List<Rank> items, String nextCursor) {}

    private record Viewer(
            AuthorizationSubjects.Facts actor,
            UUID loginId,
            UUID loginGeneration,
            boolean qualified) {}

    private record Dates(LocalDate start, LocalDate end) {}

    private record Identity(String mode, UUID uuid) {}

    ActivityBrowserService(
            ActivitySettings settings,
            ActivityBrowserMapper mapper,
            TimeAuthority time,
            EntrySubjects.Visibility entry,
            AuthorizationSubjects facts,
            ServerParticipationPolicy participation,
            ServerAuthority serverAuthority,
            ServerScopes servers,
            BrowserLoginAuthority browser,
            ProtectedCursor cursor,
            String issuer,
            CommunityDisplayNames displayNames) {
        this.displayNames = displayNames;
        this.settings = settings;
        this.mapper = mapper;
        this.time = time;
        this.entry = entry;
        this.facts = facts;
        this.participation = participation;
        this.serverAuthority = serverAuthority;
        this.servers = servers;
        this.browser = browser;
        this.cursor = cursor;
        this.issuer = issuer;
    }

    Overview overview(EntryActor actor, Integer limit) {
        return guarded(
                actor,
                viewer -> {
                    boolean member = viewer.actor().member();
                    var rows = new HashMap<UUID, Population>();
                    for (var row :
                            mapper.populations(
                                    settings.processGeneration(),
                                    time.instant(),
                                    settings.staleSeconds(),
                                    member)) {
                        rows.put(
                                row.server(),
                                new Population(
                                        status(row.expected(), row.fresh()),
                                        row.fresh() == 0 ? null : row.count(),
                                        row.observedAt(),
                                        member && row.fresh() > 0 ? row.roles() : null));
                    }
                    var candidates = mapper.servers();
                    Set<UUID> active =
                            member
                                    ? participation.memberActivityScopes(
                                            viewer.actor(),
                                            candidates.stream()
                                                    .map(ActivityBrowserMapper.Server::id)
                                                    .toList())
                                    : Set.of();
                    var servers = new ArrayList<ServerPopulation>();
                    for (var server : candidates) {
                        if (active.contains(server.id()) || eligible(viewer, server.id())) {
                            servers.add(
                                    new ServerPopulation(
                                            server.id(),
                                            server.name(),
                                            rows.getOrDefault(server.id(), NOT_CONFIGURED)));
                            if (limit != null && servers.size() == limit) break;
                        }
                    }
                    return new Overview(
                            member ? rows.getOrDefault(null, NOT_CONFIGURED) : null,
                            List.copyOf(servers));
                });
    }

    Online online(EntryActor actor, UUID server, String token) {
        return guarded(
                actor,
                viewer -> {
                    requireMemberScope(viewer, server);
                    var binding =
                            new ProtectedCursor.Context(
                                    "ACTIVITY_ONLINE",
                                    viewer.actor().id(),
                                    viewer.loginId(),
                                    viewer.loginGeneration(),
                                    scopeKey(server),
                                    "",
                                    "IDENTITY",
                                    PAGE_SIZE);
                    var cursorPage =
                            token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows =
                            mapper.online(
                                    settings.processGeneration(),
                                    time.instant(),
                                    settings.staleSeconds(),
                                    server,
                                    cursorPage.lastTime(),
                                    cursorPage.lastId(),
                                    PAGE_SIZE + 1);
                    var coverage = rows.getFirst();
                    String next = null;
                    List<OnlineItem> items = List.of();
                    if (coverage.principal() != null) {
                        if (rows.size() > PAGE_SIZE) {
                            var last = rows.get(PAGE_SIZE - 1);
                            next =
                                    cursor.next(
                                            binding, cursorPage, last.mode(), last.minecraftId());
                            rows = rows.subList(0, PAGE_SIZE);
                        }
                        var labels =
                                displayNames.labels(
                                        rows.stream()
                                                .map(ActivityBrowserMapper.OnlineRow::principal)
                                                .distinct()
                                                .toList());
                        items =
                                rows.stream()
                                        .map(
                                                row -> {
                                                    var label = labels.get(row.principal());
                                                    return label == null
                                                            ? ANONYMOUS
                                                            : new OnlineItem(
                                                                    row.gameName(),
                                                                    label.name(),
                                                                    row.principal(),
                                                                    label.member()
                                                                            ? "MEMBER"
                                                                            : "VISITOR",
                                                                    label.hasAvatar());
                                                })
                                        .toList();
                    }
                    requireMemberScope(viewer, server);
                    return new Online(
                            status(coverage.expected(), coverage.fresh()),
                            coverage.observedAt(),
                            items,
                            next);
                });
    }

    Participation participation(EntryActor actor, UUID server) {
        return guarded(
                actor,
                viewer -> {
                    requireMemberScope(viewer, server);
                    var result =
                            mapper.participation(
                                    server, time.instant().atZone(DAY_ZONE).toLocalDate());
                    requireMemberScope(viewer, server);
                    return new Participation(
                            result.today(),
                            result.week(),
                            result.month(),
                            result.participants(),
                            result.seconds());
                });
    }

    private static String status(long expected, long fresh) {
        if (expected == 0) return "NOT_CONFIGURED";
        if (fresh == 0) return "UNAVAILABLE";
        return fresh < expected ? "PARTIAL" : "COMPLETE";
    }

    History history(EntryActor actor, UUID server, String range, Integer year) {
        return guarded(
                actor,
                viewer -> {
                    requireScope(viewer, server);
                    var now = time.instant();
                    if ("year".equals(range)) {
                        var dates = dates(now, range, year);
                        var days =
                                mapper.days(server, dates.start(), dates.end()).stream()
                                        .collect(
                                                Collectors.toMap(
                                                        ActivityBrowserMapper.HistoryRow::at,
                                                        Function.identity()));
                        var today = now.atZone(DAY_ZONE).toLocalDate();
                        var points = new ArrayList<HistoryPoint>(366);
                        for (var day = dates.start();
                                day.isBefore(dates.end()) && !day.isAfter(today);
                                day = day.plusDays(1)) {
                            var at = day.atStartOfDay(DAY_ZONE).toInstant();
                            var value = days.get(at);
                            points.add(
                                    value == null
                                            ? new HistoryPoint(at, "UNAVAILABLE", null, null, 0, 0)
                                            : point(value));
                        }
                        return new History(List.copyOf(points));
                    }
                    if (year != null) throw invalid();
                    long hours =
                            switch (range) {
                                case "24h" -> 24;
                                case "7d" -> 168;
                                case "30d" -> 720;
                                default -> throw invalid();
                            };
                    // Keep the 24-hour view at the configured sampling resolution (max 1,440
                    // points).
                    // Longer views collapse real observations into distinct hours and never
                    // interpolate gaps.
                    if (hours == 24) {
                        var start = now.minus(24, ChronoUnit.HOURS);
                        return new History(
                                mapper.historySlots(server, start, now, false).stream()
                                        .map(ActivityBrowserService::point)
                                        .toList());
                    }
                    var start =
                            now.truncatedTo(ChronoUnit.HOURS).minus(hours - 1, ChronoUnit.HOURS);
                    var buckets =
                            mapper.historySlots(server, start, now, true).stream()
                                    .collect(
                                            Collectors.toMap(
                                                    ActivityBrowserMapper.HistoryRow::at,
                                                    Function.identity()));
                    var points = new ArrayList<HistoryPoint>((int) hours);
                    for (var at = start; !at.isAfter(now); at = at.plus(1, ChronoUnit.HOURS)) {
                        var bucket = buckets.get(at);
                        points.add(
                                bucket == null
                                        ? new HistoryPoint(at, "UNAVAILABLE", null, null, 0, 0)
                                        : point(bucket));
                    }
                    return new History(List.copyOf(points));
                });
    }

    private static HistoryPoint point(ActivityBrowserMapper.HistoryRow row) {
        return new HistoryPoint(
                row.at(), row.status(), row.count(), row.peak(), row.complete(), row.expected());
    }

    Personal personal(EntryActor actor, String range, Integer year) {
        return guarded(
                actor,
                viewer -> {
                    var dates = dates(time.instant(), range, year);
                    var servers = new ArrayList<ServerTime>();
                    var identities = new ArrayList<ActivityBrowserMapper.TimeRow>();
                    var splits = new HashMap<Identity, List<ServerTime>>();
                    long total = 0;
                    for (var row : mapper.own(viewer.actor().id(), dates.start(), dates.end())) {
                        switch (row.scope()) {
                            case 0 -> total = seconds(row.micros());
                            case 1 -> servers.add(serverTime(row));
                            case 2 -> identities.add(row);
                            case 3 ->
                                    splits.computeIfAbsent(
                                                    new Identity(row.mode(), row.minecraftId()),
                                                    k -> new ArrayList<>())
                                            .add(serverTime(row));
                            default -> throw failure(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                        }
                    }
                    return new Personal(
                            total,
                            List.copyOf(servers),
                            identities.stream()
                                    .map(
                                            row ->
                                                    new Account(
                                                            row.mode() + ":" + row.minecraftId(),
                                                            row.mode(),
                                                            row.name(),
                                                            seconds(row.micros()),
                                                            List.copyOf(
                                                                    splits.getOrDefault(
                                                                            new Identity(
                                                                                    row.mode(),
                                                                                    row
                                                                                            .minecraftId()),
                                                                            List.of()))))
                                    .toList());
                });
    }

    Leaderboard rank(EntryActor actor, UUID server, String range, Integer year, String token) {
        return guarded(
                actor,
                viewer -> {
                    requireMemberScope(viewer, server);
                    var binding = rankBinding(viewer, server, range, year);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var dates = dates(page.issuedAt(), range, year);
                    var businessDay = page.issuedAt().atZone(DAY_ZONE).toLocalDate();
                    var key =
                            new ActivityBrowserMapper.RankKey(
                                    settings.processGeneration(),
                                    issuer,
                                    server,
                                    businessDay,
                                    dates.start(),
                                    dates.end());
                    var version =
                            token == null ? mapper.openRank(key, page.issuedAt()) : page.lastId();
                    long after = token == null ? 0 : ordinal(page.lastTime());
                    var expires = mapper.shareRank(key, version, time.instant());
                    if (expires == null) throw failure(ApiErrorCode.STATE_CONFLICT);
                    var rows = mapper.rankPage(version, after, PAGE_SIZE + 1);
                    if (token != null && rows.isEmpty()) throw failure(ApiErrorCode.STATE_CONFLICT);
                    var next =
                            rows.size() > PAGE_SIZE
                                    ? cursor.next(
                                            binding,
                                            page,
                                            Long.toString(rows.get(PAGE_SIZE - 1).ordinal()),
                                            version)
                                    : null;
                    if (next != null) rows = rows.subList(0, PAGE_SIZE);
                    // Scores stay fixed; labels follow current personnel-directory disclosure on
                    // each page.
                    var names =
                            displayNames.visible(
                                    rows.stream()
                                            .map(ActivityBrowserMapper.Ranked::principal)
                                            .toList());
                    requireMemberScope(viewer, server);
                    requireUnexpiredAtCommit(expires);
                    return new Leaderboard(
                            rows.stream()
                                    .map(
                                            score ->
                                                    new Rank(
                                                            score.ordinal(),
                                                            names.get(score.principal()),
                                                            seconds(score.micros())))
                                    .toList(),
                            next);
                });
    }

    private static long ordinal(String cursorValue) {
        try {
            long value = Long.parseLong(cursorValue);
            if (value >= PAGE_SIZE && value % PAGE_SIZE == 0) return value;
        } catch (NumberFormatException malformed) {
            /* Invalid protected cursor position. */
        }
        throw invalid();
    }

    private void requireUnexpiredAtCommit(Instant expires) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        if (!time.instant().isBefore(expires))
                            throw failure(ApiErrorCode.STATE_CONFLICT);
                    }
                });
    }

    private ProtectedCursor.Context rankBinding(
            Viewer viewer, UUID server, String range, Integer year) {
        return new ProtectedCursor.Context(
                "PLAYTIME_LEADERBOARD",
                viewer.actor().id(),
                viewer.loginId(),
                viewer.loginGeneration(),
                scopeKey(server),
                range + ":" + year,
                "DURATION_DESC",
                PAGE_SIZE);
    }

    private static String scopeKey(UUID server) {
        return server == null ? "COMMUNITY" : "SERVER:" + server;
    }

    private void requireMemberScope(Viewer viewer, UUID server) {
        if (!viewer.actor().member()) throw failure(ApiErrorCode.ACCESS_DENIED);
        requireScope(viewer, server);
    }

    private void requireScope(Viewer viewer, UUID server) {
        if (server == null) {
            if (!viewer.actor().member()) throw failure(ApiErrorCode.ACCESS_DENIED);
        } else if (!mapper.visibleServer(server) || !eligible(viewer, server))
            throw failure(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private boolean eligible(Viewer viewer, UUID server) {
        var proof = participation.resolve(viewer.actor(), server);
        if (proof != null) {
            participation.recheck(viewer.actor(), proof);
            if (proof.visitor() != null && proof.visitor().supportUntil() != null)
                time.before(proof.visitor().supportUntil());
            return true;
        }
        // Preserve scoped manager history access, including authorized archived servers.
        var request = new AuthorizationRequest("server.session.read", "SERVER", server);
        var management = serverAuthority.resolve(viewer.actor(), request);
        if (!management.candidate()) return false;
        var until = management.until();
        if ("SYSTEM_ROLE".equals(management.source())) {
            // An effective assignment is sufficient even for a platform administrator.
            var assignment = servers.activeAssignment(server, viewer.actor().id(), time.instant());
            if (assignment == null) BrowserLoginAuthority.requireQualification(viewer.qualified());
            else until = assignment.expiresAt();
        }
        if (until != null) time.before(until);
        return true;
    }

    private <T> T guarded(EntryActor actor, Function<Viewer, T> work) {
        return browser.reviewable(
                actor,
                (login, deadline, qualified) -> {
                    if (!entry.shareGate())
                        throw failure(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    var viewer = usable(facts.own(issuer, actor.subject()));
                    facts.shareProfiles(List.of(viewer.id()));
                    viewer = readyViewer(actor);
                    var result =
                            work.apply(
                                    new Viewer(
                                            viewer,
                                            login.loginId(),
                                            login.processGeneration(),
                                            qualified));
                    readyViewer(actor);
                    time.before(deadline);
                    return result;
                });
    }

    private AuthorizationSubjects.Facts readyViewer(EntryActor actor) {
        var viewer = usable(facts.ownWithReadiness(issuer, actor.subject()));
        PeopleAdmission.requireCaller(Boolean.TRUE.equals(viewer.ready()));
        return viewer;
    }

    private AuthorizationSubjects.Facts usable(AuthorizationSubjects.Facts viewer) {
        if (viewer == null || !viewer.entered()) throw failure(ApiErrorCode.ACCESS_DENIED);
        if (viewer.terminal() || entry.profileSuppressed(viewer.id()))
            throw failure(ApiErrorCode.SSO_ACCESS_DENIED);
        if (viewer.suspended()) throw failure(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        return viewer;
    }

    private static Dates dates(Instant now, String range, Integer year) {
        var today = now.atZone(DAY_ZONE).toLocalDate();
        var tomorrow = today.plusDays(1);
        if ("year".equals(range)) {
            int y = year == null ? today.getYear() : year;
            if (y < 2000 || y > today.getYear()) throw invalid();
            return new Dates(LocalDate.of(y, 1, 1), LocalDate.of(y + 1, 1, 1));
        }
        if (year != null) throw invalid();
        return switch (range) {
            case "today" -> new Dates(today, tomorrow);
            case "7d" -> new Dates(today.minusDays(6), tomorrow);
            case "30d" -> new Dates(today.minusDays(29), tomorrow);
            case "all" -> new Dates(LocalDate.of(2000, 1, 1), tomorrow);
            default -> throw invalid();
        };
    }

    private static ServerTime serverTime(ActivityBrowserMapper.TimeRow row) {
        return new ServerTime(row.serverId(), row.serverName(), seconds(row.micros()));
    }

    private static long seconds(long micros) {
        return micros / MICROS_PER_SECOND;
    }

    private static ApiException invalid() {
        return failure(ApiErrorCode.INVALID_REQUEST);
    }

    private static ApiException failure(ApiErrorCode code) {
        return new ApiException(code);
    }
}
