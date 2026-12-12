package org.las.log.api;

import jakarta.servlet.http.HttpServletRequest;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Explicit response type: protocol callbacks, redirects and streams are never auto-wrapped. */
public record ApiResponse<T>(@JsonInclude(JsonInclude.Include.NON_NULL) String requestId, T data) {

    public static <T> ApiResponse<T> of(HttpServletRequest request, T data) {
        return new ApiResponse<>(RequestIdFilter.requestId(request), data);
    }

    /** Strong ETags require stable representation bytes; trace correlation remains in the header. */
    public static <T> ApiResponse<T> versioned(T data) {
        return new ApiResponse<>(null, data);
    }
}
