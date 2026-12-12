package org.las.log.api;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

public record ApiErrorResponse(String requestId, Error error) {

    public static ApiErrorResponse of(String requestId, ApiErrorCode code) {
        return of(requestId, code, List.of());
    }

    public static ApiErrorResponse of(String requestId, ApiErrorCode code, List<FieldError> fields) {
        return new ApiErrorResponse(requestId, new Error(code.publicCode(), code.message(), List.copyOf(fields)));
    }

    public record Error(String code, String message, @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldError> fields) {
    }

    public record FieldError(String field, String code, String message) {
    }
}
