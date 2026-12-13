package org.las.log.server;

import java.net.URI;
import org.las.log.api.*;

public final class ServerText {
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

    public static String url(String value) {
        String normalized = text(value, 2048, true, false);
        try {
            var uri = URI.create(normalized);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getUserInfo() != null
                    || !uri.equals(uri.normalize())
                    || normalized.codePoints().anyMatch(Character::isWhitespace)) invalid();
            String ascii = uri.toASCIIString();
            if (ascii.length() > 2048) invalid();
            return ascii;
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private ServerText() {}
}
