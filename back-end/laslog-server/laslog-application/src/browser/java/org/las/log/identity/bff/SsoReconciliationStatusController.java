package org.las.log.identity.bff;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.ApiResponse;
import org.las.log.identity.access.SsoReconciliationService;
import org.las.log.platform.governance.ReadSsoReconciliationStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Safe aggregate operations data, never a subject list or business permission claim. */
@RestController
@ConditionalOnProperty(prefix = "laslog.sso.reconciliation", name = "enabled", havingValue = "true")
public final class SsoReconciliationStatusController {
    private final ReadSsoReconciliationStatus query;
    private final BrowserSessionAccess browserSession;

    public SsoReconciliationStatusController(
            ReadSsoReconciliationStatus query, BrowserSessionAccess browserSession) {
        this.query = query;
        this.browserSession = browserSession;
    }

    @GetMapping("/api/v1/admin/sso-reconciliation/status")
    public ResponseEntity<ApiResponse<SsoReconciliationService.Status>> status(
            HttpServletRequest request, Authentication authentication) {
        var actor = browserSession.actor(request, authentication);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, query.read(actor)));
    }
}
