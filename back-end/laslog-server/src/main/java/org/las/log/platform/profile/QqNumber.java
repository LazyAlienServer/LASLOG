package org.las.log.platform.profile;

import java.util.regex.Pattern;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

/** A self-reported contact, not an identifier or proof of ownership. */
public final class QqNumber {
    private static final Pattern NUMBER = Pattern.compile("[1-9][0-9]{4,11}");

    public static String checked(String value) {
        if (value != null && (value.length() > 12 || !NUMBER.matcher(value).matches())) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
        return value;
    }

    private QqNumber() { }
}
