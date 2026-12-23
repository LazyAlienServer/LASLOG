package org.las.log.gateway;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.las.log.api.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(prefix = "laslog.gateway", name = "enabled", havingValue = "true")
public final class GatewayEndpointController {
    private final GatewayEndpointService endpoints;

    public GatewayEndpointController(GatewayEndpointService endpoints) {
        this.endpoints = endpoints;
    }

    @GetMapping("/api/v1/gateway/endpoints")
    public ResponseEntity<?> read(HttpServletRequest request, Authentication auth) {
        return response(request, endpoints.read(proof(auth)));
    }

    @PutMapping("/api/v1/gateway/endpoints")
    public ResponseEntity<?> sync(HttpServletRequest request, Authentication auth) {
        var body = GatewayJson.read(request);
        if (body == null
                || !body.isObject()
                || body.size() != 2
                || !body.has("expectedRevision")
                || !body.get("expectedRevision").isString()
                || !body.has("endpoints")
                || !body.get("endpoints").isArray()
                || body.get("endpoints").size() > 100) invalid();
        var rows = new ArrayList<GatewayEndpointService.Discovered>();
        for (var row : body.get("endpoints")) {
            if (!row.isObject()
                    || row.size() != 3
                    || !row.has("serverName")
                    || !row.get("serverName").isString()
                    || !row.has("address")
                    || !row.get("address").isString()
                    || !row.has("port")
                    || !row.get("port").isIntegralNumber()
                    || !row.get("port").canConvertToInt()) invalid();
            rows.add(
                    new GatewayEndpointService.Discovered(
                            row.get("serverName").stringValue(),
                            row.get("address").stringValue(),
                            row.get("port").intValue()));
        }
        return response(
                request,
                endpoints.synchronize(
                        proof(auth), body.get("expectedRevision").stringValue(), rows));
    }

    private static GatewayServiceIdentity.Proof proof(Authentication auth) {
        if (!(auth instanceof GatewayAuthentication gateway))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return gateway.getPrincipal();
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, body));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
