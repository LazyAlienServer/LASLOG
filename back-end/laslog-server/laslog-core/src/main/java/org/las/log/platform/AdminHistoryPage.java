package org.las.log.platform;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.las.log.api.PageParameters;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.entry.EntryActor;

/** Keyset paging after the owner has authorized the current administrator. */
public record AdminHistoryPage<T>(List<T> items, String nextCursor) {
    public interface Positioned {
        Instant positionTime();

        UUID positionId();
    }

    public record Position(Instant time, UUID id) {}

    public static <T extends Positioned> AdminHistoryPage<T> read(
            ProtectedCursor cursors,
            EntryActor actor,
            UUID caller,
            String purpose,
            String filter,
            Integer requested,
            String token,
            BiFunction<Position, Integer, List<T>> load) {
        int limit = PageParameters.of(requested, token).limit();
        var context =
                new ProtectedCursor.Context(
                        purpose,
                        caller,
                        actor.login().loginId(),
                        actor.login().processGeneration(),
                        "PLATFORM",
                        filter,
                        "TIME_DESC_ID_DESC",
                        limit);
        var cursor = token == null ? cursors.first(context) : cursors.read(context, token);
        var rows =
                load.apply(
                        new Position(
                                cursor.lastTime() == null ? null : Instant.parse(cursor.lastTime()),
                                cursor.lastId()),
                        limit + 1);
        if (rows.size() <= limit) return new AdminHistoryPage<>(rows, null);
        var last = rows.get(limit - 1);
        return new AdminHistoryPage<>(
                List.copyOf(rows.subList(0, limit)),
                cursors.next(context, cursor, last.positionTime().toString(), last.positionId()));
    }
}
