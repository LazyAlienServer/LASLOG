package org.las.log.api.text;

import static org.las.log.api.ContentCommandChecks.invalid;

/** Validates a displayed attachment label, not a storage path. */
public final class ContentFileName {
    private ContentFileName() {}

    public static String require(String value) {
        if (value == null) invalid();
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
                                        (cp >= Character.MIN_SURROGATE
                                                        && cp <= Character.MAX_SURROGATE)
                                                || Character.isISOControl(cp)
                                                || cp == 0x2028
                                                || cp == 0x2029
                                                || "<>:\"/\\|?*".indexOf(cp) >= 0)) invalid();
        return value;
    }
}
