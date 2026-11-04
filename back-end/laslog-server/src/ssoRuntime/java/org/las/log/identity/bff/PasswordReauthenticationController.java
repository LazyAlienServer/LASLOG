package org.las.log.identity.bff;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="laslog.bff", name="enabled", havingValue="true")
public final class PasswordReauthenticationController {
    private final PasswordReauthentication reauthentication;
    private final org.las.log.api.ApiErrorWriter errors;
    public PasswordReauthenticationController(PasswordReauthentication reauthentication, org.las.log.api.ApiErrorWriter errors) {
        this.reauthentication = reauthentication; this.errors = errors;
    }
    @PostMapping("/api/auth/reauthenticate")
    public ResponseEntity<Void> begin(HttpServletRequest request, Authentication authentication,
            @RequestParam(defaultValue="/workspace") String returnTo) {
        String[] targets = request.getParameterValues("returnTo");
        if ((targets != null && targets.length != 1) || !org.las.log.api.BrowserReturnPaths.PASSWORD.contains(returnTo)) {
            throw new org.las.log.api.ApiException(org.las.log.api.ApiErrorCode.INVALID_REQUEST);
        }
        reauthentication.begin(request, authentication, returnTo);
        return ResponseEntity.status(303).cacheControl(CacheControl.noStore())
                .location(java.net.URI.create("/oauth2/authorization/las-sso")).build();
    }
    @GetMapping("/api/auth/recent-password")
    public ResponseEntity<PasswordEvidenceCustody.Status> status(HttpServletRequest request, Authentication authentication) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reauthentication.status(request, authentication));
    }
    @org.springframework.web.bind.annotation.ExceptionHandler(SecurityStateException.class)
    public void unavailable(HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        errors.write(request, response, org.las.log.api.ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
    }
}
