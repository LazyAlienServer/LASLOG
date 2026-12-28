package org.las.log.work;

import java.util.LinkedHashMap;
import java.util.List;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

final class WorkTags {
    record Tag(String key, String label) {}

    private WorkTags() {}

    static List<Tag> normalize(List<String> raw) {
        if (raw.size() > 5) invalid();
        var tags = new LinkedHashMap<String, Tag>();
        for (String value : raw) {
            String label = normalizeSpace(value, 32);
            if (label.isEmpty()) invalid();
            String key = key(label);
            tags.putIfAbsent(key, new Tag(key, label));
        }
        return List.copyOf(tags.values());
    }

    static String key(String label) {
        var key = new StringBuilder(label.length());
        label.codePoints()
                .forEach(
                        ch -> {
                            int c = ch;
                            if (c >= 'Ａ' && c <= 'Ｚ'
                                    || c >= 'ａ' && c <= 'ｚ'
                                    || c >= '０' && c <= '９') c -= 0xfee0;
                            if (c >= 'A' && c <= 'Z') c += 'a' - 'A';
                            key.appendCodePoint(c);
                        });
        return key.toString();
    }

    static String normalizeSpace(String raw, int max) {
        if (raw == null) return "";
        if (raw.length() > 512) invalid();
        var result = new StringBuilder();
        boolean gap = false;
        for (int offset = 0; offset < raw.length(); ) {
            int c = raw.codePointAt(offset);
            offset += Character.charCount(c);
            if (c == '\n'
                    || c == '\r'
                    || Character.isISOControl(c) && c != '\t'
                    || c >= 0xd800 && c <= 0xdfff
                    || c == 0x2028
                    || c == 0x2029) invalid();
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                gap = true;
            } else {
                if (gap && !result.isEmpty()) result.append(' ');
                result.appendCodePoint(c);
                gap = false;
            }
        }
        if (result.codePointCount(0, result.length()) > max) invalid();
        return result.toString();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
    }
}
