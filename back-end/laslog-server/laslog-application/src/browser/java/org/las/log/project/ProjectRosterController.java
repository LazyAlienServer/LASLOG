package org.las.log.project;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ApiResponse;
import org.las.log.api.PageParameters;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
public final class ProjectRosterController {
    private final ProjectRosterService roster;
    private final BrowserSessionAccess browser;

    public ProjectRosterController(ProjectRosterService roster, BrowserSessionAccess browser) {
        this.roster = roster;
        this.browser = browser;
    }

    @GetMapping("/api/v1/projects/{project}/collaboration-roster")
    ResponseEntity<?> roster(@PathVariable String project, HttpServletRequest r, Authentication a) {
        query(r, Set.of("role", "q", "limit", "cursor"));
        String rawRole = r.getParameter("role"), rawLimit = r.getParameter("limit");
        ProjectRosterService.Role role;
        PageParameters page;
        try {
            role = rawRole == null ? null : ProjectRosterService.Role.valueOf(rawRole);
            if (rawLimit != null && !rawLimit.matches("[1-9][0-9]{0,2}")) invalid();
            page =
                    PageParameters.of(
                            rawLimit == null ? null : Integer.valueOf(rawLimit),
                            r.getParameter("cursor"));
        } catch (IllegalArgumentException bad) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
        return out(
                r,
                roster.roster(
                        browser.actor(r, a),
                        ProjectRoleRequestParser.uuid(project),
                        role,
                        r.getParameter("q"),
                        page));
    }

    @GetMapping("/api/v1/me/project-invitations/{invitation}/brief")
    ResponseEntity<?> inviteeBrief(
            @PathVariable String invitation, HttpServletRequest r, Authentication a) {
        query(r, Set.of());
        return out(
                r,
                roster.inviteeBrief(
                        browser.actor(r, a), ProjectRoleRequestParser.uuid(invitation)));
    }

    private static void query(HttpServletRequest r, Set<String> allowed) {
        if (r.getParameterMap().entrySet().stream()
                .anyMatch(p -> !allowed.contains(p.getKey()) || p.getValue().length != 1))
            invalid();
    }

    private static ResponseEntity<?> out(HttpServletRequest r, Object body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(r, body));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
