package org.las.log.platform.governance;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.work.WorkHttp;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class OperationsStatusController extends WorkHttp {
    private final OperationsStatusRead operations;

    public OperationsStatusController(
            BrowserSessionAccess browser, OperationsStatusRead operations) {
        super(browser);
        this.operations = operations;
    }

    @GetMapping("/api/v1/admin/operations/status")
    ResponseEntity<?> status(HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, operations.read(actor(request, auth)));
    }
}
