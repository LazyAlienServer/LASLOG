package org.las.log.api.text;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

class SearchTermsTest {
    @Test
    void usesLiteralTokensAcrossWhitespaceAndCapsByCodePoint() {
        var query = SearchTerms.require("　LAS   车站　50%_  las   ");
        assertEquals("las 车站 50%_ las", query.getPhrase());
        assertEquals(List.of("las", "车站", "50%_"), query.getTokens());
        assertEquals("🚉".repeat(120), SearchTerms.require("🚉".repeat(120)).getPhrase());
        for (String rejected : List.of("　 ", "\u0000term", "term\rhidden", "🚉".repeat(121))) {
            var error = assertThrows(ApiException.class, () -> SearchTerms.require(rejected));
            assertEquals(ApiErrorCode.INVALID_REQUEST, error.code());
        }
    }

    @Test
    void snippetIsBoundedAndContainsTheLiteralVisibleMatch() {
        var query = SearchTerms.require("LAS_50%");
        var summary = "🚉".repeat(150) + " las_50% matching\nprose " + " 后".repeat(110);
        var excerpt = query.snippet(summary);
        assertTrue(excerpt.startsWith("…"));
        assertTrue(excerpt.endsWith("…"));
        assertTrue(excerpt.contains("las_50% matching prose"));
        assertEquals(122, excerpt.codePointCount(0, excerpt.length()));
        assertFalse(query.toString().contains("las_50%"));
    }
}
