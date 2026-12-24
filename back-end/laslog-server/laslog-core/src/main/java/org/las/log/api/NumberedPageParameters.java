package org.las.log.api;

/** Parameters for numbered reads of non-sensitive, already-authorized lists. */
public record NumberedPageParameters(int page, int limit) {

    public NumberedPageParameters {
        if (page < 1 || limit < 1 || limit > PageParameters.MAXIMUM_LIMIT) {
            throw invalid();
        }
    }

    public static NumberedPageParameters parse(String page, String limit) {
        return new NumberedPageParameters(
                positiveInteger(page, 1), positiveInteger(limit, PageParameters.DEFAULT_LIMIT));
    }

    public long offset() {
        return (page - 1L) * limit;
    }

    private static int positiveInteger(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        if (value.isEmpty() || value.length() > 10 || value.charAt(0) == '0') {
            throw invalid();
        }
        int result = 0;
        for (int i = 0; i < value.length(); i++) {
            int digit = value.charAt(i) - '0';
            if (digit < 0 || digit > 9 || result > (Integer.MAX_VALUE - digit) / 10) {
                throw invalid();
            }
            result = 10 * result + digit;
        }
        return result;
    }

    private static ApiException invalid() {
        return new ApiException(ApiErrorCode.VALIDATION_FAILED);
    }
}
