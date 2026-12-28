package org.las.log.platform.governance;

import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserResponse.response;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@BrowserAuthorityErrors
@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class OperationsStatusController {
    private final BrowserSessionAccess browser;
    private final OperationsStatusRead operations;

    public OperationsStatusController(
            BrowserSessionAccess browser, OperationsStatusRead operations) {
        this.browser = browser;
        this.operations = operations;
    }

    @GetMapping("/api/v1/admin/operations/status")
    ResponseEntity<?> status(HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, operations.read(browser.actor(request, auth)));
    }
}
