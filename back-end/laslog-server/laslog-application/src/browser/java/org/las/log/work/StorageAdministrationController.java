package org.las.log.work;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.work.StorageAdministration.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class StorageAdministrationController extends WorkHttp {
    private final StorageAdministration storage;

    public StorageAdministrationController(
            StorageAdministration storage, BrowserSessionAccess session) {
        super(session);
        this.storage = storage;
    }

    @GetMapping("/api/v1/admin/storage/summary")
    ResponseEntity<?> summary(HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, storage.summary(actor(request, auth)));
    }

    @GetMapping("/api/v1/admin/storage/resources")
    ResponseEntity<?> resources(HttpServletRequest request, Authentication auth) {
        queries(request, "kind", "projectId", "q", "order", "limit", "cursor");
        String project = query(request, "projectId");
        Integer size = limit(request);
        return response(
                request,
                storage.page(
                        actor(request, auth),
                        value(Kind.class, query(request, "kind"), null),
                        project == null ? null : uuid(project),
                        query(request, "q"),
                        value(Order.class, query(request, "order"), Order.BYTES),
                        size == null ? 20 : size,
                        query(request, "cursor")));
    }

    @GetMapping("/api/v1/admin/storage/resources/{kind}/{id}")
    ResponseEntity<?> resource(
            @PathVariable String kind,
            @PathVariable String id,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                storage.resource(actor(request, auth), value(Kind.class, kind, null), uuid(id)));
    }

    private static <T extends Enum<T>> T value(Class<T> type, String raw, T fallback) {
        if (raw == null) return fallback;
        try {
            return Enum.valueOf(type, raw);
        } catch (IllegalArgumentException malformed) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }
}
