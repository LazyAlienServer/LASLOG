package org.las.log.gateway.activity;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationRequest;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.gateway.activity.infrastructure.ActivityBrowserMapper;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.profile.CommunityDisplayNames;
import org.las.log.server.ServerAuthority;
import org.las.log.server.ServerParticipationPolicy;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class ActivityBrowserService {
    static final ZoneId DAY_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int PAGE_SIZE = 20;
    private static final Population NOT_CONFIGURED = new Population("NOT_CONFIGURED", null, null);
    private static final int MICROS_PER_SECOND = 1_000_000;
    private final ActivitySettings settings;
    private final ActivityBrowserMapper mapper;
    private final CommunityDisplayNames displayNames;
    private final TimeAuthority time;
    private final EntryMapper entry;
    private final AuthorizationFactsMapper facts;
    private final ServerParticipationPolicy participation;
    private final ServerAuthority serverAuthority;
    private final ServerMapper servers;
    private final BrowserLoginAuthority browser;
    private final ProtectedCursor cursor;
    private final String issuer;

    record Population(String status, Long count, Instant observedAt) {}

    record ServerPopulation(UUID serverId, String name, Population population) {}

    record Overview(Population overall, List<ServerPopulation> servers) {}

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
            AuthorizationFactsMapper.Facts actor,
            UUID loginId,
            UUID loginGeneration,
            boolean qualified) {}

    private record Dates(LocalDate start, LocalDate end) {}

    private record Identity(String mode, UUID uuid) {}

    ActivityBrowserService(
            ActivitySettings settings,
            ActivityBrowserMapper mapper,
            TimeAuthority time,
            EntryMapper entry,
            AuthorizationFactsMapper facts,
            ServerParticipationPolicy participation,
            ServerAuthority serverAuthority,
            ServerMapper servers,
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

    Overview overview(EntryActor actor) {
        return guarded(
                actor,
                viewer -> {
                    var now = time.instant();
                    var rows = new HashMap<UUID, Population>();
                    for (var row :
                            mapper.populations(
                                    settings.processGeneration(), now, settings.staleSeconds())) {
                        Population population =
                                row.expected() == 0
                                        ? NOT_CONFIGURED
                                        : row.fresh() == 0
                                                ? new Population("UNAVAILABLE", null, null)
                                                : new Population(
                                                        row.fresh() < row.expected()
                                                                ? "PARTIAL"
                                                                : "COMPLETE",
                                                        row.count(),
                                                        row.observedAt());
                        rows.put(row.server(), population);
                    }
                    var servers = new ArrayList<ServerPopulation>();
                    for (var server : mapper.servers())
                        if (eligible(viewer, server.id())) {
                            servers.add(
                                    new ServerPopulation(
                                            server.id(),
                                            server.name(),
                                            rows.getOrDefault(server.id(), NOT_CONFIGURED)));
                        }
                    return new Overview(
                            viewer.actor().member()
                                    ? rows.getOrDefault(null, NOT_CONFIGURED)
                                    : null,
                            List.copyOf(servers));
                });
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
                    requireRanking(viewer, server);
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
                    requireRanking(viewer, server);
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
                server == null ? "COMMUNITY" : "SERVER:" + server,
                range + ":" + year,
                "DURATION_DESC",
                PAGE_SIZE);
    }

    private void requireRanking(Viewer viewer, UUID server) {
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
            var assignment = servers.effective(server, viewer.actor().id(), time.instant());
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

    private AuthorizationFactsMapper.Facts readyViewer(EntryActor actor) {
        var viewer = usable(facts.ownWithReadiness(issuer, actor.subject()));
        PeopleAdmission.requireCaller(Boolean.TRUE.equals(viewer.ready()));
        return viewer;
    }

    private AuthorizationFactsMapper.Facts usable(AuthorizationFactsMapper.Facts viewer) {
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
