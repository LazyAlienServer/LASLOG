package org.las.log.api;

import java.util.List;

/** A page and the exact count of its authorized result set before paging. */
public record NumberedPage<T>(List<T> items, long total) {
    public NumberedPage {
        items = List.copyOf(items);
    }
}
