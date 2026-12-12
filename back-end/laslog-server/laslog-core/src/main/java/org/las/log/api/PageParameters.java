package org.las.log.api;

/** Parameter boundary only. Each domain still needs an authenticated cursor and query binding. */
public record PageParameters(int limit, String cursor) {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAXIMUM_LIMIT = 100;

    public PageParameters {
        if (limit < 1 || limit > MAXIMUM_LIMIT || (cursor != null && (cursor.isBlank() || cursor.length() > 2048))) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
    }

    public static PageParameters of(Integer limit, String cursor) {
        return new PageParameters(limit == null ? DEFAULT_LIMIT : limit, cursor);
    }
}
