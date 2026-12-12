package org.las.log.gateway.activity;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;
import java.util.regex.Pattern;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorResponse;
import org.las.log.api.ApiException;
import org.las.log.api.ApiResponse;
import org.las.log.api.RequestIdFilter;
import org.las.log.gateway.GatewayAuthentication;
import org.las.log.gateway.GatewayServiceIdentity.Proof;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/v1/gateway/activity")
@ConditionalOnProperty(name = {ActivitySettings.ENABLED, ActivitySettings.GATEWAY, ActivitySettings.LOGIN,
        ActivitySettings.ADMISSION, ActivitySettings.BINDING}, havingValue = "true")
final class ActivityController {
    private static final int MAX_BYTES = 128 * 1024;
    private static final int MAX_CONNECTIONS = 512;
    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern DECIMAL = Pattern.compile("[1-9][0-9]{0,18}");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private final ActivityWriter writer;

    ActivityController(ActivityWriter writer) { this.writer = writer; }

    @PostMapping("/session")
    ResponseEntity<?> acquire(HttpServletRequest request, Authentication auth) {
        var proof = proof(auth);
        requireShape(body(request));
        return ok(request, writer.acquire(proof));
    }

    @PostMapping("/heartbeat")
    ResponseEntity<?> heartbeat(HttpServletRequest request, Authentication auth) {
        var proof = proof(auth);
        var body = body(request);
        requireShape(body, "generation", "sequence", "freshnessToken", "active");
        var active = body.get("active");
        if (!active.isArray()) throw invalid();
        if (active.size() > MAX_CONNECTIONS) throw new Oversize();
        var arrivals = new ArrayList<ActivityWriter.Arrival>(active.size());
        var connections = new HashSet<UUID>();
        for (var row : active) {
            requireShape(row, "connectionId", "serverId", "transferId", "arrivalSequence");
            var connection = uuid(row.get("connectionId"));
            if (!connections.add(connection)) throw invalid();
            arrivals.add(new ActivityWriter.Arrival(connection, uuid(row.get("serverId")),
                    uuid(row.get("transferId")), sequence(row.get("arrivalSequence"))));
        }
        return ok(request, writer.heartbeat(proof, uuid(body.get("generation")), sequence(body.get("sequence")),
                uuid(body.get("freshnessToken")), arrivals));
    }

    @ExceptionHandler(Oversize.class)
    ResponseEntity<ApiErrorResponse> oversize(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).cacheControl(CacheControl.noStore())
                .body(ApiErrorResponse.of(RequestIdFilter.requestId(request), ApiErrorCode.INVALID_REQUEST));
    }

    private static JsonNode body(HttpServletRequest request) {
        try {
            if (request.getContentType() == null || !MediaType.APPLICATION_JSON.isCompatibleWith(
                    MediaType.parseMediaType(request.getContentType()))) {
                throw new ApiException(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
            }
            if (request.getContentLengthLong() > MAX_BYTES) throw new Oversize();
            var bytes = request.getInputStream().readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new Oversize();
            var text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes));
            return JSON.readTree(text.toString());
        } catch (ApiException | Oversize rejected) {
            throw rejected;
        } catch (Exception malformed) {
            throw invalid();
        }
    }

    private static void requireShape(JsonNode body, String... names) {
        if (body == null || !body.isObject() || body.size() != names.length) throw invalid();
        for (var name : names) if (!body.has(name)) throw invalid();
    }

    private static String text(JsonNode value) {
        if (!value.isString()) throw invalid();
        return value.stringValue();
    }

    private static UUID uuid(JsonNode value) {
        var text = text(value);
        if (!UUID_TEXT.matcher(text).matches()) throw invalid();
        return UUID.fromString(text);
    }

    private static long sequence(JsonNode value) {
        var text = text(value);
        if (!DECIMAL.matcher(text).matches()) throw invalid();
        try { return Long.parseLong(text); }
        catch (NumberFormatException overflow) { throw invalid(); }
    }

    private static Proof proof(Authentication auth) {
        if (!(auth instanceof GatewayAuthentication gateway)) throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return gateway.getPrincipal();
    }

    private static ResponseEntity<?> ok(HttpServletRequest request, Object value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request, value));
    }

    private static ApiException invalid() { return new ApiException(ApiErrorCode.INVALID_REQUEST); }
    private static final class Oversize extends RuntimeException { }
}
