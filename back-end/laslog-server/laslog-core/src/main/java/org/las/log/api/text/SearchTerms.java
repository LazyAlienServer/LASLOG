package org.las.log.api.text;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

/** Bounded literal terms shared by the owner queries; never a serialized response. */
public final class SearchTerms {
    private static final int MAX_CHARACTERS = 120;
    private static final Pattern SPACE = Pattern.compile("[\\p{Z} ]+");
    private final String phrase;
    private final List<String> tokens;

    private SearchTerms(String phrase) {
        this.phrase = phrase;
        tokens = Arrays.stream(phrase.split(" ")).distinct().toList();
    }

    public static SearchTerms require(String input) {
        if (input == null
                || input.codePointCount(0, input.length()) > MAX_CHARACTERS
                || input.codePoints()
                        .anyMatch(
                                cp ->
                                        Character.isISOControl(cp)
                                                || Character.getType(cp) == Character.SURROGATE
                                                || cp == 0x2028
                                                || cp == 0x2029)) invalid();
        String phrase = SPACE.matcher(input).replaceAll(" ").strip().toLowerCase(Locale.ROOT);
        if (phrase.isEmpty()) invalid();
        return new SearchTerms(phrase);
    }

    public String getPhrase() {
        return phrase;
    }

    public List<String> getTokens() {
        return tokens;
    }

    public String snippet(String value) {
        if (value == null || value.isBlank()) return null;
        String line = value.replaceAll("[\\p{Z}\\s]+", " ").strip();
        int size = line.codePointCount(0, line.length());
        if (size <= 120) return line;
        int match = line.length();
        for (String token : tokens) {
            var found =
                    Pattern.compile(
                                    Pattern.quote(token),
                                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                            .matcher(line);
            if (found.find()) match = Math.min(match, found.start());
        }
        int start =
                match == line.length()
                        ? 0
                        : Math.min(size - 120, Math.max(0, line.codePointCount(0, match) - 24));
        return (start > 0 ? "…" : "")
                + line.substring(
                        line.offsetByCodePoints(0, start), line.offsetByCodePoints(0, start + 120))
                + (start + 120 < size ? "…" : "");
    }

    /** Preview owners always receive the requested visible bound, including the look-ahead. */
    public static void requireLimit(int limit) {
        if (limit < 1 || limit > 100) invalid();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    @Override
    public String toString() {
        return "SearchTerms[REDACTED]";
    }
}
