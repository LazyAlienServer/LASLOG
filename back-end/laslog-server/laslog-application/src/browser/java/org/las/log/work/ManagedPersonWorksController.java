package org.las.log.work;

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
public final class ManagedPersonWorksController {
    private final BrowserSessionAccess sessions;
    private final ManagedPersonWorks works;

    public ManagedPersonWorksController(BrowserSessionAccess sessions, ManagedPersonWorks works) {
        this.sessions = sessions;
        this.works = works;
    }

    @GetMapping("/api/v1/admin/people/{selector}/works")
    public ResponseEntity<ApiResponse<AdminHistoryPage<ManagedPersonWorks.Publication>>> works(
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
                                works.list(
                                        sessions.actor(request, auth), selector, limit, cursor)));
    }
}
