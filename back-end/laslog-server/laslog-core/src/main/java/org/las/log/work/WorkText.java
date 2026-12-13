package org.las.log.work;

import org.las.log.api.*;
import org.las.log.server.ServerText;

/** Text validation only; opaque uploaded bytes never pass through these rules. */
public final class WorkText {
    private final WorkProperties.Text limits;

    public WorkText(WorkProperties properties) {
        limits = properties.text();
    }

    public String title(String value) {
        if (value != null && value.codePoints().anyMatch(cp -> cp == 0x2028 || cp == 0x2029))
            invalid();
        String title = ServerText.text(value, limits.titleMaxCodepoints(), true, false);
        if (blank(title)) invalid();
        return title;
    }

    public String summary(String value) {
        String summary = ServerText.text(value, limits.summaryMaxCodepoints(), false, true);
        return blank(summary) ? null : summary;
    }

    public String body(String value) {
        if (value == null) return null;
        unicode(value);
        String normalized = value.replace("\r\n", "\n").replace('\r', '\n');
        if (normalized.codePointCount(0, normalized.length()) > limits.bodyMaxCodepoints()
                || normalized
                        .codePoints()
                        .anyMatch(cp -> Character.isISOControl(cp) && cp != '\n' && cp != '\t'))
            invalid();
        return blank(normalized) ? null : normalized;
    }

    public String fileName(String value) {
        if (value == null) invalid();
        unicode(value);
        int length = value.codePointCount(0, value.length());
        if (length < 1
                || length > 255
                || value.equals(".")
                || value.equals("..")
                || value.endsWith(" ")
                || value.endsWith(".")
                || value.codePoints()
                        .anyMatch(
                                cp ->
                                        Character.isISOControl(cp)
                                                || cp == 0x2028
                                                || cp == 0x2029
                                                || "<>:\"/\\|?*".indexOf(cp) >= 0)) invalid();
        return value;
    }

    private static void unicode(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i))) invalid();
            } else if (Character.isLowSurrogate(c)) invalid();
        }
    }

    private static boolean blank(String value) {
        return value == null
                || value.codePoints()
                        .allMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
