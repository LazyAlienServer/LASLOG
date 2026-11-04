package org.las.log.api;

/** Contains a known safe code, never an arbitrary database or remote-service exception message. */
public final class ApiException extends RuntimeException {

    private final ApiErrorCode code;

    public ApiException(ApiErrorCode code) {
        super(code.message());
        this.code = code;
    }

    public ApiErrorCode code() {
        return code;
    }
}
