package org.las.log.gateway.activity;

import java.time.Instant;
import org.las.log.gateway.activity.infrastructure.ActivityBrowserMapper;

/** Reporter coverage only; no player roster or claim of gateway/provider availability. */
public final class GatewayReportingCoverage {
    public record Sample(long expected, long fresh, Instant oldestFreshAt, boolean bounded) {}

    private final ActivityBrowserMapper mapper;
    private final ActivitySettings settings;

    GatewayReportingCoverage(ActivityBrowserMapper mapper, ActivitySettings settings) {
        this.mapper = mapper;
        this.settings = settings;
    }

    public Sample current(Instant observedAt) {
        if (settings == null) return null;
        var result =
                mapper.reporterCoverage(
                        settings.processGeneration(), observedAt, settings.staleSeconds());
        return new Sample(result.expected(), result.fresh(), result.observedAt(), result.bounded());
    }
}
