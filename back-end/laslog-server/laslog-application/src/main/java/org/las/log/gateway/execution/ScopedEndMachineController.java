package org.las.log.gateway.execution;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.*;
import org.las.log.gateway.human.ScopedEndService;
import org.las.log.gateway.login.GatewayLoginController;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.gateway.scoped-end",
        name = "enabled",
        havingValue = "true")
public final class ScopedEndMachineController {
    private final ScopedEndService service;

    public ScopedEndMachineController(ScopedEndService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/gateway/scoped-end-commands")
    ResponseEntity<?> poll(HttpServletRequest r, Authentication auth) {
        if (!r.getParameterMap().keySet().equals(Set.of("limit"))
                || r.getParameterValues("limit").length != 1) invalid();
        int limit;
        try {
            limit = Integer.parseInt(r.getParameter("limit"));
        } catch (NumberFormatException e) {
            invalid();
            return null;
        }
        return response(r, service.poll(machine(auth), limit));
    }

    @GetMapping("/api/v1/gateway/scoped-end-commands/{id}")
    ResponseEntity<?> status(@PathVariable String id, HttpServletRequest r, Authentication auth) {
        noQuery(r);
        return response(r, service.machineStatus(machine(auth), id(id)));
    }

    @PostMapping("/api/v1/gateway/scoped-end-commands/{id}/claim")
    ResponseEntity<?> claim(@PathVariable String id, HttpServletRequest r, Authentication auth) {
        noQuery(r);
        return response(
                r, service.claim(machine(auth), id(id), proof(GatewayLoginController.readBody(r))));
    }

    @PostMapping("/api/v1/gateway/scoped-end-commands/{id}/receipt")
    ResponseEntity<?> receipt(@PathVariable String id, HttpServletRequest r, Authentication auth) {
        noQuery(r);
        var b = GatewayLoginController.readBody(r);
        shape(b, "proof", "outcome");
        return response(
                r,
                service.acknowledge(
                        machine(auth),
                        id(id),
                        new ScopedEndService.Receipt(proof(b.get("proof")), text(b, "outcome"))));
    }

    private static ScopedEndService.Proof proof(JsonNode b) {
        shape(
                b,
                "connectionId",
                "nativeHandle",
                "serverId",
                "transferId",
                "transferSequence",
                "executionVersion");
        return new ScopedEndService.Proof(
                id(text(b, "connectionId")),
                id(text(b, "nativeHandle")),
                id(text(b, "serverId")),
                id(text(b, "transferId")),
                decimal(b, "transferSequence"),
                decimal(b, "executionVersion"));
    }

    private static String decimal(JsonNode b, String f) {
        String s = text(b, f);
        if (!s.matches("0|[1-9][0-9]{0,18}")) invalid();
        return s;
    }

    private static void shape(JsonNode b, String... f) {
        if (b == null
                || !b.isObject()
                || b.size() != f.length
                || Arrays.stream(f).anyMatch(k -> !b.has(k))) invalid();
    }

    private static String text(JsonNode b, String f) {
        if (!b.get(f).isString()) invalid();
        return b.get(f).stringValue();
    }

    private static UUID id(String s) {
        try {
            if (s == null
                    || !s.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
                throw new IllegalArgumentException();
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            invalid();
            return null;
        }
    }

    private static GatewayServiceIdentity.Proof machine(Authentication a) {
        if (!(a instanceof GatewayAuthentication g))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return g.getPrincipal();
    }

    private static ResponseEntity<?> response(HttpServletRequest r, Object data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(r, data));
    }

    private static void noQuery(HttpServletRequest r) {
        if (!r.getParameterMap().isEmpty()) invalid();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
