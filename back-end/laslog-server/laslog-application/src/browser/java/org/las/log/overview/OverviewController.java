package org.las.log.overview;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.EnumSet;
import org.las.log.api.*;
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
    private final BrowserSessionAccess sessions;
    private final ApiErrorWriter errors;

    public OverviewController(
            HomeOverview overview, BrowserSessionAccess sessions, ApiErrorWriter errors) {
        this.overview = overview;
        this.sessions = sessions;
        this.errors = errors;
    }

    @GetMapping("/api/v1/overview/home")
    public ResponseEntity<ApiResponse<HomeOverview.View>> home(
            HttpServletRequest request, Authentication auth) {
        var selection = sections(request);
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

    private static EnumSet<HomeOverview.Section> sections(HttpServletRequest request) {
        if (request.getQueryString() == null && request.getParameterMap().isEmpty())
            return EnumSet.allOf(HomeOverview.Section.class);
        var values = request.getParameterValues("sections");
        if (request.getParameterMap().size() != 1
                || values == null
                || values.length != 1
                || values[0].length() > 128) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var sections = EnumSet.noneOf(HomeOverview.Section.class);
        for (String value : values[0].split(",", -1)) {
            try {
                if (!sections.add(HomeOverview.Section.valueOf(value)))
                    throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            } catch (IllegalArgumentException invalid) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            }
        }
        return sections;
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
