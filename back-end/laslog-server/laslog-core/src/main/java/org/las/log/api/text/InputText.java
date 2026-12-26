package org.las.log.api.text;

import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

/** Canonical plain text for bounded business input. */
public final class InputText {
    public static String text(String value, int maximum, boolean required, boolean multiline) {
        if (value == null) {
            if (required) invalid();
            return null;
        }
        if (value.length() > maximum * 2 + 128) invalid();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(++i)))
                    invalid();
            } else if (Character.isLowSurrogate(c)) invalid();
        }
        if (multiline) value = value.replace("\r\n", "\n").replace('\r', '\n');
        if (value.codePoints()
                .anyMatch(cp -> Character.isISOControl(cp) && !(multiline && cp == '\n')))
            invalid();
        value = value.strip();
        if (value.codePointCount(0, value.length()) > maximum || (required && value.isEmpty()))
            invalid();
        return value.isEmpty() ? null : value;
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private InputText() {}
}
