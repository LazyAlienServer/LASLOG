package org.las.log.poll;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.bulletin.BulletinQuery;

public final class PollCenter {
    private static final Set<String> STATES = Set.of("DRAFT", "OPEN", "CLOSED", "CANCELLED");

    private PollCenter() {}

    static void validateFilters(BulletinQuery query) {
        if (query.state() != null && !STATES.contains(query.state()))
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        if (query.priority() != null) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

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
