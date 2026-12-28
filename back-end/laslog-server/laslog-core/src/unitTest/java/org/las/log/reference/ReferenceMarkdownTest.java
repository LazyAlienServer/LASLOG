package org.las.log.reference;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

final class ReferenceMarkdownTest {
    private static final String A = "00000000-0000-4000-8000-000000000001";
    private static final String B = "00000000-0000-4000-8000-000000000002";
    private static final String PRIVATE = ":work[Private title]{id=\"" + A + "\"}";
    private static final String CARD = "::user[]{id=\"" + B + "\" size=\"full\"}";

    @Test
    void excludesDeniedNamesAndIdsWhileRetainingPermittedReferencesVerbatim() {
        String source = "Before " + PRIVATE + " after.\n\n:::note Sources\n" + CARD + "\n:::\n";
        var occurrences = ReferenceMarkdown.occurrences(source);
        assertThat(occurrences)
                .extracting(ReferenceMarkdown.Occurrence::key)
                .containsExactly(
                        new ReferenceKey(ReferenceKey.Kind.WORK, UUID.fromString(A)),
                        new ReferenceKey(ReferenceKey.Kind.USER, UUID.fromString(B)));
        assertThat(
                        ReferenceMarkdown.redact(
                                source,
                                occurrences,
                                target -> target.id().equals(UUID.fromString(B))))
                .isEqualTo("Before 资源不可用 after.\n\n:::note Sources\n" + CARD + "\n:::\n");
        assertThat(ReferenceMarkdown.stripForSummary(source))
                .doesNotContain(A, B, "Private title", ":work", "::user")
                .contains("Before   after.");
    }

    @Test
    void treatsMarkdownExamplesAndInvalidCardsAsLiteralRatherThanRelationships() {
        var examples =
                new String[] {
                    "\\" + PRIVATE,
                    "`" + PRIVATE + "`",
                    "```markdown\n" + PRIVATE + "\n" + CARD + "\n```",
                    "    " + PRIVATE,
                    "[" + PRIVATE + "](https://example.invalid)",
                    "![" + PRIVATE + "](https://example.invalid/sample.png)",
                    "$" + PRIVATE + "$",
                    "> $$\n> " + PRIVATE + "\n> $$",
                    "[^literal]: " + PRIVATE,
                    "A card is not inline: " + CARD,
                    CARD.replace("full", "display:none"),
                    PRIVATE.replace(":work", ":unknown")
                };
        for (var source : examples) {
            assertThat(ReferenceMarkdown.occurrences(source)).as(source).isEmpty();
            assertThat(ReferenceMarkdown.stripForSummary(source)).isEqualTo(source);
        }
    }

    @Test
    void preservesLiteralContinuationNotesAndSequenceExamplesWithoutHidingLaterProse() {
        String literal =
                "[^note]: **Example**\n\n    "
                        + PRIVATE
                        + "\n\n    "
                        + CARD
                        + "\n\n```mermaid\nsequenceDiagram\nA->>B: "
                        + PRIVATE
                        + "\n```\n\n";
        String source = literal + PRIVATE;
        var occurrences = ReferenceMarkdown.occurrences(source);
        assertThat(occurrences).hasSize(1);
        assertThat(ReferenceMarkdown.redact(source, occurrences, key -> false))
                .isEqualTo(literal + "资源不可用");
    }

    @Test
    void distinguishesImplicitPublicationLabelsFromExplicitEscapedLabels() {
        String source =
                ":project[\u00a0]{id=\""
                        + A
                        + "\"} :project[\\[Name\\]]{id=\""
                        + A
                        + "\"}\n\n"
                        + CARD;
        assertThat(ReferenceMarkdown.occurrences(source))
                .extracting(ReferenceMarkdown.Occurrence::implicitLabel)
                .containsExactly(true, false, true);
    }

    @Test
    void redactsReferencesWithoutRewritingAdjacentAuthorizedMediaMarkdown() {
        String image = "![Alt](/api/v1/works/" + A + "/files/" + B + "/content?disposition=inline)";
        String source = PRIVATE + "\r\n\r\n" + image;
        assertThat(
                        ReferenceMarkdown.redact(
                                source, ReferenceMarkdown.occurrences(source), key -> false))
                .isEqualTo("资源不可用\r\n\r\n" + image);
    }
}
