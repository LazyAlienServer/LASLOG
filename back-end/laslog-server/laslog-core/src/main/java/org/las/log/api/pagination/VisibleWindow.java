package org.las.log.api.pagination;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** A bounded ID-ordered scan where visibility can only be decided by the owner. */
public record VisibleWindow<T>(List<T> rows, UUID resumeAfter) {
    public static final int SCAN_LIMIT = 1001;

    public static <T> VisibleWindow<T> select(
            List<T> candidates, int limit, Predicate<T> visible, Function<T, UUID> id) {
        var items = new ArrayList<T>(Math.min(limit, candidates.size()));
        for (var row : candidates) {
            if (!visible.test(row)) continue;
            // Never skip the extra qualifying row when filling the next page.
            if (items.size() == limit) return new VisibleWindow<>(items, id.apply(items.getLast()));
            items.add(row);
        }
        // A full scan may be entirely hidden. The next cursor must still make progress.
        return new VisibleWindow<>(
                items, candidates.size() == SCAN_LIMIT ? id.apply(candidates.getLast()) : null);
    }

    public String next(
            ProtectedCursor codec, ProtectedCursor.Context binding, ProtectedCursor.Page page) {
        return resumeAfter == null ? null : codec.next(binding, page, "ID", resumeAfter);
    }
}
