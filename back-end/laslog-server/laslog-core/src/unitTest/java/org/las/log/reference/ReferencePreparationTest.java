package org.las.log.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

final class ReferencePreparationTest {
    @Test
    void deduplicatesExplicitAndImplicitReferencesInDocumentOrder() {
        var project = UUID.fromString("00000000-0000-4000-8000-000000000001");
        var user = UUID.fromString("00000000-0000-4000-8000-000000000002");
        var source =
                ":project[\u00a0]{id=\""
                        + project
                        + "\"} :project[\\[Name\\]]{id=\""
                        + project
                        + "\"}\n\n::user[]{id=\""
                        + user
                        + "\" size=\"full\"}";
        assertThat(ReferenceDocuments.prepare(source).targets())
                .containsExactly(
                        new ReferenceKey(ReferenceKey.Kind.PROJECT, project),
                        new ReferenceKey(ReferenceKey.Kind.USER, user));
    }

    @Test
    void boundsDistinctTargetsWithoutRejectingRepeatedMentions() {
        var work = UUID.fromString("00000000-0000-4000-8000-000000000001");
        String repeated = (":work[Private title]{id=\"" + work + "\"}\n\n").repeat(101);
        assertThat(ReferenceDocuments.prepare(repeated).targets())
                .containsExactly(new ReferenceKey(ReferenceKey.Kind.WORK, work));
        String distinct =
                IntStream.rangeClosed(1, 101)
                        .mapToObj(
                                n ->
                                        ":work[]{id=\"00000000-0000-4000-8000-"
                                                + String.format(Locale.ROOT, "%012d", n)
                                                + "\"}")
                        .collect(Collectors.joining("\n\n"));
        assertThatThrownBy(() -> ReferenceDocuments.prepare(distinct))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        error -> assertThat(error.code()).isEqualTo(ApiErrorCode.INVALID_REQUEST));
    }
}
