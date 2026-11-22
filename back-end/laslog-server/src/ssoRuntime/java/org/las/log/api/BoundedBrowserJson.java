package org.las.log.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Strict private command bodies: do not propagate decoder diagnostics containing input. */
public final class BoundedBrowserJson {
    private static final JsonMapper JSON = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    public static JsonNode read(HttpServletRequest request,int limit) {
        String contentType=request.getContentType();
        if(contentType==null || !contentType.matches("(?i)application/json(?:;\\s*charset=utf-8)?")) {
            throw new ApiException(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
        }
        if(request.getContentLengthLong()>limit)throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
        try {
            byte[] bytes=request.getInputStream().readNBytes(limit+1);
            if(bytes.length>limit)throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
            String text=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            return JSON.readTree(text);
        } catch(IOException | tools.jackson.core.JacksonException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private BoundedBrowserJson() { }
}
