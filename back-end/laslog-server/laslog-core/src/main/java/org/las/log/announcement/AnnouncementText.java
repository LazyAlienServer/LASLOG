package org.las.log.announcement;

import java.net.URI;
import org.commonmark.node.*;
import org.commonmark.parser.Parser;
import org.las.log.api.*;

/** Validate parsed Markdown nodes: examples inside code or escaped text are never HTML nodes. */
public final class AnnouncementText {
    private final Parser parser = Parser.builder().build();

    public String title(String value) {
        plain(value);
        if (value.isBlank() || value.codePoints().anyMatch(cp -> cp == '\n' || cp == '\r'))
            invalid();
        return value;
    }

    public String body(String value) {
        plain(value);
        String normalized = value.replace("\r\n", "\n").replace('\r', '\n');
        var tree = parser.parse(normalized);
        tree.accept(
                new AbstractVisitor() {
                    @Override
                    public void visit(HtmlBlock n) {
                        invalid();
                    }

                    @Override
                    public void visit(HtmlInline n) {
                        invalid();
                    }

                    @Override
                    public void visit(Link n) {
                        link(n.getDestination());
                        visitChildren(n);
                    }

                    @Override
                    public void visit(Image n) {
                        invalid();
                    }
                });
        return normalized;
    }

    private static void link(String value) {
        try {
            URI uri = URI.create(value);
            if (uri.getScheme() == null
                    || !java.util.Set.of("https", "http", "mailto")
                            .contains(uri.getScheme().toLowerCase(java.util.Locale.ROOT)))
                invalid();
            if (uri.getScheme().equalsIgnoreCase("http")
                    || uri.getScheme().equalsIgnoreCase("https")) {
                if (uri.getHost() == null || uri.getRawUserInfo() != null) invalid();
            }
        } catch (IllegalArgumentException malformed) {
            invalid();
        }
    }

    public static void plain(String value) {
        if (value == null) invalid();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i >= value.length() || !Character.isLowSurrogate(value.charAt(i))) invalid();
            } else if (Character.isLowSurrogate(c)
                    || Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t') invalid();
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
