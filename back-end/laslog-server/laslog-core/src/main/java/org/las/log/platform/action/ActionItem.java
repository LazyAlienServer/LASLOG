package org.las.log.platform.action;

import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import org.las.log.api.pagination.VisibleWindow;

/** A current obligation, never a stored completion flag or a capability. */
public record ActionItem(
        UUID resourceId, UUID contextId, String title, Instant createdAt, Instant expiresAt) {
    public static VisibleWindow<ActionItem> page(
            List<ActionItem> rows, int limit, Consumer<Instant> before) {
        var items = rows.size() > limit ? rows.subList(0, limit) : rows;
        for (var item : items) if (item.expiresAt() != null) before.accept(item.expiresAt());
        return new VisibleWindow<>(
                items, rows.size() > limit ? items.getLast().resourceId() : null);
    }

    /** Examine one bounded raw window. Never expose invisible items; an empty page may advance. */
    public static <T> VisibleWindow<ActionItem> visible(
            List<T> rows, int limit, Function<T, UUID> id, Function<T, ActionItem> authorized) {
        int end = Math.min(rows.size(), limit);
        var result = new ArrayList<ActionItem>(end);
        for (int i = 0; i < end; i++) {
            var item = authorized.apply(rows.get(i));
            if (item != null) result.add(item);
        }
        return new VisibleWindow<>(result, rows.size() > end ? id.apply(rows.get(end - 1)) : null);
    }
}
