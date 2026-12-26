package org.las.log.project;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.ApiResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.AdminHistoryRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
public final class ManagedPersonProjectsController {
    private final BrowserSessionAccess sessions;
    private final ManagedPersonProjects projects;

    public ManagedPersonProjectsController(
            BrowserSessionAccess sessions, ManagedPersonProjects projects) {
        this.sessions = sessions;
        this.projects = projects;
    }

    @GetMapping("/api/v1/admin/people/{selector}/projects")
    public ResponseEntity<ApiResponse<AdminHistoryPage<ManagedPersonProjects.Participation>>>
            projects(
                    @PathVariable String selector,
                    @RequestParam(required = false) Integer limit,
                    @RequestParam(required = false) String cursor,
                    HttpServletRequest request,
                    Authentication auth) {
        AdminHistoryRequest.only(request, "limit", "cursor");
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.versioned(
                                projects.list(
                                        sessions.actor(request, auth), selector, limit, cursor)));
    }
}
