package org.las.log.api.pagination;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class VisibleWindowTest {
    @Test
    void hiddenScanCanAdvanceToAVisibleRowOnALaterPage() {
        var first =
                IntStream.rangeClosed(1, VisibleWindow.SCAN_LIMIT)
                        .mapToObj(i -> new UUID(0, i))
                        .toList();
        var window = VisibleWindow.select(first, 10, row -> false, id -> id);
        assertThat(window.rows()).isEmpty();
        assertThat(window.resumeAfter()).isEqualTo(first.getLast());
    }

    @Test
    void lookaheadDoesNotSkipAnEligibleResourceBehindHiddenRows() {
        var ids = List.of(new UUID(0, 1), new UUID(0, 2), new UUID(0, 3), new UUID(0, 4));
        var first =
                VisibleWindow.select(
                        ids, 1, row -> row.getLeastSignificantBits() % 2 == 0, id -> id);
        assertThat(first.rows()).containsExactly(ids.get(1));
        assertThat(first.resumeAfter()).isEqualTo(ids.get(1));
        var last =
                VisibleWindow.select(
                        ids.subList(2, 4),
                        1,
                        row -> row.getLeastSignificantBits() % 2 == 0,
                        id -> id);
        assertThat(last.rows()).containsExactly(ids.getLast());
        assertThat(last.resumeAfter()).isNull();
    }
}
