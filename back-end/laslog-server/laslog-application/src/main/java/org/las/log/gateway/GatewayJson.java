package org.las.log.gateway;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.springframework.http.MediaType;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Shared bounded JSON decoding; the receiving protocol defines its own exact fields. */
public final class GatewayJson {
    private static final JsonMapper JSON =
            JsonMapper.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();

    private GatewayJson() {}

    public static JsonNode read(HttpServletRequest request) {
        try {
            if (request.getContentType() == null
                    || !MediaType.APPLICATION_JSON.isCompatibleWith(
                            MediaType.parseMediaType(request.getContentType())))
                throw new ApiException(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
            byte[] bytes = request.getInputStream().readNBytes(32769);
            if (bytes.length > 32768) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            String text =
                    StandardCharsets.UTF_8
                            .newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(bytes))
                            .toString();
            var body = JSON.readTree(text);
            if (body == null || !body.isObject())
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            return body;
        } catch (ApiException denied) {
            throw denied;
        } catch (Exception invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }
}
