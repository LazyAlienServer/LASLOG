package org.las.log.api.text;

import org.commonmark.node.*;
import org.commonmark.parser.Parser;

/** Plain display text from prose only. Never resolves resources or renders markup. */
public final class MarkdownSummary {
    private static final int LIMIT = 240;
    private static final Parser PARSER = Parser.builder().build();

    private MarkdownSummary() {}

    public static String extract(String markdown) {
        if (markdown == null || markdown.isBlank()) return null;
        var prose = new Prose();
        PARSER.parse(markdown).accept(prose);
        return prose.text.isEmpty() ? null : prose.text.toString();
    }

    private static final class Prose extends AbstractVisitor {
        private final StringBuilder text = new StringBuilder();
        private boolean space;
        private int size;

        @Override
        public void visit(Paragraph node) {
            space = true;
            visitChildren(node);
            space = true;
        }

        @Override
        public void visit(Heading node) {
            space = true;
            visitChildren(node);
            space = true;
        }

        @Override
        public void visit(Text node) {
            String literal = node.getLiteral();
            for (int i = 0; i < literal.length() && size < LIMIT; ) {
                int ch = literal.codePointAt(i);
                i += Character.charCount(ch);
                if (Character.isWhitespace(ch) || Character.isSpaceChar(ch)) {
                    space = true;
                    continue;
                }
                if (Character.isISOControl(ch)) continue;
                if (space && size != 0) {
                    if (size == LIMIT - 1) return;
                    text.append(' ');
                    size++;
                }
                space = false;
                text.appendCodePoint(ch);
                size++;
            }
        }

        @Override
        public void visit(SoftLineBreak node) {
            space = true;
        }

        @Override
        public void visit(HardLineBreak node) {
            space = true;
        }

        @Override
        public void visit(Image node) {
            space = true;
        }

        @Override
        public void visit(Code node) {
            space = true;
        }

        @Override
        public void visit(Link node) {
            String destination = node.getDestination();
            if (!destination.startsWith("/") && !destination.startsWith("#")) visitChildren(node);
            else space = true;
        }
    }
}
