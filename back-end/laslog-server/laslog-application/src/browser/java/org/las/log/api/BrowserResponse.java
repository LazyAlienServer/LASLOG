package org.las.log.api;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;

/** Common browser JSON envelopes. Binary and redirect responses are separate protocols. */
public final class BrowserResponse {
    private BrowserResponse() {}

    public static ResponseEntity<?> response(HttpServletRequest request, Object data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, data));
    }

    public static ResponseEntity<?> created(HttpServletRequest request, Object data) {
        return ResponseEntity.status(201)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, data));
    }

    public static ResponseEntity<?> versioned(Object data, String version) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(version)).etag())
                .body(ApiResponse.versioned(data));
    }

    public static ResponseEntity<ApiErrorResponse> error(
            HttpServletRequest request, ApiErrorCode code) {
        return ResponseEntity.status(code.status())
                .cacheControl(CacheControl.noStore())
                .body(ApiErrorResponse.of(RequestIdFilter.requestId(request), code));
    }
}
