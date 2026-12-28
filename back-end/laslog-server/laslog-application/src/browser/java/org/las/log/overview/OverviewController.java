package org.las.log.overview;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.api.text.SearchTerms;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class OverviewController {
    private final HomeOverview overview;
    private final GlobalSearch search;
    private final ManagementOverview management;
    private final PersonalActions actions;
    private final PersonOverview person;
    private final BrowserSessionAccess sessions;
    private final ApiErrorWriter errors;

    public OverviewController(
            HomeOverview overview,
            GlobalSearch search,
            ManagementOverview management,
            PersonalActions actions,
            PersonOverview person,
            BrowserSessionAccess sessions,
            ApiErrorWriter errors) {
        this.overview = overview;
        this.search = search;
        this.management = management;
        this.actions = actions;
        this.person = person;
        this.sessions = sessions;
        this.errors = errors;
    }

    @GetMapping("/api/v1/me/action-items")
    public ResponseEntity<ApiResponse<PersonalActions.View>> actions(
            HttpServletRequest request, Authentication auth) {
        var params = request.getParameterMap();
        if (!java.util.Set.of("kind", "cursor", "limit").containsAll(params.keySet())
                || params.values().stream().anyMatch(values -> values.length != 1))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var kind = request.getParameter("kind");
        var size = request.getParameter("limit");
        PersonalActions.Kind selected;
        int limit;
        try {
            selected = kind == null ? null : PersonalActions.Kind.valueOf(kind);
            if (size != null && !size.matches("[1-9][0-9]{0,2}"))
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            limit = size == null ? 5 : Integer.parseInt(size);
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
        try {
            var value =
                    actions.read(
                            sessions.actor(request, auth),
                            RequestIdFilter.requestId(request),
                            selected,
                            new PageParameters(limit, request.getParameter("cursor")));
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(ApiResponse.of(request, value));
        } catch (SecurityStateException failure) {
            throw new ApiException(BrowserSessionAccess.sessionError(request));
        }
    }

    @GetMapping("/api/v1/overview/home")
    public ResponseEntity<ApiResponse<HomeOverview.View>> home(
            HttpServletRequest request, Authentication auth) {
        var selection = sections(request, HomeOverview.Section.class);
        if (request.getQueryString() == null && request.getParameterMap().isEmpty())
            selection.remove(HomeOverview.Section.ACTIONS);
        try {
            var value =
                    overview.read(
                            sessions.actor(request, auth),
                            RequestIdFilter.requestId(request),
                            selection);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(ApiResponse.of(request, value));
        } catch (SecurityStateException failure) {
            throw new ApiException(BrowserSessionAccess.sessionError(request));
        }
    }

    @PostMapping(path = "/api/v1/overview/search", consumes = "application/json")
    public ResponseEntity<ApiResponse<GlobalSearch.View>> search(
            HttpServletRequest request, Authentication auth) {
        var selection = sections(request, GlobalSearch.Section.class);
        var body = BoundedBrowserJson.read(request, 2048);
        if (body == null
                || !body.isObject()
                || body.size() != 1
                || !body.has("q")
                || !body.get("q").isString()) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        try {
            var value =
                    search.read(
                            sessions.actor(request, auth),
                            RequestIdFilter.requestId(request),
                            SearchTerms.require(body.get("q").stringValue()),
                            selection);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(ApiResponse.of(request, value));
        } catch (SecurityStateException failure) {
            throw new ApiException(BrowserSessionAccess.sessionError(request));
        }
    }

    @GetMapping("/api/v1/overview/management")
    public ResponseEntity<ApiResponse<ManagementOverview.View>> management(
            HttpServletRequest request, Authentication auth) {
        var selection = sections(request, ManagementOverview.Section.class);
        try {
            var value = management.read(sessions.actor(request, auth), selection);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(ApiResponse.of(request, value));
        } catch (SecurityStateException failure) {
            throw new ApiException(BrowserSessionAccess.sessionError(request));
        }
    }

    @GetMapping("/api/v1/profiles/{person}/community-summary")
    public ResponseEntity<?> communitySummary(
            @PathVariable("person") String id, HttpServletRequest request, Authentication auth) {
        requireQueries(request, Set.of("preview"));
        var preview = request.getParameter("preview");
        if (preview != null && !Set.of("true", "false").contains(preview))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.of(
                                request,
                                person.read(
                                        sessions.actor(request, auth),
                                        profileId(id),
                                        !"false".equals(preview))));
    }

    @GetMapping("/api/v1/profiles/{person}/projects")
    public ResponseEntity<?> communityProjects(
            @PathVariable("person") String id, HttpServletRequest request, Authentication auth) {
        requireQueries(
                request,
                Set.of(
                        "lifecycle",
                        "projectType",
                        "businessStatus",
                        "relationship",
                        "limit",
                        "cursor"));
        var limit = request.getParameter("limit");
        if (limit != null && !limit.matches("[1-9][0-9]{0,2}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var cursor = request.getParameter("cursor");
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]{1,2048}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.of(
                                request,
                                person.projects(
                                        sessions.actor(request, auth),
                                        profileId(id),
                                        request.getParameter("lifecycle"),
                                        request.getParameter("projectType"),
                                        request.getParameter("businessStatus"),
                                        request.getParameter("relationship"),
                                        limit == null ? null : Integer.valueOf(limit),
                                        cursor)));
    }

    private static void requireQueries(HttpServletRequest request, Set<String> allowed) {
        if (request.getParameterMap().entrySet().stream()
                .anyMatch(item -> !allowed.contains(item.getKey()) || item.getValue().length != 1))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static UUID profileId(String id) {
        if (!id.matches("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return UUID.fromString(id);
    }

    private static <S extends Enum<S>> EnumSet<S> sections(
            HttpServletRequest request, Class<S> type) {
        if (request.getQueryString() == null && request.getParameterMap().isEmpty())
            return EnumSet.allOf(type);
        var values = request.getParameterValues("sections");
        if (request.getParameterMap().size() != 1
                || values == null
                || values.length != 1
                || values[0].length() > 128) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var sections = EnumSet.noneOf(type);
        for (String value : values[0].split(",", -1)) {
            try {
                if (!sections.add(Enum.valueOf(type, value)))
                    throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            } catch (IllegalArgumentException invalid) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            }
        }
        return sections;
    }

    @ExceptionHandler(SecurityStateException.class)
    public void invalidSession(
            HttpServletRequest request, HttpServletResponse response, Authentication auth)
            throws java.io.IOException {
        rejected(
                request,
                response,
                auth,
                new ApiException(BrowserSessionAccess.sessionError(request)));
    }

    @ExceptionHandler(ApiException.class)
    public void rejected(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication auth,
            ApiException denied)
            throws java.io.IOException {
        if (denied.code() == ApiErrorCode.SSO_ACCESS_DENIED
                || denied.code() == ApiErrorCode.SESSION_EXPIRED) {
            try {
                sessions.endCurrent(auth, request, response);
            } catch (RuntimeException unavailable) {
                errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return;
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
        errors.write(request, response, denied.code());
    }
}
