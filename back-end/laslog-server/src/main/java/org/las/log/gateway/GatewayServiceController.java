package org.las.log.gateway;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(prefix="laslog.gateway",name="enabled",havingValue="true")
public final class GatewayServiceController {
    private final GatewayServiceIdentity identities;
    public GatewayServiceController(GatewayServiceIdentity identities) {this.identities=identities;}
    @GetMapping("/api/v1/gateway/service") public ResponseEntity<?> self(HttpServletRequest request,Authentication authentication) {
        if(!(authentication instanceof GatewayAuthentication gateway))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,identities.self(gateway.getPrincipal())));
    }
}
