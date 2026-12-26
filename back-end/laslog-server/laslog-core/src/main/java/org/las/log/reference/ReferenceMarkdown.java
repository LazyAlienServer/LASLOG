package org.las.log.reference;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Block;
import org.commonmark.node.CustomBlock;
import org.commonmark.node.CustomNode;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Paragraph;
import org.commonmark.node.Text;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.commonmark.parser.beta.InlineContentParser;
import org.commonmark.parser.beta.InlineContentParserFactory;
import org.commonmark.parser.beta.ParsedInline;
import org.commonmark.parser.block.AbstractBlockParser;
import org.commonmark.parser.block.AbstractBlockParserFactory;
import org.commonmark.parser.block.BlockContinue;
import org.commonmark.parser.block.BlockStart;
import org.commonmark.parser.block.MatchedBlockParser;
import org.commonmark.parser.block.ParserState;

/** Source occurrences are extracted before Markdown escape sequences lose their meaning. */
public final class ReferenceMarkdown {
    private static final Parser PARSER = parser().build();
    private static final Pattern FOOTNOTE =
            Pattern.compile("\\[\\^[a-z0-9_-]{1,32}\\]:(?:[ \\t]+.*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTAINER =
            Pattern.compile(":::(note|tip|warning|important|details)(?:[ \\t]+.{1,100})?[ \\t]*");
    private static final String UUID_SHAPE = "[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}";
    private static final String KINDS =
            Arrays.stream(ReferenceKey.Kind.values())
                    .map(ReferenceKey.Kind::directive)
                    .collect(Collectors.joining("|"));
    private static final Pattern DIRECTIVE =
            Pattern.compile(
                    "(:{1,2})("
                            + KINDS
                            + ")\\[((?:[^\\[\\]\\\\<>`\\p{Cc}\\p{Cs}\\u2028\\u2029]"
                            + "|\\\\[\\[\\]\\\\]){0,120})\\]\\{id=\"("
                            + UUID_SHAPE
                            + ")\""
                            + "(?:[ \\t]+size=\"(compact|full)\")?\\}");

    public record Occurrence(ReferenceKey key, int start, int end, boolean implicitLabel) {}

    private ReferenceMarkdown() {}

    public static List<Occurrence> occurrences(String source) {
        if (source == null || source.indexOf(':') < 0) return List.of();
        var result = new ArrayList<Occurrence>();
        var parser =
                source.contains("$$") || source.contains(":::") || source.contains("[^")
                        ? parser().customBlockParserFactory(new DisplayBlocks(source)).build()
                        : PARSER;
        parser.parse(source)
                .accept(
                        new AbstractVisitor() {
                            private final java.util.regex.Matcher matcher =
                                    DIRECTIVE.matcher(source);
                            private int consumed;

                            @Override
                            public void visit(Text text) {
                                for (var span : text.getSourceSpans()) {
                                    int from = span.getInputIndex(), end = from + span.getLength();
                                    for (int start = Math.max(from, consumed);
                                            start < end;
                                            start++) {
                                        if (source.charAt(start) == ':'
                                                && (start == 0 || source.charAt(start - 1) != ':')
                                                && !escaped(source, start)
                                                && matcher.region(start, source.length())
                                                        .lookingAt()) {
                                            int stop = matcher.end();
                                            boolean card = matcher.group(1).length() == 2;
                                            if (card
                                                    ? standalone(source, text, start, stop)
                                                    : matcher.group(5) == null) {
                                                var kind =
                                                        ReferenceKey.Kind.valueOf(
                                                                matcher.group(2)
                                                                        .toUpperCase(Locale.ROOT));
                                                result.add(
                                                        new Occurrence(
                                                                new ReferenceKey(
                                                                        kind,
                                                                        UUID.fromString(
                                                                                matcher.group(4))),
                                                                start,
                                                                stop,
                                                                labelBlank(
                                                                        source,
                                                                        matcher.start(3),
                                                                        matcher.end(3))));
                                                consumed = stop;
                                                start = stop - 1;
                                            }
                                        }
                                    }
                                }
                            }

                            @Override
                            public void visit(Link link) {
                                /* A link cannot contain another actionable reference. */
                            }

                            @Override
                            public void visit(Image image) {
                                /* Alt text is not a resource relationship. */
                            }
                        });
        return result;
    }

    private static Parser.Builder parser() {
        return Parser.builder()
                .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
                .customInlineContentParserFactory(new InlineMath());
    }

    private static final class InlineMath implements InlineContentParserFactory {
        @Override
        public Set<Character> getTriggerCharacters() {
            return Set.of('$');
        }

        @Override
        public InlineContentParser create() {
            return state -> {
                var scanner = state.scanner();
                if (scanner.peekPreviousCodePoint() == '$') return ParsedInline.none();
                scanner.next();
                if (!scanner.hasNext()
                        || scanner.peek() == '$'
                        || whitespace(scanner.peekCodePoint())) return ParsedInline.none();
                int previous = ' ';
                for (int length = 1;
                        length <= 1000 && scanner.hasNext() && scanner.peek() != '\n';
                        length++) {
                    int current = scanner.peekCodePoint();
                    scanner.next();
                    if (current == '$') {
                        int after = scanner.peekCodePoint();
                        if (!whitespace(previous) && after != '$' && (after < '0' || after > '9')) {
                            return ParsedInline.of(new OpaqueInline(), scanner.position());
                        }
                        break;
                    }
                    if (current == '\\' && scanner.hasNext() && scanner.peek() != '\n') {
                        current = scanner.peekCodePoint();
                        scanner.next();
                        length++;
                    }
                    previous = current;
                }
                return ParsedInline.none();
            };
        }
    }

    private static boolean labelBlank(String source, int from, int end) {
        for (int i = from; i < end; ) {
            int value = source.codePointAt(i);
            if (!whitespace(value) && value != 0xfeff) return false;
            i += Character.charCount(value);
        }
        return true;
    }

    private static boolean whitespace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }

