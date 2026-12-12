package org.las.log.authorization;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

/** Search parameters for an already authorized and resource-scoped candidate query. */
public record CandidateSearch(String prefix, boolean handleOnly, String filter) {
    public static CandidateSearch of(String text) {
        if (text == null || text.isEmpty()) return new CandidateSearch(null, false, "");
        if (text.codePointCount(0, text.length()) > 64 || text.codePoints().anyMatch(Character::isISOControl)) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
        String query = text.strip().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) return new CandidateSearch(null, false, "");
        boolean handleOnly = query.startsWith("@");
        String literal = handleOnly ? query.substring(1) : query;
        String prefix = literal.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return new CandidateSearch(prefix, handleOnly, digest(query));
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
