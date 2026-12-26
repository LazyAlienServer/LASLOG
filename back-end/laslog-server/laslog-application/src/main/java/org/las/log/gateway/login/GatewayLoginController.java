package org.las.log.gateway.login;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ApiResponse;
import org.las.log.gateway.GatewayAuthentication;
import org.las.log.gateway.GatewayServiceIdentity;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(prefix = "laslog.gateway.login", name = "enabled", havingValue = "true")
public final class GatewayLoginController {
    private final GatewayLoginService service;
    private final GatewayNativeTermination termination;

    public GatewayLoginController(
            GatewayLoginService service, GatewayNativeTermination termination) {
        this.service = service;
        this.termination = termination;
    }

    @GetMapping("/api/v1/gateway/native-connections/{handle}/closure")
    public ResponseEntity<?> closure(
            @PathVariable String handle, HttpServletRequest request, Authentication auth) {
        var gatewayProof = proof(auth);
        UUID nativeHandle = GatewayLoginRequestParser.uuid(handle);
        return response(request, 200, termination.physicalClosure(gatewayProof, nativeHandle));
    }

    @PostMapping("/api/v1/gateway/login-attempts")
    public ResponseEntity<?> attempt(HttpServletRequest request, Authentication auth) {
        var command = GatewayLoginRequestParser.attempt(request);
        var gatewayProof = proof(auth);
        return response(request, 201, service.decide(gatewayProof, command));
    }

    @PostMapping("/api/v1/gateway/login-attempts/{id}/outcome")
    public ResponseEntity<?> outcome(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        var body = GatewayLoginRequestParser.body(request, "operationId", "identity");
        var gatewayProof = proof(auth);
        UUID attemptId = GatewayLoginRequestParser.uuid(id);
        var command = GatewayLoginRequestParser.outcome(body, request);
        return response(request, 200, service.outcome(gatewayProof, attemptId, command));
    }

    @PostMapping("/api/v1/gateway/connections")
    public ResponseEntity<?> register(HttpServletRequest request, Authentication auth) {
        var command = GatewayLoginRequestParser.registration(request);
        var gatewayProof = proof(auth);
        var registered = service.register(gatewayProof, command);
        return ResponseEntity.created(
                        java.net.URI.create(
                                "/api/v1/gateway/connections/" + registered.connectionId()))
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, registered));
    }

    @GetMapping("/api/v1/gateway/connections/{id}")
    public ResponseEntity<?> read(
            @PathVariable String id,
            @RequestHeader("X-Operation-Id") String operation,
            HttpServletRequest request,
            Authentication auth) {
        var gatewayProof = proof(auth);
        UUID connectionId = GatewayLoginRequestParser.uuid(id);
        UUID operationId = GatewayLoginRequestParser.uuid(operation);
        return response(request, 200, service.read(gatewayProof, connectionId, operationId));
    }

    @PostMapping("/api/v1/gateway/connections/{id}/end")
    public ResponseEntity<?> end(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        var body = GatewayLoginRequestParser.body(request, "operationId", "nativeHandle", "reason");
        var gatewayProof = proof(auth);
        UUID connectionId = GatewayLoginRequestParser.uuid(id);
        var command = GatewayLoginRequestParser.end(body, request);
        return response(
                request, 200, termination.endConnection(gatewayProof, connectionId, command));
    }

    @PostMapping("/api/v1/gateway/native-connections/{handle}/end")
    public ResponseEntity<?> nativeEnd(
            @PathVariable String handle, HttpServletRequest request, Authentication auth) {
        var body =
                GatewayLoginRequestParser.body(
                        request,
                        "operationId",
                        "reason",
                        "sequence",
                        "kind",
                        "outcome",
                        "closeCause");
        Long sequence = GatewayLoginRequestParser.nativeSequence(body);
        var gatewayProof = proof(auth);
        UUID nativeHandle = GatewayLoginRequestParser.uuid(handle);
        var command = GatewayLoginRequestParser.nativeEnd(body, request, sequence);
        return response(request, 200, termination.endNative(gatewayProof, nativeHandle, command));
    }

    private static GatewayServiceIdentity.Proof proof(Authentication auth) {
        if (!(auth instanceof GatewayAuthentication gateway))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return gateway.getPrincipal();
    }

    private static ResponseEntity<?> response(HttpServletRequest request, int status, Object body) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, body));
    }
}
