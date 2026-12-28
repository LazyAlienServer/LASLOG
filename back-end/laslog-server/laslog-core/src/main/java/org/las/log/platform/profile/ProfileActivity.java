package org.las.log.platform.profile;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.las.log.gateway.binding.MinecraftDisplay;
import org.las.log.platform.profile.infrastructure.ForegroundVisitMapper;
import org.springframework.stereotype.Service;

/** Composes owner projections only for the already authorized community page or profile. */
@Service
public final class ProfileActivity {
    private static final ZoneId DATE_ZONE = ZoneId.of("Asia/Shanghai");
    private static final long RELATIVE_LIMIT = Duration.ofDays(7).toSeconds();
    private static final long VISIT_INTERVAL = Duration.ofMinutes(5).toSeconds();

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Time(String unit, Integer amount, LocalDate date) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Summary(String defaultGameName, Long playtimeSeconds, Time lastActive) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Account(
            String mode,
            String gameName,
            boolean defaultDisplay,
            Time lastObserved,
            Long playtimeSeconds) {}

    private final MinecraftDisplay minecraft;
    private final ForegroundVisitMapper web;

    public ProfileActivity(MinecraftDisplay minecraft, ForegroundVisitMapper web) {
        this.minecraft = minecraft;
        this.web = web;
    }

    void visit(UUID viewer, Instant now) {
        web.record(viewer, now, now.minusSeconds(VISIT_INTERVAL));
    }

    Map<UUID, Summary> summaries(List<UUID> authorized, Instant now) {
        if (authorized.isEmpty()) return Map.of();
        Map<UUID, Instant> visits = new HashMap<>();
        for (var visit : web.visits(authorized)) visits.put(visit.principalId(), visit.visitedAt());
        Map<UUID, Summary> result = new HashMap<>();
        for (var game : minecraft.summaries(authorized)) {
            Instant latest = visits.get(game.principalId());
            if (game.lastObservedAt() != null
                    && (latest == null || game.lastObservedAt().isAfter(latest))) {
                latest = game.lastObservedAt();
            }
            Time seen = format(latest, now);
            if (game.defaultGameName() != null || game.playtimeSeconds() != null || seen != null) {
                result.put(
                        game.principalId(),
                        new Summary(game.defaultGameName(), game.playtimeSeconds(), seen));
            }
        }
        return result;
    }

    List<Account> accounts(UUID authorized, Instant now) {
        return minecraft.accounts(authorized).stream()
                .map(
                        a ->
                                new Account(
                                        a.mode(),
                                        a.gameName(),
                                        a.defaultDisplay(),
                                        format(a.lastObservedAt(), now),
                                        a.playtimeSeconds()))
                .toList();
    }

    private static Time format(Instant at, Instant now) {
        if (at == null || at.isAfter(now)) return null;
        long age = Duration.between(at, now).toSeconds();
        if (age < 3600) return new Time("MINUTE", (int) (age / 60), null);
        if (age < 86400) return new Time("HOUR", (int) (age / 3600), null);
        if (age < RELATIVE_LIMIT) return new Time("DAY", (int) (age / 86400), null);
        return new Time("DATE", null, at.atZone(DATE_ZONE).toLocalDate());
    }
}
