package org.las.log.gateway.activity.infrastructure;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * Explicit read models. Gateway playback, grants and durable closes do not consume these
 * projections.
 */
@Mapper
public interface ActivityBrowserMapper {
    record Server(UUID id, String name) {}

    record PopulationRow(
            UUID server, long expected, long fresh, long count, Instant observedAt, long roles) {}

    record OnlineRow(
            long expected,
            long fresh,
            Instant observedAt,
            UUID principal,
            String mode,
            UUID minecraftId,
            String gameName) {}

    record Participation(long today, long week, long month, long participants, long seconds) {}

    record ReporterCoverage(long expected, long fresh, Instant observedAt, boolean bounded) {}

    record HistoryRow(
            Instant at, String status, Double count, Integer peak, int complete, int expected) {}

    record TimeRow(
            int scope,
            UUID serverId,
            String serverName,
            String mode,
            UUID minecraftId,
            String name,
            long micros) {}

    record Ranked(long ordinal, UUID principal, long micros) {}

    record RankKey(
            UUID process,
            String issuer,
            UUID server,
            LocalDate businessDay,
            LocalDate start,
            LocalDate end) {}

    List<Server> servers();

    boolean visibleServer(@Param("server") UUID server);

    List<PopulationRow> populations(
            @Param("process") UUID process,
            @Param("now") Instant now,
            @Param("staleSeconds") int staleSeconds,
            @Param("member") boolean member);

    List<OnlineRow> online(
            @Param("process") UUID process,
            @Param("now") Instant now,
            @Param("staleSeconds") int staleSeconds,
            @Param("server") UUID server,
            @Param("afterMode") String afterMode,
            @Param("afterId") UUID afterId,
            @Param("limit") int limit);

    Participation participation(@Param("server") UUID server, @Param("today") LocalDate today);

    ReporterCoverage reporterCoverage(
            @Param("process") UUID process,
            @Param("now") Instant now,
            @Param("staleSeconds") int staleSeconds);

    List<HistoryRow> historySlots(
            @Param("server") UUID server,
            @Param("start") Instant start,
            @Param("end") Instant end,
            @Param("hourly") boolean hourly);

    List<HistoryRow> days(
            @Param("server") UUID server,
            @Param("start") LocalDate start,
            @Param("end") LocalDate end);

    List<TimeRow> own(
            @Param("principal") UUID principal,
            @Param("start") LocalDate start,
            @Param("end") LocalDate end);

    UUID openRank(@Param("key") RankKey key, @Param("now") Instant now);

    Instant shareRank(
            @Param("key") RankKey key, @Param("version") UUID version, @Param("now") Instant now);

    List<Ranked> rankPage(
            @Param("version") UUID version, @Param("after") long after, @Param("limit") int limit);
}
