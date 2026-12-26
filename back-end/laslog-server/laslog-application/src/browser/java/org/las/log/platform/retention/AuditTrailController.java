package org.las.log.platform.retention;

import jakarta.servlet.http.HttpServletRequest;
import java.time.*;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.platform.retention.AuditTrailRead.*;
import org.las.log.work.WorkHttp;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class AuditTrailController extends WorkHttp {
    private final AuditTrailRead audit;

    public AuditTrailController(AuditTrailRead audit, BrowserSessionAccess browser) {
        super(browser);
        this.audit = audit;
    }

    @GetMapping("/api/v1/admin/audit/events")
    ResponseEntity<?> events(HttpServletRequest r, Authentication auth) {
        queries(
                r,
                "fromAt",
                "untilAt",
                "actorId",
                "actorKind",
                "module",
                "action",
                "outcome",
                "targetKind",
                "targetId",
                "limit",
                "cursor");
        Integer size = limit(r);
        String actorId = query(r, "actorId"), targetId = query(r, "targetId");
        return response(
                r,
                audit.page(
                        actor(r, auth),
                        new Query(
                                instant(requiredQuery(r, "fromAt")),
                                instant(requiredQuery(r, "untilAt")),
                                actorId == null ? null : uuid(actorId),
                                value(ActorKind.class, query(r, "actorKind")),
                                value(AuditTrailRead.Module.class, query(r, "module")),
                                query(r, "action"),
                                value(Outcome.class, query(r, "outcome")),
                                value(TargetKind.class, query(r, "targetKind")),
                                targetId == null ? null : uuid(targetId),
                                size == null ? 20 : size,
                                query(r, "cursor"))));
    }

    @GetMapping("/api/v1/admin/audit/events/{eventId}")
    ResponseEntity<?> detail(
            @PathVariable String eventId, HttpServletRequest r, Authentication auth) {
        queries(r);
        return response(r, audit.detail(actor(r, auth), uuid(eventId)));
    }

    private static Instant instant(String raw) {
        if (!raw.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))
            invalid();
        try {
            return Instant.parse(raw);
        } catch (DateTimeException malformed) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static <T extends Enum<T>> T value(Class<T> type, String raw) {
        if (raw == null) return null;
        try {
            return Enum.valueOf(type, raw);
        } catch (IllegalArgumentException malformed) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }
}
