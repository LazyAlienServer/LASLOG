package org.las.log.platform.profile;

import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

/** Profile and people-directory text use the same bounded canonicalization. */
final class ProfileText {
    private ProfileText() {}

    static String normalize(String value, int maximum, boolean multiline) {
        if (value == null) return null;
        // Bound processing before trimming, while allowing boundary whitespace around a valid
        // bounded field.
        if (value.length() > 4096) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(++i)))
                    throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
            } else if (Character.isLowSurrogate(c))
                throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
        if (multiline) value = value.replace("\r\n", "\n").replace('\r', '\n');
        if (value.codePoints()
                .anyMatch(cp -> Character.isISOControl(cp) && !(multiline && cp == '\n')))
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        int first = 0, last = value.length();
        while (first < last) {
            int cp = value.codePointAt(first);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            first += Character.charCount(cp);
        }
        while (last > first) {
            int cp = value.codePointBefore(last);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            last -= Character.charCount(cp);
        }
        value = value.substring(first, last);
        if (value.codePointCount(0, value.length()) > maximum)
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value.isEmpty() ? null : value;
    }
}
