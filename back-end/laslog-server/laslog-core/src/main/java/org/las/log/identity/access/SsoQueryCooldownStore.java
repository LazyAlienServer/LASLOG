package org.las.log.identity.access;

import java.time.*;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Retry-After is availability metadata; no epoch or account-state mutation. */
public final class SsoQueryCooldownStore {
    private final JdbcClient jdbc;
    private final String issuer;
    private final Clock clock;

    public SsoQueryCooldownStore(JdbcClient jdbc, String issuer, Clock clock) {
        this.jdbc = jdbc;
        this.issuer = issuer;
        this.clock = clock;
    }

    public Duration remaining() {
        var until =
                jdbc.sql(
                                "SELECT cooldown_until FROM laslog.sso_query_cooldowns WHERE issuer=:issuer")
                        .param("issuer", issuer)
                        .query(OffsetDateTime.class)
                        .optional();
        return until.map(value -> Duration.between(clock.instant(), value.toInstant()))
                .filter(value -> !value.isNegative() && !value.isZero())
                .orElse(Duration.ZERO);
    }

    public void postpone(Duration delay) {
        jdbc.sql(
                        "INSERT INTO laslog.sso_query_cooldowns(issuer,cooldown_until) VALUES(:issuer,:until) ON CONFLICT(issuer) DO UPDATE SET cooldown_until=GREATEST(sso_query_cooldowns.cooldown_until,EXCLUDED.cooldown_until)")
                .param("issuer", issuer)
                .param("until", clock.instant().plus(delay).atOffset(ZoneOffset.UTC))
                .update();
    }
}
