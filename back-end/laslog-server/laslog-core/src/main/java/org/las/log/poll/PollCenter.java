package org.las.log.poll;

import java.time.Instant;
import java.util.UUID;
import org.las.log.work.BulletinQuery;

public final class PollCenter {
    private PollCenter() {}

    public record Item(
            UUID id,
            String scopeKind,
            UUID scopeId,
            String scopeName,
            String title,
            String state,
            Boolean archived,
            Instant updatedAt) {}

    record Row(
            UUID id,
            String scopeKind,
            UUID scopeId,
            String scopeName,
            String title,
            String state,
            Boolean archived,
            Instant updatedAt,
            Long version,
            long total,
            Instant validUntil)
            implements BulletinQuery.Row<Item> {
        @Override
        public Item item() {
            return new Item(id, scopeKind, scopeId, scopeName, title, state, archived, updatedAt);
        }
    }
}
