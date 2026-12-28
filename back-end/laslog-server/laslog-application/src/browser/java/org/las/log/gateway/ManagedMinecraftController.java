package org.las.log.gateway;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.ApiResponse;
import org.las.log.gateway.binding.ManagedMinecraftHistory;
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
public final class ManagedMinecraftController {
    private final BrowserSessionAccess sessions;
    private final ManagedMinecraftHistory history;

    public ManagedMinecraftController(
            BrowserSessionAccess sessions, ManagedMinecraftHistory history) {
        this.sessions = sessions;
        this.history = history;
    }

    @GetMapping("/api/v1/admin/people/{selector}/games")
    public ResponseEntity<ApiResponse<AdminHistoryPage<ManagedMinecraftHistory.Account>>> accounts(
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
                                history.accounts(
                                        sessions.actor(request, auth), selector, limit, cursor)));
    }

    @GetMapping("/api/v1/admin/people/{selector}/connections")
    public ResponseEntity<ApiResponse<AdminHistoryPage<ManagedMinecraftHistory.Connection>>>
            connections(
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
                                history.connections(
                                        sessions.actor(request, auth), selector, limit, cursor)));
    }
}