    private static final class OpaqueInline extends CustomNode {}

    private static final class DisplayBlock extends CustomBlock {
        private final int close;

        DisplayBlock(int close) {
            this.close = close;
        }
    }

    /** Reader extensions that change whether a source span is ordinary prose. */
    private static final class DisplayBlocks extends AbstractBlockParserFactory {
        private final String source;

        DisplayBlocks(String source) {
            this.source = source;
        }

        @Override
        public BlockStart tryStart(ParserState state, MatchedBlockParser matched) {
            if (state.getIndent() >= 4 || state.getLine().getSourceSpan() == null)
                return BlockStart.none();
            var content = state.getLine().getContent();
            int start = state.getNextNonSpaceIndex();
            String first = content.subSequence(start, content.length()).toString();
            if (first.startsWith("[^") && FOOTNOTE.matcher(first).matches()) {
                return BlockStart.of(new OpaqueNote()).atIndex(content.length());
            }
            boolean math = first.stripTrailing().equals("$$");
            if (!math && (!first.startsWith(":::") || !CONTAINER.matcher(first).matches()))
                return BlockStart.none();
            int line = state.getLine().getSourceSpan().getInputIndex();
            int closer = closer(line, content, state.getIndex(), math ? "$$" : ":::");
            if (closer < 0) return BlockStart.none();
            return BlockStart.of(new Display(!math, closer)).atIndex(content.length());
        }

        private int closer(int line, CharSequence opening, int prefixLength, String marker) {
            for (int count = 0; count < 128; count++) {
                int newline = source.indexOf('\n', line);
                if (newline < 0) return -1;
                line = newline + 1;
                int end = source.indexOf('\n', line);
                if (end < 0) end = source.length();
                if (source.substring(line, end).isBlank()) continue;
                if (end - line < prefixLength || !sameContainer(opening, prefixLength, line))
                    return -1;
                int start = line + prefixLength;
                while (start < end
                        && start - line - prefixLength < 3
                        && source.charAt(start) == ' ') start++;
                if (source.startsWith(marker, start)
                        && source.substring(start + marker.length(), end).isBlank()) return line;
            }
            return -1;
        }

        private boolean sameContainer(CharSequence opening, int prefixLength, int line) {
            for (int i = 0; i < prefixLength; i++) {
                char current = source.charAt(line + i);
                if (opening.charAt(i) == '>' ? current != '>' : current != ' ' && current != '\t')
                    return false;
            }
            return true;
        }
    }

    private static final class OpaqueNote extends AbstractBlockParser {
        private final CustomBlock block = new DisplayBlock(-1);

        @Override
        public Block getBlock() {
            return block;
        }

        @Override
        public BlockContinue tryContinue(ParserState state) {
            return state.isBlank() || state.getIndent() >= 4
                    ? BlockContinue.atIndex(state.getLine().getContent().length())
                    : BlockContinue.none();
        }
    }

    private static final class Display extends AbstractBlockParser {
        private final DisplayBlock block;
        private final boolean container;
        private final int close;

        Display(boolean container, int close) {
            this.container = container;
            this.close = close;
            this.block = new DisplayBlock(close);
        }

        @Override
        public Block getBlock() {
            return block;
        }

        @Override
        public boolean isContainer() {
            return container;
        }

        @Override
        public boolean canContain(Block child) {
            return container;
        }

        @Override
        public BlockContinue tryContinue(ParserState state) {
            if (close < 0) return BlockContinue.none();
            var span = state.getLine().getSourceSpan();
            if (span == null || span.getInputIndex() > close) return BlockContinue.none();
            if (span.getInputIndex() == close) return BlockContinue.finished();
            return BlockContinue.atIndex(state.getIndex());
        }
    }

    private static boolean escaped(String source, int position) {
        int start = position;
        while (start > 0 && source.charAt(start - 1) == '\\') start--;
        return ((position - start) & 1) != 0;
    }

    private static boolean standalone(String source, Text text, int start, int end) {
        if (!(text.getParent() instanceof Paragraph paragraph)) return false;
        var spans = paragraph.getSourceSpans();
        // CommonMark includes the custom container closer's span when finishing its final
        // paragraph.
        if (spans.size() != 1
                && !(spans.size() == 2
                        && paragraph.getParent() instanceof DisplayBlock block
                        && spans.get(1).getInputIndex() - spans.get(1).getColumnIndex()
                                == block.close)) return false;
        var span = spans.getFirst();
        int from = span.getInputIndex();
        int limit = from + span.getLength();
        return from <= start
                && end <= limit
                && source.substring(from, start).isBlank()
                && source.substring(end, limit).isBlank();
    }

    public static String stripForSummary(String source) {
        return stripForSummary(source, occurrences(source));
    }

    static String stripForSummary(String source, List<Occurrence> occurrences) {
        return replace(source, occurrences, ignored -> false, " ");
    }

    static String redact(
            String source, List<Occurrence> occurrences, Predicate<ReferenceKey> readable) {
        return replace(source, occurrences, readable, "资源不可用");
    }

    private static String replace(
            String source,
            List<Occurrence> occurrences,
            Predicate<ReferenceKey> readable,
            String replacement) {
        StringBuilder output = null;
        int start = 0;
        for (var occurrence : occurrences) {
            if (readable.test(occurrence.key())) continue;
            if (output == null) output = new StringBuilder(source.length());
            output.append(source, start, occurrence.start()).append(replacement);
            start = occurrence.end();
        }
        return output == null ? source : output.append(source, start, source.length()).toString();
    }
}
