package org.las.log.gateway.admission;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.GatewayAuthentication;
import org.las.log.gateway.GatewayEndpointService;
import org.las.log.gateway.login.GatewayLoginController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(prefix = "laslog.gateway.admission", name = "enabled", havingValue = "true")
public final class GatewayAdmissionController {
    private final GatewayAdmissionService service;

    public GatewayAdmissionController(GatewayAdmissionService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/gateway/connections/{id}/admissions")
    public ResponseEntity<?> evaluate(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        if (!(auth instanceof GatewayAuthentication gateway))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        JsonNode body = GatewayLoginController.readBody(request);
        boolean endpoint = body != null && body.has("targetServerName");
        if (body == null
                || !body.isObject()
                || !body.has("transferId")
                || !body.has("transferSequence")
                || (endpoint
                        ? (body.size() != 4 || !body.has("endpointRevision"))
                        : (body.size() != 3 || !body.has("targetServerId")))) invalid();
        UUID transfer = uuid(body.get("transferId"));
        if (!transfer.toString().equals(request.getHeader("Idempotency-Key"))
                || Collections.list(request.getHeaders("Idempotency-Key")).size() != 1) invalid();
        var sequence = body.get("transferSequence");
        if (!sequence.isIntegralNumber() || !sequence.canConvertToLong()) invalid();
        GatewayAdmissionService.Request input;
        if (endpoint) {
            var name = body.get("targetServerName");
            var revision = body.get("endpointRevision");
            if (!name.isString()
                    || !GatewayEndpointService.validName(name.stringValue())
                    || !revision.isString()
                    || !revision.stringValue().matches("0|[1-9][0-9]{0,18}")) invalid();
            long version;
            try {
                version = Long.parseLong(revision.stringValue());
            } catch (NumberFormatException invalid) {
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            }
            input =
                    new GatewayAdmissionService.Request(
                            transfer, sequence.longValue(), null, name.stringValue(), version);
        } else
            input =
                    new GatewayAdmissionService.Request(
                            transfer, sequence.longValue(), uuid(body.get("targetServerId")));
        var value = service.evaluate(gateway.getPrincipal(), uuid(id), input);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }

    private static UUID uuid(JsonNode value) {
        if (!value.isString()) invalid();
        return uuid(value.stringValue());
    }

    private static UUID uuid(String value) {
        if (value == null
                || !value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
            invalid();
        return UUID.fromString(value);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
