package org.las.log.identity.bff;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Session-bound masked proof, fetched afresh before a browser command. No cookie token. */
@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.sso",
        name = "enabled",
        havingValue = "true")
public final class CsrfController {
    @GetMapping("/api/auth/csrf")
    public ResponseEntity<Proof> proof(CsrfToken token) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new Proof(token.getHeaderName(), token.getParameterName(), token.getToken()));
    }

    public record Proof(String headerName, String parameterName, String token) {}
}
