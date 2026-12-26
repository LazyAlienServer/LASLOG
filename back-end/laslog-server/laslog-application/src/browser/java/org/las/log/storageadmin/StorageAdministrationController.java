package org.las.log.storageadmin;

import static org.las.log.api.BrowserRequest.limit;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserResponse.response;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.storageadmin.StorageAdministration.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@BrowserAuthorityErrors
@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class StorageAdministrationController {
    private final BrowserSessionAccess session;
    private final StorageAdministration storage;

    public StorageAdministrationController(
            StorageAdministration storage, BrowserSessionAccess session) {
        this.session = session;
        this.storage = storage;
    }

    @GetMapping("/api/v1/admin/storage/summary")
    ResponseEntity<?> summary(HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, storage.summary(session.actor(request, auth)));
    }

    @GetMapping("/api/v1/admin/storage/resources")
    ResponseEntity<?> resources(HttpServletRequest request, Authentication auth) {
        queries(request, "kind", "projectId", "q", "order", "limit", "cursor");
        String project = request.getParameter("projectId");
        Integer size = limit(request);
        return response(
                request,
                storage.page(
                        session.actor(request, auth),
                        value(Kind.class, request.getParameter("kind"), null),
                        project == null ? null : uuid(project),
                        request.getParameter("q"),
                        value(Order.class, request.getParameter("order"), Order.BYTES),
                        size == null ? 20 : size,
                        request.getParameter("cursor")));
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
                storage.resource(
                        session.actor(request, auth), value(Kind.class, kind, null), uuid(id)));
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
