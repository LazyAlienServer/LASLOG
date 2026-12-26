package org.las.log.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A disclosure projection, never a capability, receipt, or command input. */
public record OperationImpact(
        String action,
        UUID scopeId,
        UUID targetId,
        List<String> versions,
        Instant recheckAt,
        List<Effect> effects) {
    public enum Kind {
        CHANGE,
        PRESERVED,
        UNKNOWN
    }

    public record Effect(String code, Kind kind, Integer count) {}

    public static Effect change(String code) {
        return new Effect(code, Kind.CHANGE, null);
    }

    public static Effect change(String code, int count) {
        return new Effect(code, Kind.CHANGE, count);
    }

    public static Effect preserved(String code) {
        return new Effect(code, Kind.PRESERVED, null);
    }

    public static Effect preserved(String code, int count) {
        return new Effect(code, Kind.PRESERVED, count);
    }

    public static Effect unknown(String code) {
        return new Effect(code, Kind.UNKNOWN, null);
    }

    public static Instant deadline(Instant now, Instant... until) {
        Instant deadline = now.plusSeconds(30);
        for (Instant bound : until) {
            if (bound != null && bound.isBefore(deadline)) deadline = bound;
        }
        return deadline;
    }

    /** Reject a known deadline reached during assembly, including an authority/source expiry. */
    public OperationImpact current(Instant now) {
        if (!now.isBefore(recheckAt)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return this;
    }
}
